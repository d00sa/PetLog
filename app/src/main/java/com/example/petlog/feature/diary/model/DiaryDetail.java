package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/** 편집 화면/전문 읽기에 쓰는 하루치 일기 전체. */
public final class DiaryDetail {

    private final String diaryId;
    private final String petId;
    private final LocalDate date;
    private final String title;
    private final String content;
    private final List<DiaryPhoto> photos; // sort_order 순서

    public DiaryDetail(String diaryId, String petId, LocalDate date, String title,
                       String content, List<DiaryPhoto> photos) {
        this.diaryId = diaryId;
        this.petId = petId;
        this.date = date;
        this.title = title == null ? "" : title;
        this.content = content == null ? "" : content;
        this.photos = photos == null
                ? Collections.<DiaryPhoto>emptyList() : Collections.unmodifiableList(photos);
    }

    /** 그날 일기가 없으면 null. */
    public String getDiaryId() { return diaryId; }

    public String getPetId() { return petId; }

    public LocalDate getDate() { return date; }

    public String getTitle() { return title; }

    public String getContent() { return content; }

    public List<DiaryPhoto> getPhotos() { return photos; }

    public boolean exists() { return diaryId != null; }
}
