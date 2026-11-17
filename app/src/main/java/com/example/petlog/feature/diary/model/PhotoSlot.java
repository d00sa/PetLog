package com.example.petlog.feature.diary.model;

/**
 * 편집 화면의 사진 한 칸. 이미 서버에 있는 사진(existingPath)이거나,
 * 갤러리에서 고른 뒤 줄여서 캐시에 저장해 둔 새 사진(localFile) 중 하나다.
 */
public final class PhotoSlot {

    private final String existingPath; // 서버 사진이면 Storage 경로, 새 사진이면 null
    private final String previewUrl;   // 서버 사진의 서명 주소 (없으면 null)
    private final String localFile;    // 새 사진의 캐시 파일 경로, 서버 사진이면 null
    private final boolean cover;

    private PhotoSlot(String existingPath, String previewUrl, String localFile, boolean cover) {
        this.existingPath = existingPath;
        this.previewUrl = previewUrl;
        this.localFile = localFile;
        this.cover = cover;
    }

    public static PhotoSlot existing(String path, String previewUrl, boolean cover) {
        return new PhotoSlot(path, previewUrl, null, cover);
    }

    public static PhotoSlot local(String localFile) {
        return new PhotoSlot(null, null, localFile, false);
    }

    public PhotoSlot withCover(boolean value) {
        return new PhotoSlot(existingPath, previewUrl, localFile, value);
    }

    public String getExistingPath() { return existingPath; }

    public String getPreviewUrl() { return previewUrl; }

    public String getLocalFile() { return localFile; }

    public boolean isCover() { return cover; }

    public boolean isNew() { return existingPath == null; }

    /** Glide 가 불러올 주소: 새 사진은 파일 경로, 서버 사진은 서명 주소. */
    public String displaySource() { return localFile != null ? localFile : previewUrl; }
}
