package com.sunflower.farm.temperature;

import com.sunflower.farm.common.AlertPublisher;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import com.sunflower.farm.common.SensorLoop;
import jakarta.xml.ws.Endpoint;

import java.util.Random;

/**
 * SOAP Web Service Server for Temperature Monitoring
 * This publishes the SOAP service on port 8085
 */
public class TemperatureServer {

    private static final String URL = "http://localhost:8085/temperature";

    public static void main(String[] args) {
        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("🌡️  Sunflower Farm - Temperature Monitoring Service (SOAP)");
        System.out.println("════════════════════════════════════════════════════════════");

        try {
            Database database = Database.fromEnvironment();
            DatabaseManager db = new DatabaseManager(database);
            TemperatureSensor sensor = new TemperatureSensor(db,
                    new AlertTracker("TEMPERATURE", TemperatureSensor.SENSOR_ID, new AlertPublisher()), new Random());

            // Publish the SOAP service
            Endpoint.publish(URL, new TemperatureServiceImpl(sensor, db));

            System.out.println("✅ SOAP Service started successfully!");
            System.out.println("📍 WSDL URL: " + URL + "?wsdl");
            System.out.println("📍 Endpoint: " + URL);
            System.out.println();
            System.out.println("Available SOAP Operations:");
            System.out.println("  • getCurrentReading()    - Get current temperature");
            System.out.println("  • getStatus()            - Get sensor status");
            System.out.println("  • getAirTemperature()    - Get air temperature only");
            System.out.println("  • getSoilTemperature()   - Get soil temperature only");
            System.out.println("  • getHistory(count)      - Get last N readings");
            System.out.println("  • simulateReadings(count) - Generate test data");
            System.out.println("  • ping()                 - Health check");
            System.out.println();
            System.out.println("📊 Optimal Sunflower Temperature:");
            System.out.println("  • Air Temperature: 20-30°C");
            System.out.println("  • Soil Temperature: 15-25°C");
            System.out.println();
            System.out.println("💡 Test with SoapUI or create a SOAP client");
            System.out.println("Press CTRL+C to stop the server...");
            System.out.println("════════════════════════════════════════════════════════════");

            database.reportStatus();
            SensorLoop.start(sensor::sample);

            // Keep server running
            Thread.currentThread().join();

        } catch (Exception e) {
            System.err.println("❌ Failed to start SOAP service");
            e.printStackTrace();
        }
    }
}
