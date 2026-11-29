package com.example.petlog.feature.walk.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;

import com.example.petlog.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.NumberFormat;

final class WalkPlaceDetails extends BottomSheetDialog {
    private static final String NAVER_MAP_PACKAGE = "com.nhn.android.nmap";
    private static final Uri NAVER_MAP_WEB_SEARCH = Uri.parse("https://map.naver.com/p/search");
    private final WalkPlaceCatalog.Place place;
    private final TextView distanceText;
    private final NumberFormat distanceFormat = NumberFormat.getIntegerInstance();

    WalkPlaceDetails(Context context, WalkPlaceCatalog.Place place, @DrawableRes int iconResource) {
        super(context, R.style.ThemeOverlay_PetLog_WalkPlaceSheet);
        this.place = place;
        setContentView(R.layout.dialog_walk_place);
        distanceText = findViewById(R.id.walk_place_detail_distance);
        TextView name = findViewById(R.id.walk_place_detail_name);
        TextView address = findViewById(R.id.walk_place_detail_address);
        ImageView icon = findViewById(R.id.walk_place_detail_icon);
        TextView category = findViewById(R.id.walk_place_detail_category);
        icon.setImageResource(iconResource);
        category.setText(categoryLabel(place.type));
        name.setText(place.name);
        ViewCompat.setAccessibilityHeading(name, true);
        address.setText(hasText(place.address) ? place.address
                : getContext().getString(R.string.walk_place_address_missing));
        findViewById(R.id.walk_place_detail_close).setOnClickListener(view -> dismiss());
        findViewById(R.id.walk_place_detail_naver_map).setOnClickListener(view -> openNaverMap());

        if (place.type == WalkPlaceCatalog.Type.HOSPITAL) {
            setupDialButton();
        } else if (place.type.showsAdmissionConditions()) {
            setupConditions();
        }

        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    @StringRes
    private int categoryLabel(WalkPlaceCatalog.Type type) {
        switch (type) {
            case HOSPITAL: return R.string.walk_place_filter_hospital;
            case STORE: return R.string.walk_place_category_store;
            case PLAYGROUND: return R.string.walk_place_category_playground;
            case PARK: return R.string.walk_place_category_park;
            case PHARMACY: return R.string.walk_place_filter_pharmacy;
            case GROOMING: return R.string.walk_place_filter_grooming;
            case CAFE: return R.string.walk_place_filter_cafe;
            case LODGING: return R.string.walk_place_filter_lodging;
            default: throw new IllegalArgumentException("Unknown walk place type: " + type);
        }
    }

    private void openNaverMap() {
        Context context = getContext();
        String query = place.mapSearchQuery();
        Uri appSearch = new Uri.Builder().scheme("nmap").authority("search")
                .appendQueryParameter("query", query)
                .appendQueryParameter("appname", context.getPackageName())
                .build();
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, appSearch).setPackage(NAVER_MAP_PACKAGE));
        } catch (ActivityNotFoundException appUnavailable) {
            Uri webSearch = NAVER_MAP_WEB_SEARCH.buildUpon().appendPath(query).build();
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, webSearch));
            } catch (ActivityNotFoundException browserUnavailable) {
                Toast.makeText(context, R.string.walk_place_naver_map_unavailable, Toast.LENGTH_SHORT).show();
            }
        }
    }

    void updateDistance(@Nullable Location location) {
        Context context = distanceText.getContext();
        String label = location == null
                ? context.getString(R.string.walk_place_distance_pending)
                : context.getString(R.string.walk_place_distance,
                        distanceFormat.format(Math.round(place.distanceFrom(
                                location.getLatitude(), location.getLongitude()))));
        if (!label.contentEquals(distanceText.getText())) distanceText.setText(label);
    }

    private void setupDialButton() {
        if (!hasText(place.phone)) {
            findViewById(R.id.walk_place_detail_phone_missing).setVisibility(View.VISIBLE);
            return;
        }
        View dialButton = findViewById(R.id.walk_place_detail_dial);
        dialButton.setVisibility(View.VISIBLE);
        dialButton.setOnClickListener(view -> {
            Context context = view.getContext();
            // 전화 앱에 번호만 채워 두고, 통화 시작은 사용자가 선택한다.
            Intent intent = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", place.phone.trim(), null));
            try {
                context.startActivity(intent);
            } catch (ActivityNotFoundException error) {
                Toast.makeText(context, R.string.walk_place_dial_unavailable, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupConditions() {
        findViewById(R.id.walk_place_detail_conditions_panel).setVisibility(View.VISIBLE);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.walk_place_detail_conditions_title), true);
        TextView conditions = findViewById(R.id.walk_place_detail_conditions);
        conditions.setText(hasText(place.conditions) ? place.conditions
                : getContext().getString(R.string.walk_place_conditions_missing));
        if (hasText(place.dataAsOf)) {
            TextView date = findViewById(R.id.walk_place_detail_date);
            date.setText(getContext().getString(R.string.walk_place_data_date, place.dataAsOf));
            date.setVisibility(View.VISIBLE);
        }
    }

    private boolean hasText(@Nullable String value) {
        return value != null && !value.trim().isEmpty();
    }
}
