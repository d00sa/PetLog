package com.example.petlog.feature.care.notifications;

import android.Manifest;
import android.content.Context;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.util.Base64;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.core.auth.PrivacyConsent;
import com.example.petlog.core.auth.SessionManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public final class CareGoalNotifications {
    private static final String WORK_NAME = "care-goal-notifications";
    private static final String IMMEDIATE_WORK_NAME = "care-notifications-refresh";
    static final String CHANNEL = "care_goal_reminders";
    static final String SCHEDULE_CHANNEL = "care_appointment_reminders";

    public enum ReminderType {
        APPOINTMENT(SCHEDULE_CHANNEL), ROUTINE(CHANNEL);

        final String channelId;
        ReminderType(String channelId) { this.channelId = channelId; }
    }

    private CareGoalNotifications() {}

    static String account(Context context) {
        if (!PrivacyConsent.isAccepted(context)) return null;
        SessionManager.Session session = new SessionManager(context).read();
        if (session == null) return null;
        try {
            String[] token = session.getAccessToken().split("\\.");
            if (token.length != 3) return null;
            byte[] payload = Base64.decode(token[1], Base64.URL_SAFE | Base64.NO_WRAP);
            return java.util.UUID.fromString(new JSONObject(
                    new String(payload, StandardCharsets.UTF_8)).getString("sub")).toString();
        } catch (JSONException | IllegalArgumentException error) {
            return null;
        }
    }

    static android.content.SharedPreferences preferences(Context context, String account) {
        return context.getSharedPreferences("care_notifications_" + com.example.petlog.BuildConfig.SUPABASE_URL.hashCode()
                + "_" + account, Context.MODE_PRIVATE);
    }

    public static boolean canNotify(Context context) {
        return canNotify(context, CHANNEL);
    }

    static boolean canNotify(Context context, String channelId) {
        return isEnabled(context, channelId) && isSystemAllowed(context, channelId);
    }

    public static boolean isEnabled(Context context, ReminderType type) {
        return isEnabled(context, type.channelId);
    }

    static boolean isEnabled(Context context, String channelId) {
        return preferences(context, settingsAccount(context)).getBoolean("enabled_" + channelId, true);
    }

    public static synchronized void setEnabled(Context context, ReminderType type, boolean enabled) {
        preferences(context, settingsAccount(context)).edit()
                .putBoolean("enabled_" + type.channelId, enabled).apply();
        if (!enabled) dismissAlerts(context, type.channelId);
        sync(context);
        if (enabled && account(context) != null) {
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(CareGoalWorker.class)
                    .setConstraints(networkRequired()).build();
            WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE, request);
        }
    }

    private static String settingsAccount(Context context) {
        String account = account(context);
        return account == null ? "preview" : account;
    }

    public static boolean isSystemAllowed(Context context, ReminderType type) {
        return isSystemAllowed(context, type.channelId);
    }

    private static boolean isSystemAllowed(Context context, String channelId) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);
        android.app.NotificationChannel channel = manager.getNotificationChannel(channelId);
        return manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != android.app.NotificationManager.IMPORTANCE_NONE);
    }

    public static void sync(Context context) {
        WorkManager manager = WorkManager.getInstance(context);
        String account = account(context);
        if (account == null || (!isEnabled(context, CHANNEL) && !isEnabled(context, SCHEDULE_CHANNEL))) {
            manager.cancelUniqueWork(WORK_NAME);
            manager.cancelUniqueWork(IMMEDIATE_WORK_NAME);
            return;
        }
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                CareGoalWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(networkRequired())
                .build();
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    private static Constraints networkRequired() {
        return new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
    }

    public static synchronized void onSignOut(Context context) {
        sync(context);
        dismissAlerts(context, CHANNEL);
        dismissAlerts(context, SCHEDULE_CHANNEL);
    }

    private static void dismissAlerts(Context context, String channelId) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification active : manager.getActiveNotifications()) {
            if (channelId.equals(active.getNotification().getChannelId())) {
                manager.cancel(active.getTag(), active.getId());
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    static synchronized boolean post(Context context, String channel, String tag, String title, String message,
                        PendingIntent confirm, NotificationCompat.Action again) {
        if (account(context) == null || !isEnabled(context, channel)) return false;
        context.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(channel, CHANNEL.equals(channel) ? "케어 체크리스트" : "케어 일정",
                        NotificationManager.IMPORTANCE_DEFAULT));
        if (!canNotify(context, channel)) return false;
        Intent intent = new Intent(context, MainActivity.class).setAction(CareGoalWorker.OPEN_CARE)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_care).setContentTitle(title).setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true);
        if (confirm != null) builder.addAction(0, "확인", confirm);
        if (again != null) builder.addAction(again);
        try {
            NotificationManagerCompat.from(context).notify(tag, 0, builder.build());
            return true;
        } catch (SecurityException permissionChanged) {
            return false;
        }
    }
}
