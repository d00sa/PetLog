package com.example.petlog.feature.walk.ui;
import com.example.petlog.feature.walk.ui.Service.WalkTrackingService;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;
import android.widget.TextView;
import android.widget.Button;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.LocationTrackingMode;
import com.naver.maps.map.util.FusedLocationSource;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.overlay.PolylineOverlay;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.example.petlog.R;

public class WalkFragment extends Fragment {

    /****************************************************** Variable ******************************************************/
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1000;
    //사용자 현재 위치를 가져오는 객체
    private FusedLocationSource _locationSource;
    //네이버 지도 객체
    private NaverMap _naverMap;
    // 산책 상태를 관리하는 ViewModel을 보관.
    private WalkViewModel _viewModel;
    // 조회한 산책 기록을 목록 항목에 연결할 Adapter
    private WalkRecordAdapter _recordAdapter;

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

    // 경과 시간을 표시할 화면 요소입니다.
    private TextView _elapsedTimeText;

    // 화면 갱신 작업을 메인 스레드에 예약
    private final Handler _timeHandler = new Handler(Looper.getMainLooper());

    // 마지막 지도 조작 후 3초가 지나면 현재 위치 추적을 재개
    private static final long MAP_RETURN_DELAY_MILLIS = 3_000L;

    // 지도 자동 복귀 예약을 관리
    private final Handler _mapReturnHandler = new Handler(Looper.getMainLooper());

    // 예약 시점이 아니라 실행 시점의 지도 상태를 확인
    private final Runnable _returnToLocation = () -> {
        // 화면이 제거됐거나 이미 위치를 따라가는 중이면 변경X
        if (_naverMap != null
                && _naverMap.getLocationTrackingMode() == LocationTrackingMode.NoFollow) {
            _naverMap.setLocationTrackingMode(LocationTrackingMode.Follow);
        }
    };

    // 경과 시간을 읽어 표시, 다음 갱신을 예약
    private final Runnable _updateElapsedTime = new Runnable() {
        @Override
        public void run() {
            // 화면이 제거됐다면 갱신X
            if (_elapsedTimeText == null)
                return;

            // 실제 경과 시간을 읽음
            long totalSeconds = _viewModel.getElapsedMillis() / 1000L;

            long hours = totalSeconds / 3600;
            long minutes = (totalSeconds % 3600) / 60;
            long seconds = totalSeconds % 60;

            // 시:분:초 형식으로 표시
            _elapsedTimeText.setText(String.format(
                    Locale.getDefault(),
                    "%02d:%02d:%02d",
                    hours, minutes, seconds
            ));

            //1초 뒤에 이 작업을 다시 실행
            _timeHandler.postDelayed(this, 1000L);
        }
    };

    // 화면이 제거될 때 선택 창도 정리하기 위해 보관
    private AlertDialog _summaryDialog;
    private AlertDialog savePetDialog;

    /****************************************************** Life Cycle ******************************************************/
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

        _elapsedTimeText = view.findViewById(R.id.walk_elapsed_time_text);
        Button startButton = view.findViewById(R.id.walk_start_button);
        Button stopButton = view.findViewById(R.id.walk_stop_button);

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

        // 산책이 종료되어 완료 기록이 만들어지면 실행
        _viewModel.getCompletedRecord().observe(getViewLifecycleOwner(), record -> {
            if (record == null)
                return;

            // 이미 선택 창이 열려 있다면 중복으로 띄우지 않는다
            if (_summaryDialog != null && _summaryDialog.isShowing())
                return;

            // 저장창 XML을 실제 화면 객체로 생성
            View summaryView = getLayoutInflater().inflate(R.layout.dialog_walk_summary, null, false);
            // 시작·종료 시각을 기기 설정에 맞는 날짜·시간 문자열로 변경
            DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM);

            // 저장창 내부에서 시작·종료 시각을 표시할 TextView를 찾음
            TextView timesText = summaryView.findViewById(R.id.walk_summary_times_text);

            // 완료 기록의 시작·종료 시각을 문자열로 만들어 표시
            timesText.setText(
                    "시작: " + dateFormat.format(new Date(record.getStartedAtMillis()))
                            + "\n종료: " + dateFormat.format(new Date(record.getEndedAtMillis()))
            );

            // 최종 경과 시간을 시·분·초로 나눔
            long totalSeconds = record.getElapsedMillis() / 1000L;

            // 저장창 내부에서 산책 시간을 표시할 TextView를 찾음
            TextView durationText = summaryView.findViewById(R.id.walk_summary_duration_text);

            // 최종 경과 시간을 시:분:초 형식으로 표시
            durationText.setText(String.format(
                    Locale.getDefault(),
                    "%02d:%02d:%02d",
                    totalSeconds / 3600,
                    (totalSeconds % 3600) / 60,
                    totalSeconds % 60
            ));

            // 제목과 내용, 버튼이 들어 있는 새 레이아웃으로 창을 표시
            _summaryDialog = new MaterialAlertDialogBuilder(requireContext())
                    // 둥근 모서리가 적용된 배경을 다이얼로그에 사용
                    .setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(
                            requireContext(),
                            R.drawable.bg_walk_summary
                    ))
                    .setView(summaryView)
                    .setCancelable(false)
                    .show();

