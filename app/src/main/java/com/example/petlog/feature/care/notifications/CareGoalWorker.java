package com.example.petlog.feature.care.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.example.petlog.BuildConfig;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.data.CareRoutineRepository;
import com.example.petlog.feature.care.data.CareRoutineRepository.RecordRow;
import com.example.petlog.feature.care.data.CareRoutineRepository.RoutineRow;
import com.example.petlog.feature.care.data.CareScheduleRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository.PetRow;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CareGoalWorker extends Worker {
    public static final String OPEN_CARE = "com.example.petlog.OPEN_CARE_GOAL";

    public CareGoalWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        String account = CareGoalNotifications.account(context);
        if (BuildConfig.LOCAL_PREVIEW || account == null) return Result.success();
        SharedPreferences settings = CareGoalNotifications.preferences(context, account);
        LocalDate today = LocalDate.now();
        try {
            CareScheduleRepository schedules = new CareScheduleRepository(context);
            CareRoutineRepository routines = new CareRoutineRepository(context);
            for (PetRow pet : schedules.pets()) {
                if (!account.equals(pet.ownerId) || isStopped()) continue;
                List<ScheduleRow> appointments = CareGoalNotifications.isEnabled(context,
                        CareGoalNotifications.SCHEDULE_CHANNEL) ? schedules.schedules(pet.id) : Collections.emptyList();
                for (ScheduleRow row : appointments) {
                    if (isStopped() || !account.equals(CareGoalNotifications.account(context))) return Result.success();
                    Instant now = Instant.now();
                    if (row.completedAt != null) continue;
                    Instant due = CareScheduleRepository.completionTime(row);
                    if (!now.isBefore(due)) {
                        ScheduleNotificationReceiver.cancel(context, row.id);
                    } else if (row.remindAt != null && row.reminderKind != null
                            && !now.isBefore(Instant.parse(row.remindAt))) {
                        ScheduleNotificationReceiver.postOriginal(context, account, row);
                    } else {
                        ScheduleNotificationReceiver.sync(context, row);
                    }
                }
                if (LocalTime.now().isBefore(LocalTime.NOON) || !CareGoalNotifications.canNotify(context)) continue;
                List<String> periods = new ArrayList<>();
                periods.add("daily");
                if (today.getDayOfWeek() == DayOfWeek.THURSDAY) periods.add("weekly");
                if (today.getDayOfMonth() == 15) periods.add("monthly");
                periods.removeIf(period -> today.toString().equals(
                        settings.getString("summary_" + pet.id + "_" + period, null)));
                if (periods.isEmpty()) continue;
                List<RoutineRow> items = routines.routines(pet.id);
                List<RecordRow> records = routines.records(pet.id, today);
                for (String period : periods) {
                    if (isStopped() || !account.equals(CareGoalNotifications.account(context))) return Result.success();
                    String summary = summarize(items, records, today, period);
                    String tag = "summary_" + pet.id + "_" + period;
                    if (summary.isEmpty() || CareGoalNotifications.post(context, CareGoalNotifications.CHANNEL,
                            tag, pet.name + " · 케어 체크리스트", summary, null, null)) {
                        settings.edit().putString(tag, today.toString()).commit();
                    }
                }
            }
            return Result.success();
        } catch (AuthRepository.SignInRequiredException error) {
            return Result.success();
        } catch (IOException error) {
            return Result.retry();
        }
    }

    public static String summarize(List<RoutineRow> routines, List<RecordRow> records,
                                   LocalDate today, String period) {
        LocalDate start = today;
        String label = "오늘";
        if ("weekly".equals(period)) {
            start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            label = "이번 주";
        } else if ("monthly".equals(period)) {
            start = today.withDayOfMonth(1);
            label = "이번 달";
        }
        LocalDate first = start;
        List<String> remaining = new ArrayList<>();
        for (RoutineRow routine : routines) {
            if (!period.equals(routine.period)) continue;
            long done = records.stream().filter(record -> routine.id.equals(record.routineId)
                    && !record.date().isBefore(first) && !record.date().isAfter(today)).count();
            if (done < routine.targetCount) remaining.add(routine.title + " " + (routine.targetCount - done) + "회");
        }
        return remaining.isEmpty() ? "" : label + " " + String.join(", ", remaining) + " 남았어요.";
    }
}
