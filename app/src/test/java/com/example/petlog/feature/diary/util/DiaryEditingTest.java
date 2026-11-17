package com.example.petlog.feature.diary.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.petlog.feature.diary.model.PhotoSlot;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class DiaryEditingTest {

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }

    // ---- DiaryRules
    @Test
    public void content_limit_is_500() {
        assertEquals(DiaryRules.Problem.NONE, DiaryRules.validate("", repeat('가', 500), 0));
        assertEquals(DiaryRules.Problem.CONTENT_TOO_LONG, DiaryRules.validate("", repeat('가', 501), 0));
    }

    @Test
    public void photos_limit_is_3_and_empty_is_rejected() {
        assertEquals(DiaryRules.Problem.NONE, DiaryRules.validate("", "", 3));
        assertEquals(DiaryRules.Problem.TOO_MANY_PHOTOS, DiaryRules.validate("", "글", 4));
        assertEquals(DiaryRules.Problem.EMPTY, DiaryRules.validate("", "  \n ", 0));
        assertEquals(DiaryRules.Problem.EMPTY, DiaryRules.validate(null, null, 0));
        assertEquals(DiaryRules.Problem.TITLE_TOO_LONG, DiaryRules.validate(repeat('a', 41), "글", 0));
    }

    @Test
    public void title_is_filled_when_blank_and_content_trimmed_at_end() {
        LocalDate d = LocalDate.of(2026, 11, 5);
        assertEquals("11월 5일의 일기", DiaryRules.resolvedTitle("  ", d));
        assertEquals("산책", DiaryRules.resolvedTitle(" 산책 ", d));
        assertEquals("  안녕", DiaryRules.cleanContent("  안녕 \n\n"));
        assertEquals("12/500", DiaryRules.counter(12));
    }

    // ---- PhotoSlots
    private static PhotoSlot local(String f) { return PhotoSlot.local(f); }

    @Test
    public void firstPhotoBecomesCover_andMaxThree() {
        List<PhotoSlot> s = PhotoSlots.empty();
        s = PhotoSlots.add(s, local("a"));
        s = PhotoSlots.add(s, local("b"));
        s = PhotoSlots.add(s, local("c"));
        s = PhotoSlots.add(s, local("d")); // 넘치면 무시
        assertEquals(3, s.size());
        assertEquals(0, PhotoSlots.coverIndex(s));
        assertEquals(0, PhotoSlots.remaining(s));
        assertTrue(s.get(0).isCover());
        assertFalse(s.get(1).isCover());
    }

    @Test
    public void addAll_fillsOnlyRemainingSlots() {
        List<PhotoSlot> s = PhotoSlots.add(PhotoSlots.empty(), local("a"));
        s = PhotoSlots.addAll(s, Arrays.asList(local("b"), local("c"), local("d"), local("e")));
        assertEquals(3, s.size());
        assertEquals("c", s.get(2).getLocalFile());
    }

    @Test
    public void removingCover_movesCoverToFirst_andSetCoverIsExclusive() {
        List<PhotoSlot> s = PhotoSlots.addAll(PhotoSlots.empty(), Arrays.asList(local("a"), local("b"), local("c")));
        s = PhotoSlots.setCover(s, 2);
        assertEquals(2, PhotoSlots.coverIndex(s));
        s = PhotoSlots.remove(s, 2);
        assertEquals(2, s.size());
        assertEquals(0, PhotoSlots.coverIndex(s));
        int covers = 0;
        for (PhotoSlot p : s) if (p.isCover()) covers++;
        assertEquals(1, covers);
        s = PhotoSlots.remove(PhotoSlots.remove(s, 0), 0);
        assertTrue(s.isEmpty());
        assertEquals(-1, PhotoSlots.coverIndex(s));
    }

    // ---- DiaryPlan
    @Test
    public void plan_uploadsNew_keepsExisting_deletesRemoved_andOrdersRows() {
        String pet = "11111111-1111-1111-1111-111111111111";
        LocalDate date = LocalDate.of(2026, 11, 16);
        List<PhotoSlot> slots = new ArrayList<>();
        slots.add(PhotoSlot.existing(pet + "/old1.jpg", "u1", false));
        slots.add(PhotoSlot.local("/cache/n1.jpg").withCover(true));
        AtomicInteger n = new AtomicInteger();
        DiaryPlan plan = DiaryPlan.build(pet, date,
                Arrays.asList(pet + "/old1.jpg", pet + "/old2.jpg"), slots, () -> "id" + n.incrementAndGet());

        assertEquals(1, plan.uploads.size());
        assertEquals(pet + "/2026-11-16/id1.jpg", plan.uploads.get(0).path);
        assertEquals("/cache/n1.jpg", plan.uploads.get(0).localFile);
        assertEquals(Arrays.asList(pet + "/old2.jpg"), plan.deletions);
        assertEquals(2, plan.rows.size());
        assertEquals(0, plan.rows.get(0).sortOrder);
        assertFalse(plan.rows.get(0).cover);
        assertTrue(plan.rows.get(1).cover);
        assertEquals(plan.uploads.get(0).path, plan.coverPath);
        assertTrue(plan.uploads.get(0).path.startsWith(pet + "/")); // 저장소 정책: 첫 폴더가 pet_id
    }

    @Test
    public void plan_noPhotos_clearsCover_andDeletesAll() {
        DiaryPlan plan = DiaryPlan.build("p", LocalDate.of(2026, 1, 1),
                Arrays.asList("p/a.jpg", "p/a.jpg"), new ArrayList<PhotoSlot>(), () -> "x");
        assertEquals(null, plan.coverPath);
        assertTrue(plan.rows.isEmpty());
        assertEquals(1, plan.deletions.size()); // 중복 경로는 한 번만
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_rejectsMoreThanThree() {
        DiaryPlan.build("p", LocalDate.of(2026, 1, 1), new ArrayList<String>(),
                Arrays.asList(local("a"), local("b"), local("c"), local("d")), () -> "x");
    }
}
