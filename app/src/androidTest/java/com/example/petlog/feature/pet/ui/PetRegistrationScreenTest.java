package com.example.petlog.feature.pet.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.view.View;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.navigation.fragment.NavHostFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.BuildConfig;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.feature.walk.ui.WalkRepository;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collections;

@RunWith(AndroidJUnit4.class)
public class PetRegistrationScreenTest {
    @Before
    public void requiresLocalPreview() {
        assumeTrue(BuildConfig.LOCAL_PREVIEW);
    }

    @Test
    public void showsErrorsWithoutRegisteringIncompleteOrInvalidProfile() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            openEditor(screen);
            screen.onActivity(activity -> {
                assertFalse(activity.findViewById(R.id.editPetSize).isEnabled());
                assertFalse(activity.findViewById(R.id.editPetBreed).isEnabled());
                activity.findViewById(R.id.petSave).performClick();
                assertDestination(activity, R.id.petEditorFragment);
                assertFieldError(activity, R.id.editPetNameField, R.string.pet_required);
                assertFieldError(activity, R.id.editPetWeightField, R.string.pet_weight_invalid);
                assertText(activity, R.id.petSaveError, activity.getString(R.string.pet_choose_breed));
            });

            fillProfile(screen, "보리", "0", R.string.pet_species_dog, R.string.pet_size_large, "골든 리트리버");
            screen.onActivity(activity -> {
                activity.findViewById(R.id.petSave).performClick();
                assertDestination(activity, R.id.petEditorFragment);
                assertFieldError(activity, R.id.editPetWeightField, R.string.pet_weight_invalid);
                assertText(activity, R.id.petSaveError, activity.getString(R.string.pet_choose_dates));
            });
            selectDate(screen, R.id.editPetBirthFields, LocalDate.of(2020, 2, 29));
            selectDate(screen, R.id.editPetAdoptionFields, LocalDate.of(2020, 2, 28));
            screen.onActivity(activity -> {
                EditText weight = activity.findViewById(R.id.editPetWeight);
                weight.setText("24.80");
                activity.findViewById(R.id.petSave).performClick();
                assertDestination(activity, R.id.petEditorFragment);
                assertText(activity, R.id.petSaveError, activity.getString(R.string.pet_adoption_before_birth));
                activity.findViewById(R.id.petCancel).performClick();
            });
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertTrue(activity.findViewById(R.id.petEmpty).isShown());
            });
        }
    }

    @Test
    public void strideDefaultsFollowSizeAndCustomValueSurvivesRecreationAndEditing() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            openEditor(screen);
            fillProfile(screen, "보리", "24.80", R.string.pet_species_dog, R.string.pet_size_large, "골든 리트리버");
            assertStrideHint(screen, 90);
            changeSize(screen, R.string.pet_size_small);
            assertStrideHint(screen, 50);
            screen.onActivity(activity -> ((EditText) activity.findViewById(R.id.editPetStride)).setText("83"));
            changeSize(screen, R.string.pet_size_medium);
            screen.onActivity(activity -> assertText(activity, R.id.editPetStride, "83"));
            changeSize(screen, R.string.pet_size_large);
            screen.onActivity(activity -> select(activity.findViewById(R.id.editPetBreed), "골든 리트리버"));
            idle();
            selectDate(screen, R.id.editPetBirthFields, LocalDate.of(2020, 2, 29));
            selectDate(screen, R.id.editPetAdoptionFields, LocalDate.of(2020, 3, 1));
            screen.recreate();

            screen.onActivity(activity -> {
                EditText stride = activity.findViewById(R.id.editPetStride);
                assertEquals("83", stride.getText().toString());
                for (String invalid : new String[] {"0", "-1", "1.5", "2147483648"}) {
                    stride.setText(invalid);
                    activity.findViewById(R.id.petSave).performClick();
                    assertDestination(activity, R.id.petEditorFragment);
                    assertFieldError(activity, R.id.editPetStrideField, R.string.pet_stride_invalid);
                }
                stride.setText("83");
                activity.findViewById(R.id.petSave).performClick();
            });
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertNull(activity.findViewById(R.id.editPetStride));
                activity.findViewById(R.id.petEdit).performClick();
            });
            screen.onActivity(activity -> {
                assertText(activity, R.id.editPetStride, "83");
                ((EditText) activity.findViewById(R.id.editPetStride)).setText("");
                activity.findViewById(R.id.petSave).performClick();
            });
            screen.onActivity(activity -> activity.findViewById(R.id.petEdit).performClick());
            changeSize(screen, R.string.pet_size_medium);
            assertStrideHint(screen, 75);
            screen.onActivity(activity -> {
                assertText(activity, R.id.editPetStride, "");
                select(activity.findViewById(R.id.editPetSpecies), activity.getString(R.string.pet_species_cat));
            });
            idle();
            screen.onActivity(activity -> assertEquals(View.GONE,
                    activity.findViewById(R.id.editPetStrideGroup).getVisibility()));
        }
    }

    private static void changeSize(ActivityScenario<MainActivity> screen, int size) {
        screen.onActivity(activity -> select(activity.findViewById(R.id.editPetSize), activity.getString(size)));
        idle();
    }

    private static void assertStrideHint(ActivityScenario<MainActivity> screen, int cm) {
        screen.onActivity(activity -> {
            EditText stride = activity.findViewById(R.id.editPetStride);
            assertEquals(activity.getString(R.string.pet_stride_default, cm), stride.getHint().toString());
        });
    }

    @Test
    public void registersSwitchesAndDeletesProfiles() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            openEditor(screen);
            screen.onActivity(activity -> assertEquals(View.GONE,
                    activity.findViewById(R.id.petDelete).getVisibility()));
            fillProfile(screen, "보리", "24.80", R.string.pet_species_dog, R.string.pet_size_large, "골든 리트리버");
            selectDate(screen, R.id.editPetBirthFields, LocalDate.of(2020, 2, 29));
            LocalDate adoptionDate = LocalDate.of(2020, 3, 1);
            selectDate(screen, R.id.editPetAdoptionFields, adoptionDate);
            screen.recreate();

            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petEditorFragment);
                assertEquals("골든 리트리버", ((Spinner) activity.findViewById(R.id.editPetBreed)).getSelectedItem());
                activity.findViewById(R.id.petSave).performClick();
            });
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertText(activity, R.id.petHeroName, "보리");
                assertText(activity, R.id.petBreed, "골든 리트리버");
                assertText(activity, R.id.petBreedSize, activity.getString(R.string.pet_size_large));
                assertText(activity, R.id.petBirthDate, "2020년 2월 29일");
                assertText(activity, R.id.petAdoptionDate, "2020년 3월 1일");
                assertText(activity, R.id.petWeight, activity.getString(R.string.pet_weight_value, "24.8"));
                long days = ChronoUnit.DAYS.between(adoptionDate, LocalDate.now()) + 1;
                String duration = days % 365 == 0 ? activity.getString(R.string.pet_year_value, days / 365)
                        : activity.getString(R.string.pet_years_and_days_value, days / 365, days % 365);
                assertText(activity, R.id.petDaysTogether, duration);
            });

            openEditor(screen);
            fillProfile(screen, "라떼", "3.2", R.string.pet_species_cat, R.string.pet_size_small, "싱가푸라");
            selectDate(screen, R.id.editPetBirthFields, LocalDate.of(2021, 3, 10));
            selectDate(screen, R.id.editPetAdoptionFields, LocalDate.of(2021, 4, 15));
            screen.onActivity(activity -> activity.findViewById(R.id.petSave).performClick());
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertText(activity, R.id.petHeroName, "라떼");
                assertText(activity, R.id.petHeroSpecies, activity.getString(R.string.pet_species_cat));
                assertText(activity, R.id.petBreedSize, activity.getString(R.string.pet_size_small));
                ChipGroup choices = activity.findViewById(R.id.petChoices);
                assertEquals(2, choices.getChildCount());
                Chip dog = (Chip) choices.getChildAt(0);
                assertEquals("보리", dog.getText().toString());
                dog.performClick();
                assertTrue(dog.isChecked());
                assertText(activity, R.id.petHeroName, "보리");
            });

            tapDelete(screen);
            onView(withText(R.string.pet_cancel)).inRoot(isDialog()).perform(click());
            screen.onActivity(activity -> assertDestination(activity, R.id.petEditorFragment));

            WalkRepository walks = WalkRepository.getInstance();
            screen.onActivity(activity -> {
                String id = new ViewModelProvider(activity).get(PetViewModel.class).selectedPetId();
                walks.startTimeRecording(Collections.singletonList(id));
            });
            try {
                screen.onActivity(activity -> activity.findViewById(R.id.petDelete).performClick());
                onView(withText(R.string.pet_delete_confirm)).inRoot(isDialog()).perform(click());
                screen.onActivity(activity -> {
                    assertDestination(activity, R.id.petEditorFragment);
                    assertText(activity, R.id.petSaveError, activity.getString(R.string.pet_delete_walk_pending));
                    walks.stopTimeRecording();
                });
                screen.onActivity(activity -> activity.findViewById(R.id.petDelete).performClick());
                onView(withText(R.string.pet_delete_confirm)).inRoot(isDialog()).perform(click());
                screen.onActivity(activity -> assertDestination(activity, R.id.petEditorFragment));
            } finally {
                screen.onActivity(activity -> {
                    walks.stopTimeRecording();
                    walks.discardCompletedRecord();
                });
            }
            screen.onActivity(activity -> activity.findViewById(R.id.petDelete).performClick());
            onView(withText(R.string.pet_delete_confirm)).inRoot(isDialog()).perform(click());
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertText(activity, R.id.petHeroName, "라떼");
            });

            tapDelete(screen);
            onView(withText(R.string.pet_delete_confirm)).inRoot(isDialog()).perform(click());
            screen.onActivity(activity -> {
                assertDestination(activity, R.id.petFragment);
                assertTrue(activity.findViewById(R.id.petEmpty).isShown());
            });
        }
    }

    private static void tapDelete(ActivityScenario<MainActivity> screen) {
        screen.onActivity(activity -> activity.findViewById(R.id.petEdit).performClick());
        screen.onActivity(activity -> assertDestination(activity, R.id.petEditorFragment));
        onView(withId(R.id.petDelete)).perform(scrollTo()).check(matches(isDisplayed())).perform(click());
    }

    private static void openEditor(ActivityScenario<MainActivity> screen) {
        screen.onActivity(activity -> {
            View add = activity.findViewById(R.id.petRegister);
            assertTrue(add.isShown());
            assertTrue(add.isEnabled());
            add.performClick();
        });
        screen.onActivity(activity -> assertDestination(activity, R.id.petEditorFragment));
    }

    private static void fillProfile(ActivityScenario<MainActivity> screen, String name, String weight,
                                    int species, int size, String breed) {
        screen.onActivity(activity -> {
            ((EditText) activity.findViewById(R.id.editPetName)).setText(name);
            ((EditText) activity.findViewById(R.id.editPetWeight)).setText(weight);
            select(activity.findViewById(R.id.editPetSpecies), activity.getString(species));
        });
        idle();
        screen.onActivity(activity -> select(activity.findViewById(R.id.editPetSize), activity.getString(size)));
        idle();
        screen.onActivity(activity -> select(activity.findViewById(R.id.editPetBreed), breed));
        idle();
    }

    private static void selectDate(ActivityScenario<MainActivity> screen, int groupId, LocalDate date) {
        selectDatePart(screen, groupId, R.id.petDateYear, R.string.pet_year_value, date.getYear());
        selectDatePart(screen, groupId, R.id.petDateMonth, R.string.pet_month_value, date.getMonthValue());
        selectDatePart(screen, groupId, R.id.petDateDay, R.string.pet_day_value, date.getDayOfMonth());
    }

    private static void selectDatePart(ActivityScenario<MainActivity> screen, int groupId, int partId,
                                       int format, int value) {
        screen.onActivity(activity -> select(activity.findViewById(groupId).findViewById(partId),
                activity.getString(format, value)));
        idle();
    }

    private static void select(Spinner spinner, String label) {
        assertTrue("Disabled dropdown: " + label, spinner.isEnabled());
        for (int index = 0; index < spinner.getCount(); index++) {
            if (label.equals(spinner.getItemAtPosition(index))) {
                spinner.setSelection(index);
                return;
            }
        }
        throw new AssertionError("Missing dropdown option: " + label);
    }

    private static void idle() {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static void assertDestination(MainActivity activity, int destination) {
        NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        assertEquals(destination, host.getNavController().getCurrentDestination().getId());
    }

    private static void assertFieldError(MainActivity activity, int id, int expected) {
        TextInputLayout field = activity.findViewById(id);
        assertEquals(activity.getString(expected), field.getError());
    }

    private static void assertText(MainActivity activity, int id, String expected) {
        TextView text = activity.findViewById(id);
        assertEquals(expected, text.getText().toString());
    }
}
