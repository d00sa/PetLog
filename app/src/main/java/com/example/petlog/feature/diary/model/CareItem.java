package com.example.petlog.feature.diary.model;

/** 하루의 케어 한 건. 루틴 수행 기록(care_records)이거나 일정(care_schedules)이다. */
public final class CareItem {

    public enum Kind { ROUTINE, SCHEDULE }

    private final Kind kind;
    private final String title;
    private final String category;
    private final boolean done;

    public CareItem(Kind kind, String title, String category, boolean done) {
        this.kind = kind;
        this.title = title == null ? "" : title;
        this.category = category == null ? "" : category;
        this.done = done;
    }

    public Kind getKind() { return kind; }

    public String getTitle() { return title; }

    public String getCategory() { return category; }

    /** 루틴 수행 기록은 항상 true, 일정은 completed_at 이 있으면 true. */
    public boolean isDone() { return done; }
}
