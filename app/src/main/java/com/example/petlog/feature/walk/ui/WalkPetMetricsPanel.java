package com.example.petlog.feature.walk.ui;

import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;

import java.util.function.IntConsumer;

/** 산책 중 수치 패널을 가로로 밀면 다른 반려견의 수치를 표시한다. */
public final class WalkPetMetricsPanel extends LinearLayout {
    private final int touchSlop;
    private int pageCount;
    private int currentPage;
    private IntConsumer renderPage;
    private float downX;
    private float downY;
    private boolean horizontalDrag;

    public WalkPetMetricsPanel(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    void setPages(int count, int initialPage, IntConsumer renderer) {
        pageCount = count;
        currentPage = initialPage;
        renderPage = renderer;
        setFocusable(count > 1);
        refreshPage();
    }

    private void refreshPage() {
        if (pageCount > 0) renderPage.accept(currentPage);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (pageCount < 2) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                horizontalDrag = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dragX = event.getX() - downX;
                float dragY = event.getY() - downY;
                if (!horizontalDrag && Math.abs(dragX) > touchSlop
                        && Math.abs(dragX) > Math.abs(dragY)) {
                    horizontalDrag = true;
                    // 가로로 끄는 것이 확인된 경우에만 부모의 스크롤 개입을 막는다.
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_UP:
                float distanceX = event.getX() - downX;
                float threshold = Math.max(3f * touchSlop, getWidth() * 0.12f);
                if (horizontalDrag && Math.abs(distanceX) >= threshold) {
                    boolean forward = distanceX < 0;
                    if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) forward = !forward;
                    movePage(forward ? 1 : -1);
                } else if (!horizontalDrag) {
                    performClick();
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setScrollable(pageCount > 1);
        if (currentPage > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (currentPage + 1 < pageCount) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return movePage(1);
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return movePage(-1);
        return super.performAccessibilityAction(action, arguments);
    }

    private boolean movePage(int direction) {
        int nextPage = currentPage + direction;
        if (nextPage < 0 || nextPage >= pageCount) return false;
        currentPage = nextPage;
        refreshPage();
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED);
        return true;
    }
}
