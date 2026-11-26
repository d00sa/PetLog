package com.example.petlog.feature.care.ui;

import android.Manifest;
import android.app.DatePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.petlog.R;
import com.example.petlog.BuildConfig;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.example.petlog.feature.pet.ui.PetViewModel;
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
import com.google.android.material.button.MaterialButtonToggleGroup;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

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
    private View scheduleSave;
    private BottomSheetDialog carePicker;
    private boolean completedRoutinesExpanded;
    private boolean completedSchedulesExpanded;
    private final BroadcastReceiver calendarDateChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BuildConfig.LOCAL_PREVIEW) loadCare();
            else cloud.refresh(cloud.state().getValue().petId);
        }
    };
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);
    private final ActivityResultLauncher<String> goalNotificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {});

    public CareFragment() {
        super(R.layout.fragment_care);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.findViewById(R.id.care_account_settings).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_open_account_settings));
        preview = new ViewModelProvider(requireActivity()).get(CarePreviewViewModel.class);
        cloud = new ViewModelProvider(requireActivity()).get(CareScheduleViewModel.class);
        cloud.state().observe(getViewLifecycleOwner(), state -> {
            renderCloud(state);
            if (scheduleDialog != null && scheduleDialog.isShowing()) {
                scheduleSave.setEnabled(!state.busy);
                scheduleError.setText(state.error == null ? "" : state.error);
                scheduleError.setVisibility(state.error == null ? View.GONE : View.VISIBLE);
                if (scheduleDraftId.equals(state.savedId)) scheduleDialog.dismiss();
            }
        });
        view.findViewById(R.id.care_add_routine).setOnClickListener(v -> showRoutineForm());
        view.findViewById(R.id.care_add_schedule).setOnClickListener(v -> showScheduleForm(null, -1));
    }

    @Override
    public void onResume() {
        super.onResume();
        IntentFilter calendarChanges = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        calendarChanges.addAction(Intent.ACTION_TIME_CHANGED);
        calendarChanges.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(requireContext(), calendarDateChanged, calendarChanges,
                ContextCompat.RECEIVER_NOT_EXPORTED);
        if (BuildConfig.LOCAL_PREVIEW) loadCare();
        else {
            String profilePet = new ViewModelProvider(requireActivity())
                    .get(PetViewModel.class).selectedPetId();
            cloud.refresh(profilePet != null ? profilePet : cloud.state().getValue().petId);
        }
    }

    @Override
    public void onPause() {
        requireContext().unregisterReceiver(calendarDateChanged);
        super.onPause();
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
            ((LinearLayout) view.findViewById(R.id.care_progress_group)).removeAllViews();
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

        renderChecklist(pet.routines, today);

        LinearLayout schedules = view.findViewById(R.id.care_local_schedule_list);
        schedules.removeAllViews();
        schedules.addView(label("기기 저장 일정 · " + pet.name, 13, MUTED, true));
        List<Schedule> upcoming = new ArrayList<>(pet.schedules);
        upcoming.sort(Comparator.comparing(schedule -> schedule.nextDate(today)));
        if (upcoming.isEmpty()) addEmpty(schedules, "다가오는 일정이 없어요.");
        for (Schedule schedule : upcoming) {
            LocalDate next = schedule.nextDate(today);
            long days = ChronoUnit.DAYS.between(today, next);
            LinearLayout row = addCard(schedules);
            boolean expired = days < 0 || (days == 0 && schedule.time != null
                    && !LocalTime.parse(schedule.time).isAfter(LocalTime.now()));
            addBadge(row, expired ? "기한 지남" : days == 0 ? "D-Day" : "D-" + days,
                    expired ? Color.rgb(255, 210, 207) : YELLOW);
            String detail = next.format(SHORT_DATE) + (schedule.monthly ? " · 매월 반복" : "");
            if (schedule.time != null) detail += " " + LocalTime.parse(schedule.time).format(TIME);
            addDetails(row, schedule.category.icon + "  " + schedule.title, detail, schedule.note);
            int index = pet.schedules.indexOf(schedule);
            addItemMenu(row, schedule.title + " 일정 메뉴", true, () -> showScheduleForm(null, index),
                    () -> confirmScheduleDeletion(null, index));
        }
        renderCloud(cloud.state().getValue());
    }

    private void renderChecklist(List<Routine> items, LocalDate today) {
        View view = requireView();
        text(view, R.id.care_date).setText(today.format(SHORT_DATE));

        List<Routine> remaining = new ArrayList<>();
        List<Routine> completed = new ArrayList<>();
        int[] targets = new int[Period.values().length];
        int[] counts = new int[targets.length];
        for (Routine routine : items) {
            int count = routine.count(today);
            (count >= routine.target ? completed : remaining).add(routine);
            targets[routine.period.ordinal()] += routine.target;
            counts[routine.period.ordinal()] += Math.min(count, routine.target);
        }

        LinearLayout report = view.findViewById(R.id.care_progress_group);
        report.removeAllViews();
        for (Period period : Period.values()) {
            int index = period.ordinal();
            int target = targets[index];
            int count = counts[index];
            int percent = target == 0 ? 0 : count == target ? 100 : count * 100 / target;
            View card = getLayoutInflater().inflate(R.layout.item_care_progress, report, false);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) card.getLayoutParams();
            if (index > 0) params.setMarginStart(dp(8));
            report.addView(card, params);
            text(card, R.id.care_period_label).setText(period.caption);
            text(card, R.id.care_period_percent).setText(target == 0 ? "—" : percent + "%");
            text(card, R.id.care_period_count).setText(target == 0 ? "목표 없음"
                    : count + "/" + target + "회" + (count == target ? " 달성" : ""));
            CircularProgressIndicator progress = card.findViewById(R.id.care_period_progress);
            progress.setIndicatorColor(period == Period.WEEKLY ? Color.rgb(163, 130, 35)
                    : period == Period.MONTHLY ? Color.rgb(183, 102, 22) : Color.rgb(234, 131, 55));
            progress.setProgressCompat(percent, false);
        }

        LinearLayout routines = view.findViewById(R.id.care_routine_list);
        routines.removeAllViews();
        if (items.isEmpty()) {
            addEmpty(routines, "아직 등록된 케어 루틴이 없어요.");
        } else {
            addRoutineGroup(routines, "남은 케어", remaining, today, false);
            if (!completed.isEmpty()) {
                LinearLayout group = collapsible(routines, "목표를 채운 케어", completed.size(),
                        completedRoutinesExpanded, expanded -> completedRoutinesExpanded = expanded);
                addRoutineGroup(group, null, completed, today, true);
            }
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
        for (PetRow pet : state.pets) {
            MaterialButton choice = pill((pet.id.equals(state.petId) ? "✓  " : "") + pet.name,
                    pet.id.equals(state.petId) ? YELLOW : Color.WHITE);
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
        renderChecklist(items, LocalDate.now());
        if (state.busy) controls.addView(label("케어를 불러오고 있어요…", 13, MUTED, false));
        if (state.error != null) controls.addView(label(state.error, 13, MUTED, false));
        if (state.pets.isEmpty() && !state.busy && state.error == null) {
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
            if (schedule.completedAt != null) continue;
            upcoming++;
            long days = ChronoUnit.DAYS.between(LocalDate.now(), date);
            LinearLayout row = addCard(list);
            boolean expired = !completionTime(schedule).isAfter(now);
            addBadge(row, expired ? "기한 지남" : days == 0 ? "D-Day" : "D-" + days,
                    expired ? PEACH : YELLOW);
            String detail = date.format(SHORT_DATE);
            if (schedule.hasTime) detail += " " + schedule.instant().atZone(ZoneId.systemDefault()).format(TIME);
            if (schedule.reminderKind != null) detail += " · " + ReminderKind.fromKey(schedule.reminderKind).label;
            if (schedule.sharedGroupId != null) detail += "\n" + sharedScheduleLabel(schedule, state.pets);
            addDetails(row, schedule.title, detail,
                    schedule.notes == null ? "" : schedule.notes);
            MaterialButton finish = compactButton(expired ? "완료" : "✓", PEACH);
            finish.setContentDescription(schedule.title + " 완료 처리");
            finish.setEnabled(!state.busy);
            finish.setOnClickListener(v -> {
                if (schedule.sharedGroupId == null) {
                    cloud.completeSchedule(schedule);
                } else {
                    new MaterialAlertDialogBuilder(requireContext())
                            .setMessage("모든 대상 반려견의 공통 일정을 완료할까요?")
                            .setNegativeButton("취소", null)
                            .setPositiveButton("완료", (dialog, which) -> cloud.completeSchedule(schedule)).show();
                }
            });
            row.addView(finish);
            addItemMenu(row, schedule.title + " 일정 메뉴", !state.busy, () -> showScheduleForm(schedule, -1),
                    () -> confirmScheduleDeletion(schedule, -1));
        }
        if (state.petId != null && upcoming == 0 && !state.busy && state.error == null) {
            addEmpty(list, "남은 케어 일정이 없어요.");
        }
        int historyCount = (int) state.schedules.stream().filter(row -> row.completedAt != null).count();
        if (historyCount == 0) return;
        LinearLayout history = collapsible(list, "완료된 일정", historyCount,
                completedSchedulesExpanded, value -> completedSchedulesExpanded = value);
        for (ScheduleRow schedule : state.schedules) {
            if (schedule.completedAt == null) continue;
            LinearLayout row = addCard(history);
            addBadge(row, "완료", YELLOW);
            addDetails(row, schedule.title, schedule.date().format(SHORT_DATE)
                            + (schedule.sharedGroupId == null ? "" : "\n" + sharedScheduleLabel(schedule, state.pets)),
                    schedule.notes == null ? "" : schedule.notes);
            addItemMenu(row, schedule.title + " 일정 메뉴", !state.busy, null,
                    () -> confirmScheduleDeletion(schedule, -1));
        }
    }

    private LinearLayout collapsible(LinearLayout parent, String heading, int count, boolean expanded,
                                     java.util.function.Consumer<Boolean> onToggle) {
        MaterialButton toggle = pill("", PEACH);
        toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        parent.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout group = new LinearLayout(requireContext());
        group.setOrientation(LinearLayout.VERTICAL);
        group.setVisibility(expanded ? View.VISIBLE : View.GONE);
        parent.addView(group);
        String title = heading + " (" + count + ")";
        toggle.setText(title + (expanded ? "  ▴" : "  ▾"));
        toggle.setOnClickListener(v -> {
            boolean open = group.getVisibility() != View.VISIBLE;
            group.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(title + (open ? "  ▴" : "  ▾"));
            onToggle.accept(open);
        });
        return group;
    }

    private String sharedScheduleLabel(ScheduleRow schedule, List<PetRow> pets) {
        List<String> names = new ArrayList<>();
        for (PetRow pet : pets) {
            if (schedule.sharedPetIds.contains(pet.id)) names.add(pet.name);
        }
        return names.isEmpty() ? "공통 일정" : "공통 일정 · " + String.join(", ", names);
    }

    private MaterialButton addTimePicker(LinearLayout form, @StringRes int title, LocalTime[] time,
                                        Supplier<Category> category) {
        MaterialButton button = pill(time[0] == null ? getString(title) : time[0].format(TIME), PEACH);
        form.addView(button);
        button.setOnClickListener(view -> trackPicker(CareTimeSheet.show(requireContext(),
                time[0], title, R.string.care_appointment_time_help, false, category.get(), selection -> {
            time[0] = selection;
            button.setText(selection.format(TIME));
            button.setError(null);
        })));
        return button;
    }

    private void trackPicker(BottomSheetDialog picker) {
        carePicker = picker;
        picker.setOnDismissListener(dialog -> {
            if (carePicker == picker) carePicker = null;
        });
    }

    private void addRoutineGroup(LinearLayout parent, String title, List<Routine> routines,
                                 LocalDate today, boolean done) {
        if (routines.isEmpty()) return;
        if (title != null) parent.addView(label(title, 13, MUTED, true));
        for (Routine routine : routines) {
            LinearLayout row = addCard(parent);
            addBadge(row, routine.category.icon, done ? YELLOW : PEACH);
            addDetails(row, routine.title, routine.period.caption + " " + routine.count(today)
                    + "/" + routine.target + "회" + (routine.preferredTime == null ? ""
                    : " · " + getString(R.string.care_routine_time_detail,
                            LocalTime.parse(routine.preferredTime).format(TIME))), routine.note);

            LinearLayout actions = new LinearLayout(requireContext());
            actions.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(actions);
            if (!done) {
                MaterialButton complete = compactButton("+1회", Color.rgb(255, 169, 92));
                complete.setContentDescription(routine.title + " 1회 완료");
                complete.setEnabled(routine.databaseId == null || !cloud.state().getValue().busy);
                actions.addView(complete);
                complete.setOnClickListener(v -> {
                    if (routine.databaseId != null) cloud.complete(routine.databaseId);
                    else saveChange(() -> routine.complete(LocalDate.now()));
                });
            }
            Runnable undoCheck = routine.checkedOn(today) == 0 ? null : () -> {
                if (routine.databaseId != null) cloud.undo(routine.databaseId);
                else saveChange(() -> routine.undo(LocalDate.now()));
            };
            if (done && undoCheck != null) {
                MaterialButton undo = compactButton("취소", PEACH);
                undo.setContentDescription(routine.title + " 오늘 완료 1회 취소");
                undo.setEnabled(routine.databaseId == null || !cloud.state().getValue().busy);
                actions.addView(undo);
                undo.setOnClickListener(v -> undoCheck.run());
            } else if (done) {
                TextView check = label("✓", 19, MUTED, true);
                check.setContentDescription("목표 완료");
                actions.addView(check);
            }
            addItemMenu(actions, routine.title + " 체크리스트 메뉴",
                    routine.databaseId == null || !cloud.state().getValue().busy, null,
                    () -> confirmRoutineDeletion(routine), done ? null : undoCheck);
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
        View editor = getLayoutInflater().inflate(R.layout.dialog_care_routine, null);
        text(editor, R.id.care_routine_pet_name).setText(petName);
        Category[] category = {Category.OTHER};
        LinearLayout categories = editor.findViewById(R.id.care_routine_categories);
        addRoutineCategories(categories, category);

        EditText title = editor.findViewById(R.id.care_routine_name);
        EditText note = editor.findViewById(R.id.care_routine_note);
        styleEditorField(title);
        styleEditorField(note);

        MaterialButtonToggleGroup period = editor.findViewById(R.id.care_routine_period);
        EditText target = editor.findViewById(R.id.care_routine_target);
        editor.findViewById(R.id.care_routine_decrease).setOnClickListener(v -> stepRoutineTarget(target, -1));
        editor.findViewById(R.id.care_routine_increase).setOnClickListener(v -> stepRoutineTarget(target, 1));

        LocalTime[] preferredTime = {null};
        MaterialButton timeButton = editor.findViewById(R.id.care_routine_time);
        View clearTime = editor.findViewById(R.id.care_routine_clear_time);
        Consumer<LocalTime> setPreferredTime = selection -> {
            preferredTime[0] = selection;
            timeButton.setText(selection == null ? getString(R.string.care_routine_time_empty)
                    : selection.format(TIME));
            clearTime.setVisibility(selection == null ? View.GONE : View.VISIBLE);
        };
        timeButton.setOnClickListener(v -> trackPicker(CareTimeSheet.show(requireContext(),
                preferredTime[0], R.string.care_routine_time_title, R.string.care_routine_time_help,
                true, category[0], setPreferredTime)));
        clearTime.setOnClickListener(v -> {
            setPreferredTime.accept(null);
            timeButton.requestFocus();
        });

        View save = editor.findViewById(R.id.care_routine_save);
        AlertDialog dialog = showCareEditor(editor);
        String draftId = UUID.randomUUID().toString();
        trackDialog(dialog, draftId, text(editor, R.id.care_routine_save_error), save);
        save.setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            int goal = routineTarget(target);
            if (goal < 1 || goal > 99) {
                target.setError("1~99 사이의 횟수를 입력해 주세요.");
                target.requestFocus();
                return;
            }
            int periodId = period.getCheckedButtonId();
            Period selectedPeriod = periodId == R.id.care_routine_weekly ? Period.WEEKLY
                    : periodId == R.id.care_routine_monthly ? Period.MONTHLY : Period.DAILY;
            String memo = note.getText().toString().trim();
            if (database) {
                cloud.addRoutine(draftId, cloudState.petId,
                        category[0].name().toLowerCase(Locale.ROOT), name, memo,
                        selectedPeriod.name().toLowerCase(Locale.ROOT), goal, preferredTime[0]);
                return;
            }
            Routine routine = new Routine(category[0], name, memo, selectedPeriod, goal);
            routine.preferredTime = preferredTime[0] == null ? null : preferredTime[0].toString();
            boolean saved = saveChange(() -> selectedPet().routines.add(routine));
            if (saved) {
                CareRoutineTimeHistory.record(requireContext(), preferredTime[0]);
                dialog.dismiss();
            }
        });
    }

    private void addRoutineCategories(LinearLayout categories, Category[] selected) {
        List<MaterialButton> buttons = new ArrayList<>();
        ColorStateList tint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{YELLOW, Color.WHITE});
        LinearLayout row = null;
        for (Category option : Category.values()) {
            if (buttons.size() % 3 == 0) {
                row = new LinearLayout(requireContext());
                row.setWeightSum(3);
                categories.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            MaterialButton button = pill(option.icon + "\n" + option.label, Color.WHITE);
            button.setCheckable(true);
            button.setBackgroundTintList(tint);
            button.setChecked(option == selected[0]);
            button.setPaddingRelative(dp(4), dp(6), dp(4), dp(6));
            button.setMinHeight(dp(76));
            button.setMinimumHeight(dp(76));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.setMarginEnd(dp(6));
            row.addView(button, params);
            buttons.add(button);
            button.setOnClickListener(v -> {
                selected[0] = option;
                for (MaterialButton choice : buttons) choice.setChecked(choice == button);
            });
        }
        int emptyColumns = (3 - buttons.size() % 3) % 3;
        if (emptyColumns > 0) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 1, emptyColumns);
            params.setMarginEnd(dp(6) * emptyColumns);
            row.addView(new Space(requireContext()), params);
        }
    }

    private int routineTarget(EditText target) {
        String value = target.getText().toString().trim();
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    private void stepRoutineTarget(EditText target, int step) {
        int value = Math.max(1, Math.min(99, routineTarget(target) + step));
        target.setText(String.valueOf(value));
        target.setSelection(target.length());
        target.setError(null);
    }

    private void addItemMenu(LinearLayout row, String description, boolean enabled,
                             @Nullable Runnable edit, Runnable delete) {
        addItemMenu(row, description, enabled, edit, delete, null);
    }

    private void addItemMenu(LinearLayout row, String description, boolean enabled,
                             @Nullable Runnable edit, Runnable delete, @Nullable Runnable undo) {
        MaterialButton button = compactButton("⋮", Color.WHITE);
        button.setContentDescription(description);
        button.setEnabled(enabled);
        row.addView(button);
        button.setOnClickListener(anchor -> {
            List<CareOption> options = new ArrayList<>();
            if (edit != null) {
                options.add(new CareOption(getString(R.string.care_options_edit), false, INK, edit));
            }
            if (undo != null) {
                options.add(new CareOption(getString(R.string.care_options_undo), false, INK, undo));
            }
            options.add(new CareOption(getString(R.string.care_options_delete), false,
                    Color.rgb(143, 48, 34), delete));
            showCareOptions(description, options);
        });
    }

    private static final class CareOption {
        final String label;
        final boolean selected;
        final int textColor;
        final Runnable action;

        CareOption(String label, boolean selected, int textColor, Runnable action) {
            this.label = label;
            this.selected = selected;
            this.textColor = textColor;
            this.action = action;
        }
    }

    private void showCareOptions(String title, List<CareOption> options) {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View content = getLayoutInflater().inflate(R.layout.sheet_care_options, null);
        text(content, R.id.care_options_title).setText(title);
        LinearLayout list = content.findViewById(R.id.care_options_list);
        for (CareOption option : options) {
            MaterialButton choice = pill(option.label, option.selected ? YELLOW : PEACH);
            choice.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            choice.setTextColor(option.textColor);
            choice.setSelected(option.selected);
            if (option.selected) {
                choice.setIconResource(R.drawable.care_ic_check);
                choice.setIconTint(ColorStateList.valueOf(option.textColor));
                choice.setIconGravity(MaterialButton.ICON_GRAVITY_END);
            }
            list.addView(choice, new LinearLayout.LayoutParams(-1, -2));
            choice.setOnClickListener(v -> {
                dialog.dismiss();
                option.action.run();
            });
        }
        content.findViewById(R.id.care_options_close).setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(content);
        trackPicker(dialog);
        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View background = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (background != null) background.setBackgroundColor(Color.TRANSPARENT);
    }

    private void confirmScheduleDeletion(@Nullable ScheduleRow stored, int localIndex) {
        String title = stored == null ? selectedPet().schedules.get(localIndex).title : stored.title;
        String message = "‘" + title + "’ 일정을 삭제할까요?";
        if (stored != null && stored.sharedGroupId != null) {
            message += " 모든 대상 반려견의 일정이 함께 삭제돼요.";
        }
        showDeleteConfirmation("일정 삭제", message,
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
        View editor = getLayoutInflater().inflate(R.layout.dialog_care_schedule, null);
        LinearLayout form = editor.findViewById(R.id.care_editor_fields);
        text(editor, R.id.care_editor_heading).setText(editing ? "케어 일정 수정" : "새 케어 일정 등록");
        ChipGroup pets = editor.findViewById(R.id.care_editor_pets);
        Chip activePet = choiceChip(petName);
        activePet.setChecked(true);
        activePet.setClickable(false);
        pets.addView(activePet);
        List<Chip> additionalPets = new ArrayList<>();
        if (database && !editing) {
            for (PetRow pet : cloudState.pets) {
                if (pet.id.equals(cloudState.petId)) continue;
                Chip choice = choiceChip(pet.name);
                choice.setTag(pet.id);
                pets.addView(choice);
                additionalPets.add(choice);
            }
        } else if (stored != null && stored.sharedGroupId != null) {
            for (PetRow pet : cloudState.pets) {
                if (pet.id.equals(cloudState.petId) || !stored.sharedPetIds.contains(pet.id)) continue;
                Chip member = choiceChip(pet.name);
                member.setChecked(true);
                member.setClickable(false);
                pets.addView(member);
            }
            form.addView(label("공통 일정의 변경 사항은 모든 대상 반려견에게 반영돼요.", 13, MUTED, false));
        }
        ChipGroup categories = editor.findViewById(R.id.care_editor_categories);
        for (Category option : Category.values()) {
            Chip chip = choiceChip(option.icon + " " + option.label);
            chip.setTag(option);
            categories.addView(chip);
            if (option == originalCategory) categories.check(chip.getId());
        }
        form.addView(label("일정 제목", 14, INK, true));
        EditText title = addField(form, "일정 이름", 60);
        styleEditorField(title);
        EditText note = new EditText(requireContext());
        note.setHint("장소 또는 메모 (선택)");
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        note.setMinLines(2);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        styleEditorField(note);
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
        form.addView(label("날짜 및 시간", 14, INK, true));
        LinearLayout dateTime = new LinearLayout(requireContext());
        form.addView(dateTime, new LinearLayout.LayoutParams(-1, -2));
        MaterialButton dateButton = pill(originalDate == null ? "날짜 선택" : originalDate.format(DATE), PEACH);
        dateTime.addView(dateButton, new LinearLayout.LayoutParams(0, -2, 1));
        dateButton.setOnClickListener(v -> trackPicker(CareDateSheet.show(requireContext(), selection.date,
                scheduleCalendarEntries(database, cloudState.schedules, stored, local), date -> {
                    selection.date = date;
                    dateButton.setText(date.format(DATE));
                    dateButton.setError(null);
                })));

        LocalTime[] appointmentTime = {stored != null && stored.hasTime
                ? stored.instant().atZone(ZoneId.systemDefault()).toLocalTime()
                : local != null && local.time != null ? LocalTime.parse(local.time) : null};
        MaterialButton appointmentTimeButton = addTimePicker(dateTime, R.string.care_appointment_time,
                appointmentTime, () -> selectedScheduleCategory(categories));
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(0, -2, 1);
        timeParams.setMarginStart(dp(8));
        appointmentTimeButton.setLayoutParams(timeParams);
        ReminderKind[] selectedReminder = {stored == null ? ReminderKind.NONE
                : ReminderKind.fromKey(stored.reminderKind)};
        MaterialButton reminder = pill(selectedReminder[0].label, PEACH);
        reminder.setId(R.id.care_schedule_reminder);
        reminder.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        reminder.setIconResource(R.drawable.diary_ic_chevron_right);
        reminder.setIconTint(ColorStateList.valueOf(MUTED));
        reminder.setIconGravity(MaterialButton.ICON_GRAVITY_END);
        TextView reminderLabel = label(getString(R.string.care_schedule_reminder_label), 14, INK, true);
        reminderLabel.setLabelFor(reminder.getId());
        form.addView(reminderLabel);
        form.addView(reminder, new LinearLayout.LayoutParams(-1, -2));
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
        MaterialButton customTime = addTimePicker(form, R.string.care_custom_reminder_time,
                reminderTime, () -> Category.OTHER);
        Runnable renderReminder = () -> {
            ReminderKind kind = selectedReminder[0];
            reminder.setText(kind.label);
            reminder.setContentDescription(getString(R.string.care_schedule_reminder_summary, kind.label));
            int visibility = kind == ReminderKind.CUSTOM ? View.VISIBLE : View.GONE;
            customDate.setVisibility(visibility);
            customTime.setVisibility(visibility);
        };
        renderReminder.run();
        reminder.setOnClickListener(v -> {
            List<CareOption> options = new ArrayList<>();
            for (ReminderKind kind : ReminderKind.values()) {
                options.add(new CareOption(kind.label, kind == selectedReminder[0], INK, () -> {
                    selectedReminder[0] = kind;
                    renderReminder.run();
                }));
            }
            showCareOptions(getString(R.string.care_schedule_reminder_label), options);
        });
        if (!database) {
            reminder.setEnabled(false);
            form.addView(label("일정 알림은 로그인한 반려견의 일정에서 설정할 수 있어요.", 12, MUTED, false));
        }
        form.addView(label("준비사항 및 메모", 14, INK, true));
        form.addView(note, new LinearLayout.LayoutParams(-1, -2));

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
        MaterialButton save = editor.findViewById(R.id.care_editor_save);
        save.setText(editing ? "저장" : "일정 등록 완료");
        AlertDialog dialog = showCareEditor(editor);
        String draftId = stored == null ? UUID.randomUUID().toString() : stored.id;
        trackDialog(dialog, draftId, error, save);
        save.setOnClickListener(v -> {
            String name = requiredTitle(title);
            if (name == null) return;
            boolean keepingRepeatDate = local != null && local.monthly && monthly.isChecked()
                    && local.date.equals(selection.date);
            if (selection.date == null || (selection.date.isBefore(LocalDate.now()) && !keepingRepeatDate)) {
                dateButton.setError("오늘 이후 날짜를 선택해 주세요.");
                return;
            }
            Category selectedCategory = selectedScheduleCategory(categories);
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
                ReminderKind kind = selectedReminder[0];
                ZonedDateTime custom = reminderDate[0] == null || reminderTime[0] == null ? null
                        : reminderDate[0].atTime(reminderTime[0]).atZone(ZoneId.systemDefault());
                ZonedDateTime alert = kind.at(appointment, custom);
                if (kind != ReminderKind.NONE && (alert == null
                        || !alert.toInstant().isBefore(appointment.toInstant())
                        || (!alert.toInstant().isAfter(Instant.now()) && !sameSavedReminder(stored, kind, alert)))) {
                    error.setText("지금부터 일정 시작 전까지의 알림 날짜와 시간을 선택해 주세요.");
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                Instant alertAt = alert == null ? null : alert.toInstant();
                if (stored != null) {
                    cloud.updateSchedule(stored, categoryValue, name, notes, appointment.toOffsetDateTime(),
                            kind.key(), alertAt);
                } else {
                    List<String> petIds = new ArrayList<>();
                    petIds.add(cloudState.petId);
                    for (Chip choice : additionalPets) {
                        if (choice.isChecked()) petIds.add((String) choice.getTag());
                    }
                    cloud.add(draftId, cloudState.petId, petIds, categoryValue, name, notes, appointment.toOffsetDateTime(),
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

    private Category selectedScheduleCategory(ChipGroup categories) {
        View selectedChip = categories.findViewById(categories.getCheckedChipId());
        return selectedChip == null ? Category.OTHER : (Category) selectedChip.getTag();
    }

    private Function<LocalDate, List<String>> scheduleCalendarEntries(boolean database,
            List<ScheduleRow> schedules, @Nullable ScheduleRow editing, @Nullable Schedule localEditing) {
        if (database) {
            Map<LocalDate, List<String>> entries = new HashMap<>();
            for (ScheduleRow row : schedules) {
                if (editing != null && editing.id.equals(row.id)) continue;
                String time = row.hasTime
                        ? row.instant().atZone(ZoneId.systemDefault()).format(TIME) + " · " : "";
                entries.computeIfAbsent(row.date(), ignored -> new ArrayList<>()).add(
                        time + row.title + (row.completedAt == null ? "" : " (완료)"));
            }
            return date -> entries.getOrDefault(date, Collections.emptyList());
        }
        List<Schedule> localSchedules = new ArrayList<>(selectedPet().schedules);
        return date -> {
            List<String> entries = new ArrayList<>();
            for (Schedule schedule : localSchedules) {
                if (schedule == localEditing || !schedule.nextDate(date).equals(date)) continue;
                String time = schedule.time == null ? "" : LocalTime.parse(schedule.time).format(TIME) + " · ";
                entries.add(time + schedule.title);
            }
            return entries;
        };
    }

    private boolean sameSavedReminder(@Nullable ScheduleRow stored, ReminderKind kind, ZonedDateTime alert) {
        return stored != null && kind.key().equals(stored.reminderKind) && stored.remindAt != null
                && alert.toInstant().equals(Instant.parse(stored.remindAt));
    }

    private void trackDialog(AlertDialog dialog, String draftId, TextView error) {
        trackDialog(dialog, draftId, error, dialog.getButton(AlertDialog.BUTTON_POSITIVE));
    }

    private void trackDialog(AlertDialog dialog, String draftId, TextView error, View save) {
        scheduleDialog = dialog;
        scheduleDraftId = draftId;
        scheduleError = error;
        error.setVisibility(View.GONE);
        scheduleSave = save;
        dialog.setOnDismissListener(ignored -> {
            if (scheduleDialog == dialog) {
                scheduleDialog = null;
                scheduleDraftId = null;
                scheduleError = null;
                scheduleSave = null;
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (carePicker != null) carePicker.dismiss();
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

    private LinearLayout form() {
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(8), dp(24), dp(12));
        form.setFocusableInTouchMode(true);
        return form;
    }

    private AlertDialog showCareEditor(View editor) {
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext()).setView(editor).show();
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        editor.findViewById(R.id.care_editor_back).setOnClickListener(v -> dialog.dismiss());
        return dialog;
    }

    private EditText addField(LinearLayout form, String hint, int maxLength) {
        EditText field = new EditText(requireContext());
        field.setHint(hint);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private LinearLayout addCard(LinearLayout parent) {
        LinearLayout row = (LinearLayout) getLayoutInflater().inflate(R.layout.item_care_card, parent, false);
        parent.addView(row);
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
        View details = getLayoutInflater().inflate(R.layout.item_care_details, row, false);
        text(details, R.id.care_card_title).setText(title);
        text(details, R.id.care_card_detail).setText(detail);
        TextView noteView = text(details, R.id.care_card_note);
        noteView.setText(note);
        noteView.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        row.addView(details);
    }

    private Chip choiceChip(String name) {
        Chip chip = new Chip(requireContext());
        chip.setId(View.generateViewId());
        chip.setText(name);
        chip.setTextColor(INK);
        chip.setCheckable(true);
        chip.setChipBackgroundColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{YELLOW, PEACH}));
        chip.setEnsureMinTouchTargetSize(true);
        return chip;
    }

    private void styleEditorField(EditText field) {
        field.setBackgroundResource(R.drawable.care_field);
        field.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        field.setTextSize(15);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setMinHeight(dp(48));
    }

    private MaterialButton compactButton(String value, int color) {
        MaterialButton button = pill(value, color);
        button.setPaddingRelative(dp(4), 0, dp(4), 0);
        return button;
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
