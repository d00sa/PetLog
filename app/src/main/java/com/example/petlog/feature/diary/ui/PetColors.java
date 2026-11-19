package com.example.petlog.feature.diary.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.example.petlog.R;

/** 반려견 태그/필터 칩의 색. 반려견 등록 순서(colorIndex)마다 같은 색을 쓴다. */
final class PetColors {

    private static final int[] COLORS = {
            R.color.diary_pet_1, R.color.diary_pet_2, R.color.diary_pet_3,
            R.color.diary_pet_4, R.color.diary_pet_5, R.color.diary_pet_6};

    private PetColors() {}

    static int color(Context context, int colorIndex) {
        return ContextCompat.getColor(context, COLORS[Math.abs(colorIndex) % COLORS.length]);
    }

    /** filled 이면 색 바탕 + 흰 글자(선택/태그), 아니면 기본 흰 바탕. */
    static void styleChip(TextView chip, int color, boolean filled) {
        Context c = chip.getContext();
        if (filled) {
            ViewCompat.setBackgroundTintList(chip, ColorStateList.valueOf(color));
            chip.setTextColor(ContextCompat.getColor(c, R.color.white));
        } else {
            ViewCompat.setBackgroundTintList(chip, null);
            chip.setTextColor(ContextCompat.getColor(c, R.color.diary_text_primary));
        }
    }
}
