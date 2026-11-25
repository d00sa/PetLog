package com.example.petlog.feature.diary.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.petlog.R;
import com.example.petlog.feature.diary.model.CalendarDayItem;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.util.DiaryFormatter;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 달력 날짜 칸(item_diary_calendar_day) 어댑터. 한 달은 최대 42칸이라 통째로 갈아끼운다. */
public class CalendarDayAdapter extends RecyclerView.Adapter<CalendarDayAdapter.DayViewHolder> {

    public interface OnDayClickListener {
        void onDayClick(LocalDate date);
    }

    private final List<CalendarDayItem> items = new ArrayList<>();
    private final OnDayClickListener listener;

    public CalendarDayAdapter(OnDayClickListener listener) {
        this.listener = listener;
    }

    public void submit(List<CalendarDayItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public DayViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_diary_calendar_day, parent, false);
        return new DayViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull DayViewHolder h, int position) {
        final CalendarDayItem item = items.get(position);
        Context ctx = h.itemView.getContext();
        DayRecord record = item.getRecord();
        boolean hasPhoto = item.hasRecord() && record.hasPhoto();

        // 날짜 숫자
        h.tvDay.setText(String.valueOf(item.getDate().getDayOfMonth()));

        // 숫자 배경: 오늘 = 주황 원, 선택 = 노란 원 (오늘이면서 선택이면 주황 원 + 칸 배경 노랑)
        boolean circle = item.isToday() || item.isSelected();
        if (item.isToday()) {
            h.tvDay.setBackgroundResource(R.drawable.diary_bg_circle_today);
        } else if (item.isSelected()) {
            h.tvDay.setBackgroundResource(R.drawable.diary_bg_circle_selected);
        } else {
            h.tvDay.setBackground(null);
        }

        // 숫자 색: 사진 위 = 흰색(+그림자), 오늘 = 흰색, 그 외 요일/달에 따라
        if (item.isToday()) {
            h.tvDay.setTextColor(ContextCompat.getColor(ctx, R.color.white));
            h.tvDay.setShadowLayer(0, 0, 0, 0);
        } else if (hasPhoto && !circle) {
            h.tvDay.setTextColor(Color.WHITE);
            h.tvDay.setShadowLayer(4f, 0f, 0f, 0xAA000000);
        } else {
            h.tvDay.setTextColor(dayTextColor(ctx, item));
            h.tvDay.setShadowLayer(0, 0, 0, 0);
        }

        // 칸 배경: 기록 있음 = 연분홍, 오늘+선택 = 노랑, 그 외 = 없음
        if (!item.isInCurrentMonth()) {
            h.itemView.setBackground(null);
        } else if (item.isToday() && item.isSelected()) {
            h.itemView.setBackgroundResource(R.drawable.diary_bg_cell_selected);
        } else if (item.hasRecord()) {
            h.itemView.setBackgroundResource(R.drawable.diary_bg_cell);
        } else {
            h.itemView.setBackground(null);
        }

        // 사진 / 발자국 / km 칩
        if (hasPhoto) {
            h.ivDayPhoto.setVisibility(View.VISIBLE);
            // 서명된 https 주소(Supabase Storage)와 앱 내 리소스 주소를 모두 Glide 가 처리한다
            Glide.with(h.ivDayPhoto).load(record.getPhotoUri()).centerCrop().into(h.ivDayPhoto);
        } else {
            h.ivDayPhoto.setVisibility(View.GONE);
            Glide.with(h.ivDayPhoto).clear(h.ivDayPhoto);
            h.ivDayPhoto.setImageDrawable(null);
        }
        // 발자국(ic_pet): 산책 완료 = 주황, 일기 작성 = 파랑 (둘 다 있으면 나란히). 케어만 있는 날은 점으로만 표시.
        boolean hasWalk = item.hasRecord() && record.hasWalk();
        boolean hasDiary = item.hasRecord() && record.hasDiary();
        h.ivMarkWalk.setVisibility(hasWalk ? View.VISIBLE : View.GONE);
        h.ivMarkDiary.setVisibility(hasDiary ? View.VISIBLE : View.GONE);
        h.layoutMarks.setVisibility(hasWalk || hasDiary ? View.VISIBLE : View.GONE);
        // 사진 위에서는 흰 바탕을 깔아 색이 잘 보이게 하고, 거리 칩 위로 올린다.
        h.layoutMarks.setBackgroundResource(hasPhoto ? R.drawable.diary_bg_chip_km : 0);
        FrameLayout.LayoutParams marks = (FrameLayout.LayoutParams) h.layoutMarks.getLayoutParams();
        marks.bottomMargin = (int) ((hasPhoto ? 26 : 12) * ctx.getResources().getDisplayMetrics().density);
        h.layoutMarks.setLayoutParams(marks);
        // 케어 점: 완료한 케어가 하나라도 있으면 진하게, 일정만 남았으면 연하게
        boolean hasCare = item.hasRecord() && record.hasCare();
        h.viewCareDot.setVisibility(hasCare ? View.VISIBLE : View.GONE);
        if (hasCare) h.viewCareDot.setAlpha(record.getCareDoneCount() > 0 ? 1f : 0.45f);
        if (hasPhoto && record.hasWalk()) {
            h.tvKm.setVisibility(View.VISIBLE);
            h.tvKm.setText(DiaryFormatter.distanceChip(record.getDistanceKm()));
        } else {
            h.tvKm.setVisibility(View.GONE);
        }

        h.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onDayClick(item.getDate());
        });
    }

    private int dayTextColor(Context ctx, CalendarDayItem item) {
        if (!item.isInCurrentMonth()) {
            return ContextCompat.getColor(ctx, R.color.diary_other_month_gray);
        }
        DayOfWeek dow = item.getDate().getDayOfWeek();
        if (dow == DayOfWeek.SUNDAY) return ContextCompat.getColor(ctx, R.color.diary_sunday_red);
        if (dow == DayOfWeek.SATURDAY) return ContextCompat.getColor(ctx, R.color.diary_brown);
        return ContextCompat.getColor(ctx, R.color.diary_text_primary);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class DayViewHolder extends RecyclerView.ViewHolder {
        final TextView tvDay;
        final ImageView ivDayPhoto;
        final View layoutMarks;
        final ImageView ivMarkWalk;
        final ImageView ivMarkDiary;
        final TextView tvKm;
        final View viewCareDot;

        DayViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDay = itemView.findViewById(R.id.tvDay);
            ivDayPhoto = itemView.findViewById(R.id.ivDayPhoto);
            layoutMarks = itemView.findViewById(R.id.layoutMarks);
            ivMarkWalk = itemView.findViewById(R.id.ivMarkWalk);
            ivMarkDiary = itemView.findViewById(R.id.ivMarkDiary);
            tvKm = itemView.findViewById(R.id.tvKm);
            viewCareDot = itemView.findViewById(R.id.viewCareDot);
        }
    }
}
