package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.naver.maps.geometry.LatLng;
import java.util.List;

public class WalkViewModel extends ViewModel {

    // 산책 상태를 보관합니다. 처음에는 산책 전이므로 false입니다.
    private final MutableLiveData<Boolean> _walking = new MutableLiveData<>(false);
    private final WalkRepository _repository = WalkRepository.getInstance();

    // Fragment가 산책 상태만을 관찰하도록 제공
    public LiveData<Boolean> getWalking() {
        return _walking;
    }

    // Repository의 좌표 목록을 Fragment가 관찰할 수 있도록 함
    public LiveData<List<LatLng>> getRoute() {return _repository.getRoute();}

    //Fragment가 직접 접근 X -> ViewModel을 통해 경과 시간을 가져옴
    public long getElapsedMillis() {return _repository.getElapsedMillis();}

    //산책 기록 저장 여부를 선택하기 전의 완료 기록을 제공
    //Fragment는 이 값을 관찰해 요약과 선택 창을 표시
    public LiveData<WalkRecord> getCompletedRecord() {return _repository.getCompletedRecord();}

    // 시작 버튼을 눌렀을 때 산책 상태로 변경
    public void startWalk() {
        _walking.setValue(true);
    }

    // 종료 버튼을 눌렀을 때 산책이 끝난 상태로 변경
    public void stopWalk() {
        _walking.setValue(false);
    }

    //화면에서 받은 기록 '저장 안 함' 선택을 Repository에 전달
    public void discardCompletedRecord() {_repository.discardCompletedRecord();}

    // 화면에서 받은 저장 요청을 Repository에 전달
    public void saveCompletedRecord() {_repository.saveCompletedRecord();}

    // 화면에서 저장 진행 상태를 관찰하도록 제공
    public LiveData<WalkRepository.SaveState> getSaveState() {return _repository.getSaveState();}
}
