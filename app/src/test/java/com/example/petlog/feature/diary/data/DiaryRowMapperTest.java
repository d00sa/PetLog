package com.example.petlog.feature.diary.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.petlog.feature.diary.data.DiaryRows.DiaryRow;
import com.example.petlog.feature.diary.data.DiaryRows.WalkRow;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.MonthSummary;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public class DiaryRowMapperTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static DiaryRow diary(String date, String title, String content, String photoPath) {
        DiaryRow d = new DiaryRow();
        d.id = "d-" + date;
        d.entryDate = date;
        d.title = title;
        d.content = content;
        d.photoPath = photoPath;
        return d;
    }

    private static WalkRow walk(String start, String end, Double meters) {
        WalkRow w = new WalkRow();
        w.id = "w-" + start;
        w.startedAt = start;
        w.endedAt = end;
        w.distanceM = meters;
        return w;
    }

    @Test
    public void absoluteSignedUrl_and_publicUrl_handleSlashes() {
        String expected = "https://x.supabase.co/storage/v1/object/sign/b/p/a.jpg?token=t";
        assertEquals(expected, DiaryRowMapper.absoluteSignedUrl("https://x.supabase.co/", "/object/sign/b/p/a.jpg?token=t"));
        assertEquals(expected, DiaryRowMapper.absoluteSignedUrl("https://x.supabase.co", "/storage/v1/object/sign/b/p/a.jpg?token=t"));
        assertEquals("https://cdn.example/a.jpg", DiaryRowMapper.absoluteSignedUrl("https://x.supabase.co", "https://cdn.example/a.jpg"));
        assertNull(DiaryRowMapper.absoluteSignedUrl("https://x.supabase.co", ""));
        // 프로젝트 설정 URL 이 "/" 로 끝나도 슬래시가 겹치지 않아야 한다
        assertEquals("https://x.supabase.co/storage/v1/object/public/diary-photos/p/a.jpg",
                DiaryRowMapper.publicUrl("https://x.supabase.co/", "diary-photos", "p/a.jpg"));
    }

    @Test
    public void walks_areGroupedByLocalDate_summedAndTimed() {
        // 서울 기준 10/24: 16:20~17:02 (2300m), 20:00~20:30 (1000m) / UTC 로 쓰여 있어도 서울 날짜로 묶여야 함
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, Arrays.asList(
                walk("2024-10-24T07:20:00+00:00", "2024-10-24T08:02:00+00:00", 2300.0),
                walk("2024-10-24T11:00:00.123456+00:00", "2024-10-24T11:30:00+00:00", 1000.0)
        ), null, SEOUL);

        DayRecord d = m.get(LocalDate.of(2024, 10, 24));
        assertEquals(2, d.getWalkCount());
        assertEquals(3.3, d.getDistanceKm(), 0.0001);
        assertEquals(72, d.getWalkMinutes());                 // 42 + 30
        assertEquals(LocalTime.of(16, 20), d.getWalkStart()); // 가장 이른 시작
        assertFalse(d.hasDiary());
        assertTrue(d.hasWalk());
        assertEquals(0, d.getSteps());                        // DB 에 걸음 수 컬럼 없음
    }

    @Test
    public void walkNearMidnightUtc_belongsToNextDayInSeoul() {
        // UTC 10/24 16:30 = 서울 10/25 01:30
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, Arrays.asList(
                walk("2024-10-24T16:30:00+00:00", "2024-10-24T17:00:00+00:00", 500.0)), null, SEOUL);
        assertNull(m.get(LocalDate.of(2024, 10, 24)));
        assertEquals(LocalTime.of(1, 30), m.get(LocalDate.of(2024, 10, 25)).getWalkStart());
    }

    @Test
    public void diaryAndWalk_areMergedOnSameDate_withPhotoUrl() {
        Map<String, String> urls = new HashMap<>();
        urls.put("pet/24.jpg", "https://signed/24");

        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(
                Arrays.asList(diary("2024-10-24", "가을 단풍", "낙엽을 밟으며 신나게 달린 날", "pet/24.jpg")),
                Arrays.asList(walk("2024-10-24T07:20:00+00:00", "2024-10-24T08:02:00+00:00", 2300.0)),
                urls, SEOUL);

        DayRecord d = m.get(LocalDate.of(2024, 10, 24));
        assertEquals("https://signed/24", d.getPhotoUri());
        assertEquals("가을 단풍", d.getDiaryTitle());
        assertEquals("낙엽을 밟으며 신나게 달린 날", d.getDiaryText());
        assertEquals(2.3, d.getDistanceKm(), 0.0001);
        assertEquals(42, d.getWalkMinutes());
        assertTrue(d.hasDiary());
        assertTrue(d.hasPhoto());
    }

    @Test
    public void diaryOnly_blankFieldsBecomeNull_andPhotoLookupFailureKeepsDiary() {
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(Arrays.asList(
                diary("2024-10-25", "  ", "", "pet/missing.jpg"),   // 사진 주소를 못 구한 일기
                diary("2024-10-26", "제목", "본문", null)
        ), null, new HashMap<String, String>(), SEOUL);

        DayRecord d25 = m.get(LocalDate.of(2024, 10, 25));
        assertTrue(d25.hasDiary());          // 사진 주소를 못 구해도 일기는 있는 날로 표시
        assertNull(d25.getPhotoUri());
        assertNull(d25.getDiaryTitle());
        assertNull(d25.getDiaryText());
        assertFalse(d25.hasWalk());
        assertTrue(m.get(LocalDate.of(2024, 10, 26)).hasDiary());
    }

    @Test
    public void walkWithNullDistanceOrEnd_doesNotCrash() {
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, Arrays.asList(
                walk("2024-10-24T07:20:00+00:00", null, null)), null, SEOUL);
        DayRecord d = m.get(LocalDate.of(2024, 10, 24));
        assertEquals(1, d.getWalkCount());
        assertEquals(0, d.getWalkMinutes());
        assertEquals(0.0, d.getDistanceKm(), 0.0001);
        assertTrue(d.hasWalk());              // 거리 0 이어도 산책 1회로 센다
    }

    @Test
    public void monthSummary_sumsWalkCountsAcrossDays() {
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, Arrays.asList(
                walk("2024-10-24T07:20:00+00:00", "2024-10-24T08:02:00+00:00", 2300.0),
                walk("2024-10-24T11:00:00+00:00", "2024-10-24T11:30:00+00:00", 1000.0),
                walk("2024-10-25T07:00:00+00:00", "2024-10-25T07:40:00+00:00", 2000.0)
        ), null, SEOUL);
        MonthSummary s = MonthSummary.from(YearMonth.of(2024, 10), m);
        assertEquals(3, s.getWalkCount());          // 날짜 수(2)가 아니라 산책 횟수(3)
        assertEquals(5.3, s.getTotalKm(), 0.0001);
        assertEquals(112, s.getTotalMinutes());
    }

    @Test
    public void toRecords_handlesNullAndEmptyInput() {
        assertTrue(DiaryRowMapper.toRecords(null, null, null, SEOUL).isEmpty());
        assertTrue(DiaryRowMapper.toRecords(new ArrayList<DiaryRow>(), new ArrayList<WalkRow>(),
                new HashMap<String, String>(), SEOUL).isEmpty());
    }

    // ---- 케어 / elapsed_ms / 사진 (v5)
    private static DiaryRows.CareRecordRow care(String on, String title) {
        DiaryRows.CareRecordRow r = new DiaryRows.CareRecordRow();
        r.id = "c-" + on + title;
        r.performedOn = on;
        r.routine = new DiaryRows.RoutineEmbed();
        r.routine.title = title;
        r.routine.category = "meal";
        return r;
    }

    private static DiaryRows.ScheduleRow schedule(String at, String title, String done) {
        DiaryRows.ScheduleRow s = new DiaryRows.ScheduleRow();
        s.id = "s-" + at;
        s.scheduledAt = at;
        s.title = title;
        s.completedAt = done;
        return s;
    }

    @Test
    public void care_isMergedByDate_andCountsOnlyDone() {
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, null,
                Arrays.asList(care("2026-11-10", "아침 식사"), care("2026-11-10", "저녁 식사")),
                Arrays.asList(
                        schedule("2026-11-10T01:00:00+00:00", "양치", "2026-11-10T01:05:00+00:00"),
                        schedule("2026-11-10T14:30:00+00:00", "병원", null), // 서울 11/10 23:30
                        schedule("2026-11-10T15:30:00+00:00", "미용", null)), // 서울 11/11 00:30
                null, SEOUL);
        DayRecord d = m.get(LocalDate.of(2026, 11, 10));
        assertEquals(4, d.getCareItems().size());
        assertEquals(3, d.getCareDoneCount());
        assertTrue(d.hasCare());
        assertTrue(d.hasAnyRecord());
        assertFalse(d.hasWalkOrDiary());
        DayRecord next = m.get(LocalDate.of(2026, 11, 11));
        assertEquals(1, next.getCareItems().size());
        assertEquals(0, next.getCareDoneCount());
    }

    @Test
    public void elapsedMs_winsOverEndedAt_andLegacyFallsBack() {
        WalkRow a = walk("2026-11-10T01:00:00+00:00", "2026-11-10T03:00:00+00:00", 1000.0);
        a.elapsedMs = 1_800_000L; // 30분 (종료-시작 2시간보다 우선)
        WalkRow b = walk("2026-11-10T05:00:00+00:00", "2026-11-10T05:10:00+00:00", 500.0); // 옛 기록 10분
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(null, Arrays.asList(a, b), null, SEOUL);
        assertEquals(40, m.get(LocalDate.of(2026, 11, 10)).getWalkMinutes());
    }

    @Test
    public void photos_coverCountAndPaths() {
        DiaryRow d = diary("2026-11-10", "t", "c", null);
        DiaryRows.PhotoRow p0 = new DiaryRows.PhotoRow();
        p0.storagePath = "p/0.jpg"; p0.sortOrder = 0;
        DiaryRows.PhotoRow p1 = new DiaryRows.PhotoRow();
        p1.storagePath = "p/1.jpg"; p1.sortOrder = 1; p1.isCover = true;
        d.photos = Arrays.asList(p1, p0); // 순서가 뒤섞여 와도
        assertEquals("p/1.jpg", DiaryRowMapper.coverPath(d));
        assertEquals(2, DiaryRowMapper.photoCount(d));
        assertEquals(Arrays.asList("p/0.jpg", "p/1.jpg"), DiaryRowMapper.allPhotoPaths(d));
        assertEquals("p/0.jpg", DiaryRowMapper.detailPhotos(d, new HashMap<String, String>()).get(0).getPath());
        assertTrue(DiaryRowMapper.detailPhotos(d, new HashMap<String, String>()).get(1).isCover());

        // 사진 행이 없고 photo_path 만 있는 옛 일기
        DiaryRow legacy = diary("2026-11-11", "t", "c", "p/old.jpg");
        assertEquals("p/old.jpg", DiaryRowMapper.coverPath(legacy));
        assertEquals(1, DiaryRowMapper.photoCount(legacy));
        assertTrue(DiaryRowMapper.detailPhotos(legacy, null).get(0).isCover());
        assertEquals(0, DiaryRowMapper.photoCount(diary("2026-11-12", "t", "c", null)));
    }

    @Test
    public void monthSummary_countsCareAndDiaries() {
        Map<LocalDate, DayRecord> m = DiaryRowMapper.toRecords(
                Arrays.asList(diary("2026-11-10", "t", "내용", null)), null,
                Arrays.asList(care("2026-11-10", "식사"), care("2026-11-12", "식사")), null, null, SEOUL);
        MonthSummary s = MonthSummary.from(YearMonth.of(2026, 11), m);
        assertEquals(2, s.getCareDoneCount());
        assertEquals(1, s.getDiaryCount());
        assertEquals(0, s.getWalkCount());
    }
}
