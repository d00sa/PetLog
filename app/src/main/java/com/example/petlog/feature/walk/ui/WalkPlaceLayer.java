package com.example.petlog.feature.walk.ui;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.ViewCompat;

import com.example.petlog.R;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.overlay.Marker;
import com.naver.maps.map.overlay.OverlayImage;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

final class WalkPlaceLayer {
    private static final long LOCATION_WAIT_MS = 15_000L;

    private final TextView status;
    private final View settings;
    private final Supplier<Location> latestLocation;
    private final List<Marker> markers = new ArrayList<>();
    private final Map<WalkPlaceCatalog.Type, OverlayImage> icons = new EnumMap<>(WalkPlaceCatalog.Type.class);
    private final Runnable locationTimeout = () -> showStatus(R.string.walk_current_location_unavailable);

    private NaverMap map;
    private boolean started;
    private WalkPlaceCatalog.Filter filter;
    private Location lastSearchLocation;
    private int requestId;
    private WalkPlaceDetails details;
    private PopupWindow filterPopup;

    WalkPlaceLayer(View view, Supplier<Location> latestLocation) {
        this.latestLocation = latestLocation;
        status = view.findViewById(R.id.walk_place_status);
        settings = view.findViewById(R.id.walk_place_settings);
        settings.setOnClickListener(anchor -> showFilterPopup());
    }

    private void showFilterPopup() {
        if (filterPopup != null) return;
        Context context = settings.getContext();
        LinearLayout menu = (LinearLayout) LayoutInflater.from(context).inflate(
                R.layout.popup_walk_place_filters, (ViewGroup) settings.getParent(), false);
        ViewCompat.setAccessibilityHeading(menu.findViewById(R.id.walk_place_menu_heading), true);
        ScrollView scroll = menu.findViewById(R.id.walk_place_menu_scroll);
        LinearLayout options = menu.findViewById(R.id.walk_place_menu_options);
        addFilterOption(options, R.string.walk_place_filter_off, null);
        addFilterOption(options, R.string.walk_place_filter_hospital, WalkPlaceCatalog.Filter.HOSPITAL);
        addFilterOption(options, R.string.walk_place_filter_store, WalkPlaceCatalog.Filter.STORE);
        addFilterOption(options, R.string.walk_place_filter_facility, WalkPlaceCatalog.Filter.FACILITY);
        addFilterOption(options, R.string.walk_place_filter_pharmacy, WalkPlaceCatalog.Filter.PHARMACY);
        addFilterOption(options, R.string.walk_place_filter_grooming, WalkPlaceCatalog.Filter.GROOMING);
        addFilterOption(options, R.string.walk_place_filter_cafe, WalkPlaceCatalog.Filter.CAFE);
        addFilterOption(options, R.string.walk_place_filter_lodging, WalkPlaceCatalog.Filter.LODGING);

        PopupWindow popup = new PopupWindow(menu, menu.getMinimumWidth(),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(AppCompatResources.getDrawable(context, R.drawable.bg_walk_secondary));
        popup.setElevation(settings.getElevation());
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> filterPopup = null);
        filterPopup = popup;
        popup.showAsDropDown(settings, 0, 0, Gravity.END);
        if (filter != null) {
            View selected = options.findViewWithTag(filter);
            if (selected != null) {
                scroll.post(() -> scroll.scrollTo(0, Math.max(0, selected.getBottom() - scroll.getHeight())));
            }
        }
    }

    private void addFilterOption(LinearLayout menu, @StringRes int label,
                                 @Nullable WalkPlaceCatalog.Filter option) {
        CheckedTextView row = (CheckedTextView) LayoutInflater.from(menu.getContext())
                .inflate(R.layout.item_walk_place_filter, menu, false);
        row.setText(label);
        row.setTag(option);
        row.setChecked(filter == option);
        if (row.isChecked()) {
            row.setCheckMarkDrawable(R.drawable.ic_walk_place_check);
            ColorStateList highlight = AppCompatResources.getColorStateList(
                    menu.getContext(), R.color.walk_record_filter_background);
            row.setBackgroundColor(highlight.getColorForState(row.getDrawableState(), highlight.getDefaultColor()));
        }
        row.setOnClickListener(view -> {
            if (filterPopup != null) filterPopup.dismiss();
            if (filter == option) return;
            filter = option;
            settings.setSelected(filter != null);
            resetSearch();
            updateSelection();
        });
        menu.addView(row);
    }

    void attach(NaverMap map) {
        this.map = map;
        onLocation(latestLocation.get());
    }

