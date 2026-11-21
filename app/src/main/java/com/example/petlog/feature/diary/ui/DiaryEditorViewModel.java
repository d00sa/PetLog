package com.example.petlog.feature.diary.ui;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.petlog.BuildConfig;
import com.example.petlog.feature.diary.data.DiaryErrors;
import com.example.petlog.feature.diary.data.DiaryRepository;
import com.example.petlog.feature.diary.data.FakeDiaryRepository;
import com.example.petlog.feature.diary.data.SupabaseDiaryRepository;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.model.PhotoSlot;
import com.example.petlog.feature.diary.model.SaveResult;
import com.example.petlog.feature.diary.util.DiaryRules;
import com.example.petlog.feature.diary.util.PhotoSlots;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 일기 쓰기/수정 화면 상태: 제목, 본문, 사진 칸(최대 3장, 대표 1장), 저장 중 여부.
 * 화면을 돌려도 입력 내용과 고른 사진이 유지되도록 ViewModel 이 들고 있다.
 */
public class DiaryEditorViewModel extends AndroidViewModel {

    /** 저장이 끝났을 때 한 번만 전달하는 결과. */
    public static final class Saved {
        public final LocalDate date;
        public final String warning;

        Saved(LocalDate date, String warning) {
            this.date = date;
            this.warning = warning;
        }
    }

    private final DiaryRepository repository;
    private final ExecutorService photoWorker = Executors.newSingleThreadExecutor();

    private final MutableLiveData<List<PhotoSlot>> slots = new MutableLiveData<>(PhotoSlots.empty());
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> processingPhotos = new MutableLiveData<>(false);
    private final MutableLiveData<String> message = new MutableLiveData<>();
    private final MutableLiveData<Saved> saved = new MutableLiveData<>();
    private final MutableLiveData<Set<String>> selectedTags =
            new MutableLiveData<Set<String>>(new LinkedHashSet<String>());

    private List<PetInfo> pets = new ArrayList<>();
    private Set<String> initialTags = new LinkedHashSet<>();
    private LocalDate date;
    private String walkPetId;
    private String diaryId;
    private boolean existing;
    private boolean started;
    private boolean dirty;
    private String title = "";
    private String content = "";
    private String initialTitle = "";
    private String initialContent = "";
    private boolean loadFailed; // 기존 일기를 확인하지 못했으면 덮어쓰기 사고를 막기 위해 저장하지 않는다
    private boolean seededText; // 화면이 처음 글자를 채웠는지

    public DiaryEditorViewModel(@NonNull Application application) {
        this(application, BuildConfig.LOCAL_PREVIEW
                ? new FakeDiaryRepository()
                : new SupabaseDiaryRepository(application));
    }

    DiaryEditorViewModel(@NonNull Application application, DiaryRepository repository) {
        super(application);
        this.repository = repository;
    }

    /**
     * 화면이 열릴 때 한 번 호출. 이미 시작했으면 (화면 회전) 무시한다.
     * 일기는 하루 한 편이라, 그날 일기가 이미 있으면 그 일기를 고치는 화면이 된다.
     * @param pets 태그로 붙일 수 있는 내 반려견들 (0개 ~ 전부 고를 수 있다)
     * @param defaultTagIds 새 일기일 때 처음 태그해 둘 반려견 (달력에서 한 마리만 보고 있었다면 그 아이)
     */
    public void start(List<PetInfo> pets, LocalDate date, Set<String> defaultTagIds, String walkPetId) {
        if (started) return;
        started = true;
        this.pets = new ArrayList<>(pets);
        this.initialTags = new LinkedHashSet<>(defaultTagIds);
        selectedTags.setValue(new LinkedHashSet<>(initialTags));
        this.date = date;
        this.walkPetId = walkPetId;
        this.diaryId = UUID.randomUUID().toString(); // 새 일기용. 기존 일기가 있으면 아래에서 바뀐다.
        DiaryPhotoProcessor.clearAll(getApplication());
        loading.setValue(true);
        repository.loadDetail(date, walkPetId, new DiaryRepository.Callback<DiaryDetail>() {
            @Override
            public void onSuccess(DiaryDetail d) {
                walkSummary.postValue(d.getWalkSummary());
                if (d.exists()) {
                    existing = true;
                    diaryId = d.getDiaryId();
                    initialTags = new LinkedHashSet<>(d.getTagPetIds());
                    selectedTags.postValue(new LinkedHashSet<>(initialTags));
                    title = d.getTitle();
                    content = d.getContent();
                    List<PhotoSlot> list = new ArrayList<>();
                    for (DiaryPhoto p : d.getPhotos()) {
                        list.add(PhotoSlot.existing(p.getPath(), p.getUrl(), p.isCover()));
                    }
                    slots.postValue(PhotoSlots.normalizeCover(list));
                }
                initialTitle = title;
                initialContent = content;
                loading.postValue(false);
            }

            @Override
            public void onError(Exception e) {
                loadFailed = true;
                message.postValue(DiaryErrors.userMessage(e));
                loading.postValue(false);
            }
        });
    }

