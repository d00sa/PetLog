package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 하루치 기록(일기 + 산책 + 케어). 달력 한 칸과 "선택한 날짜" 카드가 이 객체를 사용한다.
 * 반려견이 여럿이면 반려견별 기록을 merge() 로 합친 것이다 (산책은 합계, 일기/케어는 목록).
 * 값이 없으면 문자열/시각은 null, 숫자는 0, 목록은 빈 목록.
 */
public class DayRecord {

    private final LocalDate date;
    private final String photoUri;       // 달력 칸에 쓰는 대표 사진 (일기의 대표 사진)
    private final double distanceKm;     // 그날 산책 거리 합계
    private final int walkMinutes;       // 그날 산책 시간 합계
    private final int walkCount;         // 그날 산책 횟수
    private final int steps;             // DB 에 아직 없는 값 (0 이면 화면에 "-")
    private final int photoCount;        // 일기의 사진 수
    private final LocalTime walkStart;   // 그날 첫 산책 시작 시각 (기기 시간대 기준)
    private final DayDiary diary;        // 그날의 일기 (사용자당 하루 한 편, 없으면 null)
    private final List<PetWalk> walkStats;
    private final List<CareItem> careItems;

    private DayRecord(Builder b) {
        DayDiary d = b.diary;
        if (d == null && b.diaryExists) { // 예전 방식(일기 값을 낱개로 받음) 호환
            d = new DayDiary(b.diaryId, b.diaryTitle, b.diaryText, b.photoUri, b.photoCount);
        }
        this.diary = d;
        this.date = b.date;
        String cover = b.photoUri;
        if ((cover == null || cover.isEmpty()) && d != null && d.hasCover()) cover = d.getCoverUri();
        this.photoUri = cover;
        this.distanceKm = b.distanceKm;
        this.walkMinutes = b.walkMinutes;
        this.walkCount = b.walkCount;
        this.steps = b.steps;
        this.photoCount = d == null ? b.photoCount : d.getPhotoCount();
        this.walkStart = b.walkStart;
        this.walkStats = Collections.unmodifiableList(new ArrayList<>(b.walkStats));
        this.careItems = Collections.unmodifiableList(new ArrayList<>(b.careItems));
    }

    /** 간단 생성용 (테스트/임시 데이터). 산책이 있으면 1회로 본다. */
    public DayRecord(LocalDate date, String photoUri, double distanceKm,
                     int walkMinutes, int steps, String diaryText) {
        this(new Builder(date)
                .photoUri(photoUri)
                .walk(distanceKm, walkMinutes, (distanceKm > 0 || walkMinutes > 0) ? 1 : 0, null)
                .steps(steps)
                .diary(null, null, diaryText,
                        (photoUri != null && !photoUri.isEmpty())
                                || (diaryText != null && !diaryText.isEmpty()))
                .photoCount(photoUri != null && !photoUri.isEmpty() ? 1 : 0));
    }

    /** 일기/산책 전체 값을 한 번에 받는 생성자 (케어 없음). */
    public DayRecord(LocalDate date, String photoUri, double distanceKm, int walkMinutes,
                     int walkCount, int steps, String diaryTitle, String diaryText,
                     boolean diaryExists, LocalTime walkStart) {
        this(new Builder(date)
                .photoUri(photoUri)
                .walk(distanceKm, walkMinutes, walkCount, walkStart)
                .steps(steps)
                .diary(null, diaryTitle, diaryText, diaryExists)
                .photoCount(photoUri != null && !photoUri.isEmpty() ? 1 : 0));
    }

    /**
     * 반려견별 같은 날 산책/케어를 하나로 합치고, 그날의 일기(없으면 null)를 붙인다.
     * 산책은 합계, 시작 시각은 가장 이른 것, 케어/반려견별 산책은 주어진 순서대로 이어 붙인다.
     * 일기는 반려견과 무관하게 하루 한 편이라 반려견별 기록이 아니라 따로 받는다.
     */
    public static DayRecord merge(LocalDate date, List<DayRecord> records, DayDiary diary) {
        return merge(date, records, diary, null);
    }

