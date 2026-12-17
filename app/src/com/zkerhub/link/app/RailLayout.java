package com.zkerhub.link.app;

/**
 * Where everything on the rail goes (DECISIONS S85), in pixels, with no View and no canvas so that a plain JVM test can
 * check it. Every element is centred on one axis, the middle of the rail. Top to bottom: one sign per source that is
 * shown, each with a caption (a dot, the name, and a "HUD" tag on the source the HUD takes); the speed block of two
 * lines; the four equal buttons. The HUD source's sign is full size and the others are
 * smaller. When the HUD's source has no sign of its own (it is Hidden or Off, or no source has a value) the warning sign
 * stands first, full size and without a caption, so the warning effects always have a sign to play on. Built when the
 * sources shown change, never while drawing.
 *
 * <p>The same fields also describe the flat row style at the top or bottom edge (S88, {@link #rowOf}): the HUD source's sign in the
 * middle with the toggle beside it, the other signs and the speed block on one side of it and the three buttons on the other, all on
 * the row's middle line ({@code axis}). A row's coordinates are measured from the head's left edge, so the side that is before the
 * head has negative x; {@code mirror} puts the buttons before the head instead of after it (R183). In both styles the sign and the
 * toggle form the head, which never moves (S136); an upright list opens from the toggle in the {@code grow} direction and its
 * content is drawn in the coordinates below, moved by {@link #contentOffset}; a row opens on both sides of the head at once.
 */
final class RailLayout {
    /** What a tap lands on. */
    static final int NONE = 0;
    static final int HUD = 1;
    static final int SETTINGS = 2;
    static final int CHIME = 3;
    static final int CHEVRON = 4;
    static final int VISUAL = 5;
    /** The Quick tile: it opens the quick panel (quick-hub Q2, Q5 O5). */
    static final int QUICK = 6;

    /** Which of the list's buttons is which: the order is the HUD, the chime, the Visual switch, then Settings (S161b O4). */
    static final int BTN_HUD = 0;
    static final int BTN_CHIME = 1;
    static final int BTN_VISUAL = 2;
    static final int BTN_SETTINGS = 3;
    /** The Quick tile is not one of the four {@link #button} boxes: it has its own box, {@link #quick}, under Settings (upright) or after it (row). Its word and icon index. */
    static final int BTN_QUICK = 4;

    /** The kinds of sign, in the order they are stacked. */
    static final int STANDALONE = 0;
    static final int OSM = 1;
    static final int CAR = 2;

    /** The way the list opens from the toggle (S136a O4, O5). */
    static final int DOWN = 0;
    static final int UP = 1;
    static final int RIGHT = 2;
    static final int LEFT = 3;

    private static final int MAX_SIGNS = 3;
    private static final int[] BUTTON_HITS = {HUD, CHIME, VISUAL, SETTINGS};

    private final float density;
    private final boolean showOsm;
    private final boolean showCar;
    private final int hudSource;
    /** True for the flat row style. */
    final boolean row;
    /** The row with its buttons before the head and the signs after it, for a head with more room on its left (R183). */
    final boolean mirror;
    /** A row's list before the head and after it, in pixels; zero upright. */
    final float before;
    final float after;
    final float width;
    /** The longest a text in the list may be: the rail's inner width, or a column's. */
    final float textW;
    /** The content's height with the list open, without the chevron's row below it. */
    final float height;
    /** The top of the list, below the main sign's largest ring, glow and shake: the list's background starts here (S93, S94, S97). */
    final float listTop;
    /** The chevron's row: its tap height is never below the touch minimum, at any size step (S96). */
    final float chevronH;
    /** The x every element is centred on. */
    final float axis;
    final int signs;
    final int[] kind = new int[MAX_SIGNS];
    /** True for the one sign that carries the warning: the HUD source's, or the standalone one. */
    final boolean[] full = new boolean[MAX_SIGNS];
    final float[] signBox = new float[MAX_SIGNS];
    /** How far from its centre a sign may draw: the main sign's is its largest ring, glow and shake, the others' what the pad leaves. */
    final float[] signReach = new float[MAX_SIGNS];
    final float[] signCx = new float[MAX_SIGNS];
    final float[] signCy = new float[MAX_SIGNS];
    /** The caption's text baseline; unused for the standalone sign. */
    final float[] captionBase = new float[MAX_SIGNS];
    /** The x each caption is centred on: the axis in the upright style, its column in the row. */
    final float[] captionCx = new float[MAX_SIGNS];
    final float speedCx;
    final float speedBase;
    final float sourceBase;
    /** Left, top, right, bottom of the HUD, chime, Visual and settings buttons, in that order. */
    final float[][] button = new float[4][4];
    /**
     * Left, top, right and bottom of the Quick tile (quick-hub Q5 O5): its own row under Settings in the upright rail, which grows by that row; after
     * Settings in the flat row. Same size as the other buttons, so the touch is never under the minimum, at any size step.
     */
    final float[] quick = new float[4];
    /**
     * The band the off icons have, along the rail, in the head on the side away from the toggle: always there, empty or not, so the head
     * never changes size and the sign never moves when an icon comes or goes (S149a O1). It lies outside the main sign's largest ring,
     * glow and shake (O2). {@code iconSize} is one icon's side and {@code iconGap} the gap between icons and round them.
     */
    final float band;
    final float iconSize;
    final float iconGap;

