package com.example.petlog.feature.care.data;

import android.content.Context;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import okhttp3.ResponseBody;
import okhttp3.RequestBody;
import okhttp3.MediaType;
import retrofit2.Call;
import retrofit2.Response;

/** 동기 메서드이므로 ViewModel의 작업 스레드에서 호출합니다. */
public final class CareScheduleRepository {
    public static final String TEST_PET_NAME = "케어 연동 테스트견";

    public static final class PetRow {
        public String id;
        public String name;
        @SerializedName("owner_id") public String ownerId;
        public String species;
    }

    public static final class ScheduleRow {
        public String id;
        @SerializedName("pet_id") public String petId;
        @SerializedName("shared_group_id") public String sharedGroupId;
        public transient List<String> sharedPetIds = Collections.emptyList();
        public String category;
        public String title;
        public String notes;
        @SerializedName("scheduled_at") public String scheduledAt;
        @SerializedName("completed_at") public String completedAt;
        @SerializedName("remind_at") public String remindAt;
        @SerializedName("reminder_kind") public String reminderKind;
        @SerializedName("has_time") public boolean hasTime;

        public Instant instant() {
            return OffsetDateTime.parse(scheduledAt).toInstant();
        }

        public LocalDate date() {
            return OffsetDateTime.parse(scheduledAt).atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDate();
        }
    }

    public static final class DatabaseException extends IOException {
        public final int status;
        public final String code;

        DatabaseException(int status, String code) {
            super("Database request failed (HTTP " + status + ", " + code + ")");
            this.status = status;
            this.code = code;
        }
    }

    private final CareScheduleApi api;

    public CareScheduleRepository(Context context) {
        api = new AuthRepository(context.getApplicationContext())
                .createAuthenticatedService(CareScheduleApi.class);
    }

    public List<PetRow> pets() throws IOException {
        return execute(api.pets("eq." + userId()));
    }

    private String userId() throws IOException {
        JsonObject user = execute(api.user());
        if (!user.has("id")) throw new IOException("User ID is missing");
        return requireUuid(user.get("id").getAsString());
    }

    public PetRow ensureTestPet() throws IOException {
        // Opt-in DB 테스트에서 기존 프로필을 먼저 사용합니다.
        List<PetRow> owned = pets();
        if (!owned.isEmpty()) return owned.get(0);
        String owner = userId();
        JsonObject body = new JsonObject();
        body.addProperty("id", UUID.randomUUID().toString());
        body.addProperty("owner_id", owner);
        body.addProperty("name", TEST_PET_NAME);
        body.addProperty("species", "dog");
        body.addProperty("breed", "믹스견");
        body.addProperty("birth_date", "2020-01-01");
        List<PetRow> created = execute(api.createPet(body));
        if (created.size() != 1) throw new IOException("Created pet is unavailable");
        return created.get(0);
    }

    public List<ScheduleRow> schedules(String petId) throws IOException {
        return execute(api.schedules("eq." + requireUuid(petId), null));
    }

    public void loadSharedParticipants(List<ScheduleRow> schedules) throws IOException {
        Map<String, List<String>> participants = new HashMap<>();
        for (ScheduleRow row : schedules) {
            if (row.sharedGroupId != null) participants.putIfAbsent(requireUuid(row.sharedGroupId), new ArrayList<>());
        }
        if (participants.isEmpty()) return;
        List<String> groups = new ArrayList<>(participants.keySet());
        for (int start = 0; start < groups.size(); start += 30) {
            String filter = "in.(" + String.join(",", groups.subList(start, Math.min(start + 30, groups.size()))) + ")";
            for (ScheduleRow member : execute(api.sharedSchedules(filter))) {
                List<String> ids = participants.get(member.sharedGroupId);
                if (ids != null) ids.add(member.petId);
            }
        }
        for (ScheduleRow row : schedules) {
            if (row.sharedGroupId != null) row.sharedPetIds = participants.get(row.sharedGroupId);
        }
    }

    public ScheduleRow addSchedule(String id, String petId, String category, String title,
                                   String notes, LocalDate date) throws IOException {
        return addSchedule(id, petId, category, title, notes, date.atStartOfDay(ZoneId.systemDefault())
                .toOffsetDateTime(), false, null, null);
    }

