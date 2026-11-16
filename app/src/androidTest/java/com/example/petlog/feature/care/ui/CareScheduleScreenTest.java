package com.example.petlog.feature.care.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

public class CareScheduleScreenTest {
    @Test
    public void scheduleFormSavesEditsAndDeletesInDatabase() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        CareScheduleRepository repository = new CareScheduleRepository(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        String petId = repository.ensureTestPet().id;
        String title = "[테스트] 입력화면 " + UUID.randomUUID().toString().substring(0, 8);
        String editedTitle = title + " 수정";
        String editedNotes = "미용 예약 메모";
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
            onView(withText("일정 시간 선택")).perform(scrollTo(), click());
            onView(isAssignableFrom(android.widget.TimePicker.class)).perform(new androidx.test.espresso.ViewAction() {
                @Override public org.hamcrest.Matcher<android.view.View> getConstraints() {
                    return isAssignableFrom(android.widget.TimePicker.class);
                }
                @Override public String getDescription() {
                    return "Set the appointment to 23:59";
                }
                @Override public void perform(androidx.test.espresso.UiController controller, android.view.View view) {
                    android.widget.TimePicker picker = (android.widget.TimePicker) view;
                    picker.setHour(23);
                    picker.setMinute(59);
                }
            });
            onView(withId(android.R.id.button1)).perform(click());
            onView(withId(android.R.id.button1)).perform(click());
            CareScheduleViewModel.State saved = awaitReady(scenario);
            assertNotNull("Form must confirm the saved schedule: " + saved.error, saved.savedId);
            assertTrue(repository.schedules(petId).stream().anyMatch(row -> title.equals(row.title)
                    && row.hasTime && row.instant().atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                    .equals(java.time.LocalTime.of(23, 59))));

            scenario.recreate();
            awaitReady(scenario);
            onView(withText(title)).perform(scrollTo()).check(matches(isDisplayed()));

            onView(withContentDescription(title + " 일정 메뉴")).perform(scrollTo(), click());
            onView(withText("수정")).perform(click());
            onView(withHint("일정 이름")).check(matches(withText(title)));
            onView(withHint("일정 이름")).perform(scrollTo(), replaceText(editedTitle), closeSoftKeyboard());
            onView(withHint("장소 또는 메모 (선택)")).perform(
                    scrollTo(), replaceText(editedNotes), closeSoftKeyboard());
            LocalDate today = LocalDate.now();
            String dateLabel = today.format(DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", Locale.KOREAN));
            onView(withText(dateLabel)).perform(scrollTo(), click());
            LocalDate editedDate = today.plusDays(1);
            onView(isAssignableFrom(android.widget.DatePicker.class)).perform(new androidx.test.espresso.ViewAction() {
                @Override public org.hamcrest.Matcher<android.view.View> getConstraints() {
                    return isAssignableFrom(android.widget.DatePicker.class);
                }

                @Override public String getDescription() {
                    return "Set the schedule date to tomorrow";
                }

                @Override public void perform(androidx.test.espresso.UiController controller, android.view.View view) {
                    ((android.widget.DatePicker) view).updateDate(
                            editedDate.getYear(), editedDate.getMonthValue() - 1, editedDate.getDayOfMonth());
                }
            });
            onView(withId(android.R.id.button1)).perform(click());
            onView(withId(android.R.id.button1)).perform(click());
            awaitReady(scenario);
            assertTrue(repository.schedules(petId).stream().anyMatch(row -> saved.savedId.equals(row.id)
                    && editedTitle.equals(row.title) && editedNotes.equals(row.notes)
                    && editedDate.equals(row.date())));

            scenario.recreate();
            awaitReady(scenario);
            onView(withText(editedTitle)).perform(scrollTo()).check(matches(isDisplayed()));
            onView(withContentDescription(editedTitle + " 일정 메뉴")).perform(scrollTo(), click());
            onView(withText("삭제")).perform(click());
            onView(withId(android.R.id.button2)).perform(click());
            onView(withText(editedTitle)).check(matches(isDisplayed()));
            onView(withContentDescription(editedTitle + " 일정 메뉴")).perform(click());
            onView(withText("삭제")).perform(click());
            onView(withId(android.R.id.button1)).perform(click());
            awaitReady(scenario);
            assertFalse(repository.schedules(petId).stream().anyMatch(row -> saved.savedId.equals(row.id)));

            scenario.recreate();
            awaitReady(scenario);
            onView(withText(editedTitle)).check(doesNotExist());
        } finally {
            // 이 테스트가 만든 고유 제목의 일정만 정리합니다.
            for (ScheduleRow row : repository.schedules(petId)) {
                if (title.equals(row.title) || editedTitle.equals(row.title)) {
                    repository.deleteTestSchedule(row.id, petId);
                }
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
