package com.example.petlog.feature.pet.data;

import com.google.gson.JsonObject;
import org.junit.Test;
import java.time.LocalDate;
import java.time.ZoneId;
import static org.junit.Assert.*;

public class WalkStatsTest {
    private final ZoneId seoul = ZoneId.of("Asia/Seoul");

    @Test public void monthGroupsByLocalStartDateAndCountsEveryWalk() {
        WalkStats stats = new WalkStats(LocalDate.of(2026, 11, 27), true);
        stats.add(walk("2026-10-31T14:59:59Z"), seoul);
        for (int i = 0; i < 25; i++) stats.add(walk("2026-10-31T15:00:00Z"), seoul);
        stats.add(walk("2026-11-30T14:59:59Z"), seoul);
        stats.add(walk("2026-11-30T15:00:00Z"), seoul);
        assertEquals(26, stats.count);
        assertEquals(2, stats.days.size());
        assertTrue(stats.days.contains(LocalDate.of(2026, 11, 1)));
        assertEquals(26 * 60000L, stats.millis);
        assertEquals(6500, stats.meters, 0.01);
    }

    @Test public void sundayBelongsToPreviousMondayAndMissingElapsedUsesTimestamps() {
        WalkStats stats = new WalkStats(LocalDate.of(2026, 11, 1), false);
        assertEquals(LocalDate.of(2026, 10, 26), stats.start);
        JsonObject row = walk("2026-11-01T14:59:30Z");
        row.remove("elapsed_ms");
        row.addProperty("ended_at", "2026-11-01T15:01:00Z");
        stats.add(row, seoul);
        stats.add(walk("2026-11-01T15:00:00Z"), seoul);
        assertEquals(1, stats.count);
        assertEquals(90000, stats.millis);
    }

    private JsonObject walk(String startedAt) {
        JsonObject row = new JsonObject();
        row.addProperty("started_at", startedAt);
        row.addProperty("elapsed_ms", 60000);
        row.addProperty("distance_m", 250);
        return row;
    }
}
