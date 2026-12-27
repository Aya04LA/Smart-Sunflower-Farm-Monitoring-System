package com.sunflower.farm.alert;

import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.AlertPublisher;
import com.sunflower.farm.common.Database;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the consumer against Kafka's own mock of a broker. */
class AlertConsumerTest {

    private static final TopicPartition PARTITION = new TopicPartition(AlertPublisher.TOPIC, 0);
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 1, 25, 12, 0);

    private final MockConsumer<String, String> kafka = new MockConsumer<>(OffsetResetStrategy.EARLIEST);
    private Database real;
    private boolean databaseDown = false;
    private AlertConsumer consumer;
    private long nextOffset = 0;

    @BeforeEach
    void setUp() throws Exception {
        real = TestDatabase.create();
        kafka.assign(List.of(PARTITION));
        kafka.updateBeginningOffsets(Map.of(PARTITION, 0L));
        consumer = new AlertConsumer(kafka, new AlertStore(new Database("", "", "") {
            @Override
            public Connection open() throws SQLException {
                if (databaseDown) {
                    throw new SQLException("down");
                }
                return real.open();
            }
        }));
    }

    private void receive(String message) {
        kafka.addRecord(new ConsumerRecord<>(AlertPublisher.TOPIC, 0, nextOffset++, "PH-001", message));
    }

    private static Alert alert(String sensor, LocalDateTime time, boolean resolved) {
        Alert alert = new Alert("PH", "CRITICAL", "Soil pH is 4.90", sensor, 4.9);
        alert.setTimestamp(time);
        alert.setResolved(resolved);
        return alert;
    }

    private boolean process() {
        return consumer.processNextBatch(Duration.ZERO);
    }

    private int count(String where) throws SQLException {
        try (Connection c = real.open(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM alerts WHERE " + where)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private long committed() {
        var offset = kafka.committed(Set.of(PARTITION)).get(PARTITION);
        return offset == null ? 0 : offset.offset();
    }

    @Test
    void alertIsSavedOnceEvenIfDeliveredTwice() throws Exception {
        String message = AlertPublisher.toJson(alert("PH-001", NOON, false));
        receive(message);
        receive(message);
        assertTrue(process());
        assertEquals(1, count("resolved = FALSE"));
        assertEquals(2, committed());
    }

    @Test
    void recoveryClosesOnlyTheEarlierAlertsOfThatSensor() throws Exception {
        receive(AlertPublisher.toJson(alert("PH-001", NOON.plusNanos(700_000_000), false)));
        receive(AlertPublisher.toJson(alert("TEMP-001", NOON, false)));
        receive(AlertPublisher.toJson(alert("PH-001", NOON.plusMinutes(5), false)));
        receive(AlertPublisher.toJson(alert("PH-001", NOON.plusNanos(900_000_000), true)));
        process();
        assertEquals(1, count("resolved = TRUE AND sensor_id = 'PH-001' AND resolved_at IS NOT NULL"));
        assertEquals(1, count("resolved = FALSE AND sensor_id = 'PH-001'"));
        assertEquals(1, count("resolved = FALSE AND sensor_id = 'TEMP-001'"));
    }

    @Test
    void alertWaitsInKafkaWhileTheDatabaseIsDown() throws Exception {
        receive(AlertPublisher.toJson(alert("PH-001", NOON, false)));
        receive(AlertPublisher.toJson(alert("PH-001", NOON.plusMinutes(1), true)));
        databaseDown = true;
        assertFalse(process());
        assertEquals(0, committed());

        databaseDown = false;
        // MockConsumer drops records once polled; a real broker would send them again from the position we went back to
        assertEquals(0, kafka.position(PARTITION));
    }

    @Test
    void nonsenseIsSkippedAndDoesNotBlockTheTopic() throws Exception {
        for (String bad : new String[]{"hello", "", "null", "[]", "{}", "{\"id\":\"x\"}", "{\"timestamp\":\"yesterday\"}"}) {
            receive(bad);
        }
        receive(AlertPublisher.toJson(alert("PH-001", NOON, false)));
        assertTrue(process());
        assertEquals(1, count("TRUE"));
        assertEquals(8, committed());
    }

    @Test
    void veryLongTextIsShortened() throws Exception {
        Alert alert = alert("PH-001", NOON, false);
        alert.setMessage("x".repeat(5000));
        receive(AlertPublisher.toJson(alert));
        assertTrue(process());
        assertEquals(1, count("CHAR_LENGTH(message) = 500"));
    }
}
