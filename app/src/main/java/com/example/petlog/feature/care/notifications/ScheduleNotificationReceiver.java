package com.example.petlog.feature.care.notifications;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Data;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class ScheduleNotificationReceiver extends BroadcastReceiver {
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("M월 d일 a h:mm", Locale.KOREAN);

    public static void sync(Context context, ScheduleRow row) {
        String account = CareGoalNotifications.account(context);
        if (account == null || !CareGoalNotifications.isEnabled(context, CareGoalNotifications.SCHEDULE_CHANNEL)
                || row.completedAt != null || row.remindAt == null
                || row.reminderKind == null || !row.instant().isAfter(Instant.now())) return;
        Instant time = Instant.parse(row.remindAt);
        if (time.isAfter(Instant.now())) {
            schedule(context, "original", account, row.id, row.petId, row.remindAt,
                    row.instant(), ReminderKind.fromKey(row.reminderKind), time);
        }
    }

    public static void cancel(Context context, String id) {
        NotificationManagerCompat.from(context).cancel("appointment_" + id, 0);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        for (String action : new String[]{"original", "snooze"}) {
            PendingIntent pending = PendingIntent.getBroadcast(context, 0,
                    intent(context, action, id), PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pending != null) {
                alarms.cancel(pending);
                pending.cancel();
            }
        }
    }

    public static void cancelPetSummaries(Context context, String petId) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);
        for (String period : new String[]{"daily", "weekly", "monthly"}) {
            manager.cancel("summary_" + petId + "_" + period, 0);
        }
    }

    static void postOriginal(Context context, String account, ScheduleRow row) {
        post(context, account, row, ReminderKind.fromKey(row.reminderKind), Instant.parse(row.remindAt), true);
    }

    static synchronized void post(Context context, String account, ScheduleRow row,
                                  ReminderKind kind, Instant at, boolean original) {
        if (!account.equals(CareGoalNotifications.account(context)) || row.completedAt != null
                || !row.instant().isAfter(Instant.now())) return;
        String key = "appointment_" + row.id + (original ? "_original" : "_snooze");
        String stamp = row.remindAt + "|" + at;
        android.content.SharedPreferences settings = CareGoalNotifications.preferences(context, account);
        if (stamp.equals(settings.getString(key, null))) return;
        ZonedDateTime appointment = row.instant().atZone(ZoneId.systemDefault());
        PendingIntent confirm = broadcast(context, intent(context, "confirm", row.id));
        ZonedDateTime next = kind.next(appointment, ZonedDateTime.now());
        NotificationCompat.Action again = null;
        if (next != null && next.toInstant().isBefore(row.instant()) && next.toInstant().isAfter(Instant.now())) {
            Intent follow = intent(context, "again", row.id)
                    .putExtra("account", account).putExtra("pet", row.petId)
                    .putExtra("remind", row.remindAt).putExtra("kind", kind.name())
                    .putExtra("appointment", row.instant().toString());
            String label = kind == ReminderKind.TEN_MINUTES ? "5분 뒤 다시 알림"
                    : kind.nextKind().label + " 다시 알림";
            again = new NotificationCompat.Action(0, label, broadcast(context, follow));
        }
        String message = appointment.format(DATE_TIME) + " 예정 · " + kind.label;
        if (CareGoalNotifications.post(context, CareGoalNotifications.SCHEDULE_CHANNEL, "appointment_" + row.id,
                row.title, message, confirm, again)) settings.edit().putString(key, stamp).commit();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra("id");
        String action = intent.getAction();
        if (id == null || action == null) return;
        if ("confirm".equals(action)) {
            NotificationManagerCompat.from(context).cancel("appointment_" + id, 0);
            return;
        }
        String account = intent.getStringExtra("account");
        if (account == null || !account.equals(CareGoalNotifications.account(context))
                || !CareGoalNotifications.isEnabled(context, CareGoalNotifications.SCHEDULE_CHANNEL)) return;
        String pet = intent.getStringExtra("pet");
        String remind = intent.getStringExtra("remind");
        ReminderKind kind = ReminderKind.valueOf(intent.getStringExtra("kind"));
        if ("again".equals(action)) {
            ZonedDateTime appointment = Instant.parse(intent.getStringExtra("appointment"))
                    .atZone(ZoneId.systemDefault());
            ZonedDateTime next = kind.next(appointment, ZonedDateTime.now());
            if (next != null && next.isBefore(appointment) && next.toInstant().isAfter(Instant.now())) {
                schedule(context, "snooze", account, id, pet, remind, appointment.toInstant(),
                        kind.nextKind(), next.toInstant());
                NotificationManagerCompat.from(context).cancel("appointment_" + id, 0);
            }
        } else if ("original".equals(action) || "snooze".equals(action)) {
            Data input = new Data.Builder().putString("account", account).putString("id", id)
                    .putString("pet", pet).putString("remind", remind).putString("kind", kind.name())
                    .putString("appointment", intent.getStringExtra("appointment"))
                    .putString("at", intent.getStringExtra("at"))
                    .putBoolean("original", "original".equals(action)).build();
            WorkManager.getInstance(context).enqueue(new OneTimeWorkRequest.Builder(ScheduleReminderWorker.class)
                    .setInputData(input).build());
        }
    }

    private static void schedule(Context context, String action, String account, String id, String pet,
                                 String remind, Instant appointment, ReminderKind kind, Instant at) {
        Intent alarm = intent(context, action, id).putExtra("account", account).putExtra("pet", pet)
                .putExtra("remind", remind).putExtra("kind", kind.name()).putExtra("at", at.toString())
                .putExtra("appointment", appointment.toString());
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent pending = broadcast(context, alarm);
        if (android.os.Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending);
                return;
            } catch (SecurityException ignored) {
                // The exact-alarm setting can be revoked between checking and scheduling.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending);
    }

    private static Intent intent(Context context, String action, String id) {
        return new Intent(context, ScheduleNotificationReceiver.class).setAction(action)
                .setData(Uri.parse("petlog://care-reminder/" + action + "/" + id)).putExtra("id", id);
    }

    private static PendingIntent broadcast(Context context, Intent intent) {
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
