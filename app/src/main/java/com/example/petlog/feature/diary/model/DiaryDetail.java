package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/** 편집 화면/전문 읽기에 쓰는 하루치 일기 전체. */
public final class DiaryDetail {

    private final DayRecord walkSummary;
    private final String diaryId;
    private final LocalDate date;
    private final String title;
    private final String content;
    private final List<DiaryPhoto> photos;   // sort_order 순서
    private final List<String> tagPetIds;    // 태그한 반려견 id (등록 순서, 없으면 빈 목록)

    public DiaryDetail(String diaryId, LocalDate date, String title, String content,
                       List<DiaryPhoto> photos, List<String> tagPetIds) {
        this(diaryId, date, title, content, photos, tagPetIds, null);
    }

    public DiaryDetail(String diaryId, LocalDate date, String title, String content,
                       List<DiaryPhoto> photos, List<String> tagPetIds, DayRecord walkSummary) {
        this.walkSummary = walkSummary;
        this.diaryId = diaryId;
        this.date = date;
        this.title = title == null ? "" : title;
        this.content = content == null ? "" : content;
        this.photos = photos == null
                ? Collections.<DiaryPhoto>emptyList() : Collections.unmodifiableList(photos);
        this.tagPetIds = tagPetIds == null
                ? Collections.<String>emptyList() : Collections.unmodifiableList(tagPetIds);
    }

    /** 그날 일기가 없으면 null. */
    public String getDiaryId() { return diaryId; }

    public LocalDate getDate() { return date; }

    public String getTitle() { return title; }

    public String getContent() { return content; }

    public List<DiaryPhoto> getPhotos() { return photos; }

    public List<String> getTagPetIds() { return tagPetIds; }

    public DayRecord getWalkSummary() { return walkSummary; }

    public boolean exists() { return diaryId != null; }
}
