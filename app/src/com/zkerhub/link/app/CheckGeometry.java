package com.zkerhub.link.app;

/**
 * The numbers and words of the two screen checks (DECISIONS S101, S104). Pure Java, so a test can check them: the rulers' tick
 * positions and labels, the percentage grid, and the matrix cells with their names and pixel labels. Every number and colour
 * comes from {@link Theme}.
 */
final class CheckGeometry {
    /** The sides, in the order of {@link Theme#RULER_LETTERS}. */
    static final int LEFT = 0;
    static final int RIGHT = 1;
    static final int TOP = 2;
    static final int BOTTOM = 3;

    private CheckGeometry() {
    }

    /** The four modes the check button goes through: Off, Rulers, Matrix, Car graphics, Car graphics fine. */
    static int modes() {
        return Theme.SCREEN_CHECK_MODES.length;
    }

    /** The mode after {@code mode}, wrapping to Off. */
    static int next(int mode) {
        return (mode + 1) % modes();
    }

    /** How many ticks a ruler has: one at 0 and one every tick spacing up to the reach. */
    static int ticks() {
        return Theme.RULER_REACH_PX / Theme.RULER_TICK_PX + 1;
    }

    /** How far in from the edge tick {@code i} is, in pixels. */
    static int tickAt(int i) {
        return i * Theme.RULER_TICK_PX;
    }

    /** A long, numbered tick: every {@link Theme#RULER_LONG_EVERY}th. */
    static boolean isLong(int i) {
        return i % Theme.RULER_LONG_EVERY == 0;
    }

    /** The row of tick {@code i}'s number on a side ruler, in text lines from the ruler line: the numbers stack around it. */
    static float numberRow(int i) {
        int last = (ticks() - 1) / Theme.RULER_LONG_EVERY;
        return i / Theme.RULER_LONG_EVERY - last / 2f;
    }

    /**
     * The text baseline of a top or bottom ruler's number for a tick at {@code y}: on the inner side of the tick (below a top
     * tick, above a bottom one), so the number is never cut by the screen edge.
     */
    static float numberBaseline(int side, float y, float textPx) {
        return side == TOP ? y + textPx : y - Theme.RULER_NUMBER_GAP_PX;
    }

    /** The ruler's number at {@code px} in on {@code side}: "L 120". */
    static String rulerLabel(int side, int px) {
        return Theme.RULER_LETTERS.charAt(side) + " " + px;
    }

    /** How many grid lines run across the length, not counting the two at the edges: 10 % lines give 9. */
    static int gridLines() {
        return Theme.PERCENT / Theme.GRID_PCT - 1;
    }

    /** The label of grid line {@code i} (from 0) of an axis: "x 30 %" or "y 60 %". */
    static String gridLabel(boolean across, int i) {
        return (across ? "x " : "y ") + (i + 1) * Theme.GRID_PCT + " %";
    }

    /** Where grid line {@code i} is, in pixels along a side {@code length} long. */
    static float gridAt(int i, float length) {
        return length * (i + 1) * Theme.GRID_PCT / Theme.PERCENT;
    }

    /** The centre text: the display size, as "1440 × 480". */
    static String sizeLabel(int width, int height) {
        return width + " × " + height;
    }

    /** Columns of the matrix over {@code width} pixels; a last, partial cell counts. */
    static int cols(int width) {
        return (width + Theme.MATRIX_CELL_PX - 1) / Theme.MATRIX_CELL_PX;
    }

    static int rows(int height) {
        return (height + Theme.MATRIX_CELL_PX - 1) / Theme.MATRIX_CELL_PX;
    }

    /** The tone of a cell: the two alternate like a chessboard. */
    static int tone(int col, int row) {
        return Theme.MATRIX_TONES[(col + row) % 2];
    }

    /** Whether line number {@code i} (column or row, from 0) is a bright one. */
    static boolean isMajor(int i) {
        return i % Theme.MATRIX_MAJOR_EVERY == 0;
    }

    /** A column's letter: A to Z, then AA, AB and on. */
    static String colName(int col) {
        StringBuilder s = new StringBuilder();
        int n = col;
        do {
            s.insert(0, Theme.MATRIX_LETTERS.charAt(n % Theme.MATRIX_LETTERS.length()));
            n = n / Theme.MATRIX_LETTERS.length() - 1;
        } while (n >= 0);
        return s.toString();
    }

    /** A cell's name: the column letter and the row number counted from 1, as "C7". */
    static String cellName(int col, int row) {
        return colName(col) + (row + 1);
    }

    /** A cell's top-left pixel, as "240,280". */
    static String cellPixel(int col, int row) {
        return col * Theme.MATRIX_CELL_PX + "," + row * Theme.MATRIX_CELL_PX;
    }

    /** The corner markers, in the order of {@link #markerBox}. */
    static final int TOP_LEFT = 0;
    static final int TOP_RIGHT = 1;
    static final int BOTTOM_LEFT = 2;
    static final int BOTTOM_RIGHT = 3;