            // 기본 다이얼로그 버튼 대신 XML에 만든 버튼을 가져옴
            Button saveButton = summaryView.findViewById(R.id.walk_summary_save_button);
            Button discardButton = summaryView.findViewById(R.id.walk_summary_discard_button);

            // 저장 요청만 보내고, 성공했을 때 창을 닫는 기존 처리를 유지
            saveButton.setOnClickListener(v -> {
                _viewModel.saveCompletedRecord(
                        requireContext().getApplicationContext()
                );
            });

            // 커스텀 버튼은 자동으로 창을 닫지 않으므로 직접 닫음
            discardButton.setOnClickListener(v -> {
                _viewModel.discardCompletedRecord();
                _summaryDialog.dismiss();
                _summaryDialog = null;
            });

            // 화면을 다시 만든 경우에도 현재 저장 상태를 반영
            renderSaveState(_viewModel.getSaveState().getValue());
        });

        // 저장 상태가 바뀔 때마다 창과 버튼을 갱신
        _viewModel.getSaveState().observe(getViewLifecycleOwner(), state -> {
            renderSaveState(state);
        });

        // XML에 추가한 기록 목록을 가져옴
        RecyclerView recordsList = view.findViewById(R.id.walk_records_list);
        // 현재 화면에서 사용할 Adapter 생성
        _recordAdapter = new WalkRecordAdapter();

        // RecyclerView가 이 Adapter를 통해 항목을 표시하도록 연결
        recordsList.setAdapter(_recordAdapter);

        // DB에서 조회한 기록 목록이 변경되면 실행
        _viewModel.getSavedRecords().observe(getViewLifecycleOwner(), records -> {
            // 아직 결과가 없거나 새 조회를 시작한 상태
            if (records == null) {
                return;
            }

            // 조회한 기록 목록을 Adapter에 전달
            _recordAdapter.setRecords(records);

            // 우선 Fragment까지 전달됐는지 개수로 확인
            // 이후 이 위치에 화면의 기록 목록을 갱신하는 코드를 연결
            Log.d("WalkLoad",
                    "Fragment가 받은 산책 기록 수: " + records.size());
        });

        // 조회 실패 메시지를 전달받으면 사용자에게 안내
        _viewModel.getRecordsError().observe(getViewLifecycleOwner(), message -> {
            // 오류가 초기화된 경우에는 안내하지 않음
            if (message == null) {
                return;
            }

            Toast.makeText(
                    requireContext(),
                    message,
                    Toast.LENGTH_SHORT
            ).show();
        });

        // 결과와 오류를 관찰하도록 등록한 뒤 실제 조회를 시작
        _viewModel.loadMySavedRecords(requireContext());

        //자식인 지도 fragment 가져오기
        MapFragment mapFragment = (MapFragment) getChildFragmentManager().findFragmentById(R.id.walk_map_fragment);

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

                // 사용자가 지도를 움직이는 동안에는 이전 자동 복귀 예약을 취소
                map.addOnCameraChangeListener((reason, animated) -> {
                    if (reason == com.naver.maps.map.CameraUpdate.REASON_GESTURE) {
                        _mapReturnHandler.removeCallbacks(_returnToLocation);
                    }
                });

                // 지도 움직임이 멈추면 그 시점부터 3초 후 복귀하도록 예약
                map.addOnCameraIdleListener(() -> {
                    // 중복 예약을 막고 마지막 조작을 기준으로 다시 기다림
                    _mapReturnHandler.removeCallbacks(_returnToLocation);
                    if (map.getLocationTrackingMode() == LocationTrackingMode.NoFollow) {
                        _mapReturnHandler.postDelayed(
                                _returnToLocation,
                                MAP_RETURN_DELAY_MILLIS
                        );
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
    public void onStart() {
        super.onStart();

        // 화면에 돌아오면 이전 자동 복귀 예약을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);

        // 지도가 이미 준비되어 있다면 대기 없이 현재 위치 추적을 재개
        // 아직 준비되지 않았다면 기존 getMapAsync()에서 Follow를 설정
        if (_naverMap != null)
            _naverMap.setLocationTrackingMode(LocationTrackingMode.Follow);

        //화면이 보이면 즉시 표시, 이후 1초마다 갱신
        _timeHandler.post(_updateElapsedTime);
    }

    @Override
    public void onStop() {
        // 화면이 보이지 않으면 화면 갱신 예약 취소
        _timeHandler.removeCallbacks(_updateElapsedTime);

        // 다른 탭으로 이동하거나 화면이 숨겨지면 자동 복귀 예약을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);

        super.onStop();
    }

    @Override
    public void onDestroyView() {
        // 화면을 떠나면 이전 화면에서 예약한 지도 복귀 작업을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);

        if (savePetDialog != null) {
            savePetDialog.dismiss();
            savePetDialog = null;
        }

        // 제거되는 화면에 선택 창이 남지 않도록 닫고 참조를 해제
        if (_summaryDialog != null) {
            _summaryDialog.dismiss();
            _summaryDialog = null;
        }

        // 제거된 TextView를 계속 참조하지 않도록 해제
        _elapsedTimeText = null;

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

        // 원본 좌표로부터 지도 표시용 경로를 부드럽게 생성
        List<LatLng> smoothedRoute = smoothRoute(route);
        // 보간 결과를 한 번 더 다듬어 곡선처럼 부드럽게 표시
        smoothedRoute = smoothRoute(smoothedRoute);
        // 보간한 좌표를 경로선에 적용
        _routeLine.setCoords(smoothedRoute);
        // 선을 현재 지도에 표시
        _routeLine.setMap(_naverMap);
    }

    // 원본 경로는 유지하고 지도에 표시할 부드러운 경로를 새로 생성
    private List<LatLng> smoothRoute(List<LatLng> route) {
        List<LatLng> smoothed = new ArrayList<>();

        if (route == null || route.isEmpty())
            return smoothed;

        // 실제 산책 시작점은 그대로 유지
        smoothed.add(route.get(0));

        for (int i = 0; i < route.size() - 1; i++) {
            LatLng start = route.get(i);
            LatLng end = route.get(i + 1);

            // 두 좌표 사이의 25% 지점
            LatLng first = new LatLng(
                    start.latitude * 0.75 + end.latitude * 0.25,
                    start.longitude * 0.75 + end.longitude * 0.25
            );

            // 두 좌표 사이의 75% 지점
            LatLng second = new LatLng(
                    start.latitude * 0.25 + end.latitude * 0.75,
                    start.longitude * 0.25 + end.longitude * 0.75
            );

            smoothed.add(first);
            smoothed.add(second);
        }

        // 실제 산책 종료점도 그대로 유지
        if (route.size() > 1) {
            smoothed.add(route.get(route.size() - 1));
        }

        return smoothed;
    }

    // 저장 상태에 따라 선택 창과 버튼을 갱신
    private void renderSaveState(WalkRepository.SaveState state) {
        if (state == null)
            return;

        if (state == WalkRepository.SaveState.SUCCESS) {
            // 실제 저장에 성공했을 때만 창을 닫음
            if (_summaryDialog != null) {
                _summaryDialog.dismiss();
                _summaryDialog = null;
            }

            // 아직 처리할 완료 기록이 있을 때만 저장 후 목록을 다시 조회
            // 화면 재생성으로 SUCCESS를 다시 관찰해도 중복 요청하지 않도록 확인
            if (_viewModel.getCompletedRecord().getValue() != null) {
                _viewModel.loadMySavedRecords(requireContext());
            }

            // 처리한 임시 기록을 비워 같은 창이 다시 뜨지 않게 함
            _viewModel.discardCompletedRecord();
            return;
        }

        // 표시 중인 창이 없다면 화면 요소를 변경하지 않음
        if (_summaryDialog == null || !_summaryDialog.isShowing())
            return;

        boolean choosingPet = state == WalkRepository.SaveState.CHOOSE_PET;
        boolean saving = state == WalkRepository.SaveState.SAVING;
        if (choosingPet) showSavePetDialog();

        // 새 레이아웃의 버튼을 찾아 저장 중에는 두 버튼 모두 비활성화
        Button saveButton = _summaryDialog.findViewById(R.id.walk_summary_save_button);
        Button discardButton = _summaryDialog.findViewById(R.id.walk_summary_discard_button);

        saveButton.setEnabled(!saving && !choosingPet);
        discardButton.setEnabled(!saving && !choosingPet);

        if (saving) {
            _summaryDialog.setTitle("저장 중입니다");
        } else if (state == WalkRepository.SaveState.ERROR) {
            // 요약과 임시 기록은 유지하므로 다시 저장을 시도할 수 있습니다.
            _summaryDialog.setTitle("저장 실패: 다시 시도해 주세요");
        } else {
            _summaryDialog.setTitle("산책 완료");
        }
    }

    private void showSavePetDialog() {
        if (savePetDialog != null) return;
        List<WalkRepository.PetChoice> choices = _viewModel.savePetChoices();
        String[] names = new String[choices.size()];
        for (int i = 0; i < names.length; i++) names[i] = choices.get(i).name;
        savePetDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.walk_choose_pet)
                .setItems(names, (dialog, which) -> _viewModel.selectPetForSave(which))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> _viewModel.cancelPetSelection())
                .setOnCancelListener(dialog -> _viewModel.cancelPetSelection())
                .show();
        savePetDialog.setOnDismissListener(dialog -> savePetDialog = null);
    }
}
