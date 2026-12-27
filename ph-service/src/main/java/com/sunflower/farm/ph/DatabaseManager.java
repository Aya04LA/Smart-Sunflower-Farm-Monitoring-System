package com.sunflower.farm.ph;

import com.sunflower.farm.common.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores and loads pH readings. Methods throw SQLException when the database
 * is unavailable; the caller decides what to tell its client.
 */
public class DatabaseManager {

    private final Database database;

    public DatabaseManager(Database database) {
        this.database = database;
    }

    public void save(List<PhReading> readings) throws SQLException {
        String sql = "INSERT INTO ph_readings (sensor_id, ph_level, status, timestamp) " +
                "VALUES (?, ?, ?, ?)";

        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false); // all of them or none
            for (PhReading reading : readings) {
                stmt.setString(1, reading.getSensorId());
                stmt.setDouble(2, reading.getPhLevel());
                stmt.setString(3, reading.getStatus());
                stmt.setTimestamp(4, Timestamp.valueOf(reading.getTimestamp()));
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
    public List<PhReading> getRecent(int count) throws SQLException {
        String sql = "SELECT * FROM ph_readings ORDER BY timestamp DESC, id DESC LIMIT ?";
        List<PhReading> readings = new ArrayList<>();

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

    private static PhReading fromRow(ResultSet rs) throws SQLException {
        PhReading reading = new PhReading();
        reading.setId(rs.getInt("id"));
        reading.setSensorId(rs.getString("sensor_id"));
        reading.setPhLevel(rs.getDouble("ph_level"));
        reading.setTimestamp(rs.getTimestamp("timestamp").toLocalDateTime());
        return reading;
    }
}
