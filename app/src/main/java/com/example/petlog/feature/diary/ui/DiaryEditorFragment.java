package com.example.petlog.feature.diary.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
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

import com.bumptech.glide.Glide;
import com.example.petlog.R;
import com.example.petlog.feature.walk.ui.WalkRepository;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.model.PhotoSlot;
import com.example.petlog.feature.diary.util.DiaryFormatter;
import com.example.petlog.feature.diary.util.DiaryRules;
import com.example.petlog.feature.diary.util.PhotoSlots;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 일기 쓰기/수정 화면: 사진 최대 3장(갤러리), 제목, 본문 500자. 저장하면 달력으로 돌아가 새로고침된다. */
public class DiaryEditorFragment extends Fragment {

    /** 달력 화면에 "일기가 바뀌었다"고 알리는 FragmentResult 키. 값: date(yyyy-MM-dd) */
    public static final String RESULT_KEY = "diary_changed";
    public static final String RESULT_DATE = "date";
    public static final String ARG_DATE = "date";
    public static final String ARG_WALK_PET_ID = "walk_pet_id";
    /** 태그로 고를 수 있는 반려견들 (id/이름은 같은 순서, 색은 순서대로 정해진다). */
    public static final String ARG_PET_IDS = "pet_ids";
    public static final String ARG_PET_NAMES = "pet_names";
    /** 새 일기일 때 처음 태그해 둘 반려견 id 들 (없어도 된다). */
    public static final String ARG_DEFAULT_TAG_IDS = "default_tag_ids";

    private DiaryEditorViewModel viewModel;
    private EditText etTitle;
    private EditText etContent;
    private TextView tvContentCounter;
    private TextView tvPhotoCounter;
    private TextView btnSave;
    private LinearLayout layoutSlots;
    private LinearLayout layoutPetTags;
    private View layoutBusy;

