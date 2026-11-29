package com.example.petlog.feature.pet.ui;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.petlog.R;
import com.example.petlog.feature.auth.ui.AuthActivity;
import com.example.petlog.feature.pet.data.PetProfile;
import com.example.petlog.feature.pet.data.PetRepository.Error;
import com.example.petlog.feature.pet.ui.PetCatalog.Size;
import com.example.petlog.feature.pet.ui.PetCatalog.Species;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class PetEditorFragment extends Fragment {
    private static final String PET_ID = "pet_id";
    private static final String PHOTO_PATH = "profile_image_path";
    private String petId;
    private String originalPhotoPath;
    private Uri selectedPhoto;
    private String selectedPhotoId;
    private boolean removePhoto;
    private Runnable renderPhoto;
    private final ActivityResultLauncher<String[]> photoPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                selectedPhoto = uri;
                selectedPhotoId = UUID.randomUUID().toString();
                removePhoto = false;
                if (renderPhoto != null) renderPhoto.run();
            });
    private boolean editing;
    private BreedFields breed;
    private PetDateFields birth;
    private PetDateFields adoption;

    public PetEditorFragment() {
        super(R.layout.fragment_pet_editor);
    }

    static Bundle editArguments(PetProfile profile) {
        Bundle args = new Bundle();
        args.putString(PET_ID, profile.id);
        args.putString("name", profile.name);
        args.putString("species", profile.species);
        args.putString("breed", profile.breed);
        args.putString("size", profile.breedSize);
        args.putString("birth", profile.birthDate);
        args.putString("adoption", profile.adoptionDate);
        args.putString(PHOTO_PATH, profile.profileImagePath);
        if (profile.weightKg != null) args.putString("weight", profile.weightKg.stripTrailingZeros().toPlainString());
        if (profile.strideLengthCm != null) args.putString("stride", profile.strideLengthCm.toString());
        return args;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Bundle args = getArguments();
        editing = args != null && args.containsKey(PET_ID);
        if (editing) petId = args.getString(PET_ID);
        // 화면이 재생성되거나 등록을 재시도해도 같은 입력 건의 ID를 사용합니다.
        if (petId == null && state != null) petId = state.getString(PET_ID);
        if (petId == null) petId = UUID.randomUUID().toString();

        originalPhotoPath = editing ? args.getString(PHOTO_PATH) : null;
        if (state != null) {
            String selected = state.getString("selected_photo");
            selectedPhoto = selected == null ? null : Uri.parse(selected);
            selectedPhotoId = state.getString("selected_photo_id");
            removePhoto = state.getBoolean("remove_photo");
        }

        PetViewModel model = new ViewModelProvider(requireActivity()).get(PetViewModel.class);
        ImageView preview = view.findViewById(R.id.petPhotoPreview);
        TextView pickPhoto = view.findViewById(R.id.petPhotoPick);
        View deletePhoto = view.findViewById(R.id.petPhotoRemove);
        renderPhoto = () -> {
            String existing = removePhoto ? null : originalPhotoPath;
            boolean hasPhoto = selectedPhoto != null || existing != null;
            pickPhoto.setText(hasPhoto ? R.string.pet_photo_replace : R.string.pet_photo_choose);
            deletePhoto.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
            PetPhotoView.show(preview, getViewLifecycleOwner(), model, petId, existing, selectedPhoto);
        };
        pickPhoto.setOnClickListener(button -> photoPicker.launch(new String[] {"image/*"}));
        deletePhoto.setOnClickListener(button -> {
            selectedPhoto = null;
            selectedPhotoId = null;
            removePhoto = originalPhotoPath != null;
            renderPhoto.run();
        });
        renderPhoto.run();
        TextInputLayout nameField = view.findViewById(R.id.editPetNameField);
        TextInputLayout weightField = view.findViewById(R.id.editPetWeightField);
        TextInputLayout strideField = view.findViewById(R.id.editPetStrideField);
        if (editing) {
            ((TextView) view.findViewById(R.id.petEditorTitle)).setText(R.string.pet_edit);
            if (state == null) {
                nameField.getEditText().setText(args.getString("name"));
                weightField.getEditText().setText(args.getString("weight"));
                strideField.getEditText().setText(args.getString("stride"));
            }
        }
        breed = new BreedFields(view, state == null ? null : state.getBundle("breed"), editing ? args : null);
        birth = new PetDateFields(view.findViewById(R.id.editPetBirthFields),
                state == null ? null : state.getBundle("birth"), editing ? args.getString("birth") : null);
        adoption = new PetDateFields(view.findViewById(R.id.editPetAdoptionFields),
                state == null ? null : state.getBundle("adoption"), editing ? args.getString("adoption") : null);
        TextView save = view.findViewById(R.id.petSave);
        View cancel = view.findViewById(R.id.petCancel);
        TextView delete = view.findViewById(R.id.petDelete);
        TextView saveError = view.findViewById(R.id.petSaveError);
        delete.setVisibility(editing ? View.VISIBLE : View.GONE);
        if (editing) {
            delete.setOnClickListener(button -> {
                if (model.saveError() == Error.SIGN_IN) {
                    startActivity(new Intent(requireContext(), AuthActivity.class));
                    requireActivity().finish();
                    return;
                }
                AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(getString(R.string.pet_delete_title, args.getString("name")))
                        .setMessage(R.string.pet_delete_message)
                        .setNegativeButton(R.string.pet_cancel, null)
                        .setPositiveButton(R.string.pet_delete_confirm, (confirmed, which) -> model.delete(petId))
                        .show();
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(delete.getCurrentTextColor());
            });
        }

        save.setOnClickListener(button -> {
            if (model.saveError() == Error.SIGN_IN) {
                startActivity(new Intent(requireContext(), AuthActivity.class));
                requireActivity().finish();
                return;
            }
            String name = fieldText(nameField);
            nameField.setError(name.isEmpty() ? getString(R.string.pet_required) : null);
            BigDecimal weight = weightOf(fieldText(weightField));
            weightField.setError(weight == null ? getString(R.string.pet_weight_invalid) : null);
            String strideText = breed.species() == Species.DOG ? fieldText(strideField) : "";
            Integer stride = strideOf(strideText);
            boolean invalidStride = !strideText.isEmpty() && stride == null;
            strideField.setError(invalidStride ? getString(R.string.pet_stride_invalid) : null);
            LocalDate birthday = birth.value();
            LocalDate adoptionDate = adoption.value();

            int formError = 0;
            if (breed.name() == null) {
                formError = R.string.pet_choose_breed;
            } else if (birthday == null || adoptionDate == null) {
                formError = R.string.pet_choose_dates;
            } else if (adoptionDate.isBefore(birthday)) {
                formError = R.string.pet_adoption_before_birth;
            }

            if (formError != 0) {
                saveError.setText(formError);
                saveError.setVisibility(View.VISIBLE);
            } else {
                saveError.setVisibility(View.GONE);
                if (!name.isEmpty() && weight != null && !invalidStride) {
                    PetProfile profile = new PetProfile(petId, name, breed.species().key, breed.name(),
                            birthday.toString(), breed.size().key, weight, adoptionDate.toString(), originalPhotoPath,
                            stride);
                    model.save(profile, editing, selectedPhoto, selectedPhotoId, removePhoto);
                }
            }
        });

        OnBackPressedCallback savingBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                // 저장 결과가 도착할 때까지 등록 화면을 유지합니다.
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), savingBack);
        cancel.setOnClickListener(button -> NavHostFragment.findNavController(this).popBackStack());

        model.saveStatus().observe(getViewLifecycleOwner(), status -> {
            if (status == PetViewModel.SaveStatus.DONE || status == PetViewModel.SaveStatus.DELETED) {
                if (status == PetViewModel.SaveStatus.DELETED) {
                    Toast.makeText(requireContext(), R.string.pet_delete_success, Toast.LENGTH_SHORT).show();
                }
                NavHostFragment.findNavController(this).popBackStack();
                return;
            }
            boolean saving = model.editingBusy();
            savingBack.setEnabled(saving);
            nameField.setEnabled(!saving);
            weightField.setEnabled(!saving);
            strideField.setEnabled(!saving);
            breed.setEnabled(!saving);
            birth.setEnabled(!saving);
            adoption.setEnabled(!saving);
            save.setEnabled(!saving);
            pickPhoto.setEnabled(!saving);
            deletePhoto.setEnabled(!saving);
            delete.setEnabled(!saving);
            cancel.setEnabled(!saving);
            view.findViewById(R.id.petSaving).setVisibility(saving ? View.VISIBLE : View.GONE);
            boolean deleteFailed = status == PetViewModel.SaveStatus.DELETE_ERROR;
            boolean failed = status == PetViewModel.SaveStatus.ERROR || deleteFailed;
            saveError.setVisibility(failed ? View.VISIBLE : View.GONE);
            Error error = failed ? model.saveError() : null;
            if (failed) {
                if (error == Error.WALK_PENDING) saveError.setText(R.string.pet_delete_walk_pending);
                else if (deleteFailed && error == Error.SERVER) saveError.setText(R.string.pet_delete_error);
                else saveError.setText(PetViewModel.messageFor(error, true));
            }
            save.setText(error == Error.SIGN_IN ? R.string.pet_sign_in : R.string.pet_save);
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(PET_ID, petId);
        outState.putString("selected_photo", selectedPhoto == null ? null : selectedPhoto.toString());
        outState.putString("selected_photo_id", selectedPhotoId);
        outState.putBoolean("remove_photo", removePhoto);
        if (breed != null) {
            outState.putBundle("breed", breed.save());
            outState.putBundle("birth", birth.save());
            outState.putBundle("adoption", adoption.save());
        }
    }

    @Override
    public void onDestroyView() {
        renderPhoto = null;
        breed = null;
        birth = null;
        adoption = null;
        super.onDestroyView();
    }

    private static String fieldText(TextInputLayout field) {
        return field.getEditText().getText().toString().trim();
    }

    @Nullable
    private static BigDecimal weightOf(String text) {
        if (!text.matches("[0-9]{0,3}([.,][0-9]{1,2})?")) return null;
        try {
            BigDecimal kg = new BigDecimal(text.replace(',', '.'));
            return kg.signum() > 0 ? kg : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Nullable
    private static Integer strideOf(String text) {
        if (!text.matches("[0-9]+")) return null;
        try {
            int cm = Integer.parseInt(text);
            return cm > 0 ? cm : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private final class BreedFields {
        private final Spinner species;
        private final Spinner size;
        private final Spinner breeds;
        private final View strideGroup;
        private final TextInputLayout strideField;
        private Species displayedSpecies;
        private Size displayedSize;
        private final Species originalSpecies;
        private final String originalBreed;

        BreedFields(View view, @Nullable Bundle state, @Nullable Bundle args) {
            species = view.findViewById(R.id.editPetSpecies);
            size = view.findViewById(R.id.editPetSize);
            breeds = view.findViewById(R.id.editPetBreed);
            strideGroup = view.findViewById(R.id.editPetStrideGroup);
            strideField = view.findViewById(R.id.editPetStrideField);
            originalSpecies = args == null ? null : Species.fromValue(args.getString("species"));
            originalBreed = args == null ? null : args.getString("breed");
            Size originalSize = args == null ? null : PetCatalog.sizeFor(requireContext(),
                    args.getString("size"), args.getString("species"), originalBreed);

            String[] speciesLabels = new String[Species.values().length + 1];
            speciesLabels[0] = getString(R.string.pet_select);
            for (Species value : Species.values()) speciesLabels[value.ordinal() + 1] = getString(value.label);
            PetDateFields.fill(species, speciesLabels, state == null
                    ? (originalSpecies == null ? 0 : originalSpecies.ordinal() + 1) : state.getInt("species"));

            String[] sizeLabels = new String[Size.values().length + 1];
            sizeLabels[0] = getString(R.string.pet_select);
            for (Size value : Size.values()) sizeLabels[value.ordinal() + 1] = getString(value.label);
            PetDateFields.fill(size, sizeLabels, state == null
                    ? (originalSize == null ? 0 : originalSize.ordinal() + 1) : state.getInt("size"));

            refreshBreeds(state == null ? -1 : state.getInt("breed"));
            PetDateFields.onSelection(species, () -> refreshBreeds(0));
            PetDateFields.onSelection(size, () -> refreshBreeds(0));
        }

        @Nullable
        Species species() {
            int position = species.getSelectedItemPosition();
            return position > 0 ? Species.values()[position - 1] : null;
        }

        @Nullable
        Size size() {
            int position = size.getSelectedItemPosition();
            return position > 0 ? Size.values()[position - 1] : null;
        }

        @Nullable
        String name() {
            if (species() == null || size() == null || displayedSpecies != species()
                    || displayedSize != size() || breeds.getSelectedItemPosition() <= 0) return null;
            return (String) breeds.getSelectedItem();
        }

        Bundle save() {
            Bundle state = new Bundle();
            state.putInt("species", species.getSelectedItemPosition());
            state.putInt("size", size.getSelectedItemPosition());
            state.putInt("breed", breeds.getSelectedItemPosition());
            return state;
        }

        void setEnabled(boolean enabled) {
            species.setEnabled(enabled);
            size.setEnabled(enabled && species() != null);
            breeds.setEnabled(size.isEnabled() && size() != null);
        }

        private void refreshBreeds(int selection) {
            Species currentSpecies = species();
            Size currentSize = size();
            boolean dog = currentSpecies == Species.DOG;
            strideGroup.setVisibility(dog ? View.VISIBLE : View.GONE);
            strideField.getEditText().setHint(dog && currentSize != null
                    ? getString(R.string.pet_stride_default, currentSize.defaultDogStrideCm) : null);
            if (!dog) strideField.setError(null);
            if (currentSpecies == null || currentSize == null) {
                PetDateFields.fill(breeds, new String[] {getString(R.string.pet_select)}, 0);
            } else if (displayedSpecies != currentSpecies || displayedSize != currentSize) {
                String other = getString(R.string.pet_other_breed);
                List<String> options = new ArrayList<>();
                options.add(getString(R.string.pet_select));
                options.addAll(Arrays.asList(currentSize.breeds(requireContext(), currentSpecies)));
                // 예전에 직접 입력한 품종도 같은 종류의 프로필을 수정할 때 선택할 수 있게 합니다.
                if (currentSpecies == originalSpecies && originalBreed != null && !originalBreed.trim().isEmpty()
                        && !options.contains(originalBreed) && !other.equals(originalBreed)) {
                    options.add(originalBreed);
                }
                options.add(other);
                int prefilled = selection < 0 ? options.indexOf(originalBreed) : selection;
                PetDateFields.fill(breeds, options.toArray(new String[0]), prefilled);
            }
            displayedSpecies = currentSpecies;
            displayedSize = currentSize;
            setEnabled(species.isEnabled());
        }
    }
}
