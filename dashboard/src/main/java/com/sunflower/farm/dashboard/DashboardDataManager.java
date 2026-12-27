package com.sunflower.farm.dashboard;

import java.sql.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Data manager for dashboard - reads the data of all sensors from the database.
 * Every request opens one connection and closes it again.
 */
public class DashboardDataManager {

    private static final int RECENT_ALERTS = 5;
    private static final int MAX_POINTS = 2000;

    /** Where each sensor's data is: JSON name -> table and (JSON name -> column). */
    private record Source(String table, Map<String, String> columns) {
    }

    private static final Map<String, Source> SOURCES = Map.of(
            "humidity", new Source("humidity_readings",
                    Map.of("soilMoisture", "soil_moisture", "airHumidity", "air_humidity")),
            "temperature", new Source("temperature_readings",
                    Map.of("airTemp", "air_temperature", "soilTemp", "soil_temperature")),
            "ph", new Source("ph_readings",
                    Map.of("phLevel", "ph_level")),
            "weather", new Source("weather_readings",
                    Map.of("windSpeed", "wind_speed", "rainfall", "rainfall", "sunlightHours", "sunlight_hours")));

    private final String url;
    private final Properties settings = new Properties();

    public DashboardDataManager(String url, String user, String password) {
        this.url = url;
        settings.setProperty("user", user);
        settings.setProperty("password", password);
        if (url.startsWith("jdbc:mysql:")) {
            settings.setProperty("connectTimeout", "3000");
            settings.setProperty("socketTimeout", "10000");
            try {
                Class.forName("com.mysql.cj.jdbc.Driver"); // not found automatically inside a web app
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("MySQL driver is missing", e);
            }
        }
    }

    public static DashboardDataManager fromEnvironment() {
        return new DashboardDataManager(
                System.getenv().getOrDefault("DB_URL", "jdbc:mysql://localhost:3307/sunflower_farm"),
                System.getenv().getOrDefault("DB_USER", "root"),
                System.getenv().getOrDefault("DB_PASSWORD", "root"));
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, settings);
    }

    public Map<String, Object> getDashboardData() throws SQLException {
        try (Connection connection = open()) {
            Map<String, Object> data = new HashMap<>();
            for (String sensor : SOURCES.keySet()) {
                data.put(sensor, getLatest(connection, SOURCES.get(sensor)));
            }
            data.put("alerts", getAlerts(connection));
            data.put("stats", getStats(connection));
            return data;
        }
    }

    /** The latest reading and its age, or null if the sensor has never reported. */
    private Map<String, Object> getLatest(Connection connection, Source source) throws SQLException {
        String sql = "SELECT * FROM " + source.table() + " ORDER BY timestamp DESC, id DESC LIMIT 1";
        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? toReading(rs, source) : null;
        }
    }

    public List<Map<String, Object>> getHistory(String sensor, int hours) throws SQLException {
        Source source = SOURCES.get(sensor);
        // The services store their local time, so "now" also has to come from Java, not from MySQL.
        String sql = "SELECT * FROM " + source.table() + " WHERE timestamp > ? ORDER BY timestamp DESC, id DESC LIMIT ?";
        List<Map<String, Object>> history = new ArrayList<>();
        try (Connection connection = open();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now().minusHours(hours)));
            stmt.setInt(2, MAX_POINTS);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    history.add(toReading(rs, source));
                }
            }
        }
        Collections.reverse(history);
        return history;
    }

    private static Map<String, Object> toReading(ResultSet rs, Source source) throws SQLException {
        Map<String, Object> reading = new HashMap<>();
        for (Map.Entry<String, String> column : source.columns().entrySet()) {
            reading.put(column.getKey(), rs.getDouble(column.getValue()));
        }
        reading.put("status", rs.getString("status"));
        putTime(reading, rs);
        return reading;
    }

    /** ageSeconds saves the browser from comparing its own clock with this one. */
    private static void putTime(Map<String, Object> target, ResultSet rs) throws SQLException {
        LocalDateTime timestamp = rs.getTimestamp("timestamp").toLocalDateTime();
        target.put("timestamp", timestamp.toString());
        target.put("ageSeconds", Math.max(0, Duration.between(timestamp, LocalDateTime.now()).toSeconds()));
    }

    /** All open alerts first (at most 20), then the last few resolved ones. */
    private List<Map<String, Object>> getAlerts(Connection connection) throws SQLException {
        List<Map<String, Object>> alerts = new ArrayList<>();
        String sql = "SELECT * FROM alerts WHERE resolved = ? ORDER BY timestamp DESC, id DESC LIMIT ?";
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            for (boolean resolved : new boolean[]{false, true}) {
                stmt.setBoolean(1, resolved);
                stmt.setInt(2, resolved ? RECENT_ALERTS : 20);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> alert = new HashMap<>();
                        alert.put("alertType", rs.getString("alert_type"));
                        alert.put("severity", rs.getString("severity"));
                        alert.put("message", rs.getString("message"));
                        alert.put("recommendation", rs.getString("recommendation"));
                        alert.put("resolved", resolved);
                        putTime(alert, rs);
                        alerts.add(alert);
                    }
                }
            }
        }
        return alerts;
    }

    private Map<String, Object> getStats(Connection connection) throws SQLException {
        Map<String, Object> stats = new HashMap<>();
        try (Statement stmt = connection.createStatement()) {
            for (Map.Entry<String, Source> source : SOURCES.entrySet()) {
                stats.put(source.getKey(), count(stmt, source.getValue().table()));
            }
            stats.put("openAlerts", count(stmt, "alerts WHERE resolved = FALSE"));
        }
        return stats;
    }

    private static int count(Statement stmt, String from) throws SQLException {
        try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + from)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
