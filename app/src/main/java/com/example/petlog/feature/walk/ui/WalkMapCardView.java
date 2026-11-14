package com.example.petlog.feature.walk.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewParent;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.card.MaterialCardView;

public class WalkMapCardView extends MaterialCardView {
    public WalkMapCardView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Keep map gestures inside the map; Android releases interception at gesture end.
        getParent().requestDisallowInterceptTouchEvent(true);
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        // Wheel scrolling belongs to the page, while touch dragging belongs to the map.
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            for (ViewParent parent = getParent(); parent != null; parent = parent.getParent()) {
                if (parent instanceof NestedScrollView) {
                    return ((NestedScrollView) parent).onGenericMotionEvent(event);
                }
            }
        }
        return super.dispatchGenericMotionEvent(event);
    }
}
