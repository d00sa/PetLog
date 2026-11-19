package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.model.CareItem;
import com.example.petlog.feature.diary.model.DayDiary;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.MonthData;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.model.PetWalk;
import com.example.petlog.feature.diary.model.PhotoSlot;
import com.example.petlog.feature.diary.model.SaveResult;
import com.example.petlog.feature.diary.util.DiaryRules;
import com.example.petlog.feature.diary.util.PhotoSlots;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 서버 설정이 없는 "로컬 미리보기" 용 임시 데이터. 반려견 두 마리(보리, 콩이)의 산책/케어와,
 * 하루 한 편의 일기(반려견 태그 0개/1개/2개가 번갈아 붙음)를 규칙적으로 만들어 준다.
 * 미리보기에서도 일기 쓰기/고치기/지우기를 해볼 수 있게, 저장한 일기는 앱이 켜져 있는 동안 메모리에 보관한다.
 * 실제 서버 연동은 SupabaseDiaryRepository 가 담당한다 (BuildConfig.LOCAL_PREVIEW 가 true 일 때만 이 클래스를 쓴다).
 */
public class FakeDiaryRepository implements DiaryRepository {

    // 사진 대신 쓰는 임시 이미지(앱 안의 아이콘).
    private static final String SAMPLE_PHOTO =
            "android.resource://com.example.petlog/drawable/diary_ic_heart";
    static final String BORI_ID = "00000000-0000-4000-8000-000000000001";
    static final String KONG_ID = "00000000-0000-4000-8000-000000000002";
    private static final List<PetInfo> PETS = Arrays.asList(
            new PetInfo(BORI_ID, "보리", 0), new PetInfo(KONG_ID, "콩이", 1));

    /** 사용자가 미리보기에서 저장한 일기 (날짜 → 일기). 앱을 끄면 사라진다. */
    private static final Map<LocalDate, DiaryDetail> SAVED = new HashMap<>();
    private static final Set<LocalDate> REMOVED = new HashSet<>();

    @Override
    public void loadMonth(YearMonth month, Callback<MonthData> callback) {
        Map<String, Map<LocalDate, DayRecord>> byPet = new HashMap<>();
        Map<LocalDate, DayDiary> diaries = new HashMap<>();
        LocalDate today = LocalDate.now();
        synchronized (SAVED) {
            for (PetInfo pet : PETS) {
                Map<LocalDate, DayRecord> map = new HashMap<>();
                int shift = pet.getColorIndex() * 3; // 반려견마다 기록이 다른 날에 생기게
                for (int d = 1; d <= month.lengthOfMonth(); d++) {
                    LocalDate date = month.atDay(d);
                    if (date.isAfter(today)) break;
                    if ((d * 5 + month.getMonthValue() + shift) % 4 == 0) continue; // 기록 없는 날
                    map.put(date, base(pet, date, d, shift).build());
                }
                byPet.put(pet.getId(), map);
            }
            for (int d = 1; d <= month.lengthOfMonth(); d++) {
                LocalDate date = month.atDay(d);
                if (date.isAfter(today)) break;
                DiaryDetail detail = detailFor(date);
                if (detail != null) diaries.put(date, toDayDiary(detail));
            }
        }
        callback.onSuccess(new MonthData(PETS, byPet, diaries, null));
    }

    /** 저장한 일기가 있으면 그것, 없으면 3일에 한 번 예제 일기. 지운 날은 없음. */
    private static DiaryDetail detailFor(LocalDate date) {
        DiaryDetail saved = SAVED.get(date);
        if (saved != null) return saved;
        if (REMOVED.contains(date) || date.getDayOfMonth() % 3 != 0) return null;
        // 태그 0개 → 1개(보리) → 2개를 번갈아
        List<String> tags = new ArrayList<>();
        int kind = (date.getDayOfMonth() / 3) % 3;
        if (kind == 1) tags.add(BORI_ID);
        if (kind == 2) { tags.add(BORI_ID); tags.add(KONG_ID); }
        return new DiaryDetail("fake-" + date, date, "임시 일기 제목",
                date.getDayOfMonth() + "일의 임시 일기입니다.",
                Arrays.asList(new DiaryPhoto("sample/" + date, 0, true, SAMPLE_PHOTO)), tags);
    }

