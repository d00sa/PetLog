package com.example.petlog.feature.diary.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 하루의 일기. 사용자당 하루 한 편이며, 반려견 태그가 0개 ~ (내 반려견 수)개 붙는다. */
public final class DayDiary {

    private final String diaryId;
    private final String title;     // 없으면 null
    private final String text;      // 없으면 null, 최대 500자
    private final String coverUri;  // 대표 사진 주소, 없으면 null
    private final int photoCount;
    private final List<PetInfo> tags; // 등록 순서대로, 태그가 없으면 빈 목록

    public DayDiary(String diaryId, String title, String text, String coverUri, int photoCount,
                    List<PetInfo> tags) {
        this.diaryId = diaryId;
        this.title = title;
        this.text = text;
        this.coverUri = coverUri;
        this.photoCount = photoCount;
        this.tags = Collections.unmodifiableList(
                tags == null ? new ArrayList<PetInfo>() : new ArrayList<>(tags));
    }

    public DayDiary(String diaryId, String title, String text, String coverUri, int photoCount) {
        this(diaryId, title, text, coverUri, photoCount, null);
    }

    public String getDiaryId() { return diaryId; }

    public String getTitle() { return title; }

    public String getText() { return text; }

    public String getCoverUri() { return coverUri; }

    public int getPhotoCount() { return photoCount; }

    public List<PetInfo> getTags() { return tags; }

    public boolean hasCover() { return coverUri != null && !coverUri.isEmpty(); }

    public boolean hasTag(String petId) {
        for (PetInfo p : tags) if (p.getId().equals(petId)) return true;
        return false;
    }
}
