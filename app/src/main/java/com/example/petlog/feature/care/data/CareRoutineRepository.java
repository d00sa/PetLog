package com.example.petlog.feature.care.data;

import android.content.Context;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository.DatabaseException;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import okhttp3.ResponseBody;

import static com.example.petlog.feature.care.data.CareScheduleRepository.execute;
import static com.example.petlog.feature.care.data.CareScheduleRepository.requireUuid;

/** 기존 일정과 독립된 반복 케어 설정 및 수행 기록 저장소입니다. */
public final class CareRoutineRepository {
    private static final int PAGE_SIZE = 500;

    public static final class RoutineRow {
        public String id;
        @SerializedName("pet_id") public String petId;
        public String category;
        public String title;
        public String notes;
        public String period;
        @SerializedName("target_count") public int targetCount;
        @SerializedName("preferred_time") public String preferredTime;
    }

    public static final class RecordRow {
        public String id;
        @SerializedName("routine_id") public String routineId;
        @SerializedName("performed_on") public String performedOn;
        @SerializedName("performed_at") public String performedAt;

        public LocalDate date() {
            return LocalDate.parse(performedOn);
        }
    }

    private final CareRoutineApi api;

    public CareRoutineRepository(Context context) {
        api = new AuthRepository(context.getApplicationContext())
                .createAuthenticatedService(CareRoutineApi.class);
    }

    public List<RoutineRow> routines(String petId) throws IOException {
        String pet = "eq." + requireUuid(petId);
        List<RoutineRow> rows = new ArrayList<>();
        List<RoutineRow> page;
        do {
            page = execute(api.routines(pet, null, PAGE_SIZE, rows.size()));
            rows.addAll(page);
        } while (page.size() == PAGE_SIZE);
        return rows;
    }

    public List<RecordRow> records(String petId, LocalDate today) throws IOException {
        // 월초에 걸친 주간 목표도 조회되도록 두 기간 중 더 이른 시작일을 사용합니다.
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate month = today.withDayOfMonth(1);
        LocalDate start = week.isBefore(month) ? week : month;
        List<String> dates = Arrays.asList("gte." + start, "lte." + today);
        List<RecordRow> rows = new ArrayList<>();
        List<RecordRow> page;
        do {
            page = execute(api.records("eq." + requireUuid(petId), dates, PAGE_SIZE, rows.size()));
            rows.addAll(page);
        } while (page.size() == PAGE_SIZE);
        return rows;
    }

    public RoutineRow addRoutine(String id, String petId, String category, String title,
                                  String notes, String period, int target) throws IOException {
        return addRoutine(id, petId, category, title, notes, period, target, null);
    }

    public RoutineRow addRoutine(String id, String petId, String category, String title,
                                  String notes, String period, int target, LocalTime time) throws IOException {
        requireUuid(id);
        requireUuid(petId);
        if (title.trim().isEmpty() || title.trim().length() > 60 || category.trim().isEmpty()
                || !Arrays.asList("daily", "weekly", "monthly").contains(period)
                || target < 1 || target > 99) {
            throw new IllegalArgumentException("Invalid care routine");
        }
        JsonObject body = new JsonObject();
        body.addProperty("id", id);
        body.addProperty("pet_id", petId);
        body.addProperty("category", category);
        body.addProperty("title", title.trim());
        body.addProperty("notes", notes);
        body.addProperty("period", period);
        body.addProperty("target_count", target);
        if (time != null) body.addProperty("preferred_time", time.toString());
        try {
            execute(api.addRoutine(body));
        } catch (DatabaseException error) {
            if (!"23505".equals(error.code)) throw error;
        }
        List<RoutineRow> rows = execute(api.routines("eq." + petId, "eq." + id, 1, 0));
        if (rows.size() != 1) throw new IOException("Saved routine is unavailable");
        RoutineRow row = rows.get(0);
        if (!petId.equals(row.petId) || !title.trim().equals(row.title)
                || !category.equals(row.category) || !Objects.equals(notes, row.notes)
                || !period.equals(row.period) || target != row.targetCount) {
            throw new IOException("Saved routine does not match the request");
        }
        return row;
    }

    public RecordRow complete(String id, String routineId, LocalDate date) throws IOException {
        requireUuid(id);
        requireUuid(routineId);
        JsonObject body = new JsonObject();
        body.addProperty("id", id);
        body.addProperty("routine_id", routineId);
        body.addProperty("performed_on", date.toString());
        try {
            execute(api.addRecord(body));
        } catch (DatabaseException error) {
            if (!"23505".equals(error.code)) throw error;
        }
        List<RecordRow> rows = execute(api.record("eq." + id, "eq." + routineId));
        if (rows.size() != 1) throw new IOException("Saved completion is unavailable");
        RecordRow row = rows.get(0);
        if (!routineId.equals(row.routineId) || !date.equals(row.date())) {
            throw new IOException("Saved completion does not match the request");
        }
        return row;
    }

    public void undo(String id, String routineId) throws IOException {
        try (ResponseBody ignored = execute(api.deleteRecord("eq." + requireUuid(id),
                "eq." + requireUuid(routineId)))) {
            // DELETE는 같은 ID로 재시도할 수 있습니다.
        }
        if (!execute(api.record("eq." + id, "eq." + routineId)).isEmpty()) {
            throw new IOException("Completion could not be removed");
        }
    }

    public void deleteRoutine(String id, String petId) throws IOException {
        String routineFilter = "eq." + requireUuid(id);
        String petFilter = "eq." + requireUuid(petId);
        try (ResponseBody ignored = execute(api.deleteRoutine(routineFilter, petFilter))) {
            // 하위 수행 기록은 외래키로 함께 정리됩니다.
        }
        if (!execute(api.routines(petFilter, routineFilter, 1, 0)).isEmpty()) {
            throw new IOException("Routine was not deleted");
        }
    }

    /** 이 기능의 테스트에서 만든 루틴과 하위 기록만 정리합니다. */
    public void deleteTestRoutine(String id, String petId) throws IOException {
        deleteRoutine(id, petId);
    }
}