    /** A list button's height: its Theme share of the old height at this size step, never below the touch minimum at the screen's own density (S161b O3). */
    static float buttonHeight(float screenDensity, float scale) {
        return Math.max(Theme.TOUCH_MIN_DP * screenDensity, Theme.BUTTON_HEIGHT_DP * Theme.RAIL_BUTTON_HEIGHT_SHARE * screenDensity * scale);
    }

    private float dp(float v) {
        return v * density;
    }

    /** The words under the list buttons' icons, in the buttons' order (U5 Q21). */
    static final String[] WORDS = {"HUD", "Chime", "Visual", "Settings", "Quick"};

    /**
     * The smallest a text in the list is drawn, in pixels, at a size step: the floor at the normal size scaled with the step but never under
     * the minimum (U5 Q23). {@code screenDensity} is the screen's own density, without the step.
     */
    static float textFloor(float screenDensity, float scale) {
        return Math.max(Theme.RAIL_TEXT_MIN_DP, Theme.RAIL_TEXT_FLOOR_DP * scale) * screenDensity;
    }

    /**
     * Where a list button's icon and word go inside its box {@code b}: {@code {icon left, icon top, icon side, word baseline}}, the icon and the
     * word as one block centred in the box, the icon centred across it. {@code word} is the text size in pixels.
     */
    static float[] buttonContent(float[] b, float screenDensity, float scale, float word) {
        float icon = Theme.RAIL_BTN_ICON_DP * screenDensity * scale;
        float block = icon + Theme.RAIL_BTN_GAP_DP * screenDensity * scale + word;
        float top = (b[1] + b[3]) / 2 - block / 2;
        return new float[] {(b[0] + b[2]) / 2 - icon / 2, top, icon, top + block - word + word * Theme.RAIL_BTN_WORD_BASELINE};
    }

    /**
     * @param hudSource {@link Options#OSM}, {@link Options#CAR} or {@link Options#NONE}: the source the HUD takes
     */
    static RailLayout of(float density, boolean showOsm, boolean showCar, int hudSource) {
        return new RailLayout(density, 1, showOsm, showCar, hudSource, false, false);
    }

    /**
     * As above, for a rail at a size step: {@code density} is the screen's, {@code scale} the step. The chevron's tap height is
     * measured with the screen's density alone, so a small step never takes it below the touch minimum (S96).
     */
    static RailLayout of(float density, float scale, boolean showOsm, boolean showCar, int hudSource) {
        return new RailLayout(density, scale, showOsm, showCar, hudSource, false, false);
    }

    /** The flat row style (S88) at a size step: the other signs and the speed block before the head, the buttons after it. */
    static RailLayout rowOf(float density, float scale, boolean showOsm, boolean showCar, int hudSource) {
        return new RailLayout(density, scale, showOsm, showCar, hudSource, true, false);
    }

    /** The flat row with its two sides swapped: the buttons before the head, the signs and the speed block after it (R183). */
    static RailLayout rowMirrorOf(float density, float scale, boolean showOsm, boolean showCar, int hudSource) {
        return new RailLayout(density, scale, showOsm, showCar, hudSource, true, true);
    }

    /**
     * How far from its centre the main sign ever draws, for a sign in a box of {@code box} pixels: the Larger sign's ring, the
     * widest shake and the glow at full strength, and never past the rail's half width. The list starts below this and the
     * renderer is given it as its reach, so no ring or glow is ever under the list's background or cut off (S94, S97).
     */
    static float signExtent(float box, float axis) {
        float d = SignRenderer.diameterOf(box);
        float needed = d * (Theme.SCALE_SIGN * Theme.RING_OUTER + Theme.SHAKE_AMP + Theme.GLOW_WIDTH * SignRenderer.glowReach(Theme.PERCENT));
        return Math.min(axis, needed);
    }

