package com.example.petlog.feature.walk.ui;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.feature.pet.ui.PetCatalog;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class WalkPetMeasurementsStorageTest {
    @Test
    public void keepsFinalEstimatesByPetAfterSessionIsCleared() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            WalkRepository repository = WalkRepository.getInstance();
            Map<String, WalkPetMeasurements> pets = new LinkedHashMap<>();
            pets.put("first", WalkPetMeasurements.resolve(40, null, 8.5));
            pets.put("second", WalkPetMeasurements.resolve(50, null, null));
            pets.put("unknown", WalkPetMeasurements.resolve(null, null, null));
            repository.startTimeRecording(Arrays.asList("first", "second", "unknown"), pets);
            try {
                // 첫 구간을 따로 반올림해 더하면 2걸음이 될 수 있지만 누적 거리는 1걸음이다.
                repository.addDistance(0.125);
                repository.addDistance(0.125);
                assertEquals(Long.valueOf(1), repository.getActivePetEstimates().get("second").steps);
                repository.addDistance(999.75);
                repository.stopTimeRecording();

                assertTrue(repository.getActivePetEstimates().isEmpty());
                Map<String, WalkPetEstimate> results =
                        repository.getCompletedRecord().getValue().getPetEstimates();
                assertEquals(Long.valueOf(5_000), results.get("first").steps);
                assertEquals(Long.valueOf(4_000), results.get("second").steps);
                assertNull(results.get("unknown").steps);
                assertEquals(5.355, results.get("first").caloriesKcal, 0.0001);
                assertNull(results.get("second").caloriesKcal);
            } finally {
                repository.stopTimeRecording();
                repository.discardCompletedRecord();
            }
        });
    }

    @Test
    public void tracksSeparateSnapshotsForSelectedPets() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Integer mediumStride = PetCatalog.defaultDogStrideCm(context, "medium", "dog", null);
        assertEquals(Integer.valueOf(75), mediumStride);
        assertNull(PetCatalog.defaultDogStrideCm(context, "medium", "cat", null));

        WalkPetMeasurements first = WalkPetMeasurements.resolve(42, mediumStride, 8.5);
        WalkPetMeasurements second = WalkPetMeasurements.resolve(null, mediumStride, null);
        Map<String, WalkPetMeasurements> received = new LinkedHashMap<>();
        received.put("first", WalkPetMeasurements.fromBundle(first.toBundle()));
        received.put("second", WalkPetMeasurements.fromBundle(second.toBundle()));

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            WalkRepository repository = WalkRepository.getInstance();
            repository.startTimeRecording(Arrays.asList("first", "second"), received);
            try {
                received.clear();
                Map<String, WalkPetMeasurements> stored = repository.getActivePetMeasurements();
                assertEquals(2, stored.size());
                assertEquals(Integer.valueOf(42), stored.get("first").strideCm);
                assertEquals(Double.valueOf(8.5), stored.get("first").weightKg);
                assertEquals(WalkPetMeasurements.StrideSource.PROFILE, stored.get("first").strideSource);
                assertEquals(Integer.valueOf(75), stored.get("second").strideCm);
                assertNull(stored.get("second").weightKg);
                assertEquals(WalkPetMeasurements.StrideSource.SIZE_DEFAULT, stored.get("second").strideSource);
            } finally {
                repository.stopTimeRecording();
                repository.discardCompletedRecord();
            }
            assertTrue(repository.getActivePetMeasurements().isEmpty());
        });
    }
}
