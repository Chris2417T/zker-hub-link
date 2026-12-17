package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A row of buttons that each keep the width of their label (DECISIONS S79). When the next button does not fit it starts a
 * new line, so a label is never squeezed into a word break. The gap between buttons, across and down, is
 * {@code TARGET_GAP_DP}. Children are added without layout params, so they wrap their content. A setting row (S83) is one of
 * these with the label block first and the control last: with {@link #pushLast()} the control sits at the right when it shares
 * the line with the label, and drops under it when the row is too narrow.
 */
final class ChoiceRow extends ViewGroup {
    private final int gap;
    private boolean pushLast;
    private int stackBelow;
    private int labelMin;
    private int[] planned;
    private int gridMax;

    ChoiceRow(Context context) {
        super(context);
        gap = Ui.dpk(context, Theme.TARGET_GAP_DP);
    }

    /** A row narrower than {@code px} puts its last child under the others, so a label stands above its control (S124b 20). */
    ChoiceRow stackBelow(int px) {
        stackBelow = px;
        return this;
    }

    /** A row whose label block would be under {@code px} beside the control stacks too (F4a): the block never gets a sliver. */
    ChoiceRow labelMin(int px) {
        labelMin = px;
        return this;
    }

    /**
     * The children are laid out as a grid of equal chips (M2): as many columns as hold the widest chip, at most {@code maxColumns}, each chip the same
     * width and none cut or shrunk. Without it the chips keep their own widths and wrap.
     */
    ChoiceRow grid(int maxColumns) {
        gridMax = maxColumns;
        return this;
    }

    /** The columns of a grid {@code width} wide whose widest chip is {@code widest} wide: as many as hold it with the gap, at least 1, at most {@code maxColumns}. */
    static int gridColumns(int width, int widest, int gap, int maxColumns) {
        int fit = (width + gap) / Math.max(1, widest + gap);
        return Math.max(1, Math.min(maxColumns, fit));
    }

    /** The last child goes to the right edge of the line it shares with the one before it. */
    ChoiceRow pushLast() {
        pushLast = true;
        return this;
    }

    /**
     * The whole layout of a row as one pure function of the width it is measured at and its children's sizes (F1a). {@code w[i]} below 0
     * is a hidden child. A row with {@link #pushLast()} stacks its last child under the others when {@code width} is under {@code below},
     * puts it at the right edge when it shares a line, and centres every child on its line; the others start each line at the left and
     * the top. Returns x and y of every child in pairs, then the height, then the widest line.
     */
    static int[] plan(boolean pushLast, int below, int width, int gap, int[] w, int[] h) {
        int n = w.length;
        int last = -1;
        for (int i = 0; i < n; i++) {
            if (w[i] >= 0) {
                last = i;
            }
        }
        boolean stack = pushLast && width < below;
        int[] out = new int[2 * n + 2];
        int[] lineOf = new int[n];
        int[] lineH = new int[n + 1];
        int x = 0;
        int line = 0;
        int widest = 0;
        for (int i = 0; i < n; i++) {
            if (w[i] < 0) {
                continue;
            }
            if (x > 0 && (x + w[i] > width || stack && i == last)) {
                line++;
                x = 0;
            }
            lineOf[i] = line;
            out[2 * i] = pushLast && i == last && x > 0 ? width - w[i] : x;
            x += w[i] + gap;
            widest = Math.max(widest, x - gap);
            lineH[line] = Math.max(lineH[line], h[i]);
        }
        int[] lineY = new int[n + 1];
        for (int l = 1; l <= line; l++) {
            lineY[l] = lineY[l - 1] + lineH[l - 1] + gap;
        }
        for (int i = 0; i < n; i++) {
            if (w[i] >= 0) {
                out[2 * i + 1] = lineY[lineOf[i]] + (pushLast ? (lineH[lineOf[i]] - h[i]) / 2 : 0);
            }
        }
        out[2 * n] = last < 0 ? 0 : lineY[line] + lineH[line];
        out[2 * n + 1] = widest;
        return out;
    }

    /** What the row measures for its plan: the size of a child, {@code {-1, 0}} when it is hidden, when it may be at most {@code atMost} wide. */
    interface Sizer {
        int[] size(int child, int atMost);
    }

    /** The widest the label block of a setting row may be: all the row stacked, else what the control leaves of it (F4a). */
    static int labelMax(boolean pushLast, int below, int width, int gap, int controlWidth) {
        return pushLast && width >= below ? Math.max(0, width - controlWidth - gap) : width;
    }

    /**
     * The row's plan from the sizes its children report: every child is sized at the row's width; a setting row that does not stack then
     * sizes its first child, the label block, again at the room beside the control (so a long sub-text wraps there and never pushes the
     * control down), and stacks instead when that room is under {@code labelMin} (or the block's own width, if less). One decision, made
     * here, and the plan of {@link #plan} is made from it. Same output as {@link #plan}.
     */
    static int[] layout(boolean pushLast, int below, int width, int gap, int labelMin, int n, Sizer sizer) {
        int[] w = new int[n];
        int[] h = new int[n];
        int first = -1;
        int last = -1;
        for (int i = 0; i < n; i++) {
            int[] s = sizer.size(i, width);
            w[i] = s[0];
            h[i] = s[1];
            if (w[i] >= 0) {
                first = first < 0 ? i : first;
                last = i;
            }
        }
        int stackAt = below;
        if (pushLast && width > 0 && last > first && width >= below) {
            int room = labelMax(pushLast, below, width, gap, w[last]);
            if (room < Math.min(w[first], labelMin)) {
                stackAt = width + 1;
            } else {
                int[] s = sizer.size(first, room);
                w[first] = s[0];
                h[first] = s[1];
            }
        }
        return plan(pushLast, stackAt, width, gap, w, h);
    }

    /** The grid plan (M2): every visible chip measured at the one width, in rows of the columns that fit; the same shape of result as {@link #plan}. */
    private void planGrid(int max) {
        int n = getChildCount();
        int widest = 0;
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE) {
                child.measure(View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
                widest = Math.max(widest, child.getMeasuredWidth());
            }
        }
        int cols = gridColumns(max, widest, gap, gridMax);
        int cell = (max - (cols - 1) * gap) / cols;
        int[] out = new int[2 * n + 2];
        int slot = 0;
        int y = 0;
        int lineH = 0;
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            child.measure(View.MeasureSpec.makeMeasureSpec(cell, Theme.MEASURE_EXACTLY), View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
            if (slot > 0 && slot % cols == 0) {
                y += lineH + gap;
                lineH = 0;
            }
            out[2 * i] = (slot % cols) * (cell + gap);
            out[2 * i + 1] = y;
            lineH = Math.max(lineH, child.getMeasuredHeight());
            slot++;
        }
        out[2 * n] = slot == 0 ? 0 : y + lineH;
        out[2 * n + 1] = max;
        planned = out;
        setMeasuredDimension(max, out[2 * n]);
    }

    /** Measures the children and plans the row once, from the width this measure was given; layout only applies that plan. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int max = View.MeasureSpec.getSize(widthSpec);
        if (gridMax > 0 && max > 0) {
            planGrid(max);
        } else {
            planFree(max, widthSpec, heightSpec);
        }
    }

    /** The free-wrapping plan: every chip at its own width. */
    private void planFree(int max, int widthSpec, int heightSpec) {
        int n = getChildCount();
        planned = layout(pushLast, stackBelow, max, gap, labelMin, n, new Sizer() {
            @Override
            public int[] size(int i, int atMost) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    return new int[] {-1, 0};
                }
                measureChild(child, atMost == max ? widthSpec : View.MeasureSpec.makeMeasureSpec(atMost, Theme.MEASURE_AT_MOST), heightSpec);
                return new int[] {child.getMeasuredWidth(), child.getMeasuredHeight()};
            }
        });
        // A setting row fills what it was offered (an unspecified width reads as 0), so measuring it again at that width gives the same plan; the height always holds every line
        boolean fills = pushLast && max > 0;
        setMeasuredDimension(fills ? max : resolveSize(planned[2 * n + 1], widthSpec), planned[2 * n]);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (planned == null || planned.length != 2 * getChildCount() + 2) {
            return;
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE) {
                child.layout(planned[2 * i], planned[2 * i + 1], planned[2 * i] + child.getMeasuredWidth(),
                        planned[2 * i + 1] + child.getMeasuredHeight());
            }
        }
    }
}
