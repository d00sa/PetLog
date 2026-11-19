package com.example.petlog.feature.diary.model;

/** 내 반려견 한 마리. colorIndex 는 등록 순서대로 정해져 태그/칩 색을 일정하게 유지한다. */
public final class PetInfo {

    private final String id;
    private final String name;
    private final int colorIndex;

    public PetInfo(String id, String name, int colorIndex) {
        this.id = id;
        this.name = name == null ? "" : name;
        this.colorIndex = Math.max(0, colorIndex);
    }

    public String getId() { return id; }

    public String getName() { return name; }

    public int getColorIndex() { return colorIndex; }
}
