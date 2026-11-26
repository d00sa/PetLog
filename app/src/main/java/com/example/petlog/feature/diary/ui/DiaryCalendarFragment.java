package com.example.petlog.feature.diary.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.petlog.R;
import com.example.petlog.feature.care.ui.CareScheduleViewModel;
import com.example.petlog.feature.walk.ui.WalkRepository;
import com.example.petlog.feature.diary.model.DayDiary;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;
import com.example.petlog.feature.diary.util.DiaryFormatter;
import com.example.petlog.feature.pet.ui.PetViewModel;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 월간 달력 + 선택한 날 카드. 내 반려견이 여럿이면 한 달력에 합쳐 보여주고,
 * 위쪽 필터 칩으로 한 마리만 골라 볼 수 있다. 일기는 하루에 한 편이고, 그 일기에 반려견 태그를 0마리~전부 붙일 수 있다.
 */
public class DiaryCalendarFragment extends Fragment {

    private DiaryCalendarViewModel viewModel;
    private CalendarDayAdapter adapter;

    private TextView tvMonth;
    private View scrollPetFilter;
    private LinearLayout layoutPetFilter;
    private View layoutWalkStats;
    private TextView tvWalkByPet;
    private View layoutCare;
    private TextView tvCareTitle;
    private TextView tvCareList;
    private View btnRouteMap;
    private View btnWriteDiary;
    private TextView tvSelectedDate;
    private TextView tvSelectedSub;
    private LinearLayout layoutDiaryList;
    private View layoutDiaryEmpty;
    private TextView tvDiaryEmptyText;
    private TextView tvWalkDistance;
    private TextView tvWalkTime;
    private TextView tvWalkSteps;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        return inflater.inflate(R.layout.fragment_diary, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnProfile).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_open_account_settings));

        viewModel = new ViewModelProvider(this).get(DiaryCalendarViewModel.class);
        // 화면이 다시 활성화되면 그동안 저장되거나 삭제된 산책 기록을 반영한다.
        WalkRepository.getInstance().getChangedWalkId().observe(
                getViewLifecycleOwner(), id -> viewModel.reload());
        new ViewModelProvider(requireActivity()).get(CareScheduleViewModel.class)
                .changedCareId().observe(getViewLifecycleOwner(), id -> viewModel.reload());
        new ViewModelProvider(requireActivity()).get(PetViewModel.class)
                .deletedPetId().observe(getViewLifecycleOwner(), id -> viewModel.reload());
        bindViews(view);

        // 달력 그리드 (7열)
        adapter = new CalendarDayAdapter(date -> viewModel.selectDate(date));
        RecyclerView rv = view.findViewById(R.id.rvCalendar);
        rv.setLayoutManager(new GridLayoutManager(requireContext(), 7));
        rv.setItemAnimator(null);
        rv.setAdapter(adapter);

        // 월 이동 버튼
        view.findViewById(R.id.btnPrevMonth).setOnClickListener(v -> viewModel.moveMonth(-1));
        view.findViewById(R.id.btnNextMonth).setOnClickListener(v -> viewModel.moveMonth(1));
        // 월 제목을 누르면 오늘로 이동
        tvMonth.setOnClickListener(v -> viewModel.goToToday());

        // 상태가 바뀔 때마다 화면 다시 그리기
        viewModel.getCurrentMonth().observe(getViewLifecycleOwner(), m -> render());
        viewModel.getSelectedDate().observe(getViewLifecycleOwner(), d -> render());
        viewModel.getMonthRecords().observe(getViewLifecycleOwner(), r -> render());
        viewModel.getPets().observe(getViewLifecycleOwner(), p -> {
            renderPetFilter();
            render();
        });
        viewModel.getPetFilter().observe(getViewLifecycleOwner(), f -> {
            renderPetFilter();
            render();
        });

        // 일기 쓰기 (그날 일기가 아직 없을 때만)
        btnWriteDiary.setOnClickListener(v -> openEditor(false));

        // 사진을 누르면 불러온 일기의 모든 사진을 넘겨 보는 팝업
        viewModel.getReadDetail().observe(getViewLifecycleOwner(), detail -> {
            if (detail == null) return;
            showPhotoViewer(detail);
            viewModel.clearReadDetail();
        });

        // 일기 쓰기 화면에서 저장하고 돌아오면 그 날짜를 선택하고 새로고침
        getParentFragmentManager().setFragmentResultListener(DiaryEditorFragment.RESULT_KEY,
                getViewLifecycleOwner(), (key, result) -> {
                    String date = result.getString(DiaryEditorFragment.RESULT_DATE);
                    viewModel.onDiaryChanged(date == null ? null : LocalDate.parse(date));
                });

        // 불러오기 실패 안내 (한 번만 보여주고 비운다)
        viewModel.getError().observe(getViewLifecycleOwner(), message -> {
            if (message == null) return;
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            viewModel.clearError();
        });
    }

    private void bindViews(View v) {
        tvMonth = v.findViewById(R.id.tvMonth);
        scrollPetFilter = v.findViewById(R.id.scrollPetFilter);
        layoutPetFilter = v.findViewById(R.id.layoutPetFilter);
        layoutWalkStats = v.findViewById(R.id.layoutWalkStats);
        tvWalkByPet = v.findViewById(R.id.tvWalkByPet);
        layoutCare = v.findViewById(R.id.layoutCare);
        tvCareTitle = v.findViewById(R.id.tvCareTitle);
        tvCareList = v.findViewById(R.id.tvCareList);
        btnRouteMap = v.findViewById(R.id.btnRouteMap);
        btnWriteDiary = v.findViewById(R.id.btnWriteDiary);
        tvSelectedDate = v.findViewById(R.id.tvSelectedDate);
        tvSelectedSub = v.findViewById(R.id.tvSelectedSub);
        layoutDiaryList = v.findViewById(R.id.layoutDiaryList);
        layoutDiaryEmpty = v.findViewById(R.id.layoutDiaryEmpty);
        tvDiaryEmptyText = v.findViewById(R.id.tvDiaryEmptyText);
        tvWalkDistance = v.findViewById(R.id.tvWalkDistance);
        tvWalkTime = v.findViewById(R.id.tvWalkTime);
        tvWalkSteps = v.findViewById(R.id.tvWalkSteps);
    }

    /** 월/선택 날짜/기록/필터 중 무엇이 바뀌어도 전체를 다시 그린다. */
    private void render() {
        YearMonth month = viewModel.getCurrentMonth().getValue();
        LocalDate selected = viewModel.getSelectedDate().getValue();
        Map<LocalDate, DayRecord> records = viewModel.getMonthRecords().getValue();
        if (month == null || selected == null || records == null) return;
        // 월을 바꾸는 중간에 (새 월, 이전 선택일) 조합이 잠깐 생길 수 있어 건너뛴다.
        if (!YearMonth.from(selected).equals(month)) return;

        tvMonth.setText(DiaryFormatter.monthTitle(month));
        adapter.submit(CalendarMonthBuilder.build(month, records, selected, LocalDate.now()));
        renderSelectedDay(selected, records.get(selected));
    }

    private List<PetInfo> pets() {
        List<PetInfo> list = viewModel.getPets().getValue();
        return list == null ? new ArrayList<PetInfo>() : list;
    }

    /** "전체 | 보리 | 콩이" 필터 칩. 반려견이 한 마리뿐이면 숨긴다. */
    private void renderPetFilter() {
        List<PetInfo> pets = pets();
        scrollPetFilter.setVisibility(pets.size() > 1 ? View.VISIBLE : View.GONE);
        layoutPetFilter.removeAllViews();
        if (pets.size() <= 1) return;

        String filter = viewModel.getPetFilter().getValue();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        TextView all = (TextView) inflater.inflate(R.layout.view_diary_pet_chip, layoutPetFilter, false);
        all.setText(R.string.diary_pet_all);
        PetColors.styleChip(all, requireContext().getColor(R.color.diary_brown), filter == null);
        all.setOnClickListener(v -> viewModel.setPetFilter(null));
        layoutPetFilter.addView(all);

        for (PetInfo pet : pets) {
            TextView chip = (TextView) inflater.inflate(R.layout.view_diary_pet_chip, layoutPetFilter, false);
            chip.setText(pet.getName());
            PetColors.styleChip(chip, PetColors.color(requireContext(), pet.getColorIndex()),
                    pet.getId().equals(filter));
            final String id = pet.getId();
            chip.setOnClickListener(v -> viewModel.setPetFilter(id));
            layoutPetFilter.addView(chip);
        }
    }

    /** 선택한 날 카드: 산책 수치, 케어 요약, 일기 목록(반려견 태그 포함), 일기 쓰기. */
    private void renderSelectedDay(LocalDate date, @Nullable DayRecord record) {
        boolean hasWalk = record != null && record.hasWalk();
        boolean hasCare = record != null && record.hasCare();
        boolean multiPet = pets().size() > 1;

        tvSelectedDate.setText(DiaryFormatter.dayTitle(date, hasWalk));

        // 부제: 첫 산책 시작 시각 (일기 제목은 일기 카드에 나온다)
        String subtitle = record == null ? ""
                : DiaryFormatter.daySubtitle(record.getWalkStart(), null);
        tvSelectedSub.setText(subtitle);
        tvSelectedSub.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);

        // 산책 (여러 반려견이 걸은 날은 합계 + 반려견별 줄)
        layoutWalkStats.setVisibility(hasWalk ? View.VISIBLE : View.GONE);
        tvWalkByPet.setVisibility(View.GONE);
        if (hasWalk) {
            tvWalkDistance.setText(DiaryFormatter.distanceKm(record.getDistanceKm()));
            tvWalkTime.setText(DiaryFormatter.duration(record.getWalkMinutes()));
            tvWalkSteps.setText(record.getSteps() > 0 ? DiaryFormatter.steps(record.getSteps()) : "-");
            if (record.getWalkStats().size() > 1) {
                tvWalkByPet.setText(DiaryFormatter.walkByPet(record.getWalkStats()));
                tvWalkByPet.setVisibility(View.VISIBLE);
            }
        }

        // 케어 (반려견이 여럿이면 이름을 앞에 붙인다)
        layoutCare.setVisibility(hasCare ? View.VISIBLE : View.GONE);
        if (hasCare) {
            tvCareTitle.setText(DiaryFormatter.careTitle(record.getCareItems()));
            tvCareList.setText(DiaryFormatter.careLines(record.getCareItems(), 6, multiPet));
        }

        // 일기: 하루 한 편
        layoutDiaryList.removeAllViews();
        DayDiary diary = record == null ? null : record.getDiary();
        if (diary != null) {
            layoutDiaryList.addView(createEntry(LayoutInflater.from(requireContext()), diary));
        }

        // 일기 쓰기: 그날 일기가 없고, 오늘까지의 날짜일 때만
        boolean canWrite = diary == null && !date.isAfter(LocalDate.now());
        layoutDiaryEmpty.setVisibility(canWrite || diary == null ? View.VISIBLE : View.GONE);
        tvDiaryEmptyText.setVisibility(diary == null ? View.VISIBLE : View.GONE);
        btnWriteDiary.setVisibility(canWrite ? View.VISIBLE : View.GONE);
        ((TextView) btnWriteDiary).setText(R.string.diary_write_label);
        btnRouteMap.setVisibility(View.GONE); // TODO: 산책 담당 팀원의 경로 화면과 연결
    }

    /** 일기 한 편 카드. */
    private View createEntry(LayoutInflater inflater, final DayDiary diary) {
        View item = inflater.inflate(R.layout.item_diary_entry, layoutDiaryList, false);

        // 반려견 태그 (0마리면 숨김)
        View tagScroll = item.findViewById(R.id.scrollEntryTags);
        LinearLayout tagBox = item.findViewById(R.id.layoutEntryTags);
        addTagChips(tagBox, diary.getTags());
        tagScroll.setVisibility(diary.getTags().isEmpty() ? View.GONE : View.VISIBLE);

        TextView title = item.findViewById(R.id.tvEntryTitle);
        title.setText(diary.getTitle() == null ? "" : diary.getTitle());

        ImageView photo = item.findViewById(R.id.ivEntryPhoto);
        View frame = item.findViewById(R.id.frameEntryPhoto);
        if (diary.hasCover()) {
            Glide.with(photo).load(diary.getCoverUri()).centerCrop().into(photo);
            frame.setVisibility(View.VISIBLE);
        } else {
            Glide.with(photo).clear(photo);
            photo.setImageDrawable(null);
            frame.setVisibility(View.GONE);
        }
        // 사진이 여러 장이면 대표 사진 아래에 겹쳐진 사진 카드를 보여주고, 누르면 모든 사진을 넘겨 본다
        boolean stacked = diary.hasCover() && diary.getPhotoCount() > 1;
        item.findViewById(R.id.viewPhotoStack1).setVisibility(stacked ? View.VISIBLE : View.GONE);
        item.findViewById(R.id.viewPhotoStack2).setVisibility(stacked ? View.VISIBLE : View.GONE);
        View cover = item.findViewById(R.id.frameEntryCover);
        FrameLayout.LayoutParams coverLp = (FrameLayout.LayoutParams) cover.getLayoutParams();
        coverLp.bottomMargin = stacked ? (int) (16 * getResources().getDisplayMetrics().density) : 0;
        cover.setLayoutParams(coverLp);
        TextView count = item.findViewById(R.id.tvEntryPhotoCount);
        count.setText(DiaryFormatter.photoCount(diary.getPhotoCount()));
        count.setVisibility(stacked ? View.VISIBLE : View.GONE);
        if (diary.hasCover()) {
            frame.setOnClickListener(v -> viewModel.openDiary(viewModel.getSelectedDate().getValue()));
        } else {
            frame.setOnClickListener(null);
            frame.setClickable(false);
        }

        TextView preview = item.findViewById(R.id.tvEntryPreview);
        preview.setText(diary.getText() == null ? "" : diary.getText());

        item.findViewById(R.id.btnEntryMore).setOnClickListener(v -> showMoreMenu(v, diary));
        return item;
    }

    private void addTagChips(LinearLayout box, List<PetInfo> tags) {
        box.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (PetInfo pet : tags) {
            TextView chip = (TextView) inflater.inflate(R.layout.view_diary_pet_chip, box, false);
            chip.setText(pet.getName());
            PetColors.styleChip(chip, PetColors.color(requireContext(), colorIndexOf(pet.getId(), pet)), true);
            chip.setClickable(false);
            box.addView(chip);
        }
    }

    private int colorIndexOf(@Nullable String petId, PetInfo fallback) {
        for (PetInfo p : pets()) if (p.getId().equals(petId)) return p.getColorIndex();
        return fallback.getColorIndex();
    }

    /**
     * 일기 쓰기/수정 화면으로 이동. 그날 일기가 이미 있으면 그 일기를 고치는 화면이 된다.
     * 새 일기일 때는 달력에서 한 마리만 보고 있었다면 그 아이를 처음 태그해 둔다 (지워도 된다).
     */
    private void openEditor(boolean editing) {
        LocalDate date = viewModel.getSelectedDate().getValue();
        if (date == null) return;
        List<PetInfo> pets = pets();
        if (!editing && pets.isEmpty()) {
            Toast.makeText(requireContext(), "등록된 반려견이 없어요. 반려견을 먼저 등록해 주세요.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (date.isAfter(LocalDate.now())) {
            Toast.makeText(requireContext(), "아직 오지 않은 날의 일기는 쓸 수 없어요.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<String> ids = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        for (PetInfo p : pets) {
            ids.add(p.getId());
            names.add(p.getName());
        }
        ArrayList<String> defaults = new ArrayList<>();
        String filter = viewModel.getPetFilter().getValue();
        if (filter != null) defaults.add(filter);
        Bundle args = new Bundle();
        args.putString(DiaryEditorFragment.ARG_DATE, date.toString());
        args.putString(DiaryEditorFragment.ARG_WALK_PET_ID, filter);
        args.putStringArrayList(DiaryEditorFragment.ARG_PET_IDS, ids);
        args.putStringArrayList(DiaryEditorFragment.ARG_PET_NAMES, names);
        args.putStringArrayList(DiaryEditorFragment.ARG_DEFAULT_TAG_IDS, defaults);
        NavHostFragment.findNavController(this)
                .navigate(R.id.action_diaryFragment_to_diaryEditorFragment, args);
    }

    /** ⋯ 버튼: 수정 / 삭제 */
    private void showMoreMenu(View anchor, final DayDiary diary) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.diary_edit);
        menu.getMenu().add(0, 2, 1, R.string.diary_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                openEditor(true);
            } else {
                confirmDelete(diary);
            }
            return true;
        });
        menu.show();
    }

    private void confirmDelete(final DayDiary diary) {
        if (diary.getDiaryId() == null) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.diary_delete_title)
                .setMessage(R.string.diary_delete_message)
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.diary_delete,
                        (d, w) -> viewModel.deleteDiary(diary.getDiaryId()))
                .show();
    }

    /** 일기에 등록된 모든 사진을 한 장씩 옆으로 넘겨 보는 팝업. */
    private void showPhotoViewer(DiaryDetail detail) {
        final List<String> urls = new ArrayList<>();
        for (DiaryPhoto p : detail.getPhotos()) {
            if (p.getUrl() != null) urls.add(p.getUrl());
        }
        if (urls.isEmpty()) {
            Toast.makeText(requireContext(), "사진을 불러오지 못했어요.", Toast.LENGTH_SHORT).show();
            return;
        }
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_diary_photos, null);
        RecyclerView pager = content.findViewById(R.id.rvPhotoPager);
        final TextView counter = content.findViewById(R.id.tvPhotoPageCounter);
        final LinearLayoutManager lm =
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        pager.setLayoutManager(lm);
        pager.setAdapter(new DiaryPhotoPagerAdapter(urls));
        final PagerSnapHelper snap = new PagerSnapHelper();
        snap.attachToRecyclerView(pager);
        counter.setText("1 / " + urls.size());
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return;
                View v = snap.findSnapView(lm);
                if (v == null) return;
                counter.setText((lm.getPosition(v) + 1) + " / " + urls.size());
            }
        });
        new AlertDialog.Builder(requireContext())
                .setView(content)
                .setNegativeButton(R.string.diary_close, null)
                .show();
    }
}
