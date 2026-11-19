package com.example.petlog.feature.care.ui;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.UUID;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Category;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Period;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Pet;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Routine;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Schedule;

public class CareLocalStoreTest {
    @Test
    public void frequentlyUsedRoutineTimesReplaceDefaultsWithoutDuplicates() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String testFile = "routine-time-test-" + UUID.randomUUID();
        Context isolated = new ContextWrapper(context) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences(testFile, mode);
            }
        };
        LocalTime morning = LocalTime.of(8, 30);
        LocalTime afternoon = LocalTime.of(16, 0);
        LocalTime evening = LocalTime.of(19, 30);
        LocalTime custom = LocalTime.of(21, 15);
        try {
            assertEquals(Arrays.asList(morning, afternoon, evening),
                    CareRoutineTimeHistory.suggestions(isolated));
            CareRoutineTimeHistory.record(isolated, morning);
            assertEquals(Arrays.asList(morning, afternoon, evening),
                    CareRoutineTimeHistory.suggestions(isolated));
            CareRoutineTimeHistory.record(isolated, custom);
            CareRoutineTimeHistory.record(isolated, custom);
            CareRoutineTimeHistory.record(isolated, null);
            assertEquals(Arrays.asList(custom, morning, afternoon),
                    CareRoutineTimeHistory.suggestions(isolated));
        } finally {
            context.deleteSharedPreferences(testFile);
        }
    }

    @Test
    public void routinesChecksSchedulesAndPetSelectionSurviveReload() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = Files.createTempDirectory(context.getCacheDir().toPath(), "care-store").toFile();
        File file = new File(directory, "care.json");
        try {
            CareLocalStore store = new CareLocalStore(file);
            assertNull(store.load());
            CareLocalStore.State state = new CareLocalStore.State();
            Pet first = new Pet("첫째");
            Routine routine = new Routine(Category.WALK, "아침 야외배변", "문자와 이모지 🐾",
                    Period.WEEKLY, 5);
            LocalDate sunday = LocalDate.of(2026, 11, 8);
            routine.complete(sunday);
            routine.complete(sunday);
            first.routines.add(routine);
            first.schedules.add(new Schedule(Category.GROOMING, "월말 미용", "",
                    LocalDate.of(2026, 1, 31), true));
            state.pets.add(first);
            state.pets.add(new Pet("둘째"));
            state.selectedPet = 1;
            store.save(state);

            // 새 저장소 인스턴스로 파일을 읽어 앱 메모리와 독립적인 복원을 확인합니다.
            CareLocalStore.State restored = new CareLocalStore(file).load();
            assertNotNull(restored);
            assertEquals(1, restored.selectedPet);
            assertTrue(restored.pets.get(1).routines.isEmpty());
            Routine loaded = restored.pets.get(0).routines.get(0);
            assertEquals("아침 야외배변", loaded.title);
            assertEquals("문자와 이모지 🐾", loaded.note);
            assertEquals(2, loaded.count(sunday));
            assertEquals(0, loaded.count(sunday.plusDays(1)));
            assertEquals(LocalDate.of(2026, 2, 28),
                    restored.pets.get(0).schedules.get(0).nextDate(LocalDate.of(2026, 2, 1)));
            loaded.undo(sunday);
            store.save(restored);
            assertEquals(1, new CareLocalStore(file).load().pets.get(0).routines.get(0).count(sunday));

            Routine daily = new Routine(Category.FOOD, "영양제", "", Period.DAILY, 1);
            daily.complete(sunday);
            daily.complete(sunday);
            assertEquals(1, daily.count(sunday));
            assertEquals(0, daily.count(sunday.plusDays(1)));
        } finally {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(new File(file + ".bak").toPath());
            Files.deleteIfExists(new File(file + ".new").toPath());
            Files.delete(directory.toPath());
        }
    }

    @Test
    public void invalidStorageIsReportedWithoutOverwritingIt() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File file = File.createTempFile("care-corrupt", ".json", context.getCacheDir());
        String corrupt = "{broken";
        try {
            Files.write(file.toPath(), corrupt.getBytes(StandardCharsets.UTF_8));
            try {
                new CareLocalStore(file).load();
                fail("Corrupt storage must be reported");
            } catch (IOException expected) {
                assertEquals(corrupt, new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            }
        } finally {
            Files.delete(file.toPath());
        }
    }
}
