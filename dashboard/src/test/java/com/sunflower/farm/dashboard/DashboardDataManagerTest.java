package com.sunflower.farm.dashboard;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DashboardDataManagerTest {

    private String url;
    private DashboardDataManager dashboard;

    @BeforeEach
    void setUp() throws Exception {
        url = TestDatabase.create();
        dashboard = new DashboardDataManager(url, "sa", "");
    }

    private void insert(String sql, LocalDateTime time) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", ""); PreparedStatement s = c.prepareStatement(sql)) {
            s.setTimestamp(1, Timestamp.valueOf(time));
            s.executeUpdate();
        }
    }

    private void ph(double level, LocalDateTime time) throws SQLException {
        insert("INSERT INTO ph_readings (sensor_id, ph_level, status, timestamp) VALUES ('PH-001', " + level + ", 'NORMAL', ?)", time);
    }

    private void alert(String id, boolean resolved, LocalDateTime time) throws SQLException {
        insert("INSERT INTO alerts (event_id, alert_type, severity, message, sensor_id, resolved, timestamp) " +
                "VALUES ('" + id + "', 'PH', 'CRITICAL', '" + id + "', 'PH-001', " + resolved + ", ?)", time);
    }

    @Test
    void emptyDatabaseMeansNoReadingsRatherThanAnError() throws Exception {
        Map<String, Object> data = dashboard.getDashboardData();
        assertTrue(data.containsKey("ph"));
        assertNull(data.get("ph"));
        assertEquals(List.of(), data.get("alerts"));
    }

    @Test
    void latestReadingComesWithItsAge() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        ph(6.1, now.minusDays(3));
        ph(6.6, now.minusMinutes(2));
        Map<?, ?> ph = (Map<?, ?>) dashboard.getDashboardData().get("ph");
        assertEquals(6.6, ph.get("phLevel"));
        assertEquals(120, (long) ph.get("ageSeconds"), 5);
    }

    @Test
    void historyIsOldestFirstAndRespectsTheHours() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        ph(3, now.minusMinutes(5));
        ph(2, now.minusMinutes(30));
        ph(1, now.minusMinutes(61));
        assertEquals(List.of(2.0, 3.0), dashboard.getHistory("ph", 1).stream().map(r -> r.get("phLevel")).toList());
        assertEquals(3, dashboard.getHistory("ph", 2).size());
    }

    @Test
    void openAlertsComeFirstEvenIfOlder() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        alert("old-open", false, now.minusHours(5));
        for (int i = 0; i < 8; i++) {
            alert("resolved-" + i, true, now.minusMinutes(i));
        }
        Map<String, Object> data = dashboard.getDashboardData();
        List<?> alerts = (List<?>) data.get("alerts");
        assertEquals("old-open", ((Map<?, ?>) alerts.get(0)).get("message"));
        assertEquals(6, alerts.size());
        assertEquals(1, ((Map<?, ?>) data.get("stats")).get("openAlerts"));
    }

    @Test
    void databaseFailureIsNotHidden() {
        DashboardDataManager broken = new DashboardDataManager("jdbc:h2:mem:none", "sa", "");
        assertThrows(SQLException.class, broken::getDashboardData);
        assertThrows(SQLException.class, () -> broken.getHistory("weather", 1));
    }

    @Test
    void connectionsAreClosed() throws Exception {
        for (int i = 0; i < 20; i++) {
            dashboard.getDashboardData();
            dashboard.getHistory("humidity", 1);
        }
        try (Connection c = DriverManager.getConnection(url, "sa", ""); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS")) {
            rs.next();
            assertEquals(1, rs.getInt(1));
        }
    }
}
