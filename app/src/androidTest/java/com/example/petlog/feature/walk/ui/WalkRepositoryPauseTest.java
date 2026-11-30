package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.Observer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class WalkRepositoryPauseTest {
    private static final long MINUTE = 60_000L;

    @Test
    public void finishedWalkStoresOnlyTimeSpentRecording() throws Exception {
        runOnMainThread(this::checkFinishedWalk);
    }

    private void checkFinishedWalk() {
        FakeClock clock = new FakeClock();
        WalkRepository repository = clock.repository();
        long startedAt = clock.wallMillis;

        repository.startTimeRecording(Collections.singletonList("pet"));
        assertEquals(WalkRepository.WalkState.WALKING, repository.getWalkState().getValue());
        clock.advance(5 * MINUTE);
        repository.pauseTimeRecording();
        clock.advance(2 * MINUTE);
        assertEquals(WalkRepository.WalkState.PAUSED, repository.getWalkState().getValue());
        assertEquals(Boolean.TRUE, repository.getWalking().getValue());
        assertEquals(5 * MINUTE, repository.getElapsedMillis());

        clock.wallMillis += 60 * MINUTE; // 기기 시간을 바꿔도 산책 경과 시간에는 반영되지 않는다.
        repository.resumeTimeRecording();
        assertEquals(WalkRepository.WalkState.WALKING, repository.getWalkState().getValue());
        clock.advance(3 * MINUTE);
        repository.stopTimeRecording();

        WalkRecord record = repository.getCompletedRecord().getValue();
        assertNotNull(record);
        assertEquals(8 * MINUTE, record.getElapsedMillis());
        assertEquals(startedAt, record.getStartedAtMillis());
        assertEquals(clock.wallMillis, record.getEndedAtMillis());
        assertEquals(WalkRepository.WalkState.IDLE, repository.getWalkState().getValue());
        assertEquals(Boolean.FALSE, repository.getWalking().getValue());
    }

    @Test
    public void stoppingFromPausedEmitsOneCompletedRecordAcrossDuplicateCommands() throws Exception {
        runOnMainThread(this::checkStoppingFromPaused);
    }

    private void checkStoppingFromPaused() {
        FakeClock clock = new FakeClock();
        WalkRepository repository = clock.repository();
        List<WalkRecord> completed = new ArrayList<>();
        Observer<WalkRecord> observer = completed::add;
        repository.getCompletedRecord().observeForever(observer);
        try {
            repository.pauseTimeRecording();
            repository.resumeTimeRecording();
            repository.stopTimeRecording();
            assertTrue(completed.isEmpty());

            repository.startTimeRecording(Collections.singletonList("pet"));
            clock.advance(MINUTE);
            repository.pauseTimeRecording();
            clock.advance(MINUTE);
            repository.pauseTimeRecording();
            repository.resumeTimeRecording();
            clock.advance(MINUTE);
            repository.resumeTimeRecording();
            clock.advance(MINUTE);
            repository.pauseTimeRecording();
            clock.advance(3 * MINUTE);
            repository.stopTimeRecording();
            long endedAt = clock.wallMillis;
            clock.advance(MINUTE);
            repository.stopTimeRecording();

            assertEquals(1, completed.size());
            assertEquals(3 * MINUTE, completed.get(0).getElapsedMillis());
            assertEquals(endedAt, completed.get(0).getEndedAtMillis());
            assertEquals(Collections.singletonList("pet"), completed.get(0).getPetIds());
            assertEquals(3 * MINUTE, repository.getElapsedMillis());
            assertEquals(WalkRepository.WalkState.IDLE, repository.getWalkState().getValue());
        } finally {
            repository.getCompletedRecord().removeObserver(observer);
        }
    }

    private void runOnMainThread(Runnable scenario) throws Exception {
        FutureTask<Void> task = new FutureTask<>(scenario, null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task);
        task.get();
    }

    private static final class FakeClock {
        long elapsedMillis;
        long wallMillis = 1_800_000_000_000L;

        WalkRepository repository() {
            return new WalkRepository(() -> elapsedMillis, () -> wallMillis);
        }

        void advance(long millis) {
            elapsedMillis += millis;
            wallMillis += millis;
        }
    }
}
