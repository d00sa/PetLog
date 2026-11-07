package com.example.petlog.feature.care.data;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;

/** 명시적으로 켠 개발 기기의 로그인 세션으로 고유 테스트 데이터만 사용합니다. */
public class CareRoutineDatabaseTest {
    private Context context() {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test public void savesRetriesUndoesAndResetsEachPeriod() throws Exception {
        Context context = context();
        String pet = new CareScheduleRepository(context).ensureTestPet().id;
        CareRoutineRepository repository = new CareRoutineRepository(context);
        for (String period : new String[]{"daily", "weekly", "monthly"}) {
            String routine = UUID.randomUUID().toString();
            String record = UUID.randomUUID().toString();
            LocalDate date = LocalDate.of(2026, 11, 2);
            LocalDate next = period.equals("daily") ? date.plusDays(1)
                    : period.equals("weekly") ? date.plusWeeks(1) : date.plusMonths(1);
            try {
                repository.addRoutine(routine, pet, "walk", "[테스트] " + period, "야외배변", period, 1);
                repository.addRoutine(routine, pet, "walk", "[테스트] " + period, "야외배변", period, 1);
                repository.complete(record, routine, date);
                repository.complete(record, routine, date);
                assertEquals(1, repository.records(pet, date).stream()
                        .filter(row -> routine.equals(row.routineId)).count());
                try {
                    repository.complete(UUID.randomUUID().toString(), routine, date);
                    fail("Server must reject completions above the period target");
                } catch (CareScheduleRepository.DatabaseException expected) {
                    assertEquals("P0001", expected.code);
                }
                repository.complete(UUID.randomUUID().toString(), routine, next);
                CareRoutineRepository reopened = new CareRoutineRepository(context);
                assertTrue(reopened.routines(pet).stream().anyMatch(row -> routine.equals(row.id)));
                assertTrue(reopened.records(pet, next).stream()
                        .anyMatch(row -> routine.equals(row.routineId) && next.equals(row.date())));
                reopened.undo(record, routine);
                reopened.undo(record, routine);
                assertFalse(reopened.records(pet, date).stream().anyMatch(row -> record.equals(row.id)));
            } finally {
                repository.deleteTestRoutine(routine, pet);
            }
            assertFalse(repository.routines(pet).stream().anyMatch(row -> routine.equals(row.id)));
        }
    }

    @Test public void simultaneousCompletionsCannotExceedTarget() throws Exception {
        Context context = context();
        String pet = new CareScheduleRepository(context).ensureTestPet().id;
        CareRoutineRepository repository = new CareRoutineRepository(context);
        String routine = UUID.randomUUID().toString();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            repository.addRoutine(routine, pet, "other", "[테스트] 동시 완료", "", "daily", 1);
            Callable<Boolean> completion = () -> {
                start.await();
                try {
                    new CareRoutineRepository(context).complete(UUID.randomUUID().toString(), routine, LocalDate.now());
                    return true;
                } catch (CareScheduleRepository.DatabaseException expected) {
                    assertEquals("P0001", expected.code);
                    return false;
                }
            };
            Future<Boolean> first = pool.submit(completion);
            Future<Boolean> second = pool.submit(completion);
            start.countDown();
            assertNotEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertEquals(1, repository.records(pet, LocalDate.now()).stream()
                    .filter(row -> routine.equals(row.routineId)).count());
        } finally {
            pool.shutdownNow();
            repository.deleteTestRoutine(routine, pet);
        }
    }

    @Test public void rejectsRoutineForUnownedPet() throws Exception {
        Context context = context();
        try {
            new CareRoutineRepository(context).addRoutine(UUID.randomUUID().toString(),
                    UUID.randomUUID().toString(), "other", "[테스트] 접근 정책", "", "daily", 1);
            fail("An inaccessible pet must not accept a routine");
        } catch (CareScheduleRepository.DatabaseException expected) {
            assertEquals("42501", expected.code);
        }
    }
}
