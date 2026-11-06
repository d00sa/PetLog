package com.example.petlog.feature.walk.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.LocationTrackingMode;
import com.naver.maps.map.util.FusedLocationSource;

import com.example.petlog.R;

public class WalkFragment extends Fragment {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1000;
    private FusedLocationSource locationSource;
    private NaverMap naverMap;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        locationSource = new FusedLocationSource(
                this,
                LOCATION_PERMISSION_REQUEST_CODE
        );
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        return inflater.inflate(
                R.layout.fragment_walk,
                container,
                false
        );
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        MapFragment mapFragment = (MapFragment)
                getChildFragmentManager()
                        .findFragmentById(R.id.walk_map);

        if (mapFragment != null) {
            mapFragment.getMapAsync(map -> {
                if (getView() == null)
                    return;

                naverMap = map;
                // 지도에 위치 정보를 공급
                map.setLocationSource(locationSource);
                // 지도에 현재 위치 버튼 표시
                map.getUiSettings().setLocationButtonEnabled(true);
                // 현재 위치를 표시하고 카메라도 따라 이동
                map.setLocationTrackingMode(LocationTrackingMode.Follow);
            });
        }
    }

    @Override
    public void onDestroyView() {
        if (naverMap != null) {
            naverMap.setLocationTrackingMode(LocationTrackingMode.None);
            naverMap.setLocationSource(null);
            naverMap = null;
        }
        super.onDestroyView();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {

        if (locationSource.onRequestPermissionsResult(requestCode, permissions, grantResults)) {
            if (!locationSource.isActivated() && naverMap != null) {
                naverMap.setLocationTrackingMode(LocationTrackingMode.None);
            }
            return;
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }
}