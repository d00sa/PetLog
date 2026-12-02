package com.example.petlog.feature.walk.ui;
import com.example.petlog.BuildConfig;
import com.example.petlog.core.auth.PrivacyConsent;
import com.example.petlog.feature.pet.ui.PetViewModel;
import com.example.petlog.feature.pet.ui.PetCatalog;
import com.example.petlog.feature.walk.ui.Service.WalkTrackingService;

import android.Manifest;
import android.content.res.ColorStateList;
import android.graphics.drawable.LayerDrawable;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.widget.Toast;
import android.widget.TextView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import com.bumptech.glide.Glide;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.tabs.TabLayout;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.Set;
import android.os.Bundle;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.Observer;

import com.naver.maps.geometry.LatLngBounds;
import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.LocationTrackingMode;
import com.naver.maps.map.util.FusedLocationSource;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.overlay.PolylineOverlay;
import com.naver.maps.map.CameraUpdate;
import com.naver.maps.map.MapView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonObject;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import com.example.petlog.R;

public class WalkFragment extends Fragment {

    /****************************************************** Variable ******************************************************/
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1000;
    private static final long PAUSE_TAP_INTERVAL_MS = 400L;
    private long lastPauseToggleAt = -PAUSE_TAP_INTERVAL_MS;
    //사용자 현재 위치를 가져오는 객체
    private FusedLocationSource _locationSource;
    private AlertDialog _locationConsent;
    private Location _latestMapLocation;
    private static final long LOCATION_MAX_AGE_MS = 10_000L;
    private static final long LOCATION_LOOKUP_TIMEOUT_MS = 15_000L;
    private static final float ADDRESS_REFRESH_DISTANCE_METERS = 30f;
    private static final Executor ADDRESS_WORKER = Executors.newSingleThreadExecutor();
    private final Handler _addressHandler = new Handler(Looper.getMainLooper());
    private TextView _currentLocationText;
    private TextView _currentLocationDetail;
    private Location _lastAddressLookupLocation;
    private boolean _hasDisplayedAddress;
    private int _addressRequestId;
    private boolean _waitingForLocation;
    private WalkPlaceLayer _placeLayer;
    private final Runnable _addressTimeout = () -> finishAddressLookup(
            _addressRequestId, null, _waitingForLocation
                    ? R.string.walk_current_location_unavailable
                    : R.string.walk_current_address_unavailable);

    // Location에는 위도·경도와 실제 측정 시각이 함께 들어 있다.
    private final NaverMap.OnLocationChangeListener _mapLocationListener =
            location -> {
                _latestMapLocation = new Location(location);
                if (isRecentLocation(_latestMapLocation) && (_waitingForLocation
                        || (_lastAddressLookupLocation != null
                        && _lastAddressLookupLocation.distanceTo(_latestMapLocation)
                        >= ADDRESS_REFRESH_DISTANCE_METERS))) {
                    lookupAddress(_latestMapLocation);
                }
                if (_placeLayer != null && isRecentLocation(_latestMapLocation)) {
                    _placeLayer.onLocation(_latestMapLocation);
                }
            };
    //네이버 지도 객체
    private NaverMap _naverMap;
    private WalkLocationAvatar _locationAvatar;
    // 산책 상태를 관리하는 ViewModel을 보관.
    private WalkViewModel _viewModel;
    // 조회한 산책 기록을 목록 항목에 연결할 Adapter
    private WalkRecordAdapter _recordAdapter;
    private String recordFilterPetId;

    // 좌표들을 연결해서 지도 위에 표시할 선
    private final List<PolylineOverlay> _routeLines = new ArrayList<>();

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

    private final BroadcastReceiver _batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            View view = getView();
            if (view == null) {
                return;
            }

