package com.sunflower.farm.common;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Takes a reading from a sensor at a fixed interval, for as long as the service runs.
 */
public final class SensorLoop {

    /** One reading. May fail, for example while the database is down. */
    public interface Sampler {
        void sample() throws Exception;
    }

    private SensorLoop() {
    }

    public static void start(Sampler sampler) {
        int seconds = intervalSeconds(System.getenv("SENSOR_INTERVAL_SECONDS"));
        Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "sensor");
            thread.setDaemon(true);
            return thread;
        }).scheduleWithFixedDelay(() -> runOnce(sampler), 0, seconds, TimeUnit.SECONDS);
        System.out.println("⏱️ Taking a simulated reading every " + seconds + " s");
    }

    /** An exception that escaped would silently end the schedule, so every one is reported here. */
    static void runOnce(Sampler sampler) {
        try {
            sampler.sample();
        } catch (Exception e) {
            System.err.println("❌ Reading not saved: " + Database.reason(e));
        }
    }

    static int intervalSeconds(String setting) {
        try {
            int seconds = Integer.parseInt(setting);
            return seconds > 0 ? seconds : 10;
        } catch (NumberFormatException e) {
            return 10;
        }
    }
}
