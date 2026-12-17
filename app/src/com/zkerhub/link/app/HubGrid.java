package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/**
 * The hub's cards on one grid (D-B, B3): equal columns, one gap across and down, every card in its place from {@link PageFrame#hubPlaces}.
 * A row is as tall as its tallest single-row card; a card over more rows that is taller than they are adds the rest to its first row, so a slim
 * strip in the last row keeps its own height. Every card fills its cells, so edges line up. The plan is one pure function of the width and the
 * cards' own heights; the view only measures, asks it and lays out.
 */
final class HubGrid extends ViewGroup {
    private final int columns;
    private final int gap;
    private final List<int[]> places = new ArrayList<>();
    private int[] planned;

    HubGrid(Context context, int columns) {
        super(context);
        this.columns = columns;
        gap = Ui.dp(context, Theme.SPACE_L_DP);
    }

    /** Puts {@code card} in {@code place}: column, columns, row and rows. */
    void add(View card, int[] place) {
        places.add(place);
        addView(card);
    }

    /** One cell's width: {@code span} columns of the grid {@code width} wide with its gaps. */
    static int cellWidth(int width, int columns, int gap, int span) {
        int column = (width - (columns - 1) * gap) / columns;
        return span * column + (span - 1) * gap;
    }

    /**
     * Where each card goes: x, y, width and height in four ints each, then the height of the grid. {@code natural[i]} is the height card i
     * has at its own width.
     */
    static int[] plan(int[][] places, int columns, int width, int gap, int[] natural) {
        int n = places.length;
        int rows = 0;
        for (int[] p : places) {
            rows = Math.max(rows, p[2] + p[3]);
        }
        int[] rowH = new int[rows];
        for (int i = 0; i < n; i++) {
            if (places[i][3] == 1) {
                rowH[places[i][2]] = Math.max(rowH[places[i][2]], natural[i]);
            }
        }
        for (int i = 0; i < n; i++) {
            int[] p = places[i];
            if (p[3] > 1) {
                int have = (p[3] - 1) * gap;
                for (int r = p[2]; r < p[2] + p[3]; r++) {
                    have += rowH[r];
                }
                if (have < natural[i]) {
                    rowH[p[2]] += natural[i] - have;
                }
            }
        }
        int[] rowY = new int[rows];
        for (int r = 1; r < rows; r++) {
            rowY[r] = rowY[r - 1] + rowH[r - 1] + gap;
        }
        int[] out = new int[4 * n + 1];
        for (int i = 0; i < n; i++) {
            int[] p = places[i];
            int last = p[2] + p[3] - 1;
            out[4 * i] = p[0] * (cellWidth(width, columns, gap, 1) + gap);
            out[4 * i + 1] = rowY[p[2]];
            out[4 * i + 2] = cellWidth(width, columns, gap, p[1]);
            out[4 * i + 3] = rowY[last] + rowH[last] - rowY[p[2]];
        }
        out[4 * n] = rows == 0 ? 0 : rowY[rows - 1] + rowH[rows - 1];
        return out;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = View.MeasureSpec.getSize(widthSpec);
        int n = getChildCount();
        int[][] at = places.toArray(new int[0][]);
        if (at.length != n) {
            setMeasuredDimension(width, 0);
            return;
        }
        int[] natural = new int[n];
        for (int i = 0; i < n; i++) {
            View card = getChildAt(i);
            card.measure(View.MeasureSpec.makeMeasureSpec(cellWidth(width, columns, gap, at[i][1]), Theme.MEASURE_EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
            natural[i] = card.getMeasuredHeight();
        }
        planned = plan(at, columns, width, gap, natural);
        for (int i = 0; i < n; i++) {
            getChildAt(i).measure(View.MeasureSpec.makeMeasureSpec(planned[4 * i + 2], Theme.MEASURE_EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(planned[4 * i + 3], Theme.MEASURE_EXACTLY));
        }
        setMeasuredDimension(width, planned[4 * n]);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (planned == null || planned.length != 4 * getChildCount() + 1) {
            return;
        }
        for (int i = 0; i < getChildCount(); i++) {
            int x = planned[4 * i];
            int y = planned[4 * i + 1];
            getChildAt(i).layout(x, y, x + planned[4 * i + 2], y + planned[4 * i + 3]);
        }
    }
}
