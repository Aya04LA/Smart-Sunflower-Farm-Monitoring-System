package com.sunflower.farm.weather;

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
 * The simulated weather sensor: makes up readings, saves them, and raises an alert
 * when one is critical. Values change faster than on a real farm so that there is something to see.
 */
public class WeatherSensor {

    public static final String SENSOR_ID = "WEATHER-001";

    private final DatabaseManager db;
    private final AlertTracker alerts;
    private final Random random;
    private final IncidentSchedule incidents = new IncidentSchedule();

    // normal value, value during an incident, noise, min, max
    private final SimulatedSignal windSpeed = new SimulatedSignal(22, 80, 4, 0, 150);
    private final SimulatedSignal rainfall = new SimulatedSignal(6, 60, 2.5, 0, 200);
    private final SimulatedSignal sunlightHours = new SimulatedSignal(7, 4.5, 0.35, 0, 16);

    private volatile WeatherReading latest;

    public WeatherSensor(DatabaseManager db, AlertTracker alerts, Random random) {
        this.db = db;
        this.alerts = alerts;
        this.random = random;
    }

    /** Takes the next reading. It raises alerts even while the database is down. */
    public synchronized WeatherReading sample() throws SQLException {
        WeatherReading reading = nextReading();
        latest = reading;
        checkForAlert(reading);
        db.save(List.of(reading));
        return reading;
    }

    /** The most recent reading; takes one first if there is none yet. */
    public WeatherReading current() throws SQLException {
        WeatherReading reading = latest;
        return reading != null ? reading : sample();
    }

    /** Fills in {@code count} readings from the past, one per minute, without raising alerts. */
    public synchronized int simulatePast(int count) throws SQLException {
        List<WeatherReading> readings = new ArrayList<>();
        for (int minutesAgo = Database.limit(count); minutesAgo > 0; minutesAgo--) {
            WeatherReading reading = nextReading();
            reading.setTimestamp(reading.getTimestamp().minusMinutes(minutesAgo));
            readings.add(reading);
        }
        db.save(readings);
        return readings.size();
    }

    WeatherReading nextReading() {
        boolean incident = incidents.next(random);
        return new WeatherReading(
                windSpeed.next(incident, random),
                rainfall.next(incident, random),
                sunlightHours.next(incident, random));
    }

    private void checkForAlert(WeatherReading reading) {
        alerts.observe(reading.getStatus(), reading.getWindSpeed(),
                String.format(Locale.ROOT, "Wind %.1f km/h, rain %.1f mm, sunlight %.1f h",
                        reading.getWindSpeed(), reading.getRainfall(), reading.getSunlightHours()),
                recommendation(reading), reading.getTimestamp());
    }

    static String recommendation(WeatherReading reading) {
        if (reading.getWindSpeed() > 60) {
            return "Secure the plants and check for damage";
        } else if (reading.getRainfall() > 100) {
            return "Check the drainage";
        } else {
            return "Very little sunlight: check for shading";
        }
    }
}
