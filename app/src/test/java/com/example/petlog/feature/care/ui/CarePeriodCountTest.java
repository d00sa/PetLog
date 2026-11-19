package com.example.petlog.feature.care.ui;

import static org.junit.Assert.assertEquals;

import com.example.petlog.feature.care.ui.CarePreviewViewModel.Category;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Period;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Routine;

import org.junit.Test;

import java.time.LocalDate;

public class CarePeriodCountTest {
    @Test
    public void weekCrossesMonthBoundaryWhileDailyAndMonthlyCountsReset() {
        LocalDate lastOfMonth = LocalDate.of(2026, 9, 30);
        LocalDate firstOfMonth = lastOfMonth.plusDays(1);
        Routine daily = new Routine(Category.WALK, "daily", "", Period.DAILY, 1);
        Routine weekly = new Routine(Category.WALK, "weekly", "", Period.WEEKLY, 3);
        Routine monthly = new Routine(Category.WALK, "monthly", "", Period.MONTHLY, 3);
        for (Routine routine : new Routine[]{daily, weekly, monthly}) {
            routine.complete(lastOfMonth);
            assertEquals(1, routine.count(lastOfMonth));
        }
        assertEquals(0, daily.count(firstOfMonth));
        assertEquals(1, weekly.count(firstOfMonth));
        assertEquals(0, monthly.count(firstOfMonth));

        weekly.complete(firstOfMonth);
        monthly.complete(firstOfMonth);
        assertEquals(2, weekly.count(firstOfMonth.plusDays(3))); // Sunday
        assertEquals(0, weekly.count(firstOfMonth.plusDays(4))); // Monday
        assertEquals(1, monthly.count(firstOfMonth.plusDays(4)));

        weekly.undo(firstOfMonth);
        monthly.undo(firstOfMonth);
        assertEquals(1, weekly.count(firstOfMonth));
        assertEquals(0, monthly.count(firstOfMonth));
        assertEquals(1, monthly.count(lastOfMonth));
    }
}
