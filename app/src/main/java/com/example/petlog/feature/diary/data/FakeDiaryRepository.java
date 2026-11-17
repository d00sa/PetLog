package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.model.CareItem;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.MonthData;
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
import java.util.UUID;

/**
 * 서버 설정이 없는 "로컬 미리보기" 용 임시 데이터. 오늘 이전 날짜에 규칙적으로 기록을 만들어 준다.
 * 미리보기에서도 일기 쓰기/고치기/지우기를 해볼 수 있게, 저장한 일기는 앱이 켜져 있는 동안 메모리에 보관한다.
 * 실제 서버 연동은 SupabaseDiaryRepository 가 담당한다 (BuildConfig.LOCAL_PREVIEW 가 true 일 때만 이 클래스를 쓴다).
 */
public class FakeDiaryRepository implements DiaryRepository {

    // 사진 대신 쓰는 임시 이미지(앱 안의 아이콘).
    private static final String SAMPLE_PHOTO =
            "android.resource://com.example.petlog/drawable/diary_ic_heart";
    private static final String PET_ID = "00000000-0000-4000-8000-000000000001";

    /** 사용자가 미리보기에서 저장한 일기 (앱을 끄면 사라진다). */
    private static final Map<LocalDate, DiaryDetail> SAVED = new HashMap<>();
    private static final Set<LocalDate> REMOVED = new HashSet<>();

    @Override
    public void loadMonth(YearMonth month, Callback<MonthData> callback) {
        Map<LocalDate, DayRecord> map = new HashMap<>();
        LocalDate today = LocalDate.now();
        synchronized (SAVED) {
            for (int d = 1; d <= month.lengthOfMonth(); d++) {
                LocalDate date = month.atDay(d);
                if (date.isAfter(today)) break;
                DiaryDetail saved = SAVED.get(date);
                if (saved != null) {
                    map.put(date, fromDetail(saved, sampleWalk(d), sampleCare(d)));
                    continue;
                }
                if ((d * 5 + month.getMonthValue()) % 4 == 0) continue; // 기록 없는 날
                boolean withPhoto = d % 3 == 0 && !REMOVED.contains(date);
                map.put(date, sample(date, d, withPhoto));
            }
        }
        callback.onSuccess(new MonthData(PET_ID, "보리", map, null));
    }

    private static double[] sampleWalk(int d) {
        double km = 1.0 + ((d * 7) % 25) / 10.0;
        return new double[]{km, (int) (km * 18), 1 + d % 2};
    }

    private static List<CareItem> sampleCare(int d) {
        List<CareItem> care = new ArrayList<>();
        if (d % 2 == 0) care.add(new CareItem(CareItem.Kind.ROUTINE, "밥 주기", "meal", true));
        if (d % 3 != 1) care.add(new CareItem(CareItem.Kind.ROUTINE, "양치", "hygiene", true));
        if (d % 5 == 0) care.add(new CareItem(CareItem.Kind.SCHEDULE, "병원 방문", "hospital", d % 10 == 0));
        return care;
    }

    private static DayRecord sample(LocalDate date, int d, boolean withPhoto) {
        double[] w = sampleWalk(d);
        return new DayRecord.Builder(date)
                .photoUri(withPhoto ? SAMPLE_PHOTO : null)
                .walk(w[0], (int) w[1], (int) w[2], LocalTime.of(16, 20))
                .diary(withPhoto ? "fake-" + date : null, withPhoto ? "임시 일기 제목" : null,
                        withPhoto ? d + "일의 임시 일기입니다." : null, withPhoto)
                .photoCount(withPhoto ? 1 : 0)
                .care(sampleCare(d))
                .build();
    }

    private static DayRecord fromDetail(DiaryDetail detail, double[] walk, List<CareItem> care) {
        String cover = null;
        for (DiaryPhoto p : detail.getPhotos()) if (p.isCover()) cover = p.getUrl();
        return new DayRecord.Builder(detail.getDate())
                .photoUri(cover)
                .walk(walk[0], (int) walk[1], (int) walk[2], LocalTime.of(16, 20))
                .diary(detail.getDiaryId(), detail.getTitle(), detail.getContent(), true)
                .photoCount(detail.getPhotos().size())
                .care(care)
                .build();
    }

    @Override
    public void loadDetail(String petId, LocalDate date, Callback<DiaryDetail> callback) {
        DiaryDetail detail;
        synchronized (SAVED) {
            detail = SAVED.get(date);
            if (detail == null && !REMOVED.contains(date) && date.getDayOfMonth() % 3 == 0
                    && !date.isAfter(LocalDate.now())) {
                detail = new DiaryDetail("fake-" + date, PET_ID, date, "임시 일기 제목",
                        date.getDayOfMonth() + "일의 임시 일기입니다.",
                        Arrays.asList(new DiaryPhoto("sample/" + date, 0, true, SAMPLE_PHOTO)));
            }
        }
        callback.onSuccess(detail != null ? detail
                : new DiaryDetail(null, PET_ID, date, "", "", new ArrayList<DiaryPhoto>()));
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
            String source = s.displaySource();
            photos.add(new DiaryPhoto(s.isNew() ? "local/" + UUID.randomUUID() : s.getExistingPath(),
                    i, s.isCover(), source));
        }
        synchronized (SAVED) {
            REMOVED.remove(draft.getDate());
            SAVED.put(draft.getDate(), new DiaryDetail(draft.getDiaryId(), draft.getPetId(),
                    draft.getDate(),
                    DiaryRules.resolvedTitle(draft.getTitle(), draft.getDate()),
                    DiaryRules.cleanContent(draft.getContent()), photos));
        }
        callback.onSuccess(new SaveResult(draft.getDiaryId(), null));
    }

    @Override
    public void delete(String petId, String diaryId, Callback<Void> callback) {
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
