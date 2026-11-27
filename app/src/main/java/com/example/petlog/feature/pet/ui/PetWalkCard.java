package com.example.petlog.feature.pet.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.example.petlog.R;
import com.example.petlog.feature.pet.data.WalkStats;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.Locale;

final class PetWalkCard {
    private final Context context;
    private final LinearLayout calendar;
    private final TextView headline;
    private final TextView totals;
    private final View retry;

    PetWalkCard(View view, PetViewModel model) {
        context = view.getContext();
        calendar = view.findViewById(R.id.statsCalendar);
        headline = view.findViewById(R.id.statsHeadline);
        totals = view.findViewById(R.id.statsTotals);
        retry = view.findViewById(R.id.statsRetry);
        retry.setOnClickListener(v -> model.refreshWalkStats());
        RadioGroup periods = view.findViewById(R.id.statsPeriod);
        periods.check(model.isMonthly() ? R.id.statsMonth : R.id.statsWeek);
        periods.setOnCheckedChangeListener((group, id) -> model.setMonthly(id == R.id.statsMonth));
    }

    void render(WalkStats stats) {
        calendar.removeAllViews();
        boolean ready = stats != null && !stats.failed;
        retry.setVisibility(stats != null && stats.failed ? View.VISIBLE : View.GONE);
        calendar.setVisibility(ready ? View.VISIBLE : View.GONE);
        totals.setVisibility(ready ? View.VISIBLE : View.GONE);
        if (!ready) {
            headline.setText(stats == null ? R.string.pet_stat_loading : R.string.walk_stats_error);
            return;
        }
        String period = context.getString(stats.monthly ? R.string.walk_stats_month_period : R.string.walk_stats_week_period);
        headline.setText(context.getString(R.string.walk_stats_days, period, stats.days.size()));
        long minutes = stats.millis / 60000;
        String duration = minutes < 60 ? context.getString(R.string.walk_stats_minutes, minutes)
                : context.getString(R.string.walk_stats_hours, minutes / 60, minutes % 60);
        totals.setText(stats.count == 0 ? context.getString(R.string.walk_stats_empty, period)
                : context.getString(R.string.walk_stats_total, stats.count, duration, stats.meters / 1000));
        LinearLayout header = row();
        for (DayOfWeek day : DayOfWeek.values()) {
            cell(header).setText(day.getDisplayName(TextStyle.NARROW, Locale.KOREAN));
        }
        LocalDate monday = stats.start.minusDays(stats.start.getDayOfWeek().getValue() - 1);
        while (monday.isBefore(stats.end)) {
            LinearLayout week = row();
            for (int i = 0; i < 7; i++) {
                LocalDate date = monday.plusDays(i);
                TextView day = cell(week);
                if (date.isBefore(stats.start) || !date.isBefore(stats.end)) continue;
                boolean walked = stats.days.contains(date);
                day.setText(date.getDayOfMonth() + (walked ? "\n🐾" : "\n"));
                String description = date.toString();
                if (walked) description += " " + context.getString(R.string.walk_stats_walked);
                if (date.equals(stats.today)) {
                    GradientDrawable border = new GradientDrawable();
                    border.setColor(context.getColor(R.color.pet_tile_color));
                    border.setCornerRadius(dp(8));
                    border.setStroke(dp(1), context.getColor(R.color.pet_accent));
                    day.setBackground(border);
                    description += " " + context.getString(R.string.walk_stats_today);
                }
                day.setContentDescription(description);
                if (date.isAfter(stats.today)) day.setAlpha(0.45f);
            }
            monday = monday.plusWeeks(1);
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        calendar.addView(row);
        return row;
    }

    private TextView cell(LinearLayout row) {
        TextView cell = new TextView(context);
        cell.setGravity(Gravity.CENTER);
        cell.setTextSize(14);
        cell.setTextColor(context.getColor(R.color.pet_ink));
        cell.setPadding(0, dp(2), 0, dp(2));
        row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return cell;
    }
}