    static DayRecord merge(LocalDate date, List<DayRecord> records, DayDiary diary, DayRecord walkTotal) {
        Builder b = new Builder(date);
        double km = 0;
        int minutes = 0;
        int count = 0;
        int steps = 0;
        LocalTime start = null;
        for (DayRecord r : records) {
            if (r == null) continue;
            km += r.distanceKm;
            minutes += r.walkMinutes;
            count += r.walkCount;
            steps += r.steps;
            if (r.walkStart != null && (start == null || r.walkStart.isBefore(start))) {
                start = r.walkStart;
            }
            for (PetWalk w : r.walkStats) b.addWalkStat(w);
            b.addCare(r.careItems);
        }
        if (walkTotal != null) {
            km = walkTotal.distanceKm;
            minutes = walkTotal.walkMinutes;
            count = walkTotal.walkCount;
            start = walkTotal.walkStart;
        }
        b.walk(km, minutes, count, start).steps(steps).setDiary(diary);
        return b.build();
    }

    public static final class Builder {
        private final LocalDate date;
        private String photoUri;
        private double distanceKm;
        private int walkMinutes;
        private int walkCount;
        private int steps;
        private String diaryId;
        private String diaryTitle;
        private String diaryText;
        private boolean diaryExists;
        private int photoCount;
        private LocalTime walkStart;
        private DayDiary diary;
        private final List<PetWalk> walkStats = new ArrayList<>();
        private List<CareItem> careItems = new ArrayList<>();

        public Builder(LocalDate date) { this.date = date; }

        public Builder photoUri(String v) { photoUri = v; return this; }

        public Builder walk(double km, int minutes, int count, LocalTime start) {
            distanceKm = km;
            walkMinutes = minutes;
            walkCount = count;
            walkStart = start;
            return this;
        }

        public Builder steps(int v) { steps = v; return this; }

        /** 일기 한 편(반려견을 모르는 예전 방식). */
        public Builder diary(String id, String title, String text, boolean exists) {
            diaryId = id;
            diaryTitle = title;
            diaryText = text;
            diaryExists = exists;
            return this;
        }

        public Builder setDiary(DayDiary d) {
            diary = d;
            return this;
        }

        public Builder addWalkStat(PetWalk w) {
            if (w != null) walkStats.add(w);
            return this;
        }

        public Builder photoCount(int v) { photoCount = v; return this; }

        public Builder care(List<CareItem> items) {
            careItems = items == null ? new ArrayList<CareItem>() : new ArrayList<>(items);
            return this;
        }

        public Builder addCare(List<CareItem> items) {
            if (items != null) careItems.addAll(items);
            return this;
        }

        public DayRecord build() { return new DayRecord(this); }
    }

    public LocalDate getDate() { return date; }

    /** 달력 칸에 쓰는 대표 사진 주소. 없으면 null. */
    public String getPhotoUri() { return photoUri; }

    public double getDistanceKm() { return distanceKm; }

    public int getWalkMinutes() { return walkMinutes; }

    public int getWalkCount() { return walkCount; }

    public int getSteps() { return steps; }

    /** 그날의 일기 (하루 한 편). 없으면 null. */
    public DayDiary getDiary() { return diary; }

    /** 반려견별 산책 합계 (산책한 반려견만). */
    public List<PetWalk> getWalkStats() { return walkStats; }

    /** 일기 id. 일기가 없으면 null. */
    public String getDiaryId() { return diary == null ? null : diary.getDiaryId(); }

    public String getDiaryTitle() { return diary == null ? null : diary.getTitle(); }

    /** 일기 본문. 없으면 null. */
    public String getDiaryText() { return diary == null ? null : diary.getText(); }

    /** 일기의 사진 수 (0~3). */
    public int getPhotoCount() { return photoCount; }

    /** 그날 첫 산책 시작 시각. 산책이 없으면 null. */
    public LocalTime getWalkStart() { return walkStart; }

    public List<CareItem> getCareItems() { return careItems; }

    public boolean hasPhoto() {
        return photoUri != null && !photoUri.isEmpty();
    }

    public boolean hasWalk() {
        return walkCount > 0 || distanceKm > 0 || walkMinutes > 0;
    }

    public boolean hasDiary() {
        return diary != null;
    }

    public boolean hasCare() {
        return !careItems.isEmpty();
    }

    /** 완료한 케어 수 (루틴 수행 + 완료 처리한 일정). */
    public int getCareDoneCount() {
        int n = 0;
        for (CareItem c : careItems) if (c.isDone()) n++;
        return n;
    }

    /** 달력에 칸을 강조할지 여부 (일기, 산책, 케어 중 하나라도 있으면 true). */
    public boolean hasAnyRecord() {
        return hasWalk() || hasDiary() || hasCare();
    }

    /** 달력 칸에 발자국/사진을 보여줄 기록인지 (케어만 있는 날은 점으로만 표시). */
    public boolean hasWalkOrDiary() {
        return hasWalk() || hasDiary();
    }
}
