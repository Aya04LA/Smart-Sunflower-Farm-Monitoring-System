package com.sunflower.farm.common;

import java.time.LocalDateTime;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Turns a stream of readings from one sensor into alerts: one when the sensor becomes
 * CRITICAL, and one "resolved" when it recovers. Without this, a problem that lasts a
 * minute would raise a new alert with every reading.
 */
public class AlertTracker {

    private final String alertType;
    private final String sensorId;
    private final AlertSink sink;
    private final Executor worker;

    // Only touched on the worker. Null means "not known yet": after a restart the first
    // reading is always announced, which also closes alerts left open by the previous run.
    private Boolean critical;
    private String openAlertId;

    /** Sends on a background thread, so that a slow or stopped Kafka never delays a reading. */
    public AlertTracker(String alertType, String sensorId, AlertSink sink) {
        this(alertType, sensorId, sink, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "alerts");
            thread.setDaemon(true);
            return thread;
        }));
    }

    public AlertTracker(String alertType, String sensorId, AlertSink sink, Executor worker) {
        this.alertType = alertType;
        this.sensorId = sensorId;
        this.sink = sink;
        this.worker = worker;
    }

    public void observe(String status, double value, String message, String recommendation, LocalDateTime readAt) {
        worker.execute(() -> {
            boolean nowCritical = "CRITICAL".equals(status);
            if (critical != null && critical == nowCritical) {
                return;
            }
            Alert alert = new Alert(alertType, "CRITICAL", message, sensorId, value);
            alert.setTimestamp(readAt);
            alert.setResolved(!nowCritical);
            if (nowCritical) {
                if (openAlertId == null) {
                    openAlertId = alert.getId();
                }
                alert.setId(openAlertId); // a retry keeps its id, so it is stored only once
                alert.setRecommendation(recommendation);
            }
            try {
                sink.send(alert);
                critical = nowCritical;
                if (!nowCritical) {
                    openAlertId = null;
                }
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                System.err.println("⚠️ Alert not delivered, trying again with the next reading. Is Kafka running? ("
                        + e.getMessage() + ")");
            }
        });
    }
}
