package com.example.petlog.feature.care.ui;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CareRoutineTimeHistory {
    private static final List<LocalTime> DEFAULT_TIMES =
            Arrays.asList(LocalTime.of(8, 30), LocalTime.of(16, 0), LocalTime.of(19, 30));
    private static final int LIMIT = 3;

    private CareRoutineTimeHistory() {}

    static void record(Context context, @Nullable LocalTime time) {
        if (time == null) return;
        SharedPreferences preferences = preferences(context);
        String key = time.withSecond(0).withNano(0).toString();
        int count = preferences.getInt(key, 0);
        if (count < Integer.MAX_VALUE) preferences.edit().putInt(key, count + 1).apply();
    }

    static List<LocalTime> suggestions(Context context) {
        Set<LocalTime> times = new LinkedHashSet<>();
        preferences(context).getAll().entrySet().stream()
                .filter(entry -> entry.getValue() instanceof Integer)
                .sorted(Comparator.<Map.Entry<String, ?>>comparingInt(entry -> (Integer) entry.getValue())
                        .reversed().thenComparing(Map.Entry::getKey))
                .limit(LIMIT)
                .forEachOrdered(entry -> times.add(LocalTime.parse(entry.getKey())));
        times.addAll(DEFAULT_TIMES);
        return new ArrayList<>(times).subList(0, LIMIT);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("care_routine_time_history", Context.MODE_PRIVATE);
    }
}
