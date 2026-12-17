package com.zkerhub.link.readings;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A row of buttons that each keep the width of their label and start a new line when the next one does not fit, so a
 * large car text size never pushes a button past the right edge (the same rule as the app's wrapping button row). The gap
 * between buttons, across and down, is {@code TARGET_GAP_DP}.
 */
final class FlowRow extends ViewGroup {
    private final int gap;

    FlowRow(Context context) {
        super(context);
        gap = Math.round(ReadingsLook.TARGET_GAP_DP * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int max = View.MeasureSpec.getSize(widthSpec);
        int x = 0;
        int y = 0;
        int line = 0;
        int widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            measureChild(child, widthSpec, heightSpec);
            int w = child.getMeasuredWidth();
            if (x > 0 && x + w > max) {
                y += line + gap;
                x = 0;
                line = 0;
            }
            x += w + gap;
            line = Math.max(line, child.getMeasuredHeight());
            widest = Math.max(widest, x - gap);
        }
        setMeasuredDimension(resolveSize(widest, widthSpec), resolveSize(y + line, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int max = right - left;
        int x = 0;
        int y = 0;
        int line = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > 0 && x + w > max) {
                y += line + gap;
                x = 0;
                line = 0;
            }
            child.layout(x, y, x + w, y + h);
            x += w + gap;
            line = Math.max(line, h);
        }
    }
}
