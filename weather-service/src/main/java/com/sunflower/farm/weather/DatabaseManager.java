package com.sunflower.farm.weather;

import com.sunflower.farm.common.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores and loads weather readings. Methods throw SQLException when the database
 * is unavailable; the caller decides what to tell its client.
 */
public class DatabaseManager {

    private final Database database;

    public DatabaseManager(Database database) {
        this.database = database;
    }

    public void save(List<WeatherReading> readings) throws SQLException {
        String sql = "INSERT INTO weather_readings (sensor_id, wind_speed, rainfall, sunlight_hours, status, timestamp) " +
                "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false); // all of them or none
            for (WeatherReading reading : readings) {
                stmt.setString(1, reading.getSensorId());
                stmt.setDouble(2, reading.getWindSpeed());
                stmt.setDouble(3, reading.getRainfall());
                stmt.setDouble(4, reading.getSunlightHours());
                stmt.setString(5, reading.getStatus());
                stmt.setTimestamp(6, Timestamp.valueOf(reading.getTimestamp()));
                stmt.executeUpdate();

                try (ResultSet generatedKeys = stmt.getGeneratedKeys()) {
                    if (generatedKeys.next()) {
                        reading.setId(generatedKeys.getInt(1));
                    }
                }
            }
            connection.commit();
        }
    }

    /** The latest readings, newest first. At most Database.MAX_ROWS. */
    public List<WeatherReading> getRecent(int count) throws SQLException {
        String sql = "SELECT * FROM weather_readings ORDER BY timestamp DESC, id DESC LIMIT ?";
        List<WeatherReading> readings = new ArrayList<>();

        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, Database.limit(count));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    readings.add(fromRow(rs));
                }
            }
        }
        return readings;
    }

    private static WeatherReading fromRow(ResultSet rs) throws SQLException {
        WeatherReading reading = new WeatherReading();
        reading.setId(rs.getInt("id"));
        reading.setSensorId(rs.getString("sensor_id"));
        reading.setWindSpeed(rs.getDouble("wind_speed"));
        reading.setRainfall(rs.getDouble("rainfall"));
        reading.setSunlightHours(rs.getDouble("sunlight_hours"));
        reading.setTimestamp(rs.getTimestamp("timestamp").toLocalDateTime());
        return reading;
    }
}
