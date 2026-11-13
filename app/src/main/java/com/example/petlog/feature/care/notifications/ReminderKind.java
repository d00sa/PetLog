package com.example.petlog.feature.care.notifications;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Locale;

public enum ReminderKind {
    NONE("알림 없음"), WEEK("1주 전"), DAY("1일 전"), HOUR("1시간 전"),
    TEN_MINUTES("10분 전"), CUSTOM("사용자 지정");

    public final String label;

    ReminderKind(String label) {
        this.label = label;
    }

    public String key() {
        return this == NONE ? null : name().toLowerCase(Locale.ROOT);
    }

    public static ReminderKind fromKey(String key) {
        for (ReminderKind kind : values()) {
            if (key != null && key.equals(kind.key())) return kind;
        }
        return NONE;
    }

    public ZonedDateTime at(ZonedDateTime appointment, ZonedDateTime custom) {
        switch (this) {
            case WEEK: return appointment.minusWeeks(1);
            case DAY: return appointment.minusDays(1);
            case HOUR: return appointment.minusHours(1);
            case TEN_MINUTES: return appointment.minusMinutes(10);
            case CUSTOM: return custom;
            default: return null;
        }
    }

    public ZonedDateTime next(ZonedDateTime appointment, ZonedDateTime clicked) {
        switch (this) {
            case WEEK: return DAY.at(appointment, null);
            case DAY: return HOUR.at(appointment, null);
            case HOUR: return TEN_MINUTES.at(appointment, null);
            case TEN_MINUTES: return clicked.plus(Duration.ofMinutes(5));
            default: return null;
        }
    }

    public ReminderKind nextKind() {
        switch (this) {
            case WEEK: return DAY;
            case DAY: return HOUR;
            case HOUR: return TEN_MINUTES;
            default: return CUSTOM;
        }
    }
}
