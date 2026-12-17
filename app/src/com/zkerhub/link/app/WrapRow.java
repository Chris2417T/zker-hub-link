package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A row of views that wraps by view, never inside one: each child keeps its own width and goes to the next line when it does not fit (SS12, the Power bar
 * legend). A child wider than the row is measured at the row's width, so its text wraps at a space. The line placement is pure ({@link #lines}).
 */
final class WrapRow extends ViewGroup {
    private final int gap;

    WrapRow(Context context) {
        super(context);
        gap = Ui.dpk(context, Theme.TARGET_GAP_DP);
    }

    /** The line each child goes on, from the child widths: a child starts a new line when it does not fit after the one before it with the gap. */
    static int[] lines(int[] widths, int room, int gap) {
        int[] out = new int[widths.length];
        int line = 0;
        int used = 0;
        for (int i = 0; i < widths.length; i++) {
            int need = used == 0 ? widths[i] : used + gap + widths[i];
            if (used > 0 && need > room) {
                line++;
                used = widths[i];
            } else {
                used = need;
            }
            out[i] = line;
        }
        return out;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int room = MeasureSpec.getSize(widthSpec);
        int n = getChildCount();
        int[] widths = new int[n];
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            v.measure(MeasureSpec.makeMeasureSpec(room, Theme.MEASURE_AT_MOST), MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
            widths[i] = v.getMeasuredWidth();
        }
        int[] at = lines(widths, room, gap);
        int height = 0;
        int lineHeight = 0;
        int line = 0;
        for (int i = 0; i < n; i++) {
            if (at[i] != line) {
                height += lineHeight + gap;
                lineHeight = 0;
                line = at[i];
            }
            lineHeight = Math.max(lineHeight, getChildAt(i).getMeasuredHeight());
        }
        setMeasuredDimension(room, height + lineHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount();
        int[] widths = new int[n];
        for (int i = 0; i < n; i++) {
            widths[i] = getChildAt(i).getMeasuredWidth();
        }
        int[] at = lines(widths, r - l, gap);
        int y = 0;
        int x = 0;
        int line = 0;
        int start = 0;
        for (int i = 0; i <= n; i++) {
            if (i == n || at[i] != line) {
                int h = 0;
                for (int j = start; j < i; j++) {
                    h = Math.max(h, getChildAt(j).getMeasuredHeight());
                }
                x = 0;
                for (int j = start; j < i; j++) {
                    View v = getChildAt(j);
                    int top = y + (h - v.getMeasuredHeight()) / 2;
                    v.layout(x, top, x + v.getMeasuredWidth(), top + v.getMeasuredHeight());
                    x += v.getMeasuredWidth() + gap;
                }
                y += h + gap;
                start = i;
                if (i < n) {
                    line = at[i];
                }
            }
        }
    }
}
