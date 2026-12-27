package com.sunflower.farm;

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

class HumiditySensorTest {

    private final List<Alert> alerts = new ArrayList<>();

    private HumiditySensor sensor(DatabaseManager db) {
        return new HumiditySensor(db, new AlertTracker("HUMIDITY", HumiditySensor.SENSOR_ID, alerts::add, Runnable::run), new Random(42));
    }

    @Test
    void statusFollowsTheDocumentedRanges() {
        assertEquals("NORMAL", new HumidityReading(60, 40).getStatus());
        assertEquals("NORMAL", new HumidityReading(80, 70).getStatus());
        assertEquals("WARNING", new HumidityReading(59.9, 50).getStatus());
        assertEquals("WARNING", new HumidityReading(50, 50).getStatus());
        assertEquals("WARNING", new HumidityReading(85, 50).getStatus());
        assertEquals("CRITICAL", new HumidityReading(49.9, 50).getStatus());
        assertEquals("CRITICAL", new HumidityReading(85.1, 50).getStatus());
        assertEquals("CRITICAL", new HumidityReading(70, 29.9).getStatus());
        assertEquals("CRITICAL", new HumidityReading(70, 80.1).getStatus());
    }

    @Test
    void simulatedFarmIsMostlyNormalButHasIncidents() {
        HumiditySensor sensor = sensor(null);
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
        HumiditySensor sensor = sensor(db);
        for (int i = 0; i < 900; i++) {
            sensor.sample();
        }

        List<HumidityReading> stored = db.getRecent(1000);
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
        HumiditySensor sensor = sensor(db);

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
