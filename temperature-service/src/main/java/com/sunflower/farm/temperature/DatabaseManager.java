package com.sunflower.farm.temperature;

import com.sunflower.farm.common.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores and loads temperature readings. Methods throw SQLException when the database
 * is unavailable; the caller decides what to tell its client.
 */
public class DatabaseManager {

    private final Database database;

    public DatabaseManager(Database database) {
        this.database = database;
    }

    public void save(List<TemperatureReading> readings) throws SQLException {
        String sql = "INSERT INTO temperature_readings (sensor_id, air_temperature, soil_temperature, status, timestamp) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false); // all of them or none
            for (TemperatureReading reading : readings) {
                stmt.setString(1, reading.getSensorId());
                stmt.setDouble(2, reading.getAirTemperature());
                stmt.setDouble(3, reading.getSoilTemperature());
                stmt.setString(4, reading.getStatus());
                stmt.setTimestamp(5, Timestamp.valueOf(reading.getTimestamp()));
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
    public List<TemperatureReading> getRecent(int count) throws SQLException {
        String sql = "SELECT * FROM temperature_readings ORDER BY timestamp DESC, id DESC LIMIT ?";
        List<TemperatureReading> readings = new ArrayList<>();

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

    private static TemperatureReading fromRow(ResultSet rs) throws SQLException {
        TemperatureReading reading = new TemperatureReading();
        reading.setId(rs.getInt("id"));
        reading.setSensorId(rs.getString("sensor_id"));
        reading.setAirTemperature(rs.getDouble("air_temperature"));
        reading.setSoilTemperature(rs.getDouble("soil_temperature"));
        reading.setTimestamp(rs.getTimestamp("timestamp").toLocalDateTime());
        return reading;
    }
}
