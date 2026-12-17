package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Which HUD mode each app element is placed for (DECISIONS S129e, S129f, S131). Pure Java. The car's Dynamic switch ("1" / "0")
 * and live HUD navigation projection ("1" / "0") are combined with per-element auto-shift switches and shift style (saved per-mode
 * layout in any direction, or left-only shift matching the car's own measured gear/environment shift distance).
 *
 * <p>The first known value after a start or a wake puts elements in place at once ({@link Move#SNAP}); every later change glides
 * ({@link Move#GLIDE}). While the Layout page is open the mode being edited is the one shown and the car's mode only keeps
 * counting; leaving the page returns to the car's mode with one glide.</p>
 */
final class HudModes {
    static final int ITEM_SIGN = 0;
    static final int ITEM_SIGNALS = 1;
    static final int ITEM_POWER = 2;
    static final int ITEM_SPRINT = 3;
    static final int ITEM_COUNT = 4;
    static final String[] ITEM_NAMES = {"Speed limit", "Turn signals", "Power bar", "Sprint"};
    /** Glide each enabled element to its saved Dynamic / Navigation layout (any direction). */
    static final int STYLE_LAYOUT = 0;
    /** Keep each enabled element at its Standard height and shift left only by the car's measured shift distance. */
    static final int STYLE_CAR = 1;

    /** How elements should reach the mode now shown. */
    enum Move {
        NONE, SNAP, GLIDE
    }

    interface Listener {
        void onShown(Move move);
    }

    private static final HudModes SHARED = new HudModes();

    private final List<Listener> listeners = new ArrayList<>();
    private HudMode car = HudMode.STANDARD;
    private boolean dynamicOn;
    private boolean navOn;
    private final boolean[] allowDynamic = new boolean[] {true, true, true, true};
    private final boolean[] allowNav = new boolean[] {false, false, false, false};
    private int shiftStyle = STYLE_LAYOUT;
    private boolean known;
    private HudMode editing;

    /** The one object the drive and the Layout page share. */
    static HudModes shared() {
        return SHARED;
    }

    /** Measured left shift (px) of the car's own HUD gear from Standard to Dynamic view. */
    static int carShiftDynamicPx() {
        return Math.max(0, Theme.HUD_CAR_ROWS[0][Theme.HUD_CAR_GEAR_ROW][0] - Theme.HUD_CAR_ROWS[1][Theme.HUD_CAR_GEAR_ROW][0]);
    }

    /** Measured left shift (px) of the car's own HUD gear from Dynamic view to Navigation. */
    static int carShiftNavPx() {
        return Math.max(0, Theme.HUD_CAR_ROWS[1][Theme.HUD_CAR_GEAR_ROW][0] - Theme.HUD_CAR_ROWS[2][Theme.HUD_CAR_GEAR_ROW][0]);
    }

    /** The car's mode from the text of one read, or null when the text is not exactly 1 or 0. */
    static HudMode parse(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.equals("1")) {
            return HudMode.DYNAMIC;
        }
        return t.equals("0") ? HudMode.STANDARD : null;
    }

    private static Boolean parseFlag(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.equals("1")) {
            return Boolean.TRUE;
        }
        return t.equals("0") ? Boolean.FALSE : null;
    }

    private static boolean any(boolean[] flags) {
        for (boolean f : flags) {
            if (f) {
                return true;
            }
        }
        return false;
    }

    private HudMode effectiveCar() {
        if (any(allowNav) && navOn) {
            return HudMode.NAVIGATION;
        }
        if (any(allowDynamic) && dynamicOn) {
            return HudMode.DYNAMIC;
        }
        return HudMode.STANDARD;
    }

    private int[] snapshot() {
        int n = allowDynamic.length;
        int[] s = new int[n + n + 1];
        for (int i = 0; i < n; i++) {
            s[i + i] = modeFor(i).ordinal();
            s[i + i + 1] = carShiftLeftPx(i);
        }
        s[n + n] = shown().ordinal();
        return s;
    }

    void listen(Listener l) {
        if (!listeners.contains(l)) {
            listeners.add(l);
        }
    }

    void unlisten(Listener l) {
        listeners.remove(l);
    }

    HudMode car() {
        return car;
    }

    boolean dynamicShiftEnabled() {
        return any(allowDynamic);
    }

    boolean dynamicShiftEnabled(int item) {
        return item >= 0 && item < ITEM_COUNT && allowDynamic[item];
    }

    boolean navShiftEnabled() {
        return any(allowNav);
    }

    boolean navShiftEnabled(int item) {
        return item >= 0 && item < ITEM_COUNT && allowNav[item];
    }

    int shiftStyle() {
        return shiftStyle;
    }

    boolean dynamicActive() {
        return dynamicOn;
    }

    boolean navActive() {
        return navOn;
    }

    /** The aggregate mode shown (for status text and Layout page editing). */
    HudMode shown() {
        return editing != null ? editing : car;
    }

    /** The effective HUD mode for one element ({@code ITEM_*}). While editing on LayoutPage, returns the edited mode. */
    HudMode modeFor(int item) {
        if (editing != null) {
            return editing;
        }
        if (item >= 0 && item < ITEM_COUNT) {
            if (allowNav[item] && navOn) {
                return HudMode.NAVIGATION;
            }
            if (allowDynamic[item] && dynamicOn) {
                return HudMode.DYNAMIC;
            }
        }
        return HudMode.STANDARD;
    }

    /** Left-only shift distance in HUD pixels for one element when {@link #STYLE_CAR} is active (0 in {@link #STYLE_LAYOUT} or while editing). */
    int carShiftLeftPx(int item) {
        if (editing != null || shiftStyle != STYLE_CAR || item < 0 || item >= ITEM_COUNT) {
            return 0;
        }
        int dx = 0;
        if (allowDynamic[item] && dynamicOn) {
            dx += carShiftDynamicPx();
        }
        if (allowNav[item] && navOn) {
            dx += carShiftNavPx();
        }
        return dx;
    }

    /** Shifts a {@code [left, top, width, height]} box left by {@code dx} pixels, clamped inside {@code area}. */
    static int[] shiftBoxLeft(int[] box, int dx, int[] area) {
        if (box == null || dx == 0) {
            return box;
        }
        int minLeft = area[0];
        int maxLeft = area[0] + Math.max(0, area[2] - box[2]);
        int left = Math.max(minLeft, Math.min(maxLeft, box[0] - dx));
        return new int[] {left, box[1], box[2], box[3]};
    }

    /** Resolved HUD sign box {@code [left, top, side]} for the current per-element shift settings. */
    int[] resolveSignBox(Map<String, ?> stored, int[] area, int sizePct) {
        if (editing != null || shiftStyle == STYLE_LAYOUT) {
            return HudPlaces.box(stored, modeFor(ITEM_SIGN));
        }
        int[] base = HudPlaces.box(stored, HudMode.STANDARD);
        int dx = carShiftLeftPx(ITEM_SIGN);
        return dx == 0 ? base : HudLayout.box(base[0] - dx, base[1], sizePct, area);
    }

    /** Resolved HUD turn-signal arrow boxes {@code [[l,t,w,h], [l,t,w,h]]} for the current per-element shift settings. */
    int[][] resolveArrows(Map<String, ?> stored, int[] area) {
        if (editing != null || shiftStyle == STYLE_LAYOUT) {
            return HudArrows.boxes(stored, modeFor(ITEM_SIGNALS));
        }
        int[][] base = HudArrows.boxes(stored, HudMode.STANDARD);
        int dx = carShiftLeftPx(ITEM_SIGNALS);
        if (dx == 0) {
            return base;
        }
        return new int[][] {shiftBoxLeft(base[0], dx, area), shiftBoxLeft(base[1], dx, area)};
    }

    /** Resolved HUD turn-signal spec for the current per-element shift settings. */
    SignalSpec resolveSignalSpec(Map<String, ?> stored) {
        HudMode m = editing != null ? editing : shiftStyle == STYLE_CAR ? HudMode.STANDARD : modeFor(ITEM_SIGNALS);
        return SignalSpec.of(stored, m);
    }

    /** Resolved HUD power bar box {@code [left, top, w, h]} for the current per-element shift settings. */
    int[] resolvePowerBox(Map<String, ?> stored, int[] area) {
        if (editing != null || shiftStyle == STYLE_LAYOUT) {
            return PowerHud.box(stored, modeFor(ITEM_POWER));
        }
        int[] base = PowerHud.box(stored, HudMode.STANDARD);
        int dx = carShiftLeftPx(ITEM_POWER);
        if (dx == 0 || base[2] <= 0 || PowerBar.look(stored, HudMode.STANDARD).hudEdge()) {
            return base;
        }
        return shiftBoxLeft(base, dx, area);
    }

    /** Resolved HUD sprint meter box {@code [left, top, w, h]} (or null) for the current per-element shift settings. */
    int[] resolveSprintBox(Map<String, ?> stored, int[] area) {
        if (editing != null || shiftStyle == STYLE_LAYOUT) {
            return SprintHud.box(stored, modeFor(ITEM_SPRINT));
        }
        int[] base = SprintHud.box(stored, HudMode.STANDARD);
        return shiftBoxLeft(base, carShiftLeftPx(ITEM_SPRINT), area);
    }

    boolean known() {
        return known;
    }

    /** A start or a wake: the next known value snaps. The last mode stays until then. */
    void reset() {
        known = false;
    }

    /** Updates all elements' Dynamic view and Navigation switches uniformly; glides if any element moves. */
    Move setShifts(boolean dynamicShift, boolean navShift) {
        boolean[] d = new boolean[ITEM_COUNT];
        boolean[] n = new boolean[ITEM_COUNT];
        Arrays.fill(d, dynamicShift);
        Arrays.fill(n, navShift);
        return setShifts(d, n, shiftStyle);
    }

    /** Updates per-element Dynamic view and Navigation shift switches and shift style; glides if any element moves. */
    Move setShifts(boolean[] dynamicShifts, boolean[] navShifts, int style) {
        int[] before = snapshot();
        for (int i = 0; i < ITEM_COUNT; i++) {
            allowDynamic[i] = dynamicShifts != null && i < dynamicShifts.length ? dynamicShifts[i] : true;
            allowNav[i] = navShifts != null && i < navShifts.length && navShifts[i];
        }
        shiftStyle = style == STYLE_CAR ? STYLE_CAR : STYLE_LAYOUT;
        car = effectiveCar();
        Move move = Arrays.equals(before, snapshot()) ? Move.NONE : Move.GLIDE;
        tell(move);
        return move;
    }

    /** One read of the Dynamic switch. */
    Move onRead(String text) {
        HudMode next = parse(text);
        if (next == null) {
            return Move.NONE;
        }
        int[] before = snapshot();
        boolean first = !known;
        known = true;
        dynamicOn = next == HudMode.DYNAMIC;
        car = effectiveCar();
        Move move = Arrays.equals(before, snapshot()) ? Move.NONE : first ? Move.SNAP : Move.GLIDE;
        tell(move);
        return move;
    }

    /** One read of live HUD navigation projection (1 = active, 0 = off). */
    Move onNavRead(String text) {
        Boolean next = parseFlag(text);
        if (next == null) {
            return Move.NONE;
        }
        int[] before = snapshot();
        boolean first = !known;
        known = true;
        navOn = next.booleanValue();
        car = effectiveCar();
        Move move = Arrays.equals(before, snapshot()) ? Move.NONE : first ? Move.SNAP : Move.GLIDE;
        tell(move);
        return move;
    }

    /** The Layout page edits this mode (null: it is closed). Shown changes glide, even the first. */
    Move edit(HudMode mode) {
        int[] before = snapshot();
        editing = mode;
        Move move = Arrays.equals(before, snapshot()) ? Move.NONE : Move.GLIDE;
        tell(move);
        return move;
    }

    HudMode editing() {
        return editing;
    }

    private void tell(Move move) {
        if (move == Move.NONE) {
            return;
        }
        for (Listener l : new ArrayList<>(listeners)) {
            l.onShown(move);
        }
    }
}
