package com.example.petlog.feature.walk.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.petlog.R;
import com.naver.maps.map.overlay.LocationOverlay;
import com.naver.maps.map.overlay.OverlayImage;

import java.util.Objects;
import java.util.function.Consumer;

/** 산책 탭의 현재 위치 오버레이에 선택한 반려견 사진을 적용한다. */
final class WalkLocationAvatar {
    interface PhotoUrlLoader {
        void load(String petId, String photoPath, Consumer<String> result);
    }

    private final RequestManager requests;
    private final PhotoUrlLoader photoUrlLoader;
    private final int iconSizePx;
    private final int borderPx;
    private final int borderColor;
    private LocationOverlay overlay;
    private String petId;
    private String photoPath;
    private long selectionVersion;
    private CustomTarget<Bitmap> target;
    private OverlayImage avatarIcon;
    private boolean started;

    WalkLocationAvatar(Context context, RequestManager requests, PhotoUrlLoader photoUrlLoader) {
        this.requests = requests;
        this.photoUrlLoader = photoUrlLoader;
        iconSizePx = dpToPx(context, 40);
        borderPx = dpToPx(context, 2);
        borderColor = context.getColor(R.color.walk_action_start);
    }

    void attach(LocationOverlay overlay) {
        this.overlay = overlay;
        applyIcon();
    }

    void setPetPhoto(@Nullable String petId, @Nullable String photoPath) {
        if (Objects.equals(this.petId, petId) && Objects.equals(this.photoPath, photoPath)) return;
        this.petId = petId;
        this.photoPath = photoPath;
        selectionVersion++;
        clearRequest();
        avatarIcon = null;
        applyIcon();
        requestPhoto();
    }

    void start() {
        started = true;
        requestPhoto();
    }

    void stop() {
        started = false;
        selectionVersion++;
        if (avatarIcon == null) clearRequest();
    }

    void dispose() {
        stop();
        clearRequest();
        avatarIcon = null;
        applyIcon();
        overlay = null;
    }

    private void requestPhoto() {
        if (!started || petId == null || photoPath == null || avatarIcon != null) return;
        long version = selectionVersion;
        // 스와이프 후 이전 반려견의 서명 URL이 도착해도 현재 마커를 바꾸지 않는다.
        photoUrlLoader.load(petId, photoPath, url -> {
            if (!started || version != selectionVersion || url == null) return;
            loadBitmap(url);
        });
    }

    private void loadBitmap(String url) {
        int photoSizePx = iconSizePx - 2 * borderPx;
        target = new CustomTarget<Bitmap>(photoSizePx, photoSizePx) {
            @Override
            public void onResourceReady(@NonNull Bitmap photo, @Nullable Transition<? super Bitmap> transition) {
                if (target != this || !started) return;
                avatarIcon = OverlayImage.fromBitmap(drawBorderedPhoto(photo));
                applyIcon();
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                // 테두리를 그린 지도 비트맵은 Glide가 관리하는 원본과 별개다.
            }
        };
        requests.asBitmap().load(url).circleCrop().disallowHardwareConfig()
                .diskCacheStrategy(DiskCacheStrategy.NONE).into(target);
    }

    private void applyIcon() {
        if (overlay == null) return;
        boolean hasPhoto = avatarIcon != null;
        overlay.setIcon(hasPhoto ? avatarIcon : LocationOverlay.DEFAULT_ICON);
        int size = hasPhoto ? iconSizePx : LocationOverlay.SIZE_AUTO;
        overlay.setIconWidth(size);
        overlay.setIconHeight(size);
    }

    private void clearRequest() {
        if (target == null) return;
        CustomTarget<Bitmap> previous = target;
        target = null;
        requests.clear(previous);
    }

    private Bitmap drawBorderedPhoto(Bitmap photo) {
        Bitmap icon = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColor(borderColor);
        float radius = iconSizePx / 2f;
        canvas.drawCircle(radius, radius, radius, paint);
        int edge = iconSizePx - borderPx;
        canvas.drawBitmap(photo, null, new RectF(borderPx, borderPx, edge, edge), paint);
        return icon;
    }

    private static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                context.getResources().getDisplayMetrics()));
    }
}
