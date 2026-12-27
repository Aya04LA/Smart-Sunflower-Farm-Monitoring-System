package com.sunflower.farm.temperature;

import com.sunflower.farm.common.Database;
import jakarta.jws.WebService;
import jakarta.xml.ws.WebServiceException;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * SOAP Web Service Implementation for Temperature Monitoring.
 * A database failure reaches the client as a SOAP fault.
 */
@WebService(endpointInterface = "com.sunflower.farm.temperature.ITemperatureService")
public class TemperatureServiceImpl implements ITemperatureService {

    private final TemperatureSensor sensor;
    private final DatabaseManager db;

    public TemperatureServiceImpl(TemperatureSensor sensor, DatabaseManager db) {
        this.sensor = sensor;
        this.db = db;
    }

    @Override
    public String getCurrentReading() {
        TemperatureReading reading = current();
        // Locale.ROOT: on a French PC, %.2f would print 32,59, which is not valid JSON.
        return String.format(Locale.ROOT,
                "{\"sensorId\":\"%s\", \"airTemperature\":%.2f, \"soilTemperature\":%.2f, " +
                        "\"status\":\"%s\", \"timestamp\":\"%s\"}",
                reading.getSensorId(),
                reading.getAirTemperature(),
                reading.getSoilTemperature(),
                reading.getStatus(),
                reading.getTimestamp()
        );
    }

    @Override
    public String getStatus() {
        TemperatureReading reading = current();
        String message = switch (reading.getStatus()) {
            case "NORMAL" -> "Temperature optimal for sunflower growth";
            case "WARNING" -> "Temperature approaching critical levels";
            default -> "ALERT: Temperature outside safe range!";
        };

        return String.format(Locale.ROOT,
                "{\"status\":\"%s\", \"message\":\"%s\", \"airTemp\":%.2f, \"soilTemp\":%.2f}",
                reading.getStatus(),
                message,
                reading.getAirTemperature(),
                reading.getSoilTemperature()
        );
    }

    @Override
    public String getHistory(int count) {
        try {
            List<TemperatureReading> readings = db.getRecent(count);
            return readings.stream()
                    .map(r -> String.format(Locale.ROOT,
                            "{\"id\":%d, \"airTemp\":%.2f, \"soilTemp\":%.2f, \"status\":\"%s\", \"timestamp\":\"%s\"}",
                            r.getId(), r.getAirTemperature(), r.getSoilTemperature(),
                            r.getStatus(), r.getTimestamp()))
                    .collect(Collectors.joining(",", "[", "]"));
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    @Override
    public double getAirTemperature() {
        return current().getAirTemperature();
    }

    @Override
    public double getSoilTemperature() {
        return current().getSoilTemperature();
    }

    @Override
    public String simulateReadings(int count) {
        try {
            return "{\"message\":\"Simulated " + sensor.simulatePast(count) + " temperature readings\"}";
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    @Override
    public String ping() {
        return "Temperature Service is running! 🌡️";
    }

    private TemperatureReading current() {
        try {
            return sensor.current();
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    private static WebServiceException databaseUnavailable(SQLException e) {
        System.err.println("❌ Database error: " + Database.reason(e));
        return new WebServiceException("The database is not available right now");
    }
}
