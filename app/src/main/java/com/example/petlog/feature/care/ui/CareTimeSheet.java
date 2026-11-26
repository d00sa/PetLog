package com.example.petlog.feature.care.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.NumberPicker;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.petlog.R;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Category;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class CareTimeSheet {
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);

    private CareTimeSheet() {}

    static BottomSheetDialog show(Context context, @Nullable LocalTime current,
                                  @StringRes int title, @StringRes int help, boolean optional,
                                  Category category, Consumer<LocalTime> onApplied) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View content = LayoutInflater.from(dialog.getContext()).inflate(R.layout.sheet_care_routine_time, null);
        dialog.setContentView(content);
        ((android.widget.TextView) content.findViewById(R.id.care_time_title)).setText(title);
        ((android.widget.TextView) content.findViewById(R.id.care_time_help)).setText(help);

        MaterialButtonToggleGroup period = content.findViewById(R.id.care_time_period);
        NumberPicker hour = content.findViewById(R.id.care_time_hour);
        NumberPicker minute = content.findViewById(R.id.care_time_minute);
        configureWheel(hour, 1, 12);
        configureWheel(minute, 0, 59);
        Consumer<LocalTime> select = time -> {
            hour.setValue((time.getHour() + 11) % 12 + 1);
            minute.setValue(time.getMinute());
            period.check(time.getHour() < 12 ? R.id.care_time_am : R.id.care_time_pm);
        };
        Supplier<LocalTime> selection = () -> {
            int hour24 = hour.getValue() % 12 + (period.getCheckedButtonId() == R.id.care_time_pm ? 12 : 0);
            return LocalTime.of(hour24, minute.getValue());
        };
        select.accept(current == null ? LocalTime.NOON : current);

        MaterialButton apply = content.findViewById(R.id.care_time_apply);
        ChipGroup suggestions = content.findViewById(R.id.care_time_suggestions);
        List<LocalTime> suggestedTimes = CareRoutineTimeHistory.suggestions(context, category);
        int suggestionsVisibility = suggestedTimes.isEmpty() ? View.GONE : View.VISIBLE;
        content.findViewById(R.id.care_time_suggestions_title).setVisibility(suggestionsVisibility);
        suggestions.setVisibility(suggestionsVisibility);
        Runnable updateSelection = () -> {
            LocalTime time = selection.get();
            apply.setText(context.getString(R.string.care_time_apply, time.format(DISPLAY_TIME)));
            for (int index = 0; index < suggestions.getChildCount(); index++) {
                if (time.equals(suggestions.getChildAt(index).getTag())) {
                    suggestions.check(suggestions.getChildAt(index).getId());
                    return;
                }
            }
            suggestions.clearCheck();
        };
        ColorStateList chipTint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.rgb(250, 224, 140), Color.rgb(252, 237, 232)});
        for (LocalTime time : suggestedTimes) {
            Chip chip = new Chip(dialog.getContext());
            chip.setId(View.generateViewId());
            chip.setTag(time);
            chip.setText(time.format(DISPLAY_TIME));
            chip.setTextColor(Color.rgb(47, 32, 25));
            chip.setChipBackgroundColor(chipTint);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setEnsureMinTouchTargetSize(true);
            chip.setOnClickListener(v -> {
                select.accept(time);
                updateSelection.run();
            });
            suggestions.addView(chip);
        }
        hour.setOnValueChangedListener((picker, previous, next) -> updateSelection.run());
        minute.setOnValueChangedListener((picker, previous, next) -> updateSelection.run());
        period.addOnButtonCheckedListener((group, button, checked) -> {
            if (checked) updateSelection.run();
        });
        updateSelection.run();

        apply.setOnClickListener(v -> {
            onApplied.accept(selection.get());
            dialog.dismiss();
        });
        View reset = content.findViewById(R.id.care_time_reset);
        reset.setVisibility(optional ? View.VISIBLE : View.GONE);
        reset.setOnClickListener(v -> {
            onApplied.accept(null);
            dialog.dismiss();
        });
        content.findViewById(R.id.care_time_close).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View background = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (background != null) background.setBackgroundColor(Color.TRANSPARENT);
        return dialog;
    }

    private static void configureWheel(NumberPicker wheel, int min, int max) {
        wheel.setMinValue(min);
        wheel.setMaxValue(max);
        wheel.setWrapSelectorWheel(true);
        wheel.setFormatter(value -> String.format(Locale.ROOT, "%02d", value));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wheel.setSelectionDividerHeight(0);
            wheel.setTextColor(Color.rgb(135, 70, 13));
        }
    }
}