    /** True if this layout was made for these sources. */
    boolean matches(boolean showOsm, boolean showCar, int hudSource) {
        return this.showOsm == showOsm && this.showCar == showCar && this.hudSource == hudSource;
    }

    private RailLayout(float screenDensity, float scale, boolean showOsm, boolean showCar, int hudSource, boolean row, boolean mirror) {
        this.density = screenDensity * scale;
        this.showOsm = showOsm;
        this.showCar = showCar;
        this.hudSource = hudSource;
        this.row = row;
        this.mirror = mirror;
        width = dp(Theme.RAIL_WIDTH_DP);
        axis = width / 2;
        // The sign the HUD takes is always first, whatever the order of the others (S96 C1); the others follow as in S85
        boolean hudHasSign = (hudSource == Options.OSM && showOsm) || (hudSource == Options.CAR && showCar);
        int n = 0;
        if (!hudHasSign) {
            kind[n++] = STANDALONE;
        } else {
            kind[n++] = hudSource == Options.OSM ? OSM : CAR;
        }
        if (showOsm && kind[0] != OSM) {
            kind[n++] = OSM;
        }
        if (showCar && kind[0] != CAR) {
            kind[n++] = CAR;
        }
        signs = n;
        float pad = dp(Theme.RAIL_PAD_DP);
        float gap = dp(Theme.GAP_DP);
        for (int i = 0; i < n; i++) {
            full[i] = kind[i] == STANDALONE || (kind[i] == OSM && hudSource == Options.OSM) || (kind[i] == CAR && hudSource == Options.CAR);
            signBox[i] = dp(Theme.SIGN_DP) * (full[i] ? 1 : Theme.RAIL_SMALL_SIGN);
            signReach[i] = i == 0 ? signExtent(signBox[0], axis) : Math.min(axis, signBox[i] / 2 + pad);
        }
        chevronH = Math.max(dp(Theme.RAIL_CHEVRON_ROW_DP), Theme.TOUCH_MIN_DP * screenDensity);
        float buttonH = buttonHeight(screenDensity, scale);
        iconSize = dp(Theme.RAIL_ICON_DP);
        iconGap = gap;
        band = iconSize + 2 * iconGap;
        if (!row) {
            textW = width - 2 * pad;
            float y = band + pad;
            float listY = 0;
            for (int i = 0; i < n; i++) {
                if (i == 0) {
                    // The main sign has the room its ring, glow and shake need above it, and the list starts below all of it (S94, S97)
                    y = Math.max(y, band + signReach[0] - signBox[0] / 2);
                }
                signCx[i] = axis;
                signCy[i] = y + signBox[i] / 2;
                captionCx[i] = axis;
                y += signBox[i];
                if (i == 0) {
                    y = signCy[0] + signReach[0];
                    listY = y;
                }
                if (kind[i] != STANDALONE) {
                    float top = y + dp(Theme.CAPTION_GAP_DP);
                    captionBase[i] = top + dp(Theme.CAPTION_HEIGHT_DP) * Theme.CAPTION_BASELINE;
                    y = top + dp(Theme.CAPTION_HEIGHT_DP);
                }
                y += gap;
            }
            speedCx = axis;
            speedBase = y + dp(Theme.SPEED_LINE_DP) * Theme.SPEED_LINE_BASELINE;
            y += dp(Theme.SPEED_LINE_DP);
            sourceBase = y + dp(Theme.SPEED_NOTE_LINE_DP) * Theme.NOTE_LINE_BASELINE;
            y += dp(Theme.SPEED_NOTE_LINE_DP) + gap;
            float half = width * Theme.RAIL_BUTTON_SHARE / 2;
            float step = buttonH + dp(Theme.TARGET_GAP_DP);
            for (int i = 0; i < button.length; i++) {
                button[i][0] = axis - half;
                button[i][1] = y + i * step;
                button[i][2] = axis + half;
                button[i][3] = y + i * step + buttonH;
            }
            // The Quick tile has its own row under Settings, as wide and as high as the other buttons
            quick[0] = axis - half;
            quick[1] = button[button.length - 1][3] + dp(Theme.TARGET_GAP_DP);
            quick[2] = axis + half;
            quick[3] = quick[1] + buttonH;
            y = quick[3];
            height = y + pad;
            listTop = listY;
            before = 0;
            after = 0;
        } else {
            // The flat row, from the head's left edge: the sign zone is a square as wide as the upright rail, then the toggle. The
            // columns of the signs and the speed block stand on one side of the head, the buttons on the other, on the middle line (S88)
            float col = dp(Theme.ROW_COLUMN_DP);
            float line = axis;
            textW = col - 2 * pad;
            signCx[0] = band + axis;
            signCy[0] = line;
            captionCx[0] = axis;
            // The off icons' band is before the sign square, on the side away from the toggle (S149a O5)
            listTop = band + width;
            float headEnd = listTop + chevronH;
            float capH = dp(Theme.CAPTION_HEIGHT_DP);
            float capGap = dp(Theme.CAPTION_GAP_DP);
            boolean caption = kind[0] != STANDALONE;
            float lenA = pad + ((caption ? 1 : 0) + 1 + (n - 1)) * col;
            float bw = dp(Theme.ROW_BUTTON_DP);
            float gapB = dp(Theme.TARGET_GAP_DP);
            float lenB = pad + (button.length + 1) * bw + button.length * gapB + pad;
            before = mirror ? lenB : lenA;
            after = mirror ? lenA : lenB;
            // A column's slot counts outward from the head: the main caption, the speed block, then the other signs
            int speedSlot = caption ? 1 : 0;
            if (caption) {
                captionCx[0] = slotCx(0, col, headEnd);
                captionBase[0] = line - capH / 2 + capH * Theme.CAPTION_BASELINE;
            }
            for (int i = 1; i < n; i++) {
                float cx = slotCx(speedSlot + 1 + (mirror ? i - 1 : n - 1 - i), col, headEnd);
                float group = signBox[i] + capGap + capH;
                float top = line - group / 2;
                captionCx[i] = cx;
                signCx[i] = cx;
                signCy[i] = top + signBox[i] / 2;
                captionBase[i] = top + signBox[i] + capGap + capH * Theme.CAPTION_BASELINE;
            }
            speedCx = slotCx(speedSlot, col, headEnd);
            float block = dp(Theme.SPEED_LINE_DP) + dp(Theme.SPEED_NOTE_LINE_DP);
            float blockTop = line - block / 2;
            speedBase = blockTop + dp(Theme.SPEED_LINE_DP) * Theme.SPEED_LINE_BASELINE;
            sourceBase = blockTop + dp(Theme.SPEED_LINE_DP) + dp(Theme.SPEED_NOTE_LINE_DP) * Theme.NOTE_LINE_BASELINE;
            float x = (mirror ? -lenB : headEnd) + pad;
            for (int i = 0; i < button.length; i++) {
                button[i][0] = x + i * (bw + gapB);
                button[i][1] = line - buttonH / 2;
                button[i][2] = x + i * (bw + gapB) + bw;
                button[i][3] = line + buttonH / 2;
            }
            quick[0] = x + button.length * (bw + gapB);
            quick[1] = line - buttonH / 2;
            quick[2] = quick[0] + bw;
            quick[3] = line + buttonH / 2;
            height = listTop + before + after;
        }
    }

