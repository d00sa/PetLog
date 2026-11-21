package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 한 달치 조회 결과: 내 반려견들, 반려견별 산책/케어, 그리고 날짜별 일기(하루 한 편).
 * 일기는 반려견 소속이 아니라 반려견 "태그"를 가지므로 반려견별 기록과 따로 보관한다.
 */
public class MonthData {

    private final List<PetInfo> pets;
    private final Map<String, Map<LocalDate, DayRecord>> byPet; // 산책/케어만 담긴 반려견별 기록
    private final Map<LocalDate, DayDiary> diaries;
    private final Map<LocalDate, DayRecord> allWalks;
    private final Map<LocalDate, DayRecord> legacyRecords; // 반려견 구분 없는 예전 방식
    private final String legacyName;
    private final String warning;  // 일부만 불러온 경우의 안내 (없으면 null)

    /** 여러 반려견: 반려견 id → 날짜별 산책/케어 기록, 날짜별 일기. */
    public MonthData(List<PetInfo> pets, Map<String, Map<LocalDate, DayRecord>> byPet,
                     Map<LocalDate, DayDiary> diaries, String warning) {
        this(pets, byPet, diaries, warning, null);
    }

    public MonthData(List<PetInfo> pets, Map<String, Map<LocalDate, DayRecord>> byPet,
                     Map<LocalDate, DayDiary> diaries, String warning,
                     Map<LocalDate, DayRecord> allWalks) {
        this.allWalks = allWalks;
        this.pets = pets == null ? Collections.<PetInfo>emptyList() : pets;
        this.byPet = byPet == null
                ? Collections.<String, Map<LocalDate, DayRecord>>emptyMap() : byPet;
        this.diaries = diaries == null ? Collections.<LocalDate, DayDiary>emptyMap() : diaries;
        this.legacyRecords = null;
        this.legacyName = null;
        this.warning = warning;
    }

    /** 반려견 한 마리(이름만 아는 예전 방식, 테스트/미리보기용). */
    public MonthData(String petName, Map<LocalDate, DayRecord> records) {
        this(petName, records, null);
    }

    public MonthData(String petName, Map<LocalDate, DayRecord> records, String warning) {
        this.allWalks = null;
        this.pets = Collections.emptyList();
        this.byPet = Collections.emptyMap();
        this.diaries = Collections.emptyMap();
        this.legacyRecords = records == null
                ? Collections.<LocalDate, DayRecord>emptyMap() : records;
        this.legacyName = petName;
        this.warning = warning;
    }

    public List<PetInfo> getPets() { return pets; }

    /**
     * 반려견 필터를 적용한 날짜별 기록.
     * petId == null: 모든 반려견의 산책/케어를 합치고 그날의 일기를 (태그와 상관없이) 모두 보여준다.
     * petId != null: 그 반려견의 산책/케어, 그리고 그 반려견을 태그한 일기만 보여준다.
     */
    public Map<LocalDate, DayRecord> recordsFor(String petId) {
        if (legacyRecords != null) return legacyRecords;

        Set<LocalDate> dates = new HashSet<>();
        if (petId == null && allWalks != null) dates.addAll(allWalks.keySet());
        for (Map.Entry<String, Map<LocalDate, DayRecord>> e : byPet.entrySet()) {
            if (petId == null || petId.equals(e.getKey())) dates.addAll(e.getValue().keySet());
        }
        for (Map.Entry<LocalDate, DayDiary> e : diaries.entrySet()) {
            if (petId == null || e.getValue().hasTag(petId)) dates.add(e.getKey());
        }

        Map<LocalDate, DayRecord> out = new HashMap<>();
        for (LocalDate date : dates) {
            List<DayRecord> parts = new ArrayList<>();
            for (PetInfo p : pets) {
                if (petId != null && !petId.equals(p.getId())) continue;
                Map<LocalDate, DayRecord> m = byPet.get(p.getId());
                DayRecord r = m == null ? null : m.get(date);
                if (r != null) parts.add(r);
            }
            DayDiary diary = diaries.get(date);
            if (diary != null && petId != null && !diary.hasTag(petId)) diary = null;
            // 전체 보기에서는 공동 산책이 중복된 반려견별 합계를 사용하지 않는다.
            DayRecord walkTotal = petId == null && allWalks != null ? allWalks.get(date) : null;
            out.put(date, DayRecord.merge(date, parts, diary, walkTotal));
        }
        return out;
    }

    /** 모든 반려견을 합친 기록. */
    public Map<LocalDate, DayRecord> getRecords() { return recordsFor(null); }

    /** 첫 번째 반려견 이름 (예전 방식 호환). */
    public String getPetName() {
        if (!pets.isEmpty()) return pets.get(0).getName();
        return legacyName;
    }

    public String getPetId() { return pets.isEmpty() ? null : pets.get(0).getId(); }

    /** 예: 산책 기록만 못 불러온 경우. 화면은 불러온 만큼 보여주고 이 문구를 안내한다. */
    public String getWarning() { return warning; }

    public boolean hasPet() {
        return !pets.isEmpty() || (legacyName != null && !legacyName.isEmpty());
    }
}
