package com.example.petlog.feature.care.notifications;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import java.io.IOException;
import java.time.Instant;
import java.util.Objects;

public final class ScheduleReminderWorker extends Worker {
    public ScheduleReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override public Result doWork() {
        Context context = getApplicationContext();
        Data input = getInputData();
        String account = input.getString("account");
        if (account == null || !account.equals(CareGoalNotifications.account(context))
                || !CareGoalNotifications.isEnabled(context, CareGoalNotifications.SCHEDULE_CHANNEL)) {
            return Result.success();
        }
        try {
            ScheduleRow row = new CareScheduleRepository(context).findSchedule(
                    input.getString("id"), input.getString("pet"));
            if (row != null && Objects.equals(row.remindAt, input.getString("remind"))
                    && row.instant().toString().equals(input.getString("appointment"))) {
                ScheduleNotificationReceiver.post(context, account, row,
                        ReminderKind.valueOf(input.getString("kind")), Instant.parse(input.getString("at")),
                        input.getBoolean("original", false));
            }
            return Result.success();
        } catch (AuthRepository.SignInRequiredException error) {
            return Result.success();
        } catch (IOException error) {
            return Result.retry();
        }
    }
}
