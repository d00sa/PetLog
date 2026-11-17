package com.example.petlog.feature.diary.util;

import java.time.LocalDate;

/** 일기 입력 규칙: 본문 500자, 사진 3장. (Android 의존성 없는 순수 Java → 단위 테스트 가능) */
public final class DiaryRules {

    public static final int MAX_CONTENT = 500;
    public static final int MAX_PHOTOS = 3;
    public static final int MAX_TITLE = 40;

    public enum Problem { NONE, EMPTY, CONTENT_TOO_LONG, TITLE_TOO_LONG, TOO_MANY_PHOTOS }

    private DiaryRules() {}

    /**
     * 저장 전 검사. 본문과 사진이 모두 없으면 저장할 게 없으므로 EMPTY.
     * 글자 수는 화면 입력창(EditText)과 같은 기준인 String.length() 로 센다.
     * 이 기준으로 500 이하면 DB 의 char_length(content) <= 500 도 항상 통과한다.
     */
    public static Problem validate(String title, String content, int photoCount) {
        String t = title == null ? "" : title;
        String c = content == null ? "" : content;
        if (photoCount > MAX_PHOTOS) return Problem.TOO_MANY_PHOTOS;
        if (c.length() > MAX_CONTENT) return Problem.CONTENT_TOO_LONG;
        if (t.trim().length() > MAX_TITLE) return Problem.TITLE_TOO_LONG;
        if (c.trim().isEmpty() && photoCount == 0) return Problem.EMPTY;
        return Problem.NONE;
    }

    /** diaries.title 은 비어 있으면 안 되는 컬럼이라, 제목을 안 쓰면 "10월 24일의 일기" 로 채운다. */
    public static String resolvedTitle(String title, LocalDate date) {
        String t = title == null ? "" : title.trim();
        if (!t.isEmpty()) return t;
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일의 일기";
    }

    /** 입력창 아래 "123/500" 표시. */
    public static String counter(int length) {
        return length + "/" + MAX_CONTENT;
    }

    /** 본문 끝의 공백/줄바꿈만 정리하고 앞쪽 들여쓰기는 그대로 둔다. */
    public static String cleanContent(String content) {
        if (content == null) return "";
        int end = content.length();
        while (end > 0 && Character.isWhitespace(content.charAt(end - 1))) end--;
        return content.substring(0, end);
    }
}
