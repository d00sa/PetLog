package com.example.petlog.feature.care.ui;

import android.app.Application;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository.PetRow;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import com.example.petlog.feature.care.data.CareRoutineRepository;
import com.example.petlog.feature.care.data.CareRoutineRepository.RoutineRow;
import com.example.petlog.feature.care.data.CareRoutineRepository.RecordRow;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Instant;
import java.time.OffsetDateTime;
import com.example.petlog.feature.care.notifications.ScheduleNotificationReceiver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CareScheduleViewModel extends AndroidViewModel {
    static final class State {
        final List<PetRow> pets;
        final List<ScheduleRow> schedules;
        final List<RoutineRow> routines;
        final List<RecordRow> records;
        final String petId;
        final boolean busy;
        final String error;
        final String savedId;

        State(List<PetRow> pets, List<ScheduleRow> schedules, List<RoutineRow> routines,
              List<RecordRow> records, String petId, boolean busy, String error, String savedId) {
            this.pets = Collections.unmodifiableList(new ArrayList<>(pets));
            this.schedules = Collections.unmodifiableList(new ArrayList<>(schedules));
            this.routines = Collections.unmodifiableList(new ArrayList<>(routines));
            this.records = Collections.unmodifiableList(new ArrayList<>(records));
            this.petId = petId;
            this.busy = busy;
            this.error = error;
            this.savedId = savedId;
        }

        State status(boolean busy, String error, String savedId) {
            return new State(pets, schedules, routines, records, petId, busy, error, savedId);
        }
    }

    private static final class PendingCompletion {
        final String id = UUID.randomUUID().toString();
        final LocalDate date = LocalDate.now();
    }

    private interface Write {
        void run() throws IOException;
    }

    private interface StateWrite {
        State run(State current) throws IOException;
    }

    private final MutableLiveData<State> state = new MutableLiveData<>(
            new State(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), null, false, null, null));
    private final MutableLiveData<String> changedCareId = new MutableLiveData<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Map<String, PendingCompletion> pendingCompletions = new HashMap<>();
    private boolean refreshPending;
    private String pendingPet;

    public CareScheduleViewModel(Application application) {
        super(application);
    }

    LiveData<State> state() {
        return state;
    }

    public LiveData<String> changedCareId() {
        return changedCareId;
    }

    void refresh(String requestedPet) {
        State current = state.getValue();
        if (current.busy) {
            refreshPending = true;
            pendingPet = requestedPet;
            return;
        }
        state.setValue(current.status(true, null, null));
        worker.execute(() -> {
            try {
                List<PetRow> pets = schedules().pets();
                String selected = null;
                for (PetRow pet : pets) {
                    if (pet.id.equals(requestedPet)) selected = pet.id;
                }
                if (selected == null && !pets.isEmpty()) selected = pets.get(0).id;
                publish(load(pets, selected));
            } catch (IOException | IllegalArgumentException | IllegalStateException error) {
                publish(current.status(false, message(error), null));
            }
        });
    }

    void add(String id, String petId, List<String> petIds, String category, String title, String notes,
             OffsetDateTime date, String kind, Instant reminder) {
        write(petId, current -> {
            if (petIds.size() > 1) {
                List<ScheduleRow> rows = schedules().addSharedSchedule(id, petIds, category, title,
                        notes, date, kind, reminder);
                return applySharedSchedules(current, id, rows, false);
            }
            ScheduleRow saved = schedules().addSchedule(id, petId, category, title, notes, date,
                    true, kind, reminder);
            ScheduleNotificationReceiver.sync(getApplication(), saved);
            return replaceSchedule(current, id, saved);
        });
    }

    void updateSchedule(ScheduleRow schedule, String category, String title, String notes,
                        OffsetDateTime date, String kind, Instant reminder) {
        write(schedule.petId, current -> {
            if (schedule.sharedGroupId != null) {
                List<ScheduleRow> rows = schedules().updateSharedSchedule(schedule, category, title,
                        notes, date, kind, reminder);
                return applySharedSchedules(current, schedule.id, rows, true);
            }
            ScheduleRow updated = schedules().updateSchedule(schedule, category, title, notes,
                    date, true, kind, reminder);
            ScheduleNotificationReceiver.cancel(getApplication(), schedule.id);
            ScheduleNotificationReceiver.sync(getApplication(), updated);
            return replaceSchedule(current, schedule.id, updated);
        });
    }

    void deleteSchedule(ScheduleRow schedule) {
        write(schedule.petId, current -> {
            if (schedule.sharedGroupId == null) {
                schedules().deleteSchedule(schedule.id, schedule.petId);
            } else {
                for (ScheduleRow row : schedules().deleteSharedSchedule(schedule.sharedGroupId)) {
                    ScheduleNotificationReceiver.cancel(getApplication(), row.id);
                }
            }
            ScheduleNotificationReceiver.cancel(getApplication(), schedule.id);
            return replaceSchedule(current, schedule.id, null);
        });
    }

    void completeSchedule(ScheduleRow schedule) {
        write(schedule.petId, current -> {
            if (schedule.sharedGroupId != null) {
                List<ScheduleRow> rows = schedules().completeSharedSchedule(schedule, Instant.now());
                return applySharedSchedules(current, schedule.id, rows, true);
            }
            ScheduleRow updated = schedules().completeSchedule(schedule, Instant.now());
            if (updated != null && updated.completedAt == null) throw new IOException("Schedule changed");
            ScheduleNotificationReceiver.cancel(getApplication(), schedule.id);
            return replaceSchedule(current, schedule.id, updated);
        });
    }

    private State applySharedSchedules(State current, String savedId, List<ScheduleRow> rows,
                                       boolean cancelPrevious) throws IOException {
        ScheduleRow selected = null;
        for (ScheduleRow row : rows) {
            if (cancelPrevious) ScheduleNotificationReceiver.cancel(getApplication(), row.id);
            ScheduleNotificationReceiver.sync(getApplication(), row);
            if (current.petId.equals(row.petId)) selected = row;
        }
        if (selected == null) throw new IOException("Shared schedule is unavailable for the selected pet");
        List<String> members = new ArrayList<>();
        for (ScheduleRow row : rows) members.add(row.petId);
        selected.sharedPetIds = members;
        return replaceSchedule(current, selected.id, selected).status(false, null, savedId);
    }

    private State replaceSchedule(State current, String id, ScheduleRow updated) {
        List<ScheduleRow> items = new ArrayList<>(current.schedules);
        items.removeIf(row -> id.equals(row.id));
        if (updated != null) {
            items.add(updated);
            items.sort(Comparator.comparing(row -> OffsetDateTime.parse(row.scheduledAt).toInstant()));
        }
        return new State(current.pets, items, current.routines, current.records,
                current.petId, false, null, id);
    }

    void addRoutine(String id, String petId, String category, String title,
                    String notes, String period, int target, LocalTime time) {
        write(petId, id, () -> {
            routines().addRoutine(id, petId, category, title, notes, period, target, time);
            CareRoutineTimeHistory.record(getApplication(), time);
        });
    }

    void deleteRoutine(String petId, String routineId) {
        write(petId, current -> {
            routines().deleteRoutine(routineId, petId);
            List<RoutineRow> remainingRoutines = new ArrayList<>(current.routines);
            remainingRoutines.removeIf(row -> routineId.equals(row.id));
            List<RecordRow> remainingRecords = new ArrayList<>(current.records);
            remainingRecords.removeIf(row -> routineId.equals(row.routineId));
            main.post(() -> pendingCompletions.remove(routineId));
            return new State(current.pets, current.schedules, remainingRoutines, remainingRecords,
                    current.petId, false, null, routineId);
        });
    }

    void complete(String routineId) {
        State current = state.getValue();
        if (current.busy || current.petId == null) return;
        PendingCompletion pending = pendingCompletions.get(routineId);
        if (pending == null || !pending.date.equals(LocalDate.now())) {
            pending = new PendingCompletion();
            pendingCompletions.put(routineId, pending);
        }
        PendingCompletion request = pending;
        write(current.petId, request.id,
                () -> routines().complete(request.id, routineId, request.date));
    }

    void undo(String routineId) {
        State current = state.getValue();
        for (RecordRow record : current.records) {
            if (routineId.equals(record.routineId) && record.date().equals(LocalDate.now())) {
                write(current.petId, record.id, () -> routines().undo(record.id, routineId));
                return;
            }
        }
    }

    private void write(String petId, String savedId, Write operation) {
        write(petId, current -> {
            operation.run();
            try {
                return load(current.pets, petId).status(false, null, savedId);
            } catch (IOException error) {
                return current.status(false,
                        "저장은 확인했지만 목록을 불러오지 못했어요. 케어 탭에 다시 들어와 주세요.", savedId);
            }
        });
    }

    private void write(String petId, StateWrite operation) {
        State current = state.getValue();
        if (current.busy || petId == null || !petId.equals(current.petId)) return;
        state.setValue(current.status(true, null, null));
        worker.execute(() -> {
            try {
                publish(operation.run(current));
            } catch (IOException | IllegalArgumentException | IllegalStateException error) {
                publish(current.status(false, message(error), null));
            }
        });
    }

    private State load(List<PetRow> pets, String petId) throws IOException {
        if (petId == null) {
            return new State(pets, Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), null, false, null, null);
        }
        CareScheduleRepository repository = schedules();
        List<ScheduleRow> rows = repository.schedules(petId);
        repository.loadSharedParticipants(rows);
        for (ScheduleRow row : rows) {
            if (row.completedAt == null && !CareScheduleRepository.completionTime(row).isAfter(Instant.now())) {
                ScheduleNotificationReceiver.cancel(getApplication(), row.id);
            } else {
                ScheduleNotificationReceiver.sync(getApplication(), row);
            }
        }
        return new State(pets, rows, routines().routines(petId),
                routines().records(petId, LocalDate.now()), petId, false, null, null);
    }

    private CareScheduleRepository schedules() {
        return new CareScheduleRepository(getApplication());
    }

    private CareRoutineRepository routines() {
        return new CareRoutineRepository(getApplication());
    }

    private void publish(State next) {
        main.post(() -> {
            // 서버에서 확인한 수행 ID만 재시도 목록에서 제거합니다.
            for (RecordRow record : next.records) {
                PendingCompletion pending = pendingCompletions.get(record.routineId);
                if (pending != null && pending.id.equals(record.id)) {
                    pendingCompletions.remove(record.routineId);
                }
            }
            state.setValue(next);
            if (next.savedId != null) changedCareId.setValue(next.savedId);
            if (refreshPending) {
                refreshPending = false;
                refresh(pendingPet);
            }
        });
    }

    private static String message(Exception error) {
        if (error instanceof AuthRepository.SignInRequiredException) {
            return "Google 로그인 후 다시 시도해 주세요.";
        }
        if (error instanceof CareScheduleRepository.DatabaseException) {
            CareScheduleRepository.DatabaseException failure =
                    (CareScheduleRepository.DatabaseException) error;
            if ("P0001".equals(failure.code)) {
                return "목표 횟수가 이미 채워졌어요. 케어 탭에 다시 들어와 최신 기록을 확인해 주세요.";
            }
            return "요청에 실패했어요. HTTP " + failure.status + " / " + failure.code
                    + " · 입력값 또는 접근 권한을 확인해 주세요.";
        }
        return "연결 또는 저장 확인에 실패했어요. 같은 화면에서 다시 시도해 주세요.";
    }

    @Override
    protected void onCleared() {
        worker.shutdownNow();
    }
}