    /** The x a column centres on, {@code slot} columns out from the head: before the head, or after it in the mirrored row. */
    private float slotCx(int slot, float col, float headEnd) {
        return mirror ? headEnd + (slot + 0.5f) * col : -(slot + 0.5f) * col;
    }

    /** True for the flat row style. */
    boolean isRow() {
        return row;
    }

    /** How long the head is along the rail: the sign's zone and the toggle. The head never moves (S136). */
    float headLen() {
        return listTop + chevronH;
    }

    /** How long the list is along the rail when it is fully open. */
    float listLen() {
        return height - listTop;
    }

    /** The rail's length along its long axis while the list is {@code progress} open: the window's height upright, its width in a row. */
    float heightAt(float progress) {
        return headLen() + listLen() * unit(progress);
    }

    /** The collapsed length: the head. */
    float collapsedHeight() {
        return heightAt(0);
    }

    /** The window's width while the list is {@code progress} open. */
    float widthAt(float progress) {
        return row ? heightAt(progress) : width;
    }

    /** The window's height while the list is {@code progress} open. */
    float windowHeightAt(float progress) {
        return row ? width : heightAt(progress);
    }

    /** Where the main sign's centre is along the rail, in the head: the sign never moves with the list (S136). */
    float signAlong() {
        return row ? signCx[0] : signCy[0];
    }

