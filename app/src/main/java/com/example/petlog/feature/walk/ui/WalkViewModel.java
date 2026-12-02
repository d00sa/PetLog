package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import android.content.Context;

import com.example.petlog.feature.pet.data.PetRepository;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Collections;
import java.util.function.Consumer;

public class WalkViewModel extends ViewModel {
    private final WalkRepository _repository = WalkRepository.getInstance();
    private List<String> metricsSessionPets = Collections.emptyList();
    private String metricsPetId;

    // 화면은 Repository에 보관된 공통 산책 상태를 관찰
    public LiveData<WalkRepository.WalkState> getWalkState() {
        return _repository.getWalkState();
    }

    // Repository의 좌표 목록을 Fragment가 관찰할 수 있도록 함
    public LiveData<WalkRoute> getRoute() {return _repository.getRoute();}

    // Repository의 누적 이동 거리를 Fragment가 관찰할 수 있도록 전달
    public LiveData<Double> getDistanceMeters() {return _repository.getDistanceMeters();}

    //Fragment가 직접 접근 X -> ViewModel을 통해 경과 시간을 가져옴
    public long getElapsedMillis() {return _repository.getElapsedMillis();}

    //산책 기록 저장 여부를 선택하기 전의 완료 기록을 제공
    //Fragment는 이 값을 관찰해 요약과 선택 창을 표시
    public LiveData<WalkRecord> getCompletedRecord() {return _repository.getCompletedRecord();}

    //화면에서 받은 기록 '저장 안 함' 선택을 Repository에 전달
    public void discardCompletedRecord() {_repository.discardCompletedRecord();}

    // Context를 필드에 보관하지 않고 Repository에 전달만 함
    public void saveCompletedRecord(Context context) {_repository.saveCompletedRecord(context.getApplicationContext());}

    // Repository가 조회한 기록 목록을 Fragment에 전달
    // 목록을 복사하지 않고 같은 LiveData를 관찰하도록 연결
    public LiveData<List<JsonObject>> getSavedRecords() {return _repository.getSavedRecords();}

    // 조회 중 발생한 오류 메시지를 Fragment에 전달
    public LiveData<String> getRecordsError() {return _repository.getRecordsError();}

    // Fragment의 조회 요청을 Repository에 전달
    public void loadSavedRecords(Context context, String petId) {
        // ViewModel에는 Context를 보관하지 않고 앱 Context만 전달
        _repository.loadSavedRecords(
                context.getApplicationContext(),
                petId
        );
    }

    // 반려견 ID를 찾는 과정까지 Repository에 맡김
    public void loadMySavedRecords(Context context) {_repository.loadMySavedRecords(context.getApplicationContext());}

    // 화면에서 저장 진행 상태를 관찰하도록 제공
    public LiveData<WalkRepository.SaveState> getSaveState() {return _repository.getSaveState();}

    void loadLocalWalkRoute(Context context, String recordId, Consumer<WalkRoute> onResult) {
        _repository.loadLocalWalkRoute(context.getApplicationContext(), recordId, onResult);
    }

    void loadWalkDetails(Context context, String recordId) {
        _repository.loadWalkDetails(context.getApplicationContext(), recordId);
    }

    public void deleteWalkRecord(Context context, String recordId, Runnable onDeleted, Runnable onFailed) {
        // 비동기 요청에 화면 Context가 남지 않도록 앱 Context를 전달한다.
        _repository.deleteWalkRecord(context.getApplicationContext(), recordId, onDeleted, onFailed);
    }

    public LiveData<JsonObject> getSelectedRecordDetails() {return _repository.getSelectedRecordDetails();}

    List<WalkRepository.RecordPet> getRecordPets(JsonObject detail, String petId) {
        return _repository.getRecordPets(detail, petId);
    }
    List<String> getActivePetIds() {return _repository.getActivePetIds();}

    String getMetricsPetId() {
        List<String> activePets = getActivePetIds();
        // Repository는 산책을 시작할 때마다 변경 불가능한 새 목록을 보관한다.
        if (metricsSessionPets != activePets) {
            metricsSessionPets = activePets;
            metricsPetId = activePets.isEmpty() ? null : activePets.get(0);
        }
        return metricsPetId;
    }

    void selectMetricsPet(String petId) {
        getMetricsPetId();
        if (metricsSessionPets.contains(petId)) metricsPetId = petId;
    }

    WalkPetEstimate getSelectedPetEstimate() {
        String petId = getMetricsPetId();
        return petId == null ? null : _repository.getActivePetEstimates().get(petId);
    }

    void loadWalkPetChoices(Context context,
                            Consumer<List<WalkRepository.PetChoice>> result,
                            Runnable failure) {
        _repository.loadWalkPetChoices(context.getApplicationContext(), result, failure);
    }

    void loadPetPhotoUrl(Context context, String petId, String photoPath, Consumer<String> result) {
        new PetRepository(context.getApplicationContext()).photoUrl(petId, photoPath, result);
    }

}
