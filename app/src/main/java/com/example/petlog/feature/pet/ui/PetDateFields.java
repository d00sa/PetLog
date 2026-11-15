package com.example.petlog.feature.pet.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;

import androidx.annotation.Nullable;

import com.example.petlog.R;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class PetDateFields {
    private static final int MIN_YEAR = 1990;

    private final Spinner year;
    private final Spinner month;
    private final Spinner day;
    private final LocalDate today;
    private int displayedYear = -1;
    private int displayedMonth = -1;

    PetDateFields(View fields, @Nullable Bundle state, @Nullable String initialDate) {
        year = fields.findViewById(R.id.petDateYear);
        month = fields.findViewById(R.id.petDateMonth);
        day = fields.findViewById(R.id.petDateDay);
        today = LocalDate.now();

        List<String> years = new ArrayList<>();
        years.add(year.getContext().getString(R.string.pet_year));
        for (int value = today.getYear(); value >= MIN_YEAR; value--) {
            years.add(year.getContext().getString(R.string.pet_year_value, value));
        }
        LocalDate initial = parse(initialDate);
        int selectedYear = state != null ? state.getInt("year")
                : (initial == null ? 0 : initial.getYear());
        fill(year, years, selectedYear == 0 ? 0 : today.getYear() - selectedYear + 1);
        updateDaysAndMonths(state != null ? state.getInt("month") : (initial == null ? 0 : initial.getMonthValue()),
                state != null ? state.getInt("day") : (initial == null ? 0 : initial.getDayOfMonth()));

        onSelection(year, () -> updateDaysAndMonths(month.getSelectedItemPosition(), day.getSelectedItemPosition()));
        onSelection(month, () -> updateDaysAndMonths(month.getSelectedItemPosition(), day.getSelectedItemPosition()));
    }

    @Nullable
    private LocalDate parse(@Nullable String initialDate) {
        if (initialDate == null) return null;
        try {
            LocalDate date = LocalDate.parse(initialDate);
            return date.getYear() < MIN_YEAR || date.isAfter(today) ? null : date;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Nullable
    LocalDate value() {
        int yearPosition = year.getSelectedItemPosition();
        int monthValue = month.getSelectedItemPosition();
        int dayValue = day.getSelectedItemPosition();
        if (yearPosition <= 0 || monthValue <= 0 || dayValue <= 0) return null;

        int yearValue = today.getYear() - yearPosition + 1;
        if (dayValue > YearMonth.of(yearValue, monthValue).lengthOfMonth()) return null;
        LocalDate date = LocalDate.of(yearValue, monthValue, dayValue);
        return date.isAfter(today) ? null : date;
    }

    Bundle save() {
        Bundle state = new Bundle();
        int position = year.getSelectedItemPosition();
        state.putInt("year", position <= 0 ? 0 : today.getYear() - position + 1);
        state.putInt("month", month.getSelectedItemPosition());
        state.putInt("day", day.getSelectedItemPosition());
        return state;
    }

    void setEnabled(boolean enabled) {
        year.setEnabled(enabled);
        month.setEnabled(enabled && year.getSelectedItemPosition() > 0);
        day.setEnabled(month.isEnabled() && month.getSelectedItemPosition() > 0);
    }

    private void updateDaysAndMonths(int monthPosition, int dayPosition) {
        int yearPosition = year.getSelectedItemPosition();
        int yearValue = today.getYear() - yearPosition + 1;
        // 상위 날짜가 바뀌면 해당 월과 일의 범위를 다시 만들고, 유효한 선택값만 유지합니다.
        if (displayedYear != yearPosition) {
            int months = yearPosition <= 0 ? 0 : (yearValue == today.getYear() ? today.getMonthValue() : 12);
            fill(month, numbered(month, R.string.pet_month, R.string.pet_month_value, months), monthPosition);
            displayedYear = yearPosition;
            displayedMonth = -1;
        }
        int monthValue = month.getSelectedItemPosition();
        if (displayedMonth != monthValue) {
            int days = 0;
            if (yearPosition > 0 && monthValue > 0) {
                days = yearValue == today.getYear() && monthValue == today.getMonthValue()
                        ? today.getDayOfMonth() : YearMonth.of(yearValue, monthValue).lengthOfMonth();
            }
            fill(day, numbered(day, R.string.pet_day, R.string.pet_day_value, days), dayPosition);
            displayedMonth = monthValue;
        }
        setEnabled(year.isEnabled());
    }

    private static List<String> numbered(Spinner spinner, int placeholder, int pattern, int count) {
        List<String> values = new ArrayList<>();
        values.add(spinner.getContext().getString(placeholder));
        for (int i = 1; i <= count; i++) {
            values.add(spinner.getContext().getString(pattern, i));
        }
        return values;
    }

    static void fill(Spinner spinner, String[] values, int selectedPosition) {
        fill(spinner, Arrays.asList(values), selectedPosition);
    }

    private static void fill(Spinner spinner, List<String> values, int selectedPosition) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(spinner.getContext(),
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selectedPosition < values.size() ? Math.max(0, selectedPosition) : 0);
    }

    static void onSelection(Spinner spinner, Runnable listener) {
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                listener.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }
}
