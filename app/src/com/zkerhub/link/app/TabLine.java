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
    private final Paint paint = new Paint();
    private final int thick;

    TabLine(Context context, List<? extends View> tabs) {
        super(context);
        this.tabs = tabs;
        thick = Ui.dp(context, Theme.FOLDER_BORDER_DP);
    }

    /** The spans the line covers, as pairs of left and right, for tabs at {@code lefts} and {@code rights} with the open one at {@code open} (-1 for none). */
    static int[] spans(int[] lefts, int[] rights, int open) {
        int n = lefts.length;
        if (n == 0) {
            return new int[0];
        }
        if (open < 0 || open >= n) {
            return new int[] {lefts[0], rights[n - 1]};
        }
        int[] out = new int[4];
        int k = 0;
        if (open > 0) {
            out[k++] = lefts[0];
            out[k++] = lefts[open];
        }
        if (open < n - 1) {
            out[k++] = rights[open];
            out[k++] = rights[n - 1];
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
        paint.setColor(Theme.folderLine);
        int[] spans = spans(lefts, rights, open);
        for (int i = 0; i + 1 < spans.length; i += 2) {
            canvas.drawRect(spans[i], bottom - thick, spans[i + 1], bottom, paint);
        }
    }
}
