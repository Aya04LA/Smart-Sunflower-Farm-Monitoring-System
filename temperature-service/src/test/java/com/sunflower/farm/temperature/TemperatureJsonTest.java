package com.sunflower.farm.temperature;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sunflower.farm.common.AlertTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TemperatureJsonTest {

    private final Locale before = Locale.getDefault();

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(before);
    }

    @Test
    void answersAreValidJsonOnAFrenchComputer() throws Exception {
        Locale.setDefault(Locale.FRANCE);
        DatabaseManager db = new DatabaseManager(TestDatabase.create());
        TemperatureSensor sensor = new TemperatureSensor(db,
                new AlertTracker("TEMPERATURE", "TEMP-001", alert -> { }, Runnable::run), new Random(1));
        TemperatureServiceImpl service = new TemperatureServiceImpl(sensor, db);

        JsonObject current = JsonParser.parseString(service.getCurrentReading()).getAsJsonObject();
        assertEquals(service.getAirTemperature(), current.get("airTemperature").getAsDouble(), 0.01);
        assertEquals("NORMAL", JsonParser.parseString(service.getStatus()).getAsJsonObject().get("status").getAsString());
        service.simulateReadings(4);
        assertEquals(3, JsonParser.parseString(service.getHistory(3)).getAsJsonArray().size());
    }
}
