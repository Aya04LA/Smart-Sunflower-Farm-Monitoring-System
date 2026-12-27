package com.sunflower.farm.common;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Opens connections to the sunflower_farm database.
 *
 * Each operation opens its own connection and closes it again, so a service
 * keeps working after MySQL restarts instead of holding on to a dead connection.
 */
public class Database {

    /** Upper limit for "give me the last N rows", so that one request can't read a whole table. */
    public static final int MAX_ROWS = 1000;

    private final String url;
    private final Properties settings = new Properties();

    public Database(String url, String user, String password) {
        this.url = url;
        settings.setProperty("user", user);
        settings.setProperty("password", password);
        if (url.startsWith("jdbc:mysql:")) {
            settings.setProperty("connectTimeout", "3000");
            settings.setProperty("socketTimeout", "10000");
        }
    }

    /** Settings come from DB_URL, DB_USER and DB_PASSWORD; the defaults match docker compose. */
    public static Database fromEnvironment() {
        return new Database(
                System.getenv().getOrDefault("DB_URL", "jdbc:mysql://localhost:3307/sunflower_farm"),
                System.getenv().getOrDefault("DB_USER", "root"),
                System.getenv().getOrDefault("DB_PASSWORD", "root"));
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(url, settings);
    }

    /** Says at startup whether the database answers. The service runs either way and recovers later. */
    public void reportStatus() {
        try (Connection ignored = open()) {
            System.out.println("✅ Database connected");
        } catch (SQLException e) {
            System.err.println("⚠️ Database not reachable at " + url + ": " + reason(e));
            System.err.println("   Readings are not saved until it is. Is `docker compose up -d` running?");
        }
    }

    /** The first line of an error: the MySQL driver adds several lines of detail that don't help here. */
    public static String reason(Exception e) {
        return String.valueOf(e.getMessage()).lines().findFirst().orElse("unknown error");
    }

    public static int limit(int count) {
        return Math.max(1, Math.min(count, MAX_ROWS));
    }
}
