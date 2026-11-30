package com.example.petlog.feature.walk.ui.Service;

import android.content.Intent;
import android.location.Location;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.feature.walk.ui.WalkRepository;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class WalkTrackingServicePauseTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    public void pausedMovementAndStaleFixesAreExcludedFromDistance() throws Exception {
        WalkRepository repository = WalkRepository.getInstance();
        TestService service = new TestService();
        try {
            onMain(() -> {
                service.startRecording(Collections.singletonList("pet"), Collections.emptyMap());
                service.pending.setResult(null);
            });
            onMain(() -> {
                LocationCallback beforePause = service.requested;
                service.emit(beforePause, service.now, 127.0);
                service.now += SECOND;
                service.emit(beforePause, service.now, 127.00004);
                double distanceBeforePause = repository.getDistanceMeters().getValue();
                assertTrue(distanceBeforePause > 0);

                service.command(WalkTrackingService.ACTION_PAUSE);
                assertEquals(WalkRepository.WalkState.PAUSED, repository.getWalkState().getValue());
                assertTrue(service.removed.contains(beforePause));
                service.now += 4 * SECOND;
                service.emit(beforePause, service.now, 127.00009);
                assertEquals(distanceBeforePause, repository.getDistanceMeters().getValue(), 0);
                assertEquals(1, repository.getRoute().getValue().segments().size());
                assertEquals(2, repository.getRoute().getValue().segments().get(0).size());

                service.command(WalkTrackingService.ACTION_RESUME);
                assertNotSame(beforePause, service.requested);
                service.emit(service.requested, service.now, 127.01);
                assertEquals(WalkRepository.WalkState.PAUSED, repository.getWalkState().getValue());
                assertEquals(1, repository.getRoute().getValue().segments().size());
                assertEquals(2, repository.getRoute().getValue().segments().get(0).size());
                service.pending.setResult(null);
            });
            onMain(() -> {
                assertEquals(WalkRepository.WalkState.WALKING, repository.getWalkState().getValue());
                double distanceBeforeResume = repository.getDistanceMeters().getValue();
                LocationCallback previous = service.removed.get(0);
                service.emit(previous, service.now, 127.0001);
                service.emit(service.requested, service.now - SECOND, 127.01);
                assertEquals(1, repository.getRoute().getValue().segments().size());
                assertEquals(2, repository.getRoute().getValue().segments().get(0).size());

                service.emit(service.requested, service.now, 127.01);
                assertEquals(2, repository.getRoute().getValue().segments().size());
                assertEquals(1, repository.getRoute().getValue().segments().get(1).size());
                assertEquals(127.01, repository.getRoute().getValue().segments().get(1)
                        .get(0).longitude, 0);
                assertEquals(distanceBeforeResume, repository.getDistanceMeters().getValue(), 0);

                service.now += SECOND;
                service.emit(service.requested, service.now, 127.01004);
                assertEquals(2, repository.getRoute().getValue().segments().get(0).size());
                assertEquals(2, repository.getRoute().getValue().segments().get(1).size());
                double resumedDistance = repository.getDistanceMeters().getValue() - distanceBeforeResume;
                assertTrue(resumedDistance > 0 && resumedDistance < 10);

                repository.stopTimeRecording();
                assertEquals(repository.getRoute().getValue().segments(),
                        repository.getCompletedRecord().getValue().getRoute().segments());
            });
        } finally {
            onMain(() -> {
                service.command(WalkTrackingService.ACTION_PAUSE);
                repository.stopTimeRecording();
                repository.discardCompletedRecord();
            });
        }
    }

    @Test
    public void failedResumeKeepsWalkPausedAndAllowsRetry() throws Exception {
        WalkRepository repository = WalkRepository.getInstance();
        TestService service = new TestService();
        try {
            onMain(() -> {
                service.startRecording(Collections.singletonList("pet"), Collections.emptyMap());
                service.command(WalkTrackingService.ACTION_PAUSE);
                service.command(WalkTrackingService.ACTION_RESUME);
                service.pending.setException(new IllegalStateException("test registration failed"));
            });
            onMain(() -> {
                assertEquals(WalkRepository.WalkState.PAUSED, repository.getWalkState().getValue());
                assertEquals(1, service.resumeFailures);
                service.command(WalkTrackingService.ACTION_RESUME);
                service.pending.setResult(null);
            });
            onMain(() -> assertEquals(WalkRepository.WalkState.WALKING, repository.getWalkState().getValue()));
        } finally {
            onMain(() -> {
                service.command(WalkTrackingService.ACTION_PAUSE);
                repository.stopTimeRecording();
                repository.discardCompletedRecord();
            });
        }
    }

    private void onMain(Runnable action) throws Exception {
        FutureTask<Void> task = new FutureTask<>(action, null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task);
        task.get();
    }

    private static final class TestService extends WalkTrackingService {
        long now = 60 * SECOND;
        LocationCallback requested;
        TaskCompletionSource<Void> pending;
        final List<LocationCallback> removed = new ArrayList<>();
        int resumeFailures;

        @Override
        Task<Void> requestLocationUpdates(LocationCallback callback) {
            requested = callback;
            pending = new TaskCompletionSource<>();
            return pending.getTask();
        }

        @Override
        void removeLocationUpdates(LocationCallback callback) {
            removed.add(callback);
        }

        @Override
        long elapsedRealtimeNanos() {
            return now;
        }

        @Override
        void onLocationRequestFailure(boolean resuming, Exception error) {
            assertTrue(resuming);
            resumeFailures++;
        }

        @Override
        void updateTrackingNotification(boolean paused) {
            // 알림은 실제 Foreground Service를 쓰는 화면 테스트에서 확인한다.
        }

        void command(String action) {
            onStartCommand(new Intent(action), 0, 1);
        }

        void emit(LocationCallback callback, long measuredAt, double longitude) {
            Location location = new Location("test");
            location.setLatitude(37.5);
            location.setLongitude(longitude);
            location.setAccuracy(3);
            location.setElapsedRealtimeNanos(measuredAt);
            callback.onLocationResult(LocationResult.create(Collections.singletonList(location)));
        }
    }
}
