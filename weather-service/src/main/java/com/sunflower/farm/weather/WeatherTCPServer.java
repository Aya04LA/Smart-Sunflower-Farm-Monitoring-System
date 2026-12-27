package com.sunflower.farm.weather;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sunflower.farm.common.AlertPublisher;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import com.sunflower.farm.common.LocalDateTimeAdapter;
import com.sunflower.farm.common.SensorLoop;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * TCP Socket Server for Weather Monitoring
 * This is raw socket programming - the lowest level!
 */
public class WeatherTCPServer {

    private static final int PORT = 9090;
    static final int MAX_CLIENTS = 50;
    static final int MAX_COMMAND_LENGTH = 200;
    private static final int IDLE_TIMEOUT_MS = 5 * 60 * 1000;

    private static final Gson gson = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeAdapter())
            .create();  // No pretty printing: one line is one response

    private final WeatherSensor sensor;
    private final DatabaseManager db;

    public WeatherTCPServer(WeatherSensor sensor, DatabaseManager db) {
        this.sensor = sensor;
        this.db = db;
    }

    public static void main(String[] args) {
        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("🌤️  Sunflower Farm - Weather Station (TCP Socket)");
        System.out.println("════════════════════════════════════════════════════════════");

        // Accepts connections from this computer only, like the other services
        try (ServerSocket serverSocket = new ServerSocket(PORT, 50, InetAddress.getLoopbackAddress())) {
            System.out.println("✅ TCP Server started successfully!");
            System.out.println("📍 Listening on port: " + PORT);
            System.out.println();
            System.out.println("Available Commands (send via TCP client):");
            System.out.println("  • CURRENT     - Get current weather reading");
            System.out.println("  • STATUS      - Get weather status");
            System.out.println("  • HISTORY:N   - Get last N readings (e.g., HISTORY:5)");
            System.out.println("  • ALL         - Get stored readings (max 1000)");
            System.out.println("  • SIMULATE:N  - Simulate N readings (e.g., SIMULATE:10)");
            System.out.println("  • FORECAST    - Get weather forecast recommendation");
            System.out.println("  • PING        - Health check");
            System.out.println();
            System.out.println("📊 Optimal Sunflower Weather:");
            System.out.println("  • Sunlight: 6-8 hours/day");
            System.out.println("  • Wind: < 40 km/h");
            System.out.println("  • Rainfall: < 50 mm");
            System.out.println();
            System.out.println("Waiting for client connections...");
            System.out.println("════════════════════════════════════════════════════════════");

            Database database = Database.fromEnvironment();
            DatabaseManager db = new DatabaseManager(database);
            WeatherSensor sensor = new WeatherSensor(db,
                    new AlertTracker("WEATHER", WeatherSensor.SENSOR_ID, new AlertPublisher()), new Random());
            database.reportStatus();
            SensorLoop.start(sensor::sample);

            new WeatherTCPServer(sensor, db).serve(serverSocket);

        } catch (IOException e) {
            System.err.println("❌ Server error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Accept clients until the socket is closed. Each one gets its own thread, up to MAX_CLIENTS.
     */
    void serve(ServerSocket serverSocket) throws IOException {
        ExecutorService clients = new ThreadPoolExecutor(0, MAX_CLIENTS, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
        try {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                try {
                    clients.execute(() -> handleClient(clientSocket));
                } catch (RejectedExecutionException e) {
                    System.err.println("⚠️ Client turned away: already serving " + MAX_CLIENTS);
                    clientSocket.close();
                }
            }
        } finally {
            clients.shutdownNow();
        }
    }

    /**
     * Handle individual client connection
     */
    private void handleClient(Socket clientSocket) {
        System.out.println("🔌 New client connected: " + clientSocket.getInetAddress());
        try (
                clientSocket;
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter out = new PrintWriter(clientSocket.getOutputStream(), true, StandardCharsets.UTF_8)
        ) {
            clientSocket.setSoTimeout(IDLE_TIMEOUT_MS);
            String command;
            while ((command = readCommand(in)) != null) {
                out.println(processCommand(command));
            }
        } catch (CommandTooLongException e) {
            System.err.println("⚠️ Client disconnected: command longer than " + MAX_COMMAND_LENGTH + " characters");
        } catch (SocketTimeoutException e) {
            System.out.println("🔌 Client disconnected: idle for too long");
            return;
        } catch (IOException e) {
            System.err.println("❌ Client handler error: " + e.getMessage());
        }
        System.out.println("🔌 Client disconnected");
    }

    static class CommandTooLongException extends IOException {
    }

    /**
     * Like readLine(), but with a limit: readLine() would keep collecting a line that never ends
     * until the server runs out of memory.
     */
    static String readCommand(Reader in) throws IOException {
        StringBuilder line = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                return line.toString();
            }
            if (line.length() == MAX_COMMAND_LENGTH) {
                throw new CommandTooLongException();
            }
            line.append((char) c);
        }
        return line.isEmpty() ? null : line.toString();
    }

    /**
     * Process client commands
     */
    String processCommand(String command) {
        command = command.trim().toUpperCase(Locale.ROOT);

        try {
            if (command.equals("CURRENT")) {
                return handleCurrentReading();
            } else if (command.equals("STATUS")) {
                return handleStatus();
            } else if (command.startsWith("HISTORY:")) {
                int count = parseCount(command);
                return handleHistory(count);
            } else if (command.equals("ALL")) {
                return handleAllReadings();
            } else if (command.startsWith("SIMULATE:")) {
                int count = parseCount(command);
                return handleSimulate(count);
            } else if (command.equals("FORECAST")) {
                return handleForecast();
            } else if (command.equals("PING")) {
                return gson.toJson(new Response("SUCCESS", "Weather Station is running! 🌤️"));
            } else {
                return gson.toJson(new Response("ERROR", "Unknown command: " + command));
            }
        } catch (IllegalArgumentException e) {
            return gson.toJson(new Response("ERROR", e.getMessage()));
        } catch (SQLException e) {
            System.err.println("❌ Database error: " + Database.reason(e));
            return gson.toJson(new Response("ERROR", "The database is not available right now"));
        }
    }

    /** The N in HISTORY:N and SIMULATE:N. */
    private static int parseCount(String command) {
        String number = command.substring(command.indexOf(':') + 1).trim();
        if (!number.matches("[0-9]{1,4}") || Integer.parseInt(number) < 1 || Integer.parseInt(number) > Database.MAX_ROWS) {
            throw new IllegalArgumentException("Give a number from 1 to " + Database.MAX_ROWS + ", for example HISTORY:5");
        }
        return Integer.parseInt(number);
    }

    private String handleCurrentReading() throws SQLException {
        return gson.toJson(new Response("SUCCESS", "Current reading retrieved", sensor.current()));
    }

    private String handleStatus() throws SQLException {
        WeatherReading latest = sensor.current();
        String message = switch(latest.getStatus()) {
            case "NORMAL" -> "Weather conditions optimal for sunflowers";
            case "WARNING" -> "Weather conditions need monitoring";
            default -> "ALERT: Severe weather conditions!";
        };

        StatusResponse status = new StatusResponse(
                latest.getStatus(),
                message,
                latest.getWeatherCondition(),
                latest.getWindSpeed(),
                latest.getRainfall(),
                latest.getSunlightHours()
        );

        return gson.toJson(new Response("SUCCESS", message, status));
    }

    private String handleHistory(int count) throws SQLException {
        List<WeatherReading> readings = db.getRecent(count);
        return gson.toJson(new Response("SUCCESS", "Retrieved " + readings.size() + " readings", readings));
    }

    private String handleAllReadings() throws SQLException {
        List<WeatherReading> readings = db.getRecent(Database.MAX_ROWS);
        return gson.toJson(new Response("SUCCESS", "Retrieved " + readings.size() + " readings (max " + Database.MAX_ROWS + ")", readings));
    }

    private String handleSimulate(int count) throws SQLException {
        return gson.toJson(new Response("SUCCESS", "Simulated " + sensor.simulatePast(count) + " readings"));
    }

    private String handleForecast() throws SQLException {
        List<WeatherReading> recent = db.getRecent(3);
        if (recent.isEmpty()) {
            return gson.toJson(new Response("SUCCESS", "No readings yet, so no forecast"));
        }

        double avgSunlight = recent.stream().mapToDouble(WeatherReading::getSunlightHours).average().orElse(0);
        double avgWind = recent.stream().mapToDouble(WeatherReading::getWindSpeed).average().orElse(0);
        double avgRain = recent.stream().mapToDouble(WeatherReading::getRainfall).average().orElse(0);

        String forecast = String.format(Locale.ROOT,
                "Based on recent data:\n" +
                        "- Average Sunlight: %.1f hours (Target: 6-8 hours)\n" +
                        "- Average Wind: %.1f km/h (Target: < 40 km/h)\n" +
                        "- Average Rainfall: %.1f mm (Target: < 50 mm)\n\n",
                avgSunlight, avgWind, avgRain
        );

        if (avgSunlight < 6) {
            forecast += "⚠️ Low sunlight exposure. Consider field positioning.\n";
        }
        if (avgWind > 40) {
            forecast += "⚠️ High wind speeds. Install windbreaks to protect plants.\n";
        }
        if (avgRain > 50) {
            forecast += "⚠️ Excessive rainfall. Ensure proper drainage.\n";
        }
        if (avgSunlight >= 6 && avgSunlight <= 8 && avgWind <= 40 && avgRain <= 50) {
            forecast += "✅ Weather conditions are ideal for sunflowers!";
        }

        return gson.toJson(new Response("SUCCESS", forecast));
    }

    // Response classes
    static class Response {
        String status;
        String message;
        Object data;

        Response(String status, String message) {
            this.status = status;
            this.message = message;
        }

        Response(String status, String message, Object data) {
            this.status = status;
            this.message = message;
            this.data = data;
        }
    }

    static class StatusResponse {
        String status;
        String message;
        String condition;
        double windSpeed;
        double rainfall;
        double sunlightHours;

        StatusResponse(String status, String message, String condition,
                       double windSpeed, double rainfall, double sunlightHours) {
            this.status = status;
            this.message = message;
            this.condition = condition;
            this.windSpeed = windSpeed;
            this.rainfall = rainfall;
            this.sunlightHours = sunlightHours;
        }
    }
}
