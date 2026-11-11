package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

/** "이번 달 보리와 24번 산책했어요! / 총 거리 / 총 시간" 카드에 쓰는 한 달 요약. */
public class MonthSummary {

    private final int walkCount;
    private final double totalKm;
    private final int totalMinutes;

    public MonthSummary(int walkCount, double totalKm, int totalMinutes) {
        this.walkCount = walkCount;
        this.totalKm = totalKm;
        this.totalMinutes = totalMinutes;
    }

    /** 해당 월의 날짜만 집계한다 (다른 달 데이터가 섞여 있어도 무시). 산책 횟수 = 산책 기록이 있는 날 수. */
    public static MonthSummary from(YearMonth month, Map<LocalDate, DayRecord> records) {
        int count = 0;
        double km = 0;
        int minutes = 0;
        if (records != null) {
            for (Map.Entry<LocalDate, DayRecord> e : records.entrySet()) {
                if (!YearMonth.from(e.getKey()).equals(month)) continue;
                DayRecord r = e.getValue();
                if (r == null || !r.hasWalk()) continue;
                count++;
                km += r.getDistanceKm();
                minutes += r.getWalkMinutes();
            }
        }
        return new MonthSummary(count, km, minutes);
    }

    public int getWalkCount() { return walkCount; }

    public double getTotalKm() { return totalKm; }

    public int getTotalMinutes() { return totalMinutes; }
}
