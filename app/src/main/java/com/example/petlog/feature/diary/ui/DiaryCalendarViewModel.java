package com.example.petlog.feature.diary.ui;

import android.app.Application;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.petlog.BuildConfig;
import com.example.petlog.feature.diary.data.DiaryErrors;
import com.example.petlog.feature.diary.data.DiaryRepository;
import com.example.petlog.feature.diary.data.FakeDiaryRepository;
import com.example.petlog.feature.diary.data.SupabaseDiaryRepository;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.MonthData;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Map;

/**
 * 캘린더 화면 상태: 보고 있는 달 / 선택한 날짜 / 그 달의 기록 / 반려견 이름 / 로딩·오류.
 * 서버 설정이 없는 로컬 미리보기 빌드는 임시 데이터, 그 외에는 Supabase 에서 읽는다.
 */
public class DiaryCalendarViewModel extends AndroidViewModel {

    private final DiaryRepository repository;

    private final MutableLiveData<YearMonth> currentMonth = new MutableLiveData<>();
    private final MutableLiveData<LocalDate> selectedDate = new MutableLiveData<>();
    private final MutableLiveData<Map<LocalDate, DayRecord>> monthRecords =
            new MutableLiveData<>(Collections.<LocalDate, DayRecord>emptyMap());
    private final MutableLiveData<String> petName = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<String> petId = new MutableLiveData<>();
    private final MutableLiveData<DiaryDetail> readDetail = new MutableLiveData<>();

    /** ViewModelProvider 가 쓰는 생성자. */
    public DiaryCalendarViewModel(@NonNull Application application) {
        this(application, BuildConfig.LOCAL_PREVIEW
                ? new FakeDiaryRepository()
                : new SupabaseDiaryRepository(application));
    }

    DiaryCalendarViewModel(@NonNull Application application, DiaryRepository repository) {
        super(application);
        this.repository = repository;
        showMonth(YearMonth.from(LocalDate.now()));
    }

    public LiveData<YearMonth> getCurrentMonth() { return currentMonth; }

    public LiveData<LocalDate> getSelectedDate() { return selectedDate; }

    public LiveData<Map<LocalDate, DayRecord>> getMonthRecords() { return monthRecords; }

    /** 등록된 반려견 이름. 아직 불러오기 전이거나 반려견이 없으면 null. */
    public LiveData<String> getPetName() { return petName; }

    /** 등록된 반려견 id (일기 쓰기 화면에 넘긴다). 반려견이 없으면 null. */
    public LiveData<String> getPetId() { return petId; }

    public LiveData<Boolean> getLoading() { return loading; }

    /** "일기 전문 읽기"로 불러온 일기. 한 번 보여주고 clearReadDetail() 로 비운다. */
    public LiveData<DiaryDetail> getReadDetail() { return readDetail; }

    public void clearReadDetail() { readDetail.setValue(null); }

    /** 한 번 보여주고 clearError() 로 비운다. */
    public LiveData<String> getError() { return error; }

    public void clearError() { error.setValue(null); }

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

    /** 그날 일기 전체(본문/사진)를 불러와 getReadDetail() 로 알린다. */
    public void openDiary(LocalDate date) {
        String pid = petId.getValue();
        if (pid == null) return;
        repository.loadDetail(pid, date, new DiaryRepository.Callback<DiaryDetail>() {
            @Override
            public void onSuccess(DiaryDetail result) {
                if (result.exists()) readDetail.postValue(result);
            }

            @Override
            public void onError(Exception e) {
                error.postValue(DiaryErrors.userMessage(e));
            }
        });
    }

    /** 일기와 사진을 지운 뒤 달력을 새로고침한다. */
    public void deleteDiary(String diaryId) {
        String pid = petId.getValue();
        if (pid == null || diaryId == null) return;
        loading.setValue(true);
        repository.delete(pid, diaryId, new DiaryRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                error.postValue("일기를 지웠어요.");
                reload();
            }

            @Override
            public void onError(Exception e) {
                error.postValue(DiaryErrors.deleteMessage(e));
                loading.postValue(false);
            }
        });
    }

    /** 새로고침 (일기 저장/수정/삭제 후 호출). */
    public void reload() {
        YearMonth month = currentMonth.getValue();
        if (month != null) loadRecords(month);
    }

    /** 일기를 저장한 뒤 그 날짜를 선택하고 새로고침한다. */
    public void onDiaryChanged(LocalDate date) {
        if (date != null) {
            YearMonth m = YearMonth.from(date);
            if (!m.equals(currentMonth.getValue())) {
                showMonth(m);
                selectedDate.setValue(date);
                return;
            }
            selectedDate.setValue(date);
        }
        reload();
    }

    private void showMonth(YearMonth month) {
        currentMonth.setValue(month);
        selectedDate.setValue(CalendarMonthBuilder.defaultSelection(month, LocalDate.now()));
        monthRecords.setValue(Collections.<LocalDate, DayRecord>emptyMap()); // 이전 달 데이터 비우기
        loadRecords(month);
    }

    private void loadRecords(final YearMonth month) {
        if (Looper.myLooper() == Looper.getMainLooper()) loading.setValue(true);
        else loading.postValue(true);
        repository.loadMonth(month, new DiaryRepository.Callback<MonthData>() {
            @Override
            public void onSuccess(MonthData result) {
                // 응답이 늦게 왔을 때 이미 다른 달로 넘어갔다면 무시
                if (!month.equals(currentMonth.getValue())) return;
                petName.postValue(result.hasPet() ? result.getPetName() : null);
                petId.postValue(result.hasPet() ? result.getPetId() : null);
                monthRecords.postValue(result.getRecords());
                if (result.getWarning() != null) error.postValue(result.getWarning()); // 일부만 불러온 경우 안내
                loading.postValue(false); // 마지막에 내려서 화면이 한 번에 완성된 상태로 그려지게 함
            }

            @Override
            public void onError(Exception e) {
                if (!month.equals(currentMonth.getValue())) return;
                error.postValue(DiaryErrors.userMessage(e));
                loading.postValue(false);
            }
        });
    }

    @Override
    protected void onCleared() {
        repository.close();
    }
}
