package com.example.petlog.feature.care.ui;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Build;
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
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.petlog.R;
import com.example.petlog.BuildConfig;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.example.petlog.feature.care.notifications.CareGoalNotifications;
import com.example.petlog.feature.care.notifications.CareGoalWorker;
import com.example.petlog.feature.care.notifications.ReminderKind;
import com.example.petlog.feature.care.data.CareScheduleRepository.PetRow;
import static com.example.petlog.feature.care.data.CareScheduleRepository.completionTime;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import com.example.petlog.feature.care.data.CareRoutineRepository.RoutineRow;
import com.example.petlog.feature.care.data.CareRoutineRepository.RecordRow;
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
import java.time.LocalTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.io.IOException;
import java.util.UUID;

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
    private CareScheduleViewModel cloud;
    private AlertDialog scheduleDialog;
    private String scheduleDraftId;
    private TextView scheduleError;
    private Runnable pendingNotificationTest;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);
    private final ActivityResultLauncher<String> goalNotificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                Runnable test = pendingNotificationTest;
                pendingNotificationTest = null;
                if (granted && test != null && getView() != null) test.run();
            });

    public CareFragment() {
        super(R.layout.fragment_care);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        preview = new ViewModelProvider(requireActivity()).get(CarePreviewViewModel.class);
        cloud = new ViewModelProvider(requireActivity()).get(CareScheduleViewModel.class);
        cloud.state().observe(getViewLifecycleOwner(), state -> {
            renderCloud(state);
            if (scheduleDialog != null && scheduleDialog.isShowing()) {
                scheduleDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!state.busy);
                scheduleError.setText(state.error == null ? "" : state.error);
                if (scheduleDraftId.equals(state.savedId)) scheduleDialog.dismiss();
            }
        });
        view.findViewById(R.id.care_add_routine).setOnClickListener(v -> showRoutineForm());
        view.findViewById(R.id.care_add_schedule).setOnClickListener(v -> showScheduleForm(null, -1));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (BuildConfig.LOCAL_PREVIEW) loadCare();
        else {
            CareGoalNotifications.sync(requireContext());
            cloud.refresh(cloud.state().getValue().petId);
        }
    }

    private void loadCare() {
        try {
            preview.loadForCurrentAccount();
            requireView().findViewById(R.id.care_add_routine).setEnabled(true);
            requireView().findViewById(R.id.care_add_schedule).setEnabled(true);
            render();
        } catch (IOException error) {
            View view = requireView();
            for (int id : new int[]{R.id.care_pet_choices, R.id.care_routine_list,
                    R.id.care_schedule_list}) {
                ((LinearLayout) view.findViewById(id)).removeAllViews();
            }
            text(view, R.id.care_pet_summary).setText("케어를 불러올 수 없어요");
            text(view, R.id.care_daily_summary).setText("로그인 상태와 기기 저장 공간을 확인해 주세요.");
            text(view, R.id.care_progress_percent).setText("—");
            ((CircularProgressIndicator) view.findViewById(R.id.care_daily_progress)).setProgress(0);
            view.findViewById(R.id.care_add_routine).setEnabled(false);
            view.findViewById(R.id.care_add_schedule).setEnabled(false);
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("케어 불러오기 실패")
                    .setMessage("로그인 상태와 기기 저장 공간을 확인한 뒤 다시 시도해 주세요.")
                    .setPositiveButton("다시 시도", (dialog, which) -> loadCare())
                    .setNegativeButton("닫기", null).show();
        }
    }

    private boolean saveChange(Runnable mutation) {
        try {
            preview.change(mutation);
            render();
            return true;
        } catch (IOException error) {
            render();
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("기기 저장 실패")
                    .setMessage("저장 공간을 확인한 뒤 다시 시도해 주세요.")
                    .setPositiveButton("확인", null).show();
            return false;
        }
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
                saveChange(() -> preview.selectedPet = choice);
            });
        }

        renderChecklist(pet.name + "의 케어", pet.routines, today);

        LinearLayout schedules = view.findViewById(R.id.care_local_schedule_list);
        schedules.removeAllViews();
        schedules.addView(label("기기 저장 일정 · " + pet.name, 13, MUTED, true));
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
            if (schedule.time != null) detail += " " + LocalTime.parse(schedule.time).format(TIME);
            addDetails(row, schedule.category.icon + "  " + schedule.title, detail, schedule.note);
            int index = pet.schedules.indexOf(schedule);
            addItemMenu(row, schedule.title + " 일정 메뉴", true, () -> showScheduleForm(null, index),
                    () -> confirmScheduleDeletion(null, index));
        }
        renderCloud(cloud.state().getValue());
    }

    private void renderChecklist(String heading, List<Routine> items, LocalDate today) {
        View view = requireView();
        text(view, R.id.care_date).setText(today.format(DATE));
        text(view, R.id.care_pet_summary).setText(heading);

        List<Routine> remaining = new ArrayList<>();
        List<Routine> completed = new ArrayList<>();
        int dailyTotal = 0;
        int dailyDone = 0;
        for (Routine routine : items) {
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
        if (items.isEmpty()) {
            addEmpty(routines, "아직 등록된 케어 루틴이 없어요.");
        } else {
            addRoutineGroup(routines, "남은 케어", remaining, today, false);
            addRoutineGroup(routines, "목표를 채운 케어", completed, today, true);
        }

    }

    private void renderCloud(CareScheduleViewModel.State state) {
        if (getView() == null) return;
        View view = requireView();
        LinearLayout controls = view.findViewById(R.id.care_cloud_controls);
        LinearLayout list = view.findViewById(R.id.care_schedule_list);
        controls.removeAllViews();
        list.removeAllViews();
        if (BuildConfig.LOCAL_PREVIEW) {
            controls.addView(label("Google 로그인 후 DB 일정을 사용할 수 있어요.", 13, MUTED, false));
            return;
        }
        view.findViewById(R.id.care_local_schedule_list).setVisibility(View.GONE);
        LinearLayout petChoices = view.findViewById(R.id.care_pet_choices);
        petChoices.removeAllViews();
        String petName = "반려견을 선택해 주세요";
        for (PetRow pet : state.pets) {
            if (pet.id.equals(state.petId)) petName = pet.name + "의 케어";
            MaterialButton choice = pill(pet.name, pet.id.equals(state.petId) ? YELLOW : PEACH);
            choice.setSelected(pet.id.equals(state.petId));
            choice.setEnabled(!state.busy);
            choice.setOnClickListener(v -> cloud.refresh(pet.id));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginEnd(dp(8));
            petChoices.addView(choice, params);
        }
        List<Routine> items = new ArrayList<>();
        for (RoutineRow stored : state.routines) {
            Category category;
            try { category = Category.valueOf(stored.category.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException error) { category = Category.OTHER; }
            Routine routine = new Routine(stored.id, category, stored.title,
                    stored.notes == null ? "" : stored.notes,
                    Period.valueOf(stored.period.toUpperCase(Locale.ROOT)), stored.targetCount);
            routine.preferredTime = stored.preferredTime;
            for (RecordRow record : state.records) {
                if (stored.id.equals(record.routineId)) routine.addStoredCheck(record.date());
            }
            items.add(routine);
        }
        renderChecklist(petName, items, LocalDate.now());
        if (state.busy) controls.addView(label("케어를 불러오고 있어요…", 13, MUTED, false));
        if (state.error != null) controls.addView(label(state.error, 13, MUTED, false));
        MaterialButton refresh = pill("새로고침", PEACH);
        refresh.setEnabled(!state.busy);
        refresh.setOnClickListener(v -> cloud.refresh(state.petId));
        controls.addView(refresh);
        if (state.petId != null) addNotificationTests(controls, state);
        if (state.pets.isEmpty() && !state.busy) {
            addEmpty(list, "등록된 반려견이 없어요.");
            MaterialButton register = pill("반려견 탭으로 이동", YELLOW);
            register.setOnClickListener(v -> {
                BottomNavigationView tabs = requireActivity().findViewById(R.id.bottomNavigation);
                tabs.setSelectedItemId(R.id.petFragment);
            });
            controls.addView(register);
        }
        view.findViewById(R.id.care_add_schedule).setEnabled(!state.busy && state.petId != null);
        view.findViewById(R.id.care_add_routine).setEnabled(!state.busy && state.petId != null);
        int upcoming = 0;
        Instant now = Instant.now();
        for (ScheduleRow schedule : state.schedules) {
            LocalDate date = schedule.date();
            if (schedule.completedAt != null || !completionTime(schedule).isAfter(now)) continue;
            upcoming++;
            long days = ChronoUnit.DAYS.between(LocalDate.now(), date);
            LinearLayout row = addCard(list);
            addBadge(row, days == 0 ? "D-Day" : "D-" + days, YELLOW);
            String detail = date.format(SHORT_DATE);
            if (schedule.hasTime) detail += " " + schedule.instant().atZone(ZoneId.systemDefault()).format(TIME);
            if (schedule.reminderKind != null) detail += " · " + ReminderKind.fromKey(schedule.reminderKind).label;
            addDetails(row, schedule.title, detail,
                    schedule.notes == null ? "" : schedule.notes);
            addItemMenu(row, schedule.title + " 일정 메뉴", !state.busy, () -> showScheduleForm(schedule, -1),
                    () -> confirmScheduleDeletion(schedule, -1), () -> cloud.completeSchedule(schedule));
        }
        if (state.petId != null && upcoming == 0 && !state.busy && state.error == null) {
            addEmpty(list, "DB에 등록된 다가오는 일정이 없어요.");
        }
        boolean history = false;
        for (ScheduleRow schedule : state.schedules) {
            if (schedule.completedAt == null && completionTime(schedule).isAfter(now)) continue;
            if (!history) {
                list.addView(label("완료된 일정", 16, INK, true));
                history = true;
            }
            LinearLayout row = addCard(list);
            addBadge(row, "완료", YELLOW);
            addDetails(row, schedule.title, schedule.date().format(SHORT_DATE),
                    schedule.notes == null ? "" : schedule.notes);
            addItemMenu(row, schedule.title + " 일정 메뉴", !state.busy, null,
                    () -> confirmScheduleDeletion(schedule, -1));
        }
    }

    private void addNotificationTests(LinearLayout controls, CareScheduleViewModel.State state) {
        MaterialButton schedule = pill("일정 알림 테스트", PEACH);
        MaterialButton checklist = pill("체크리스트 알림 테스트", PEACH);
        controls.addView(schedule);
        controls.addView(checklist);
        schedule.setEnabled(!state.busy);
        checklist.setEnabled(!state.busy);
        schedule.setOnClickListener(view -> {
            List<String> lines = new ArrayList<>();
            LocalDate today = LocalDate.now();
            for (ScheduleRow row : state.schedules) {
                if (row.completedAt != null || !completionTime(row).isAfter(Instant.now())) continue;
                long days = ChronoUnit.DAYS.between(today, row.date());
                lines.add(row.title + (days == 0 ? " 오늘입니다." : " " + days + "일 전입니다."));
            }
            showNotificationTest(true, lines, "다가오는 일정이 없어요.");
        });
        checklist.setOnClickListener(view -> {
            List<String> lines = new ArrayList<>();
            for (String period : new String[]{"daily", "weekly", "monthly"}) {
                String summary = CareGoalWorker.summarize(state.routines, state.records, LocalDate.now(), period);
                if (!summary.isEmpty()) lines.add(summary);
            }
            showNotificationTest(false, lines, "남은 체크리스트 항목이 없어요.");
        });
    }

    private void showNotificationTest(boolean schedule, List<String> lines, String empty) {
        String message = lines.isEmpty() ? empty : String.join("\n", lines);
        Runnable test = () -> {
            if (!CareGoalNotifications.showTest(requireContext(), schedule, message)) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setMessage("기기 설정에서 해당 알림을 허용해 주세요.")
                        .setPositiveButton("확인", null).show();
            }
        };
        if (Build.VERSION.SDK_INT >= 33 && requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingNotificationTest = test;
            goalNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            test.run();
        }
    }

    private MaterialButton addTimePicker(LinearLayout form, String hint, LocalTime[] time) {
        MaterialButton button = pill(time[0] == null ? hint : time[0].format(TIME), PEACH);
        form.addView(button);
        button.setOnClickListener(view -> {
            LocalTime initial = time[0] == null ? LocalTime.NOON : time[0];
            new TimePickerDialog(requireContext(), (picker, hour, minute) -> {
                time[0] = LocalTime.of(hour, minute);
                button.setText(time[0].format(TIME));
                button.setError(null);
            }, initial.getHour(), initial.getMinute(),
                    android.text.format.DateFormat.is24HourFormat(requireContext())).show();
        });
        return button;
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
                    + "/" + routine.target + "회" + (routine.preferredTime == null ? ""
                    : " · " + LocalTime.parse(routine.preferredTime).format(TIME)), routine.note);

            LinearLayout actions = new LinearLayout(requireContext());
            actions.setOrientation(LinearLayout.VERTICAL);
            row.addView(actions);
            if (!done) {
                MaterialButton complete = pill("+1회", YELLOW);
                complete.setContentDescription(routine.title + " 1회 완료");
                complete.setEnabled(routine.databaseId == null || !cloud.state().getValue().busy);
                actions.addView(complete);
                complete.setOnClickListener(v -> {
                    if (routine.databaseId != null) cloud.complete(routine.databaseId);
                    else saveChange(() -> routine.complete(LocalDate.now()));
                });
            }
            if (routine.checkedOn(today) > 0) {
                MaterialButton undo = pill("취소", PEACH);
                undo.setContentDescription(routine.title + " 오늘 완료 1회 취소");
                undo.setEnabled(routine.databaseId == null || !cloud.state().getValue().busy);
                actions.addView(undo);
                undo.setOnClickListener(v -> {
                    if (routine.databaseId != null) cloud.undo(routine.databaseId);
                    else saveChange(() -> routine.undo(LocalDate.now()));
                });
            } else if (done) {
                TextView check = label("✓", 19, MUTED, true);
                check.setContentDescription("목표 완료");
                actions.addView(check);
            }
            addItemMenu(actions, routine.title + " 체크리스트 메뉴",
                    routine.databaseId == null || !cloud.state().getValue().busy, null,
                    () -> confirmRoutineDeletion(routine));
        }
    }

    private void showRoutineForm() {
        boolean database = !BuildConfig.LOCAL_PREVIEW;
        CareScheduleViewModel.State cloudState = cloud.state().getValue();
        if (database && (cloudState.busy || cloudState.petId == null)) return;
        String petName = database ? "반려견" : selectedPet().name;
        for (PetRow pet : cloudState.pets) {
            if (database && pet.id.equals(cloudState.petId)) petName = pet.name;
        }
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
        LocalTime[] preferredTime = {null};
        MaterialButton timeButton = addTimePicker(form, "선호 시간 선택 (선택)", preferredTime);
        MaterialButton clearTime = pill("시간 설정 해제", PEACH);
        clearTime.setOnClickListener(v -> {
            preferredTime[0] = null;
            timeButton.setText("선호 시간 선택 (선택)");
        });
        form.addView(clearTime);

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

        TextView error = label("", 13, MUTED, false);
        form.addView(error);
        AlertDialog dialog = showForm(petName + "의 루틴 추가", form);
        String draftId = UUID.randomUUID().toString();
        if (database) trackDialog(dialog, draftId, error);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            String number = target.getText().toString().trim();
            int goal = number.isEmpty() ? 0 : Integer.parseInt(number);
            if (goal < 1 || goal > 99) {
                target.setError("1~99 사이의 횟수를 입력해 주세요.");
                return;
            }
            if (database) {
                cloud.addRoutine(draftId, cloudState.petId,
                        Category.values()[category.getSelectedItemPosition()].name().toLowerCase(Locale.ROOT),
                        name, note.getText().toString().trim(),
                        Period.values()[period.getSelectedItemPosition()].name().toLowerCase(Locale.ROOT), goal, preferredTime[0]);
                return;
            }
            Routine routine = new Routine(Category.values()[category.getSelectedItemPosition()],
                    name, note.getText().toString().trim(),
                    Period.values()[period.getSelectedItemPosition()], goal);
            routine.preferredTime = preferredTime[0] == null ? null : preferredTime[0].toString();
            boolean saved = saveChange(() -> selectedPet().routines.add(routine));
            if (saved) dialog.dismiss();
        });
    }

    private void addItemMenu(LinearLayout row, String description, boolean enabled,
                             @Nullable Runnable edit, Runnable delete) {
        addItemMenu(row, description, enabled, edit, delete, null);
    }

    private void addItemMenu(LinearLayout row, String description, boolean enabled,
                             @Nullable Runnable edit, Runnable delete, @Nullable Runnable complete) {
        MaterialButton button = pill("⋮", PEACH);
        button.setContentDescription(description);
        button.setEnabled(enabled);
        row.addView(button);
        button.setOnClickListener(anchor -> {
            PopupMenu menu = new PopupMenu(requireContext(), anchor);
            if (edit != null) {
                menu.getMenu().add("수정").setOnMenuItemClickListener(item -> {
                    edit.run();
                    return true;
                });
            }
            if (complete != null) {
                menu.getMenu().add("완료 처리").setOnMenuItemClickListener(item -> {
                    complete.run();
                    return true;
                });
            }
            menu.getMenu().add("삭제").setOnMenuItemClickListener(item -> {
                delete.run();
                return true;
            });
            menu.show();
        });
    }

    private void confirmScheduleDeletion(@Nullable ScheduleRow stored, int localIndex) {
        String title = stored == null ? selectedPet().schedules.get(localIndex).title : stored.title;
        showDeleteConfirmation("일정 삭제", "‘" + title + "’ 일정을 삭제할까요?",
                stored == null ? null : stored.id,
                () -> cloud.deleteSchedule(stored), () -> selectedPet().schedules.remove(localIndex));
    }

    private void confirmRoutineDeletion(Routine routine) {
        String petId = cloud.state().getValue().petId;
        int localIndex = routine.databaseId == null ? selectedPet().routines.indexOf(routine) : -1;
        showDeleteConfirmation("체크리스트 삭제",
                "‘" + routine.title + "’ 항목을 삭제할까요? 연결된 수행 기록도 함께 삭제돼요.",
                routine.databaseId, () -> cloud.deleteRoutine(petId, routine.databaseId),
                () -> selectedPet().routines.remove(localIndex));
    }

    private void showDeleteConfirmation(String title, String message, @Nullable String databaseId,
                                        Runnable deleteFromDatabase, Runnable deleteLocally) {
        LinearLayout form = form();
        TextView error = label("", 13, MUTED, false);
        form.addView(error);
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setView(form)
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제", null)
                .show();
        trackDialog(dialog, databaseId == null ? UUID.randomUUID().toString() : databaseId, error);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (databaseId != null) deleteFromDatabase.run();
            else if (saveChange(deleteLocally)) dialog.dismiss();
        });
    }

    private void showScheduleForm(@Nullable ScheduleRow stored, int localIndex) {
        boolean database = !BuildConfig.LOCAL_PREVIEW;
        CareScheduleViewModel.State cloudState = cloud.state().getValue();
        if (database && (cloudState.busy || cloudState.petId == null)) return;
        String petName = database ? "" : selectedPet().name;
        if (database) {
            for (PetRow pet : cloudState.pets) {
                if (pet.id.equals(cloudState.petId)) petName = pet.name;
            }
        }
        Schedule local = localIndex < 0 ? null : selectedPet().schedules.get(localIndex);
        boolean editing = stored != null || local != null;
        Category originalCategory = local == null ? Category.OTHER : local.category;
        if (stored != null && stored.category != null) {
            for (Category option : Category.values()) {
                if (option.name().equalsIgnoreCase(stored.category)) originalCategory = option;
            }
        }
        LocalDate originalDate = stored != null ? stored.date() : local == null ? null : local.date;
        LinearLayout form = form();
        Spinner category = addSpinner(form, "카테고리", categoryLabels());
        category.setSelection(originalCategory.ordinal());
        EditText title = addField(form, "일정 이름", false, 60);
        EditText note = addField(form, "장소 또는 메모 (선택)", false, 160);
        if (stored != null) {
            title.setText(stored.title);
            note.setText(stored.notes);
        } else if (local != null) {
            title.setText(local.title);
            note.setText(local.note);
        }

        final class DateSelection {
            LocalDate date = originalDate;
        }
        DateSelection selection = new DateSelection();
        MaterialButton dateButton = pill(originalDate == null ? "날짜 선택" : originalDate.format(DATE), PEACH);
        form.addView(dateButton);
        dateButton.setOnClickListener(v -> {
            LocalDate today = LocalDate.now();
            LocalDate initial = selection.date == null || selection.date.isBefore(today)
                    ? today : selection.date;
            DatePickerDialog picker = new DatePickerDialog(requireContext(),
                    (pickerView, year, month, day) -> {
                        selection.date = LocalDate.of(year, month + 1, day);
                        dateButton.setText(selection.date.format(DATE));
                        dateButton.setError(null);
                    }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
            long startOfToday = today.atStartOfDay(java.time.ZoneId.systemDefault())
                    .toInstant().toEpochMilli();
            picker.getDatePicker().setMinDate(startOfToday);
            picker.show();
        });

        LocalTime[] appointmentTime = {stored != null && stored.hasTime
                ? stored.instant().atZone(ZoneId.systemDefault()).toLocalTime()
                : local != null && local.time != null ? LocalTime.parse(local.time) : null};
        MaterialButton appointmentTimeButton = addTimePicker(form, "일정 시간 선택", appointmentTime);
        ReminderKind[] kinds = ReminderKind.values();
        String[] reminderLabels = new String[kinds.length];
        for (int index = 0; index < kinds.length; index++) reminderLabels[index] = kinds[index].label;
        Spinner reminder = addSpinner(form, "일정 알림", reminderLabels);
        reminder.setSelection(stored == null ? 0 : ReminderKind.fromKey(stored.reminderKind).ordinal());
        ZonedDateTime previousReminder = stored != null && stored.remindAt != null
                ? Instant.parse(stored.remindAt).atZone(ZoneId.systemDefault()) : null;
        LocalDate[] reminderDate = {previousReminder == null ? null : previousReminder.toLocalDate()};
        LocalTime[] reminderTime = {previousReminder == null ? null : previousReminder.toLocalTime()};
        MaterialButton customDate = pill(reminderDate[0] == null ? "알림 날짜 선택" : reminderDate[0].format(DATE), PEACH);
        form.addView(customDate);
        customDate.setOnClickListener(v -> {
            LocalDate initial = reminderDate[0] == null ? LocalDate.now() : reminderDate[0];
            new DatePickerDialog(requireContext(), (picker, year, month, day) -> {
                reminderDate[0] = LocalDate.of(year, month + 1, day);
                customDate.setText(reminderDate[0].format(DATE));
            }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth()).show();
        });
        MaterialButton customTime = addTimePicker(form, "알림 시간 선택", reminderTime);
        customDate.setVisibility(View.GONE);
        customTime.setVisibility(View.GONE);
        reminder.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int visibility = kinds[position] == ReminderKind.CUSTOM ? View.VISIBLE : View.GONE;
                customDate.setVisibility(visibility);
                customTime.setVisibility(visibility);
            }

            @Override public void onNothingSelected(AdapterView<?> parent) {
                customDate.setVisibility(View.GONE);
                customTime.setVisibility(View.GONE);
            }
        });
        if (!database) {
            reminder.setEnabled(false);
            form.addView(label("일정 알림은 로그인한 반려견의 일정에서 설정할 수 있어요.", 12, MUTED, false));
        }

        MaterialCheckBox monthly = new MaterialCheckBox(requireContext());
        monthly.setText("매월 같은 날짜에 반복");
        if (!database) form.addView(monthly);
        TextView recurrenceHint = label("해당 날짜가 없는 달에는 마지막 날로 표시해요.",
                12, MUTED, false);
        recurrenceHint.setVisibility(View.GONE);
        form.addView(recurrenceHint);
        monthly.setOnCheckedChangeListener((button, checked) ->
                recurrenceHint.setVisibility(checked ? View.VISIBLE : View.GONE));
        monthly.setChecked(local != null && local.monthly);

        TextView error = label("", 13, MUTED, false);
        form.addView(error);
        if (database) {
            form.addView(label("한 번 진행하는 날짜 지정 일정을 DB에 저장해요.", 12, MUTED, false));
        }
        AlertDialog dialog = showForm(petName + (editing ? "의 일정 수정" : "의 일정 추가"),
                form, editing ? "저장" : "추가");
        String draftId = stored == null ? UUID.randomUUID().toString() : stored.id;
        trackDialog(dialog, draftId, error);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            boolean keepingRepeatDate = local != null && local.monthly && monthly.isChecked()
                    && local.date.equals(selection.date);
            if (selection.date == null || (selection.date.isBefore(LocalDate.now()) && !keepingRepeatDate)) {
                dateButton.setError("오늘 이후 날짜를 선택해 주세요.");
                return;
            }
            Category selectedCategory = Category.values()[category.getSelectedItemPosition()];
            String notes = note.getText().toString().trim();
            String categoryValue = selectedCategory.name().toLowerCase(Locale.ROOT);
            if (appointmentTime[0] == null) {
                appointmentTimeButton.setError("일정 시간을 선택해 주세요.");
                appointmentTimeButton.requestFocus();
                return;
            }
            ZonedDateTime appointment = selection.date.atTime(appointmentTime[0]).atZone(ZoneId.systemDefault());
            if (database) {
                if (!appointment.toInstant().isAfter(Instant.now())) {
                    appointmentTimeButton.setError("현재보다 늦은 일정 시간을 선택해 주세요.");
                    return;
                }
                ReminderKind kind = kinds[reminder.getSelectedItemPosition()];
                ZonedDateTime custom = reminderDate[0] == null || reminderTime[0] == null ? null
                        : reminderDate[0].atTime(reminderTime[0]).atZone(ZoneId.systemDefault());
                ZonedDateTime alert = kind.at(appointment, custom);
                if (kind != ReminderKind.NONE && (alert == null
                        || !alert.toInstant().isBefore(appointment.toInstant())
                        || (!alert.toInstant().isAfter(Instant.now()) && !sameSavedReminder(stored, kind, alert)))) {
                    error.setText("지금부터 일정 시작 전까지의 알림 날짜와 시간을 선택해 주세요.");
                    return;
                }
                Instant alertAt = alert == null ? null : alert.toInstant();
                if (stored != null) {
                    cloud.updateSchedule(stored, categoryValue, name, notes, appointment.toOffsetDateTime(),
                            kind.key(), alertAt);
                } else {
                    cloud.add(draftId, cloudState.petId, categoryValue, name, notes, appointment.toOffsetDateTime(),
                            kind.key(), alertAt);
                }
                if (kind != ReminderKind.NONE && Build.VERSION.SDK_INT >= 33
                        && requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    goalNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
                }
            } else {
                Schedule schedule = new Schedule(selectedCategory, name, notes, selection.date, monthly.isChecked());
                schedule.time = appointmentTime[0].toString();
                boolean saved = saveChange(() -> {
                    if (localIndex < 0) selectedPet().schedules.add(schedule);
                    else selectedPet().schedules.set(localIndex, schedule);
                });
                if (saved) dialog.dismiss();
            }
        });
    }

    private boolean sameSavedReminder(@Nullable ScheduleRow stored, ReminderKind kind, ZonedDateTime alert) {
        return stored != null && kind.key().equals(stored.reminderKind) && stored.remindAt != null
                && alert.toInstant().equals(Instant.parse(stored.remindAt));
    }

    private void trackDialog(AlertDialog dialog, String draftId, TextView error) {
        scheduleDialog = dialog;
        scheduleDraftId = draftId;
        scheduleError = error;
        dialog.setOnDismissListener(ignored -> {
            if (scheduleDialog == dialog) {
                scheduleDialog = null;
                scheduleDraftId = null;
                scheduleError = null;
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (scheduleDialog != null) scheduleDialog.dismiss();
        super.onDestroyView();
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
        return showForm(title, form, "추가");
    }

    private AlertDialog showForm(String title, LinearLayout form, String positiveLabel) {
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(form);
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("닫기", null)
                .setPositiveButton(positiveLabel, null)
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
