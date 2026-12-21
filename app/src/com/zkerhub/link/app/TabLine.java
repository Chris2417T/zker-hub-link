package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Arrays;
import java.util.List;

/**
 * The one line under the Settings top bar's feature tabs (7 Dec list c): from the first tab's left edge to the last tab's right edge, across the gaps
 * between them, broken only under the open tab so the open tab still flows into the page (U22). The tabs give up their own bottom stroke
 * ({@link Ui#markFeatureTab}), so the segments never show. It reads where the tabs are each time it draws, so a layout change, a hidden title, a
 * narrower tab padding or a new open tab needs only an {@link #invalidate}. It is not a touch target.
 */
final class TabLine extends View {
    private final List<? extends View> tabs;
    private final View after;
    private final View before;
    private final Paint paint = new Paint();
    private final int thick;
    private final int gap;

    TabLine(Context context, List<? extends View> tabs) {
        this(context, tabs, null, null);
    }

    TabLine(Context context, List<? extends View> tabs, View after, View before) {
        super(context);
        this.tabs = tabs;
        this.after = after;
        this.before = before;
        thick = Ui.dp(context, Theme.FOLDER_BORDER_DP);
        gap = Ui.dp(context, Theme.TARGET_GAP_DP);
    }

    /** The spans the line covers, as pairs of left and right, for tabs at {@code lefts} and {@code rights} with the open one at {@code open} (-1 for none). */
    static int[] spans(int[] lefts, int[] rights, int open) {
        if (lefts.length == 0) {
            return new int[0];
        }
        return spans(lefts, rights, open, lefts[0], rights[rights.length - 1]);
    }

    /** As {@link #spans(int[], int[], int)}, extending the line from {@code lineLeft} to {@code lineRight} while keeping the gap under the open tab. */
    static int[] spans(int[] lefts, int[] rights, int open, int lineLeft, int lineRight) {
        int n = lefts.length;
        if (n == 0) {
            return new int[0];
        }
        int start = Math.min(lineLeft, lefts[0]);
        int end = Math.max(lineRight, rights[n - 1]);
        if (open < 0 || open >= n) {
            return new int[] {start, end};
        }
        int[] out = new int[4];
        int k = 0;
        if (start < lefts[open]) {
            out[k++] = start;
            out[k++] = lefts[open];
        }
        if (rights[open] < end) {
            out[k++] = rights[open];
            out[k++] = end;
        }
        return Arrays.copyOf(out, k);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = tabs.size();
        if (n == 0) {
            return;
        }
        int[] lefts = new int[n];
        int[] rights = new int[n];
        int open = -1;
        int bottom = 0;
        for (int i = 0; i < n; i++) {
            View t = tabs.get(i);
            lefts[i] = t.getLeft();
            rights[i] = t.getRight();
            bottom = Math.max(bottom, t.getBottom());
            if (Boolean.TRUE.equals(t.getTag())) {
                open = i;
            }
        }
        int lineLeft = after != null && after.getVisibility() == View.VISIBLE ? after.getRight() + gap : lefts[0];
        int lineRight = before != null && before.getVisibility() == View.VISIBLE ? before.getLeft() - gap : (before != null ? getWidth() : rights[n - 1]);
        paint.setColor(Theme.folderLine);
        int[] spans = spans(lefts, rights, open, lineLeft, lineRight);
        for (int i = 0; i + 1 < spans.length; i += 2) {
            canvas.drawRect(spans[i], bottom - thick, spans[i + 1], bottom, paint);
        }
    }
}
