package com.example.petlog.feature.diary.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.petlog.feature.diary.model.CalendarDayItem;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.MonthSummary;

import org.junit.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DiaryCalendarLogicTest {

    private static DayRecord walk(LocalDate d, double km, int min) {
        return new DayRecord(d, null, km, min, 0, null);
    }

    @Test
    public void october2024_matchesDesign_5weeks_startsSep29_endsNov2() {
        List<CalendarDayItem> items = CalendarMonthBuilder.build(
                YearMonth.of(2024, 10), new HashMap<LocalDate, DayRecord>(), null, null);

        assertEquals(35, items.size());
        assertEquals(LocalDate.of(2024, 9, 29), items.get(0).getDate());
        assertEquals(LocalDate.of(2024, 11, 2), items.get(34).getDate());
        assertFalse(items.get(0).isInCurrentMonth());
        assertTrue(items.get(2).isInCurrentMonth()); // 10/1 (화)
        long inMonth = 0;
        for (CalendarDayItem i : items) if (i.isInCurrentMonth()) inMonth++;
        assertEquals(31, inMonth);
    }

    @Test
    public void monthStartingSunday_with28Days_isExactly4Weeks() {
        // 2026-02-01 은 일요일
        assertEquals(28, CalendarMonthBuilder.build(YearMonth.of(2026, 2), null, null, null).size());
    }

    @Test
    public void monthStartingSaturday_with31Days_is6Weeks() {
        // 2026-08-01 은 토요일
        List<CalendarDayItem> items = CalendarMonthBuilder.build(YearMonth.of(2026, 8), null, null, null);
        assertEquals(42, items.size());
        assertEquals(LocalDate.of(2026, 7, 26), items.get(0).getDate());
    }

    @Test
    public void flagsTodaySelectedAndRecords_onlyInsideCurrentMonth() {
        YearMonth oct = YearMonth.of(2024, 10);
        Map<LocalDate, DayRecord> records = new HashMap<>();
        LocalDate d24 = LocalDate.of(2024, 10, 24);
        records.put(d24, walk(d24, 2.3, 42));
        // 다른 달 날짜가 섞여 있어도 회색 칸에는 붙지 않아야 한다
        LocalDate sep30 = LocalDate.of(2024, 9, 30);
        records.put(sep30, walk(sep30, 1.0, 10));

        List<CalendarDayItem> items = CalendarMonthBuilder.build(oct, records, d24, LocalDate.of(2024, 10, 25));

        CalendarDayItem c24 = items.get(2 + 23);
        assertEquals(d24, c24.getDate());
        assertTrue(c24.isSelected());
        assertFalse(c24.isToday());
        assertTrue(c24.hasRecord());

        CalendarDayItem c25 = items.get(2 + 24);
        assertTrue(c25.isToday());
        assertFalse(c25.isSelected());
        assertFalse(c25.hasRecord());

        CalendarDayItem cSep30 = items.get(1);
        assertEquals(sep30, cSep30.getDate());
        assertNull(cSep30.getRecord());
    }

    @Test
    public void defaultSelection_todayInCurrentMonth_otherwiseFirstDay() {
        LocalDate today = LocalDate.of(2024, 10, 25);
        assertEquals(today, CalendarMonthBuilder.defaultSelection(YearMonth.of(2024, 10), today));
        assertEquals(LocalDate.of(2024, 9, 1), CalendarMonthBuilder.defaultSelection(YearMonth.of(2024, 9), today));
    }

    @Test
    public void monthSummary_countsWalkDaysAndSums_ignoringOtherMonths() {
        Map<LocalDate, DayRecord> m = new HashMap<>();
        LocalDate a = LocalDate.of(2024, 10, 1);
        LocalDate b = LocalDate.of(2024, 10, 2);
        LocalDate c = LocalDate.of(2024, 10, 3);
        LocalDate other = LocalDate.of(2024, 9, 30);
        m.put(a, walk(a, 2.4, 40));
        m.put(b, walk(b, 3.1, 60));
        m.put(c, new DayRecord(c, null, 0, 0, 0, "일기만 있는 날")); // 산책 아님
        m.put(other, walk(other, 9.9, 99));

        MonthSummary s = MonthSummary.from(YearMonth.of(2024, 10), m);
        assertEquals(2, s.getWalkCount());
        assertEquals(5.5, s.getTotalKm(), 0.0001);
        assertEquals(100, s.getTotalMinutes());
    }

    @Test
    public void formatter_matchesDesignTexts() {
        assertEquals("2024년 10월", DiaryFormatter.monthTitle(YearMonth.of(2024, 10)));
        assertEquals("10월 24일 목요일의 산책", DiaryFormatter.dayTitle(LocalDate.of(2024, 10, 24)));
        assertEquals("보리와", DiaryFormatter.withWaGwa("보리"));
        assertEquals("콩과", DiaryFormatter.withWaGwa("콩"));
        assertEquals("Max와", DiaryFormatter.withWaGwa("Max"));
        assertEquals("16시간 40분", DiaryFormatter.duration(1000));
        assertEquals("42분", DiaryFormatter.duration(42));
        assertEquals("2시간", DiaryFormatter.duration(120));
        assertEquals("52.6km", DiaryFormatter.distanceKm(52.6));
        assertEquals("2.4k", DiaryFormatter.distanceChip(2.4));
        assertEquals("3,420보", DiaryFormatter.steps(3420));
        assertEquals("오후 4:20", DiaryFormatter.timeKorean(java.time.LocalTime.of(16, 20)));
        assertEquals("오전 12:05", DiaryFormatter.timeKorean(java.time.LocalTime.of(0, 5)));
        assertEquals("오후 12:00", DiaryFormatter.timeKorean(java.time.LocalTime.of(12, 0)));
        assertEquals("오후 4:20 · 가을 단풍이 예쁜 날",
                DiaryFormatter.daySubtitle(java.time.LocalTime.of(16, 20), "가을 단풍이 예쁜 날"));
        assertEquals("오후 4:20", DiaryFormatter.daySubtitle(java.time.LocalTime.of(16, 20), " "));
        assertEquals("제목만", DiaryFormatter.daySubtitle(null, "제목만"));
        assertEquals("", DiaryFormatter.daySubtitle(null, null));
    }
}
