package com.sunflower.farm.common;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

class SensorLoopTest {

    @Test
    void aFailedReadingDoesNotStopTheLoop() {
        assertDoesNotThrow(() -> SensorLoop.runOnce(() -> {
            throw new SQLException("database is down");
        }));
    }

    @Test
    void intervalFallsBackToTenSeconds() {
        assertEquals(3, SensorLoop.intervalSeconds("3"));
        for (String bad : new String[]{null, "", "0", "-5", "fast"}) {
            assertEquals(10, SensorLoop.intervalSeconds(bad));
        }
    }

    @Test
    void rowLimitIsBounded() {
        assertEquals(1, Database.limit(-4));
        assertEquals(5, Database.limit(5));
        assertEquals(Database.MAX_ROWS, Database.limit(Integer.MAX_VALUE));
    }
}