    void start() {
        started = true;
        updateSelection();
    }

    void stop() {
        started = false;
        if (filterPopup != null) filterPopup.dismiss();
        resetSearch();
    }

    void detach() {
        stop();
        map = null;
        icons.clear();
    }

    void onLocationPermissionResult() {
        if (lastSearchLocation == null) updateSelection();
    }

    private void updateSelection() {
        status.removeCallbacks(locationTimeout);
        if (!started || filter == null) return;
        Location location = latestLocation.get();
        if (location != null && map != null) {
            onLocation(location);
            return;
        }
        Context context = status.getContext();
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            showStatus(R.string.walk_current_location_permission_required);
        } else {
            showStatus(R.string.walk_current_location_pending);
            status.postDelayed(locationTimeout, LOCATION_WAIT_MS);
        }
    }

    void onLocation(@Nullable Location location) {
        if (!started || map == null || filter == null || location == null) return;
        if (details != null) details.updateDistance(location);
        double lat = location.getLatitude();
        double lon = location.getLongitude();
        if (lastSearchLocation != null && !WalkPlaceCatalog.shouldRefresh(
                lastSearchLocation.getLatitude(), lastSearchLocation.getLongitude(), lat, lon)) return;

        // GPS 수신 지점 중 실제로 검색한 위치만 다음 거리 비교의 기준으로 삼는다.
        lastSearchLocation = new Location(location);
        status.removeCallbacks(locationTimeout);
        if (markers.isEmpty()) showStatus(R.string.walk_place_searching);
        int searchId = ++requestId;
        WalkRepository.getInstance().findNearbyPlaces(status.getContext(), filter, lat, lon, places -> {
            // 필터를 바꾸거나 화면을 나간 뒤 도착한 결과는 지도에 붙이지 않는다.
            if (searchId != requestId) return;
            clearMarkers();
            if (places == null) {
                showStatus(R.string.walk_place_unavailable);
            } else if (places.isEmpty()) {
                showStatus(R.string.walk_place_empty);
            } else {
                showStatus(0);
                for (WalkPlaceCatalog.Place place : places) addMarker(place);
            }
        });
    }

    private void addMarker(WalkPlaceCatalog.Place place) {
        Marker marker = new Marker();
        marker.setPosition(new LatLng(place.latitude, place.longitude));
        marker.setIcon(icons.computeIfAbsent(place.type, this::createIcon));
        marker.setCaptionText(place.name);
        marker.setHideCollidedCaptions(true);
        marker.setOnClickListener(overlay -> {
            showDetails(place);
            return true;
        });
        marker.setMap(map);
        markers.add(marker);
    }

    private OverlayImage createIcon(WalkPlaceCatalog.Type type) {
        Drawable drawable = AppCompatResources.getDrawable(status.getContext(), iconResource(type));
        Bitmap bitmap = Bitmap.createBitmap(drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight(),
                Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
        drawable.draw(new Canvas(bitmap));
        return OverlayImage.fromBitmap(bitmap);
    }

    private int iconResource(WalkPlaceCatalog.Type type) {
        switch (type) {
            case HOSPITAL: return R.drawable.ic_walk_place_hospital;
            case STORE: return R.drawable.ic_walk_place_store;
            case PLAYGROUND: return R.drawable.ic_walk_place_playground;
            case PARK: return R.drawable.ic_walk_place_park;
            case PHARMACY: return R.drawable.ic_walk_place_pharmacy;
            case GROOMING: return R.drawable.ic_walk_place_grooming;
            case CAFE: return R.drawable.ic_walk_place_cafe;
            case LODGING: return R.drawable.ic_walk_place_lodging;
            default: throw new IllegalArgumentException("Unknown walk place type: " + type);
        }
    }

    private void resetSearch() {
        requestId++;
        lastSearchLocation = null;
        status.removeCallbacks(locationTimeout);
        if (details != null) details.dismiss();
        clearMarkers();
        showStatus(0);
    }

    private void showDetails(WalkPlaceCatalog.Place place) {
        if (details != null) details.dismiss();
        WalkPlaceDetails sheet = new WalkPlaceDetails(status.getContext(), place, iconResource(place.type));
        details = sheet;
        sheet.setOnDismissListener(dialog -> {
            if (details == sheet) details = null;
        });
        sheet.updateDistance(latestLocation.get());
        sheet.show();
    }

    private void clearMarkers() {
        for (Marker marker : markers) marker.setMap(null);
        markers.clear();
    }

    private void showStatus(@StringRes int message) {
        if (message != 0) status.setText(message);
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    }
}
