package com.sunflower.farm;

import com.sunflower.farm.common.AlertPublisher;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import com.sunflower.farm.common.SensorLoop;
import org.glassfish.grizzly.http.server.HttpServer;
import org.glassfish.jersey.grizzly2.httpserver.GrizzlyHttpServerFactory;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.jackson.JacksonFeature;

import java.net.URI;
import java.util.Random;

/**
 * Main server class for the Humidity Monitoring Service
 * This starts the REST API server on port 8081
 */
public class HumidityServer {

    // Base URI the Grizzly HTTP server will listen on
    public static final String BASE_URI = "http://localhost:8081/api/";

    /**
     * Starts Grizzly HTTP server exposing the REST API of one sensor
     */
    public static HttpServer startServer(URI uri, HumiditySensor sensor, DatabaseManager db) {
        final ResourceConfig rc = new ResourceConfig()
                .register(new HumidityResource(sensor, db))
                .register(DatabaseErrorMapper.class)
                .register(JacksonConfig.class)
                .register(JacksonFeature.class);  // Enable JSON support

        return GrizzlyHttpServerFactory.createHttpServer(uri, rc);
    }

    /**
     * Main method to start the server
     */
    public static void main(String[] args) throws InterruptedException {
        Database database = Database.fromEnvironment();
        DatabaseManager db = new DatabaseManager(database);
        HumiditySensor sensor = new HumiditySensor(db,
                new AlertTracker("HUMIDITY", HumiditySensor.SENSOR_ID, new AlertPublisher()), new Random());
        startServer(URI.create(BASE_URI), sensor, db);

        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("🌻 Sunflower Farm - Humidity Monitoring Service");
        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("✅ Server started successfully!");
        System.out.println("📍 Base URL: " + BASE_URI);
        System.out.println();
        System.out.println("Available Endpoints:");
        System.out.println("  GET  " + BASE_URI + "humidity/current      - Get current reading");
        System.out.println("  GET  " + BASE_URI + "humidity/all          - Get stored readings (max 1000)");
        System.out.println("  GET  " + BASE_URI + "humidity/status       - Get sensor status");
        System.out.println("  GET  " + BASE_URI + "humidity/history/{n}  - Get last N readings");
        System.out.println("  POST " + BASE_URI + "humidity/reading      - Add manual reading");
        System.out.println("  POST " + BASE_URI + "humidity/simulate/{n} - Fill in the last N minutes");
        System.out.println("  DELETE " + BASE_URI + "humidity/clear      - Clear all readings");
        System.out.println();
        System.out.println("📊 Optimal Sunflower Conditions:");
        System.out.println("  • Soil Moisture: 60-80%");
        System.out.println("  • Air Humidity: 40-70%");
        System.out.println();
        System.out.println("Press CTRL+C to stop the server...");
        System.out.println("════════════════════════════════════════════════════════════");

        database.reportStatus();
        SensorLoop.start(sensor::sample);

        // Keep server running
        Thread.currentThread().join();
    }
}