    public ScheduleRow addSchedule(String id, String petId, String category, String title,
                                   String notes, OffsetDateTime time, boolean hasTime,
                                   String kind, Instant reminder) throws IOException {
        requireUuid(id);
        requireUuid(petId);
        if (title.trim().isEmpty() || time == null) throw new IllegalArgumentException("Invalid schedule");
        JsonObject body = scheduleValues(category, title, notes, time, hasTime, kind, reminder);
        body.addProperty("id", id);
        body.addProperty("pet_id", petId);
        try {
            List<ScheduleRow> created = execute(api.createSchedule(body));
            if (created.size() != 1) throw new IOException("Created schedule is unavailable");
        } catch (DatabaseException error) {
            // 같은 폼에서 네트워크 오류 후 재시도해도 동일 UUID로 중복 생성을 막습니다.
            if (!"23505".equals(error.code)) throw error;
        }
        List<ScheduleRow> saved = execute(api.schedules("eq." + petId, "eq." + id));
        if (saved.size() != 1) throw new IOException("Saved schedule could not be read");
        ScheduleRow row = saved.get(0);
        if (!petId.equals(row.petId) || !title.trim().equals(row.title)
                || !category.equals(row.category) || !Objects.equals(notes, row.notes)
                || !time.toInstant().equals(row.instant())
                || (hasTime && (!row.hasTime || !Objects.equals(kind, row.reminderKind)
                || !Objects.equals(reminder, row.remindAt == null ? null : Instant.parse(row.remindAt))))) {
            throw new IOException("Saved schedule does not match the request");
        }
        return row;
    }

    public List<ScheduleRow> addSharedSchedule(String groupId, List<String> petIds, String category,
                                              String title, String notes, OffsetDateTime time,
                                              String kind, Instant reminder) throws IOException {
        String group = "eq." + requireUuid(groupId);
        JsonArray body = new JsonArray();
        for (String petId : petIds) {
            JsonObject row = scheduleValues(category, title, notes, time, true, kind, reminder);
            row.addProperty("id", UUID.nameUUIDFromBytes((groupId + ":" + petId)
                    .getBytes(StandardCharsets.UTF_8)).toString());
            row.addProperty("pet_id", requireUuid(petId));
            row.addProperty("shared_group_id", groupId);
            body.add(row);
        }
        List<ScheduleRow> rows;
        try {
            rows = execute(api.createSharedSchedule(body));
        } catch (DatabaseException error) {
            if (!"23505".equals(error.code)) throw error;
            rows = execute(api.sharedSchedules(group));
        }
        HashSet<String> foundPets = new HashSet<>();
        for (ScheduleRow row : rows) {
            foundPets.add(row.petId);
            if (!groupId.equals(row.sharedGroupId) || !time.toInstant().equals(row.instant())
                    || !title.trim().equals(row.title) || !category.equals(row.category)
                    || !Objects.equals(notes, row.notes) || !Objects.equals(kind, row.reminderKind)
                    || !Objects.equals(reminder, row.remindAt == null ? null : Instant.parse(row.remindAt))) {
                throw new IOException("Saved schedule does not match the request");
            }
        }
        if (!foundPets.equals(new HashSet<>(petIds))) throw new IOException("Shared schedule is incomplete");
        return rows;
    }

    public List<ScheduleRow> updateSharedSchedule(ScheduleRow schedule, String category, String title,
                                                 String notes, OffsetDateTime time, String kind,
                                                 Instant reminder) throws IOException {
        JsonObject values = scheduleValues(category, title, notes, time, true, kind, reminder);
        List<ScheduleRow> rows = execute(api.updateSharedSchedule(
                "eq." + requireUuid(schedule.sharedGroupId), "is.null", "eq." + schedule.scheduledAt,
                RequestBody.create(values.toString(), MediaType.get("application/json"))));
        if (rows.isEmpty()) throw new IOException("Shared schedule changed");
        return rows;
    }

    public List<ScheduleRow> completeSharedSchedule(ScheduleRow schedule, Instant completed) throws IOException {
        String group = "eq." + requireUuid(schedule.sharedGroupId);
        JsonObject values = new JsonObject();
        values.addProperty("completed_at", completed.toString());
        List<ScheduleRow> rows = execute(api.updateSharedSchedule(group, "is.null", "eq." + schedule.scheduledAt,
                RequestBody.create(values.toString(), MediaType.get("application/json"))));
        if (rows.isEmpty()) rows = execute(api.sharedSchedules(group));
        if (rows.isEmpty() || rows.stream().anyMatch(row -> row.completedAt == null)) {
            throw new IOException("Shared schedule changed");
        }
        return rows;
    }

    public List<ScheduleRow> deleteSharedSchedule(String groupId) throws IOException {
        return execute(api.deleteSharedSchedule("eq." + requireUuid(groupId)));
    }

