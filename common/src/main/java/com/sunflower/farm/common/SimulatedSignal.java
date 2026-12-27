package com.sunflower.farm.common;

import java.util.Random;

/**
 * One made-up measurement (for example soil moisture). It wanders around its normal value,
 * and during an incident it drifts towards its incident value and back again afterwards.
 */
public class SimulatedSignal {

    private final double normal;
    private final double incident;
    private final double noise;
    private final double min;
    private final double max;
    private double value;

    public SimulatedSignal(double normal, double incident, double noise, double min, double max) {
        this.normal = normal;
        this.incident = incident;
        this.noise = noise;
        this.min = min;
        this.max = max;
        this.value = normal;
    }

    public double next(boolean duringIncident, Random random) {
        double target = duringIncident ? incident : normal;
        value += (target - value) * 0.35 + random.nextGaussian() * noise;
        value = Math.max(min, Math.min(max, value));
        return value;
    }

    /** Continues from a value that was entered by hand, drifting back to normal from there. */
    public void continueFrom(double enteredValue) {
        value = Math.max(min, Math.min(max, enteredValue));
    }
}
