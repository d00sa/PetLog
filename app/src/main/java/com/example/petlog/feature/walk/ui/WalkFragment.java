package com.example.petlog.feature.walk.ui;
import com.example.petlog.feature.walk.ui.Service.WalkTrackingService;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;
import android.os.Bundle;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.LocationTrackingMode;
import com.naver.maps.map.util.FusedLocationSource;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.overlay.PolylineOverlay;

import java.util.List;

import com.example.petlog.R;

public class WalkFragment extends Fragment {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1000;
    //사용자 현재 위치를 가져오는 객체
    private FusedLocationSource _locationSource;
    //네이버 지도 객체
    private NaverMap _naverMap;
    // 산책 상태를 관리하는 ViewModel을 보관.
    private WalkViewModel _viewModel;

    // 좌표들을 연결해서 지도 위에 표시할 선
    private final PolylineOverlay _routeLine = new PolylineOverlay();

    // 알림 권한을 요청하고, 사용자가 선택한 결과를 받음.
    private final ActivityResultLauncher<String> _notificationPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            isGranted -> {
                if (isGranted) {
                    // 사용자가 알림을 허용
                    Toast.makeText(
                            requireContext(),
                            "산책 기록 알림을 표시할 수 있습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                } else {
                    // 거부해도 서비스는 실행이 되야함
                    Toast.makeText(
                            requireContext(),
                            "알림이 꺼져 있어 알림창에 표시되지 않습니다.",
                            Toast.LENGTH_LONG
                    ).show();
                }
            });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        //WalkFragment에 연결된 ViewModel을 가져옴.
        _viewModel = new ViewModelProvider(this).get(WalkViewModel.class);
        //지도에 현재 위치를 공급할 객체를 만듦, Google 위치 서비스 이용
        _locationSource = new FusedLocationSource(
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
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Button startButton = view.findViewById(R.id.btn_start_walk);
        Button stopButton = view.findViewById(R.id.btn_stop_walk);

        // 시작 버튼에 산책 시작 함수 등록
        startButton.setOnClickListener(v -> {
            // Service를 실행하기 전에 위치 권한을 확인
            boolean fineGranted = requireContext().checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            boolean coarseGranted = requireContext().checkSelfPermission(
            Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

            if (!fineGranted && !coarseGranted) {
                // 두 권한 모두 없으면 실행 요청과 버튼 상태 변경 안함.
                Toast.makeText(requireContext(),
                        "현재 위치 버튼에서 위치 권한을 먼저 허용해 주세요.",
                        Toast.LENGTH_LONG).show();
                return;
            }

            // 실행할 Service를 지정
            Intent intent = new Intent(requireContext(), WalkTrackingService.class);

            try {
                // Android에 Service 시작을 요청
                requireContext().startForegroundService(intent);
                // observer가 버튼 상태를 바꾸도록 ViewModel을 갱신
                _viewModel.startWalk();

                // Android 13 이상에서만 알림 권한을 별도로 요청
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // 사용자가 알림 권한을 허용했는지 확인
                    boolean notificationGranted = requireContext().checkSelfPermission(
                    Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;

                    if (!notificationGranted) {
                        // 앞에서 등록한 도구로 권한 요청 창을 띄움
                        // 사용자의 선택 결과는 등록해 둔 콜백으로 전달
                        _notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                        );
                    }
                }

            } catch (SecurityException | IllegalStateException error) {
                Toast.makeText(requireContext(),
                        "Service를 시작하지 못했습니다.",
                        Toast.LENGTH_LONG).show();
            }
        });
        // 종료 버튼에 산책 종료 함수 등록
        stopButton.setOnClickListener(v -> {
            // 종료할 Service를 지정
            Intent intent = new Intent(requireContext(), WalkTrackingService.class);

            // Android에 Service 종료를 요청
            requireContext().stopService(intent);

            // 산책 상태 false
            // 기존 observer가 시작 버튼을 활성화하고 종료 버튼을 비활성화
            _viewModel.stopWalk();
        });

        // 현재 화면이 살아있는 동안 산책 상태의 변화를 관찰
        // 콜백 함수를 등록하여 산책 상태가 변경되면 실행되도록 함
        _viewModel.getWalking().observe(getViewLifecycleOwner(), walking -> {
            // 값이 true일 때만 산책 중으로 판단
            boolean isWalking = Boolean.TRUE.equals(walking);
            // 산책 중에는 시작 버튼 비활성화
            startButton.setEnabled(!isWalking);
            // 산책 중일 때만 종료 버튼 활성화
            stopButton.setEnabled(isWalking);
        });

        // 좌표 목록이 변경되면 실행
        _viewModel.getRoute().observe(getViewLifecycleOwner(), route -> {
            //경로선 다시 그리기
            drawRoute(route);
        });

        //자식인 지도 fragment 가져오기
        MapFragment mapFragment = (MapFragment) getChildFragmentManager().findFragmentById(R.id.walk_map);

        if (mapFragment != null) {
            //비동기로 가져오도록 설정
            mapFragment.getMapAsync(map -> {
                //기다리는 동안 산책 화면이 제거됐는지 확인
                if (getView() == null)
                    return;
                //네이버 지도 객체 할당
                _naverMap = map;
                // 지도에 위치 정보를 공급
                map.setLocationSource(_locationSource);
                // 지도에 현재 위치 버튼 표시
                map.getUiSettings().setLocationButtonEnabled(true);
                // 현재 위치를 표시하고 카메라도 따라 이동
                map.setLocationTrackingMode(LocationTrackingMode.Follow);

                // 드래그 후 지도 이동이 끝나면 현재 위치 따라가기를 다시 활성화
                map.addOnCameraIdleListener(() -> {
                    if (map.getLocationTrackingMode() == LocationTrackingMode.NoFollow) {
                        map.setLocationTrackingMode(LocationTrackingMode.Follow);
                    }
                });

                // 선 두께를 10픽셀로 설정
                _routeLine.setWidth(10);
                //지도 준비 전에 받은 좌표나, 화면 재진입 전 수집된 좌표도 표시
                drawRoute(_viewModel.getRoute().getValue());
            });
        }
    }

    @Override
    public void onDestroyView() {
        //이전 지도에 연결된 선을 분리
        _routeLine.setMap(null);

        if (_naverMap != null) {
            //지도 객체 할당 해제
            _naverMap.setLocationTrackingMode(LocationTrackingMode.None);
            _naverMap.setLocationSource(null);
            _naverMap = null;
        }
        super.onDestroyView();
    }

    //직접 호출 X -> 사용자가 권한을 허용하거나 거부하면 자동으로 호출
    //위치 권한 요청 창에서 사용자가 선택한 결과를 네이버 지도 SDK에 전달함
    @Override
    public void onRequestPermissionsResult(
            int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {

        if (_locationSource.onRequestPermissionsResult(requestCode, permissions, grantResults)) {
            //위치 기능이 활성화되지 않았다면 지도 추적 X
            if (!_locationSource.isActivated() && _naverMap != null) {
                _naverMap.setLocationTrackingMode(LocationTrackingMode.None);
            }
            return;
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /******************************************************  Private ******************************************************/
    // 전달받은 좌표 목록으로 경로선을 갱신
    private void drawRoute(List<LatLng> route) {
        if (_naverMap == null)
            return;

        // 좌표 목록이 없거나 좌표가 1개라면
        if (route == null || route.size() < 2) {
            _routeLine.setMap(null);
            return;
        }

        // 좌표를 이동 순서대로 연결
        _routeLine.setCoords(route);
        // 선을 현재 지도에 표시
        _routeLine.setMap(_naverMap);
    }
}