    public ScheduleRow updateSchedule(ScheduleRow schedule, String category, String title,
                                      String notes, LocalDate date) throws IOException {
        OffsetDateTime time = date.equals(schedule.date()) ? OffsetDateTime.parse(schedule.scheduledAt)
                : date.atStartOfDay(ZoneId.systemDefault()).toOffsetDateTime();
        return updateSchedule(schedule, category, title, notes, time, false, null, null);
    }

    public ScheduleRow updateSchedule(ScheduleRow schedule, String category, String title,
                                      String notes, OffsetDateTime time, boolean hasTime,
                                      String kind, Instant reminder) throws IOException {
        String id = requireUuid(schedule.id);
        String petId = requireUuid(schedule.petId);
        if (title.trim().isEmpty() || time == null) throw new IllegalArgumentException("Invalid schedule");

        JsonObject body = scheduleValues(category, title, notes, time, hasTime, kind, reminder);
        // Keep explicit JSON nulls when the user clears the reminder.
        RequestBody patch = RequestBody.create(body.toString(), MediaType.get("application/json"));
        List<ScheduleRow> saved = execute(api.updateSchedule("eq." + id, "eq." + petId, patch));
        if (saved.size() != 1) throw new IOException("Updated schedule is unavailable");
        return saved.get(0);
    }

    private static JsonObject scheduleValues(String category, String title, String notes, OffsetDateTime time,
                                             boolean hasTime, String kind, Instant reminder) {
        JsonObject body = new JsonObject();
        body.addProperty("category", category);
        body.addProperty("title", title.trim());
        body.addProperty("notes", notes);
        body.addProperty("scheduled_at", time.toString());
        if (hasTime) putTiming(body, time, kind, reminder);
        return body;
    }

    private static void putTiming(JsonObject body, OffsetDateTime time, String kind, Instant reminder) {
        if (reminder != null && !reminder.isBefore(time.toInstant())) {
            throw new IllegalArgumentException("Reminder must precede the appointment");
        }
        body.addProperty("has_time", true);
        body.add("reminder_kind", kind == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(kind));
        body.add("remind_at", reminder == null ? JsonNull.INSTANCE
                : new com.google.gson.JsonPrimitive(reminder.toString()));
    }

    public ScheduleRow findSchedule(String id, String petId) throws IOException {
        List<ScheduleRow> rows = execute(api.schedules("eq." + requireUuid(petId), "eq." + requireUuid(id)));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public ScheduleRow completeSchedule(ScheduleRow schedule, Instant completed) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("completed_at", completed.toString());
        List<ScheduleRow> rows = execute(api.completeSchedule("eq." + requireUuid(schedule.id),
                "eq." + requireUuid(schedule.petId), "is.null", "eq." + schedule.scheduledAt, body));
        return rows.isEmpty() ? findSchedule(schedule.id, schedule.petId) : rows.get(0);
    }

    public static Instant completionTime(ScheduleRow row) {
        return row.hasTime ? row.instant() : row.date().plusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant();
    }

    public void deleteSchedule(String id, String petId) throws IOException {
        String scheduleFilter = "eq." + requireUuid(id);
        String petFilter = "eq." + requireUuid(petId);
        try (ResponseBody ignored = execute(api.deleteSchedule(scheduleFilter, petFilter))) {
            // Supabase may report success for a delete that affected zero rows.
        }
        if (!execute(api.schedules(petFilter, scheduleFilter)).isEmpty()) {
            throw new IOException("Schedule was not deleted");
        }
    }

    /** 이 기능에서 생성한 테스트 일정만 정리합니다. */
    public void deleteTestSchedule(String id, String petId) throws IOException {
        deleteSchedule(id, petId);
    }

    static String requireUuid(String value) {
        return UUID.fromString(value).toString();
    }

    static <T> T execute(Call<T> call) throws IOException {
        Response<T> response = call.execute();
        if (!response.isSuccessful()) {
            String code = "unknown";
            try (ResponseBody error = response.errorBody()) {
                if (error != null) {
                    try {
                        JsonObject json = JsonParser.parseString(error.string()).getAsJsonObject();
                        if (json.has("code")) code = json.get("code").getAsString();
                    } catch (RuntimeException ignored) {
                        // 사용자 데이터가 포함될 수 있는 서버 원문은 화면/로그에 노출하지 않습니다.
                    }
                }
            }
            throw new DatabaseException(response.code(), code);
        }
        T body = response.body();
        if (body == null && response.code() != 204) throw new IOException("Empty database response");
        return body;
    }
}
