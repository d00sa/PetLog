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

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.Priority;

import android.location.Location;

import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import java.util.LinkedHashMap;
import java.util.Map;

public class WalkTrackingService extends Service {
    public static final String EXTRA_PET_IDS = "com.example.petlog.walk.PET_IDS";
    public static final String EXTRA_PET_MEASUREMENTS = "com.example.petlog.walk.PET_MEASUREMENTS";
    private static final String CHANNEL_ID = "walk_tracking";
    //해당 Service의 알림을 구분하는 번호
    private static final int NOTIFICATION_ID = 1001;

    // Google 위치 서비스를 통해 현재 위치와 위치 변경을 요청할 객체
    private FusedLocationProviderClient _locationClient;

    // 같은 Service에 시작 요청이 다시 와도 경로를 초기화하지 않도록 함
    private boolean _trackingStarted = false;

    // 마지막으로 기록한 위치, 제외된 좌표는 기준으로 사용하지 않음
    private Location _lastAcceptedLocation;

    // 위치를 전달받았을 때 실행할 콜백
    private final LocationCallback _locationCallback = new LocationCallback() {
        @Override
        public void onLocationResult(LocationResult result) {
            // 종료 후 늦게 도착한 위치는 완료된 경로에 추가X
            if (!_trackingStarted)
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
                long ageNanos = SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();

                // 측정 후 15초가 지났거나 측정 시각이 비정상(< 0)인 위치는 제외
                // 반환을 나노초로 함
                if (ageNanos < 0 || ageNanos > 15_000_000_000L)
                    continue;

                //이전 위치와 시간 순서 확인
                //마지막으로 기록에 반영한 위치와 비교
                if (_lastAcceptedLocation != null) {
                    // 콜백 수신 간격 대신 실제 위치 측정 시각의 차이를 사용
                    long deltaNanos = location.getElapsedRealtimeNanos() - _lastAcceptedLocation.getElapsedRealtimeNanos();

                    // 같은 시각이거나 이전 시각인 좌표는 기록하지 않음
                    if (deltaNanos <= 0)
                        continue;

                    //거리와 경과 시간 계산
                    double seconds = deltaNanos / 1_000_000_000.0;
                    float distanceMeters = _lastAcceptedLocation.distanceTo(location);

                    // 양쪽 위치의 오차 반경을 빼서 GPS 오차를 실제 이동으로 오인하지 않게 함
                    double minimumDistance = Math.max(0.0, distanceMeters
                            - _lastAcceptedLocation.getAccuracy() - location.getAccuracy());

                    // 오차를 고려해도 초속 10m를 넘는 이동은 산책 중 위치 튐으로 판단함
                    if (minimumDistance / seconds > 10.0)
                        continue;

                    // 모든 위치 검사를 통과한 구간의 거리를 Repository에 누적
                    WalkRepository.getInstance().addDistance(distanceMeters);
                }

                // 수신한 위치의 위도와 경도
                double latitude = location.getLatitude();
                double longitude = location.getLongitude();

                //Repository에 수신 좌표를 추가
                WalkRepository.getInstance().addLocation(latitude, longitude);

                // 기록에 반영된 위치만 다음 좌표의 비교 기준으로 보관
                _lastAcceptedLocation = new Location(location);
            }
        }
    };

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
            startForeground(NOTIFICATION_ID, createNotification());

            // 이미 위치 수집을 시작했다면 기존 경로를 유지
            if (_trackingStarted)
                return START_NOT_STICKY;

            java.util.ArrayList<String> petIds =
                    intent == null ? null : intent.getStringArrayListExtra(EXTRA_PET_IDS);
            if (petIds == null || petIds.isEmpty()
                    || petIds.stream().anyMatch(id -> id == null || id.trim().isEmpty())) {
                stopSelf();
                return START_NOT_STICKY;
            }
            //새 산책이므로 이전 경로를 삭제
            WalkRepository.getInstance().clearRoute();

            // 새 산책의 첫 위치를 이전 산책 위치와 비교X
            _lastAcceptedLocation = null;
            // 새 산책의 실제 시작 시각과 경과 시간 계산 기준을 기록
            Bundle measurements = intent.getBundleExtra(EXTRA_PET_MEASUREMENTS);
            Map<String, WalkPetMeasurements> measurementsByPet = new LinkedHashMap<>();
            for (String petId : petIds) {
                Bundle values = measurements == null ? null : measurements.getBundle(petId);
                measurementsByPet.put(petId, WalkPetMeasurements.fromBundle(values));
            }
            WalkRepository.getInstance().startTimeRecording(petIds, measurementsByPet);
            //이번 Service에서 초기화와 수집 요청을 시작했음을 기억
            _trackingStarted = true;

            // 높은 정확도로, 약 5초마다 위치를 받도록 요청
            LocationRequest request = new LocationRequest.Builder(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    5000L
            )
                    // 위치가 자주 들어오더라도 최소 수신 간격은 2초로 설정
                    .setMinUpdateIntervalMillis(2000L)
                    .build();

            // 위 조건으로 위치 수집을 요청하고, 기존 콜백을 연결
            _locationClient.requestLocationUpdates(
                    request,
                    _locationCallback,
                    Looper.getMainLooper() // 콜백을 메인 스레드에서 실행
            ).addOnFailureListener(error -> {
                // 비동기 요청 실패 처리
                Log.e("WalkTracking", "위치 수집 요청 실패", error);
                stopSelf();
            });

        }
        // 권한 변경이나 실행 제한 때문에 실패하면 종료
        catch (SecurityException | IllegalStateException error) {
            Log.e("WalkTracking", "Service 실행 실패", error);
            stopSelf();
        }

        // 시스템이 Service를 종료해도 자동으로 다시 시작하지 않음
        return START_NOT_STICKY;
    }

    @Nullable @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // Service가 정상적으로 종료될 때 실행
    @Override
    public void onDestroy() {
        // 실제로 산책을 시작한 Service일 때만 산책 시간을 확정
        // 수집을 시작했던 경우에만 종료 처리
        if (_trackingStarted) {
            // 위치 요청 해제가 끝나기 전에 콜백이 와도 기록하지 않도록 함
            _trackingStarted = false;
            WalkRepository.getInstance().stopTimeRecording();
        }

        // 등록한 콜백을 해제해 위치 수집을 중단
        _locationClient.removeLocationUpdates(_locationCallback);

        // Foreground 상태를 해제하면서 연결된 알림도 제거
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    // Foreground Service에서 사용할 알림 객체를 만듦
    private Notification createNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                // 상태 표시줄에 표시할 아이콘 등록
                .setSmallIcon(R.drawable.ic_walk)
                // 알림의 제목과 설명
                .setContentTitle("산책 기록 중")
                .setContentText("이동 경로를 기록하고 있습니다.")
                // 진행 중인 작업의 알림임을 지정
                .setOngoing(true)
                // 위 설정으로 알림 객체를 생성
                .build();
    }
}
