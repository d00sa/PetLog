package com.example.petlog.feature.pet.data;

import com.google.gson.JsonObject;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

public final class WalkStats {
    public final LocalDate today;
    public final LocalDate start;
    public final LocalDate end;
    public final boolean monthly;
    public final Set<LocalDate> days = new HashSet<>();
    public int count;
    public long millis;
    public double meters;
    public boolean failed;

    public WalkStats(LocalDate today, boolean monthly) {
        this.today = today;
        this.monthly = monthly;
        start = monthly ? today.withDayOfMonth(1) : today.minusDays(today.getDayOfWeek().getValue() - 1);
        end = monthly ? start.plusMonths(1) : start.plusWeeks(1);
    }

    public void add(JsonObject row, ZoneId zone) {
        OffsetDateTime started = OffsetDateTime.parse(row.get("started_at").getAsString());
        LocalDate date = started.atZoneSameInstant(zone).toLocalDate();
        if (date.isBefore(start) || !date.isBefore(end)) return;
        long duration = 0;
        if (row.has("elapsed_ms") && !row.get("elapsed_ms").isJsonNull()) {
            duration = row.get("elapsed_ms").getAsLong();
        } else if (row.has("ended_at") && !row.get("ended_at").isJsonNull()) {
            duration = Duration.between(started, OffsetDateTime.parse(row.get("ended_at").getAsString())).toMillis();
        }
        days.add(date);
        count++;
        millis += Math.max(0, duration);
        if (row.has("distance_m") && !row.get("distance_m").isJsonNull()) {
            meters += Math.max(0, row.get("distance_m").getAsDouble());
        }
    }
}
