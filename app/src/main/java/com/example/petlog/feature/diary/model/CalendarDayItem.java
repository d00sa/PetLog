package com.example.petlog.feature.diary.model;

import java.time.LocalDate;

/** 달력 한 칸을 그리기 위한 값. CalendarMonthBuilder 가 만든다. */
public class CalendarDayItem {

    private final LocalDate date;
    private final boolean inCurrentMonth; // false 면 앞/뒤 달의 날짜(회색)
    private final boolean today;
    private final boolean selected;
    private final DayRecord record;       // 기록이 없으면 null

    public CalendarDayItem(LocalDate date, boolean inCurrentMonth, boolean today,
                           boolean selected, DayRecord record) {
        this.date = date;
        this.inCurrentMonth = inCurrentMonth;
        this.today = today;
        this.selected = selected;
        this.record = record;
    }

    public LocalDate getDate() { return date; }

    public boolean isInCurrentMonth() { return inCurrentMonth; }

    public boolean isToday() { return today; }

    public boolean isSelected() { return selected; }

    /** 기록이 없으면 null. */
    public DayRecord getRecord() { return record; }

    public boolean hasRecord() {
        return record != null && record.hasAnyRecord();
    }
}
