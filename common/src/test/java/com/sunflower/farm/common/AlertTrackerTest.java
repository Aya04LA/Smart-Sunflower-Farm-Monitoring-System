package com.sunflower.farm.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AlertTrackerTest {

    private final List<Alert> sent = new ArrayList<>();
    private boolean kafkaDown = false;
    private final List<String> attemptedIds = new ArrayList<>();

    private final AlertTracker tracker = new AlertTracker("PH", "PH-001", alert -> {
        attemptedIds.add(alert.getId());
        if (kafkaDown) {
            throw new IllegalStateException("no broker");
        }
        sent.add(alert);
    }, Runnable::run);

    private void observe(String... statuses) {
        for (String status : statuses) {
            tracker.observe(status, 4.9, "Soil pH is 4.90", "Add lime", LocalDateTime.now());
        }
    }

    @Test
    void oneAlertPerIncidentAndOneWhenItIsOver() {
        observe("NORMAL");
        sent.clear();

        observe("WARNING", "CRITICAL", "CRITICAL", "CRITICAL", "WARNING", "NORMAL", "CRITICAL");

        assertEquals(List.of(false, true, false), sent.stream().map(Alert::isResolved).toList());
        assertEquals("Add lime", sent.get(0).getRecommendation());
        assertNotEquals(sent.get(0).getId(), sent.get(2).getId());
    }

    @Test
    void firstReadingAfterARestartClosesOldAlerts() {
        observe("NORMAL");
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).isResolved());
    }

    @Test
    void undeliveredAlertIsRetriedWithTheSameId() {
        kafkaDown = true;
        observe("CRITICAL", "CRITICAL");
        kafkaDown = false;
        observe("CRITICAL", "CRITICAL");

        assertEquals(1, sent.size());
        assertEquals(3, attemptedIds.size());
        assertEquals(1, attemptedIds.stream().distinct().count());
    }

    @Test
    void alertSurvivesTheTripThroughJson() {
        observe("CRITICAL");
        Alert before = sent.get(0);
        Alert after = AlertPublisher.fromJson(AlertPublisher.toJson(before));
        assertEquals(before.toString(), after.toString());
        assertEquals(before.isResolved(), after.isResolved());
    }
}
