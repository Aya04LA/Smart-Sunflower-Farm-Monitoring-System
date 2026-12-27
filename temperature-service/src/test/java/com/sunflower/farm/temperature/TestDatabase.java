package com.sunflower.farm.temperature;

import com.sunflower.farm.common.Database;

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

    /** An empty in-memory database with the real tables from database-setup.sql. */
    static Database create() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        createTables(url);
        return new Database(url, "sa", "");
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
