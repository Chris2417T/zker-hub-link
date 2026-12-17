package com.zkerhub.link.app;

import java.util.Arrays;

/**
 * The number inside the sign rolling like an analog counter when the limit changes (DECISIONS sign-roll SR1 to SR7, designer-03). Pure: the clock comes
 * with each call and the typeface through {@link Face}, so the JVM tests run all of it. A roll is immutable: {@link #start} makes one, {@link #at}
 * returns it as seen at a moment (or null once it is over), and {@link #frame} lays out the glyphs of that moment for the sign and the hidden tab alike.
 *
 * <p>The numbers are right-aligned in equal cells of the widest digit; only a column whose character differs moves, one step for style A and through
 * the multiples of 10 in between for style B. The first and last {@link Theme#SIGN_ROLL_FIT_MS} the number stands and goes, in size and place, from where
 * it is at rest to the row and back. {@link #row} is the gate: a sign too small for the digits to keep clear of the ring and the mark does not roll.
 */
final class SignRoll {
    static final int ONE_STEP = 0;
    static final int THROUGH = 1;

    /** The three places a number can roll in, each with its own roll (SR6 4). */
    static final int RAIL = 0;
    static final int TAB = 1;
    static final int HUD = 2;
    static final int PLACES = 3;

    /** The most digits a number that rolls has. */
    static final int MAX_DIGITS = 3;
    static final float NO_MARK = Theme.SIGN_ROLL_NO_MARK;

    /** The typeface as the roll needs it, every measure in text sizes (em), made once per typeface. */
    interface Face {
        /** The widest digit's advance. */
        float adv();

        /** The advance of {@code text}. */
        float width(String text);

        /** How far a digit's ink reaches above the baseline, and below it. */
        float inkTop();

        float inkBottom();

        /** The offset that centres a line of text on its place: (ascent + descent) / 2, usually negative. */
        float middle();

        /** The stroke that thickens the number, 0 when the font has a heavy weight of its own. */
        float stroke();
    }

    /** What a place tells the roll about its sign: whether a roll may play in it, and a key that changes with its size or look. */
    interface Gate {
        boolean rolls(int place, String from, String to, boolean mark);

        long key(int place);
    }

    /** The row of equal cells the roll plays in, in pixels: the text size drawn at and the digit scale already counted in it, the cells and the old and new number's own sizes. */
    static final class Row {
        float size;
        float scale;
        int cells;
        float oldSize;
        float newSize;
    }

    /** The glyphs of one moment: up to {@link Theme#SIGN_ROLL_TEXT_OPS} / 2 of them, each a digit with its centre x, baseline and size. */
    static final class Frame {
        static final int MAX = Theme.SIGN_ROLL_TEXT_OPS / 2;
        int count;
        final String[] text = new String[MAX];
        final float[] x = new float[MAX];
        final float[] base = new float[MAX];
        final float[] size = new float[MAX];
        /** The window the moving digits are cut to, in y, while {@link #clipped}; none while the number stands or goes. */
        float clipTop;
        float clipBottom;
        private boolean windowed;
        /** Scratch for {@link #frame}, so a frame allocates nothing: the run each list entry is in and the character of each run. */
        private final int[] run = new int[Theme.SIGN_ROLL_MAX_STEPS + 1];
        private final String[] chars = new String[Theme.SIGN_ROLL_MAX_STEPS + 1];

        boolean clipped() {
            return windowed;
        }

        private void add(String s, float cx, float b, float sz) {
            text[count] = s;
            x[count] = cx;
            base[count] = b;
            size[count] = sz;
            count++;
        }
    }

    /** The one-character and prefix strings of a roll's numbers, made once with the roll and shared by its moments, so drawing a frame allocates none. */
    private static final class Glyphs {
        final String[][] list;
        final String[] fromOne;
        final String[] fromPre;
        final String[] toOne;
        final String[] toPre;

