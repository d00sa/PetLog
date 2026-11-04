package com.example.petlog.feature.care.ui;

import android.app.DatePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.petlog.R;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Category;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Period;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Pet;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Routine;
import com.example.petlog.feature.care.ui.CarePreviewViewModel.Schedule;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class CareFragment extends Fragment {
    private static final int INK = Color.rgb(47, 32, 25);
    private static final int MUTED = Color.rgb(120, 90, 72);
    private static final int YELLOW = Color.rgb(250, 224, 140);
    private static final int PEACH = Color.rgb(255, 237, 223);
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", Locale.KOREAN);
    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    private CarePreviewViewModel preview;

    public CareFragment() {
        super(R.layout.fragment_care);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        preview = new ViewModelProvider(requireActivity()).get(CarePreviewViewModel.class);
        view.findViewById(R.id.care_add_routine).setOnClickListener(v -> showRoutineForm());
        view.findViewById(R.id.care_add_schedule).setOnClickListener(v -> showScheduleForm());
    }

    @Override
    public void onResume() {
        super.onResume();
        render();
    }

    private Pet selectedPet() {
        return preview.pets.get(preview.selectedPet);
    }

    private void render() {
        View view = requireView();
        LocalDate today = LocalDate.now();
        Pet pet = selectedPet();

        LinearLayout petChoices = view.findViewById(R.id.care_pet_choices);
        petChoices.removeAllViews();
        for (int index = 0; index < preview.pets.size(); index++) {
            int choice = index;
            boolean selected = choice == preview.selectedPet;
            MaterialButton button = pill("🐾  " + preview.pets.get(index).name,
                    selected ? YELLOW : PEACH);
            button.setSelected(selected);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginEnd(dp(8));
            petChoices.addView(button, params);
            button.setOnClickListener(v -> {
                preview.selectedPet = choice;
                render();
            });
        }

        text(view, R.id.care_date).setText(today.format(DATE));
        text(view, R.id.care_pet_summary).setText(pet.name + "의 케어");

        List<Routine> remaining = new ArrayList<>();
        List<Routine> completed = new ArrayList<>();
        int dailyTotal = 0;
        int dailyDone = 0;
        for (Routine routine : pet.routines) {
            boolean done = routine.count(today) >= routine.target;
            (done ? completed : remaining).add(routine);
            if (routine.period == Period.DAILY) {
                dailyTotal++;
                if (done) dailyDone++;
            }
        }

        String summary = dailyTotal == 0 ? "등록된 일일 루틴이 없어요."
                : "일일 루틴 " + dailyDone + "/" + dailyTotal + "개 완료";
        int percent = dailyTotal == 0 ? 0 : Math.round(dailyDone * 100f / dailyTotal);
        text(view, R.id.care_daily_summary).setText(summary);
        text(view, R.id.care_progress_percent).setText(dailyTotal == 0 ? "—" : percent + "%");
        CircularProgressIndicator progress = view.findViewById(R.id.care_daily_progress);
        progress.setProgressCompat(percent, false);
        progress.setContentDescription(summary);

        LinearLayout routines = view.findViewById(R.id.care_routine_list);
        routines.removeAllViews();
        if (pet.routines.isEmpty()) {
            addEmpty(routines, "아직 등록된 케어 루틴이 없어요.");
        } else {
            addRoutineGroup(routines, "남은 케어", remaining, today, false);
            addRoutineGroup(routines, "목표를 채운 케어", completed, today, true);
        }

        LinearLayout schedules = view.findViewById(R.id.care_schedule_list);
        schedules.removeAllViews();
        List<Schedule> upcoming = new ArrayList<>();
        for (Schedule schedule : pet.schedules) {
            if (schedule.nextDate(today) != null) upcoming.add(schedule);
        }
        upcoming.sort(Comparator.comparing(schedule -> schedule.nextDate(today)));
        if (upcoming.isEmpty()) addEmpty(schedules, "다가오는 일정이 없어요.");
        for (Schedule schedule : upcoming) {
            LocalDate next = schedule.nextDate(today);
            long days = ChronoUnit.DAYS.between(today, next);
            LinearLayout row = addCard(schedules);
            addBadge(row, days == 0 ? "D-Day" : "D-" + days, YELLOW);
            String detail = next.format(SHORT_DATE) + (schedule.monthly ? " · 매월 반복" : "");
            addDetails(row, schedule.category.icon + "  " + schedule.title, detail, schedule.note);
        }
    }

    private void addRoutineGroup(LinearLayout parent, String title, List<Routine> routines,
                                 LocalDate today, boolean done) {
        if (routines.isEmpty()) return;
        TextView label = label(title + " (" + routines.size() + ")", 13, MUTED, true);
        label.setPadding(0, dp(8), 0, dp(6));
        parent.addView(label);
        for (Routine routine : routines) {
            LinearLayout row = addCard(parent);
            addBadge(row, routine.category.icon, done ? YELLOW : PEACH);
            addDetails(row, routine.title, routine.period.caption + " " + routine.count(today)
                    + "/" + routine.target + "회", routine.note);

            LinearLayout actions = new LinearLayout(requireContext());
            actions.setOrientation(LinearLayout.VERTICAL);
            row.addView(actions);
            if (!done) {
                MaterialButton complete = pill("+1회", YELLOW);
                complete.setContentDescription(routine.title + " 1회 완료");
                actions.addView(complete);
                complete.setOnClickListener(v -> {
                    routine.complete(LocalDate.now());
                    render();
                });
            }
            if (routine.checkedOn(today) > 0) {
                MaterialButton undo = pill("취소", PEACH);
                undo.setContentDescription(routine.title + " 오늘 완료 1회 취소");
                actions.addView(undo);
                undo.setOnClickListener(v -> {
                    routine.undo(LocalDate.now());
                    render();
                });
            } else if (done) {
                TextView check = label("✓", 19, MUTED, true);
                check.setContentDescription("목표 완료");
                actions.addView(check);
            }
        }
    }

    private void showRoutineForm() {
        Pet pet = selectedPet();
        LinearLayout form = form();
        Spinner category = addSpinner(form, "카테고리", categoryLabels());
        category.setSelection(Category.OTHER.ordinal());
        EditText title = addField(form, "항목 이름", false, 60);
        ChipGroup suggestions = new ChipGroup(requireContext());
        suggestions.setVisibility(View.GONE);
        for (String name : new String[]{"산책", "야외배변", "놀이"}) {
            Chip chip = new Chip(requireContext());
            chip.setText(name);
            chip.setChipBackgroundColor(ColorStateList.valueOf(PEACH));
            chip.setTextColor(INK);
            chip.setCheckable(false);
            chip.setOnClickListener(v -> {
                title.setText(name);
                title.setSelection(title.length());
                title.setError(null);
            });
            suggestions.addView(chip);
        }
        form.addView(suggestions);
        EditText note = addField(form, "메모 (선택)", false, 160);
        Spinner period = addSpinner(form, "목표 주기", new String[]{"매일", "매주", "매월"});
        EditText target = addField(form, "목표 횟수 (1~99)", true, 2);
        target.setText("1");

        category.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                suggestions.setVisibility(position == Category.WALK.ordinal()
                        ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                suggestions.setVisibility(View.GONE);
            }
        });

        AlertDialog dialog = showForm(pet.name + "의 루틴 추가", form);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            String number = target.getText().toString().trim();
            int goal = number.isEmpty() ? 0 : Integer.parseInt(number);
            if (goal < 1 || goal > 99) {
                target.setError("1~99 사이의 횟수를 입력해 주세요.");
                return;
            }
            pet.routines.add(new Routine(Category.values()[category.getSelectedItemPosition()],
                    name, note.getText().toString().trim(),
                    Period.values()[period.getSelectedItemPosition()], goal));
            dialog.dismiss();
            render();
        });
    }

    private void showScheduleForm() {
        Pet pet = selectedPet();
        LinearLayout form = form();
        Spinner category = addSpinner(form, "카테고리", categoryLabels());
        category.setSelection(Category.OTHER.ordinal());
        EditText title = addField(form, "일정 이름", false, 60);
        EditText note = addField(form, "장소 또는 메모 (선택)", false, 160);

        final class DateSelection {
            LocalDate date;
        }
        DateSelection selection = new DateSelection();
        MaterialButton dateButton = pill("날짜 선택", PEACH);
        form.addView(dateButton);
        dateButton.setOnClickListener(v -> {
            LocalDate initial = selection.date == null ? LocalDate.now() : selection.date;
            DatePickerDialog picker = new DatePickerDialog(requireContext(),
                    (pickerView, year, month, day) -> {
                        selection.date = LocalDate.of(year, month + 1, day);
                        dateButton.setText(selection.date.format(DATE));
                        dateButton.setError(null);
                    }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
            long startOfToday = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
                    .toInstant().toEpochMilli();
            picker.getDatePicker().setMinDate(startOfToday);
            picker.show();
        });

        MaterialCheckBox monthly = new MaterialCheckBox(requireContext());
        monthly.setText("매월 같은 날짜에 반복");
        form.addView(monthly);
        TextView recurrenceHint = label("해당 날짜가 없는 달에는 마지막 날로 표시해요.",
                12, MUTED, false);
        recurrenceHint.setVisibility(View.GONE);
        form.addView(recurrenceHint);
        monthly.setOnCheckedChangeListener((button, checked) ->
                recurrenceHint.setVisibility(checked ? View.VISIBLE : View.GONE));

        AlertDialog dialog = showForm(pet.name + "의 일정 추가", form);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            if (selection.date == null || selection.date.isBefore(LocalDate.now())) {
                dateButton.setError("오늘 이후 날짜를 선택해 주세요.");
                return;
            }
            pet.schedules.add(new Schedule(Category.values()[category.getSelectedItemPosition()],
                    name, note.getText().toString().trim(), selection.date, monthly.isChecked()));
            dialog.dismiss();
            render();
        });
    }

    private String requiredTitle(EditText title) {
        String value = title.getText().toString().trim();
        if (!value.isEmpty()) return value;
        title.setError("이름을 입력해 주세요.");
        title.requestFocus();
        return null;
    }

    private String[] categoryLabels() {
        Category[] categories = Category.values();
        String[] labels = new String[categories.length];
        for (int i = 0; i < categories.length; i++) {
            labels[i] = categories[i].icon + "  " + categories[i].label;
        }
        return labels;
    }

    private LinearLayout form() {
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(8), dp(24), dp(12));
        form.setFocusableInTouchMode(true);
        return form;
    }

    private AlertDialog showForm(String title, LinearLayout form) {
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(form);
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("닫기", null)
                .setPositiveButton("추가", null)
                .show();
    }

    private Spinner addSpinner(LinearLayout form, String title, String[] choices) {
        TextView label = new TextView(requireContext());
        label.setText(title);
        label.setPadding(0, dp(10), 0, 0);
        form.addView(label);
        Spinner spinner = new Spinner(requireContext());
        spinner.setId(View.generateViewId());
        label.setLabelFor(spinner.getId());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(dp(48));
        form.addView(spinner, new LinearLayout.LayoutParams(-1, -2));
        return spinner;
    }

    private EditText addField(LinearLayout form, String hint, boolean number, int maxLength) {
        EditText field = new EditText(requireContext());
        field.setHint(hint);
        field.setSingleLine();
        field.setInputType(number ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private LinearLayout addCard(LinearLayout parent) {
        MaterialCardView card = new MaterialCardView(requireContext());
        card.setCardBackgroundColor(Color.WHITE);
        card.setCardElevation(0);
        card.setStrokeWidth(0);
        card.setRadius(dp(16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        parent.addView(card, params);

        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(row, new MaterialCardView.LayoutParams(-1, -2));
        return row;
    }

    private void addBadge(LinearLayout row, String value, int background) {
        MaterialCardView badge = new MaterialCardView(requireContext());
        badge.setCardBackgroundColor(background);
        badge.setCardElevation(0);
        badge.setStrokeWidth(0);
        badge.setRadius(dp(16));
        TextView icon = label(value, 13, INK, true);
        icon.setGravity(Gravity.CENTER);
        icon.setPadding(dp(6), dp(8), dp(6), dp(8));
        badge.addView(icon, new MaterialCardView.LayoutParams(-1, -2));
        row.addView(badge, new LinearLayout.LayoutParams(dp(54), -2));
    }

    private void addDetails(LinearLayout row, String title, String detail, String note) {
        LinearLayout column = new LinearLayout(requireContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPaddingRelative(dp(12), 0, dp(6), 0);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        column.addView(label(title, 15, INK, true));
        column.addView(label(detail, 13, MUTED, false));
        if (!note.isEmpty()) column.addView(label(note, 12, MUTED, false));
    }

    private void addEmpty(LinearLayout parent, String message) {
        LinearLayout row = addCard(parent);
        row.addView(label(message, 14, MUTED, false));
    }

    private MaterialButton pill(String value, int color) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setText(value);
        button.setTextColor(INK);
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setCornerRadius(dp(20));
        button.setMinimumWidth(dp(48));
        button.setMinWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setInsetTop(dp(5));
        button.setInsetBottom(dp(5));
        button.setPaddingRelative(dp(12), 0, dp(12), 0);
        return button;
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView label = new TextView(requireContext());
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private TextView text(View view, int id) {
        return view.findViewById(id);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
