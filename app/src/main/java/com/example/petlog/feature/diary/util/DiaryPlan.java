package com.example.petlog.feature.diary.util;

import com.example.petlog.feature.diary.model.PhotoSlot;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 저장할 때 "무엇을 올리고, 무엇을 지우고, 사진 행을 어떻게 남길지" 계산한다. (순수 Java)
 * 서버에 있던 사진 경로(serverPaths)와 화면의 사진 칸(slots)만 보고 결정한다.
 */
public final class DiaryPlan {

    public static final class Upload {
        public final String path;      // 올릴 Storage 경로
        public final String localFile; // 캐시에 있는 줄인 사진 파일

        Upload(String path, String localFile) {
            this.path = path;
            this.localFile = localFile;
        }
    }

    public static final class Row {
        public final String path;
        public final int sortOrder;
        public final boolean cover;

        Row(String path, int sortOrder, boolean cover) {
            this.path = path;
            this.sortOrder = sortOrder;
            this.cover = cover;
        }
    }

    public final List<Upload> uploads;
    public final List<String> deletions;  // 서버에 있었지만 화면에서 뺀 사진 (저장 성공 후 지움)
    public final List<Row> rows;          // diary_photos 에 남길 행 (칸 순서대로 0,1,2)
    public final String coverPath;        // diaries.photo_path 에 넣을 값 (사진 없으면 null)

    private DiaryPlan(List<Upload> uploads, List<String> deletions, List<Row> rows, String coverPath) {
        this.uploads = Collections.unmodifiableList(uploads);
        this.deletions = Collections.unmodifiableList(deletions);
        this.rows = Collections.unmodifiableList(rows);
        this.coverPath = coverPath;
    }

    /** 새 사진의 Storage 경로. 첫 폴더가 pet_id 여야 저장소 접근 정책을 통과한다. */
    public static String newPath(String petId, LocalDate date, String uuid) {
        return petId + "/" + date + "/" + uuid + ".jpg";
    }

    public static DiaryPlan build(String petId, LocalDate date, List<String> serverPaths,
                                  List<PhotoSlot> slots, Supplier<String> uuids) {
        if (slots.size() > DiaryRules.MAX_PHOTOS) {
            throw new IllegalArgumentException("사진은 최대 " + DiaryRules.MAX_PHOTOS + "장입니다.");
        }
        List<PhotoSlot> normalized = PhotoSlots.normalizeCover(slots);

        List<Upload> uploads = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        Set<String> kept = new HashSet<>();
        String cover = null;
        for (int i = 0; i < normalized.size(); i++) {
            PhotoSlot s = normalized.get(i);
            String path;
            if (s.isNew()) {
                path = newPath(petId, date, uuids.get());
                uploads.add(new Upload(path, s.getLocalFile()));
            } else {
                path = s.getExistingPath();
                kept.add(path);
            }
            rows.add(new Row(path, i, s.isCover()));
            if (s.isCover()) cover = path;
        }

        List<String> deletions = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String p : serverPaths) {
            if (p != null && !p.isEmpty() && !kept.contains(p) && seen.add(p)) deletions.add(p);
        }
        return new DiaryPlan(uploads, deletions, rows, cover);
    }
}