        Glyphs(String from, String to, int[] numbers) {
            list = new String[numbers.length][];
            for (int i = 0; i < numbers.length; i++) {
                list[i] = ones(String.valueOf(numbers[i]));
            }
            fromOne = ones(from);
            fromPre = prefixes(from);
            toOne = ones(to);
            toPre = prefixes(to);
        }

        private static String[] ones(String text) {
            String[] out = new String[text.length()];
            for (int i = 0; i < out.length; i++) {
                out[i] = text.substring(i, i + 1);
            }
            return out;
        }

        private static String[] prefixes(String text) {
            String[] out = new String[text.length()];
            for (int i = 0; i < out.length; i++) {
                out[i] = text.substring(0, i);
            }
            return out;
        }
    }

    final String from;
    final String to;
    final int style;
    /** The numbers passed on the way, the old one first and the new one last. */
    private final int[] list;
    private final Glyphs glyphs;
    /** The whole time, in ms, the share of the way where the main part starts (0 for a new roll), whether the number stands first, and the time now. */
    final long ms;
    private final float f0;
    private final boolean fitIn;
    final long elapsed;

    private SignRoll(String from, String to, int style, int[] list, Glyphs glyphs, long ms, float f0, boolean fitIn, long elapsed) {
        this.from = from;
        this.to = to;
        this.style = style;
        this.list = list;
        this.glyphs = glyphs;
        this.ms = ms;
        this.f0 = f0;
        this.fitIn = fitIn;
        this.elapsed = elapsed;
    }

