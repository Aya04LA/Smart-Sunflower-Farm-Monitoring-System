package com.sunflower.farm.ph;

import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import com.sunflower.farm.common.IncidentSchedule;
import com.sunflower.farm.common.SimulatedSignal;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The simulated soil pH sensor: makes up readings, saves them, and raises an alert
 * when one is critical. Values change faster than on a real farm so that there is something to see.
 */
public class PhSensor {

    public static final String SENSOR_ID = "PH-001";

    private final DatabaseManager db;
    private final AlertTracker alerts;
    private final Random random;
    private final IncidentSchedule incidents = new IncidentSchedule();

    // normal value, value during an incident, noise, min, max
    private final SimulatedSignal phLevel = new SimulatedSignal(6.75, 4.8, 0.15, 0, 14);

    private volatile PhReading latest;

    public PhSensor(DatabaseManager db, AlertTracker alerts, Random random) {
        this.db = db;
        this.alerts = alerts;
        this.random = random;
    }

    /** Takes the next reading. It raises alerts even while the database is down. */
    public synchronized PhReading sample() throws SQLException {
        PhReading reading = nextReading();
        latest = reading;
        checkForAlert(reading);
        db.save(List.of(reading));
        return reading;
    }

    /** The most recent reading; takes one first if there is none yet. */
    public PhReading current() throws SQLException {
        PhReading reading = latest;
        return reading != null ? reading : sample();
    }

    /** Fills in {@code count} readings from the past, one per minute, without raising alerts. */
    public synchronized int simulatePast(int count) throws SQLException {
        List<PhReading> readings = new ArrayList<>();
        for (int minutesAgo = Database.limit(count); minutesAgo > 0; minutesAgo--) {
            PhReading reading = nextReading();
            reading.setTimestamp(reading.getTimestamp().minusMinutes(minutesAgo));
            readings.add(reading);
        }
        db.save(readings);
        return readings.size();
    }

    PhReading nextReading() {
        boolean incident = incidents.next(random);
        return new PhReading(
                phLevel.next(incident, random));
    }

    private void checkForAlert(PhReading reading) {
        alerts.observe(reading.getStatus(), reading.getPhLevel(),
                String.format(Locale.ROOT, "Soil pH is %.2f",
                        reading.getPhLevel()),
                recommendation(reading), reading.getTimestamp());
    }

    static String recommendation(PhReading reading) {
        return reading.getPhLevel() < 6.0 ? "Add lime to raise the pH" : "Add sulfur to lower the pH";
    }
}
