package com.example.petlog.feature.pet.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.Espresso;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.BuildConfig;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.feature.pet.data.PetProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

@RunWith(AndroidJUnit4.class)
public class PetPhotoScreenTest {
    @Before
    public void requiresLocalPreview() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
    }

    @Test
    public void displaysCircleThumbnailsAndShowsEntirePhotoOnTap() throws IOException {
        File landscape = photoFile();
        File portrait = photoFile();
        writePhoto(landscape, 360, 120);
        writePhoto(portrait, 120, 360);
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            for (File photo : new File[] {landscape, portrait}) {
                screen.onActivity(activity -> addPet(activity, photo));
                await(screen, activity -> bitmap(activity.findViewById(R.id.petHeroPhoto)) != null);
                screen.onActivity(activity -> {
                    ImageView thumbnail = activity.findViewById(R.id.petHeroPhoto);
                    assertCircle(bitmap(thumbnail));
                    assertEquals(activity.getString(R.string.pet_photo_open), thumbnail.getContentDescription());
                    assertTrue(thumbnail.performClick());
                });
                await(screen, activity -> bitmap(fullImage(activity)) != null);
                screen.onActivity(activity -> {
                    Bitmap photoBitmap = bitmap(fullImage(activity));
                    boolean isLandscape = photo == landscape;
                    float ratio = (float) photoBitmap.getWidth() / photoBitmap.getHeight();
                    assertEquals(isLandscape ? 3f : 1f / 3f, ratio, 0.05f);
                    assertEquals(255, Color.alpha(photoBitmap.getPixel(0, 0)));
                    ImageView image = fullImage(activity);
                    assertEquals(ratio, (float) image.getWidth() / image.getHeight(), 0.05f);
                });
                tapPhotoArea(screen, true);
                screen.onActivity(activity -> assertNotNull(dialog(activity)));
                tapPhotoArea(screen, false);
                await(screen, activity -> dialog(activity) == null);
                if (photo == portrait) {
                    screen.onActivity(activity -> activity.findViewById(R.id.petHeroPhoto).performClick());
                    await(screen, activity -> bitmap(fullImage(activity)) != null);
                    Espresso.pressBack();
                }
                await(screen, activity -> dialog(activity) == null);
            }
            screen.onActivity(activity -> activity.findViewById(R.id.petEdit).performClick());
            await(screen, activity -> bitmap(activity.findViewById(R.id.petPhotoPreview)) != null);
            screen.onActivity(activity -> assertCircle(bitmap(activity.findViewById(R.id.petPhotoPreview))));
        } finally {
            landscape.delete();
            portrait.delete();
        }
    }

    @Test
    public void retriesFailedPhotoAndClosesViewerWhenSelectedPetChanges() throws IOException {
        File photo = photoFile();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(activity -> {
                addPet(activity, photo);
                activity.findViewById(R.id.petHeroPhoto).performClick();
            });
            await(screen, activity -> {
                PetPhotoDialog viewer = dialog(activity);
                return viewer != null && viewer.requireView().findViewById(R.id.petPhotoFailure).isShown();
            });
            writePhoto(photo, 360, 120);
            screen.onActivity(activity ->
                    dialog(activity).requireView().findViewById(R.id.petPhotoRetry).performClick());
            await(screen, activity -> bitmap(fullImage(activity)) != null);
            screen.onActivity(activity -> addPet(activity, null));
            await(screen, activity -> dialog(activity) == null);
            screen.onActivity(activity -> {
                ImageView thumbnail = activity.findViewById(R.id.petHeroPhoto);
                assertFalse(thumbnail.isClickable());
                assertFalse(thumbnail.performClick());
                assertNull(thumbnail.getDrawable());
            });
        } finally {
            photo.delete();
        }
    }

    private static void tapPhotoArea(ActivityScenario<MainActivity> screen, boolean inside) {
        int[] location = new int[2];
        screen.onActivity(activity -> {
            PetPhotoDialog viewer = dialog(activity);
            View overlay = viewer.requireView().findViewById(R.id.petPhotoPanel);
            View profile = activity.findViewById(R.id.petHeroPhoto);
            assertTrue(profile.isShown());
            assertTrue(overlay.getWidth() < activity.getWindow().getDecorView().getWidth());
            assertTrue((viewer.requireDialog().getWindow().getAttributes().flags
                    & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0);
            assertNull(overlay.getBackground());
            ImageView image = fullImage(activity);
            image.getLocationOnScreen(location);
            if (inside) {
                location[0] += image.getWidth() / 2;
                location[1] += image.getHeight() / 2;
            } else if (image.getWidth() > image.getHeight()) {
                location[0] += image.getWidth() / 2;
                location[1] -= (overlay.getHeight() - image.getHeight()) / 4;
            } else {
                location[0] -= (overlay.getWidth() - image.getWidth()) / 4;
                location[1] += image.getHeight() / 2;
            }
        });
        long time = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent touch = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action,
                    location[0], location[1], 0);
            touch.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try {
                assertTrue(InstrumentationRegistry.getInstrumentation().getUiAutomation()
                        .injectInputEvent(touch, true));
            } finally {
                touch.recycle();
            }
        }
    }

    private static void addPet(MainActivity activity, File photo) {
        PetViewModel model = new ViewModelProvider(activity).get(PetViewModel.class);
        PetProfile pet = new PetProfile(UUID.randomUUID().toString(), "Photo Test", "dog", "골든 리트리버",
                "2020-01-01", "large", null, "2020-01-02");
        model.save(pet, false, photo == null ? null : Uri.fromFile(photo), null, false);
    }

    private static PetPhotoDialog dialog(MainActivity activity) {
        NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        PetFragment profile = (PetFragment) host.getChildFragmentManager().getPrimaryNavigationFragment();
        return (PetPhotoDialog) profile.getChildFragmentManager().findFragmentByTag(PetPhotoDialog.TAG);
    }

    private static ImageView fullImage(MainActivity activity) {
        PetPhotoDialog viewer = dialog(activity);
        return viewer == null ? null : viewer.requireView().findViewById(R.id.petPhotoFullImage);
    }

    private static Bitmap bitmap(ImageView view) {
        return view != null && view.getDrawable() instanceof BitmapDrawable
                ? ((BitmapDrawable) view.getDrawable()).getBitmap() : null;
    }

    private static void assertCircle(Bitmap photo) {
        assertNotNull(photo);
        assertEquals(photo.getWidth(), photo.getHeight());
        assertEquals(0, Color.alpha(photo.getPixel(0, 0)));
        assertEquals(255, Color.alpha(photo.getPixel(photo.getWidth() / 2, photo.getHeight() / 2)));
    }

    private static File photoFile() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return new File(app.getCacheDir(), UUID.randomUUID() + ".jpg");
    }

    private static void writePhoto(File photo, int width, int height) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLUE);
        try (FileOutputStream file = new FileOutputStream(photo)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, file));
        } finally {
            bitmap.recycle();
        }
    }

    private static void await(ActivityScenario<MainActivity> screen, Predicate<MainActivity> condition) {
        long deadline = SystemClock.uptimeMillis() + 8000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            screen.onActivity(activity -> ready.set(condition.test(activity)));
            if (ready.get()) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        assertTrue("Expected photo viewer state did not arrive", ready.get());
    }
}
