package com.sunflower.farm.dashboard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

/** H2 stands in for MySQL, so the tests need no Docker. */
final class TestDatabase {

    private TestDatabase() {
    }

    /** The URL of an empty in-memory database with the real tables from database-setup.sql. */
    static String create() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        createTables(url);
        return url;
    }

    private static void createTables(String url) throws Exception {
        String schema = Files.readString(Path.of("../database-setup.sql"))
                .replaceAll("(?m)^(CREATE DATABASE|USE) .*$", "");
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement stmt = connection.createStatement()) {
            stmt.execute(schema);
        }
    }
}
