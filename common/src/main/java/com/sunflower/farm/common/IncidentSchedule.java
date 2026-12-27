package com.sunflower.farm.common;

import java.util.Random;

/**
 * Decides when something goes wrong on the simulated farm: for each sensor about every
 * 200 readings (half an hour at the default interval), and then for a few readings in a row.
 */
public class IncidentSchedule {

    static final double CHANCE_PER_READING = 0.005;
    private static final int MIN_LENGTH = 6;
    private static final int EXTRA_LENGTH = 5;

    private int remaining;

    public boolean next(Random random) {
        if (remaining > 0) {
            remaining--;
        } else if (random.nextDouble() < CHANCE_PER_READING) {
            remaining = MIN_LENGTH + random.nextInt(EXTRA_LENGTH);
        }
        return remaining > 0;
    }
}
