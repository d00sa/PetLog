package com.example.petlog.feature.diary.util;

import com.example.petlog.feature.diary.model.CareItem;
import com.example.petlog.feature.diary.model.PetWalk;

import java.time.LocalDate;
import java.util.List;
import java.time.LocalTime;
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

    /** 16:20 → 오후 4:20, 00:05 → 오전 12:05 */
    public static String timeKorean(LocalTime time) {
        int h = time.getHour();
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return String.format(Locale.US, "%s %d:%02d", h < 12 ? "오전" : "오후", h12, time.getMinute());
    }

    /** "오후 4:20 · 가을 단풍이 예쁜 날". 둘 다 없으면 빈 문자열. */
    public static String daySubtitle(LocalTime walkStart, String title) {
        boolean hasTitle = title != null && !title.trim().isEmpty();
        if (walkStart != null && hasTitle) return timeKorean(walkStart) + " · " + title.trim();
        if (walkStart != null) return timeKorean(walkStart);
        return hasTitle ? title.trim() : "";
    }

    /** 산책이 있는 날은 "…의 산책", 없는 날은 "…의 기록" */
    public static String dayTitle(LocalDate date, boolean hasWalk) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 "
                + KOREAN_DAYS[date.getDayOfWeek().getValue() - 1] + "요일의 " + (hasWalk ? "산책" : "기록");
    }

    /** 월 요약의 케어/일기 줄. 둘 다 0이면 빈 문자열. 예: "케어 12회 완료 · 일기 3편" */
    public static String monthCareLine(int careDone, int diaryCount) {
        StringBuilder sb = new StringBuilder();
        if (careDone > 0) sb.append("케어 ").append(careDone).append("회 완료");
        if (diaryCount > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("일기 ").append(diaryCount).append("편");
        }
        return sb.toString();
    }

    /** 선택한 날 케어 카드 제목. 예: "케어 3/4건 완료" */
    public static String careTitle(List<CareItem> items) {
        int done = 0;
        for (CareItem c : items) if (c.isDone()) done++;
        return "케어 " + done + "/" + items.size() + "건 완료";
    }

    /** 선택한 날 케어 목록 (한 줄에 하나). 완료는 ✓, 아직이면 ○. 최대 maxLines 줄, 넘으면 "외 N건". */
    public static String careLines(List<CareItem> items, int maxLines) {
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(items.size(), maxLines);
        for (int i = 0; i < shown; i++) {
            CareItem c = items.get(i);
            if (i > 0) sb.append('\n');
            sb.append(c.isDone() ? "✓ " : "○ ").append(c.getTitle());
        }
        if (items.size() > shown) sb.append("\n외 ").append(items.size() - shown).append("건");
        return sb.toString();
    }

    /** 사진 개수 표시: 2/3 */
    public static String photoCount(int count) {
        return count + "/3";
    }

    /** 반려견 이름을 앞에 붙인 케어 목록. showPet 이 false 면 careLines 와 같다. 예: "✓ 보리 · 양치" */
    public static String careLines(List<CareItem> items, int maxLines, boolean showPet) {
        if (!showPet) return careLines(items, maxLines);
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(items.size(), maxLines);
        for (int i = 0; i < shown; i++) {
            CareItem c = items.get(i);
            if (i > 0) sb.append('\n');
            sb.append(c.isDone() ? "✓ " : "○ ");
            if (!c.getPetName().isEmpty()) sb.append(c.getPetName()).append(" · ");
            sb.append(c.getTitle());
        }
        if (items.size() > shown) sb.append("\n외 ").append(items.size() - shown).append("건");
        return sb.toString();
    }

    /** 반려견별 산책. 2마리 이상이 걸은 날만 의미가 있다. 예: "보리 2.1km · 콩이 1.4km" */
    public static String walkByPet(List<PetWalk> walks) {
        StringBuilder sb = new StringBuilder();
        for (PetWalk w : walks) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(w.getPetName().isEmpty() ? "산책" : w.getPetName()).append(' ')
                    .append(distanceKm(w.getKm()));
        }
        return sb.toString();
    }
}
