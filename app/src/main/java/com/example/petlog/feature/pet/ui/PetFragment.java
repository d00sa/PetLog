package com.example.petlog.feature.pet.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.petlog.R;
import com.example.petlog.feature.auth.ui.AuthActivity;
import com.example.petlog.feature.pet.data.PetProfile;
import com.example.petlog.feature.pet.data.PetRepository.Error;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

public final class PetFragment extends Fragment {
    private PetViewModel model;
    public PetFragment() {
        super(R.layout.fragment_pet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        model = new ViewModelProvider(requireActivity()).get(PetViewModel.class);
        view.findViewById(R.id.petAccountSettings).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_open_account_settings));
        View register = view.findViewById(R.id.petRegister);
        register.setOnClickListener(button -> openEditor(null));
        view.findViewById(R.id.petEdit).setOnClickListener(button -> {
            PetProfile profile = model.selected().getValue();
            if (profile != null) openEditor(PetEditorFragment.editArguments(profile));
        });
        TextView retry = view.findViewById(R.id.petRetry);
        retry.setOnClickListener(button -> {
            if (model.loadError() == Error.SIGN_IN) {
                openSignIn();
            } else {
                model.reload();
            }
        });

        model.selected().observe(getViewLifecycleOwner(), profile -> {
            if (profile != null) {
                showProfile(view, profile);
            }
        });
        TextView walks = view.findViewById(R.id.petWeeklyWalkCount);
        model.weeklyWalks().observe(getViewLifecycleOwner(), count -> {
            walks.setClickable(count == PetViewModel.WALK_COUNT_ERROR);
            if (count == PetViewModel.WALK_COUNT_LOADING) {
                walks.setText(R.string.pet_stat_loading);
            } else if (count == PetViewModel.WALK_COUNT_ERROR) {
                walks.setText(R.string.pet_stat_error);
            } else {
                walks.setText(getString(R.string.pet_walk_count, count));
            }
        });
        walks.setOnClickListener(walkCount -> model.refreshWeeklyWalks());

