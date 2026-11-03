package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class WalkViewModel extends ViewModel {

    // 산책 상태를 보관합니다. 처음에는 산책 전이므로 false입니다.
    private final MutableLiveData<Boolean> _walking = new MutableLiveData<>(false);

    // Fragment가 산책 상태만을 관찰하도록 제공
    public LiveData<Boolean> getWalking() {
        return _walking;
    }

    // 시작 버튼을 눌렀을 때 산책 상태로 변경
    public void startWalk() {
        _walking.setValue(true);
    }

    // 종료 버튼을 눌렀을 때 산책이 끝난 상태로 변경
    public void stopWalk() {
        _walking.setValue(false);
    }
}
