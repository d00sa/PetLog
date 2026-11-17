package com.example.petlog.feature.diary.ui;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.petlog.R;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.MonthSummary;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;
import com.example.petlog.feature.diary.util.DiaryFormatter;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

public class DiaryCalendarFragment extends Fragment {

    private DiaryCalendarViewModel viewModel;
    private CalendarDayAdapter adapter;

    private TextView tvMonth;
    private TextView tvSummaryChip;
    private TextView tvSummaryTitle;
    private TextView tvSummaryDetail;
    private TextView tvSummaryCare;
    private View layoutWalkStats;
    private View layoutCare;
    private TextView tvCareTitle;
    private TextView tvCareList;
    private View btnReadDiary;
    private View btnRouteMap;
    private View btnWriteDiary;
    private TextView tvSelectedDate;
    private TextView tvSelectedSub;
    private View layoutDiaryContent;
    private View layoutDiaryEmpty;
    private View btnMore;
    private ImageView ivDiaryPhoto;
    private TextView tvPhotoCount;
    private TextView tvWalkPlace;
    private TextView tvDiaryPreview;
    private TextView tvMood;
    private TextView tvPoop;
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

        viewModel = new ViewModelProvider(this).get(DiaryCalendarViewModel.class);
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
        viewModel.getPetName().observe(getViewLifecycleOwner(), n -> render());
        viewModel.getLoading().observe(getViewLifecycleOwner(), l -> render());

