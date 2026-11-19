package com.example.petlog.feature.care.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.widget.LinearLayout;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.feature.care.data.CareRoutineRepository;
import com.example.petlog.feature.care.data.CareScheduleRepository;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.ui.DiaryCalendarFragment;
import com.example.petlog.feature.diary.ui.DiaryCalendarViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.Test;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

public class CareRoutineScreenTest {
    @Test public void calendarReloadsAfterCareChangesAndFiltersByPet() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        CareScheduleRepository schedules = new CareScheduleRepository(context);
        String petId = schedules.ensureTestPet().id;
        String otherPet = schedules.pets().stream().filter(pet -> !petId.equals(pet.id))
                .map(pet -> pet.id).findFirst().orElse(null);
        assumeTrue("Two pets are required to verify the filters", otherPet != null);
        CareRoutineRepository routines = new CareRoutineRepository(context);
        String routineId = UUID.randomUUID().toString();
        String title = "[테스트] 달력 연동 " + routineId.substring(0, 8);
        LocalDate today = LocalDate.now();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            routines.addRoutine(routineId, petId, "walk", title, "", "weekly", 1);
            openTab(scenario, R.id.diaryFragment);
            awaitDiary(scenario, today, null, title, false);
            scenario.onActivity(activity -> {
                android.view.View diary = activity.findViewById(R.id.layoutDiaryList);
                LinearLayout parent = (LinearLayout) diary.getParent();
                assertTrue(parent.indexOfChild(diary) < parent.indexOfChild(activity.findViewById(R.id.layoutCare)));
            });

