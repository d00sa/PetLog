package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.data.DiaryRows.CareRecordRow;
import com.example.petlog.feature.diary.data.DiaryRows.DiaryRow;
import com.example.petlog.feature.diary.data.DiaryRows.PhotoRow;
import com.example.petlog.feature.diary.data.DiaryRows.ScheduleRow;
import com.example.petlog.feature.diary.data.DiaryRows.WalkRow;
import com.example.petlog.feature.diary.model.CareItem;
import com.example.petlog.feature.diary.model.DayDiary;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.model.PetWalk;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 서버 행(diaries, walks, care_*)을 날짜별 화면 모델(DayRecord)로 합친다. Android 의존성이 없어 단위 테스트가 가능하다. */
public final class DiaryRowMapper {

    private DiaryRowMapper() {}

    /** Storage 가 돌려주는 "/object/sign/…?token=…" 을 앱이 열 수 있는 전체 주소로 만든다. */
    public static String absoluteSignedUrl(String supabaseUrl, String signedUrl) {
        if (signedUrl == null || signedUrl.isEmpty()) return null;
        if (signedUrl.startsWith("http://") || signedUrl.startsWith("https://")) return signedUrl;
        String path = signedUrl.startsWith("/") ? signedUrl : "/" + signedUrl;
        if (!path.startsWith("/storage/v1")) path = "/storage/v1" + path;
        return trimSlash(supabaseUrl) + path;
    }

    /** 공개 버킷일 때 쓰는 사진 주소. (비공개 버킷이면 열리지 않으므로 서명 주소가 우선) */
    public static String publicUrl(String supabaseUrl, String bucket, String path) {
        return trimSlash(supabaseUrl) + "/storage/v1/object/public/" + bucket + "/" + path;
    }