        // 일기 쓰기 / 더보기(수정·삭제) / 전문 읽기
        btnWriteDiary.setOnClickListener(v -> openEditor());
        btnMore.setOnClickListener(this::showMoreMenu);
        btnReadDiary.setOnClickListener(v -> {
            LocalDate d = viewModel.getSelectedDate().getValue();
            if (d != null) viewModel.openDiary(d);
        });
        viewModel.getReadDetail().observe(getViewLifecycleOwner(), detail -> {
            if (detail == null) return;
            showReadDialog(detail);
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
        tvSummaryChip = v.findViewById(R.id.tvSummaryChip);
        tvSummaryTitle = v.findViewById(R.id.tvSummaryTitle);
        tvSummaryDetail = v.findViewById(R.id.tvSummaryDetail);
        tvSummaryCare = v.findViewById(R.id.tvSummaryCare);
        layoutWalkStats = v.findViewById(R.id.layoutWalkStats);
        layoutCare = v.findViewById(R.id.layoutCare);
        tvCareTitle = v.findViewById(R.id.tvCareTitle);
        tvCareList = v.findViewById(R.id.tvCareList);
        btnReadDiary = v.findViewById(R.id.btnReadDiary);
        btnRouteMap = v.findViewById(R.id.btnRouteMap);
        btnWriteDiary = v.findViewById(R.id.btnWriteDiary);
        tvSelectedDate = v.findViewById(R.id.tvSelectedDate);
        tvSelectedSub = v.findViewById(R.id.tvSelectedSub);
        layoutDiaryContent = v.findViewById(R.id.layoutDiaryContent);
        layoutDiaryEmpty = v.findViewById(R.id.layoutDiaryEmpty);
        btnMore = v.findViewById(R.id.btnMore);
        ivDiaryPhoto = v.findViewById(R.id.ivDiaryPhoto);
        tvPhotoCount = v.findViewById(R.id.tvPhotoCount);
        tvWalkPlace = v.findViewById(R.id.tvWalkPlace);
        tvDiaryPreview = v.findViewById(R.id.tvDiaryPreview);
        tvMood = v.findViewById(R.id.tvMood);
        tvPoop = v.findViewById(R.id.tvPoop);
        tvWalkDistance = v.findViewById(R.id.tvWalkDistance);
        tvWalkTime = v.findViewById(R.id.tvWalkTime);
        tvWalkSteps = v.findViewById(R.id.tvWalkSteps);
    }

    /** 월/선택 날짜/기록/반려견/로딩 중 무엇이 바뀌어도 전체를 다시 그린다. */
    private void render() {
        YearMonth month = viewModel.getCurrentMonth().getValue();
        LocalDate selected = viewModel.getSelectedDate().getValue();
        Map<LocalDate, DayRecord> records = viewModel.getMonthRecords().getValue();
        if (month == null || selected == null || records == null) return;
        // 월을 바꾸는 중간에 (새 월, 이전 선택일) 조합이 잠깐 생길 수 있어 건너뛴다.
        if (!YearMonth.from(selected).equals(month)) return;

        tvMonth.setText(DiaryFormatter.monthTitle(month));
        adapter.submit(CalendarMonthBuilder.build(month, records, selected, LocalDate.now()));
        renderSummary(month, records);
        renderSelectedDay(selected, records.get(selected));
    }

    /** "이번 달 보리와 24번 산책했어요! / 함께 걸은 총 거리 52.6km · 시간 16시간 40분" */
    private void renderSummary(YearMonth month, Map<LocalDate, DayRecord> records) {
        tvSummaryChip.setText(month.getMonthValue() + "월의 산책 · 케어 기록");

        String pet = viewModel.getPetName().getValue();
        // 저장/삭제 뒤 새로고침 중에는 이전 요약을 그대로 두어 화면이 깜빡이지 않게 한다.
        boolean firstLoad = Boolean.TRUE.equals(viewModel.getLoading().getValue()) && records.isEmpty();
        tvSummaryCare.setVisibility(View.GONE);
        if (firstLoad) {
            tvSummaryTitle.setText("불러오는 중이에요");
            tvSummaryDetail.setText("");
            return;
        }
        if (pet == null || pet.isEmpty()) {
            tvSummaryTitle.setText("등록된 반려견이 없어요");
            tvSummaryDetail.setText("반려견을 먼저 등록해 주세요");
            return;
        }

        MonthSummary s = MonthSummary.from(month, records);
        int brown = ContextCompat.getColor(requireContext(), R.color.diary_brown);
        int orange = ContextCompat.getColor(requireContext(), R.color.diary_orange);
        int primary = ContextCompat.getColor(requireContext(), R.color.diary_text_primary);

        if (s.getWalkCount() == 0) {
            tvSummaryTitle.setText("아직 산책 기록이 없어요");
        } else {
            SpannableStringBuilder title = new SpannableStringBuilder();
            append(title, "이번 달 ", 0, false);
            append(title, pet, brown, false);
            append(title, DiaryFormatter.withWaGwa(pet).substring(pet.length()) + " ", 0, false);
            append(title, s.getWalkCount() + "번", orange, false);
            append(title, " 산책했어요!", 0, false);
            tvSummaryTitle.setText(title);
        }

        SpannableStringBuilder detail = new SpannableStringBuilder();
        append(detail, "함께 걸은 총 거리 ", 0, false);
        append(detail, DiaryFormatter.distanceKm(s.getTotalKm()), primary, true);
        append(detail, " · 시간 ", 0, false);
        append(detail, DiaryFormatter.duration(s.getTotalMinutes()), primary, true);
        tvSummaryDetail.setText(detail);

        String careLine = DiaryFormatter.monthCareLine(s.getCareDoneCount(), s.getDiaryCount());
        tvSummaryCare.setText(careLine);
        tvSummaryCare.setVisibility(careLine.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** 선택한 날짜 카드: 산책 수치, 케어 요약, 일기(있으면 미리보기, 없으면 "일기 쓰기"). */
    private void renderSelectedDay(LocalDate date, @Nullable DayRecord record) {
        boolean hasWalk = record != null && record.hasWalk();
        boolean hasCare = record != null && record.hasCare();
        boolean hasDiary = record != null && record.hasDiary();

        tvSelectedDate.setText(DiaryFormatter.dayTitle(date, hasWalk));

        // 부제: "오후 4:20 · 일기 제목" (첫 산책 시작 시각 + 일기 제목)
        String subtitle = record == null ? ""
                : DiaryFormatter.daySubtitle(record.getWalkStart(), record.getDiaryTitle());
        tvSelectedSub.setText(subtitle);
        tvSelectedSub.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);

        // 산책
        layoutWalkStats.setVisibility(hasWalk ? View.VISIBLE : View.GONE);
        if (hasWalk) {
            tvWalkDistance.setText(DiaryFormatter.distanceKm(record.getDistanceKm()));
            tvWalkTime.setText(DiaryFormatter.duration(record.getWalkMinutes()));
            tvWalkSteps.setText(record.getSteps() > 0 ? DiaryFormatter.steps(record.getSteps()) : "-");
        }

        // 케어
        layoutCare.setVisibility(hasCare ? View.VISIBLE : View.GONE);
        if (hasCare) {
            tvCareTitle.setText(DiaryFormatter.careTitle(record.getCareItems()));
            tvCareList.setText(DiaryFormatter.careLines(record.getCareItems(), 6));
        }

        // 일기
        layoutDiaryContent.setVisibility(hasDiary ? View.VISIBLE : View.GONE);
        layoutDiaryEmpty.setVisibility(hasDiary ? View.GONE : View.VISIBLE);
        btnMore.setVisibility(hasDiary ? View.VISIBLE : View.INVISIBLE);
        btnRouteMap.setVisibility(View.GONE); // TODO: 산책 담당 팀원의 경로 화면과 연결
        if (!hasDiary) return;

        // 대표 사진 (서명된 https 주소 또는 앱 내 리소스 주소 모두 Glide 가 처리)
        if (record.hasPhoto()) {
            Glide.with(ivDiaryPhoto).load(record.getPhotoUri()).centerCrop().into(ivDiaryPhoto);
            ivDiaryPhoto.setVisibility(View.VISIBLE);
        } else {
            Glide.with(ivDiaryPhoto).clear(ivDiaryPhoto);
            ivDiaryPhoto.setImageDrawable(null);
            ivDiaryPhoto.setVisibility(record.getPhotoCount() > 0 ? View.VISIBLE : View.GONE);
        }
        tvPhotoCount.setText(DiaryFormatter.photoCount(record.getPhotoCount()));
        tvPhotoCount.setVisibility(record.getPhotoCount() > 1 ? View.VISIBLE : View.GONE);

        // 일기 본문 미리보기
        String text = record.getDiaryText();
        tvDiaryPreview.setText(text == null ? "" : text);

        // 아직 데이터가 없는 항목은 숨김 (연동 후 보이게 변경)
        tvWalkPlace.setVisibility(View.GONE); // TODO: 산책 장소
        tvMood.setVisibility(View.GONE);      // TODO: 기분
        tvPoop.setVisibility(View.GONE);      // TODO: 배변
    }

    /** 일기 쓰기 화면으로 이동. 선택한 날짜가 미래이거나 반려견이 없으면 안내만 한다. */
    private void openEditor() {
        LocalDate date = viewModel.getSelectedDate().getValue();
        String petId = viewModel.getPetId().getValue();
        if (date == null) return;
        if (petId == null) {
            Toast.makeText(requireContext(), "등록된 반려견이 없어요. 반려견을 먼저 등록해 주세요.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (date.isAfter(LocalDate.now())) {
            Toast.makeText(requireContext(), "아직 오지 않은 날의 일기는 쓸 수 없어요.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Bundle args = new Bundle();
        args.putString(DiaryEditorFragment.ARG_PET_ID, petId);
        args.putString(DiaryEditorFragment.ARG_DATE, date.toString());
        NavHostFragment.findNavController(this)
                .navigate(R.id.action_diaryFragment_to_diaryEditorFragment, args);
    }

    /** ⋯ 버튼: 수정 / 삭제 */
    private void showMoreMenu(View anchor) {
        final LocalDate date = viewModel.getSelectedDate().getValue();
        Map<LocalDate, DayRecord> records = viewModel.getMonthRecords().getValue();
        if (date == null || records == null) return;
        final DayRecord record = records.get(date);
        if (record == null || !record.hasDiary()) return;

        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.diary_edit);
        menu.getMenu().add(0, 2, 1, R.string.diary_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                openEditor();
            } else {
                confirmDelete(record.getDiaryId());
            }
            return true;
        });
        menu.show();
    }

    private void confirmDelete(@Nullable final String diaryId) {
        if (diaryId == null) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.diary_delete_title)
                .setMessage(R.string.diary_delete_message)
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.diary_delete, (d, w) -> viewModel.deleteDiary(diaryId))
                .show();
    }

