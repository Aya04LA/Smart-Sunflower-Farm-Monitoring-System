package com.sunflower.farm.temperature;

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
 * The simulated temperature sensor: makes up readings, saves them, and raises an alert
 * when one is critical. Values change faster than on a real farm so that there is something to see.
 */
public class TemperatureSensor {

    public static final String SENSOR_ID = "TEMP-001";

    private final DatabaseManager db;
    private final AlertTracker alerts;
    private final Random random;
    private final IncidentSchedule incidents = new IncidentSchedule();

    // normal value, value during an incident, noise, min, max
    private final SimulatedSignal airTemperature = new SimulatedSignal(25, 40, 1.2, -20, 55);
    private final SimulatedSignal soilTemperature = new SimulatedSignal(20, 28, 1, -10, 45);

    private volatile TemperatureReading latest;

    public TemperatureSensor(DatabaseManager db, AlertTracker alerts, Random random) {
        this.db = db;
        this.alerts = alerts;
        this.random = random;
    }

    /** Takes the next reading. It raises alerts even while the database is down. */
    public synchronized TemperatureReading sample() throws SQLException {
        TemperatureReading reading = nextReading();
        latest = reading;
        checkForAlert(reading);
        db.save(List.of(reading));
        return reading;
    }

    /** The most recent reading; takes one first if there is none yet. */
    public TemperatureReading current() throws SQLException {
        TemperatureReading reading = latest;
        return reading != null ? reading : sample();
    }

    /** Fills in {@code count} readings from the past, one per minute, without raising alerts. */
    public synchronized int simulatePast(int count) throws SQLException {
        List<TemperatureReading> readings = new ArrayList<>();
        for (int minutesAgo = Database.limit(count); minutesAgo > 0; minutesAgo--) {
            TemperatureReading reading = nextReading();
            reading.setTimestamp(reading.getTimestamp().minusMinutes(minutesAgo));
            readings.add(reading);
        }
        db.save(readings);
        return readings.size();
    }

    TemperatureReading nextReading() {
        boolean incident = incidents.next(random);
        return new TemperatureReading(
                airTemperature.next(incident, random),
                soilTemperature.next(incident, random));
    }

    private void checkForAlert(TemperatureReading reading) {
        alerts.observe(reading.getStatus(), reading.getAirTemperature(),
                String.format(Locale.ROOT, "Air %.1f°C, soil %.1f°C",
                        reading.getAirTemperature(), reading.getSoilTemperature()),
                recommendation(reading), reading.getTimestamp());
    }

    static String recommendation(TemperatureReading reading) {
        boolean tooHot = reading.getAirTemperature() > 35 || reading.getSoilTemperature() > 30;
        return tooHot ? "Provide shade and water early in the morning" : "Protect the plants from the cold";
    }
}
