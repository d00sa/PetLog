package com.example.petlog.feature.care.ui;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.example.petlog.feature.care.ui.CarePreviewViewModel.Category;

public final class CareRoutineTimeHistory {
    private static final List<LocalTime> WALK_DEFAULTS =
            Arrays.asList(LocalTime.of(8, 30), LocalTime.of(19, 0), LocalTime.of(21, 0));
    private static final List<LocalTime> FOOD_DEFAULTS =
            Arrays.asList(LocalTime.of(8, 0), LocalTime.of(20, 0));
    private static final int LIMIT = 3;

    private CareRoutineTimeHistory() {}

    public static void clear(Context context) {
        preferences(context).edit().clear().apply();
    }

    static void record(Context context, @Nullable LocalTime time) {
        if (time == null) return;
        SharedPreferences preferences = preferences(context);
        String key = time.withSecond(0).withNano(0).toString();
        int count = preferences.getInt(key, 0);
        if (count < Integer.MAX_VALUE) preferences.edit().putInt(key, count + 1).apply();
    }

    static List<LocalTime> suggestions(Context context, Category category) {
        List<LocalTime> times = preferences(context).getAll().entrySet().stream()
                .filter(entry -> entry.getValue() instanceof Integer)
                .sorted(Comparator.<Map.Entry<String, ?>>comparingInt(entry -> (Integer) entry.getValue())
                        .reversed().thenComparing(Map.Entry::getKey))
                .limit(LIMIT)
                .map(entry -> LocalTime.parse(entry.getKey()))
                .collect(Collectors.toList());
        if (!times.isEmpty()) return times;
        switch (category) {
            case WALK: return WALK_DEFAULTS;
            case FOOD: return FOOD_DEFAULTS;
            default: return Collections.emptyList();
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("care_routine_time_history", Context.MODE_PRIVATE);
    }
}
