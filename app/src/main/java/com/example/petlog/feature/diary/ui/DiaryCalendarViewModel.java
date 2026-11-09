package com.example.petlog.feature.diary.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.petlog.feature.diary.data.DiaryRepository;
import com.example.petlog.feature.diary.data.FakeDiaryRepository;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Map;

/**
 * 캘린더 화면 상태: 보고 있는 달 / 선택한 날짜 / 그 달의 기록.
 * 화면 회전 등에도 유지된다.
 */
public class DiaryCalendarViewModel extends ViewModel {

    private final DiaryRepository repository;

    private final MutableLiveData<YearMonth> currentMonth = new MutableLiveData<>();
    private final MutableLiveData<LocalDate> selectedDate = new MutableLiveData<>();
    private final MutableLiveData<Map<LocalDate, DayRecord>> monthRecords =
            new MutableLiveData<>(Collections.<LocalDate, DayRecord>emptyMap());

    /** ViewModelProvider 가 쓰는 기본 생성자. Supabase 연동 후에는 여기서 실제 Repository 를 넘긴다. */
    public DiaryCalendarViewModel() {
        this(new FakeDiaryRepository());
    }

    public DiaryCalendarViewModel(DiaryRepository repository) {
        this.repository = repository;
        LocalDate today = LocalDate.now();
        showMonth(YearMonth.from(today));
    }

    public LiveData<YearMonth> getCurrentMonth() { return currentMonth; }

    public LiveData<LocalDate> getSelectedDate() { return selectedDate; }

    public LiveData<Map<LocalDate, DayRecord>> getMonthRecords() { return monthRecords; }

    /** delta = -1 이전 달, +1 다음 달 */
    public void moveMonth(int delta) {
        YearMonth base = currentMonth.getValue();
        if (base == null) return;
        showMonth(base.plusMonths(delta));
    }

    /** 오늘이 있는 달로 이동하고 오늘을 선택한다. */
    public void goToToday() {
        showMonth(YearMonth.from(LocalDate.now()));
    }

    /** 날짜 선택. 앞/뒤 달의 회색 날짜를 누르면 그 달로 이동한 뒤 선택한다. */
    public void selectDate(LocalDate date) {
        YearMonth month = YearMonth.from(date);
        if (!month.equals(currentMonth.getValue())) {
            showMonth(month);
        }
        selectedDate.setValue(date);
    }

    /** 새로고침 (일기 저장/수정/삭제 후 호출). */
    public void reload() {
        YearMonth month = currentMonth.getValue();
        if (month != null) loadRecords(month);
    }

    private void showMonth(YearMonth month) {
        currentMonth.setValue(month);
        selectedDate.setValue(CalendarMonthBuilder.defaultSelection(month, LocalDate.now()));
        monthRecords.setValue(Collections.<LocalDate, DayRecord>emptyMap()); // 이전 달 데이터 비우기
        loadRecords(month);
    }

    private void loadRecords(final YearMonth month) {
        repository.loadMonth(month, new DiaryRepository.Callback<Map<LocalDate, DayRecord>>() {
            @Override
            public void onSuccess(Map<LocalDate, DayRecord> result) {
                // 응답이 늦게 왔을 때 이미 다른 달로 넘어갔다면 무시
                if (month.equals(currentMonth.getValue())) {
                    monthRecords.postValue(result);
                }
            }

            @Override
            public void onError(Exception e) {
                // TODO: 오류 안내(토스트/스낵바)용 LiveData 추가
            }
        });
    }
}