        model.status().observe(getViewLifecycleOwner(), status -> {
            boolean ready = status == PetViewModel.Status.READY;
            register.setEnabled(ready || status == PetViewModel.Status.EMPTY
                    || (status == PetViewModel.Status.ERROR && model.loadError() != Error.SIGN_IN));
            view.findViewById(R.id.petLoading).setVisibility(status == PetViewModel.Status.LOADING
                    ? View.VISIBLE : View.GONE);
            view.findViewById(R.id.petErrorPanel).setVisibility(status == PetViewModel.Status.ERROR
                    ? View.VISIBLE : View.GONE);
            view.findViewById(R.id.petEmpty).setVisibility(status == PetViewModel.Status.EMPTY
                    ? View.VISIBLE : View.GONE);
            view.findViewById(R.id.petProfile).setVisibility(status == PetViewModel.Status.READY
                    ? View.VISIBLE : View.GONE);

            if (status == PetViewModel.Status.ERROR) {
                ((TextView) view.findViewById(R.id.petLoadError))
                        .setText(PetViewModel.messageFor(model.loadError(), false));
                retry.setText(model.loadError() == Error.SIGN_IN ? R.string.pet_sign_in : R.string.pet_retry);
            } else if (ready) {
                showChoices(view, model);
            }
        });
        model.loadIfNeeded();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (model.status().getValue() == PetViewModel.Status.READY) model.refreshWeeklyWalks();
    }

    private void showChoices(View view, PetViewModel model) {
        HorizontalScrollView scroll = view.findViewById(R.id.petChoiceScroll);
        ChipGroup choices = view.findViewById(R.id.petChoices);
        choices.removeAllViews();

        PetProfile selected = model.selected().getValue();
        for (PetProfile profile : model.profiles()) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_pet_choice, choices, false);
            chip.setId(View.generateViewId());
            chip.setText(profile.name);
            choices.addView(chip);
            if (selected != null && profile.id.equals(selected.id)) {
                choices.check(chip.getId());
                scroll.post(() -> scroll.scrollTo(chip.getLeft(), 0));
            }
            chip.setOnCheckedChangeListener((button, checked) -> {
                if (checked) {
                    model.select(profile);
                }
            });
        }
    }

    private void showProfile(View view, PetProfile profile) {
        ImageView photo = view.findViewById(R.id.petHeroPhoto);
        String path = profile.profileImagePath;
        boolean hasPhoto = path != null && !path.isEmpty();
        photo.setOnClickListener(hasPhoto ? clicked -> openPhoto(profile.id, path) : null);
        photo.setClickable(hasPhoto);
        photo.setFocusable(hasPhoto);
        photo.setImportantForAccessibility(hasPhoto ? View.IMPORTANT_FOR_ACCESSIBILITY_YES
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        photo.setContentDescription(hasPhoto ? getString(R.string.pet_photo_open) : null);
        PetPhotoView.show(photo, getViewLifecycleOwner(), model, profile.id, hasPhoto ? path : null, null);
        LocalDate birthDate = parseProfileDate(profile.birthDate);
        LocalDate adoption = parseProfileDate(profile.adoptionDate);
        PetCatalog.Species category = PetCatalog.Species.fromValue(profile.species);
        String species = category == null ? profile.species : getString(category.label);
        String breed = profile.breed == null || profile.breed.trim().isEmpty()
                ? getString(R.string.pet_missing_value) : profile.breed;

        ((TextView) view.findViewById(R.id.petHeroName)).setText(profile.name);
        ((TextView) view.findViewById(R.id.petHeroSpecies)).setText(species);
        ((TextView) view.findViewById(R.id.petHeroLine))
                .setText(birthDate == null ? breed : getString(R.string.pet_summary, breed, ageText(birthDate)));
        ((TextView) view.findViewById(R.id.petName)).setText(profile.name);
        ((TextView) view.findViewById(R.id.petSpecies)).setText(species);
        ((TextView) view.findViewById(R.id.petBreed)).setText(breed);
        TextView sizeBadge = view.findViewById(R.id.petBreedSize);
        PetCatalog.Size size = PetCatalog.sizeFor(requireContext(), profile.breedSize, profile.species, profile.breed);
        sizeBadge.setVisibility(size == null ? View.GONE : View.VISIBLE);
        if (size != null) sizeBadge.setText(size.label);

        String missing = getString(R.string.pet_missing_value);
        ((TextView) view.findViewById(R.id.petWeight)).setText(profile.weightKg == null ? missing
                : getString(R.string.pet_weight_value, profile.weightKg.stripTrailingZeros().toPlainString()));
        ((TextView) view.findViewById(R.id.petAdoptionDate)).setText(dateText(adoption));
        ((TextView) view.findViewById(R.id.petDaysTogether)).setText(daysTogetherText(adoption));
        ((TextView) view.findViewById(R.id.petBirthDate))
                .setText(dateText(birthDate));
    }

    private String daysTogetherText(@Nullable LocalDate adoption) {
        if (adoption == null) return getString(R.string.pet_missing_value);

        // 입양 당일을 1일로 세고, 365일을 초과하면 365일을 1년으로 환산해 남은 일수와 함께 표시합니다.
        long days = ChronoUnit.DAYS.between(adoption, LocalDate.now()) + 1;
        if (days <= 365) return getString(R.string.pet_days_value, days);

        long years = days / 365;
        long remainingDays = days % 365;
        return remainingDays == 0
                ? getString(R.string.pet_year_value, years)
                : getString(R.string.pet_years_and_days_value, years, remainingDays);
    }

    private String dateText(@Nullable LocalDate date) {
        return date == null ? getString(R.string.pet_missing_value)
                : date.format(DateTimeFormatter.ofPattern("uuuu년 M월 d일"));
    }

    private String ageText(LocalDate birthDate) {
        Period age = Period.between(birthDate, LocalDate.now());
        return age.getYears() == 0
                ? getString(R.string.pet_age_months, age.getMonths())
                : getString(R.string.pet_age, age.getYears(), age.getMonths());
    }

    @Nullable
    private static LocalDate parseProfileDate(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            return date.isAfter(LocalDate.now()) ? null : date;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private void openPhoto(String petId, String path) {
        FragmentManager manager = getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(PetPhotoDialog.TAG) == null) {
            PetPhotoDialog.create(petId, path).showNow(manager, PetPhotoDialog.TAG);
        }
    }

    private void openEditor(@Nullable Bundle arguments) {
        NavController navigation = NavHostFragment.findNavController(this);
        if (navigation.getCurrentDestination() == null
                || navigation.getCurrentDestination().getId() != R.id.petFragment) return;
        model.prepareEditor();
        navigation.navigate(R.id.action_petFragment_to_petEditorFragment, arguments);
    }

    private void openSignIn() {
        startActivity(new Intent(requireContext(), AuthActivity.class));
        requireActivity().finish();
    }
}
