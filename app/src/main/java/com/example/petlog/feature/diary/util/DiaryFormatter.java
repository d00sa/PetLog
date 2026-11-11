package com.example.petlog.feature.diary.util;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;

/** 화면에 표시할 문구 포맷 모음. (Android 의존성 없는 순수 Java) */
public final class DiaryFormatter {

    private static final String[] KOREAN_DAYS = {"월", "화", "수", "목", "금", "토", "일"};

    private DiaryFormatter() {}

    /** 2024년 10월 */
    public static String monthTitle(YearMonth month) {
        return month.getYear() + "년 " + month.getMonthValue() + "월";
    }

    /** 10월 24일 목요일의 산책 */
    public static String dayTitle(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 "
                + KOREAN_DAYS[date.getDayOfWeek().getValue() - 1] + "요일의 산책";
    }

    /** 받침 유무에 따라 와/과를 붙인다. 보리 → 보리와, 콩 → 콩과 */
    public static String withWaGwa(String name) {
        if (name == null || name.isEmpty()) return "";
        char last = name.charAt(name.length() - 1);
        boolean hangul = last >= 0xAC00 && last <= 0xD7A3;
        boolean hasBatchim = hangul && (last - 0xAC00) % 28 != 0;
        return name + (hasBatchim ? "과" : "와");
    }

    /** 1000 → 16시간 40분, 40 → 40분, 120 → 2시간 */
    public static String duration(int totalMinutes) {
        int h = totalMinutes / 60;
        int m = totalMinutes % 60;
        if (h == 0) return m + "분";
        if (m == 0) return h + "시간";
        return h + "시간 " + m + "분";
    }

    /** 52.6km */
    public static String distanceKm(double km) {
        return String.format(Locale.US, "%.1fkm", km);
    }

    /** 달력 칸 안의 짧은 표기: 2.4k */
    public static String distanceChip(double km) {
        return String.format(Locale.US, "%.1fk", km);
    }

    /** 3,420보 */
    public static String steps(int steps) {
        return String.format(Locale.KOREA, "%,d보", steps);
    }
}
