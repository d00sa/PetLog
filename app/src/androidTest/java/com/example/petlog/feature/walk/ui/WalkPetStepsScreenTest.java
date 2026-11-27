package com.example.petlog.feature.walk.ui;

import android.Manifest;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.MutableLiveData;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.MainActivity;
import com.example.petlog.BuildConfig;
import com.example.petlog.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.gson.JsonObject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.swipeLeft;
import static androidx.test.espresso.action.ViewActions.swipeRight;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.hasDescendant;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.Visibility.GONE;
import static androidx.test.espresso.matcher.ViewMatchers.Visibility.VISIBLE;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 28)
public class WalkPetStepsScreenTest {
    @Test
    public void showsEachPetsStepsAndKeepsSelectionAcrossTabs() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        String packageName = instrumentation.getTargetContext().getPackageName();
        instrumentation.getUiAutomation().grantRuntimePermission(
                packageName, Manifest.permission.ACCESS_COARSE_LOCATION);
        instrumentation.getUiAutomation().grantRuntimePermission(
                packageName, Manifest.permission.ACCESS_FINE_LOCATION);
        WalkRepository repository = WalkRepository.getInstance();
        Map<String, WalkPetMeasurements> pets = new LinkedHashMap<>();
        pets.put("test-first", WalkPetMeasurements.resolve(40, null, 8.0));
        pets.put("test-second", WalkPetMeasurements.resolve(50, null, 12.0));

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            try {
                scenario.onActivity(activity -> {
                    BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
                    navigation.setSelectedItemId(R.id.walkFragment);
                });
                assertWalkAction(false);
                scenario.onActivity(activity -> {
                    repository.clearRoute();
                    repository.startTimeRecording(Arrays.asList("test-first", "test-second"), pets);
                    repository.addDistance(500);
                });
                assertWalkAction(true);
                scenario.onActivity(activity -> {
                    View panel = activity.findViewById(R.id.walk_pet_metrics_panel);
                    panel.requestRectangleOnScreen(new Rect(0, 0, panel.getWidth(), panel.getHeight()), true);
                    assertMetric(activity, R.id.walk_metrics_pager_position, "1/2");
                    assertMetric(activity, R.id.walk_calories_text, "2.5 kcal");
                });
                onView(withId(R.id.walk_pet_metrics_panel)).perform(swipeLeft());
                onView(withId(R.id.walk_metrics_pager_pet_name)).check(matches(withText("반려견 2")));
                onView(withId(R.id.walk_metrics_pager_position)).check(matches(withText("2/2")));
                onView(withId(R.id.walk_calories_text)).check(matches(withText("3.8 kcal")));
                onView(withId(R.id.walk_pet_metrics_panel)).perform(swipeRight());
                onView(withId(R.id.walk_metrics_pager_pet_name)).check(matches(withText("반려견 1")));
                onView(withId(R.id.walk_pet_metrics_panel)).perform(swipeLeft());
                scenario.onActivity(activity -> {
                    assertMetric(activity, R.id.walk_calories_text, "3.8 kcal");
                    repository.addDistance(500);
                    assertMetric(activity, R.id.walk_step_count_text, "4,000보");
                    assertMetric(activity, R.id.walk_calories_text, "7.6 kcal");
                    BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
                    navigation.setSelectedItemId(R.id.petFragment);
                });
                scenario.onActivity(activity -> {
                    BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
                    navigation.setSelectedItemId(R.id.walkFragment);
                });
                assertWalkAction(true);
                scenario.onActivity(activity -> {
                    assertMetric(activity, R.id.walk_metrics_pager_pet_name, "반려견 2");
                    assertMetric(activity, R.id.walk_metrics_pager_position, "2/2");
                    assertMetric(activity, R.id.walk_step_count_text, "4,000보");
                    assertMetric(activity, R.id.walk_calories_text, "7.6 kcal");
                    repository.stopTimeRecording();
                });
                onView(withId(R.id.walk_summary_pet_steps)).inRoot(isDialog())
                        .check(matches(withText("5,000보")));
                onView(withId(R.id.walk_summary_pet_calories)).inRoot(isDialog())
                        .check(matches(withText("5.0 kcal")));
                // 바텀시트 진입 애니메이션이 끝나면 기존 이름 탭을 누른다.
                android.os.SystemClock.sleep(600);
                onView(allOf(isClickable(), isDescendantOfA(withId(R.id.walk_summary_pet_tabs)),
                        hasDescendant(withText("반려견 2")))).inRoot(isDialog()).perform(click());
                onView(withId(R.id.walk_summary_pet_steps)).inRoot(isDialog())
                        .check(matches(withText("4,000보")));
                onView(withId(R.id.walk_summary_pet_calories)).inRoot(isDialog())
                        .check(matches(withText("7.6 kcal")));
                onView(withId(R.id.walk_summary_discard_button)).inRoot(isDialog()).perform(click());
                assertWalkAction(false);
                assertRecordsCanScrollAboveActions(scenario, repository);

                scenario.onActivity(activity ->
                        repository.startTimeRecording(java.util.Collections.singletonList("test-first"), pets));
                onView(withId(R.id.walk_metrics_pager_position)).check(matches(withEffectiveVisibility(GONE)));
                onView(withId(R.id.walk_metrics_pager_pet_name)).check(matches(withText("반려견 1")));
            } finally {
                scenario.onActivity(activity -> {
                    repository.stopTimeRecording();
                    repository.discardCompletedRecord();
                });
            }
        }
    }

    private void assertMetric(MainActivity activity, int id, String expected) {
        TextView metric = activity.findViewById(id);
        assertEquals(expected, metric.getText().toString());
    }

    private void assertWalkAction(boolean walking) {
        int visible = walking ? R.id.walk_stop_button : R.id.walk_start_button;
        int hidden = walking ? R.id.walk_start_button : R.id.walk_stop_button;
        onView(withId(visible)).check(matches(withEffectiveVisibility(VISIBLE)));
        onView(withId(hidden)).check(matches(withEffectiveVisibility(GONE)));
    }

    private void assertRecordsCanScrollAboveActions(ActivityScenario<MainActivity> scenario,
                                                    WalkRepository repository) {
        Rect barBeforeScroll = new Rect();
        scenario.onActivity(activity -> {
            activity.findViewById(R.id.walk_action_bar).getGlobalVisibleRect(barBeforeScroll);
            List<JsonObject> records = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                JsonObject record = new JsonObject();
                record.addProperty("id", "test-walk-" + i);
                record.addProperty("started_at", "2026-11-27T08:00:00Z");
                record.addProperty("elapsed_ms", 60_000);
                record.addProperty("distance_m", 100);
                records.add(record);
            }
            ((MutableLiveData<List<JsonObject>>) repository.getSavedRecords()).setValue(records);
            activity.findViewById(R.id.walk_records_toggle).performClick();
        });
        scenario.onActivity(activity -> {
            RecyclerView records = activity.findViewById(R.id.walk_records_list);
            View scroll = records;
            while (!(scroll instanceof NestedScrollView)) scroll = (View) scroll.getParent();
            scroll.scrollTo(0, ((NestedScrollView) scroll).getChildAt(0).getHeight());
            RecyclerView.ViewHolder last = records.findViewHolderForAdapterPosition(4);
            Rect row = new Rect();
            assertTrue(last != null && last.itemView.getGlobalVisibleRect(row));
            assertEquals(last.itemView.getHeight(), row.height());
            Rect barAfterScroll = new Rect();
            assertTrue(activity.findViewById(R.id.walk_action_bar).getGlobalVisibleRect(barAfterScroll));
            assertEquals(barBeforeScroll, barAfterScroll);
            assertTrue(row.bottom <= barAfterScroll.top);
        });
    }
}
