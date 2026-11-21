package com.example.petlog.feature.diary.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.petlog.feature.diary.data.DiaryRows.CareRecordRow;
import com.example.petlog.feature.diary.data.DiaryRows.DiaryRow;
import com.example.petlog.feature.diary.data.DiaryRows.RoutineEmbed;
import com.example.petlog.feature.diary.data.DiaryRows.TagRow;
import com.example.petlog.feature.diary.data.DiaryRows.ScheduleRow;
import com.example.petlog.feature.diary.data.DiaryRows.WalkRow;
import com.example.petlog.feature.diary.model.DayDiary;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.MonthData;
import com.example.petlog.feature.diary.model.PetInfo;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DiaryMultiPetTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String BORI = "11111111-1111-4111-8111-111111111111";
    private static final String KONG = "22222222-2222-4222-8222-222222222222";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 16);

    private static List<PetInfo> pets() {
        return Arrays.asList(new PetInfo(BORI, "보리", 0), new PetInfo(KONG, "콩이", 1));
    }

    private static DiaryRow diary(String id, String pet, String date, String title, String photo) {
        DiaryRow d = new DiaryRow();
        d.id = id;
        d.petId = pet;
        d.entryDate = date;
        d.title = title;
        d.content = title + " 본문";
        d.photoPath = photo;
        return d;
    }

    private static WalkRow walk(String pet, String start, double meters, long elapsedMs) {
        WalkRow w = new WalkRow();
        w.petId = pet;
        w.participants = Arrays.asList(participant(pet));
        w.startedAt = start;
        w.distanceM = meters;
        w.elapsedMs = elapsedMs;
        return w;
    }

    private static DiaryRows.WalkParticipant participant(String petId) {
        DiaryRows.WalkParticipant participant = new DiaryRows.WalkParticipant();
        participant.petId = petId;
        return participant;
    }

    @Test
    public void calendarCountsSharedWalkOnceAndFiltersByParticipants() {
        WalkRow shared = walk(BORI, "2026-11-16T07:00:00Z", 2000, 1_800_000);
        shared.id = "shared";
        shared.participants = Arrays.asList(participant(BORI), participant(KONG));
        WalkRow solo = walk(BORI, "2026-11-16T08:00:00Z", 1000, 600_000);
        solo.id = "solo";
        List<WalkRow> walks = Arrays.asList(shared, solo, shared);
        MonthData month = new MonthData(pets(),
                DiaryRowMapper.toRecordsByPet(pets(), walks, null, null, SEOUL),
                null, null, DiaryRowMapper.toCalendarWalkTotals(walks, SEOUL));
        LocalDate date = LocalDate.of(2026, 11, 16);
        assertWalkTotals(month.recordsFor(null).get(date), 2, 40, 3.0);
        assertWalkTotals(month.recordsFor(BORI).get(date), 2, 40, 3.0);
        assertWalkTotals(month.recordsFor(KONG).get(date), 1, 30, 2.0);
    }

    @Test
    public void dailyWalkSummaryKeepsParticipantFilterAsWalksChange() {
        LocalDate date = LocalDate.of(2026, 11, 16);
        WalkRow solo = walk(BORI, "2026-11-16T08:00:00Z", 1000, 600_000);
        solo.id = "solo";
        WalkRow shared = walk(BORI, "2026-11-16T07:00:00Z", 2000, 1_800_000);
        shared.id = "shared";
        shared.participants = Arrays.asList(participant(BORI), participant(KONG));

        List<WalkRow> before = Arrays.asList(solo);
        List<WalkRow> afterSave = Arrays.asList(solo, shared, shared);
        assertNull(DiaryRowMapper.toWalkTotals(before, KONG, SEOUL).get(date));
        assertWalkTotals(DiaryRowMapper.toWalkTotals(afterSave, KONG, SEOUL).get(date), 1, 30, 2.0);
        assertWalkTotals(DiaryRowMapper.toWalkTotals(afterSave, null, SEOUL).get(date), 2, 40, 3.0);
        // 공동 산책 삭제 후에도 콩이 필터에는 보리 단독 산책이 나타나지 않는다.
        assertNull(DiaryRowMapper.toWalkTotals(before, KONG, SEOUL).get(date));
    }

    private static void assertWalkTotals(DayRecord record, int count, int minutes, double km) {
        assertEquals(count, record.getWalkCount());
        assertEquals(minutes, record.getWalkMinutes());
        assertEquals(km, record.getDistanceKm(), 0.0001);
    }

    private static CareRecordRow care(String pet, String title, String date) {
        CareRecordRow r = new CareRecordRow();
        r.performedOn = date;
        r.routine = new RoutineEmbed();
        r.routine.petId = pet;
        r.routine.title = title;
        return r;
    }

    private static DiaryRow tagged(DiaryRow d, String... petIds) {
        d.tags = new ArrayList<>();
        for (String id : petIds) {
            TagRow t = new TagRow();
            t.petId = id;
            d.tags.add(t);
        }
        return d;
    }

    private static Map<String, Map<LocalDate, DayRecord>> walkCare() {
        ScheduleRow s = new ScheduleRow();
        s.petId = KONG;
        s.title = "병원";
        s.scheduledAt = "2026-11-16T03:00:00Z";
        return DiaryRowMapper.toRecordsByPet(pets(),
                Arrays.asList(
                        walk(BORI, "2026-11-16T07:00:00Z", 2100, 1_800_000),
                        walk(KONG, "2026-11-16T05:30:00Z", 1400, 1_200_000)),
                Arrays.asList(care(BORI, "양치", "2026-11-16"), care(KONG, "밥", "2026-11-16")),
                Arrays.asList(s), SEOUL);
    }

    private static Map<LocalDate, DayDiary> diaries(DiaryRow... rows) {
        Map<String, String> urls = new HashMap<>();
        urls.put("p/bori.jpg", "https://img/bori");
        return DiaryRowMapper.toDiaries(pets(), Arrays.asList(rows), urls);
    }

    @Test
    public void walkAndCare_arePartitionedByPet_andUnknownPetIsIgnored() {
        Map<String, Map<LocalDate, DayRecord>> byPet = walkCare();
        assertEquals(2, byPet.size());
        assertEquals(1, byPet.get(BORI).get(DAY).getCareItems().size());
        assertEquals(2, byPet.get(KONG).get(DAY).getCareItems().size()); // 루틴 1 + 일정 1
        assertEquals("콩이", byPet.get(KONG).get(DAY).getCareItems().get(0).getPetName());
        assertFalse(byPet.get(BORI).get(DAY).hasDiary());
    }

    @Test
    public void diaryTags_zeroToAllPets_inRegistrationOrder() {
        Map<LocalDate, DayDiary> none = diaries(tagged(diary("d0", BORI, "2026-11-16", "태그 없음", null)));
        assertTrue(none.get(DAY).getTags().isEmpty());

        Map<LocalDate, DayDiary> all = diaries(
                tagged(diary("d1", BORI, "2026-11-16", "둘 다", "p/bori.jpg"), KONG, BORI,
                        "99999999-9999-4999-8999-999999999999")); // 남의 반려견 태그는 무시
        List<PetInfo> tags = all.get(DAY).getTags();
        assertEquals(2, tags.size());
        assertEquals("보리", tags.get(0).getName()); // 태그 저장 순서가 아니라 등록 순서
        assertEquals("콩이", tags.get(1).getName());
        assertEquals("https://img/bori", all.get(DAY).getCoverUri());
    }

    @Test
    public void diaryWithoutTagTable_fallsBackToAnchorPet() {
        Map<LocalDate, DayDiary> m = diaries(diary("d1", KONG, "2026-11-16", "예전 일기", null));
        assertEquals(1, m.get(DAY).getTags().size());
        assertTrue(m.get(DAY).hasTag(KONG));
        assertFalse(m.get(DAY).hasTag(BORI));
    }

    @Test
    public void oneDiaryPerDay_lastRowWins() {
        Map<LocalDate, DayDiary> m = diaries(
                diary("a", BORI, "2026-11-16", "먼저", null),
                diary("b", KONG, "2026-11-16", "나중", null));
        assertEquals(1, m.size());
        assertEquals("나중", m.get(DAY).getTitle());
    }

    @Test
    public void allView_mergesWalksAndShowsDiaryRegardlessOfTags() {
        MonthData data = new MonthData(pets(), walkCare(),
                diaries(tagged(diary("d1", BORI, "2026-11-16", "무태그", null))), null);
        DayRecord all = data.recordsFor(null).get(DAY);
        assertEquals("무태그", all.getDiary().getTitle());
        assertEquals(3.5, all.getDistanceKm(), 0.0001);
        assertEquals(50, all.getWalkMinutes());
        assertEquals(2, all.getWalkStats().size());
        assertEquals(14, all.getWalkStart().getHour());
        assertEquals(3, all.getCareItems().size());
        assertTrue(all.hasDiary() && all.hasWalk() && all.hasCare());
    }

    @Test
    public void petFilter_showsOnlyDiariesTaggedWithThatPet() {
        MonthData data = new MonthData(pets(), walkCare(),
                diaries(tagged(diary("d1", BORI, "2026-11-16", "콩이만", null), KONG)), null);
        DayRecord kong = data.recordsFor(KONG).get(DAY);
        assertEquals("콩이만", kong.getDiary().getTitle());
        assertEquals(1.4, kong.getDistanceKm(), 0.0001);
        DayRecord bori = data.recordsFor(BORI).get(DAY);
        assertNull(bori.getDiary()); // 보리는 태그되지 않음 (산책/케어만 보인다)
        assertTrue(bori.hasWalk());
        assertTrue(data.recordsFor("00000000-0000-4000-8000-0000000000ff").isEmpty());
    }

    @Test
    public void taggedBothPets_appearsInEitherFilter() {
        MonthData data = new MonthData(pets(), walkCare(),
                diaries(tagged(diary("d1", BORI, "2026-11-16", "함께", null), BORI, KONG)), null);
        assertNotNull(data.recordsFor(BORI).get(DAY).getDiary());
        assertNotNull(data.recordsFor(KONG).get(DAY).getDiary());
    }

    @Test
    public void diaryOnlyDay_isShownInAllAndTaggedFilterOnly() {
        MonthData data = new MonthData(pets(),
                DiaryRowMapper.toRecordsByPet(pets(), new ArrayList<WalkRow>(),
                        new ArrayList<CareRecordRow>(), new ArrayList<ScheduleRow>(), SEOUL),
                diaries(tagged(diary("d1", BORI, "2026-11-17", "혼자", null))), null);
        LocalDate d = LocalDate.of(2026, 11, 17);
        DayRecord r = data.recordsFor(null).get(d);
        assertTrue(r.hasDiary());
        assertFalse(r.hasWalk());
        assertFalse(r.hasCare());
        assertNull(data.recordsFor(BORI).get(d));   // 태그 없는 일기는 반려견 필터에서 안 보임
        assertNull(data.recordsFor(null).get(LocalDate.of(2026, 11, 18)));
    }

    @Test
    public void legacyMonthData_stillWorks() {
        Map<LocalDate, DayRecord> m = new HashMap<>();
        m.put(DAY, new DayRecord(DAY, null, 1.0, 10, 0, "글"));
        MonthData data = new MonthData("보리", m);
        assertTrue(data.hasPet());
        assertEquals("보리", data.getPetName());
        assertEquals(1, data.recordsFor(null).size());
        assertTrue(data.getRecords().get(DAY).hasDiary());
    }

    @Test
    public void noPets_meansNoPet() {
        MonthData data = new MonthData(new ArrayList<PetInfo>(),
                new HashMap<String, Map<LocalDate, DayRecord>>(), null, null);
        assertFalse(data.hasPet());
        assertTrue(data.getRecords().isEmpty());
    }

    @Test
    public void draft_carriesDateAndTags() {
        DiaryDraft d = new DiaryDraft(DAY, "id", false, Arrays.asList(BORI, KONG), "t", "c", null);
        assertEquals(DAY, d.getDate());
        assertEquals(2, d.getTagPetIds().size());
        DiaryDraft none = new DiaryDraft(DAY, "id", true, new ArrayList<String>(), "t", "c", null);
        assertTrue(none.getTagPetIds().isEmpty());
    }
}
