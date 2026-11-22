package com.example.petlog.feature.pet.ui;

import android.net.Uri;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

final class PetPhotoView {
    private PetPhotoView() {}

    static void show(ImageView image, LifecycleOwner lifecycle, PetViewModel model, String petId,
                     @Nullable String path, @Nullable Uri localPhoto) {
        Object request = new Object();
        image.setTag(request);
        Glide.with(image).clear(image);
        image.setImageDrawable(null);
        if (localPhoto != null) {
            Glide.with(image).load(localPhoto).diskCacheStrategy(DiskCacheStrategy.NONE).circleCrop().into(image);
        } else if (path != null) {
            model.photoUrl(petId, path, url -> {
                if (url != null && image.getTag() == request
                        && lifecycle.getLifecycle().getCurrentState() != Lifecycle.State.DESTROYED) {
                    Glide.with(image).load(url).diskCacheStrategy(DiskCacheStrategy.NONE).circleCrop().into(image);
                }
            });
        }
    }
}
