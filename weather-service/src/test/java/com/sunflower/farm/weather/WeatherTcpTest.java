package com.sunflower.farm.weather;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Talks to the real server over a socket. */
class WeatherTcpTest {

    private ServerSocket serverSocket;
    private final List<Socket> open = new ArrayList<>();

    private void start(Database database) throws Exception {
        DatabaseManager db = new DatabaseManager(database);
        WeatherSensor sensor = new WeatherSensor(db,
                new AlertTracker("WEATHER", "WEATHER-001", alert -> { }, Runnable::run), new Random(1));
        ServerSocket socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        serverSocket = socket;
        Thread thread = new Thread(() -> {
            try {
                new WeatherTCPServer(sensor, db).serve(socket);
            } catch (IOException e) {
                // closed at the end of the test
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    @BeforeEach
    void startWithDatabase() throws Exception {
        start(TestDatabase.create());
    }

    @AfterEach
    void stop() throws Exception {
        for (Socket socket : open) {
            socket.close();
        }
        serverSocket.close();
    }

    private Socket connect() throws IOException {
        Socket socket = new Socket(InetAddress.getLoopbackAddress(), serverSocket.getLocalPort());
        socket.setSoTimeout(5000);
        open.add(socket);
        return socket;
    }

    private static String send(Socket socket, String command) throws IOException {
        socket.getOutputStream().write((command + "\n").getBytes(StandardCharsets.UTF_8));
        return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void commandsAreAnsweredWithOneLineOfJson() throws Exception {
        Socket socket = connect();
        assertEquals("SUCCESS", json(send(socket, "simulate:5\r")).get("status").getAsString());
        assertEquals(3, json(send(socket, "HISTORY:3")).getAsJsonArray("data").size());
        assertTrue(json(send(socket, "CURRENT")).getAsJsonObject("data").has("windSpeed"));
        assertEquals("SUCCESS", json(send(socket, "FORECAST")).get("status").getAsString());
    }

    @Test
    void badCommandsGetAnErrorAndTheConnectionStaysUsable() throws Exception {
        Socket socket = connect();
        for (String bad : new String[]{"", "DANCE", "HISTORY:", "HISTORY:-1", "HISTORY:abc", "SIMULATE:99999999999", "SIMULATE:1001"}) {
            assertEquals("ERROR", json(send(socket, bad)).get("status").getAsString(), bad);
        }
        assertEquals("SUCCESS", json(send(socket, "PING")).get("status").getAsString());
    }

    @Test
    void aLineThatNeverEndsIsCutOff() {
        Reader endless = new Reader() {
            int served = 0;

            @Override
            public int read(char[] buffer, int offset, int length) {
                java.util.Arrays.fill(buffer, offset, offset + length, 'A');
                served += length;
                assertTrue(served < 100_000, "kept reading");
                return length;
            }

            @Override
            public void close() {
            }
        };
        assertThrows(WeatherTCPServer.CommandTooLongException.class, () -> WeatherTCPServer.readCommand(endless));
    }

    @Test
    void tooManyClientsAreTurnedAwayAndThereIsRoomAgainAfterwards() throws Exception {
        for (int i = 0; i < WeatherTCPServer.MAX_CLIENTS; i++) {
            assertNotNull(send(connect(), "PING"));
        }
        String answer;
        try {
            answer = send(connect(), "PING");
        } catch (IOException e) {
            answer = null; // connection reset
        }
        assertNull(answer);

        open.remove(0).close();
        long deadline = System.currentTimeMillis() + 5000;
        while (true) {
            try {
                if (send(connect(), "PING") != null) {
                    return;
                }
            } catch (IOException e) {
                // the freed place is not ready yet
            }
            assertTrue(System.currentTimeMillis() < deadline, "no room after a client left");
            Thread.sleep(20);
        }
    }

    @Test
    void databaseFailureIsAnError() throws Exception {
        stop();
        start(new Database("jdbc:h2:mem:none", "sa", ""));
        JsonObject answer = json(send(connect(), "ALL"));
        assertEquals("ERROR", answer.get("status").getAsString());
        assertEquals("The database is not available right now", answer.get("message").getAsString());
    }
}
