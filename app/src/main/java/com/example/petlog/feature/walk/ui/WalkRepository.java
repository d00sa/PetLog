package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.naver.maps.geometry.LatLng;

import java.util.ArrayList;
import java.util.List;

public class WalkRepository {

    //싱글톤
    private static final WalkRepository INSTANCE = new WalkRepository();
    // 경로를 구성하는 좌표 목록
    private final MutableLiveData<List<LatLng>> _route = new MutableLiveData<>(new ArrayList<>());

    //외부에서 객체를 만들지 못하도록 설정
    private WalkRepository() {
    }

    public static WalkRepository getInstance() {return INSTANCE;}

    // ViewModel이 좌표 목록의 변화를 관찰할 수 있도록 제공
    public LiveData<List<LatLng>> getRoute() {return _route;}

    // 수신한 위도·경도를 경로 목록에 추가
    public void addLocation(double latitude, double longitude) {

        // 기존 목록 복사
        List<LatLng> updatedRoute = new ArrayList<>(_route.getValue());
        // 새 위치를 목록 끝에 추가해 이동 순서를 유지
        updatedRoute.add(new LatLng(latitude, longitude));
        // 변경된 목록을 저장하고 관찰자에게 전달
        _route.setValue(updatedRoute);
    }

    // 이전 경로를 빈 목록으로 교체, 화면에도 변경을 전달하도록 함
    public void clearRoute() {
        _route.setValue(new ArrayList<>());
    }
}