package com.sunflower.farm.alert;

import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;

/**
 * Writes alerts to the database, where the dashboard reads them.
 * Saving the same alert twice has no effect, because Kafka may deliver a message again.
 */
public class AlertStore {

    private static final int MAX_TEXT = 500;

    private final Database database;

    public AlertStore(Database database) {
        this.database = database;
    }

    public void save(Alert alert) throws SQLException {
        if (alert.isResolved()) {
            closeOpenAlerts(alert);
        } else {
            insert(alert);
        }
    }

    private void insert(Alert alert) throws SQLException {
        String sql = "INSERT IGNORE INTO alerts " +
                "(event_id, alert_type, severity, message, recommendation, sensor_id, timestamp) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, alert.getId());
            stmt.setString(2, alert.getAlertType());
            stmt.setString(3, alert.getSeverity());
            stmt.setString(4, shorten(alert.getMessage()));
            stmt.setString(5, shorten(alert.getRecommendation()));
            stmt.setString(6, alert.getSensorId());
            stmt.setTimestamp(7, toSeconds(alert));
            stmt.executeUpdate();
        }
    }

    /** Closes what was open when the sensor recovered; an alert raised later stays open. */
    private void closeOpenAlerts(Alert recovery) throws SQLException {
        String sql = "UPDATE alerts SET resolved = TRUE, resolved_at = ? " +
                "WHERE sensor_id = ? AND resolved = FALSE AND timestamp <= ?";
        try (Connection connection = database.open();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            Timestamp recoveredAt = toSeconds(recovery);
            stmt.setTimestamp(1, recoveredAt);
            stmt.setString(2, recovery.getSensorId());
            stmt.setTimestamp(3, recoveredAt);
            stmt.executeUpdate();
        }
    }

    /** MySQL rounds to seconds, possibly up; cutting instead keeps "raised before it recovered" true. */
    private static Timestamp toSeconds(Alert alert) {
        return Timestamp.valueOf(alert.getTimestamp().truncatedTo(ChronoUnit.SECONDS));
    }

    private static String shorten(String text) {
        return text == null || text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT);
    }
}
