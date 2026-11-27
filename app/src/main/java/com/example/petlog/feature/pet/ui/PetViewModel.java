package com.example.petlog.feature.pet.ui;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.petlog.BuildConfig;
import com.example.petlog.R;
import com.example.petlog.feature.pet.data.PetProfile;
import com.example.petlog.feature.pet.data.PetRepository;
import com.example.petlog.feature.pet.data.PetRepository.Error;
import com.example.petlog.feature.walk.ui.WalkRepository;

import com.example.petlog.feature.pet.data.WalkStats;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class PetViewModel extends AndroidViewModel {
    enum Status { LOADING, EMPTY, READY, ERROR }
    enum SaveStatus { IDLE, SAVING, DONE, ERROR, DELETING, DELETED, DELETE_ERROR }


    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final MutableLiveData<SaveStatus> saveStatus = new MutableLiveData<>(SaveStatus.IDLE);
    private final MutableLiveData<PetProfile> selected = new MutableLiveData<>();
    private final MutableLiveData<String> deletedPetId = new MutableLiveData<>();
    private final PetRepository repository;
    private final MutableLiveData<WalkStats> walkStats = new MutableLiveData<>();
    private int walkRequestVersion;
    private boolean monthly;
    private List<PetProfile> profiles = Collections.emptyList();
    private String selectedId;
    private Error loadError;
    private Error saveError;

    public PetViewModel(@NonNull Application application) {
        super(application);
        repository = new PetRepository(application);
    }

    LiveData<Status> status() { return status; }
    LiveData<SaveStatus> saveStatus() { return saveStatus; }
    LiveData<PetProfile> selected() { return selected; }
    public String selectedPetId() { return selectedId; }
    public LiveData<String> deletedPetId() { return deletedPetId; }
    boolean editingBusy() {
        return saveStatus.getValue() == SaveStatus.SAVING || saveStatus.getValue() == SaveStatus.DELETING;
    }
    LiveData<WalkStats> walkStats() { return walkStats; }
    boolean isMonthly() { return monthly; }
    List<PetProfile> profiles() { return profiles; }
    Error loadError() { return loadError; }
    Error saveError() { return saveError; }

    void loadIfNeeded() {
        if (status.getValue() == null) {
            reload();
        }
    }

    void reload() {
        if (status.getValue() == Status.LOADING || editingBusy()) {
            return;
        }
        if (BuildConfig.LOCAL_PREVIEW) {
            showProfiles(profiles);
            return;
        }
        status.setValue(Status.LOADING);
        repository.load(new PetRepository.Result() {
            @Override
            public void onSuccess(List<PetProfile> profiles) {
                showProfiles(profiles);
            }

            @Override
            public void onError(Error error) {
                loadError = error;
                status.setValue(Status.ERROR);
            }
        });
    }

    void prepareEditor() {
        if (!editingBusy()) {
            saveError = null;
            saveStatus.setValue(SaveStatus.IDLE);
        }
    }

    void photoUrl(String petId, String path, Consumer<String> result) {
        if (BuildConfig.LOCAL_PREVIEW) result.accept(path);
        else repository.photoUrl(petId, path, result);
    }

    void save(PetProfile draft, boolean editing, @Nullable Uri photo, @Nullable String photoId, boolean removePhoto) {
        if (editingBusy()) {
            return;
        }
        saveError = null;
        saveStatus.setValue(SaveStatus.SAVING);
        if (BuildConfig.LOCAL_PREVIEW) {
            List<PetProfile> updated = new ArrayList<>(profiles);
            String path = photo != null ? photo.toString() : removePhoto ? null : draft.profileImagePath;
            PetProfile preview = new PetProfile(draft.id, draft.name, draft.species, draft.breed,
                    draft.birthDate, draft.breedSize, draft.weightKg, draft.adoptionDate, path, draft.strideLengthCm);
            if (editing) updated.replaceAll(profile -> profile.id.equals(draft.id) ? preview : profile);
            else updated.add(preview);
            selectedId = draft.id;
            showProfiles(updated);
            saveStatus.setValue(SaveStatus.DONE);
            return;
        }
        repository.save(draft, editing, photo, photoId, removePhoto, new PetRepository.Result() {
            @Override
            public void onSuccess(List<PetProfile> rows) {
                selectedId = draft.id;
                saveStatus.setValue(SaveStatus.DONE);
                reload();
            }

            @Override
            public void onError(Error error) {
                saveError = error;
                saveStatus.setValue(SaveStatus.ERROR);
                if (error == Error.CONFLICT) reload();
            }
        });
    }

    void delete(String petId) {
        if (editingBusy()) return;
        if (WalkRepository.getInstance().hasUnfinishedWalkFor(petId)) {
            saveError = Error.WALK_PENDING;
            saveStatus.setValue(SaveStatus.DELETE_ERROR);
            return;
        }
        saveError = null;
        saveStatus.setValue(SaveStatus.DELETING);
        if (BuildConfig.LOCAL_PREVIEW) {
            onDeleted(petId);
            return;
        }
        repository.delete(petId, new PetRepository.DeleteResult() {
            @Override
            public void onSuccess() {
                onDeleted(petId);
            }

            @Override
            public void onError(Error error) {
                saveError = error;
                saveStatus.setValue(SaveStatus.DELETE_ERROR);
            }
        });
    }

    private void onDeleted(String petId) {
        List<PetProfile> remaining = new ArrayList<>(profiles);
        remaining.removeIf(profile -> petId.equals(profile.id));
        selectedId = null;
        showProfiles(remaining);
        deletedPetId.setValue(petId);
        saveStatus.setValue(SaveStatus.DELETED);
    }

    void select(PetProfile profile) {
        selectedId = profile.id;
        selected.setValue(profile);
        refreshWalkStats();
    }

    void setMonthly(boolean value) {
        if (monthly == value) return;
        monthly = value;
        refreshWalkStats();
    }

    void refreshWalkStats() {
        String petId = selectedId;
        int version = ++walkRequestVersion;
        walkStats.setValue(null);
        if (petId == null) return;
        ZoneId zone = ZoneId.systemDefault();
        WalkStats period = new WalkStats(LocalDate.now(zone), monthly);
        if (BuildConfig.LOCAL_PREVIEW) {
            walkStats.setValue(period);
            return;
        }
        repository.loadWalkStats(petId, period, zone, stats -> {
            if (version == walkRequestVersion && petId.equals(selectedId)) walkStats.setValue(stats);
        });
    }

    private void showProfiles(List<PetProfile> profiles) {
        this.profiles = profiles;
        PetProfile current = profiles.isEmpty() ? null : profiles.get(0);
        for (PetProfile profile : profiles) {
            if (profile.id.equals(selectedId)) {
                current = profile;
                break;
            }
        }
        if (current == null) {
            selectedId = null;
            selected.setValue(null);
        } else {
            select(current);
        }
        status.setValue(current == null ? Status.EMPTY : Status.READY);
    }

    static int messageFor(Error error, boolean saving) {
        switch (error) {
            case NETWORK: return R.string.pet_network_error;
            case SIGN_IN: return R.string.pet_session_error;
            case PHOTO: return R.string.pet_photo_error;
            case CONFLICT: return R.string.pet_photo_conflict;
            default: return saving ? R.string.pet_write_error : R.string.pet_read_error;
        }
    }
}