    /** Where the main sign's centre is across the rail. */
    float signAcross() {
        return row ? signCy[0] : signCx[0];
    }

    /** How far the head sits from the window's start along the rail: the list opens before it when it grows up or left. */
    float headOffset(float progress, int grow) {
        if (row) {
            return before * unit(progress);
        }
        return grow == UP ? listLen() * unit(progress) : 0;
    }

    /** How far the list's content is moved from the coordinates above to the window: past the toggle, or up to meet the head from before. */
    float contentOffset(float progress, int grow) {
        if (row) {
            return headOffset(progress, grow);
        }
        return grow == UP ? listLen() * unit(progress) - height : chevronH;
    }

    /** True when the toggle is before the sign: the list opens up, or left in a row (S145). */
    static boolean before(int grow) {
        return grow == UP || grow == LEFT;
    }

    /** Where the main sign's centre is along the head, with the toggle on the side the list opens to: the toggle first when it opens up or left (S145). */
    float signOffset(int grow) {
        return before(grow) ? chevronH + (row ? axis : signReach[0]) : signAlong();
    }

    /** Where the toggle's centre, the arrow's, is along the head, in the same terms: {@link #toggleRadius} from the sign, on the side the list opens to (S179). */
    float toggleOffset(int grow) {
        return signOffset(grow) + (before(grow) ? -toggleRadius() : toggleRadius());
    }

    /** The toggle's centre along the rail, in the window. It is the head's, so it never moves with the list (S136). */
    float toggleAlong(float progress, int grow) {
        return headOffset(progress, grow) + toggleOffset(grow);
    }

    /**
     * How far the arrow's centre is from the main sign's centre, at rest and all the way round it: the ink's near edge is
     * {@link Theme#RAIL_ARROW_GAP_DP} beyond the edge of the resting ring. Glow and shake pass under it. The head, the list's start
     * and the touch square's size are not changed by it.
     */
    float toggleRadius() {
        float ring = SignRenderer.diameterOf(signBox[0]) * Theme.RING_OUTER;
        float ink = dp(Theme.RAIL_CHEVRON_H_DP + Theme.RAIL_CHEVRON_STROKE_DP) / 2;
        return ring + dp(Theme.RAIL_ARROW_GAP_DP) + ink;
    }

    /** How far the outer edge of the toggle arrow (including its halo) reaches from the main sign's centre when collapsed. */
    float toggleReach() {
        return toggleRadius() + dp(Theme.RAIL_CHEVRON_H_DP + Theme.RAIL_CHEVRON_HALO_DP) / 2;
    }

    /** How far the middle of the off icons' band is from the main sign's centre along the rail: {@link Theme#RAIL_ICON_GAP_DP} beyond the resting ring. */
    float iconDistance() {
        float ring = SignRenderer.diameterOf(signBox[0]) * Theme.RING_OUTER;
        return ring + dp(Theme.RAIL_ICON_GAP_DP) + iconSize / 2;
    }

    /** Which side of the sign the off icons are on, -1 before it, +1 after it: away from the toggle, and while the toggle circles the sign the side it is leaving until half way, then the side it is arriving at (S149a O6). */
    static int iconSide(int grow, boolean turning, float u) {
        if (turning) {
            return u * 2 < 1 ? -1 : 1;
        }
        return before(grow) ? 1 : -1;
    }

    /** How much of their own opacity the icons keep while the toggle circles the sign: full at both ends, none half way (S149a O6). */
    static float iconTurnFade(boolean turning, float u) {
        return turning ? Math.abs(u * 2 - 1) : 1;
    }

    /** The centre of an off icon's slot across the rail (0 the HUD, 1 the chime, 2 the Visual switch): fixed slots about the axis, so an icon going leaves its slot empty (S149a O3). */
    float iconAcross(int slot) {
        return signAcross() + (slot - RailOffIcons.CHIME) * (iconSize + iconGap);
    }

    /** The toggle's centre from the sign's {u} of the way round, {along, across}: u 0 after the sign, 1 before it; {side} is +1 right or below, -1 left or above. */
    float[] arcAt(float u, int side) {
        double turn = Math.toRadians(Theme.CHEVRON_TURN_DEG * unit(u));
        return new float[] {toggleRadius() * (float) Math.cos(turn), side * toggleRadius() * (float) Math.sin(turn)};
    }

