package com.example.petlog.feature.walk.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class WalkPetEstimateTest {
    @Test
    public void countsBothFrontPawsUsingEachPetsStride() {
        WalkPetEstimate shortStride = WalkPetEstimate.fromDistance(1_000, 40, null);
        WalkPetEstimate longStride = WalkPetEstimate.fromDistance(1_000, 50, null);

        assertEquals(Long.valueOf(5_000), shortStride.steps);
        assertEquals(Long.valueOf(4_000), longStride.steps);
        assertNull(shortStride.caloriesKcal);
    }

    @Test
    public void roundsAfterCountingBothPaws() {
        assertEquals(Long.valueOf(0), WalkPetEstimate.fromDistance(0.124, 50, null).steps);
        assertEquals(Long.valueOf(1), WalkPetEstimate.fromDistance(0.125, 50, null).steps);
    }

    @Test
    public void distinguishesZeroDistanceFromMissingStride() {
        assertEquals(Long.valueOf(0), WalkPetEstimate.fromDistance(0, 50, null).steps);
        assertNull(WalkPetEstimate.fromDistance(0, null, null).steps);
        assertNull(WalkPetEstimate.fromDistance(100, 0, null).steps);
    }

    @Test
    public void estimatesCaloriesByWeightEvenWithoutStride() {
        assertEquals(5.04, WalkPetEstimate.fromDistance(1_000, null, 8.0).caloriesKcal, 0.0001);
        assertEquals(7.56, WalkPetEstimate.fromDistance(1_000, 50, 12.0).caloriesKcal, 0.0001);
    }

    @Test
    public void distinguishesZeroDistanceFromMissingOrInvalidWeight() {
        assertEquals(0.0, WalkPetEstimate.fromDistance(0, 50, 8.0).caloriesKcal, 0.0001);
        assertNull(WalkPetEstimate.fromDistance(0, 50, null).caloriesKcal);
        assertNull(WalkPetEstimate.fromDistance(1_000, 50, 0.0).caloriesKcal);
    }
}
