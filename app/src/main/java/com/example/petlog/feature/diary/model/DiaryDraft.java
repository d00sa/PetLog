package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 저장 버튼을 눌렀을 때 화면이 repository 에 넘기는 입력. */
public final class DiaryDraft {

    private final LocalDate date;
    private final String diaryId;   // 새 일기도 화면이 미리 만든 id (재시도해도 중복 행이 안 생기게)
    private final boolean existing; // 서버에 이미 있는 일기를 고치는 중인지
    private final List<String> tagPetIds; // 반려견 태그 0개 ~ 내 반려견 수
    private final String title;
    private final String content;
    private final List<PhotoSlot> slots;

    public DiaryDraft(LocalDate date, String diaryId, boolean existing, List<String> tagPetIds,
                      String title, String content, List<PhotoSlot> slots) {
        this.date = date;
        this.diaryId = diaryId;
        this.existing = existing;
        this.tagPetIds = tagPetIds == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(tagPetIds));
        this.title = title == null ? "" : title;
        this.content = content == null ? "" : content;
        this.slots = slots == null ? Collections.<PhotoSlot>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(slots));
    }

    public LocalDate getDate() { return date; }

    public String getDiaryId() { return diaryId; }

    public boolean isExisting() { return existing; }

    public List<String> getTagPetIds() { return tagPetIds; }

    public String getTitle() { return title; }

    public String getContent() { return content; }

    public List<PhotoSlot> getSlots() { return slots; }
}