    private static String trimSlash(String base) {
        String b = base == null ? "" : base;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    /** 대표 사진 경로: photo_path 가 있으면 그것, 없으면 is_cover 사진, 없으면 맨 앞 사진. 없으면 null. */
    public static String coverPath(DiaryRow d) {
        if (d == null) return null;
        if (d.photoPath != null && !d.photoPath.isEmpty()) return d.photoPath;
        List<PhotoRow> photos = sortedPhotos(d);
        for (PhotoRow p : photos) if (p.isCover) return p.storagePath;
        return photos.isEmpty() ? null : photos.get(0).storagePath;
    }

    /** 사진 행을 sort_order 순으로 (경로가 비어 있는 행은 뺀다). */
    private static List<PhotoRow> sortedPhotos(DiaryRow d) {
        List<PhotoRow> out = new ArrayList<>();
        if (d != null && d.photos != null) {
            for (PhotoRow p : d.photos) {
                if (p != null && p.storagePath != null && !p.storagePath.isEmpty()) out.add(p);
            }
        }
        Collections.sort(out, new Comparator<PhotoRow>() {
            @Override
            public int compare(PhotoRow a, PhotoRow b) {
                return Integer.compare(a.sortOrder, b.sortOrder);
            }
        });
        return out;
    }

    /** 일기에 붙은 사진 수. 사진 테이블 행이 있으면 그 수, 없으면 photo_path 가 있을 때 1. */
    public static int photoCount(DiaryRow d) {
        int n = sortedPhotos(d).size();
        if (n > 0) return n;
        return (d != null && d.photoPath != null && !d.photoPath.isEmpty()) ? 1 : 0;
    }

    /** 일기에 연결된 모든 Storage 경로 (사진 행 + 대표 경로). 일기를 지울 때 파일도 같이 지우려고 쓴다. */
    public static List<String> allPhotoPaths(DiaryRow d) {
        Set<String> paths = new LinkedHashSet<>();
        for (PhotoRow p : sortedPhotos(d)) paths.add(p.storagePath);
        if (d != null && d.photoPath != null && !d.photoPath.isEmpty()) paths.add(d.photoPath);
        return new ArrayList<>(paths);
    }

    /** 편집/읽기 화면용 사진 목록. 사진 행이 없고 photo_path 만 있으면 그 한 장을 대표로 만든다. */
    public static List<DiaryPhoto> detailPhotos(DiaryRow d, Map<String, String> urls) {
        List<DiaryPhoto> out = new ArrayList<>();
        List<PhotoRow> rows = sortedPhotos(d);
        if (rows.isEmpty()) {
            if (d != null && d.photoPath != null && !d.photoPath.isEmpty()) {
                out.add(new DiaryPhoto(d.photoPath, 0, true, urls == null ? null : urls.get(d.photoPath)));
            }
            return out;
        }
        String cover = coverPath(d);
        boolean coverFound = false;
        for (PhotoRow p : rows) coverFound |= p.storagePath.equals(cover);
        for (int i = 0; i < rows.size(); i++) {
            PhotoRow p = rows.get(i);
            boolean isCover = coverFound ? p.storagePath.equals(cover) : i == 0;
            out.add(new DiaryPhoto(p.storagePath, i, isCover, urls == null ? null : urls.get(p.storagePath)));
        }
        return out;
    }

    /** 하루치 산책 합계 (내부용) */
    private static final class WalkDay {
        double meters;
        long seconds;
        int count;
        LocalTime firstStart;
    }

    /** 산책/케어 없이 일기만 합칠 때 쓰는 간단 형태. */
    public static Map<LocalDate, DayRecord> toRecords(List<DiaryRow> diaries, List<WalkRow> walks,
                                                      Map<String, String> photoUrls, ZoneId zone) {
        return toRecords(diaries, walks, null, null, photoUrls, zone);
    }

    /**
     * 일기, 산책, 케어를 날짜별로 합친다.
     * - 산책은 started_at 을 zone(기기 시간대) 기준 날짜로 묶어 거리/시간/횟수를 합산한다.
     *   시간은 elapsed_ms(실제 측정값)가 있으면 그것, 없는 옛 기록은 종료-시작 차이로 계산한다.
     * - 케어는 루틴 수행(performed_on 날짜)과 일정(scheduled_at 을 zone 날짜로)을 합친다.
     * - 같은 날짜에 일기가 여러 개면 목록에서 뒤에 오는 것(나중에 만든 것)을 쓴다.
     * - photoUrls: Storage 경로 → 열 수 있는 주소 (못 구한 사진은 없어도 된다)
     * 걸음 수는 DB 에 컬럼이 없어 0 이다.
     */
    public static Map<LocalDate, DayRecord> toRecords(List<DiaryRow> diaries, List<WalkRow> walks,
                                                      List<CareRecordRow> careRecords,
                                                      List<ScheduleRow> schedules,
                                                      Map<String, String> photoUrls, ZoneId zone) {
        return build(null, diaries, walks, careRecords, schedules, photoUrls, zone);
    }

    /**
     * 여러 반려견의 산책/케어 행을 반려견별로 나눠 각각 날짜별 기록으로 만든다 (반려견 id → 날짜별 기록).
     * 산책은 참여 관계로, 케어는 반려견 ID로 나눈다.
     * 일기는 반려견 소속이 아니라 태그를 가지므로 여기서 다루지 않는다 (toDiaries 참고).
     */
    public static Map<String, Map<LocalDate, DayRecord>> toRecordsByPet(
            List<PetInfo> pets, List<WalkRow> walks, List<CareRecordRow> careRecords,
            List<ScheduleRow> schedules, ZoneId zone) {
        Map<String, Map<LocalDate, DayRecord>> out = new HashMap<>();
        List<WalkRow> unique = uniqueWalks(walks);
        for (PetInfo pet : pets) {
            String id = pet.getId();
            List<WalkRow> w = new ArrayList<>();
            for (WalkRow r : unique) {
                if (participated(r, id)) w.add(r);
            }
            List<CareRecordRow> c = new ArrayList<>();
            if (careRecords != null) {
                for (CareRecordRow r : careRecords) {
                    if (r != null && r.routine != null && id.equals(r.routine.petId)) c.add(r);
                }
            }
            List<ScheduleRow> s = new ArrayList<>();
            if (schedules != null) for (ScheduleRow r : schedules) if (r != null && id.equals(r.petId)) s.add(r);
            out.put(id, build(pet, null, w, c, s, null, zone));
        }
        return out;
    }

    static Map<LocalDate, DayRecord> toCalendarWalkTotals(List<WalkRow> walks, ZoneId zone) {
        return toWalkTotals(walks, null, zone);
    }

    static Map<LocalDate, DayRecord> toWalkTotals(List<WalkRow> walks, String petId, ZoneId zone) {
        List<WalkRow> unique = uniqueWalks(walks);
        if (petId != null) unique.removeIf(walk -> !participated(walk, petId));
        return build(null, null, unique, null, null, null, zone);
    }

    private static boolean participated(WalkRow walk, String petId) {
        return walk.participants != null && walk.participants.stream()
                .anyMatch(p -> p != null && petId.equals(p.petId));
    }

    private static List<WalkRow> uniqueWalks(List<WalkRow> walks) {
        List<WalkRow> unique = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (walks != null) {
            for (WalkRow walk : walks) {
                if (walk != null && (walk.id == null || seen.add(walk.id))) unique.add(walk);
            }
        }
        return unique;
    }

    /**
     * 일기 행을 날짜별 일기(하루 한 편)로 만든다. 같은 날짜에 여러 행이 있으면 목록에서 뒤에 오는 것을 쓴다.
     * 태그는 diary_pet_tags 에서 오며, 태그 테이블이 아직 없으면(row.tags == null) 예전처럼 그 일기의
     * pet_id 반려견 한 마리를 태그로 본다. 태그는 내 반려견 목록의 등록 순서대로 정렬한다.
     */
    public static Map<LocalDate, DayDiary> toDiaries(List<PetInfo> pets, List<DiaryRow> diaries,
                                                     Map<String, String> photoUrls) {
        Map<LocalDate, DayDiary> out = new HashMap<>();
        if (diaries == null) return out;
        for (DiaryRow d : diaries) {
            if (d == null || d.entryDate == null) continue;
            String cover = coverPath(d);
            String uri = cover != null && photoUrls != null ? photoUrls.get(cover) : null;
            out.put(LocalDate.parse(d.entryDate), new DayDiary(d.id, blankToNull(d.title),
                    blankToNull(d.content), uri, photoCount(d), tagPets(pets, d)));
        }
        return out;
    }

    /** 일기의 태그 반려견 id (내 반려견 등록 순서). */
    public static List<String> tagPetIds(List<PetInfo> pets, DiaryRow d) {
        List<String> ids = new ArrayList<>();
        for (PetInfo p : tagPets(pets, d)) ids.add(p.getId());
        return ids;
    }

    private static List<PetInfo> tagPets(List<PetInfo> pets, DiaryRow d) {
        Set<String> wanted = new HashSet<>();
        if (d.tags == null) {
            if (d.petId != null) wanted.add(d.petId);
        } else {
            for (DiaryRows.TagRow t : d.tags) if (t != null && t.petId != null) wanted.add(t.petId);
        }
        List<PetInfo> out = new ArrayList<>();
        for (PetInfo p : pets) if (wanted.contains(p.getId())) out.add(p);
        return out;
    }

    private static Map<LocalDate, DayRecord> build(PetInfo pet, List<DiaryRow> diaries,
                                                   List<WalkRow> walks,
                                                   List<CareRecordRow> careRecords,
                                                   List<ScheduleRow> schedules,
                                                   Map<String, String> photoUrls, ZoneId zone) {
        final String petId = pet == null ? null : pet.getId();
        final String petName = pet == null ? null : pet.getName();
        Map<LocalDate, DiaryRow> diaryByDate = new HashMap<>();
        if (diaries != null) {
            for (DiaryRow d : diaries) {
                if (d == null || d.entryDate == null) continue;
                diaryByDate.put(LocalDate.parse(d.entryDate), d);
            }
        }

        Map<LocalDate, WalkDay> walkByDate = new HashMap<>();
        if (walks != null) {
            for (WalkRow w : walks) {
                if (w == null || w.startedAt == null) continue;
                OffsetDateTime start = OffsetDateTime.parse(w.startedAt);
                ZonedDateTime local = start.atZoneSameInstant(zone);
                WalkDay day = walkByDate.get(local.toLocalDate());
                if (day == null) {
                    day = new WalkDay();
                    walkByDate.put(local.toLocalDate(), day);
                }
                day.count++;
                day.meters += w.distanceM == null ? 0 : w.distanceM;
                if (w.elapsedMs != null) {
                    day.seconds += Math.max(0, w.elapsedMs / 1000);
                } else if (w.endedAt != null) {
                    long sec = Duration.between(start, OffsetDateTime.parse(w.endedAt)).getSeconds();
                    day.seconds += Math.max(0, sec);
                }
                LocalTime t = local.toLocalTime();
                if (day.firstStart == null || t.isBefore(day.firstStart)) day.firstStart = t;
            }
        }

        Map<LocalDate, List<CareItem>> careByDate = new HashMap<>();
        if (careRecords != null) {
            for (CareRecordRow r : careRecords) {
                if (r == null || r.performedOn == null) continue;
                String title = r.routine == null ? null : r.routine.title;
                String category = r.routine == null ? null : r.routine.category;
                addCare(careByDate, LocalDate.parse(r.performedOn),
                        new CareItem(CareItem.Kind.ROUTINE, title == null || title.trim().isEmpty() ? "케어" : title,
                                category, true, petId, petName));
            }
        }
        if (schedules != null) {
            for (ScheduleRow s : schedules) {
                if (s == null || s.scheduledAt == null) continue;
                LocalDate date = OffsetDateTime.parse(s.scheduledAt).atZoneSameInstant(zone).toLocalDate();
                boolean done = s.completedAt != null && !s.completedAt.isEmpty();
                addCare(careByDate, date,
                        new CareItem(CareItem.Kind.SCHEDULE,
                                s.title == null || s.title.trim().isEmpty() ? "케어 일정" : s.title,
                                s.category, done, petId, petName));
            }
        }

        Set<LocalDate> dates = new HashSet<>(diaryByDate.keySet());
        dates.addAll(walkByDate.keySet());
        dates.addAll(careByDate.keySet());

        Map<LocalDate, DayRecord> out = new HashMap<>();
        for (LocalDate date : dates) {
            DiaryRow d = diaryByDate.get(date);
            WalkDay wd = walkByDate.get(date);

            String photoUri = null;
            String diaryId = null;
            String title = null;
            String text = null;
            int photos = 0;
            if (d != null) {
                diaryId = d.id;
                String cover = coverPath(d);
                if (cover != null && photoUrls != null) photoUri = photoUrls.get(cover);
                title = blankToNull(d.title);
                text = blankToNull(d.content);
                photos = photoCount(d);
            }
            List<CareItem> care = careByDate.get(date);
            DayRecord.Builder b = new DayRecord.Builder(date)
                    .photoUri(photoUri)
                    .walk(wd == null ? 0 : wd.meters / 1000.0,
                            wd == null ? 0 : (int) Math.round(wd.seconds / 60.0),
                            wd == null ? 0 : wd.count,
                            wd == null ? null : wd.firstStart)
                    .photoCount(photos)
                    .care(care);
            if (d != null) {
                b.setDiary(new DayDiary(diaryId, title, text, photoUri, photos));
            }
            if (wd != null && pet != null) {
                b.addWalkStat(new PetWalk(petId, petName, wd.meters / 1000.0,
                        (int) Math.round(wd.seconds / 60.0), wd.count));
            }
            out.put(date, b.build());
        }
        return out;
    }

    private static void addCare(Map<LocalDate, List<CareItem>> map, LocalDate date, CareItem item) {
        List<CareItem> list = map.get(date);
        if (list == null) {
            list = new ArrayList<>();
            map.put(date, list);
        }
        list.add(item);
    }

    private static String blankToNull(String s) {
        return (s == null || s.trim().isEmpty()) ? null : s;
    }
}
