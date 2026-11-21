package com.example.petlog.feature.diary.data;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/** Supabase REST 응답을 담는 행(row) 모델. 컬럼 이름은 실제 DB(pets, diaries, diary_photos, walks, care_*)와 같다. */
public final class DiaryRows {

    private DiaryRows() {}

    public static final class PetRow {
        public String id;
        public String name;
    }

    /** diary_photos: diary_id, storage_path, sort_order, is_cover */
    public static final class PhotoRow {
        @SerializedName("storage_path") public String storagePath;
        @SerializedName("is_cover") public boolean isCover;
        @SerializedName("sort_order") public int sortOrder;
    }

    /** diary_pet_tags: diary_id, pet_id */
    public static final class TagRow {
        @SerializedName("pet_id") public String petId;
    }

    /** diaries: id, pet_id, entry_date, title, content, photo_path (+ diary_photos 포함 조회) */
    public static final class DiaryRow {
        public String id;
        @SerializedName("pet_id") public String petId;
        @SerializedName("entry_date") public String entryDate; // yyyy-MM-dd
        public String title;
        public String content;
        @SerializedName("photo_path") public String photoPath; // 대표 사진 경로 (없으면 null)
        @SerializedName("diary_photos") public List<PhotoRow> photos; // 사진 테이블이 없으면 null
        @SerializedName("diary_pet_tags") public List<TagRow> tags;   // 태그 테이블이 없으면 null
    }

    /** walks: id, pet_id, started_at, ended_at, elapsed_ms, distance_m, route, notes, created_at */
    public static final class WalkRow {
        public String id;
        @SerializedName("walk_pets") public List<WalkParticipant> participants;
        @SerializedName("pet_id") public String petId;
        @SerializedName("started_at") public String startedAt; // ISO-8601 timestamptz
        @SerializedName("ended_at") public String endedAt;
        @SerializedName("elapsed_ms") public Long elapsedMs;   // 실제 측정 시간 (옛 기록은 null)
        @SerializedName("distance_m") public Double distanceM; // 미터
    }

    public static final class WalkParticipant {
        @SerializedName("pet_id") public String petId;
    }

    /** care_records 가 가리키는 루틴(care_routines)의 이름/분류. */
    public static final class RoutineEmbed {
        @SerializedName("pet_id") public String petId;
        public String title;
        public String category;
    }

    /** care_records: id, routine_id, performed_on, performed_at (+ care_routines 포함 조회) */
    public static final class CareRecordRow {
        public String id;
        @SerializedName("routine_id") public String routineId;
        @SerializedName("performed_on") public String performedOn; // yyyy-MM-dd
        @SerializedName("care_routines") public RoutineEmbed routine;
    }

    /** care_schedules: id, pet_id, category, title, scheduled_at, completed_at */
    public static final class ScheduleRow {
        public String id;
        @SerializedName("pet_id") public String petId;
        public String title;
        public String category;
        @SerializedName("scheduled_at") public String scheduledAt; // ISO-8601 timestamptz
        @SerializedName("completed_at") public String completedAt; // 완료 전에는 null
    }

    /** Storage 서명 주소 발급 응답 한 건. 실패하면 error 에 사유가 들어온다. */
    public static final class SignedRow {
        public String path;
        public String signedURL;
        public String error;
    }
}
