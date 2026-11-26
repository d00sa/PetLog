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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class PetViewModel extends AndroidViewModel {
    enum Status { LOADING, EMPTY, READY, ERROR }
    enum SaveStatus { IDLE, SAVING, DONE, ERROR, DELETING, DELETED, DELETE_ERROR }

    static final int WALK_COUNT_LOADING = -1;
    static final int WALK_COUNT_ERROR = -2;

    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final MutableLiveData<SaveStatus> saveStatus = new MutableLiveData<>(SaveStatus.IDLE);
    private final MutableLiveData<PetProfile> selected = new MutableLiveData<>();
    private final MutableLiveData<String> deletedPetId = new MutableLiveData<>();
    private final PetRepository repository;
    private final MutableLiveData<Integer> weeklyWalks = new MutableLiveData<>(WALK_COUNT_LOADING);
    private int walkRequestVersion;
    private String loadingWalkCountFor;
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
    LiveData<Integer> weeklyWalks() { return weeklyWalks; }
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
        refreshWeeklyWalks();
    }

    void refreshWeeklyWalks() {
        if (selectedId == null || selectedId.equals(loadingWalkCountFor)) return;
        if (BuildConfig.LOCAL_PREVIEW) {
            weeklyWalks.setValue(0);
            return;
        }
        ZoneId zone = ZoneId.systemDefault();
        // 기기 시간대의 월요일 자정을 기준으로 주간 범위를 정한 뒤 서버에 UTC 시각으로 보냅니다.
        LocalDate monday = LocalDate.now(zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        String petId = selectedId;
        int version = ++walkRequestVersion;
        loadingWalkCountFor = petId;
        weeklyWalks.setValue(WALK_COUNT_LOADING);
        repository.countWalks(petId, monday.atStartOfDay(zone).toInstant(),
                monday.plusWeeks(1).atStartOfDay(zone).toInstant(), count -> {
                    // 반려동물을 연속으로 전환할 때 늦게 도착한 이전 응답은 무시합니다.
                    if (version != walkRequestVersion) return;
                    loadingWalkCountFor = null;
                    if (petId.equals(selectedId)) {
                        weeklyWalks.setValue(count == null ? WALK_COUNT_ERROR : count);
                    }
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
