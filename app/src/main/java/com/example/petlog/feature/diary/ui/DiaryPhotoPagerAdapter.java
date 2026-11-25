package com.example.petlog.feature.diary.ui;

import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** 일기 사진을 한 장씩 가득 채워 옆으로 넘겨 보는 어댑터 (PagerSnapHelper 와 함께 쓴다). */
public class DiaryPhotoPagerAdapter extends RecyclerView.Adapter<DiaryPhotoPagerAdapter.Holder> {

    private final List<String> urls = new ArrayList<>();

    public DiaryPhotoPagerAdapter(List<String> urls) {
        this.urls.addAll(urls);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ImageView iv = new ImageView(parent.getContext());
        iv.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("일기 사진");
        return new Holder(iv);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Glide.with(h.image).load(urls.get(position)).fitCenter().into(h.image);
    }

    @Override
    public int getItemCount() {
        return urls.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView image;

        Holder(@NonNull ImageView itemView) {
            super(itemView);
            image = itemView;
        }
    }
}