    private static DayDiary toDayDiary(DiaryDetail detail) {
        String cover = null;
        for (DiaryPhoto p : detail.getPhotos()) if (p.isCover()) cover = p.getUrl();
        List<PetInfo> tags = new ArrayList<>();
        for (PetInfo p : PETS) if (detail.getTagPetIds().contains(p.getId())) tags.add(p);
        return new DayDiary(detail.getDiaryId(), detail.getTitle(), detail.getContent(), cover,
                detail.getPhotos().size(), tags);
    }

    private static double[] sampleWalk(int d, int shift) {
        double km = 1.0 + (((d + shift) * 7) % 25) / 10.0;
        return new double[]{km, (int) (km * 18), 1 + d % 2};
    }

    private static List<CareItem> sampleCare(PetInfo pet, int d) {
        List<CareItem> care = new ArrayList<>();
        String id = pet.getId();
        String name = pet.getName();
        if (d % 2 == 0) care.add(new CareItem(CareItem.Kind.ROUTINE, "밥 주기", "meal", true, id, name));
        if (d % 3 != 1) care.add(new CareItem(CareItem.Kind.ROUTINE, "양치", "hygiene", true, id, name));
        if (d % 5 == 0) care.add(new CareItem(CareItem.Kind.SCHEDULE, "병원 방문", "hospital", d % 10 == 0, id, name));
        return care;
    }

    private static DayRecord.Builder base(PetInfo pet, LocalDate date, int d, int shift) {
        double[] w = sampleWalk(d, shift);
        return new DayRecord.Builder(date)
                .walk(w[0], (int) w[1], (int) w[2], LocalTime.of(16 + pet.getColorIndex(), 20))
                .addWalkStat(new PetWalk(pet.getId(), pet.getName(), w[0], (int) w[1], (int) w[2]))
                .care(sampleCare(pet, d));
    }

    @Override
    public void loadDetail(LocalDate date, Callback<DiaryDetail> callback) {
        DiaryDetail detail;
        synchronized (SAVED) {
            detail = date.isAfter(LocalDate.now()) ? null : detailFor(date);
        }
        callback.onSuccess(detail != null ? detail
                : new DiaryDetail(null, date, "", "", new ArrayList<DiaryPhoto>(),
                new ArrayList<String>()));
    }

    @Override
    public void save(DiaryDraft draft, Callback<SaveResult> callback) {
        if (DiaryRules.validate(draft.getTitle(), draft.getContent(), draft.getSlots().size())
                != DiaryRules.Problem.NONE) {
            callback.onError(new IllegalArgumentException("Invalid diary"));
            return;
        }
        List<DiaryPhoto> photos = new ArrayList<>();
        List<PhotoSlot> slots = PhotoSlots.normalizeCover(draft.getSlots());
        for (int i = 0; i < slots.size(); i++) {
            PhotoSlot s = slots.get(i);
            photos.add(new DiaryPhoto(s.isNew() ? "local/" + draft.getDiaryId() + "/" + i
                    : s.getExistingPath(), i, s.isCover(), s.displaySource()));
        }
        List<String> tags = new ArrayList<>();
        for (PetInfo p : PETS) if (draft.getTagPetIds().contains(p.getId())) tags.add(p.getId());
        synchronized (SAVED) {
            DiaryDetail current = draft.getDate().isAfter(LocalDate.now()) ? null : detailFor(draft.getDate());
            if (current != null && !current.getDiaryId().equals(draft.getDiaryId())) {
                // 서버와 같은 규칙: 하루에 일기는 한 편만
                callback.onError(new IllegalStateException("A diary already exists for this day"));
                return;
            }
            REMOVED.remove(draft.getDate());
            SAVED.put(draft.getDate(), new DiaryDetail(draft.getDiaryId(), draft.getDate(),
                    DiaryRules.resolvedTitle(draft.getTitle(), draft.getDate()),
                    DiaryRules.cleanContent(draft.getContent()), photos, tags));
        }
        callback.onSuccess(new SaveResult(draft.getDiaryId(), null));
    }

    @Override
    public void delete(String diaryId, Callback<Void> callback) {
        synchronized (SAVED) {
            LocalDate found = null;
            for (Map.Entry<LocalDate, DiaryDetail> e : SAVED.entrySet()) {
                if (diaryId != null && diaryId.equals(e.getValue().getDiaryId())) found = e.getKey();
            }
            if (found != null) SAVED.remove(found);
            if (diaryId != null && diaryId.startsWith("fake-")) {
                REMOVED.add(LocalDate.parse(diaryId.substring(5))); // 예제 일기도 지울 수 있게
            }
        }
        callback.onSuccess(null);
    }
}
