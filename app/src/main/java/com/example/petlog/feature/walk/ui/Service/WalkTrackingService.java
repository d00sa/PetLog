package com.example.petlog.feature.walk.ui.Service;
import com.example.petlog.feature.walk.ui.WalkRepository;
import com.example.petlog.feature.walk.ui.WalkPetMeasurements;
import com.example.petlog.R;

import android.Manifest;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Bundle;

import androidx.annotation.Nullable;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Notification;
import android.util.Log;
import android.widget.Toast;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Task;

import android.location.Location;

import android.os.Looper;
import android.os.Build;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WalkTrackingService extends Service {
    public static final String EXTRA_PET_IDS = "com.example.petlog.walk.PET_IDS";
    public static final String EXTRA_PET_MEASUREMENTS = "com.example.petlog.walk.PET_MEASUREMENTS";
    public static final String ACTION_PAUSE = "com.example.petlog.walk.PAUSE";
    public static final String ACTION_RESUME = "com.example.petlog.walk.RESUME";
    private static final String CHANNEL_ID = "walk_tracking";
    //해당 Service의 알림을 구분하는 번호
    private static final int NOTIFICATION_ID = 1001;

    // Google 위치 서비스를 통해 현재 위치와 위치 변경을 요청할 객체
    private FusedLocationProviderClient _locationClient;
    private final WalkRepository repository = WalkRepository.getInstance();

    // 같은 Service에 시작 요청이 다시 와도 경로를 초기화하지 않도록 함
    private boolean _trackingStarted = false;

    private RecordingCallback recordingCallback;

    // 위치 요청마다 콜백과 직전 좌표를 따로 보관한다.
    private final class RecordingCallback extends LocationCallback {
        private long earliestFixNanos;
        private Location lastAcceptedLocation;

        @Override
        public void onLocationResult(LocationResult result) {
            // 해제한 요청이나 일시정지 중에 도착한 콜백은 기록에서 제외한다.
            if (recordingCallback != this || repository.getWalkState().getValue() != WalkRepository.WalkState.WALKING)
                return;

            // 한 번에 여러 위치가 전달될 수 있으므로 순서대로 처리
            for (Location location : result.getLocations()) {
                // 정확도 정보가 없거나 오차 반경이 30m를 넘으면 기록 X
                // 오차가 큰 위치 제외
                if (!location.hasAccuracy() || location.getAccuracy() > 30f)
                    continue;

                //사용자가 시스템 시계를 바꾸더라도 시간 차이를 안정적으로 계산함
                //오래된 위치 제외함
                //현재 - GPS 위치를 측정한 시점
                long measuredAt = location.getElapsedRealtimeNanos();
                long ageNanos = elapsedRealtimeNanos() - measuredAt;

                // 측정 후 15초가 지났거나 측정 시각이 비정상(< 0)인 위치는 제외
                // 반환을 나노초로 함
                if (measuredAt < earliestFixNanos || ageNanos < 0 || ageNanos > 15_000_000_000L)
                    continue;

                //이전 위치와 시간 순서 확인
                //마지막으로 기록에 반영한 위치와 비교
                if (lastAcceptedLocation != null) {
                    // 콜백 수신 간격 대신 실제 위치 측정 시각의 차이를 사용
                    long deltaNanos = measuredAt - lastAcceptedLocation.getElapsedRealtimeNanos();

                    // 같은 시각이거나 이전 시각인 좌표는 기록하지 않음
                    if (deltaNanos <= 0)
                        continue;

                    //거리와 경과 시간 계산
                    double seconds = deltaNanos / 1_000_000_000.0;
                    float distanceMeters = lastAcceptedLocation.distanceTo(location);

                    // 양쪽 위치의 오차 반경을 빼서 GPS 오차를 실제 이동으로 오인하지 않게 함
                    double minimumDistance = Math.max(0.0, distanceMeters
                            - lastAcceptedLocation.getAccuracy() - location.getAccuracy());

                    // 오차를 고려해도 초속 10m를 넘는 이동은 산책 중 위치 튐으로 판단함
                    if (minimumDistance / seconds > 10.0)
                        continue;

                    // 모든 위치 검사를 통과한 구간의 거리를 Repository에 누적
                    repository.addDistance(distanceMeters);
                }

                // 수신한 위치의 위도와 경도
                double latitude = location.getLatitude();
                double longitude = location.getLongitude();

                //Repository에 수신 좌표를 추가
                repository.addLocation(latitude, longitude);

                // 기록에 반영된 위치만 다음 좌표의 비교 기준으로 보관
                lastAcceptedLocation = new Location(location);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        //Service에서 사용할 위치 서비스 클라이언트
        _locationClient = LocationServices.getFusedLocationProviderClient(this);

        // 산책 기록용 알림 채널
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "산책 기록",
                NotificationManager.IMPORTANCE_LOW //소리 없이 알림 표시
        );

        // Android의 알림 관리자
        NotificationManager manager = getSystemService(NotificationManager.class);

        // 채널을 시스템에 등록
        manager.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PAUSE.equals(action)) {
            if (!_trackingStarted) {
                stopSelf(startId);
            } else {
                stopLocationRecording();
                if (repository.getWalkState().getValue() == WalkRepository.WalkState.WALKING) {
                    repository.pauseTimeRecording();
                    updateTrackingNotification(true);
                }
            }
            return START_NOT_STICKY;
        }
        if (ACTION_RESUME.equals(action)) {
            if (!_trackingStarted) {
                stopSelf(startId);
            } else if (recordingCallback == null
                    && repository.getWalkState().getValue() == WalkRepository.WalkState.PAUSED) {
                startLocationRecording(true);
            }
            return START_NOT_STICKY;
        }
        // 중복 시작 요청으로 진행 중인 산책을 다시 초기화하지 않는다.
        if (_trackingStarted) return START_NOT_STICKY;

        //정확한 위치 권한 확인
        boolean fineGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;
        //대략적인 위치 권한 확인
        boolean coarseGranted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                              == PackageManager.PERMISSION_GRANTED;

        if (!fineGranted && !coarseGranted) {
            // 두 권한 모두 없다면 Service를 종료
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            // 만든 알림 객체을 연결하고 Foreground 상태로 전환
            // Service 종류는 Manifest의 location 설정을 사용
            startForeground(NOTIFICATION_ID, createNotification(false));

            java.util.ArrayList<String> petIds =
                    intent == null ? null : intent.getStringArrayListExtra(EXTRA_PET_IDS);
            if (petIds == null || petIds.isEmpty()
                    || petIds.stream().anyMatch(id -> id == null || id.trim().isEmpty())) {
                stopSelf();
                return START_NOT_STICKY;
            }
            Bundle measurements = intent.getBundleExtra(EXTRA_PET_MEASUREMENTS);
            Map<String, WalkPetMeasurements> measurementsByPet = new LinkedHashMap<>();
            for (String petId : petIds) {
                Bundle values = measurements == null ? null : measurements.getBundle(petId);
                measurementsByPet.put(petId, WalkPetMeasurements.fromBundle(values));
            }
            startRecording(petIds, measurementsByPet);

        }
        // 권한 변경이나 실행 제한 때문에 실패하면 종료
        catch (SecurityException | IllegalStateException error) {
            Log.e("WalkTracking", "Service 실행 실패", error);
            stopSelf();
        }

        // 시스템이 Service를 종료해도 자동으로 다시 시작하지 않음
        return START_NOT_STICKY;
    }

    void startRecording(List<String> petIds, Map<String, WalkPetMeasurements> measurements) {
        repository.clearRoute();
        repository.startTimeRecording(petIds, measurements);
        _trackingStarted = true;
        startLocationRecording(false);
    }

    private void startLocationRecording(boolean resuming) {
        RecordingCallback callback = new RecordingCallback();
        recordingCallback = callback;
        try {
            requestLocationUpdates(callback).addOnCompleteListener(task -> {
                if (recordingCallback != callback) {
                    // 해제 후 뒤늦게 완료된 등록도 정리한다.
                    if (task.isSuccessful()) removeLocationUpdates(callback);
                    return;
                }
                if (!task.isSuccessful()) {
                    stopLocationRecording();
                    onLocationRequestFailure(resuming, task.getException());
                    return;
                }
                if (resuming) {
                    // 재개가 확정되기 전에 측정된 위치는 새 구간에 넣지 않는다.
                    callback.earliestFixNanos = elapsedRealtimeNanos();
                    repository.resumeTimeRecording();
                    updateTrackingNotification(false);
                }
            });
        } catch (SecurityException | IllegalStateException error) {
            stopLocationRecording();
            onLocationRequestFailure(resuming, error);
        }
    }

    private void stopLocationRecording() {
        RecordingCallback callback = recordingCallback;
        recordingCallback = null;
        if (callback != null) removeLocationUpdates(callback);
    }

    Task<Void> requestLocationUpdates(LocationCallback callback) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("Location permission is required for walk recording");
        }
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
                .setMinUpdateIntervalMillis(2000L)
                .build();
        return _locationClient.requestLocationUpdates(request, callback, Looper.getMainLooper());
    }

    void removeLocationUpdates(LocationCallback callback) {
        _locationClient.removeLocationUpdates(callback)
                .addOnFailureListener(error -> Log.w("WalkTracking", "위치 수집 해제 실패", error));
    }

    long elapsedRealtimeNanos() {
        return SystemClock.elapsedRealtimeNanos();
    }

    void onLocationRequestFailure(boolean resuming, @Nullable Exception error) {
        Log.e("WalkTracking", "위치 수집 요청 실패", error);
        if (resuming) {
            Toast.makeText(this, R.string.walk_location_resume_failed, Toast.LENGTH_SHORT).show();
        } else {
            stopSelf();
        }
    }

    @Nullable @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // Service가 정상적으로 종료될 때 실행
    @Override
    public void onDestroy() {
        stopLocationRecording();
        // 실제로 산책을 시작한 Service일 때만 산책 시간을 확정
        // 수집을 시작했던 경우에만 종료 처리
        if (_trackingStarted) {
            // 위치 요청 해제가 끝나기 전에 콜백이 와도 기록하지 않도록 함
            _trackingStarted = false;
            repository.stopTimeRecording();
        }

        // Foreground 상태를 해제하면서 연결된 알림도 제거
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    void updateTrackingNotification(boolean paused) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, createNotification(paused));
    }

    private Notification createNotification(boolean paused) {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                // 상태 표시줄에 표시할 아이콘 등록
                .setSmallIcon(R.drawable.ic_walk)
                .setContentTitle(getString(paused ? R.string.walk_paused_status
                        : R.string.walk_notification_recording_title))
                .setContentText(getString(paused ? R.string.walk_notification_paused_message
                        : R.string.walk_notification_recording_message))
                .setOnlyAlertOnce(true)
                // 진행 중인 작업의 알림임을 지정
                .setOngoing(true)
                // 위 설정으로 알림 객체를 생성
                .build();
    }
}
