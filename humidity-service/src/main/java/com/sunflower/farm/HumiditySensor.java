package com.sunflower.farm;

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
 * The simulated humidity sensor: makes up readings, saves them, and raises an alert
 * when one is critical. Values change faster than on a real farm so that there is something to see.
 */
public class HumiditySensor {

    public static final String SENSOR_ID = "HUMIDITY-001";

    private final DatabaseManager db;
    private final AlertTracker alerts;
    private final Random random;
    private final IncidentSchedule incidents = new IncidentSchedule();

    // normal value, value during an incident, noise, min, max
    private final SimulatedSignal soilMoisture = new SimulatedSignal(70, 30, 2.5, 0, 100);
    private final SimulatedSignal airHumidity = new SimulatedSignal(55, 38, 2.5, 0, 100);

    private volatile HumidityReading latest;

    public HumiditySensor(DatabaseManager db, AlertTracker alerts, Random random) {
        this.db = db;
        this.alerts = alerts;
        this.random = random;
    }

    /** Takes the next reading. It raises alerts even while the database is down. */
    public synchronized HumidityReading sample() throws SQLException {
        HumidityReading reading = nextReading();
        latest = reading;
        checkForAlert(reading);
        db.save(List.of(reading));
        return reading;
    }

    /** The most recent reading; takes one first if there is none yet. */
    public HumidityReading current() throws SQLException {
        HumidityReading reading = latest;
        return reading != null ? reading : sample();
    }

    /** Stores a reading that somebody entered by hand and treats it like any other:
     * the following readings start from it and return to normal. */
    public synchronized HumidityReading submit(HumidityReading reading) throws SQLException {
        db.save(List.of(reading));
        latest = reading;
        soilMoisture.continueFrom(reading.getSoilMoisture());
        airHumidity.continueFrom(reading.getAirHumidity());
        checkForAlert(reading);
        return reading;
    }

    /** Fills in {@code count} readings from the past, one per minute, without raising alerts. */
    public synchronized int simulatePast(int count) throws SQLException {
        List<HumidityReading> readings = new ArrayList<>();
        for (int minutesAgo = Database.limit(count); minutesAgo > 0; minutesAgo--) {
            HumidityReading reading = nextReading();
            reading.setTimestamp(reading.getTimestamp().minusMinutes(minutesAgo));
            readings.add(reading);
        }
        db.save(readings);
        return readings.size();
    }

    HumidityReading nextReading() {
        boolean incident = incidents.next(random);
        return new HumidityReading(
                soilMoisture.next(incident, random),
                airHumidity.next(incident, random));
    }

    private void checkForAlert(HumidityReading reading) {
        alerts.observe(reading.getStatus(), reading.getSoilMoisture(),
                String.format(Locale.ROOT, "Soil moisture %.1f%%, air humidity %.1f%%",
                        reading.getSoilMoisture(), reading.getAirHumidity()),
                recommendation(reading), reading.getTimestamp());
    }

    static String recommendation(HumidityReading reading) {
        if (reading.getSoilMoisture() < 50) {
            return "Irrigate now";
        } else if (reading.getSoilMoisture() > 85) {
            return "Stop irrigation and check the drainage";
        } else if (reading.getAirHumidity() < 30) {
            return "Air is very dry: water more often";
        } else {
            return "Air is very humid: watch for fungal disease";
        }
    }
}
