package com.example.petlog.feature.diary.model;

/** 서버에 저장된 일기 사진 한 장. url 은 서명된 임시 주소(못 구했으면 null). */
public final class DiaryPhoto {

    private final String path;
    private final int sortOrder;
    private final boolean cover;
    private final String url;

    public DiaryPhoto(String path, int sortOrder, boolean cover, String url) {
        this.path = path;
        this.sortOrder = sortOrder;
        this.cover = cover;
        this.url = url;
    }

    /** Storage 경로: {pet_id}/{yyyy-MM-dd}/{uuid}.jpg */
    public String getPath() { return path; }

    public int getSortOrder() { return sortOrder; }

    public boolean isCover() { return cover; }

    public String getUrl() { return url; }
}
