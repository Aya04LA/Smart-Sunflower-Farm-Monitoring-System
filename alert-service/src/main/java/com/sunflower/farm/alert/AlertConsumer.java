package com.sunflower.farm.alert;

import com.google.gson.JsonParseException;
import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.AlertPublisher;
import com.sunflower.farm.common.Database;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.Duration;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Kafka Consumer - Receives alerts from the Kafka topic and saves them for the dashboard.
 *
 * An alert is only marked as read (committed) after it is in the database. If the database
 * is down, the alert waits in Kafka and is tried again, so none is lost.
 */
public class AlertConsumer {

    private static final String GROUP_ID = "alert-monitoring-group";
    private static final Duration RETRY_DELAY = Duration.ofSeconds(2);

    private final Consumer<String, String> consumer;
    private final AlertStore store;

    public AlertConsumer(Consumer<String, String> consumer, AlertStore store) {
        this.consumer = consumer;
        this.store = store;
    }

    public static void main(String[] args) {
        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("📡 Sunflower Farm - Alert Consumer (Kafka)");
        System.out.println("════════════════════════════════════════════════════════════");

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, AlertPublisher.BOOTSTRAP_SERVERS);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, GROUP_ID);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");

        Database database = Database.fromEnvironment();
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
        consumer.subscribe(Collections.singletonList(AlertPublisher.TOPIC));

        System.out.println("📍 Kafka: " + AlertPublisher.BOOTSTRAP_SERVERS);
        System.out.println("📍 Topic: " + AlertPublisher.TOPIC);
        System.out.println("👥 Consumer group: " + GROUP_ID);
        database.reportStatus();
        System.out.println();
        System.out.println("🎧 Waiting for alerts... (Press Ctrl+C to stop)");
        System.out.println("════════════════════════════════════════════════════════════");

        // Ctrl+C: leave the group properly, so that a restart gets its partitions back at once
        Thread mainThread = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            consumer.wakeup();
            try {
                mainThread.join(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        try (consumer) {
            AlertConsumer alerts = new AlertConsumer(consumer, new AlertStore(database));
            while (true) {
                if (!alerts.processNextBatch(Duration.ofSeconds(1))) {
                    Thread.sleep(RETRY_DELAY.toMillis());
                }
            }
        } catch (WakeupException | InterruptedException e) {
            System.out.println("👋 Alert consumer stopped");
        }
    }

    /** Returns false if an alert could not be saved and will be read again. */
    boolean processNextBatch(Duration timeout) {
        ConsumerRecords<String, String> records = consumer.poll(timeout);
        boolean allSaved = true;

        for (TopicPartition partition : records.partitions()) {
            for (ConsumerRecord<String, String> record : records.records(partition)) {
                try {
                    processAlert(record);
                    consumer.commitSync(Map.of(partition, new OffsetAndMetadata(record.offset() + 1)));
                } catch (SQLException e) {
                    System.err.println("⚠️ Alert not saved yet, trying again: " + Database.reason(e));
                    consumer.seek(partition, record.offset());
                    allSaved = false;
                    break; // keep the order within the partition
                }
            }
        }
        return allSaved;
    }

    private void processAlert(ConsumerRecord<String, String> record) throws SQLException {
        Alert alert = parse(record.value());
        if (alert == null) {
            System.err.println("⚠️ Skipped a message that is not an alert (partition " + record.partition()
                    + ", offset " + record.offset() + ")");
            return;
        }
        store.save(alert);

        if (alert.isResolved()) {
            System.out.println("✅ " + alert.getSensorId() + " is no longer critical: " + alert.getMessage());
            return;
        }
        System.out.println("╔════════════════════════════════════════════════════════════╗");
        System.out.println("║ 🚨 " + alert.getSeverity() + " " + alert.getAlertType() + " ALERT");
        System.out.println("╠════════════════════════════════════════════════════════════╣");
        System.out.println("║ Sensor:      " + alert.getSensorId());
        System.out.println("║ Message:     " + alert.getMessage());
        System.out.println("║ Value:       " + String.format(Locale.ROOT, "%.2f", alert.getValue()));
        if (alert.getRecommendation() != null) {
            System.out.println("║ Action:      " + alert.getRecommendation());
        }
        System.out.println("║ Timestamp:   " + alert.getTimestamp());
        System.out.println("║ Kafka Info:  Partition=" + record.partition() + ", Offset=" + record.offset());
        System.out.println("╚════════════════════════════════════════════════════════════╝");
    }

    /** Null if the message is not a complete alert; trying it again would never help. */
    static Alert parse(String json) {
        try {
            Alert alert = AlertPublisher.fromJson(json);
            boolean complete = alert != null && fits(alert.getId(), 100) && fits(alert.getAlertType(), 50)
                    && fits(alert.getSeverity(), 20) && fits(alert.getSensorId(), 50)
                    && alert.getMessage() != null && alert.getTimestamp() != null;
            return complete ? alert : null;
        } catch (JsonParseException | DateTimeException | IllegalStateException | UnsupportedOperationException e) {
            return null;
        }
    }

    private static boolean fits(String text, int maxLength) {
        return text != null && !text.isBlank() && text.length() <= maxLength;
    }
}