            openTab(scenario, R.id.careFragment);
            refreshPet(scenario, petId);
            scenario.onActivity(activity -> new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).complete(routineId));
            assertTrue(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));
            refreshPet(scenario, otherPet);
            assertFalse(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));
            refreshPet(scenario, petId);
            assertTrue(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));

            openTab(scenario, R.id.diaryFragment);
            awaitDiary(scenario, today, petId, title, true);
            awaitDiary(scenario, today, otherPet, title, false);
            awaitDiary(scenario, today, null, title, true);

            openTab(scenario, R.id.careFragment);
            refreshPet(scenario, petId);
            scenario.onActivity(activity -> new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).undo(routineId));
            assertFalse(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));
            openTab(scenario, R.id.diaryFragment);
            awaitDiary(scenario, today, petId, title, false);
        } finally {
            routines.deleteTestRoutine(routineId, petId);
        }
    }

    private void openTab(ActivityScenario<MainActivity> scenario, int tab) {
        scenario.onActivity(activity -> {
            BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigation);
            navigation.setSelectedItemId(tab);
            NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                    .findFragmentById(R.id.nav_host_fragment);
            host.getChildFragmentManager().executePendingTransactions();
        });
    }

    private void refreshPet(ActivityScenario<MainActivity> scenario, String petId) throws InterruptedException {
        awaitReady(scenario);
        scenario.onActivity(activity -> new ViewModelProvider(activity)
                .get(CareScheduleViewModel.class).refresh(petId));
        assertEquals(petId, awaitReady(scenario).petId);
    }

    private void awaitDiary(ActivityScenario<MainActivity> scenario, LocalDate date, String petId,
                            String routineTitle, boolean expected) throws InterruptedException {
        AtomicReference<Boolean> present = new AtomicReference<>();
        for (int attempt = 0; attempt < 200; attempt++) {
            scenario.onActivity(activity -> {
                NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.nav_host_fragment);
                Fragment diary = host.getChildFragmentManager().getPrimaryNavigationFragment();
                if (!(diary instanceof DiaryCalendarFragment)) return;
                DiaryCalendarViewModel model = new ViewModelProvider(diary).get(DiaryCalendarViewModel.class);
                if (!Boolean.FALSE.equals(model.getLoading().getValue()) || model.getPets().getValue().isEmpty()) return;
                model.setPetFilter(petId);
                DayRecord day = model.getMonthRecords().getValue().get(date);
                present.set(day != null && day.getCareItems().stream()
                        .anyMatch(item -> routineTitle.equals(item.getTitle())));
            });
            if (Boolean.valueOf(expected).equals(present.get())) return;
            Thread.sleep(100);
        }
        fail("Calendar routine visibility did not match " + expected + " for " + petId);
    }

    @Test public void routineFormCompleteReloadUndoAndDelete() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        CareRoutineRepository repository = new CareRoutineRepository(context);
        String petId = new CareScheduleRepository(context).ensureTestPet().id;
        String title = "[테스트] 루틴 화면 " + UUID.randomUUID().toString().substring(0, 8);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> ((BottomNavigationView) activity.findViewById(R.id.bottomNavigation))
                    .setSelectedItemId(R.id.careFragment));
            awaitReady(scenario);
            scenario.onActivity(activity -> new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).refresh(petId));
            awaitReady(scenario);
            onView(withId(R.id.care_add_routine)).perform(scrollTo(), click());
            // 빈 이름은 저장하지 않고 입력 오류를 표시해야 합니다.
            onView(withId(R.id.care_routine_save)).perform(click());
            onView(withHint("항목 이름")).check(matches(hasErrorText("이름을 입력해 주세요.")));
            onView(withHint("항목 이름")).perform(scrollTo(), replaceText(title), closeSoftKeyboard());
            onView(withId(R.id.care_routine_save)).perform(click());
            CareScheduleViewModel.State saved = awaitReady(scenario);
            assertNotNull(saved.savedId);
            String routineId = saved.savedId;
            onView(withContentDescription(title + " 1회 완료")).perform(scrollTo(), click());
            assertEquals(1, awaitReady(scenario).records.stream()
                    .filter(row -> routineId.equals(row.routineId)).count());
            scenario.recreate();
            CareScheduleViewModel.State reloaded = awaitReady(scenario);
            assertEquals(1, reloaded.records.stream().filter(row -> routineId.equals(row.routineId)).count());
            onView(withText(startsWith("목표를 채운 케어 ("))).perform(scrollTo(), click());
            onView(withText(title)).perform(scrollTo()).check(matches(isDisplayed()));
            onView(withContentDescription(title + " 오늘 완료 1회 취소")).perform(scrollTo(), click());
            assertFalse(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));

            onView(withContentDescription(title + " 1회 완료")).perform(scrollTo(), click());
            assertTrue(awaitReady(scenario).records.stream().anyMatch(row -> routineId.equals(row.routineId)));
            onView(withContentDescription(title + " 체크리스트 메뉴")).perform(scrollTo(), click());
            onView(withText("삭제")).perform(click());
            onView(withId(android.R.id.button2)).perform(click());
            assertTrue(repository.routines(petId).stream().anyMatch(row -> routineId.equals(row.id)));
            onView(withContentDescription(title + " 체크리스트 메뉴")).perform(scrollTo(), click());
            onView(withText("삭제")).perform(click());
            onView(withId(android.R.id.button1)).perform(click());
            awaitReady(scenario);
            assertFalse(repository.routines(petId).stream().anyMatch(row -> routineId.equals(row.id)));
            assertFalse(repository.records(petId, LocalDate.now()).stream()
                    .anyMatch(row -> routineId.equals(row.routineId)));
            scenario.recreate();
            awaitReady(scenario);
            onView(withText(title)).check(doesNotExist());
        } finally {
            for (CareRoutineRepository.RoutineRow row : repository.routines(petId)) {
                if (title.equals(row.title)) repository.deleteTestRoutine(row.id, petId);
            }
        }
    }

    private CareScheduleViewModel.State awaitReady(ActivityScenario<MainActivity> scenario) throws InterruptedException {
        AtomicReference<CareScheduleViewModel.State> result = new AtomicReference<>();
        for (int attempt = 0; attempt < 200; attempt++) {
            scenario.onActivity(activity -> result.set(new ViewModelProvider(activity)
                    .get(CareScheduleViewModel.class).state().getValue()));
            CareScheduleViewModel.State state = result.get();
            if (!state.busy) {
                assertNull(state.error, state.error);
                return state;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Care database did not finish");
    }
}
