package com.example.petlog.feature.diary.model;

/** 저장 결과. warning 이 있으면 저장은 됐지만 일부(예: 사진 3장 중 대표 1장만)만 반영된 것이다. */
public final class SaveResult {

    private final String diaryId;
    private final String warning;

    public SaveResult(String diaryId, String warning) {
        this.diaryId = diaryId;
        this.warning = warning;
    }

    public String getDiaryId() { return diaryId; }

    public String getWarning() { return warning; }
}
