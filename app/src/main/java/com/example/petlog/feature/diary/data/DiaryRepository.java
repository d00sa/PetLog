package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.model.DayRecord;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

/**
 * 일기/산책 기록을 가져오는 통로.
 * 지금은 FakeDiaryRepository(임시 데이터)를 쓰고, Supabase 연동 시 이 인터페이스를 구현한 클래스로 교체한다.
 * 네트워크는 비동기이므로 콜백 형태로 만들어 두었다.
 */
public interface DiaryRepository {

    interface Callback<T> {
        void onSuccess(T result);

        void onError(Exception e);
    }

    /** 해당 월의 날짜별 기록을 가져온다. 기록이 없는 날은 맵에 없어도 된다. */
    void loadMonth(YearMonth month, Callback<Map<LocalDate, DayRecord>> callback);
}