    /** 일기 전문(제목, 사진 최대 3장, 본문)을 팝업으로 보여준다. */
    private void showReadDialog(final DiaryDetail detail) {
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_diary_read, null);
        ((TextView) content.findViewById(R.id.tvReadDate)).setText(
                DiaryFormatter.dayTitle(detail.getDate(), false).replace("의 기록", ""));
        ((TextView) content.findViewById(R.id.tvReadTitle)).setText(detail.getTitle());
        ((TextView) content.findViewById(R.id.tvReadContent)).setText(detail.getContent());

        LinearLayout photos = content.findViewById(R.id.layoutReadPhotos);
        int height = (int) (200 * getResources().getDisplayMetrics().density);
        int gap = (int) (8 * getResources().getDisplayMetrics().density);
        for (DiaryPhoto p : detail.getPhotos()) {
            if (p.getUrl() == null) continue;
            ImageView iv = new ImageView(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, height);
            lp.bottomMargin = gap;
            iv.setLayoutParams(lp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundResource(R.drawable.diary_bg_photo_rounded);
            iv.setClipToOutline(true);
            iv.setContentDescription("일기 사진");
            Glide.with(iv).load(p.getUrl()).centerCrop().into(iv);
            photos.addView(iv);
        }
        photos.setVisibility(photos.getChildCount() == 0 ? View.GONE : View.VISIBLE);

        new AlertDialog.Builder(requireContext())
                .setView(content)
                .setNegativeButton(R.string.diary_close, null)
                .setPositiveButton(R.string.diary_edit, (d, w) -> openEditor())
                .show();
    }

    private static void append(SpannableStringBuilder sb, String text, int color, boolean bold) {
        int start = sb.length();
        sb.append(text);
        if (color != 0) {
            sb.setSpan(new ForegroundColorSpan(color), start, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (bold) {
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