    /**
     * The box (left, top, right, bottom) of corner marker {@code corner}: its outer corner is the corner of the visible area, so
     * it sits just inside. {@code insets} is left, top, right, bottom.
     */
    static int[] markerBox(int corner, int w, int h, int[] insets) {
        int m = Theme.CAR_GFX_MARKER_PX;
        boolean right = corner == TOP_RIGHT || corner == BOTTOM_RIGHT;
        boolean bottom = corner == BOTTOM_LEFT || corner == BOTTOM_RIGHT;
        int x = right ? w - insets[2] - m : insets[0];
        int y = bottom ? h - insets[3] - m : insets[1];
        return new int[] {x, y, x + m, y + m};
    }

    /** The pixel a marker stands on, the corner of the visible area, as "110,20". */
    static String markerLabel(int corner, int w, int h, int[] insets) {
        int[] b = markerBox(corner, w, h, insets);
        boolean right = corner == TOP_RIGHT || corner == BOTTOM_RIGHT;
        boolean bottom = corner == BOTTOM_LEFT || corner == BOTTOM_RIGHT;
        return (right ? b[2] : b[0]) + "," + (bottom ? b[3] : b[1]);
    }

    /** How far in from its box the line markers (triangle, cross) stop, so their stroke stays inside the box: half the stroke. */
    static int markerPad() {
        return (int) Math.ceil(Theme.CAR_GFX_MARKER_STROKE_PX / 2f);
    }

    /**
     * The strokes (x1, y1, x2, y2) of the line markers in {@code box}: the triangle outline (bottom left) and the cross (bottom
     * right); none for the square and the ring.
     */
    static float[][] markerLines(int corner, int[] box) {
        float p = markerPad();
        float l = box[0] + p;
        float t = box[1] + p;
        float r = box[2] - p;
        float b = box[3] - p;
        if (corner == BOTTOM_LEFT) {
            float mid = (box[0] + box[2]) / 2f;
            return new float[][] {{l, b, mid, t}, {mid, t, r, b}, {r, b, l, b}};
        }
        if (corner == BOTTOM_RIGHT) {
            return new float[][] {{l, t, r, b}, {l, b, r, t}};
        }
        return new float[0][];
    }

    /** What marker {@code corner} really covers, stroke included, as left, top, right, bottom: it never leaves {@code box}. */
    static float[] markerInk(int corner, int[] box) {
        float half = Theme.CAR_GFX_MARKER_STROKE_PX / 2f;
        float[] ink = {box[0], box[1], box[2], box[3]};
        float[][] lines = markerLines(corner, box);
        for (int i = 0; i < lines.length; i++) {
            float[] s = lines[i];
            float left = Math.min(s[0], s[2]) - half;
            float top = Math.min(s[1], s[3]) - half;
            float right = Math.max(s[0], s[2]) + half;
            float bottom = Math.max(s[1], s[3]) + half;
            boolean first = i == 0;
            ink[0] = first ? left : Math.min(ink[0], left);
            ink[1] = first ? top : Math.min(ink[1], top);
            ink[2] = first ? right : Math.max(ink[2], right);
            ink[3] = first ? bottom : Math.max(ink[3], bottom);
        }
        return ink;
    }

    /** How many grid lines run along {@code length} pixels, the one at 0 included: a line every 20 px. */
    static int carLines(int length) {
        return length / Theme.CAR_GFX_GRID_PX + 1;
    }

    /** Where car grid line {@code i} is, in pixels. */
    static int carLineAt(int i) {
        return i * Theme.CAR_GFX_GRID_PX;
    }

    /** A labelled line: every 100 px. */
    static boolean carLabelled(int i) {
        return carLineAt(i) % Theme.CAR_GFX_LABEL_EVERY_PX == 0;
    }

    /** How many lines the fine grid has along {@code length} pixels, the one at 0 included: a line every 5 px. */
    static int fineLines(int length) {
        return length / Theme.CAR_GFX_FINE_GRID_PX + 1;
    }

    /** Where fine grid line {@code i} is, in pixels. */
    static int fineLineAt(int i) {
        return i * Theme.CAR_GFX_FINE_GRID_PX;
    }

    /** A stronger fine line: every 25 px. */
    static boolean fineStrong(int i) {
        return fineLineAt(i) % Theme.CAR_GFX_FINE_STRONG_EVERY_PX == 0;
    }

    /** A labelled fine line: every 50 px. */
    static boolean fineLabelled(int i) {
        return fineLineAt(i) % Theme.CAR_GFX_FINE_LABEL_EVERY_PX == 0;
    }

    /** The build label drawn beside the first marker: "Build 0.14.4". */
    static String buildLabel(String build) {
        return "Build " + build;
    }

    /**
     * Whether a good read says the car is moving (L13): a speed above 0 either way, or a gear other than P and N. A speed that could
     * not be read (NaN) and an unknown gear say nothing, so an unreadable car never stops a check.
     */
    static boolean moving(Event.Gear gear, double kmh) {
        boolean speed = !Double.isNaN(kmh) && Math.abs(kmh) > 0;
        boolean driving = gear == Event.Gear.D || gear == Event.Gear.R;
        return speed || driving;
    }
}
