package com.example.petlog.feature.diary.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 하루치 기록(일기 + 산책 + 케어). 달력 한 칸과 "선택한 날짜" 카드가 이 객체를 사용한다.
 * 일기는 diaries, 산책은 walks(하루 합계), 케어는 care_records / care_schedules 에서 온다.
 * 값이 없으면 문자열/시각은 null, 숫자는 0, 목록은 빈 목록.
 */
public class DayRecord {

    private final LocalDate date;
    private final String photoUri;       // 대표 사진 주소 (없으면 null)
    private final double distanceKm;     // 그날 산책 거리 합계
    private final int walkMinutes;       // 그날 산책 시간 합계
    private final int walkCount;         // 그날 산책 횟수
    private final int steps;             // DB 에 아직 없는 값 (0 이면 화면에 "-")
    private final String diaryId;        // 일기 행 id (일기가 없으면 null)
    private final String diaryTitle;
    private final String diaryText;      // 최대 500자
    private final boolean diaryExists;   // 일기 행이 있는지 (사진 주소를 못 구해도 true)
    private final int photoCount;        // 일기에 붙은 사진 수 (0~3)
    private final LocalTime walkStart;   // 그날 첫 산책 시작 시각 (기기 시간대 기준)
    private final List<CareItem> careItems;

    private DayRecord(Builder b) {
        this.date = b.date;
        this.photoUri = b.photoUri;
        this.distanceKm = b.distanceKm;
        this.walkMinutes = b.walkMinutes;
        this.walkCount = b.walkCount;
        this.steps = b.steps;
        this.diaryId = b.diaryId;
        this.diaryTitle = b.diaryTitle;
        this.diaryText = b.diaryText;
        this.diaryExists = b.diaryExists;
        this.photoCount = b.photoCount;
        this.walkStart = b.walkStart;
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

        public Builder diary(String id, String title, String text, boolean exists) {
            diaryId = id;
            diaryTitle = title;
            diaryText = text;
            diaryExists = exists;
            return this;
        }

        public Builder photoCount(int v) { photoCount = v; return this; }

        public Builder care(List<CareItem> items) {
            careItems = items == null ? new ArrayList<CareItem>() : new ArrayList<>(items);
            return this;
        }

        public DayRecord build() { return new DayRecord(this); }
    }

    public LocalDate getDate() { return date; }

    /** 대표 사진 주소. 없으면 null. */
    public String getPhotoUri() { return photoUri; }

    public double getDistanceKm() { return distanceKm; }

    public int getWalkMinutes() { return walkMinutes; }

    public int getWalkCount() { return walkCount; }

    public int getSteps() { return steps; }

    /** 일기 행 id. 일기가 없으면 null. */
    public String getDiaryId() { return diaryId; }

    public String getDiaryTitle() { return diaryTitle; }

    /** 일기 본문. 없으면 null. */
    public String getDiaryText() { return diaryText; }

    /** 일기에 붙은 사진 수 (0~3). */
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
        return diaryExists;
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
