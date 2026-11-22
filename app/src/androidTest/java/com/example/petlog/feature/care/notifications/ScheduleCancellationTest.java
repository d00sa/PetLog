package com.example.petlog.feature.care.notifications;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class ScheduleCancellationTest {
    @Test
    public void removesOriginalAndSnoozedAlarmsForDeletedSchedule() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        String id = UUID.randomUUID().toString();
        String[] actions = {"original", "snooze"};
        try {
            for (String action : actions) {
                PendingIntent pending = pendingAlarm(context, action, id, PendingIntent.FLAG_UPDATE_CURRENT);
                assertNotNull(pending);
                alarms.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 3_600_000, pending);
            }
            ScheduleNotificationReceiver.cancel(context, id);
            for (String action : actions) {
                assertNull(pendingAlarm(context, action, id, PendingIntent.FLAG_NO_CREATE));
            }
        } finally {
            ScheduleNotificationReceiver.cancel(context, id);
        }
    }

    private PendingIntent pendingAlarm(Context context, String action, String id, int flags) {
        Intent target = new Intent(context, ScheduleNotificationReceiver.class).setAction(action)
                .setData(Uri.parse("petlog://care-reminder/" + action + "/" + id)).putExtra("id", id);
        return PendingIntent.getBroadcast(context, 0, target, flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
