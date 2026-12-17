package com.zkerhub.link.app;

/**
 * The whole layout of a card of slider rows as one pure function of its width and the sizes of its parts (F4, L3): the label, minus, the
 * track, plus and the value of each row. Side by side, the five parts share columns, the same in every row; when they do not fit (the card
 * is narrower than the stack width, or the track would be under {@link Theme#MIN_TRACK_DP} beside the label and the value) each row stacks:
 * the label at the left and the value at the right on a first line, minus, the track and plus across the whole width on a second. The view
 * measures its children, asks for this plan and places them exactly there; it decides nothing. All sizes are pixels.
 */
final class SliderPlan {
    static final int COLUMNS = 5;

    private SliderPlan() {
    }

    /** A width in pixels at the user's text size: the value column and the label cap grow with the text, so the words in them keep their room. */
    static int scaled(int px, float font) {
        return Math.round(px * font);
    }

    /**
     * The width in dp a two-line readout needs so neither line wraps (U24c): the widest of {@code values} at {@code sizeSp} and of {@code defaults} at the
     * default line's size (SLIDER_DEFAULT_LINE_PCT of it), at the user's text size {@code fontPct}, by the one text-width model.
     */
    static int readoutDp(String[] values, String[] defaults, int sizeSp, int fontPct) {
        int small = (sizeSp * Theme.SLIDER_DEFAULT_LINE_PCT + Theme.PERCENT - 1) / Theme.PERCENT;
        int widest = 0;
        for (String v : values) {
            widest = Math.max(widest, lineDp(v, sizeSp, fontPct));
        }
        for (String d : defaults) {
            widest = Math.max(widest, lineDp(d, small, fontPct));
        }
        return widest;
    }

    /** A line's width the way {@link TextWidth#lines} adds it up, word by word and space by space, so a box this wide holds it on one line. */
    private static int lineDp(String text, int sizeSp, int fontPct) {
        int used = 0;
        String[] words = text.split(" ");
        for (int i = 0; i < words.length; i++) {
            used += TextWidth.dp(words[i], sizeSp, fontPct) + (i > 0 ? TextWidth.dp(" ", sizeSp, fontPct) : 0);
        }
        return used;
    }

    /** What the view measures for the plan. */
    interface Cells {
        /** The width of the label of {@code row} when it may be at most {@code atMost} wide. */
        int labelWidth(int row, int atMost);

        /** The height of the part {@code col} of {@code row} when it is exactly {@code width} wide. */
        int height(int row, int col, int width);
    }

    /** The boxes of every part, indexed {@code row * COLUMNS + col}, and the height of the card. */
    static final class Result {
        boolean stacked;
        int[] x;
        int[] y;
        int[] w;
        int[] h;
        int total;
    }

    /** The widths of the five parts of a row, the same in every row, for a card {@code width} wide whose widest label is {@code labelWidest}; {@code [0]} of the result is 1 when stacked. */
    static int[] columns(int width, int below, int labelWidest, int touch, int trackMin, int valueCol, int gap, int labelCap) {
        int label = Math.min(labelWidest, labelCap);
        // A row with no label of its own has no gap for it either
        int fixed = 2 * touch + valueCol + (label == 0 ? COLUMNS - 2 : COLUMNS - 1) * gap;
        if (width >= below && width - fixed - label >= trackMin) {
            return new int[] {0, label, touch, width - fixed - label, touch, valueCol};
        }
        return new int[] {1, Math.max(0, width - valueCol - gap), touch, Math.max(trackMin, width - 2 * touch - 2 * gap), touch, valueCol};
    }

    /** The plan of a card of {@code rows} rows {@code width} wide. */
    static Result layout(int rows, int width, int below, int touch, int trackMin, int valueCol, int gap, int labelCap, Cells cells) {
        int widest = 0;
        for (int r = 0; r < rows; r++) {
            widest = Math.max(widest, cells.labelWidth(r, width));
        }
        int[] col = columns(width, below, widest, touch, trackMin, valueCol, gap, labelCap);
        Result out = new Result();
        out.stacked = col[0] == 1;
        out.x = new int[rows * COLUMNS];
        out.y = new int[rows * COLUMNS];
        out.w = new int[rows * COLUMNS];
        out.h = new int[rows * COLUMNS];
        int y = 0;
        for (int r = 0; r < rows; r++) {
            int[] h = new int[COLUMNS];
            for (int c = 0; c < COLUMNS; c++) {
                h[c] = cells.height(r, c, col[c + 1]);
                out.w[r * COLUMNS + c] = col[c + 1];
                out.h[r * COLUMNS + c] = h[c];
            }
            if (out.stacked) {
                y = stackedRow(out, r, y, width, touch, gap, h, col);
            } else {
                y = sideRow(out, r, y, touch, gap, h, col);
            }
            y += gap;
        }
        out.total = rows == 0 ? 0 : y - gap;
        return out;
    }

    private static int sideRow(Result out, int r, int y, int touch, int gap, int[] h, int[] col) {
        int line = touch;
        for (int c = 0; c < COLUMNS; c++) {
            line = Math.max(line, h[c]);
        }
        int x = 0;
        for (int c = 0; c < COLUMNS; c++) {
            out.x[r * COLUMNS + c] = x;
            out.y[r * COLUMNS + c] = y + (line - h[c]) / 2;
            x += col[c + 1] + (c == 0 && col[1] == 0 ? 0 : gap);
        }
        return y + line;
    }

    private static int stackedRow(Result out, int r, int y, int width, int touch, int gap, int[] h, int[] col) {
        int head = Math.max(h[0], h[COLUMNS - 1]);
        int line = touch;
        for (int c = 1; c < COLUMNS - 1; c++) {
            line = Math.max(line, h[c]);
        }
        out.x[r * COLUMNS] = 0;
        out.y[r * COLUMNS] = y + (head - h[0]) / 2;
        out.x[r * COLUMNS + COLUMNS - 1] = width - col[COLUMNS];
        out.y[r * COLUMNS + COLUMNS - 1] = y + (head - h[COLUMNS - 1]) / 2;
        int second = y + head + gap;
        int x = 0;
        for (int c = 1; c < COLUMNS - 1; c++) {
            out.x[r * COLUMNS + c] = x;
            out.y[r * COLUMNS + c] = second + (line - h[c]) / 2;
            x += col[c + 1] + gap;
        }
        return second + line;
    }

    /**
     * Which tick labels of a slider are drawn (G19): every one when no two would touch, else every second, third and so on until the
     * drawn ones are {@code gap} apart. {@code centre[i]} is where tick i is, {@code width[i]} how wide its label is, left to right.
     */
    static boolean[] tickLabels(float[] centre, float[] width, float gap) {
        int n = centre.length;
        boolean[] shown = new boolean[n];
        for (int step = 1; step <= Math.max(1, n); step++) {
            boolean clear = true;
            for (int i = 0; i + step < n; i += step) {
                if (centre[i + step] - width[i + step] / 2 - (centre[i] + width[i] / 2) < gap) {
                    clear = false;
                    break;
                }
            }
            if (clear || step >= n) {
                for (int i = 0; i < n; i += step) {
                    shown[i] = true;
                }
                return shown;
            }
        }
        return shown;
    }
}
