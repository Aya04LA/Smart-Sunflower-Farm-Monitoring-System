package com.sunflower.farm.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.StringSerializer;

import java.time.LocalDateTime;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Sends alerts to the Kafka topic. Used by every sensor service and by the manual AlertProducer.
 */
public class AlertPublisher implements AlertSink, AutoCloseable {

    public static final String TOPIC = "sunflower-alerts";
    public static final String BOOTSTRAP_SERVERS =
            System.getenv().getOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeAdapter())
            .create();

    private final KafkaProducer<String, String> producer;

    public AlertPublisher() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP_SERVERS);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        // Give up after a few seconds when Kafka is down; the next reading tries again.
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, "3000");
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, "3000");
        props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, "5000");
        this.producer = new KafkaProducer<>(props);
    }

    /**
     * Sends one alert and waits until Kafka has stored it.
     * The key is the sensor id: Kafka keeps messages with the same key in order,
     * so "resolved" can never overtake the alert it belongs to.
     */
    @Override
    public void send(Alert alert) throws Exception {
        RecordMetadata stored = producer
                .send(new ProducerRecord<>(TOPIC, alert.getSensorId(), toJson(alert)))
                .get(10, TimeUnit.SECONDS);
        System.out.println((alert.isResolved() ? "✅ Alert resolved: " : "🚨 Alert sent: ") + alert.getMessage()
                + " (partition " + stored.partition() + ", offset " + stored.offset() + ")");
    }

    public static String toJson(Alert alert) {
        return GSON.toJson(alert);
    }

    public static Alert fromJson(String json) {
        return GSON.fromJson(json, Alert.class);
    }

    @Override
    public void close() {
        producer.close();
    }
}
