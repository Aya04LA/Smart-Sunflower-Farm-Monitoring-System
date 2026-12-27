package com.sunflower.farm.weather;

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

class WeatherSensorTest {

    private final List<Alert> alerts = new ArrayList<>();

    private WeatherSensor sensor(DatabaseManager db) {
        return new WeatherSensor(db, new AlertTracker("WEATHER", WeatherSensor.SENSOR_ID, alerts::add, Runnable::run), new Random(42));
    }

    @Test
    void statusFollowsTheDocumentedRanges() {
        assertEquals("NORMAL", new WeatherReading(20, 5, 6).getStatus());
        assertEquals("NORMAL", new WeatherReading(39.9, 49.9, 8).getStatus());
        assertEquals("WARNING", new WeatherReading(40, 5, 7).getStatus());
        assertEquals("WARNING", new WeatherReading(60, 5, 7).getStatus());
        assertEquals("WARNING", new WeatherReading(20, 5, 8.1).getStatus());
        assertEquals("CRITICAL", new WeatherReading(60.1, 5, 7).getStatus());
        assertEquals("CRITICAL", new WeatherReading(20, 100.1, 7).getStatus());
        assertEquals("CRITICAL", new WeatherReading(20, 5, 3.9).getStatus());
    }

    @Test
    void simulatedFarmIsMostlyNormalButHasIncidents() {
        WeatherSensor sensor = sensor(null);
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
        WeatherSensor sensor = sensor(db);
        for (int i = 0; i < 900; i++) {
            sensor.sample();
        }

        List<WeatherReading> stored = db.getRecent(1000);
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
        WeatherSensor sensor = sensor(db);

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