    public LiveData<List<PhotoSlot>> getSlots() { return slots; }

    public List<PetInfo> getPets() { return pets; }

    /** 일기에 붙인 반려견 태그 (반려견 id 들, 0개 ~ 전부). */
    public LiveData<Set<String>> getSelectedTags() { return selectedTags; }

    /** 태그를 켜고 끈다. 반려견이 한 마리도 선택되지 않아도(태그 0개) 괜찮다. */
    public void toggleTag(String petId) {
        if (petId == null) return;
        Set<String> next = new LinkedHashSet<>(currentTags());
        if (!next.remove(petId)) next.add(petId);
        selectedTags.setValue(next);
        dirty = true;
    }

    private Set<String> currentTags() {
        Set<String> v = selectedTags.getValue();
        return v == null ? new LinkedHashSet<String>() : v;
    }

    private final MutableLiveData<com.example.petlog.feature.diary.model.DayRecord> walkSummary =
            new MutableLiveData<>();

    public LiveData<com.example.petlog.feature.diary.model.DayRecord> getWalkSummary() {
        return walkSummary;
    }

    public void refreshWalkSummary() {
        if (date == null) return;
        // 작성 중인 제목, 본문, 사진은 유지하고 산책 요약만 갱신한다.
        repository.loadDetail(date, walkPetId, new DiaryRepository.Callback<DiaryDetail>() {
            @Override
            public void onSuccess(DiaryDetail detail) {
                walkSummary.postValue(detail.getWalkSummary());
            }

            @Override
            public void onError(Exception error) {
                message.postValue(DiaryErrors.userMessage(error));
            }
        });
    }

    public LiveData<Boolean> getLoading() { return loading; }

    public LiveData<Boolean> getSaving() { return saving; }

    public LiveData<Boolean> getProcessingPhotos() { return processingPhotos; }

    /** 한 번 보여주고 clearMessage() 로 비운다. */
    public LiveData<String> getMessage() { return message; }

    public void clearMessage() { message.setValue(null); }

    public LiveData<Saved> getSaved() { return saved; }

    public LocalDate getDate() { return date; }

    public boolean isExisting() { return existing; }

    public String getTitle() { return title; }

    public String getContent() { return content; }

    /** 서버에서 불러온 글자를 화면이 한 번만 채우도록 (회전 후 사용자가 고친 글자를 덮어쓰지 않게). */
    public boolean consumeSeedText() {
        if (seededText) return false;
        seededText = true;
        return true;
    }

    public void setTitle(String value) {
        String v = value == null ? "" : value;
        if (!v.equals(title)) dirty = true;
        title = v;
    }

    public void setContent(String value) {
        String v = value == null ? "" : value;
        if (!v.equals(content)) dirty = true;
        content = v;
    }

    /** 저장하지 않은 변경이 있는지 (뒤로 가기 확인용). */
    public boolean hasUnsavedChanges() {
        return dirty || !title.equals(initialTitle) || !content.equals(initialContent)
                || !currentTags().equals(initialTags);
    }

    public int remainingPhotos() {
        return PhotoSlots.remaining(current());
    }

    private List<PhotoSlot> current() {
        List<PhotoSlot> v = slots.getValue();
        return v == null ? PhotoSlots.empty() : v;
    }