            ImageView batteryIcon = view.findViewById(R.id.walk_battery_icon);
            TextView batteryPercent = view.findViewById(R.id.walk_battery_percent);
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);

            // 잔량을 알 수 없으면 외곽선만 표시하고 접근성 설명도 초기화한다.
            if (scale <= 0 || level < 0 || level > scale) {
                batteryIcon.setImageLevel(0);
                batteryIcon.setContentDescription(getString(R.string.walk_battery_placeholder));
                batteryPercent.setText(R.string.walk_battery_percent_unknown);
                return;
            }

            // Drawable의 채움 범위는 0~10,000이다.
            batteryIcon.setImageLevel(Math.round(level * 10_000f / scale));
            // 채움 레이어만 변경하고, 잔량이 회복되면 XML의 원래 색으로 되돌린다.
            LayerDrawable batteryDrawable = (LayerDrawable) batteryIcon.getDrawable().mutate();
            boolean lowBattery = level * 5L <= scale;
            batteryDrawable.findDrawableByLayerId(R.id.walk_battery_fill)
                    .setTintList(lowBattery ? ColorStateList.valueOf(0xFFB3261E) : null);
            int percent = Math.round(level * 100f / scale);
            batteryPercent.setText(getString(R.string.walk_battery_percent_value, percent));
            batteryIcon.setContentDescription(getString(R.string.walk_battery_percentage, percent));
        }
    };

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

            Locale locale = Locale.getDefault();
            _elapsedTimeText.setText(hours == 0
                    ? String.format(locale, "%02d:%02d", minutes, seconds)
                    : String.format(locale, "%02d:%02d:%02d", hours, minutes, seconds));

            //1초 뒤에 이 작업을 다시 실행
            _timeHandler.postDelayed(this, 1000L);
        }
    };

    // 화면이 제거될 때 선택 창도 정리하기 위해 보관
    private com.google.android.material.bottomsheet.BottomSheetDialog _summaryDialog;
    private com.google.android.material.bottomsheet.BottomSheetDialog _walkPetSelectionDialog;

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
        Context appContext = requireContext().getApplicationContext();
        _locationAvatar = new WalkLocationAvatar(requireContext(), Glide.with(this),
                (petId, path, result) -> _viewModel.loadPetPhotoUrl(appContext, petId, path, result));

        // 화면 설정 후 관찰자를 등록하고 데이터를 조회
        setupWalkControls(view);
        setupLocationPanel(view);
        _placeLayer = new WalkPlaceLayer(view,
                () -> isRecentLocation(_latestMapLocation) ? _latestMapLocation : null);
        setupRecordList(view);
        observeWalkingState(view);
        observeCompletedRecord();
        observeSavedRecords();
        setupMap();
        reloadFilteredRecords(requireContext());
    }

    @Override
    public void onStart() {
        super.onStart();
        _locationAvatar.start();
        _placeLayer.start();
        // 탭에 들어오면 현재 잔량을 받고, 화면이 보이는 동안 변경도 반영한다.
        requireContext().registerReceiver(
                _batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        // 화면에 돌아오면 이전 자동 복귀 예약을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);

        if (_naverMap != null) {
            _naverMap.addOnLocationChangeListener(_mapLocationListener);
            // 산책 화면으로 돌아오면 확대 수준을 16으로 설정
            _naverMap.moveCamera(CameraUpdate.zoomTo(16));
            // 현재 위치를 따라가는 동작도 다시 시작
            if (canUseWalkLocation()) {
                _naverMap.setLocationTrackingMode(LocationTrackingMode.Follow);
            }
        }

        //화면이 보이면 즉시 표시, 이후 1초마다 갱신
        _timeHandler.post(_updateElapsedTime);
        View panel = requireView().findViewById(R.id.walk_location_panel);
        if (panel.getVisibility() == View.VISIBLE) {
            startAddressLookup();
        }
        if (!BuildConfig.LOCAL_PREVIEW && !PrivacyConsent.hasWalkLocationChoice(requireContext())) {
            showWalkLocationConsent();
        }
    }

    private boolean canUseWalkLocation() {
        return BuildConfig.LOCAL_PREVIEW || PrivacyConsent.allowsWalkLocation(requireContext());
    }

    private void showWalkLocationConsent() {
        if (_locationConsent != null && _locationConsent.isShowing()) return;
        Context context = requireContext();
        _locationConsent = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.walk_location_consent_title)
                .setMessage(R.string.walk_location_consent_message)
                .setPositiveButton(R.string.walk_location_consent_allow, (dialog, which) -> {
                    PrivacyConsent.setWalkLocationChoice(context, true);
                    if (_naverMap != null) {
                        _naverMap.setLocationSource(_locationSource);
                        _naverMap.getUiSettings().setLocationButtonEnabled(true);
                        _naverMap.setLocationTrackingMode(LocationTrackingMode.Follow);
                    }
                })
                .setNegativeButton(R.string.walk_location_consent_later, (dialog, which) ->
                        PrivacyConsent.setWalkLocationChoice(context, false))
                .show();
    }

    @Override
    public void onStop() {
        _locationAvatar.stop();
        _placeLayer.stop();
        cancelAddressLookup();
        if (_naverMap != null) {
            _naverMap.removeOnLocationChangeListener(_mapLocationListener);
        }
        // 탭에 돌아오면 화면에서 새로 받은 위치를 사용한다.
        _latestMapLocation = null;

        // 화면이 보이지 않으면 화면 갱신 예약 취소
        _timeHandler.removeCallbacks(_updateElapsedTime);

        // 다른 탭으로 이동하거나 화면이 숨겨지면 자동 복귀 예약을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);

        requireContext().unregisterReceiver(_batteryReceiver);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (_locationConsent != null) {
            _locationConsent.dismiss();
            _locationConsent = null;
        }
        _locationAvatar.dispose();
        _locationAvatar = null;
        _placeLayer.detach();
        _placeLayer = null;
        cancelAddressLookup();
        _currentLocationText = null;
        _currentLocationDetail = null;
        if (_walkPetSelectionDialog != null) {
            _walkPetSelectionDialog.dismiss();
            _walkPetSelectionDialog = null;
        }
        // 화면을 떠나면 이전 화면에서 예약한 지도 복귀 작업을 취소
        _mapReturnHandler.removeCallbacks(_returnToLocation);


        // 제거되는 화면에 선택 창이 남지 않도록 닫고 참조를 해제
        if (_summaryDialog != null) {
            _summaryDialog.dismiss();
            _summaryDialog = null;
        }

        // 제거된 TextView를 계속 참조하지 않도록 해제
        _elapsedTimeText = null;

        //이전 지도에 연결된 선을 분리
        removeUnusedRouteLines(_routeLines, 0);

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
                _latestMapLocation = null;
                _naverMap.setLocationTrackingMode(LocationTrackingMode.None);
            }
            if (_placeLayer != null) _placeLayer.onLocationPermissionResult();
            return;
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /******************************************************  Private ******************************************************/

    // 산책 버튼과 경과 시간 화면 요소를 연결
    private void setupLocationPanel(View view) {
        View handle = view.findViewById(R.id.walk_location_handle);
        View detail = view.findViewById(R.id.walk_location_panel);
        _currentLocationText = detail.findViewById(R.id.walk_current_location_text);
        _currentLocationDetail = detail.findViewById(R.id.walk_current_location_detail);
        int touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        handle.setOnClickListener(v -> {
            if (!canUseWalkLocation()) {
                showWalkLocationConsent();
                return;
            }
            setLocationPanelExpanded(handle, detail, detail.getVisibility() != View.VISIBLE);
        });
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startX;
            private float startY;
            private boolean moved;

            @Override
            public boolean onTouch(View target, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        moved = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        moved |= Math.abs(event.getX() - startX) > touchSlop
                                || Math.abs(event.getY() - startY) > touchSlop;
                        break;
                    case MotionEvent.ACTION_UP:
                        float dx = event.getX() - startX;
                        float dy = event.getY() - startY;
                        // 가로 움직임은 무시하고, 짧은 탭은 접근성 클릭으로 전달한다.
                        if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx)) {
                            setLocationPanelExpanded(handle, detail, dy < 0);
                        } else if (!moved && Math.abs(dx) <= touchSlop
                                && Math.abs(dy) <= touchSlop) {
                            target.performClick();
                        }
                        break;
                    default:
                        break;
                }
                return true;
            }
        });
    }

    private void setLocationPanelExpanded(View handle, View detail, boolean expanded) {
        boolean changed = (detail.getVisibility() == View.VISIBLE) != expanded;
        detail.setVisibility(expanded ? View.VISIBLE : View.GONE);
        // 막대가 있는 위치에서 바로 탭하거나 끌 수 있도록 터치 영역도 함께 옮긴다.
        handle.setTranslationY(expanded ? -12f * getResources().getDisplayMetrics().density : 0f);
        handle.setContentDescription(getString(
                expanded ? R.string.walk_location_collapse : R.string.walk_location_expand));
        if (changed) {
            if (expanded) {
                startAddressLookup();
            } else {
                cancelAddressLookup();
            }
        }
    }

    private void startAddressLookup() {
        if (!canUseWalkLocation()) return;
        cancelAddressLookup();
        _currentLocationDetail.setVisibility(View.GONE);
        Context context = requireContext();
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            _currentLocationText.setText(R.string.walk_current_location_permission_required);
            return;
        }
        if (isRecentLocation(_latestMapLocation)) {
            lookupAddress(_latestMapLocation);
            return;
        }
        _waitingForLocation = true;
        _currentLocationText.setText(R.string.walk_current_location_pending);
        _addressHandler.postDelayed(_addressTimeout, LOCATION_LOOKUP_TIMEOUT_MS);
    }

    private boolean isRecentLocation(@Nullable Location location) {
        if (location == null) {
            return false;
        }
        // 기기 날짜나 시간 변경과 무관한 기준으로 좌표의 경과 시간을 확인한다.
        long ageNanos = SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
        return ageNanos >= 0 && ageNanos <= LOCATION_MAX_AGE_MS * 1_000_000L;
    }

    private void lookupAddress(Location location) {
        _waitingForLocation = false;
        _addressHandler.removeCallbacks(_addressTimeout);
        // 조회 시작 좌표를 기준으로 삼아 응답 대기 중에도 30m를 비교한다.
        _lastAddressLookupLocation = location;
        int requestId = ++_addressRequestId;
        if (!Geocoder.isPresent()) {
            finishAddressLookup(requestId, null, R.string.walk_current_address_unavailable);
            return;
        }
        if (!_hasDisplayedAddress) {
            _currentLocationText.setText(R.string.walk_current_address_pending);
        }
        _addressHandler.postDelayed(_addressTimeout, LOCATION_LOOKUP_TIMEOUT_MS);

        Geocoder geocoder = new Geocoder(requireContext().getApplicationContext(), Locale.KOREA);
        double latitude = location.getLatitude();
        double longitude = location.getLongitude();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(latitude, longitude, 1, new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(@NonNull List<Address> addresses) {
                    postAddressResult(requestId, addresses);
                }

                @Override
                public void onError(@Nullable String errorMessage) {
                    postAddressResult(requestId, null);
                }
            });
        } else {
            ADDRESS_WORKER.execute(() -> {
                try {
                    postAddressResult(requestId, geocoder.getFromLocation(latitude, longitude, 1));
                } catch (java.io.IOException | IllegalArgumentException e) {
                    postAddressResult(requestId, null);
                }
            });
        }
    }

    private void postAddressResult(int requestId, @Nullable List<Address> addresses) {
        Address address = addresses == null || addresses.isEmpty() ? null : addresses.get(0);
        _addressHandler.post(() -> finishAddressLookup(
                requestId, address, R.string.walk_current_address_unavailable));
    }

    private void finishAddressLookup(int requestId, @Nullable Address address, int errorMessage) {
        if (requestId != _addressRequestId || _currentLocationText == null) {
            return;
        }
        // 완료된 응답도 무효화하되, 다음 이동과 비교할 좌표는 보관한다.
        _addressRequestId++;
        _waitingForLocation = false;
        _addressHandler.removeCallbacks(_addressTimeout);
        String fullAddress = address == null ? null : address.getAddressLine(0);
        if (fullAddress == null || fullAddress.trim().isEmpty()) {
            _currentLocationText.setText(errorMessage);
            _currentLocationDetail.setVisibility(View.GONE);
            _hasDisplayedAddress = false;
            return;
        }

        Set<String> regionParts = new LinkedHashSet<>();
        for (String part : new String[]{address.getAdminArea(), address.getLocality(),
                address.getSubAdminArea(), address.getSubLocality()}) {
            if (part != null && !part.trim().isEmpty()) {
                regionParts.add(part.trim());
            }
        }
        String region = String.join(" ", regionParts);
        boolean hasSeparateRegion = !region.isEmpty() && !region.equals(fullAddress.trim());
        _currentLocationText.setText(hasSeparateRegion ? region : fullAddress);
        _currentLocationDetail.setText(fullAddress);
        _currentLocationDetail.setVisibility(hasSeparateRegion ? View.VISIBLE : View.GONE);
        _hasDisplayedAddress = true;
    }

    private void cancelAddressLookup() {
        // 접기·탭 이동 이후 도착한 응답은 현재 요청 번호와 일치하지 않는다.
        _addressRequestId++;
        _waitingForLocation = false;
        _lastAddressLookupLocation = null;
        _hasDisplayedAddress = false;
        _addressHandler.removeCallbacks(_addressTimeout);
    }

    private void setupWalkControls(View view) {
        bannerPets = java.util.Collections.emptyList();
        _elapsedTimeText = view.findViewById(R.id.walk_elapsed_time_text);
        Button startButton = view.findViewById(R.id.walk_start_button);
        Button stopButton = view.findViewById(R.id.walk_stop_button);
        startButton.setOnClickListener(v -> {
            if (canUseWalkLocation()) showWalkPetSelection();
            else showWalkLocationConsent();
        });
        view.findViewById(R.id.walk_pause_button).setOnClickListener(v -> toggleWalkPause());
        stopButton.setOnClickListener(v -> stopWalk());
    }

    // 위치 권한 확인 후 산책 서비스를 시작
    private void showWalkPetSelection() {
        if (_walkPetSelectionDialog != null && _walkPetSelectionDialog.isShowing()) return;

        View selection = getLayoutInflater().inflate(R.layout.dialog_walk_pet_selection, null, false);
        LinearLayout list = selection.findViewById(R.id.walk_pet_selection_list);
        TextView status = new TextView(list.getContext());
        status.setText(R.string.walk_pet_selection_loading);
        list.addView(status);

        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        dialog.setContentView(selection);
        dialog.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        _walkPetSelectionDialog = dialog;
        dialog.setOnDismissListener(d -> _walkPetSelectionDialog = null);
        dialog.show();
        selection.findViewById(R.id.walk_pet_selection_cancel).setOnClickListener(v -> dialog.dismiss());

        Map<String, WalkRepository.PetChoice> selectedPets = new LinkedHashMap<>();
        Button startButton = selection.findViewById(R.id.walk_pet_selection_start);
        startButton.setOnClickListener(v -> {
            if (!selectedPets.isEmpty() && startWalk(selectedPets)) {
                dialog.dismiss();
            }
        });
        TextView totalText = selection.findViewById(R.id.walk_pet_selection_total);
        TextView countText = selection.findViewById(R.id.walk_pet_selection_count);
        Button selectAllButton = selection.findViewById(R.id.walk_pet_selection_all);
        countText.setText(R.string.walk_pet_selection_minimum);
        _viewModel.loadWalkPetChoices(requireContext(), pets -> {
            if (!dialog.isShowing()) return;
            bannerPets = pets;
            totalText.setText(getString(R.string.walk_pet_selection_total, pets.size()));
            if (pets.isEmpty()) {
                status.setText(R.string.walk_pet_selection_empty);
                return;
            }
            list.removeView(status);
            List<MaterialCheckBox> choices = new ArrayList<>();
            for (WalkRepository.PetChoice pet : pets) {
                View choice = getLayoutInflater().inflate(R.layout.item_walk_pet_choice, list, false);
                TextView name = choice.findViewById(R.id.walk_pet_selection_name);
                TextView breed = choice.findViewById(R.id.walk_pet_selection_breed);
                name.setText(pet.name);
                breed.setText(pet.breed);
                breed.setVisibility(pet.breed.isEmpty() ? View.GONE : View.VISIBLE);
                MaterialCheckBox checkBox = choice.findViewById(R.id.walk_pet_selection_check);
                checkBox.setContentDescription(getString(R.string.walk_pet_selection_check_description, pet.name));
                choice.setOnClickListener(v -> checkBox.toggle());
                checkBox.setOnCheckedChangeListener((button, checked) -> {
                    // 이름이 같은 반려견도 ID로 구분한다.
                    if (checked) selectedPets.put(pet.id, pet);
                    else selectedPets.remove(pet.id);
                    choice.setSelected(checked);
                    int count = selectedPets.size();
                    startButton.setEnabled(count > 0);
                    startButton.setText(count == 0 ? getString(R.string.walk_start_action)
                            : getString(R.string.walk_pet_selection_start_count, count));
                    countText.setText(count == 0 ? getString(R.string.walk_pet_selection_minimum)
                            : getString(R.string.walk_pet_selection_selected_count, count));
                    selectAllButton.setText(count == pets.size() ? R.string.walk_pet_selection_clear
                            : R.string.walk_pet_selection_all);
                });
                choices.add(checkBox);
                list.addView(choice);
            }
            selectAllButton.setEnabled(true);
            selectAllButton.setOnClickListener(v -> {
                boolean selectAll = selectedPets.size() < choices.size();
                for (MaterialCheckBox choice : choices) choice.setChecked(selectAll);
            });
        }, () -> {
            if (dialog.isShowing()) status.setText(R.string.walk_pet_selection_error);
        });
    }

    private boolean startWalk(Map<String, WalkRepository.PetChoice> selectedPets) {
        if (!canUseWalkLocation()) return false;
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
            return false;
        }

        // 실행할 Service를 지정
        Intent intent = new Intent(requireContext(), WalkTrackingService.class);
        intent.putStringArrayListExtra(WalkTrackingService.EXTRA_PET_IDS,
                new ArrayList<>(selectedPets.keySet()));
        // 선택한 반려견별 입력값을 확정해서 Service에 전달한다.
        Bundle measurements = new Bundle();
        for (WalkRepository.PetChoice pet : selectedPets.values()) {
            Integer defaultStride = PetCatalog.defaultDogStrideCm(
                    requireContext(), pet.size, pet.species, pet.breed);
            WalkPetMeasurements values = WalkPetMeasurements.resolve(
                    pet.strideCm, defaultStride, pet.weightKg);
            measurements.putBundle(pet.id, values.toBundle());
        }
        intent.putExtra(WalkTrackingService.EXTRA_PET_MEASUREMENTS, measurements);

        try {
            // Android에 Service 시작을 요청
            requireContext().startForegroundService(intent);
        } catch (SecurityException | IllegalStateException error) {
            Toast.makeText(requireContext(),
                    "Service를 시작하지 못했습니다.",
                    Toast.LENGTH_LONG).show();
            return false;
        }

        try {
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
                    "알림 권한을 요청하지 못했습니다.",
                    Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private void toggleWalkPause() {
        WalkRepository.WalkState state = _viewModel.getWalkState().getValue();
        if (state == null || state == WalkRepository.WalkState.IDLE) return;
        long now = SystemClock.elapsedRealtime();
        // 버튼 문구가 바뀌는 사이에 연속으로 눌러도 명령을 한 번만 보낸다.
        if (now - lastPauseToggleAt < PAUSE_TAP_INTERVAL_MS) return;
        lastPauseToggleAt = now;

        Context context = requireContext();
        Intent intent = new Intent(context, WalkTrackingService.class)
                .setAction(state == WalkRepository.WalkState.PAUSED
                        ? WalkTrackingService.ACTION_RESUME : WalkTrackingService.ACTION_PAUSE);
        try {
            context.startService(intent);
        } catch (SecurityException | IllegalStateException error) {
            Toast.makeText(context, R.string.walk_pause_control_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // 산책 서비스에 종료 요청
    private void stopWalk() {
        // 종료할 Service를 지정
        Intent intent = new Intent(requireContext(), WalkTrackingService.class);

        // Android에 Service 종료를 요청
        requireContext().stopService(intent);

    }

    // 현재 산책의 버튼 상태·거리·경로를 관찰
    private List<WalkRepository.PetChoice> bannerPets = java.util.Collections.emptyList();

    private void renderPetBanner(View view) {
        List<String> activeIds = _viewModel.getActivePetIds();
        WalkRepository.PetChoice displayed = null;
        if (activeIds.isEmpty() && !bannerPets.isEmpty()) {
            displayed = bannerPets.get(0);
        } else if (!activeIds.isEmpty()) {
            for (WalkRepository.PetChoice pet : bannerPets) {
                if (activeIds.get(0).equals(pet.id)) {
                    displayed = pet;
                    break;
                }
            }
        }

        TextView name = view.findViewById(R.id.walk_banner_name);
        TextView breed = view.findViewById(R.id.walk_banner_breed);
        name.setText(displayed == null ? getString(R.string.walk_together_title)
                : activeIds.size() > 1
                    ? getString(R.string.walk_banner_multiple_pets, displayed.name, activeIds.size() - 1)
                    : displayed.name);
        String breedLabel = displayed == null ? "" : displayed.breed;
        breed.setText(breedLabel);
        breed.setVisibility(breedLabel.isEmpty() ? View.GONE : View.VISIBLE);
        bindActivePetMetricsPanel(view, activeIds);
    }

    private void bindActivePetMetricsPanel(View view, List<String> activeIds) {
        WalkPetMetricsPanel panel = view.findViewById(R.id.walk_pet_metrics_panel);
        TextView name = panel.findViewById(R.id.walk_metrics_pager_pet_name);
        name.setVisibility(activeIds.isEmpty() ? View.GONE : View.VISIBLE);

        String selectedPetId = _viewModel.getMetricsPetId();
        int selectedIndex = Math.max(0, activeIds.indexOf(selectedPetId));
        panel.setPages(activeIds.size(), selectedIndex, index -> {
            String id = activeIds.get(index);
            _viewModel.selectMetricsPet(id);
            WalkRepository.PetChoice pet = findPetChoice(bannerPets, id);
            name.setText(pet == null ? getString(R.string.walk_participant_placeholder, index + 1)
                    : pet.name);
            _locationAvatar.setPetPhoto(id, pet == null ? null : pet.photoPath);
            renderActivePetMetrics(view);
        });
        if (activeIds.isEmpty()) {
            _locationAvatar.setPetPhoto(null, null);
            renderActivePetMetrics(view);
        }
    }

    private String participantLabel(List<WalkRepository.PetChoice> pets, String id, int index) {
        WalkRepository.PetChoice pet = findPetChoice(pets, id);
        return pet == null ? getString(R.string.walk_participant_placeholder, index + 1) : pet.name;
    }

    private WalkRepository.PetChoice findPetChoice(List<WalkRepository.PetChoice> pets, String id) {
        for (WalkRepository.PetChoice pet : pets) {
            if (id.equals(pet.id)) return pet;
        }
        return null;
    }

    private void renderActivePetMetrics(View view) {
        renderPetMetrics(view.findViewById(R.id.walk_step_count_text),
                view.findViewById(R.id.walk_calories_text), _viewModel.getSelectedPetEstimate());
    }

    private void renderPetMetrics(
            TextView stepsText, TextView caloriesText, @Nullable WalkPetEstimate estimate) {
        Long steps = estimate == null ? null : estimate.steps;
        stepsText.setText(steps == null ? getString(R.string.walk_metric_placeholder)
                : getString(R.string.walk_estimated_steps_value,
                        NumberFormat.getIntegerInstance().format(steps)));
        Double calories = estimate == null ? null : estimate.caloriesKcal;
        caloriesText.setText(calories == null ? getString(R.string.walk_metric_placeholder)
                : getString(R.string.walk_estimated_calories_value, calories));
    }

    private void observeWalkingState(View view) {
        Button startButton = view.findViewById(R.id.walk_start_button);
        View activeActions = view.findViewById(R.id.walk_active_actions);
        MaterialButton pauseButton = view.findViewById(R.id.walk_pause_button);
        View pausedStatus = view.findViewById(R.id.walk_paused_status);
        _viewModel.getWalkState().observe(getViewLifecycleOwner(), state -> {
            boolean active = state != WalkRepository.WalkState.IDLE;
            boolean paused = state == WalkRepository.WalkState.PAUSED;
            startButton.setVisibility(active ? View.GONE : View.VISIBLE);
            activeActions.setVisibility(active ? View.VISIBLE : View.GONE);
            pausedStatus.setVisibility(paused ? View.VISIBLE : View.GONE);
            pauseButton.setText(paused ? R.string.walk_resume_action : R.string.walk_pause_action);
            pauseButton.setIconResource(paused ? R.drawable.ic_walk_resume : R.drawable.ic_walk_pause);
            renderPetBanner(view);
        });

        // 산책 화면에서 이동 거리를 표시할 TextView를 찾음
        TextView distanceText = view.findViewById(R.id.walk_distance_text);

        // 누적 이동 거리가 바뀔 때마다 화면을 갱신
        _viewModel.getDistanceMeters().observe(getViewLifecycleOwner(), distance -> {
            if (distance == null)
                return;

            // Repository는 미터 단위이므로 화면 표시용으로 km로 변환
            double kilometers = distance / 1000.0;

            // 소수점 두 자리까지 표시, 예: 1.25 km
            String label = String.format(
                    Locale.getDefault(),
                    "%.2f km",
                    kilometers
            );
            android.text.SpannableString styledLabel = new android.text.SpannableString(label);
            styledLabel.setSpan(new android.text.style.RelativeSizeSpan(14f / 30f),
                    label.length() - 2, label.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            distanceText.setText(styledLabel);
            renderActivePetMetrics(view);
        });

        // 좌표 목록이 변경되면 실행
        _viewModel.getRoute().observe(getViewLifecycleOwner(), route -> {
            //경로선 다시 그리기
            drawRoute(route);
        });
    }

    // 완료된 산책의 저장 여부 선택 창을 표시
    private void showSummaryDialog(WalkRecord record) {
        if (record == null)
            return;

        // 이미 선택 창이 열려 있다면 중복으로 띄우지 않는다
        if (_summaryDialog != null && _summaryDialog.isShowing())
            return;

        // 저장창 XML을 실제 화면 객체로 생성
        View summaryView = getLayoutInflater().inflate(R.layout.dialog_walk_summary, null, false);
        TextView distanceText = summaryView.findViewById(R.id.walk_summary_distance_text);
        distanceText.setText(getString(R.string.walk_summary_distance_value, record.getDistanceMeters() / 1000.0));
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
        _summaryDialog = new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        _summaryDialog.setContentView(summaryView);
        _summaryDialog.setCancelable(false);
        _summaryDialog.getBehavior().setDraggable(false);
        _summaryDialog.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        _summaryDialog.show();

        bindSummaryPets(_summaryDialog, summaryView, record);
        bindSummaryMap(_summaryDialog, summaryView.findViewById(R.id.walk_summary_map_container),
                record.getRoute());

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
        summaryView.findViewById(R.id.walk_summary_close_button).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setMessage(R.string.walk_summary_confirm_discard)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.walk_summary_discard, (dialog, which) -> discardButton.performClick())
                        .show());

        // 화면을 다시 만든 경우에도 현재 저장 상태를 반영
        renderSaveState(_viewModel.getSaveState().getValue());
    }

    // 산책 완료 기록과 저장 상태를 관찰
    private void observeCompletedRecord() {
        _viewModel.getCompletedRecord().observe(
                getViewLifecycleOwner(), this::showSummaryDialog);
        _viewModel.getSaveState().observe(
                getViewLifecycleOwner(), this::renderSaveState);
    }

    // 선택한 기록의 시작·종료 시각을 표시
    private void bindRecordTimes(View recordView, JsonObject record) {
        // 요약창에서 시작·종료 시각을 표시할 TextView
        TextView timesText = recordView.findViewById(R.id.walk_record_times_text);

        // 재사용할 날짜·시간 표시 형식
        DateFormat timeFormat = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.MEDIUM
        );

        String startedText = "정보 없음";
        String endedText = "정보 없음";

        try {
            // 시작 시각을 기기 시간대로 표시
            if (record.has("started_at") &&
               !record.get("started_at").isJsonNull()) {
                Date startedDate = Date.from(
                        OffsetDateTime.parse(
                                record.get("started_at").getAsString()
                        ).toInstant()
                );

                startedText = timeFormat.format(startedDate);
                TextView heading = recordView.findViewById(R.id.walk_record_heading);
                heading.setText(new java.text.SimpleDateFormat(
                        getString(R.string.walk_record_heading_pattern), Locale.getDefault()).format(startedDate));
            }
        } catch (DateTimeParseException
                 | IllegalStateException | UnsupportedOperationException error) {
            // 잘못된 시작 시각은 '정보 없음'으로 표시
        }

        try {
            // 종료 시각도 별도로 변환하여 표시
            if (record.has("ended_at") &&
               !record.get("ended_at").isJsonNull()) {
                Date endedDate = Date.from(
                        OffsetDateTime.parse(
                                record.get("ended_at").getAsString()
                        ).toInstant()
                );

                endedText = timeFormat.format(endedDate);
            }
        } catch (DateTimeParseException
                 | IllegalStateException | UnsupportedOperationException error) {
            // 잘못된 종료 시각은 '정보 없음'으로 표시
        }

        timesText.setText("시작: " + startedText + "\n종료: " + endedText);
    }

    // 실측 경과 시간을 우선 사용하고 기존 기록은 시각 차이로 표시
    private void bindRecordDuration(View recordView, JsonObject record) {
        // 요약창에서 산책 시간을 표시할 TextView
        TextView durationText = recordView.findViewById(R.id.walk_record_duration_text);

        durationText.setText("정보 없음");

        try {
            long elapsedMillis;

            if (record.has("elapsed_ms")
                    && !record.get("elapsed_ms").isJsonNull()) {

                // 실제 측정해 저장한 경과 시간을 우선 사용
                elapsedMillis = record.get("elapsed_ms").getAsLong();

            } else {
                // 이전 기록은 시작·종료 시각이 모두 있을 때만 계산
                if (!record.has("started_at")
                        || record.get("started_at").isJsonNull()
                        || !record.has("ended_at")
                        || record.get("ended_at").isJsonNull()) {

                    elapsedMillis = -1L;
                } else {
                    Instant start = OffsetDateTime.parse(
                            record.get("started_at").getAsString()
                    ).toInstant();

                    Instant end = OffsetDateTime.parse(
                            record.get("ended_at").getAsString()
                    ).toInstant();

                    elapsedMillis = end.toEpochMilli() - start.toEpochMilli();
                }
            }

            // 유효한 경과 시간만 시:분:초 형식으로 표시
            if (elapsedMillis >= 0) {
                long totalSeconds = elapsedMillis / 1000L;

                durationText.setText(String.format(
                        Locale.getDefault(),
                        "%02d:%02d:%02d",
                        totalSeconds / 3600,
                        (totalSeconds % 3600) / 60,
                        totalSeconds % 60
                ));
            }

        } catch (DateTimeParseException
                 | NumberFormatException | IllegalStateException
                 | UnsupportedOperationException error) {
            // 잘못된 시간 데이터는 초기값인 '정보 없음'을 유지
        }
    }

    // 선택한 기록의 이동 거리를 km 단위로 표시
    private void bindRecordDistance(View recordView, JsonObject record) {
        // 요약창에서 이동 거리를 표시할 TextView
        TextView disText = recordView.findViewById(
                R.id.walk_record_distance_text
        );

        // 거리가 저장되지 않은 기존 기록의 기본 표시
        disText.setText("정보 없음");

        // DB의 거리 값이 숫자인지 확인
        if (record.has("distance_m")
                && record.get("distance_m").isJsonPrimitive()
                && record.getAsJsonPrimitive("distance_m").isNumber()) {

            double meters = record.get("distance_m").getAsDouble();

            // 유효한 0 이상의 거리만 표시
            if (!Double.isNaN(meters)
                    && !Double.isInfinite(meters)
                    && meters >= 0.0) {

                disText.setText(getString(R.string.walk_summary_distance_value, meters / 1000.0));
            }
        }
    }

    // 선택한 기록을 조회하고 요약창을 준비
    private void showRecordDialog(JsonObject record) {
        // 선택한 산책 기록의 ID가 있는지 확인
        if (!record.has("id") ||
            !record.get("id").isJsonPrimitive()) {
            return;
        }

        String recordId = record.get("id").getAsString();

        _viewModel.loadWalkDetails(requireContext(), recordId);

        // 지도 영역이 포함된 기록 요약창 XML을 실제 View로 생성
        View recordView = getLayoutInflater().inflate(
                R.layout.dialog_walk_record,
                null,
                false
        );

        bindRecordTimes(recordView, record);
        bindRecordDuration(recordView, record);
        bindRecordDistance(recordView, record);
        showRecordMapDialog(recordView, recordId, recordFilterPetId);
    }

    // 기록용 지도에 화면 생명주기를 전달
    private DefaultLifecycleObserver createRecordMapLifecycleObserver(MapView recordMapView, boolean[] mapDestroyed) {
        return new DefaultLifecycleObserver() {

            @Override
            public void onStart(@NonNull LifecycleOwner owner) {
                // 화면이 시작되면 지도도 시작
                recordMapView.onStart();
            }

            @Override
            public void onResume(@NonNull LifecycleOwner owner) {
                // 화면이 사용자와 상호작용 가능한 상태면 지도도 재개
                recordMapView.onResume();
            }

            @Override
            public void onPause(@NonNull LifecycleOwner owner) {
                // 화면이 일시정지되면 지도도 일시정지
                recordMapView.onPause();
            }

            @Override
            public void onStop(@NonNull LifecycleOwner owner) {
                // 화면이 보이지 않으면 지도 동작도 중지
                recordMapView.onStop();
            }

            @Override
            public void onDestroy(@NonNull LifecycleOwner owner) {
                // 창 닫기에서 이미 해제했다면 다시 해제하지 않음
                if (!mapDestroyed[0]) {
                    mapDestroyed[0] = true;
                    recordMapView.onDestroy();
                }
            }
        };
    }

    private void bindLocalRecordMap(String recordId, View recordView, MapView mapView,
                                    boolean[] mapDestroyed) {
        TextView status = recordView.findViewById(R.id.walk_record_route_status);
        _viewModel.loadLocalWalkRoute(requireContext(), recordId, route -> {
            if (mapDestroyed[0]) return;
            if (route == null || route.segments().isEmpty()) {
                status.setText(route == null ? R.string.walk_record_route_unreadable
                        : R.string.walk_record_route_missing);
                return;
            }

            mapView.setVisibility(View.VISIBLE);
            mapView.getMapAsync(map -> {
                if (mapDestroyed[0]) return;
                map.setLocationTrackingMode(LocationTrackingMode.None);
                map.getUiSettings().setLocationButtonEnabled(false);
                drawRecordRoute(map, route, new ArrayList<>());
                status.setVisibility(View.GONE);
            });
        });
    }

    private Observer<JsonObject> observeRecordDetails(String recordId, String petId, View recordView) {
        Observer<JsonObject> detailsObserver = result -> {
            if (result == null || !recordId.equals(result.get("id").getAsString())) return;
            bindRecordPets(recordView, _viewModel.getRecordPets(result, petId));
        };
        _viewModel.getSelectedRecordDetails().observe(getViewLifecycleOwner(), detailsObserver);
        return detailsObserver;
    }

    private void bindRecordPets(View recordView, List<WalkRepository.RecordPet> pets) {
        TextView status = recordView.findViewById(R.id.walk_record_pets_status);
        TextView count = recordView.findViewById(R.id.walk_record_pets_count);
        TextView companions = recordView.findViewById(R.id.walk_record_companions);
        List<String> names = new ArrayList<>();
        for (WalkRepository.RecordPet pet : pets) {
            names.add(pet.name);
        }
        bindPetMetricTabs(recordView, names, index -> pets.get(index).estimate);
        boolean hasNames = !names.isEmpty();
        status.setText(R.string.walk_record_pets_unavailable);
        status.setVisibility(hasNames ? View.GONE : View.VISIBLE);
        count.setText(hasNames ? getString(R.string.walk_summary_pet_activity_count, names.size()) : "");
        companions.setText(hasNames
                ? getString(R.string.walk_record_companions, android.text.TextUtils.join(" · ", names))
                : "");
        companions.setVisibility(hasNames ? View.VISIBLE : View.GONE);
    }

    private void bindSummaryPets(android.app.Dialog dialog, View summaryView, WalkRecord record) {
        TextView heading = summaryView.findViewById(R.id.walk_summary_heading);
        TextView petsText = summaryView.findViewById(R.id.walk_summary_pets_text);
        List<String> petIds = record.getPetIds();
        petsText.setText(getString(R.string.walk_summary_pet_activity_count, petIds.size()));
        List<String> names = new ArrayList<>();
        for (int i = 0; i < petIds.size(); i++) {
            names.add(participantLabel(bannerPets, petIds.get(i), i));
        }
        bindPetMetricTabs(summaryView, names, index -> record.getPetEstimates().get(petIds.get(index)));
        TabLayout tabs = summaryView.findViewById(R.id.walk_summary_pet_tabs);
        _viewModel.loadWalkPetChoices(requireContext(), pets -> {
            if (!dialog.isShowing() || getView() == null) return;
            for (int i = 0; i < petIds.size(); i++) {
                names.set(i, participantLabel(pets, petIds.get(i), i));
                tabs.getTabAt(i).setText(names.get(i));
            }
            if (!petIds.isEmpty()) {
                String firstName = names.get(0);
                String headingName = petIds.size() == 1 ? firstName
                        : getString(R.string.walk_banner_multiple_pets, firstName, petIds.size() - 1);
                heading.setText(getString(R.string.walk_summary_pet_heading, headingName));
            }
        }, () -> {
            // 이름 조회에 실패해도 참여 수를 표시하고 저장할 수 있다.
        });
    }

    private void bindPetMetricTabs(View dialogView, List<String> names,
                                   IntFunction<WalkPetEstimate> estimateAt) {
        TabLayout tabs = dialogView.findViewById(R.id.walk_summary_pet_tabs);
        TextView steps = dialogView.findViewById(R.id.walk_summary_pet_steps);
        TextView calories = dialogView.findViewById(R.id.walk_summary_pet_calories);
        tabs.clearOnTabSelectedListeners();
        tabs.removeAllTabs();
        tabs.setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
        renderPetMetrics(steps, calories, null);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                renderPetMetrics(steps, calories, estimateAt.apply(tab.getPosition()));
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });
        for (String name : names) {
            tabs.addTab(tabs.newTab().setText(name));
        }
    }

    private void bindSummaryMap(android.app.Dialog dialog, FrameLayout container, WalkRoute route) {
        if (route.segments().isEmpty()) return;
        MapView mapView = new MapView(requireContext());
        mapView.onCreate(null);
        container.addView(mapView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        container.setVisibility(View.VISIBLE);

        Lifecycle lifecycle = getViewLifecycleOwner().getLifecycle();
        boolean[] destroyed = {false};
        DefaultLifecycleObserver observer = createRecordMapLifecycleObserver(mapView, destroyed);
        lifecycle.addObserver(observer);
        dialog.setOnDismissListener(d -> releaseDialogMap(mapView, container, lifecycle, observer, destroyed));
        mapView.getMapAsync(map -> {
            if (destroyed[0] || !dialog.isShowing()) return;
            map.setLocationTrackingMode(LocationTrackingMode.None);
            map.getUiSettings().setLocationButtonEnabled(false);
            drawRecordRoute(map, route, new ArrayList<>());
        });
    }

    private void releaseRecordMap(
            MapView recordMapView,
            FrameLayout mapContainer,
            Lifecycle mapLifecycle,
            DefaultLifecycleObserver mapLifecycleObserver,
            Observer<JsonObject> detailsObserver,
            boolean[] mapDestroyed) {
        _viewModel.getSelectedRecordDetails().removeObserver(detailsObserver);
        releaseDialogMap(recordMapView, mapContainer, mapLifecycle, mapLifecycleObserver, mapDestroyed);
    }

    private void releaseDialogMap(MapView recordMapView, FrameLayout mapContainer,
                                  Lifecycle mapLifecycle, DefaultLifecycleObserver mapLifecycleObserver,
                                  boolean[] mapDestroyed) {
        // 해제한 지도에 이후 생명주기 이벤트가 전달되지 않도록 제거
        mapLifecycle.removeObserver(mapLifecycleObserver);

        if (!mapDestroyed[0]) {
            // 화면 상태에 따라 아직 필요한 종료 단계만 전달
            if (mapLifecycle.getCurrentState().isAtLeast(
                    Lifecycle.State.RESUMED)) {
                recordMapView.onPause();
            }

            if (mapLifecycle.getCurrentState().isAtLeast(
                    Lifecycle.State.STARTED)) {
                recordMapView.onStop();
            }

            mapDestroyed[0] = true;
            recordMapView.onDestroy();
        }

        // 컨테이너에서도 지도 View를 제거
        mapContainer.removeView(recordMapView);
    }

    // 기록용 지도를 생성하고 요약창 및 닫기 동작을 연결
    private void showRecordMapDialog(View recordView, String recordId, String petId) {
        // 요약창 XML에서 지도가 들어갈 영역
        FrameLayout mapContainer = recordView.findViewById(R.id.walk_record_map_container);

        // 기록 요약창에서 사용할 네이버 지도 View 생성
        MapView recordMapView = new MapView(requireContext());
        // 지도 내부 자원을 초기화
        // 매번 새로 만드는 지도이므로 복원할 상태 없이 null 전달
        recordMapView.onCreate(null);
        recordMapView.setVisibility(View.INVISIBLE);

        // 창이 닫힌 뒤에도 같은 생명주기 객체로 관찰자를 해제하도록 보관
        Lifecycle mapLifecycle = getViewLifecycleOwner().getLifecycle();

        // 콜백 사이에서 지도 해제 여부를 공유
        final boolean[] mapDestroyed = {false};

        // Fragment 화면의 생명주기를 기록용 지도에 전달
        DefaultLifecycleObserver mapLifecycleObserver =
                createRecordMapLifecycleObserver(recordMapView, mapDestroyed);

        // 현재 Fragment의 View 생명주기에 관찰자 등록
        mapLifecycle.addObserver(mapLifecycleObserver);

        // 지도 영역을 가득 채우도록 추가
        mapContainer.addView(
                recordMapView,
                0,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                )
        );

        Observer<JsonObject> detailsObserver = observeRecordDetails(recordId, petId, recordView);
        bindLocalRecordMap(recordId, recordView, recordMapView, mapDestroyed);

        com.google.android.material.bottomsheet.BottomSheetDialog recordDialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        recordDialog.setContentView(recordView);
        recordDialog.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);

        // XML에 만든 닫기 버튼으로 창을 닫음
        // 기존 setOnDismissListener가 지도 정리도 처리
        Button closeButton = recordView.findViewById(R.id.walk_record_close_button);
        closeButton.setOnClickListener(v -> recordDialog.dismiss());
        recordView.findViewById(R.id.walk_record_close_icon)
                .setOnClickListener(v -> recordDialog.dismiss());

        Button deleteButton = recordView.findViewById(R.id.walk_record_delete_button);
        deleteButton.setOnClickListener(v -> showDeleteConfirmation(recordId, recordDialog));

        // 닫기 버튼·뒤로 가기·바깥 터치 등으로 창이 닫히면 실행
        recordDialog.setOnDismissListener(dialog -> releaseRecordMap(
                recordMapView, mapContainer, mapLifecycle,
                mapLifecycleObserver, detailsObserver, mapDestroyed));
        recordDialog.show();
    }

    private void showDeleteConfirmation(String recordId, android.app.Dialog recordDialog) {
        View confirmView = getLayoutInflater().inflate(
                R.layout.dialog_walk_record_delete, null, false);
        AlertDialog confirmDialog = new MaterialAlertDialogBuilder(requireContext())
                .setBackground(AppCompatResources.getDrawable(
                        requireContext(), R.drawable.bg_walk_summary))
                .setView(confirmView)
                .show();

        // 취소하면 확인창만 닫고 기록 요약창으로 돌아간다.
        Button cancelButton = confirmView.findViewById(R.id.walk_delete_cancel_button);
        cancelButton.setOnClickListener(v -> confirmDialog.dismiss());

        Button confirmButton = confirmView.findViewById(R.id.walk_delete_confirm_button);
        confirmButton.setOnClickListener(v -> {
            if (!confirmButton.isEnabled()) {
                return;
            }
            Context appContext = requireContext().getApplicationContext();

            // 요청 중 창을 다시 열어 같은 기록을 중복 삭제하지 않도록 막는다.
            confirmButton.setEnabled(false);
            cancelButton.setEnabled(false);
            confirmDialog.setCancelable(false);
            confirmDialog.setCanceledOnTouchOutside(false);

            _viewModel.deleteWalkRecord(appContext, recordId, () -> {
                confirmDialog.dismiss();
                recordDialog.dismiss();
                if (getView() != null) reloadFilteredRecords(appContext);
            }, () -> {
                // 실패 시 확인창을 유지하고 재시도와 취소를 허용한다.
                confirmButton.setEnabled(true);
                cancelButton.setEnabled(true);
                confirmDialog.setCancelable(true);
                confirmDialog.setCanceledOnTouchOutside(true);
            });
        });
    }

    // 기록 목록과 기록 선택 동작을 연결
    private void setupRecordList(View view) {
        RecyclerView recordsList = view.findViewById(R.id.walk_records_list);
        View filters = view.findViewById(R.id.walk_records_filters);
        View listLoading = view.findViewById(R.id.walk_records_loading);
        ChipGroup filterGroup = view.findViewById(R.id.walk_records_filter_group);
        Chip allChip = addPetChip(filterGroup, getString(R.string.walk_records_filter_all), null);
        filterGroup.check(allChip.getId());
        recordFilterPetId = null;
        filterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            View chip = group.findViewById(checkedIds.get(0));
            recordFilterPetId = (String) chip.getTag();
            reloadFilteredRecords(requireContext());
        });

        refreshRecordPetChoices(view, filterGroup, allChip);
        new ViewModelProvider(requireActivity()).get(PetViewModel.class)
                .deletedPetId().observe(getViewLifecycleOwner(), id -> {
                    if (id.equals(recordFilterPetId)) filterGroup.check(allChip.getId());
                    else reloadFilteredRecords(requireContext());
                    refreshRecordPetChoices(view, filterGroup, allChip);
                });

        Button toggleButton = view.findViewById(R.id.walk_records_toggle);
        toggleButton.setOnClickListener(v -> {
            boolean expand = recordsList.getVisibility() != View.VISIBLE;
            recordsList.setVisibility(expand ? View.VISIBLE : View.GONE);
            filters.setVisibility(expand ? View.VISIBLE : View.GONE);
            updateRecordListStatus((TextView) listLoading, expand);
            toggleButton.setText(expand ? "−" : "+");
            // TalkBack에는 버튼을 눌렀을 때 실행할 동작을 안내한다.
            toggleButton.setContentDescription(getString(
                    expand ? R.string.walk_records_collapse : R.string.walk_records_expand));
        });
        _recordAdapter = new WalkRecordAdapter();
        _recordAdapter.setOnRecordClickListener(this::showRecordDialog);
        recordsList.setAdapter(_recordAdapter);
    }

    private void refreshRecordPetChoices(View view, ChipGroup filters, Chip allChip) {
        _viewModel.loadWalkPetChoices(requireContext(), pets -> {
            if (getView() != view) return;
            bannerPets = pets;
            renderPetBanner(view);
            String selectedPet = recordFilterPetId;
            int checked = allChip.getId();
            filters.removeViews(1, filters.getChildCount() - 1);
            for (WalkRepository.PetChoice pet : pets) {
                Chip choice = addPetChip(filters, pet.name, pet.id);
                if (pet.id.equals(selectedPet)) checked = choice.getId();
            }
            filters.check(checked);
        }, () -> {
            // The existing filters remain available when a refresh fails.
        });
    }

    private void reloadFilteredRecords(Context context) {
        if (recordFilterPetId == null) {
            _viewModel.loadMySavedRecords(context);
        } else {
            _viewModel.loadSavedRecords(context, recordFilterPetId);
        }
    }

    private Chip addPetChip(ChipGroup group, String label, String petId) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_walk_record_filter, group, false);
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setEnsureMinTouchTargetSize(true);
        // 이름이 같아도 다음 조회 단계에서 선택한 반려견을 ID로 구분한다.
        chip.setTag(petId);
        group.addView(chip);
        return chip;
    }

    private void updateRecordListStatus(TextView status, boolean expanded) {
        List<JsonObject> records = _viewModel.getSavedRecords().getValue();
        String error = _viewModel.getRecordsError().getValue();
        if (!expanded || (error == null && records != null && !records.isEmpty())) {
            status.setVisibility(View.GONE);
            return;
        }
        status.setText(error != null ? error : getString(records == null
                ? R.string.walk_records_loading : R.string.walk_record_list_empty));
        status.setVisibility(View.VISIBLE);
    }

    // 저장된 기록 목록과 경로 조회 로그·오류 안내를 관찰
    private void observeSavedRecords() {
        View root = requireView();
        TextView listLoading = root.findViewById(R.id.walk_records_loading);
        TextView countBadge = root.findViewById(R.id.walk_records_count);
        View filters = root.findViewById(R.id.walk_records_filters);
        // DB에서 조회한 기록 목록이 변경되면 실행
        _viewModel.getSavedRecords().observe(getViewLifecycleOwner(), records -> {
            countBadge.setVisibility(records == null ? View.GONE : View.VISIBLE);
            if (records != null) {
                countBadge.setText(getString(R.string.walk_record_list_count, records.size()));
            }
            updateRecordListStatus(listLoading, filters.getVisibility() == View.VISIBLE);
            // 아직 결과가 없거나 새 조회를 시작한 상태
            if (records == null) {
                _recordAdapter.setRecords(java.util.Collections.emptyList());
                return;
            }

            // 조회한 기록 목록을 Adapter에 전달
            _recordAdapter.setRecords(records);

            // 조회 결과 전달 여부를 개수로 확인
            Log.d("WalkLoad",
                    "Fragment가 받은 산책 기록 수: " + records.size());
        });

        // 조회 실패 메시지를 전달받으면 사용자에게 안내
        _viewModel.getRecordsError().observe(getViewLifecycleOwner(), message -> {
            updateRecordListStatus(listLoading, filters.getVisibility() == View.VISIBLE);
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
    }

    // 메인 지도와 현재 위치 추적·자동 복귀를 설정
    private void setupMap() {
        //자식인 지도 fragment 가져오기
        MapFragment mapFragment = (MapFragment) getChildFragmentManager().findFragmentById(R.id.walk_map_fragment);

        if (mapFragment != null) {
            Lifecycle viewLifecycle = getViewLifecycleOwner().getLifecycle();
            //비동기로 가져오도록 설정
            mapFragment.getMapAsync(map -> {
                //기다리는 동안 산책 화면이 제거됐는지 확인
                if (viewLifecycle.getCurrentState() == Lifecycle.State.DESTROYED)
                    return;
                //네이버 지도 객체 할당
                _naverMap = map;
                _placeLayer.attach(map);
                // 화면이 시작된 뒤 지도가 준비된 경우에도 위치 수신을 연결한다.
                if (viewLifecycle.getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                    map.addOnLocationChangeListener(_mapLocationListener);
                }
                // 산책 탭 진입 시 주변 거리가 잘 보이도록 초기 확대 수준 설정
                map.moveCamera(CameraUpdate.zoomTo(16));
                // 앱 동의를 확인한 뒤에만 지도 SDK가 위치 권한을 요청하고 기기 위치를 받습니다.
                boolean locationAllowed = canUseWalkLocation();
                map.getUiSettings().setLocationButtonEnabled(locationAllowed);
                if (locationAllowed) {
                    map.setLocationSource(_locationSource);
                    map.setLocationTrackingMode(LocationTrackingMode.Follow);
                }
                _locationAvatar.attach(map.getLocationOverlay());

                // 사용자가 지도를 움직이는 동안에는 이전 자동 복귀 예약을 취소
                map.addOnCameraChangeListener((reason, animated) -> {
                    if (reason == CameraUpdate.REASON_GESTURE) {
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

                //지도 준비 전에 받은 좌표나, 화면 재진입 전 수집된 좌표도 표시
                drawRoute(_viewModel.getRoute().getValue());
            });
        }
    }

    private void drawRoute(WalkRoute route) {
        if (_naverMap == null || route == null) return;
        drawRouteLines(_naverMap, route, _routeLines, 10);
    }

    private void drawRouteLines(NaverMap map, WalkRoute route,
                                List<PolylineOverlay> lines, int width) {
        int used = 0;
        for (List<LatLng> segment : route.segments()) {
            if (segment.size() < 2) continue;

            if (used == lines.size()) {
                PolylineOverlay line = new PolylineOverlay();
                line.setWidth(width);
                lines.add(line);
            }
            // 구간마다 보간하고 별도 선을 사용해 일시정지 중 이동을 잇지 않는다.
            PolylineOverlay line = lines.get(used++);
            line.setCoords(smoothRoute(smoothRoute(segment)));
            line.setMap(map);
        }
        removeUnusedRouteLines(lines, used);
    }

    private void removeUnusedRouteLines(List<PolylineOverlay> lines, int used) {
        while (lines.size() > used) {
            lines.remove(lines.size() - 1).setMap(null);
        }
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

    private void drawRecordRoute(NaverMap map, WalkRoute route, List<PolylineOverlay> lines) {
        drawRouteLines(map, route, lines, 6);

        // 카메라는 선을 그릴 수 없는 한 점짜리 구간도 포함해 전체 기록을 보여준다.
        List<LatLng> points = new ArrayList<>();
        for (List<LatLng> segment : route.segments()) {
            points.addAll(segment);
        }
        if (points.isEmpty()) return;
        if (points.size() == 1) {
            map.moveCamera(CameraUpdate.scrollAndZoomTo(points.get(0), 16));
            return;
        }

        LatLngBounds bounds = LatLngBounds.from(
                points.toArray(new LatLng[0])
        );

        // 경로가 지도 가장자리에 붙지 않도록 24dp를 픽셀로 변환
        int padding = Math.round(
                24 * getResources().getDisplayMetrics().density
        );

        // 전체 경로와 여백이 들어오도록 중심 위치와 확대 수준을 자동 조정
        map.moveCamera(CameraUpdate.fitBounds(bounds, padding));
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
                reloadFilteredRecords(requireContext());
            }

            // 처리한 임시 기록을 비워 같은 창이 다시 뜨지 않게 함
            _viewModel.discardCompletedRecord();
            return;
        }

        // 표시 중인 창이 없다면 화면 요소를 변경하지 않음
        if (_summaryDialog == null || !_summaryDialog.isShowing())
            return;

        boolean saving = state == WalkRepository.SaveState.SAVING;

        // 새 레이아웃의 버튼을 찾아 저장 중에는 두 버튼 모두 비활성화
        Button saveButton = _summaryDialog.findViewById(R.id.walk_summary_save_button);
        Button discardButton = _summaryDialog.findViewById(R.id.walk_summary_discard_button);

        saveButton.setEnabled(!saving);
        discardButton.setEnabled(!saving);

        _summaryDialog.findViewById(R.id.walk_summary_close_button).setEnabled(!saving);
        TextView status = _summaryDialog.findViewById(R.id.walk_summary_status);
        boolean failed = state == WalkRepository.SaveState.ERROR;
        status.setVisibility(saving || failed ? View.VISIBLE : View.GONE);
        status.setText(saving ? R.string.walk_summary_saving : R.string.walk_summary_save_failed);
    }
}
