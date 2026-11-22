package com.example.petlog.feature.pet.ui;

import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.example.petlog.R;
import com.example.petlog.feature.pet.data.PetProfile;

public final class PetPhotoDialog extends DialogFragment {
    static final String TAG = "pet_profile_photo";
    private static final String PET_ID = "pet_id";
    private static final String PHOTO_PATH = "photo_path";

    private String petId;
    private String path;
    private PetViewModel model;
    private int requestVersion;

    public PetPhotoDialog() {
        super(R.layout.dialog_pet_photo);
    }

    static PetPhotoDialog create(String petId, String path) {
        PetPhotoDialog fragment = new PetPhotoDialog();
        Bundle args = new Bundle();
        args.putString(PET_ID, petId);
        args.putString(PHOTO_PATH, path);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setStyle(STYLE_NO_TITLE, R.style.Theme_PetLog_PhotoOverlay);
        petId = requireArguments().getString(PET_ID);
        path = requireArguments().getString(PHOTO_PATH);
        model = new ViewModelProvider(requireActivity()).get(PetViewModel.class);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        view.setOnClickListener(backdrop -> dismiss());
        ViewCompat.setOnApplyWindowInsetsListener(view, (root, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            root.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });

        View panel = view.findViewById(R.id.petPhotoPanel);
        Configuration screen = getResources().getConfiguration();
        float density = getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams size = panel.getLayoutParams();
        size.width = Math.round(Math.min(screen.screenWidthDp * 0.9f, 560f) * density);
        size.height = Math.round(Math.min(screen.screenHeightDp * 0.72f, 560f) * density);
        panel.setLayoutParams(size);
        view.findViewById(R.id.petPhotoRetry).setOnClickListener(button -> load(view));
        model.selected().observe(getViewLifecycleOwner(), selected -> {
            if (!matches(selected)) dismissAllowingStateLoss();
            else if (requestVersion == 0) load(view);
        });
        model.status().observe(getViewLifecycleOwner(), status -> {
            if (status == PetViewModel.Status.ERROR && !matches(model.selected().getValue())) {
                dismissAllowingStateLoss();
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        Window window = requireDialog().getWindow();
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            ViewCompat.requestApplyInsets(requireView());
        }
    }

    @Override
    public void onDestroyView() {
        requestVersion = 0;
        View view = getView();
        if (view != null) {
            View image = view.findViewById(R.id.petPhotoFullImage);
            Glide.with(this).clear(image);
        }
        super.onDestroyView();
    }

    private void load(View view) {
        int version = ++requestVersion;
        ImageView image = view.findViewById(R.id.petPhotoFullImage);
        View progress = view.findViewById(R.id.petPhotoLoading);
        View error = view.findViewById(R.id.petPhotoFailure);
        Glide.with(this).clear(image);
        progress.setVisibility(View.VISIBLE);
        error.setVisibility(View.GONE);
        model.photoUrl(petId, path, url -> {
            if (!isCurrent(view, version)) return;
            if (url == null) {
                progress.setVisibility(View.GONE);
                error.setVisibility(View.VISIBLE);
                return;
            }
            ViewGroup.LayoutParams bounds = view.findViewById(R.id.petPhotoPanel).getLayoutParams();
            Glide.with(this).load(url).diskCacheStrategy(DiskCacheStrategy.NONE)
                    .override(bounds.width, bounds.height).fitCenter()
                    .listener(new RequestListener<Drawable>() {
                        @Override
                        public boolean onLoadFailed(@Nullable GlideException failure, Object source,
                                                    Target<Drawable> target, boolean first) {
                            if (!isCurrent(view, version)) return true;
                            progress.setVisibility(View.GONE);
                            error.setVisibility(View.VISIBLE);
                            return false;
                        }

                        @Override
                        public boolean onResourceReady(Drawable photo, Object source, Target<Drawable> target,
                                                       DataSource dataSource, boolean first) {
                            if (!isCurrent(view, version)) return true;
                            progress.setVisibility(View.GONE);
                            return false;
                        }
                    })
                    .into(image);
        });
    }

    private boolean isCurrent(View view, int version) {
        return getView() == view && requestVersion == version
                && getDialog() != null && getDialog().isShowing() && matches(model.selected().getValue());
    }

    private boolean matches(@Nullable PetProfile profile) {
        return profile != null && petId.equals(profile.id) && path.equals(profile.profileImagePath);
    }
}
