package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.MonthData;
import com.example.petlog.feature.diary.model.SaveResult;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * 일기/산책/케어 기록을 가져오고 일기를 저장하는 통로.
 * 실제 앱은 SupabaseDiaryRepository, 서버 설정 없는 로컬 미리보기는 FakeDiaryRepository 를 쓴다.
 * 네트워크는 비동기이므로 콜백 형태이며, 콜백은 어느 스레드에서 불려도 된다 (ViewModel 이 postValue 로 받는다).
 */
public interface DiaryRepository {

    interface Callback<T> {
        void onSuccess(T result);

        void onError(Exception e);
    }

    /** 해당 월의 반려견 이름과 날짜별 기록(일기, 산책, 케어)을 가져온다. 기록이 없는 날은 맵에 없어도 된다. */
    void loadMonth(YearMonth month, Callback<MonthData> callback);

    /** 그날의 일기 전체(본문, 사진 목록, 태그). 일기는 하루 한 편이다. 없으면 diaryId 가 null 인 DiaryDetail. */
    void loadDetail(LocalDate date, Callback<DiaryDetail> callback);

    default void loadDetail(LocalDate date, String walkPetId, Callback<DiaryDetail> callback) {
        loadDetail(date, callback);
    }

    /**
     * 일기 저장(새로 쓰기/고치기). 사진은 draft 의 칸 순서대로 최대 3장, 반려견 태그는 0개 ~ 내 반려견 수.
     * 그날 이미 다른 일기가 있으면 실패한다 (하루 한 편).
     */
    void save(DiaryDraft draft, Callback<SaveResult> callback);

    /** 일기와 그 사진 파일을 지운다. */
    void delete(String diaryId, Callback<Void> callback);

    /** ViewModel 이 사라질 때 호출. 백그라운드 작업 정리용. */
    default void close() {
    }
}