    /** The arrow's turn in degrees {u} of the way round: the arrow points away from the sign and turns half a turn, the way the toggle goes round (S145 O13). */
    static float arcAngle(boolean row, float u, int side) {
        float half = Theme.CHEVRON_TURN_DEG;
        return row ? -half / 2 + side * half * unit(u) : -side * half * unit(u);
    }

    /**
     * Where the toggle is drawn and how its arrow turns, {along, across, degrees}, in the drawing's own coordinates: at rest at the
     * head, and while it circles the sign ({@code turning}, {@code u} of the way round on {@code side}) on the half circle, turning
     * with the path (S145b, S145a O13).
     */
    float[] togglePose(float open, int grow, boolean turning, float u, int side) {
        if (!turning) {
            return new float[] {toggleAlong(open, grow), toggleAcross(), chevronAngle(open, grow)};
        }
        float[] v = arcAt(u, side);
        return new float[] {headOffset(open, grow) + signOffset(grow) + v[0], signAcross() + v[1], arcAngle(row, u, side) + chevronAngle(open)};
    }

    /** The toggle's centre across the rail. */
    float toggleAcross() {
        return width / 2;
    }

    /** The grow direction for a style: {@code before} is true when the list opens to the start (up, or left in a row). */
    static int grow(boolean row, boolean before) {
        return row ? (before ? LEFT : RIGHT) : (before ? UP : DOWN);
    }

    /** The turn of the toggle's arrow in degrees: it points where the list will open, and half a turn over the motion shows the next action (S136). */
    static float chevronAngle(float progress, int grow) {
        float half = Theme.CHEVRON_TURN_DEG;
        float base = grow == UP ? half : grow == RIGHT ? -half / 2 : grow == LEFT ? half / 2 : 0;
        return base + chevronAngle(progress);
    }

    /** The chevron's turn in degrees: half a turn over the whole motion, in step with the height (S96 C4). */
    static float chevronAngle(float progress) {
        return Theme.CHEVRON_TURN_DEG * unit(progress);
    }

    private static float unit(float v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Which button a touch at {@code x}, {@code y} in the list's own coordinates lands on, or {@link #NONE}. */
    int hit(float x, float y) {
        for (int i = 0; i < button.length; i++) {
            float[] b = button[i];
            if (x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3]) {
                return BUTTON_HITS[i];
            }
        }
        if (x >= quick[0] && x <= quick[2] && y >= quick[1] && y <= quick[3]) {
            return QUICK;
        }
        return NONE;
    }

    /**
     * What a touch at {@code x}, {@code y} in the window lands on while the list is {@code progress} open and opens toward
     * {@code grow}: the toggle's square about the arrow, or a button inside the part of the list now showing. A button
     * still hidden cannot be hit (S93 case 14).
     */
    int hit(float x, float y, float progress, int grow) {
        float along = row ? x : y;
        float across = row ? y : x;
        float head = headOffset(progress, grow);
        // The toggle is a square about the arrow, never under 56 dp, and it wins where it overlaps the ring: the sign has no tap action (S179a O3)
        float toggle = toggleAlong(progress, grow);
        if (Math.abs(along - toggle) <= chevronH / 2 && Math.abs(across - toggleAcross()) <= chevronH / 2) {
            return CHEVRON;
        }
        if (row) {
            // In the head's own coordinates; a button is hit only inside the part of either side that has opened
            float at = along - head;
            boolean inside = at >= -before * unit(progress) && at <= 0 || at >= headLen() && at <= headLen() + after * unit(progress);
            return inside ? hit(at, across) : NONE;
        }
        float open = listLen() * unit(progress);
        boolean inside = grow == UP ? along >= 0 && along <= open : along >= headLen() && along <= headLen() + open;
        if (!inside) {
            return NONE;
        }
        return hit(across, along - contentOffset(progress, grow));
    }

    /**
     * The left edges of a caption's parts when the whole group (dot, name, and the tag if {@code tagWidth} is above zero)
     * is centred on {@code axis}: {@code out[0]} the dot, {@code out[1]} the name, {@code out[2]} the tag.
     */
    static void captionLefts(float axis, float dot, float gap, float nameWidth, float tagWidth, float[] out) {
        float group = dot + gap + nameWidth + (tagWidth > 0 ? gap + tagWidth : 0);
        out[0] = axis - group / 2;
        out[1] = out[0] + dot + gap;
        out[2] = out[1] + nameWidth + gap;
    }
}