    /** The number in {@code text}, or -1 when it is not a number that can roll (a dash, "Map error", too many digits). */
    static int number(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_DIGITS) {
            return -1;
        }
        int v = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int digit = Theme.SIGN_ROLL_DIGITS.indexOf(c);
            if (digit < 0) {
                return -1;
            }
            v = v * Theme.SIGN_ROLL_DIGITS.length() + digit;
        }
        return v;
    }

    /** The numbers a roll from {@code a} to {@code b} passes: both for one step, every multiple of 10 strictly between for style B (one step, or more than the most, is style A's). */
    static int[] numbers(int a, int b, int style) {
        if (style == THROUGH && a != b) {
            int lo = Math.min(a, b);
            int hi = Math.max(a, b);
            int step = Theme.SIGN_ROLL_STEP_KMH;
            int first = (lo / step + 1) * step;
            int n = 0;
            for (int v = first; v < hi; v += step) {
                n++;
            }
            if (n >= 1 && n + 1 <= Theme.SIGN_ROLL_MAX_STEPS) {
                int[] out = new int[n + 2];
                out[0] = a;
                for (int i = 0; i < n; i++) {
                    out[1 + i] = a < b ? first + i * step : (hi - 1) / step * step - i * step;
                }
                out[n + 1] = b;
                return out;
            }
        }
        return new int[] {a, b};
    }

    /** The time of a roll through {@code list}: one step is {@link Theme#SIGN_ROLL_MS}, each further step adds {@link Theme#SIGN_ROLL_STEP_MS}, never past {@link Theme#SIGN_ROLL_MAX_MS}. */
    static long duration(int[] list) {
        int steps = list.length - 1;
        return Math.min(Theme.SIGN_ROLL_MAX_MS, Theme.SIGN_ROLL_MS + Theme.SIGN_ROLL_STEP_MS * Math.max(0, steps - 1));
    }

    /** A roll from {@code from} to {@code to} starting at {@code now}; null when either is not a number or they are equal. */
    static SignRoll start(String from, String to, int style, long now) {
        int a = number(from);
        int b = number(to);
        if (a < 0 || b < 0 || a == b) {
            return null;
        }
        int[] list = numbers(a, b, style);
        return new SignRoll(from, to, style, list, new Glyphs(from, to, list), duration(list), 0, true, 0).moment(now, now);
    }

    private SignRoll moment(long start, long now) {
        return new SignRoll(from, to, style, list, glyphs, ms, f0, fitIn, now - start);
    }

    /** True when the roll goes to a higher number. */
    boolean up() {
        return list[list.length - 1] > list[0];
    }

    /** The numbers passed, for tests. */
    int[] numbers() {
        return list.clone();
    }

    /** This roll as seen at {@code elapsed} ms after its start; null once it is over, so a finished roll is never kept. */
    SignRoll at(long elapsed) {
        return elapsed >= ms ? null : new SignRoll(from, to, style, list, glyphs, ms, f0, fitIn, Math.max(0, elapsed));
    }

    private long fitInMs() {
        return fitIn ? Theme.SIGN_ROLL_FIT_MS : 0;
    }

    private long midMs() {
        return Math.max(0, ms - fitInMs() - Theme.SIGN_ROLL_FIT_MS);
    }

    /** The share of the way the main part has done, 0 to 1, at {@link #elapsed}: standing is 0 and going is 1. */
    float fraction() {
        long mid = midMs();
        long t = elapsed - fitInMs();
        if (t <= 0) {
            return f0;
        }
        if (t >= mid || mid <= 0) {
            return 1;
        }
        float u = t / (float) mid;
        float curve = style == THROUGH && list.length > 2 ? (float) (0.5 - 0.5 * Math.cos(Theme.TAU * u / Theme.HALF_DIV)) : (float) Ease.bezier(u);
        return f0 + (1 - f0) * curve;
    }

    /** Smooth swell (1 at start and end, peaking at {@link Theme#SIGN_ROLL_GROW_SCALE} midway) so a limit change catches the eye. */
    float growScale() {
        if (ms <= 0) {
            return 1;
        }
        float u = Math.max(0f, Math.min(1f, elapsed / (float) ms));
        float swell = (float) Math.sin(Theme.TAU * u / Theme.HALF_DIV);
        return 1 + (Theme.SIGN_ROLL_GROW_SCALE - 1) * swell;
    }

    /** The same roll played backwards from where it is, with no step at the turn (the limit went back to the old number midway); null when it has not left the old number yet. */
    SignRoll reversed() {
        float f = fraction();
        if (elapsed < fitInMs() && fitIn) {
            return null;
        }
        int[] back = new int[list.length];
        for (int i = 0; i < list.length; i++) {
            back[i] = list[list.length - 1 - i];
        }
        float g = 1 - f;
        long mid = Math.round((duration(list) - Theme.SIGN_ROLL_FIT_MS - Theme.SIGN_ROLL_FIT_MS) * (1 - g));
        return new SignRoll(to, from, style, back, new Glyphs(to, from, back), mid + Theme.SIGN_ROLL_FIT_MS, g, false, 0);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SignRoll)) {
            return false;
        }
        SignRoll r = (SignRoll) o;
        return from.equals(r.from) && to.equals(r.to) && style == r.style && ms == r.ms && elapsed == r.elapsed && f0 == r.f0 && fitIn == r.fitIn
                && Arrays.equals(list, r.list);
    }

    @Override
    public int hashCode() {
        return from.hashCode() + to.hashCode() + (int) elapsed;
    }

    /** Whether two rolls (either may be null) are the same moment of the same roll. */
    static boolean same(SignRoll a, SignRoll b) {
        return a == null ? b == null : a.equals(b);
    }

    /* The gate and the row */

    /** The most the digits may be scaled to keep clear: top and bottom corners of the box (half width {@code h}, ink {@code top} above and {@code bottom} below the number's centre, the centre {@code lift} above the sign's) and the mark. */
    static float maxScale(float h, float top, float bottom, float lift, float radius, float markTop, float clear, float round) {
        float up = quad(h, top, lift + round, radius);
        float down = quad(h, bottom, round - lift, radius);
        float s = Math.min(up, down);
        if (markTop < NO_MARK && bottom > 0) {
            s = Math.min(s, (markTop - clear + lift - round) / bottom);
        }
        return s;
    }

    /** The largest s with (s h)^2 + (s v + o)^2 <= r^2, or 0 when even nothing does. */
    private static float quad(float h, float v, float o, float r) {
        float q = h * h + v * v;
        float disc = v * v * o * o - q * (o * o - r * r);
        if (disc < 0 || o * o > r * r || q <= 0) {
            return 0;
        }
        return (float) ((-v * o + Math.sqrt(disc)) / q);
    }

    private static float inkAbove(Face f, float size) {
        return (f.inkTop() + f.middle() + f.stroke() / 2) * size;
    }

    private static float inkBelow(Face f, float size) {
        return (f.inkBottom() - f.middle() + f.stroke() / 2) * size;
    }

    /** True when {@code text}, standing at {@code size}, keeps one pixel of face to the ring and the mark. */
    static boolean stands(Face f, String text, float size, float lift, float ringInner, float markTop) {
        float h = (f.width(text) + f.stroke()) * size / 2;
        return maxScale(h, inkAbove(f, size), inkBelow(f, size), lift, ringInner - 1, markTop, 1, 0) >= 1;
    }

    /**
     * The row of a roll from {@code from} to {@code to} in a sign of drawn diameter {@code d}, or null when the roll does not play there (the gate, SR5, SR6 5): the
     * number at rest at both ends, and the old one with the new one's lift, keep a pixel of face to the ring and the mark, and the row keeps
     * max(0.02 D, 1 px) at a digit scale of at least {@link Theme#SIGN_ROLL_MIN_SCALE}. {@code base} and {@code widest} are today's number size and widest ink,
     * {@code ringStroke} the ring's width, {@code lift} the number's lift and {@code markTop} the mark's top below the sign's centre, NaN with no mark.
     */
    static Row row(Face f, String from, String to, float d, float ringStroke, float base, float widest, float lift, float markTop) {
        return row(new Row(), f, from, to, d, ringStroke, base, widest, lift, markTop);
    }

    /** As {@link #row(Face, String, String, float, float, float, float, float, float)}, filling {@code r} (the drawing keeps one) instead of making a row; null when the roll does not play. */
    static Row row(Row r, Face f, String from, String to, float d, float ringStroke, float base, float widest, float lift, float markTop) {
        if (f == null || number(from) < 0 || number(to) < 0 || !(d > 0) || !(base > 0) || !(widest > 0)) {
            return null;
        }
        float inner = d * Theme.RING_OUTER - ringStroke;
        float clear = Math.max(Theme.SIGN_ROLL_CLEAR * d, 1);
        boolean thick = f.stroke() > 0;
        r.oldSize = SignRenderer.numberFit(base, f.width(from) * base, widest, thick);
        r.newSize = SignRenderer.numberFit(base, f.width(to) * base, widest, thick);
        if (!stands(f, from, r.oldSize, lift, inner, markTop) || !stands(f, to, r.newSize, lift, inner, markTop)) {
            return null;
        }
        int n = Math.max(from.length(), to.length());
        r.cells = n;
        float cell = f.adv();
        r.size = SignRenderer.numberFit(base, n * cell * base, widest, thick);
        float h = (n * cell + f.stroke()) * r.size / 2;
        float s = maxScale(h, inkAbove(f, r.size), inkBelow(f, r.size), lift, inner - clear, markTop, clear, 1);
        if (!(s >= Theme.SIGN_ROLL_MIN_SCALE)) {
            return null;
        }
        r.scale = Math.min(1, s);
        r.size *= r.scale;
        return r;
    }

    /** The window the moving digits show in, in y: the digits' ink at {@code size} round the number's centre {@code cy}, edges rounded out to whole pixels. */
    static float[] window(Face f, float cy, float size) {
        return new float[] {(float) Math.floor(cy - inkAbove(f, size)), (float) Math.ceil(cy + inkBelow(f, size))};
    }

    /** As {@link #window(Face, float, float)}, put on {@code out} so a frame makes no array. */
    static void window(Face f, float cy, float size, Frame out) {
        out.clipTop = (float) Math.floor(cy - inkAbove(f, size));
        out.clipBottom = (float) Math.ceil(cy + inkBelow(f, size));
    }

    /* The glyphs of a moment */

    private String digit(int entry, int column, int cells) {
        String[] one = glyphs.list[entry];
        int k = column - (cells - one.length);
        return k < 0 ? null : one[k];
    }

    private static float todayX(Face f, String text, String[] pre, String[] one, float size, float cx, int k) {
        float left = cx - f.width(text) * size / 2;
        return left + f.width(pre[k]) * size + f.width(one[k]) * size / 2;
    }

    private static float cellX(Face f, int cells, float size, float cx, int column) {
        return cx - cells * f.adv() * size / 2 + (column + 0.5f) * f.adv() * size;
    }

    private void standing(Face f, Row row, String text, String[] pre, String[] one, float todaySize, float e, float cx, float cy, Frame out) {
        float size = todaySize + (row.size - todaySize) * e;
        int cells = row.cells;
        for (int k = 0; k < text.length(); k++) {
            float a = todayX(f, text, pre, one, todaySize, cx, k);
            float b = cellX(f, cells, row.size, cx, cells - text.length() + k);
            out.add(one[k], a + (b - a) * e, cy - f.middle() * size, size);
        }
    }

    /**
     * Lays out the glyphs of this moment into {@code out}: {@code cx} is the number's centre, {@code cy} the number's centre line (the lift taken off), {@code row}
     * from {@link #row}. While the number stands or goes there is no window; while it rolls every digit is cut to the window and
     * the travel is the window and {@link Theme#SIGN_ROLL_GAP} of a text size.
     */
    void frame(Face f, Row row, float cx, float cy, Frame out) {
        out.count = 0;
        out.windowed = false;
        long head = fitInMs();
        if (fitIn && elapsed < head) {
            standing(f, row, from, glyphs.fromPre, glyphs.fromOne, row.oldSize, (float) Ease.bezier(elapsed / (float) Theme.SIGN_ROLL_FIT_MS), cx, cy, out);
            return;
        }
        long tail = ms - Theme.SIGN_ROLL_FIT_MS;
        if (elapsed >= tail) {
            float e = (float) Ease.bezier((elapsed - tail) / (float) Theme.SIGN_ROLL_FIT_MS);
            // Going: the same straight line, from the row to the new number's place at rest
            standing(f, row, to, glyphs.toPre, glyphs.toOne, row.newSize, 1 - Math.min(1, e), cx, cy, out);
            return;
        }
        window(f, cy, row.size, out);
        out.windowed = true;
        float travel = (out.clipBottom - out.clipTop) + Theme.SIGN_ROLL_GAP * row.size;
        float p = fraction() * (list.length - 1);
        int i0 = Math.min(list.length - 2, (int) Math.floor(p));
        float frac = p - i0;
        float dir = up() ? 1 : -1;
        int cells = row.cells;
        float base = cy - f.middle() * row.size;
        for (int col = 0; col < cells; col++) {
            // Runs of the same character stand still: a column moves only where its character changes
            int[] run = out.run;
            String[] chars = out.chars;
            int runs = 0;
            for (int i = 0; i < list.length; i++) {
                String c = digit(i, col, cells);
                if (i == 0 || !same(chars[runs - 1], c)) {
                    chars[runs++] = c;
                }
                run[i] = runs - 1;
            }
            float q = run[i0] + frac * (run[i0 + 1] - run[i0]);
            float x = cellX(f, cells, row.size, cx, col);
            for (int r = 0; r < runs; r++) {
                float dy = dir * (r - q) * travel;
                if (chars[r] != null && Math.abs(dy) < travel) {
                    out.add(chars[r], x, base + dy, row.size);
                }
            }
        }
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
}
