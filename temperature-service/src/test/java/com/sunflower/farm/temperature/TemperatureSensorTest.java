package com.sunflower.farm.temperature;

import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TemperatureSensorTest {

    private final List<Alert> alerts = new ArrayList<>();

    private TemperatureSensor sensor(DatabaseManager db) {
        return new TemperatureSensor(db, new AlertTracker("TEMPERATURE", TemperatureSensor.SENSOR_ID, alerts::add, Runnable::run), new Random(42));
    }

    @Test
    void statusFollowsTheDocumentedRanges() {
        assertEquals("NORMAL", new TemperatureReading(20, 15).getStatus());
        assertEquals("NORMAL", new TemperatureReading(30, 25).getStatus());
        assertEquals("WARNING", new TemperatureReading(19.9, 20).getStatus());
        assertEquals("WARNING", new TemperatureReading(35, 20).getStatus());
        assertEquals("CRITICAL", new TemperatureReading(35.1, 20).getStatus());
        assertEquals("CRITICAL", new TemperatureReading(14.9, 20).getStatus());
        assertEquals("CRITICAL", new TemperatureReading(25, 9.9).getStatus());
        assertEquals("CRITICAL", new TemperatureReading(25, 30.1).getStatus());
    }

    @Test
    void simulatedFarmIsMostlyNormalButHasIncidents() {
        TemperatureSensor sensor = sensor(null);
        Map<String, Integer> count = new HashMap<>();
        for (int i = 0; i < 20000; i++) {
            count.merge(sensor.nextReading().getStatus(), 1, Integer::sum);
        }
        assertTrue(count.get("NORMAL") > 16000, count.toString());
        assertTrue(count.get("CRITICAL") > 200, count.toString());
    }

    @Test
    void readingsAreSavedAndEveryIncidentRaisesOneAlertThatIsResolved() throws Exception {
        DatabaseManager db = new DatabaseManager(TestDatabase.create());
        TemperatureSensor sensor = sensor(db);
        for (int i = 0; i < 900; i++) {
            sensor.sample();
        }

        List<TemperatureReading> stored = db.getRecent(1000);
        assertEquals(900, stored.size());
        assertEquals(sensor.current().getId(), stored.get(0).getId());
        assertEquals(sensor.current().getStatus(), stored.get(0).getStatus());

        assertTrue(alerts.stream().anyMatch(a -> !a.isResolved()), "no incident in 900 readings");
        for (int i = 1; i < alerts.size(); i++) {
            assertNotEquals(alerts.get(i - 1).isResolved(), alerts.get(i).isResolved());
        }
    }

    @Test
    void failedSaveIsReportedAndRecoveryNeedsNoRestart() throws Exception {
        Database real = TestDatabase.create();
        boolean[] down = {true};
        DatabaseManager db = new DatabaseManager(new Database("", "", "") {
            @Override
            public java.sql.Connection open() throws SQLException {
                if (down[0]) {
                    throw new SQLException("down");
                }
                return real.open();
            }
        });
        TemperatureSensor sensor = sensor(db);

        assertThrows(SQLException.class, sensor::sample);
        assertNotNull(sensor.current(), "the reading itself is still available");
        down[0] = false;
        sensor.sample();
        assertEquals(1, db.getRecent(10).size());
    }

    @Test
    void pastReadingsAreOlderThanNow() throws Exception {
        DatabaseManager db = new DatabaseManager(TestDatabase.create());
        assertEquals(30, sensor(db).simulatePast(30));
        assertEquals(30, db.getRecent(1000).size());
        assertTrue(db.getRecent(1).get(0).getTimestamp().isBefore(java.time.LocalDateTime.now().minusSeconds(50)));
        assertTrue(alerts.isEmpty());
    }
}
