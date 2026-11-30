package com.example.petlog.feature.walk.ui;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.BuildConfig;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.feature.walk.ui.Service.WalkTrackingService;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.function.BooleanSupplier;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.Visibility.GONE;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public class WalkPauseControlsTest {
    @Test
    public void controlsAndNotificationFollowPauseResumeAndStop() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        String packageName = context.getPackageName();
        instrumentation.getUiAutomation().grantRuntimePermission(packageName, Manifest.permission.ACCESS_COARSE_LOCATION);
        instrumentation.getUiAutomation().grantRuntimePermission(packageName, Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.getUiAutomation().grantRuntimePermission(packageName, Manifest.permission.POST_NOTIFICATIONS);
        }
        WalkRepository repository = WalkRepository.getInstance();
        Intent service = new Intent(context, WalkTrackingService.class);
        service.putStringArrayListExtra(WalkTrackingService.EXTRA_PET_IDS,
                new ArrayList<>(Collections.singletonList("preview-pet")));

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            try {
                navigate(scenario, R.id.walkFragment);
                onView(withId(R.id.walk_pause_button)).check(matches(withEffectiveVisibility(GONE)));
                scenario.onActivity(activity -> activity.startForegroundService(service));
                waitFor(() -> repository.getWalkState().getValue() == WalkRepository.WalkState.WALKING);
                waitFor(() -> hasNotification(context, R.string.walk_notification_recording_title), 20_000L);
                onView(withId(R.id.walk_pause_button)).check(matches(withText(R.string.walk_pause_action)));
                onView(withId(R.id.walk_pause_button)).perform(click());

                waitFor(() -> repository.getWalkState().getValue() == WalkRepository.WalkState.PAUSED);
                waitFor(() -> hasNotification(context, R.string.walk_paused_status));
                onView(withId(R.id.walk_paused_status)).check(matches(isDisplayed()));
                onView(withId(R.id.walk_pause_button)).check(matches(withText(R.string.walk_resume_action)));
                navigate(scenario, R.id.petFragment);
                navigate(scenario, R.id.walkFragment);
                onView(withId(R.id.walk_paused_status)).check(matches(isDisplayed()));
                onView(withId(R.id.walk_pause_button)).perform(click());

                waitFor(() -> repository.getWalkState().getValue() == WalkRepository.WalkState.WALKING);
                waitFor(() -> hasNotification(context, R.string.walk_notification_recording_title));
                onView(withId(R.id.walk_paused_status)).check(matches(withEffectiveVisibility(GONE)));
                // 재개 직후의 중복 탭을 막는 시간이 지난 뒤 다시 일시정지한다.
                SystemClock.sleep(500);
                onView(withId(R.id.walk_pause_button)).perform(click());
                waitFor(() -> repository.getWalkState().getValue() == WalkRepository.WalkState.PAUSED);
                onView(withId(R.id.walk_stop_button)).perform(click());

                waitFor(() -> repository.getCompletedRecord().getValue() != null);
                onView(withId(R.id.walk_summary_save_button)).inRoot(isDialog()).check(matches(isDisplayed()));
                waitFor(() -> !hasNotification(context, R.string.walk_paused_status));
            } finally {
                scenario.onActivity(activity -> {
                    activity.stopService(service);
                    repository.discardCompletedRecord();
                });
            }
        }
    }

    private void navigate(ActivityScenario<MainActivity> scenario, int destination) {
        scenario.onActivity(activity -> {
            BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
            navigation.setSelectedItemId(destination);
        });
    }

    private boolean hasNotification(Context context, int title) {
        String label = context.getString(title);
        for (StatusBarNotification status : context.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (label.contentEquals(status.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE, ""))) return true;
        }
        return false;
    }

    private void waitFor(BooleanSupplier condition) {
        waitFor(condition, 5_000L);
    }

    private void waitFor(BooleanSupplier condition, long timeoutMillis) {
        long deadline = SystemClock.elapsedRealtime() + timeoutMillis;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50);
        assertTrue(condition.getAsBoolean());
    }
}