    /** 갤러리에서 고른 사진을 줄여서 빈 자리만큼 추가한다. 3장이 넘으면 앞에서부터 채우고 안내한다. */
    public void addPhotos(final List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        final int room = remainingPhotos();
        if (room == 0) {
            message.setValue("사진은 최대 " + DiaryRules.MAX_PHOTOS + "장까지 넣을 수 있어요.");
            return;
        }
        final boolean tooMany = uris.size() > room;
        final List<Uri> take = new ArrayList<>(uris.subList(0, Math.min(room, uris.size())));
        processingPhotos.setValue(true);
        photoWorker.execute(() -> {
            List<PhotoSlot> picked = new ArrayList<>();
            boolean failed = false;
            for (Uri uri : take) {
                try {
                    File f = DiaryPhotoProcessor.compress(getApplication(), uri);
                    picked.add(PhotoSlot.local(f.getAbsolutePath()));
                } catch (Exception e) {
                    failed = true;
                }
            }
            // 처리하는 동안 다른 변경이 있었을 수 있으므로 메인 스레드에서 합친다.
            final boolean failedFinal = failed;
            final boolean over = tooMany;
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            main.post(() -> {
                List<PhotoSlot> before = current();
                List<PhotoSlot> after = PhotoSlots.addAll(before, picked);
                // 합치지 못하고 남은 사진 파일은 지운다.
                for (PhotoSlot p : picked) {
                    boolean used = false;
                    for (PhotoSlot q : after) if (p.getLocalFile().equals(q.getLocalFile())) used = true;
                    if (!used) DiaryPhotoProcessor.deleteQuietly(p.getLocalFile());
                }
                if (after.size() != before.size()) dirty = true;
                slots.setValue(after);
                processingPhotos.setValue(false);
                if (failedFinal) message.setValue("일부 사진을 불러오지 못했어요.");
                else if (over) message.setValue("사진은 최대 " + DiaryRules.MAX_PHOTOS + "장까지라서 앞의 사진만 넣었어요.");
            });
        });
    }

    public void removePhoto(int index) {
        List<PhotoSlot> before = current();
        if (index < 0 || index >= before.size()) return;
        PhotoSlot removed = before.get(index);
        slots.setValue(PhotoSlots.remove(before, index));
        dirty = true;
        if (removed.isNew()) DiaryPhotoProcessor.deleteQuietly(removed.getLocalFile());
    }

    public void setCover(int index) {
        slots.setValue(PhotoSlots.setCover(current(), index));
        dirty = true;
    }

    /** 저장. 입력이 규칙을 어기면 안내 문구만 띄우고 서버에는 보내지 않는다. */
    public void save() {
        if (Boolean.TRUE.equals(saving.getValue()) || Boolean.TRUE.equals(processingPhotos.getValue())
                || Boolean.TRUE.equals(loading.getValue())) return;
        if (pets.isEmpty()) {
            message.setValue("등록된 반려견이 없어요. 반려견을 먼저 등록해 주세요.");
            return;
        }
        if (loadFailed) {
            message.setValue("기존 일기를 확인하지 못해 저장할 수 없어요. 화면을 닫고 다시 열어 주세요.");
            return;
        }
        final List<PhotoSlot> photos = current();
        DiaryRules.Problem problem = DiaryRules.validate(title, content, photos.size());
        switch (problem) {
            case EMPTY:
                message.setValue("글이나 사진을 하나는 넣어 주세요.");
                return;
            case CONTENT_TOO_LONG:
                message.setValue("일기는 " + DiaryRules.MAX_CONTENT + "자까지 쓸 수 있어요.");
                return;
            case TITLE_TOO_LONG:
                message.setValue("제목은 " + DiaryRules.MAX_TITLE + "자까지 쓸 수 있어요.");
                return;
            case TOO_MANY_PHOTOS:
                message.setValue("사진은 최대 " + DiaryRules.MAX_PHOTOS + "장까지 넣을 수 있어요.");
                return;
            default:
                break;
        }
        saving.setValue(true);
        DiaryDraft draft = new DiaryDraft(date, diaryId, existing, new ArrayList<>(currentTags()),
                title, content, photos);
        repository.save(draft, new DiaryRepository.Callback<SaveResult>() {
            @Override
            public void onSuccess(SaveResult result) {
                for (PhotoSlot p : photos) if (p.isNew()) DiaryPhotoProcessor.deleteQuietly(p.getLocalFile());
                dirty = false;
                saving.postValue(false);
                saved.postValue(new Saved(date, result.getWarning()));
            }

            @Override
            public void onError(Exception e) {
                message.postValue(DiaryErrors.saveMessage(e));
                saving.postValue(false);
            }
        });
    }

    /** 화면을 닫을 때 (저장 안 한) 줄여 둔 사진 파일 정리. */
    public void discardPendingFiles() {
        for (PhotoSlot p : current()) if (p.isNew()) DiaryPhotoProcessor.deleteQuietly(p.getLocalFile());
    }

    @Override
    protected void onCleared() {
        discardPendingFiles();
        photoWorker.shutdown();
        repository.close();
    }
}
