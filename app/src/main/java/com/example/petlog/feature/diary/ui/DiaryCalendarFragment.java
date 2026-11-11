package com.example.petlog.feature.diary.ui;

import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.petlog.R;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.MonthSummary;
import com.example.petlog.feature.diary.util.CalendarMonthBuilder;
import com.example.petlog.feature.diary.util.DiaryFormatter;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

public class DiaryCalendarFragment extends Fragment {

    // TODO: 반려견 프로필 연동 후 실제 등록 반려견 이름으로 교체
    private static final String PET_NAME_PLACEHOLDER = "보리";

    private DiaryCalendarViewModel viewModel;
    private CalendarDayAdapter adapter;

    private TextView tvMonth;
    private TextView tvSummaryChip;
    private TextView tvSummaryTitle;
    private TextView tvSummaryDetail;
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
    }

    private void bindViews(View v) {
        tvMonth = v.findViewById(R.id.tvMonth);
        tvSummaryChip = v.findViewById(R.id.tvSummaryChip);
        tvSummaryTitle = v.findViewById(R.id.tvSummaryTitle);
        tvSummaryDetail = v.findViewById(R.id.tvSummaryDetail);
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

    /** 월/선택 날짜/기록 중 무엇이 바뀌어도 전체를 다시 그린다. */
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
        MonthSummary s = MonthSummary.from(month, records);
        int brown = ContextCompat.getColor(requireContext(), R.color.diary_brown);
        int orange = ContextCompat.getColor(requireContext(), R.color.diary_orange);
        int primary = ContextCompat.getColor(requireContext(), R.color.diary_text_primary);

        tvSummaryChip.setText(month.getMonthValue() + "월의 산책 발자국");

        if (s.getWalkCount() == 0) {
            tvSummaryTitle.setText("아직 산책 기록이 없어요");
        } else {
            SpannableStringBuilder title = new SpannableStringBuilder();
            append(title, "이번 달 ", 0, false);
            append(title, PET_NAME_PLACEHOLDER, brown, false);
            append(title, DiaryFormatter.withWaGwa(PET_NAME_PLACEHOLDER)
                    .substring(PET_NAME_PLACEHOLDER.length()) + " ", 0, false);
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
    }

    /** 선택한 날짜 카드. 기록이 있으면 내용, 없으면 "일기 쓰기" 안내를 보여준다. */
    private void renderSelectedDay(LocalDate date, @Nullable DayRecord record) {
        tvSelectedDate.setText(DiaryFormatter.dayTitle(date));
        tvSelectedSub.setVisibility(View.GONE); // TODO: 산책 시작 시각 · 일기 제목 연동

        boolean has = record != null && record.hasAnyRecord();
        layoutDiaryContent.setVisibility(has ? View.VISIBLE : View.GONE);
        layoutDiaryEmpty.setVisibility(has ? View.GONE : View.VISIBLE);
        btnMore.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        if (!has) return;

        // 사진
        if (record.hasPhoto()) {
            ivDiaryPhoto.setImageURI(Uri.parse(record.getPhotoUri())); // TODO: 이미지 로더로 교체
        } else {
            ivDiaryPhoto.setImageDrawable(null);
        }
        tvPhotoCount.setVisibility(View.GONE); // TODO: 사진 개수(1/3) 연동

        // 일기 본문 미리보기
        String text = record.getDiaryText();
        tvDiaryPreview.setText(text == null ? "" : text);

        // 산책 수치 (산책 담당 팀원 데이터)
        tvWalkDistance.setText(record.hasWalk() ? DiaryFormatter.distanceKm(record.getDistanceKm()) : "-");
        tvWalkTime.setText(record.hasWalk() ? DiaryFormatter.duration(record.getWalkMinutes()) : "-");
        tvWalkSteps.setText(record.getSteps() > 0 ? DiaryFormatter.steps(record.getSteps()) : "-");

        // 아직 데이터가 없는 항목은 숨김 (연동 후 보이게 변경)
        tvWalkPlace.setVisibility(View.GONE); // TODO: 산책 장소
        tvMood.setVisibility(View.GONE);      // TODO: 기분
        tvPoop.setVisibility(View.GONE);      // TODO: 배변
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
