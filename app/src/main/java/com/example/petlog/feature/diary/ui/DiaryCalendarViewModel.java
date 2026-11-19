package com.example.petlog.feature.diary.ui;

import android.app.Application;
import android.os.Handler;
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
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 캘린더 화면 상태: 보고 있는 달 / 선택한 날짜 / 그 달의 기록 / 내 반려견들과 보기 필터 / 로딩·오류.
 * 반려견이 여럿이면 기본은 모두 합쳐 보고, 필터로 한 마리만 골라 볼 수 있다.
 * 서버 설정이 없는 로컬 미리보기 빌드는 임시 데이터, 그 외에는 Supabase 에서 읽는다.
 */
public class DiaryCalendarViewModel extends AndroidViewModel {

    private final DiaryRepository repository;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long monthRequest;

    private final MutableLiveData<YearMonth> currentMonth = new MutableLiveData<>();
    private final MutableLiveData<LocalDate> selectedDate = new MutableLiveData<>();
    private final MutableLiveData<Map<LocalDate, DayRecord>> monthRecords =
            new MutableLiveData<>(Collections.<LocalDate, DayRecord>emptyMap());
    private final MutableLiveData<List<PetInfo>> pets =
            new MutableLiveData<>(Collections.<PetInfo>emptyList());
    private final MutableLiveData<String> petFilter = new MutableLiveData<>(); // null = 모든 반려견
    private MonthData lastData; // 마지막으로 불러온 달 (필터를 바꿀 때 다시 합치는 데 사용)
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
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

    /** 내 반려견들 (등록 순서). 아직 불러오기 전이거나 반려견이 없으면 빈 목록. */
    public LiveData<List<PetInfo>> getPets() { return pets; }

    /** 달력에 보고 있는 반려견 id. null 이면 모든 반려견을 합쳐 본다. */
    public LiveData<String> getPetFilter() { return petFilter; }

    public LiveData<String> getError() { return error; }
    public void clearError() { error.setValue(null); }

    public LiveData<DiaryDetail> getReadDetail() { return readDetail; }
    public void clearReadDetail() { readDetail.setValue(null); }

    public LiveData<Boolean> getLoading() { return loading; }

    /** 보기 필터 변경. null 이면 모든 반려견. */
    public void setPetFilter(String petId) {
        String now = petFilter.getValue();
        if (petId == null ? now == null : petId.equals(now)) return;
        petFilter.setValue(petId);
        applyFilter();
    }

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

    /** 그날 일기 전체(본문/사진/태그)를 불러와 getReadDetail() 로 알린다. */
    public void openDiary(LocalDate date) {
        repository.loadDetail(date, new DiaryRepository.Callback<DiaryDetail>() {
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
        if (diaryId == null) return;
        loading.setValue(true);
        repository.delete(diaryId, new DiaryRepository.Callback<Void>() {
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
        lastData = null;
        currentMonth.setValue(month);
        selectedDate.setValue(CalendarMonthBuilder.defaultSelection(month, LocalDate.now()));
        monthRecords.setValue(Collections.<LocalDate, DayRecord>emptyMap()); // 이전 달 데이터 비우기
        loadRecords(month);
    }

    private void loadRecords(final YearMonth month) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::reload);
            return;
        }
        long request = ++monthRequest;
        loading.setValue(true);
        repository.loadMonth(month, new DiaryRepository.Callback<MonthData>() {
            @Override
            public void onSuccess(MonthData result) {
                main.post(() -> {
                    if (request != monthRequest) return;
                    lastData = result;
                    pets.setValue(result.getPets());
                    String filter = petFilter.getValue();
                    if (filter != null && !containsPet(result.getPets(), filter)) {
                        petFilter.setValue(null);
                        filter = null;
                    }
                    monthRecords.setValue(result.recordsFor(filter));
                    if (result.getWarning() != null) error.setValue(result.getWarning());
                    loading.setValue(false);
                });
            }

            @Override
            public void onError(Exception e) {
                main.post(() -> {
                    if (request != monthRequest) return;
                    error.setValue(DiaryErrors.userMessage(e));
                    loading.setValue(false);
                });
            }
        });
    }

    private static boolean containsPet(List<PetInfo> list, String id) {
        for (PetInfo p : list) if (p.getId().equals(id)) return true;
        return false;
    }

    /** 이미 불러온 달을 새 필터로 다시 합쳐 보여준다 (서버 요청 없음). */
    private void applyFilter() {
        if (lastData == null) return;
        monthRecords.setValue(lastData.recordsFor(petFilter.getValue()));
    }

    @Override
    protected void onCleared() {
        repository.close();
    }
}
