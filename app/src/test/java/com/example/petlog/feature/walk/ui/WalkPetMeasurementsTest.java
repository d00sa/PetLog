package com.example.petlog.feature.walk.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class WalkPetMeasurementsTest {
    @Test
    public void prefersProfileStrideAndKeepsWeight() {
        WalkPetMeasurements values = WalkPetMeasurements.resolve(42, 75, 8.5);

        assertEquals(Integer.valueOf(42), values.strideCm);
        assertEquals(Double.valueOf(8.5), values.weightKg);
        assertEquals(WalkPetMeasurements.StrideSource.PROFILE, values.strideSource);
    }

    @Test
    public void usesSizeDefaultWhenProfileStrideIsMissingOrInvalid() {
        for (Integer profileStride : new Integer[]{null, 0}) {
            WalkPetMeasurements values = WalkPetMeasurements.resolve(profileStride, 75, null);

            assertEquals(Integer.valueOf(75), values.strideCm);
            assertNull(values.weightKg);
            assertEquals(WalkPetMeasurements.StrideSource.SIZE_DEFAULT, values.strideSource);
        }
    }

    @Test
    public void keepsValidWeightWhenStrideIsUnavailable() {
        WalkPetMeasurements values = WalkPetMeasurements.resolve(null, null, 8.5);

        assertNull(values.strideCm);
        assertEquals(Double.valueOf(8.5), values.weightKg);
        assertEquals(WalkPetMeasurements.StrideSource.UNAVAILABLE, values.strideSource);
    }
}
