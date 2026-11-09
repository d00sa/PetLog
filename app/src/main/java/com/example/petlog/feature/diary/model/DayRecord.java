package com.example.petlog.feature.diary.model;

import java.time.LocalDate;

/**
 * 하루치 기록(산책 + 일기). 달력 한 칸과 "선택한 날짜" 카드가 이 객체를 사용한다.
 * 산책 값(거리/시간/걸음 수)은 산책 담당 팀원 데이터, 사진/일기 본문은 내 담당 데이터다.
 * 값이 없으면 photoUri / diaryText 는 null, 숫자는 0.
 */
public class DayRecord {

    private final LocalDate date;
    private final String photoUri;   // 대표 사진 (없으면 null)
    private final double distanceKm;
    private final int walkMinutes;
    private final int steps;
    private final String diaryText;  // 최대 500자 (없으면 null)

    public DayRecord(LocalDate date, String photoUri, double distanceKm,
                     int walkMinutes, int steps, String diaryText) {
        this.date = date;
        this.photoUri = photoUri;
        this.distanceKm = distanceKm;
        this.walkMinutes = walkMinutes;
        this.steps = steps;
        this.diaryText = diaryText;
    }

    public LocalDate getDate() { return date; }

    /** 대표 사진 주소. 없으면 null. */
    public String getPhotoUri() { return photoUri; }

    public double getDistanceKm() { return distanceKm; }

    public int getWalkMinutes() { return walkMinutes; }

    public int getSteps() { return steps; }

    /** 일기 본문. 없으면 null. */
    public String getDiaryText() { return diaryText; }

    public boolean hasPhoto() {
        return photoUri != null && !photoUri.isEmpty();
    }

    public boolean hasWalk() {
        return distanceKm > 0 || walkMinutes > 0;
    }

    public boolean hasDiary() {
        return hasPhoto() || (diaryText != null && !diaryText.isEmpty());
    }

    /** 달력에 발자국/사진을 표시할지 여부 (산책 또는 일기가 하나라도 있으면 true). */
    public boolean hasAnyRecord() {
        return hasWalk() || hasDiary();
    }
}
