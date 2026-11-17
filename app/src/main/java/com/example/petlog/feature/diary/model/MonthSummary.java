package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

/** "이번 달 보리와 24번 산책했어요! / 총 거리 / 총 시간 / 케어·일기" 카드에 쓰는 한 달 요약. */
public class MonthSummary {

    private final int walkCount;
    private final double totalKm;
    private final int totalMinutes;
    private final int careDoneCount;
    private final int diaryCount;

    private MonthSummary(int walkCount, double totalKm, int totalMinutes,
                         int careDoneCount, int diaryCount) {
        this.walkCount = walkCount;
        this.totalKm = totalKm;
        this.totalMinutes = totalMinutes;
        this.careDoneCount = careDoneCount;
        this.diaryCount = diaryCount;
    }

    /** 해당 월의 날짜만 집계한다 (다른 달 데이터가 섞여 있어도 무시). 산책 횟수 = 그 달 산책 횟수의 합. */
    public static MonthSummary from(YearMonth month, Map<LocalDate, DayRecord> records) {
        int count = 0;
        double km = 0;
        int minutes = 0;
        int care = 0;
        int diaries = 0;
        if (records != null) {
            for (Map.Entry<LocalDate, DayRecord> e : records.entrySet()) {
                if (!YearMonth.from(e.getKey()).equals(month)) continue;
                DayRecord r = e.getValue();
                if (r == null) continue;
                if (r.hasWalk()) {
                    count += Math.max(1, r.getWalkCount());
                    km += r.getDistanceKm();
                    minutes += r.getWalkMinutes();
                }
                care += r.getCareDoneCount();
                if (r.hasDiary()) diaries++;
            }
        }
        return new MonthSummary(count, km, minutes, care, diaries);
    }

    public int getWalkCount() { return walkCount; }

    public double getTotalKm() { return totalKm; }

    public int getTotalMinutes() { return totalMinutes; }

    /** 그 달에 완료한 케어 수 (루틴 수행 + 완료한 일정). */
    public int getCareDoneCount() { return careDoneCount; }

    /** 그 달에 쓴 일기 수. */
    public int getDiaryCount() { return diaryCount; }
}
