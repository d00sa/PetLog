package com.example.petlog.feature.care.notifications;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ReminderKindTest {
    @Test public void weekAndDayPreserveLocalAppointmentTime() {
        ZonedDateTime appointment = ZonedDateTime.of(2026, 11, 10, 15, 0, 0, 0,
                ZoneId.of("Asia/Seoul"));
        assertEquals(appointment.withDayOfMonth(3), ReminderKind.WEEK.at(appointment, null));
        assertEquals(appointment.withDayOfMonth(9), ReminderKind.DAY.at(appointment, null));
    }

    @Test public void snoozeFollowsTheReminderSequence() {
        ZonedDateTime appointment = ZonedDateTime.parse("2026-11-10T15:00:00+09:00");
        assertEquals(appointment.minusDays(1), ReminderKind.WEEK.next(appointment, appointment.minusWeeks(1)));
        assertEquals(appointment.minusHours(1), ReminderKind.DAY.next(appointment, appointment.minusDays(1)));
        assertEquals(appointment.minusMinutes(10), ReminderKind.HOUR.next(appointment, appointment.minusHours(1)));
        assertEquals(appointment.minusMinutes(4),
                ReminderKind.TEN_MINUTES.next(appointment, appointment.minusMinutes(9)));
        assertNull(ReminderKind.CUSTOM.next(appointment, appointment.minusMinutes(30)));
    }
}
