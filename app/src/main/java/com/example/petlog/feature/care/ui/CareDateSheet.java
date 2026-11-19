package com.example.petlog.feature.care.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.example.petlog.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

final class CareDateSheet {
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy년 M월", Locale.KOREAN);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN);
    private static final DateTimeFormatter SHORTCUT = DateTimeFormatter.ofPattern("M/d", Locale.KOREAN);
    private static final int INK = Color.rgb(47, 32, 25);
    private static final int ORANGE = Color.rgb(147, 77, 19);
    private static final int MUTED = Color.rgb(120, 90, 72);

    private final BottomSheetDialog dialog;
    private final Function<LocalDate, List<String>> eventsByDate;
    private final LocalDate today = LocalDate.now();
    private final LinearLayout grid;
    private final TextView monthText;
    private final TextView selectionText;
    private final TextView eventText;
    private final MaterialButton apply;
    private LocalDate selection;
    private YearMonth month;

    private CareDateSheet(Context context, @Nullable LocalDate selected,
                          Function<LocalDate, List<String>> eventsByDate, Consumer<LocalDate> onApplied) {
        this.eventsByDate = eventsByDate;
        selection = selected == null ? today : selected;
        month = YearMonth.from(selection);
        dialog = new BottomSheetDialog(context);
        View content = LayoutInflater.from(dialog.getContext()).inflate(R.layout.sheet_care_date, null);
        dialog.setContentView(content);
        grid = content.findViewById(R.id.care_date_grid);
        monthText = content.findViewById(R.id.care_date_month);
        selectionText = content.findViewById(R.id.care_date_selection);
        eventText = content.findViewById(R.id.care_date_events);
        apply = content.findViewById(R.id.care_date_apply);
        ChipGroup shortcuts = content.findViewById(R.id.care_date_shortcuts);
        addShortcut(shortcuts, "오늘", today);
        addShortcut(shortcuts, "내일", today.plusDays(1));
        addShortcut(shortcuts, "주말", today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)));

        content.findViewById(R.id.care_date_previous).setOnClickListener(v -> changeMonth(-1));
        content.findViewById(R.id.care_date_next).setOnClickListener(v -> changeMonth(1));
        content.findViewById(R.id.care_date_close).setOnClickListener(v -> dialog.dismiss());
        apply.setOnClickListener(v -> {
            onApplied.accept(selection);
            dialog.dismiss();
        });
        render();
    }

    static BottomSheetDialog show(Context context, @Nullable LocalDate selected,
                                  Function<LocalDate, List<String>> eventsByDate,
                                  Consumer<LocalDate> onApplied) {
        BottomSheetDialog dialog = new CareDateSheet(context, selected, eventsByDate, onApplied).dialog;
        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View background = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (background != null) background.setBackgroundColor(Color.TRANSPARENT);
        return dialog;
    }

    private void addShortcut(ChipGroup parent, String label, LocalDate date) {
        Chip chip = new Chip(dialog.getContext());
        chip.setText(label + " " + date.format(SHORTCUT));
        chip.setChipBackgroundColor(ColorStateList.valueOf(Color.rgb(252, 237, 232)));
        chip.setTextColor(INK);
        chip.setCheckable(false);
        chip.setEnsureMinTouchTargetSize(true);
        chip.setOnClickListener(v -> select(date));
        parent.addView(chip);
    }

    private void select(LocalDate date) {
        selection = date;
        month = YearMonth.from(date);
        render();
    }

    private void changeMonth(long offset) {
        month = month.plusMonths(offset);
        render();
    }

    private void render() {
        monthText.setText(month.format(MONTH));
        grid.removeAllViews();
        LinearLayout weekdays = appendRow();
        for (int index = 0; index < 7; index++) {
            DayOfWeek day = DayOfWeek.of(index == 0 ? 7 : index);
            TextView label = appendCell(weekdays, 28);
            label.setText(day.getDisplayName(TextStyle.NARROW, Locale.KOREAN));
            label.setTextColor(day == DayOfWeek.SUNDAY || day == DayOfWeek.SATURDAY ? ORANGE : MUTED);
        }

        LocalDate first = month.atDay(1);
        int offset = first.getDayOfWeek().getValue() % 7;
        int weeks = (offset + month.lengthOfMonth() + 6) / 7;
        LocalDate date = first.minusDays(offset);
        for (int week = 0; week < weeks; week++) {
            LinearLayout row = appendRow();
            for (int column = 0; column < 7; column++, date = date.plusDays(1)) {
                renderDay(row, date);
            }
        }
        List<String> entries = eventsByDate.apply(selection);
        long until = ChronoUnit.DAYS.between(today, selection);
        String status = until < 0 ? "지난 날짜" : until == 0 ? "오늘" : "D-" + until;
        selectionText.setText(selection.format(DATE) + " · " + status);
        eventText.setText(entries.isEmpty() ? "등록된 케어 일정이 없어요."
                : "등록된 케어 일정\n• " + String.join("\n• ", entries));
        apply.setEnabled(until >= 0);
    }

    private void renderDay(LinearLayout row, LocalDate date) {
        TextView cell = appendCell(row, 42);
        boolean inMonth = YearMonth.from(date).equals(month);
        int count = inMonth ? eventsByDate.apply(date).size() : 0;
        boolean selected = date.equals(selection) && inMonth;
        String number = Integer.toString(date.getDayOfMonth());
        SpannableString value = new SpannableString(number + (count > 0 ? "\n•" : "\n "));
        if (count > 0) value.setSpan(new ForegroundColorSpan(ORANGE), number.length() + 1,
                value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        cell.setText(value);
        cell.setTextColor(inMonth ? INK : Color.rgb(164, 140, 128));
        if (selected || date.equals(today) && inMonth) {
            cell.setBackgroundResource(R.drawable.care_surface);
            ViewCompat.setBackgroundTintList(cell, ColorStateList.valueOf(
                    selected ? Color.rgb(255, 170, 96) : Color.rgb(248, 221, 203)));
            cell.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        if (!inMonth) return;
        cell.setContentDescription(date.format(DATE)
                + (date.equals(today) ? ", 오늘" : "") + (count > 0 ? ", 케어 일정 " + count + "건" : ""));
        cell.setSelected(selected);
        cell.setOnClickListener(v -> select(date));
    }

    private LinearLayout appendRow() {
        LinearLayout row = new LinearLayout(dialog.getContext());
        grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView appendCell(LinearLayout row, int heightDp) {
        TextView cell = new TextView(dialog.getContext());
        cell.setGravity(Gravity.CENTER);
        cell.setIncludeFontPadding(false);
        cell.setTextSize(14);
        int height = Math.round(heightDp * cell.getResources().getDisplayMetrics().density);
        row.addView(cell, new LinearLayout.LayoutParams(0, height, 1));
        return cell;
    }
}
