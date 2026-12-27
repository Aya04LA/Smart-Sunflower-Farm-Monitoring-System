package com.sunflower.farm;

import com.sunflower.farm.common.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores and loads humidity readings. Methods throw SQLException when the database
 * is unavailable; the caller decides what to tell its client.
 */
public class DatabaseManager {

    private final Database database;

    public DatabaseManager(Database database) {
        this.database = database;
    }

    public void save(List<HumidityReading> readings) throws SQLException {
        String sql = "INSERT INTO humidity_readings (sensor_id, soil_moisture, air_humidity, status, timestamp) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false); // all of them or none
            for (HumidityReading reading : readings) {
                stmt.setString(1, reading.getSensorId());
                stmt.setDouble(2, reading.getSoilMoisture());
                stmt.setDouble(3, reading.getAirHumidity());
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
    public List<HumidityReading> getRecent(int count) throws SQLException {
        String sql = "SELECT * FROM humidity_readings ORDER BY timestamp DESC, id DESC LIMIT ?";
        List<HumidityReading> readings = new ArrayList<>();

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

    /** Deletes all humidity readings (for testing). */
    public int clearAllReadings() throws SQLException {
        try (Connection connection = database.open();
             Statement stmt = connection.createStatement()) {
            return stmt.executeUpdate("DELETE FROM humidity_readings");
        }
    }

    private static HumidityReading fromRow(ResultSet rs) throws SQLException {
        HumidityReading reading = new HumidityReading();
        reading.setId(rs.getInt("id"));
        reading.setSensorId(rs.getString("sensor_id"));
        reading.setSoilMoisture(rs.getDouble("soil_moisture"));
        reading.setAirHumidity(rs.getDouble("air_humidity"));
        reading.setTimestamp(rs.getTimestamp("timestamp").toLocalDateTime());
        return reading;
    }
}
