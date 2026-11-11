package com.example.petlog.feature.diary.util;

import com.example.petlog.feature.diary.model.CalendarDayItem;
import com.example.petlog.feature.diary.model.DayRecord;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 한 달치 달력 칸 목록을 만든다. (Android 의존성 없는 순수 Java → 단위 테스트 가능)
 *
 * - 일요일 시작, 앞/뒤 달 날짜로 주(7칸) 단위를 채운다 (5주 또는 6주, 최대 42칸).
 * - 오늘 / 선택 날짜 / 기록 유무를 칸마다 담아 준다.
 */
public final class CalendarMonthBuilder {

    private CalendarMonthBuilder() {}

    public static List<CalendarDayItem> build(YearMonth month,
                                              Map<LocalDate, DayRecord> records,
                                              LocalDate selected,
                                              LocalDate today) {
        LocalDate first = month.atDay(1);
        // DayOfWeek.getValue(): 월=1 ... 일=7  →  % 7 하면 일=0, 월=1 ... 토=6
        int leading = first.getDayOfWeek().getValue() % 7;
        int cells = ((leading + month.lengthOfMonth() + 6) / 7) * 7;
        LocalDate start = first.minusDays(leading);

        List<CalendarDayItem> items = new ArrayList<>(cells);
        for (int i = 0; i < cells; i++) {
            LocalDate date = start.plusDays(i);
            boolean inMonth = YearMonth.from(date).equals(month);
            DayRecord record = (inMonth && records != null) ? records.get(date) : null;
            items.add(new CalendarDayItem(
                    date,
                    inMonth,
                    date.equals(today),
                    date.equals(selected),
                    record));
        }
        return items;
    }

    /** 월을 바꿨을 때 기본으로 선택할 날짜: 이번 달이면 오늘, 아니면 1일. */
    public static LocalDate defaultSelection(YearMonth month, LocalDate today) {
        return month.equals(YearMonth.from(today)) ? today : month.atDay(1);
    }
}
