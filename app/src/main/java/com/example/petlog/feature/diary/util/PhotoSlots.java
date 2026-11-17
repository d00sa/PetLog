package com.example.petlog.feature.diary.util;

import com.example.petlog.feature.diary.model.PhotoSlot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 편집 화면 사진 칸 조작. 항상 새 목록을 돌려주고 원본은 바꾸지 않는다.
 * 규칙: 최대 3장, 대표 사진은 정확히 1장(사진이 있을 때), 대표를 지우면 맨 앞 사진이 대표가 된다.
 */
public final class PhotoSlots {

    private PhotoSlots() {}

    public static int remaining(List<PhotoSlot> slots) {
        return Math.max(0, DiaryRules.MAX_PHOTOS - slots.size());
    }

    /** 빈 자리가 있을 때만 맨 뒤에 추가. 첫 사진이면 자동으로 대표. */
    public static List<PhotoSlot> add(List<PhotoSlot> slots, PhotoSlot slot) {
        if (slots.size() >= DiaryRules.MAX_PHOTOS) return slots;
        List<PhotoSlot> out = new ArrayList<>(slots);
        out.add(slots.isEmpty() ? slot.withCover(true) : slot.withCover(false));
        return normalizeCover(out);
    }

    public static List<PhotoSlot> remove(List<PhotoSlot> slots, int index) {
        if (index < 0 || index >= slots.size()) return slots;
        List<PhotoSlot> out = new ArrayList<>(slots);
        out.remove(index);
        return normalizeCover(out);
    }

    public static List<PhotoSlot> setCover(List<PhotoSlot> slots, int index) {
        if (index < 0 || index >= slots.size()) return slots;
        List<PhotoSlot> out = new ArrayList<>(slots.size());
        for (int i = 0; i < slots.size(); i++) out.add(slots.get(i).withCover(i == index));
        return out;
    }

    /** 대표가 0장이면 맨 앞, 2장 이상이면 맨 앞의 대표만 남긴다. */
    public static List<PhotoSlot> normalizeCover(List<PhotoSlot> slots) {
        if (slots.isEmpty()) return slots;
        int cover = -1;
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).isCover()) { cover = i; break; }
        }
        if (cover < 0) cover = 0;
        return setCover(slots, cover);
    }

    /** 이미 가진 사진 + 새로 고른 사진을 합쳐 빈 자리만큼만 채운다. */
    public static List<PhotoSlot> addAll(List<PhotoSlot> slots, List<PhotoSlot> picked) {
        List<PhotoSlot> out = slots;
        for (PhotoSlot s : picked) out = add(out, s);
        return out;
    }

    public static int coverIndex(List<PhotoSlot> slots) {
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).isCover()) return i;
        return slots.isEmpty() ? -1 : 0;
    }

    public static List<PhotoSlot> empty() {
        return Collections.emptyList();
    }
}
