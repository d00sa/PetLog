package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import com.naver.maps.geometry.LatLng;
import java.util.List;

public class WalkViewModel extends ViewModel {
    private final WalkRepository _repository = WalkRepository.getInstance();

    // 화면은 Repository에 보관된 공통 산책 상태를 관찰
    public LiveData<Boolean> getWalking() {return _repository.getWalking();}

    // Repository의 좌표 목록을 Fragment가 관찰할 수 있도록 함
    public LiveData<List<LatLng>> getRoute() {return _repository.getRoute();}

    //Fragment가 직접 접근 X -> ViewModel을 통해 경과 시간을 가져옴
    public long getElapsedMillis() {return _repository.getElapsedMillis();}

    //산책 기록 저장 여부를 선택하기 전의 완료 기록을 제공
    //Fragment는 이 값을 관찰해 요약과 선택 창을 표시
    public LiveData<WalkRecord> getCompletedRecord() {return _repository.getCompletedRecord();}

    //화면에서 받은 기록 '저장 안 함' 선택을 Repository에 전달
    public void discardCompletedRecord() {_repository.discardCompletedRecord();}

    // 화면에서 받은 저장 요청을 Repository에 전달
    public void saveCompletedRecord() {_repository.saveCompletedRecord();}

    // 화면에서 저장 진행 상태를 관찰하도록 제공
    public LiveData<WalkRepository.SaveState> getSaveState() {return _repository.getSaveState();}
}
