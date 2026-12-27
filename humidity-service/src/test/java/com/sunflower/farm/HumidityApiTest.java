package com.sunflower.farm;

import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import org.glassfish.grizzly.http.server.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Talks to the real REST server over HTTP. */
class HumidityApiTest {

    private final List<Alert> alerts = new ArrayList<>();
    private HttpServer server;
    private String base;
    private DatabaseManager db;

    private void start(Database database) throws Exception {
        try (ServerSocket free = new ServerSocket(0)) {
            base = "http://localhost:" + free.getLocalPort() + "/api/";
        }
        db = new DatabaseManager(database);
        HumiditySensor sensor = new HumiditySensor(db,
                new AlertTracker("HUMIDITY", HumiditySensor.SENSOR_ID, alerts::add, Runnable::run), new Random(1));
        server = HumidityServer.startServer(URI.create(base), sensor, db);
    }

    @AfterEach
    void stop() {
        server.shutdownNow();
    }

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        HttpRequest.BodyPublisher content = body == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body);
        // HTTP/1.1: this server does not understand the HTTP/2 upgrade that Java offers by default
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build().send(HttpRequest.newBuilder(URI.create(base + "humidity/" + path))
                .header("Content-Type", "application/json").method(method, content).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void criticalReadingEnteredByHandIsSavedAndRaisesAnAlert() throws Exception {
        start(TestDatabase.create());
        HttpResponse<String> response = call("POST", "reading",
                "{\"soilMoisture\":20,\"airHumidity\":50,\"status\":\"NORMAL\",\"timestamp\":\"2099-01-01T00:00:00\"}");

        assertEquals(201, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"CRITICAL\""), response.body());
        assertFalse(response.body().contains("2099"), "the client must not choose the time");
        assertEquals("CRITICAL", db.getRecent(1).get(0).getStatus());
        assertEquals(1, alerts.size());
        assertEquals("Irrigate now", alerts.get(0).getRecommendation());
    }

    @Test
    void invalidReadingsAreRejectedAndNotSaved() throws Exception {
        start(TestDatabase.create());
        for (String body : new String[]{"{}", "null", "", "{\"soilMoisture\":-500,\"airHumidity\":50}",
                "{\"soilMoisture\":50,\"airHumidity\":1e300}", "{\"soilMoisture\":\"NaN\",\"airHumidity\":50}", "{oops"}) {
            assertEquals(400, call("POST", "reading", body).statusCode(), body);
        }
        assertTrue(db.getRecent(10).isEmpty());
    }

    @Test
    void readingDataDoesNotStoreAnything() throws Exception {
        start(TestDatabase.create());
        call("GET", "current", null); // the very first call takes the first reading
        String first = call("GET", "current", null).body();
        assertEquals(first, call("GET", "current", null).body());
        assertEquals(1, db.getRecent(10).size());
        assertEquals(405, call("GET", "simulate/5", null).statusCode());
        assertTrue(first.matches(".*\"timestamp\":\"\\d{4}-\\d{2}-\\d{2}T.*"), first);
    }

    @Test
    void databaseFailureIsNotReportedAsSuccess() throws Exception {
        start(new Database("jdbc:h2:mem:empty", "sa", "")); // no tables
        assertEquals(503, call("POST", "reading", "{\"soilMoisture\":70,\"airHumidity\":50}").statusCode());
        assertEquals(503, call("GET", "all", null).statusCode());
    }
}
