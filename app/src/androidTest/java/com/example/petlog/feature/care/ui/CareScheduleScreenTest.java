package com.example.petlog.feature.care.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.feature.care.data.CareScheduleRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.Test;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

public class CareScheduleScreenTest {
    @Test
    public void scheduleFormSavesAndReloadsFromDatabase() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        CareScheduleRepository repository = new CareScheduleRepository(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        String petId = repository.ensureTestPet().id;
        String title = "[테스트] 입력화면 " + UUID.randomUUID().toString().substring(0, 8);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
                navigation.setSelectedItemId(R.id.careFragment);
            });
            awaitReady(scenario);
            scenario.onActivity(activity -> new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).refresh(petId));
            awaitReady(scenario);

            onView(withId(R.id.care_add_schedule)).perform(scrollTo(), click());
            onView(withHint("일정 이름")).perform(scrollTo(), replaceText(title), closeSoftKeyboard());
            onView(withText("날짜 선택")).perform(scrollTo(), click());
            onView(withId(android.R.id.button1)).perform(click());
            onView(withId(android.R.id.button1)).perform(click());
            CareScheduleViewModel.State saved = awaitReady(scenario);
            assertNotNull("Form must confirm the saved schedule: " + saved.error, saved.savedId);
            assertTrue(repository.schedules(petId).stream().anyMatch(row -> title.equals(row.title)));

            scenario.recreate();
            awaitReady(scenario);
            onView(withText(title)).perform(scrollTo()).check(matches(isDisplayed()));
        } finally {
            // 이 테스트가 만든 고유 제목의 일정만 정리합니다.
            for (ScheduleRow row : repository.schedules(petId)) {
                if (title.equals(row.title)) repository.deleteTestSchedule(row.id, petId);
            }
        }
    }

    private CareScheduleViewModel.State awaitReady(ActivityScenario<MainActivity> scenario)
            throws InterruptedException {
        AtomicReference<CareScheduleViewModel.State> result = new AtomicReference<>();
        for (int attempt = 0; attempt < 150; attempt++) {
            scenario.onActivity(activity -> result.set(new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).state().getValue()));
            CareScheduleViewModel.State state = result.get();
            if (!state.busy) {
                assertNull(state.error, state.error);
                return state;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for the care database screen");
        return null;
    }
}
