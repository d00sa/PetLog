package com.example.petlog.feature.walk.ui.Service;
import com.example.petlog.R;

import android.Manifest;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;

import androidx.annotation.Nullable;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Notification;
import android.util.Log;

import androidx.core.app.NotificationCompat;

public class WalkTrackingService extends Service {
    private static final String CHANNEL_ID = "walk_tracking";
    //해당 Service의 알림을 구분하는 번호
    private static final int NOTIFICATION_ID = 1001;

    @Override
    public void onCreate() {
        super.onCreate();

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