    private final ActivityResultLauncher<String> pickImages = registerForActivityResult(
            new ActivityResultContracts.GetMultipleContents(), uris -> {
                if (uris != null && !uris.isEmpty()) viewModel.addPhotos(uris);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_diary_editor, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = requireArguments();
        LocalDate date = LocalDate.parse(args.getString(ARG_DATE));

        List<String> petIds = args.getStringArrayList(ARG_PET_IDS);
        List<String> petNames = args.getStringArrayList(ARG_PET_NAMES);
        List<String> defaults = args.getStringArrayList(ARG_DEFAULT_TAG_IDS);
        List<PetInfo> pets = new ArrayList<>();
        if (petIds != null) {
            for (int i = 0; i < petIds.size(); i++) {
                pets.add(new PetInfo(petIds.get(i),
                        petNames != null && i < petNames.size() ? petNames.get(i) : "", i));
            }
        }

        viewModel = new ViewModelProvider(this).get(DiaryEditorViewModel.class);
        Set<String> defaultTags = new LinkedHashSet<>();
        if (defaults != null) defaultTags.addAll(defaults);
        viewModel.start(pets, date, defaultTags, args.getString(ARG_WALK_PET_ID));
        // 화면이 다시 활성화되면 그동안 저장되거나 삭제된 산책 기록을 반영한다.
        WalkRepository.getInstance().getChangedWalkId().observe(
                getViewLifecycleOwner(), id -> viewModel.refreshWalkSummary());

        etTitle = view.findViewById(R.id.etTitle);
        etContent = view.findViewById(R.id.etContent);
        tvContentCounter = view.findViewById(R.id.tvContentCounter);
        tvPhotoCounter = view.findViewById(R.id.tvPhotoCounter);
        btnSave = view.findViewById(R.id.btnEditorSave);
        layoutSlots = view.findViewById(R.id.layoutPhotoSlots);
        layoutPetTags = view.findViewById(R.id.layoutPetTags);
        layoutBusy = view.findViewById(R.id.layoutBusy);

        ((TextView) view.findViewById(R.id.tvEditorDate)).setText(
                DiaryFormatter.dayTitle(date, false).replace("의 기록", ""));
        updateContentCounter(etContent.length());

        // 입력 → ViewModel (화면을 돌려도 유지)
        etTitle.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) { viewModel.setTitle(s.toString()); }
        });
        etContent.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                viewModel.setContent(s.toString());
                updateContentCounter(s.length());
            }
        });

        view.findViewById(R.id.btnEditorBack).setOnClickListener(v -> requestExit());
        btnSave.setOnClickListener(v -> viewModel.save());
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() { requestExit(); }
                });

        // 상태 관찰
        TextView walkSummary = requireView().findViewById(R.id.tvDiaryWalkSummary);
        viewModel.getWalkSummary().observe(getViewLifecycleOwner(), record -> {
            boolean hasWalk = record != null && record.hasWalk();
            walkSummary.setVisibility(hasWalk ? View.VISIBLE : View.GONE);
            if (hasWalk) {
                walkSummary.setText(getString(R.string.diary_editor_walk_summary,
                        record.getWalkCount(), DiaryFormatter.duration(record.getWalkMinutes()),
                        DiaryFormatter.distanceKm(record.getDistanceKm())));
            }
        });

        viewModel.getLoading().observe(getViewLifecycleOwner(), l -> {
            if (Boolean.FALSE.equals(l) && viewModel.consumeSeedText()) {
                etTitle.setText(viewModel.getTitle());
                etContent.setText(viewModel.getContent());
                ((TextView) requireView().findViewById(R.id.tvEditorTitle)).setText(
                        viewModel.isExisting() ? R.string.diary_editor_title_edit : R.string.diary_editor_title_new);
                renderPetTags(); // 고치는 일기로 확인되면 그 일기의 태그로 칩 상태를 갱신
            }
            updateBusy();
        });
        viewModel.getSaving().observe(getViewLifecycleOwner(), s -> updateBusy());
        viewModel.getProcessingPhotos().observe(getViewLifecycleOwner(), s -> updateBusy());
        viewModel.getSlots().observe(getViewLifecycleOwner(), this::renderSlots);
        viewModel.getSelectedTags().observe(getViewLifecycleOwner(), id -> renderPetTags());
        viewModel.getMessage().observe(getViewLifecycleOwner(), m -> {
            if (m == null) return;
            Toast.makeText(requireContext(), m, Toast.LENGTH_LONG).show();
            viewModel.clearMessage();
        });
        viewModel.getSaved().observe(getViewLifecycleOwner(), saved -> {
            if (saved == null) return;
            Toast.makeText(requireContext(),
                    saved.warning != null ? saved.warning : getString(R.string.diary_saved),
                    Toast.LENGTH_LONG).show();
            Bundle result = new Bundle();
            result.putString(RESULT_DATE, saved.date.toString());
            getParentFragmentManager().setFragmentResult(RESULT_KEY, result);
            NavHostFragment.findNavController(this).popBackStack();
        });
    }

    /** 반려견 태그 칩: 눌러서 켜고 끈다. 하나도 안 켜도 되고, 등록된 반려견 전부를 켜도 된다. */
    private void renderPetTags() {
        layoutPetTags.removeAllViews();
        Set<String> selected = viewModel.getSelectedTags().getValue();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (PetInfo pet : viewModel.getPets()) {
            TextView chip = (TextView) inflater.inflate(R.layout.view_diary_pet_chip, layoutPetTags, false);
            chip.setText(pet.getName());
            boolean on = selected != null && selected.contains(pet.getId());
            PetColors.styleChip(chip, PetColors.color(requireContext(), pet.getColorIndex()), on);
            final String id = pet.getId();
            chip.setOnClickListener(v -> viewModel.toggleTag(id));
            layoutPetTags.addView(chip);
        }
    }

    private void updateBusy() {
        boolean busy = Boolean.TRUE.equals(viewModel.getLoading().getValue())
                || Boolean.TRUE.equals(viewModel.getSaving().getValue())
                || Boolean.TRUE.equals(viewModel.getProcessingPhotos().getValue());
        layoutBusy.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnSave.setEnabled(!busy);
        btnSave.setAlpha(busy ? 0.5f : 1f);
    }

    private void updateContentCounter(int length) {
        tvContentCounter.setText(DiaryRules.counter(length));
        boolean full = length >= DiaryRules.MAX_CONTENT;
        tvContentCounter.setTextColor(requireContext().getColor(
                full ? R.color.diary_error_red : R.color.diary_text_secondary));
    }

    /** 사진 칸을 다시 그린다: 고른 사진들 + (빈 자리가 있으면) 사진 추가 칸. */
    private void renderSlots(List<PhotoSlot> slots) {
        if (slots == null) return;
        tvPhotoCounter.setText(slots.size() + "/" + DiaryRules.MAX_PHOTOS);
        layoutSlots.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        for (int i = 0; i < slots.size(); i++) {
            final int index = i;
            PhotoSlot slot = slots.get(i);
            View item = inflater.inflate(R.layout.view_diary_photo_slot, layoutSlots, false);
            ImageView photo = item.findViewById(R.id.ivSlotPhoto);
            Glide.with(photo).load(slot.displaySource()).centerCrop().into(photo);
            item.findViewById(R.id.tvSlotCover).setVisibility(slot.isCover() ? View.VISIBLE : View.GONE);
            photo.setOnClickListener(v -> viewModel.setCover(index));
            ImageButton remove = item.findViewById(R.id.btnSlotRemove);
            remove.setOnClickListener(v -> viewModel.removePhoto(index));
            layoutSlots.addView(item);
        }

        if (PhotoSlots.remaining(slots) > 0) {
            View add = inflater.inflate(R.layout.view_diary_photo_add, layoutSlots, false);
            ((TextView) add.findViewById(R.id.tvAddCount)).setText(
                    slots.size() + "/" + DiaryRules.MAX_PHOTOS);
            add.setOnClickListener(v -> pickImages.launch("image/*"));
            layoutSlots.addView(add);
        }
    }

    /** 뒤로 가기: 고친 내용이 있으면 한 번 확인한다. */
    private void requestExit() {
        if (Boolean.TRUE.equals(viewModel.getSaving().getValue())) return;
        if (!viewModel.hasUnsavedChanges()) {
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.diary_discard_title)
                .setMessage(R.string.diary_discard_message)
                .setNegativeButton(R.string.diary_discard_keep, null)
                .setPositiveButton(R.string.diary_discard_leave,
                        (d, w) -> NavHostFragment.findNavController(this).popBackStack())
                .show();
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}
    }
}
