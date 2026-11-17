package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;

/** 한 달치 조회 결과: 반려견과 날짜별 기록. */
public class MonthData {

    private final String petId;    // 등록된 반려견이 없으면 null
    private final String petName;  // 등록된 반려견이 없으면 null
    private final Map<LocalDate, DayRecord> records;
    private final String warning;  // 일부만 불러온 경우의 안내 (없으면 null)

    public MonthData(String petName, Map<LocalDate, DayRecord> records) {
        this(null, petName, records, null);
    }

    public MonthData(String petName, Map<LocalDate, DayRecord> records, String warning) {
        this(null, petName, records, warning);
    }

    public MonthData(String petId, String petName, Map<LocalDate, DayRecord> records,
                     String warning) {
        this.petId = petId;
        this.petName = petName;
        this.records = records == null
                ? Collections.<LocalDate, DayRecord>emptyMap() : records;
        this.warning = warning;
    }

    public String getPetId() { return petId; }

    public String getPetName() { return petName; }

    public Map<LocalDate, DayRecord> getRecords() { return records; }

    /** 예: 산책 기록만 못 불러온 경우. 화면은 불러온 만큼 보여주고 이 문구를 안내한다. */
    public String getWarning() { return warning; }

    public boolean hasPet() {
        return petName != null && !petName.isEmpty();
    }
}
