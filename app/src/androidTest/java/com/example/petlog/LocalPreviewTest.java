package com.example.petlog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.view.View;

import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.feature.auth.ui.AuthActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.Test;
import org.junit.runner.RunWith;

/** 설정 없는 디버그 빌드에서 미리보기로 산책 탭까지 이동하는지 검증합니다. */
@RunWith(AndroidJUnit4.class)
public class LocalPreviewTest {
    @Test
    public void opensFeatureTabsWithoutLoginSettings() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor mainMonitor = instrumentation.addMonitor(
                MainActivity.class.getName(), null, false);
        try (ActivityScenario<AuthActivity> scenario = ActivityScenario.launch(AuthActivity.class)) {
            scenario.onActivity(activity -> {
                View preview = activity.findViewById(R.id.openLocalPreview);
                assertTrue(preview.isShown());
                assertTrue(preview.performClick());
            });

            Activity launched = instrumentation.waitForMonitorWithTimeout(mainMonitor, 5000);
            assertNotNull(launched);
            instrumentation.waitForIdleSync();
            instrumentation.runOnMainSync(() -> {
                MainActivity main = (MainActivity) launched;
                assertFalse(main.isFinishing());
                BottomNavigationView tabs = main.findViewById(R.id.bottomNavigation);
                tabs.setSelectedItemId(R.id.walkFragment);
                NavHostFragment host = (NavHostFragment) main.getSupportFragmentManager()
                        .findFragmentById(R.id.nav_host_fragment);
                assertNotNull(host);
                assertEquals(R.id.walkFragment, host.getNavController().getCurrentDestination().getId());
                main.finish();
            });
        } finally {
            instrumentation.removeMonitor(mainMonitor);
        }
    }
}
