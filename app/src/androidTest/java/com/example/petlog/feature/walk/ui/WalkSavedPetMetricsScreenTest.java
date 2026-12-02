package com.example.petlog.feature.walk.ui;

import android.Manifest;
import android.app.Instrumentation;

import androidx.lifecycle.MutableLiveData;
import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.BuildConfig;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.tabs.TabLayout;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.hasDescendant;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 28)
public class WalkSavedPetMetricsScreenTest {
    @Test
    public void showsStoredMetricsForAllPetsAndForSelectedRecordFilter() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        String packageName = instrumentation.getTargetContext().getPackageName();
        instrumentation.getUiAutomation().grantRuntimePermission(
                packageName, Manifest.permission.ACCESS_COARSE_LOCATION);
        instrumentation.getUiAutomation().grantRuntimePermission(
                packageName, Manifest.permission.ACCESS_FINE_LOCATION);

        JsonObject joint = JsonParser.parseString("{\"id\":\"joint\",\"route\":[],\"walk_pets\":["
                + "{\"pet_id\":\"a\",\"est_steps\":5000,\"est_kcal\":5.04,\"pet\":{\"name\":\"콩이\"}},"
                + "{\"pet_id\":\"b\",\"est_steps\":4000,\"est_kcal\":7.56,\"pet\":{\"name\":\"보리\"}}]}")
                .getAsJsonObject();
        JsonObject earlier = JsonParser.parseString("{\"id\":\"earlier\",\"route\":null,\"walk_pets\":["
                + "{\"pet_id\":\"b\",\"est_steps\":null,\"est_kcal\":0,\"pet\":{\"name\":\"보리\"}}]}")
                .getAsJsonObject();

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
                navigation.setSelectedItemId(R.id.walkFragment);
            });

            scenario.onActivity(activity -> openRecordWithResponse(activity, joint));
            assertTabs(2, "콩이");
            assertMetrics("5,000보", "5.0 kcal");
            // 바텀시트 진입 애니메이션 이후 기존 이름 탭을 누른다.
            android.os.SystemClock.sleep(600);
            onView(allOf(isClickable(), isDescendantOfA(withId(R.id.walk_summary_pet_tabs)),
                    hasDescendant(withText("보리")))).inRoot(isDialog()).perform(click());
            assertMetrics("4,000보", "7.6 kcal");
            onView(withId(R.id.walk_record_close_icon)).inRoot(isDialog()).perform(click());

            scenario.onActivity(activity -> {
                ChipGroup filters = activity.findViewById(R.id.walk_records_filter_group);
                Chip petFilter = (Chip) activity.getLayoutInflater()
                        .inflate(R.layout.item_walk_record_filter, filters, false);
                petFilter.setId(android.view.View.generateViewId());
                petFilter.setText("보리");
                petFilter.setTag("b");
                filters.addView(petFilter);
                petFilter.performClick();
                openRecordWithResponse(activity, joint);
            });
            assertTabs(1, "보리");
            assertMetrics("4,000보", "7.6 kcal");
            android.os.SystemClock.sleep(600);
            onView(withId(R.id.walk_record_close_icon)).inRoot(isDialog()).perform(click());

            scenario.onActivity(activity -> openRecordWithResponse(activity, earlier));
            assertTabs(1, "보리");
            assertMetrics("—", "0.0 kcal");
        }
    }

    private void openRecordWithResponse(MainActivity activity, JsonObject detail) {
        NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        WalkFragment fragment = (WalkFragment) host.getChildFragmentManager().getPrimaryNavigationFragment();
        try {
            java.lang.reflect.Method open = WalkFragment.class.getDeclaredMethod("showRecordDialog", JsonObject.class);
            open.setAccessible(true);
            JsonObject listItem = new JsonObject();
            listItem.addProperty("id", detail.get("id").getAsString());
            open.invoke(fragment, listItem);
            // 로그인과 DB 없이 실제 상세 응답 처리 경로에 테스트 데이터를 전달한다.
            ((MutableLiveData<JsonObject>) WalkRepository.getInstance().getSelectedRecordDetails())
                    .setValue(detail);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void assertTabs(int count, String firstName) {
        onView(withId(R.id.walk_summary_pet_tabs)).inRoot(isDialog()).check((view, error) -> {
            if (error != null) throw error;
            TabLayout tabs = (TabLayout) view;
            assertEquals(count, tabs.getTabCount());
            assertEquals(firstName, tabs.getTabAt(0).getText().toString());
        });
    }

    private void assertMetrics(String steps, String calories) {
        onView(withId(R.id.walk_summary_pet_steps)).inRoot(isDialog()).check(matches(withText(steps)));
        onView(withId(R.id.walk_summary_pet_calories)).inRoot(isDialog()).check(matches(withText(calories)));
    }
}
