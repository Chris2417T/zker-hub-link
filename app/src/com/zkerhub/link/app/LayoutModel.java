package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * What a touch on the Layout page does, without a view (DECISIONS S129 to S129f, S131). Pure Java on a {@link Store}, so the rules
 * run on the JVM and the page only draws and forwards points. All points are in HUD pixels; the canvas converts with its own scale.
 *
 * <p>Touch the sign to drag it, or touch near one of the area's four sides to drag that side. There is no handle: a side's zone
 * reaches {@link #touch} either way of its line. The sign wins where the two overlap, and of several sides only the nearest line
 * takes the touch. A drag stores live, so the real HUD follows the finger; it is one {@link Entry} when the finger lifts, and none
 * if nothing ended up different. Choosing a mode only changes what is shown and edited (never stored, no Undo). The mode being
 * edited is shown on the HUD, whatever the car does meanwhile; the car's mode only keeps counting in {@link HudModes}.</p>
 *
 * <p>A side stops at the sign (the drawn box of every mode that has a place, {@link HudLayout#maxInset}); the sign never moves
 * because a side did, since its place is stored in pixels.</p>
 */
final class LayoutModel {
    /** The stored settings the page reads and writes; a null value in a write removes the key. */
    interface Store {
        Map<String, ?> read();

        void write(Map<String, Object> changes);

        /** Stages drag changes in memory during a continuous drag (F4); default delegates to {@link #write} for unbuffered test stores. */
        default void stage(Map<String, Object> changes) {
            write(changes);
        }

        /** Commits any staged drag changes in one edit; default is a no-op for unbuffered test stores. */
        default void commit() {
        }

        /** Discards staged drag changes without writing; default is a no-op for unbuffered test stores. */
        default void cancel() {
        }
    }

    /**
     * What a touch can take. Constants of a class, not an enum, so the count of parts is not a number in this UI class (the class-file check allows
     * none above 8); compared by identity, like an enum.
     */
    static final class Part {
        static final Part NONE = new Part("NONE");
        static final Part SIGN = new Part("SIGN");
        static final Part ARROW_LEFT = new Part("ARROW_LEFT");
        static final Part ARROW_RIGHT = new Part("ARROW_RIGHT");
        static final Part POWER = new Part("POWER");
        /** The sprint meter's frozen sample (builder-34 S3), dragged like the power bar. */
        static final Part SPRINT = new Part("SPRINT");
        static final Part LEFT = new Part("LEFT");
        static final Part TOP = new Part("TOP");
        static final Part RIGHT = new Part("RIGHT");
        static final Part BOTTOM = new Part("BOTTOM");
        /** An edge band of the turn-signal looks, dragged along its edge only (hud-edge-glow D7, D9). */
        static final Part BAND_LEFT = new Part("BAND_LEFT");
        static final Part BAND_RIGHT = new Part("BAND_RIGHT");
        private final String name;

        private Part(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** One change for the Undo bar: what it is called, which mode owns it, the keys it may have changed and (for a reset) the writes. */
    static final class Entry {
        final String label;
        final HudMode mode;
        final String[] keys;
        final Map<String, Object> writes;

        Entry(String label, HudMode mode, String[] keys, Map<String, Object> writes) {
            this.label = label;
            this.mode = mode;
            this.keys = keys;
            this.writes = writes;
        }
    }

    private final Store store;
    private final HudModes modes;
    private final Anim.Place at = new Anim.Place();
    /** How far from a side's line a touch still takes that side, in HUD pixels (48 dp on the canvas); also the least side of the sign's target. */
    private float zone;
    /** How far inside its line a side takes a touch, in HUD pixels (CP51); the outside reach is {@link #zone}. */
    private float zoneIn;
    private Part part = Part.NONE;
    private float gripX;
    private float gripY;
    private HudMode owner;
    private String[] dragKeys = new String[0];
    private Map<String, Object> before = new HashMap<>();
    private int[] placeBefore;
    /** The two arrows' boxes when an arrow drag began, flattened, so a drag that ends where it began is no change. */
    private int[] arrowBefore;
    /** The power bar's box when a power-bar drag began, so a drag that ends where it began is no change. */
    private int[] powerBefore;
    /** The sprint meter's box when its drag began, so a drag that ends where it began is no change. */
    private int[] sprintBefore;
    private Entry last;
    /** The HUD pixels the canvas shows (left, top, width, height), or null when there is no canvas: a dragged side stops at its edge (L8). */
    private float[] view;
    /** Whether the other two modes' items are drawn as ghosts: never stored, off when the page opens (L8). */
    private boolean ghosts;
    private int cruise;
    /** The last Align: the values its keys held before and the stored settings it left, so "Undo align" is offered until anything else changes (L8). */
    private HudMode aligned;
    private Map<String, Object> alignedBefore;
    private Map<String, Object> alignedAfter;
    /** Whether the sides' sign places have been made to match what is drawn: done at the first move, after the Undo snapshot of the touch. */
    private boolean fixed;

    LayoutModel(Store store, HudModes modes, Anim.Clock clock) {
        this.store = store;
        this.modes = modes;
    }

    /** The zone in HUD pixels for a touch size in screen pixels on a canvas that is {@code canvasPx} wide for the 1440 pixel display. */
    static float zoneHud(float touchPx, float canvasPx) {
        return zoneHud(touchPx, canvasPx, Theme.HUD_WIDTH_PX);
    }

    /** As above for a canvas {@code canvasPx} wide that shows {@code viewPx} HUD pixels across (L8). */
    static float zoneHud(float touchPx, float canvasPx, float viewPx) {
        return touchPx * viewPx / canvasPx;
    }

    void touch(float zoneHud) {
        touch(zoneHud, zoneHud);
    }

    /** The outside and the inside reach of a side, in HUD pixels (CP51). */
    void touch(float zoneOut, float zoneIn) {
        this.zone = zoneOut;
        this.zoneIn = zoneIn;
    }

    /** The page is on screen: it edits the car's mode first, with the sign where it is; the ghosts are off. */
    void open() {
        modes.edit(modes.car());
        ghosts = false;
        cruise = 0;
        sync();
    }

    /** The page is left: any in-progress drag is committed, the HUD goes back to the car's mode, and "Undo align" is gone. */
    void close() {
        if (part != Part.NONE) {
            up();
        }
        modes.edit(null);
        part = Part.NONE;
        aligned = null;
    }

    /** The canvas's view in HUD pixels (left, top, width, height); a dragged side stops at its edge. Null: no limit. */
    void view(float[] next) {
        view = next == null ? null : next.clone();
    }

    /** Turns the ghosts of the other two modes on or off: never stored. */
    void ghosts(boolean on) {
        ghosts = on;
    }

    boolean ghosts() {
        return ghosts;
    }

    /** The cruise circles drawn as reference markings (L14): 0 none, 1 cruise, 2 both; never stored, off when the page opens. Anything else is none. */
    void cruise(int choice) {
        cruise = choice == 1 || choice == 2 ? choice : 0;
    }

    int cruise() {
        return cruise;
    }

    /** The mode being edited. */
    HudMode mode() {
        return modes.editing() != null ? modes.editing() : modes.car();
    }

    /** Chooses the mode to edit and show: view only, nothing stored, no Undo entry. The canvas shows that mode's place at once (L12: the page jumps); the real HUD glides. */
    void choose(HudMode next) {
        if (next == mode()) {
            return;
        }
        part = Part.NONE;
        modes.edit(next);
        int[] b = HudPlaces.box(store.read(), next);
        at.x = b[0];
        at.y = b[1];
    }

    /** Puts the canvas's sign at the stored place of the edited mode with no motion, after an Undo or a change made elsewhere. */
    void sync() {
        int[] b = HudPlaces.box(store.read(), mode());
        at.x = b[0];
        at.y = b[1];
    }

    /** The store the model reads and writes, for the position control. */
    Store store() {
        return store;
    }

    /** The stored settings, for the canvas to draw from. */
    Map<String, ?> read() {
        return store.read();
    }

    int[] area() {
        return HudPlaces.area(store.read());
    }

    int size() {
        return HudPlaces.size(store.read());
    }

    boolean signOn() {
        return SettingsCodec.bool(store.read(), SettingsCodec.HUD_ON, true);
    }

    /** The sign's drawn box as the canvas shows it now (left, top, side), inside the area. */
    int[] shown() {
        return HudLayout.box(Math.round(at.x), Math.round(at.y), size(), area());
    }

    Part dragging() {
        return part;
    }

    /** The edited mode's two arrows as the canvas shows them: left, top, width, height each (the left arrow's, then the right's). */
    int[][] arrows() {
        return HudArrows.boxes(store.read(), mode());
    }

    /** Whether the turn-signal arrows are switched on; off, they are not drawn and cannot be touched. */
    boolean signalsOn() {
        return HudArrows.signalsOn(store.read());
    }

    /** The edited mode's power bar as the canvas shows it: left, top, width, height, inside the area and off the car's boxes. */
    int[] power() {
        return PowerHud.box(store.read(), mode());
    }

    /** Whether the power bar is drawn: its HUD switch is on and the mode has room for it (power-bar D5); otherwise it cannot be touched. */
    boolean powerOn() {
        return PowerBar.look(store.read()).hudOn && PowerHud.room(power());
    }

    /** The edited mode's sprint meter as the canvas shows its sample: left, top, width, height, or null while its switch is off or no place clear of the sign is left. */
    int[] sprint() {
        Map<String, ?> m = store.read();
        return SprintHud.on(m) ? SprintHud.box(m, mode()) : null;
    }

    private static int[] flat(int[][] pair) {
        return new int[] {pair[0][0], pair[0][1], pair[0][2], pair[0][3], pair[1][0], pair[1][1], pair[1][2], pair[1][3]};
    }

    /** Whether the point is on one of the edge look's bands, or within one touch zone of it across its own edge: each band has its own zone, the two edges' apart. */
    private boolean edgeHit(PowerBar.Look look, int[] a, float x, float y) {
        boolean[] tops = PowerEdge.tops(look);
        for (int k = 0; k < PowerEdge.sides(look); k++) {
            int i = PowerEdge.firstSide(look) + k;
            float[] b = PowerEdge.band(a, tops[i], look.edgeThick, look.edgeLen, look.edgePos, look.edgeIn[tops[i] ? 0 : 1]);
            if (x >= b[0] && x <= b[2] && y >= b[1] - zone && y <= b[3] + zone) {
                return true;
            }
        }
        return false;
    }

    /** What a touch at this point would take: the sign, then an arrow, then the power bar, then the nearest side within the zone, or nothing. */
    Part hit(float x, float y) {
        int[] a = area();
        if (signOn()) {
            int[] b = shown();
            float side = Math.max(HudLayout.diameter(size(), a), zone);
            if (Math.abs(x - (b[0] + b[2] / 2f)) <= side / 2 && Math.abs(y - (b[1] + b[2] / 2f)) <= side / 2) {
                return Part.SIGN;
            }
        }
        if (signalsOn() && SignalLook.arrowLook(SignalLook.look(store.read()))) {
            int[][] ar = arrows();
            Part taken = Part.NONE;
            float nearest = -1;
            for (int i = 0; i < 2; i++) {
                float w = Math.max(ar[i][2], zone);
                float h = Math.max(ar[i][3], zone);
                float dx = Math.abs(x - (ar[i][0] + ar[i][2] / 2f));
                float dy = Math.abs(y - (ar[i][1] + ar[i][3] / 2f));
                if (dx <= w / 2 && dy <= h / 2 && (nearest < 0 || dx * dx + dy * dy < nearest)) {
                    nearest = dx * dx + dy * dy;
                    taken = i == 0 ? Part.ARROW_LEFT : Part.ARROW_RIGHT;
                }
            }
            if (taken != Part.NONE) {
                return taken;
            }
        }
        // how far each line is from the touch, positive on the area's side of the line
        float[] d = {x - a[0], y - a[1], a[0] + a[2] - x, a[1] + a[3] - y};
        Part[] parts = {Part.LEFT, Part.TOP, Part.RIGHT, Part.BOTTOM};
        Part best = Part.NONE;
        float nearest = Math.max(zone, zoneIn) + 1;
        for (int i = 0; i < 4; i++) {
            if (d[i] <= zoneIn && d[i] >= -zone && Math.abs(d[i]) < nearest) {
                nearest = Math.abs(d[i]);
                best = parts[i];
            }
        }
        Part band = bandAt(x, y, best != Part.NONE);
        if (band != Part.NONE) {
            return band;
        }
        PowerBar.Look pl = PowerBar.look(store.read(), mode());
        if (powerOn() && pl.hudEdge()) {
            // An edge band is grabbed one zone further in than a side, so the side wins on the area line (D9, D11)
            if (best == Part.NONE && edgeHit(pl, a, x, y)) {
                return Part.POWER;
            }
        } else if (powerOn()) {
            // The bar comes before the sides: inside its box it is taken; in its touch zone outside the box, a side within reach keeps the touch
            int[] p = power();
            boolean inBox = x >= p[0] && x <= p[0] + p[2] && y >= p[1] && y <= p[1] + p[3];
            boolean near = Math.abs(x - (p[0] + p[2] / 2f)) <= Math.max(p[2], zone) / 2 && Math.abs(y - (p[1] + p[3] / 2f)) <= Math.max(p[3], zone) / 2;
            if (inBox || near && best == Part.NONE) {
                return Part.POWER;
            }
        }
        int[] sp = sprint();
        if (sp != null && x >= sp[0] && x <= sp[0] + sp[2] && y >= sp[1] && y <= sp[1] + sp[3]) {
            return Part.SPRINT;
        }
        return best;
    }

    /** The edge band of a side as the canvas shows it (the scene's box), or null for an arrow look, switched off, or a side that fell back to the arrow. */
    int[] bandRect(int side) {
        Map<String, ?> m = store.read();
        SignalSpec s = SignalSpec.of(m, mode());
        if (!signalsOn() || !SignalLook.hasPlace(s.look)) {
            return null;
        }
        int[][] ar = arrows();
        SignalScene sc = SignalScene.build(s, ar[0], ar[1]);
        return sc.fellBack(side) ? null : sc.side[side].bounds.clone();
    }

    /** The band a touch takes: its box widened inward by both reaches, so a side of the area within its inner reach of its line still wins (D9); the nearer centre of the two. */
    private Part bandAt(float x, float y, boolean sideNear) {
        SignalSpec s = SignalSpec.of(store.read(), mode());
        Part taken = Part.NONE;
        float nearest = -1;
        for (int i = 0; i < 2; i++) {
            int[] r = bandRect(i);
            if (r == null) {
                continue;
            }
            float w = zone + zoneIn;
            // D9 holds on a shared edge too: a side within the zone wins; past it the signal band is outer and is taken only on itself, so the power band inside it keeps its own touches (E7a)
            PowerBar.Look pl = PowerBar.look(store.read(), mode());
            boolean shared = SignalLook.horizontal(s.look) && powerOn() && pl.edgeIn[s.sweepBottom ? 1 : 0] > 0;
            if (sideNear) {
                continue;
            }
            if (shared) {
                w = 0;
            }
            float l = r[0];
            float t = r[1];
            float rr = r[2];
            float b = r[3];
            if (shared) {
                // the band itself, not its reach: the power band stacked inside it is not over it
                if (s.sweepBottom) {
                    t = Math.max(t, s.area[1] + s.area[3] - s.band);
                } else {
                    b = Math.min(b, s.area[1] + s.band);
                }
            }
            if (SignalLook.horizontal(s.look)) {
                if (s.sweepBottom) {
                    t -= w;
                } else {
                    b += w;
                }
            } else if (i == SignalLook.LEFT) {
                rr += w;
            } else {
                l -= w;
            }
            if (x >= l && x <= rr && y >= t && y <= b) {
                float d = Math.abs(SignalLook.horizontal(s.look) ? x - (r[0] + r[2]) / 2f : y - (r[1] + r[3]) / 2f);
                if (nearest < 0 || d < nearest) {
                    nearest = d;
                    taken = i == 0 ? Part.BAND_LEFT : Part.BAND_RIGHT;
                }
            }
        }
        return taken;
    }

    private static int side(Part p) {
        return p == Part.LEFT ? 0 : p == Part.TOP ? 1 : p == Part.RIGHT ? 2 : 3;
    }

    private static float line(Part p, int[] a) {
        return p == Part.LEFT ? a[0] : p == Part.TOP ? a[1] : p == Part.RIGHT ? a[0] + a[2] : a[1] + a[3];
    }

    /** A finger lands. True when it took the sign or a side (the page keeps the touch); false when the page should scroll. */
    boolean down(float x, float y) {
        Part p = hit(x, y);
        if (p == Part.NONE) {
            return false;
        }
        part = p;
        owner = mode();
        Map<String, ?> m = store.read();
        int[] a = HudPlaces.area(m);
        if (p == Part.SIGN) {
            int[] b = shown();
            gripX = x - b[0];
            gripY = y - b[1];
            dragKeys = HudPlaces.choice(m) != 0 ? HudPlaces.placeKeys() : owner.keys.clone();
        } else if (p == Part.ARROW_LEFT || p == Part.ARROW_RIGHT) {
            int[] b = arrows()[p == Part.ARROW_LEFT ? 0 : 1];
            gripX = x - b[0];
            gripY = y - b[1];
            dragKeys = HudArrows.keys(owner);
        } else if (p == Part.BAND_LEFT || p == Part.BAND_RIGHT) {
            int bs = p == Part.BAND_LEFT ? SignalLook.LEFT : SignalLook.RIGHT;
            int look = SignalLook.look(m);
            float centre = SignalLook.bandCentre(m, a, look, bs);
            gripX = SignalLook.horizontal(look) ? x - centre : 0;
            gripY = SignalLook.horizontal(look) ? 0 : y - centre;
            dragKeys = SettingsCodec.SIGNAL_POS_KEYS.clone();
        } else if (p == Part.POWER) {
            int[] b = power();
            gripX = x - b[0];
            gripY = y - b[1];
            dragKeys = PowerHud.dragKeys(m, owner);
        } else if (p == Part.SPRINT) {
            int[] b = sprint();
            gripX = x - b[0];
            gripY = y - b[1];
            dragKeys = SprintHud.placeKeys();
        } else {
            boolean across = p == Part.LEFT || p == Part.RIGHT;
            gripX = across ? x - line(p, a) : 0;
            gripY = across ? 0 : y - line(p, a);
            // The four insets (the area may hold one back) and every sign place: a side drag may not move any sign, so a place that was outside the area (an old value,
            // a Reset elsewhere) is first stored as the place that is drawn
            dragKeys = new String[SettingsCodec.HUD_INSETS.length + 2 * HudMode.values().length];
            dragKeys[0] = SettingsCodec.HUD_INSETS[side(p)];
            int at = 1;
            for (String key : SettingsCodec.HUD_INSETS) {
                if (!key.equals(dragKeys[0])) {
                    dragKeys[at++] = key;
                }
            }
            for (HudMode mode : HudMode.values()) {
                dragKeys[at++] = mode.keys[0];
                dragKeys[at++] = mode.keys[1];
            }
        }
        before = new HashMap<>();
        for (String k : dragKeys) {
            before.put(k, m.get(k));
        }
        fixed = p == Part.BAND_LEFT || p == Part.BAND_RIGHT || p == Part.SIGN || p == Part.ARROW_LEFT || p == Part.ARROW_RIGHT || p == Part.POWER || p == Part.SPRINT;
        placeBefore = HudPlaces.place(m, owner);
        arrowBefore = flat(arrows());
        powerBefore = power();
        sprintBefore = sprint();
        return true;
    }

    /** The keys this drag may change, for the Undo snapshot taken when it starts. */
    String[] dragKeys() {
        return dragKeys;
    }

    /** The mode this drag belongs to; drags in different modes never share an Undo entry. */
    HudMode owner() {
        return owner;
    }

    /** The finger moves: the new place is stored at once. */
    void move(float x, float y) {
        if (part == Part.NONE) {
            return;
        }
        Map<String, ?> m = store.read();
        if (part == Part.SIGN) {
            int[] b = HudLayout.box(Math.round(x - gripX), Math.round(y - gripY), HudPlaces.size(m), HudPlaces.area(m));
            // A dragged sign is a custom place: a chosen place is cleared first, each mode keeping what it shows (S154c P3)
            Map<String, Object> writes = HudPlaces.release(m, HudPlaces.size(m));
            writes.putAll(HudPlaces.set(owner, b[0], b[1]));
            store.stage(writes);
            at.x = b[0];
            at.y = b[1];
            return;
        }
        if (part == Part.ARROW_LEFT || part == Part.ARROW_RIGHT) {
            // The arrow goes where the finger holds it; the pair is matched, cut to the area and moved off the car's boxes as the switches say
            int side = part == Part.ARROW_LEFT ? HudArrows.LEFT : HudArrows.RIGHT;
            int left = Math.round(x - gripX);
            store.stage(HudArrows.drag(m, owner, side, HudArrows.insetOf(m, side, left), Math.round(y - gripY)));
            return;
        }
        if (part == Part.BAND_LEFT || part == Part.BAND_RIGHT) {
            // A band moves along its edge only: its position follows the finger on that axis and nothing else is written
            int look = SignalLook.look(m);
            float along = SignalLook.horizontal(look) ? x - gripX : y - gripY;
            store.stage(SignalLook.moveWrites(m, part == Part.BAND_LEFT ? SignalLook.LEFT : SignalLook.RIGHT, SignalLook.positionOf(area(), look, along)));
            return;
        }
        if (part == Part.POWER) {
            // The bar goes where the finger holds it, cut to the area and moved off the car's boxes for the mode
            store.stage(PowerHud.drag(m, owner, Math.round(x - gripX), Math.round(y - gripY)));
            return;
        }
        if (part == Part.SPRINT) {
            // The meter goes where the finger holds it, cut to the area and moved the least that clears the sign (H10)
            store.stage(SprintHud.drag(m, owner, Math.round(x - gripX), Math.round(y - gripY)));
            return;
        }
        if (!fixed) {
            fixed = true;
            Map<String, Object> fix = new HashMap<>();
            for (HudMode mode : HudMode.values()) {
                int[] stored = HudPlaces.stored(m, mode);
                if (stored != null) {
                    int[] shown = HudPlaces.box(m, mode);
                    if (shown[0] != stored[0] || shown[1] != stored[1]) {
                        fix.putAll(HudPlaces.set(mode, shown[0], shown[1]));
                    }
                }
            }
            if (!fix.isEmpty()) {
                store.stage(fix);
            }
        }
        m = store.read();
        int s = side(part);
        float at = part == Part.LEFT || part == Part.RIGHT ? x - gripX : y - gripY;
        if (view != null) {
            // The line stops at the edge of what the canvas shows; the view refits when the finger lifts (L8)
            boolean across = part == Part.LEFT || part == Part.RIGHT;
            float lo = across ? view[0] : view[1];
            at = Math.max(lo, Math.min(lo + (across ? view[2] : view[3]), at));
        }
        int span = s % 2 == 0 ? Theme.HUD_WIDTH_PX : Theme.HUD_HEIGHT_PX;
        float inset = s < 2 ? at : span - at;
        int rounded = Math.round(inset / Theme.HUD_INSET_STEP) * Theme.HUD_INSET_STEP;
        store.stage(HudPlaces.sideWrites(m, s, rounded));
    }

    /** The finger lifts or the touch is cancelled: one entry when something ended up different, else null. */
    Entry up() {
        if (part == Part.NONE) {
            return null;
        }
        Part was = part;
        part = Part.NONE;
        Map<String, ?> m = store.read();
        boolean changed;
        if (was == Part.ARROW_LEFT || was == Part.ARROW_RIGHT) {
            changed = !java.util.Arrays.equals(arrowBefore, flat(HudArrows.boxes(m, owner)));
            if (!changed) {
                // Out and back to where it began: nothing is left stored, not even the place the match switches wrote for the other arrow
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        } else if (was == Part.BAND_LEFT || was == Part.BAND_RIGHT) {
            // Compared by value: a position moved out and back is 0 again, and no key left stored differs from none
            changed = SignalLook.position(before, SignalLook.LEFT) != SignalLook.position(m, SignalLook.LEFT)
                    || SignalLook.position(before, SignalLook.RIGHT) != SignalLook.position(m, SignalLook.RIGHT);
            if (!changed) {
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        } else if (was == Part.POWER) {
            changed = !java.util.Arrays.equals(powerBefore, power());
            if (!changed) {
                // Out and back to where it began: the mode goes back to having no place of its own if it had none
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        } else if (was == Part.SPRINT) {
            changed = !java.util.Arrays.equals(sprintBefore, sprint());
            if (!changed) {
                // Out and back to where it began: the mode goes back to having no place of its own if it had none
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        } else if (was == Part.SIGN) {
            int[] now = HudPlaces.place(m, owner);
            changed = now[0] != placeBefore[0] || now[1] != placeBefore[1];
            if (!changed) {
                // Out and back to where it began: a mode that had no place of its own goes back to having none
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        } else {
            String key = dragKeys[0];
            Object was0 = before.get(key);
            Object now = m.get(key);
            changed = was0 == null ? now != null : !was0.equals(now);
            if (!changed) {
                // The side ended where it began: nothing is left stored, not even a place made to match what was drawn
                Map<String, Object> back = new HashMap<>();
                for (String k : dragKeys) {
                    back.put(k, before.get(k));
                }
                store.stage(back);
            }
        }
        store.commit();
        if (!changed) {
            return null;
        }
        String what = was == Part.SIGN ? "HUD sign" : was == Part.ARROW_LEFT || was == Part.ARROW_RIGHT ? "HUD arrow" : was == Part.POWER ? "HUD power bar" : was == Part.SPRINT ? "HUD sprint meter" : was == Part.BAND_LEFT || was == Part.BAND_RIGHT ? "Turn signal band" : "HUD area";
        last = new Entry(what + " · " + owner.label, owner, dragKeys, null);
        return last;
    }

    /** What Reset area would change: the four insets to their defaults and the edited mode's sign (Standard to its seed, the others to a copy of Standard); null when nothing would change. */
    Entry prepareReset() {
        Map<String, ?> m = store.read();
        HudMode mode = mode();
        int[] defaults = {Theme.HUD_INSET_LEFT, Theme.HUD_INSET_TOP, Theme.HUD_INSET_RIGHT, Theme.HUD_INSET_BOTTOM};
        int[] fresh = HudLayout.area(defaults[0], defaults[1], defaults[2], defaults[3]);
        Map<String, Object> w = new HashMap<>();
        // A chosen place is custom once the sign is put back: the other modes keep what they show
        w.putAll(HudPlaces.release(m, HudPlaces.size(m), fresh));
        for (int i = 0; i < 4; i++) {
            w.put(SettingsCodec.HUD_INSETS[i], defaults[i]);
        }
        w.putAll(HudPlaces.reset(m, mode, fresh));
        w.putAll(HudArrows.reset(mode));
        w.putAll(PowerHud.reset(m, mode));
        boolean changed = false;
        for (Map.Entry<String, Object> e : w.entrySet()) {
            Object now = m.get(e.getKey());
            if (e.getValue() == null ? now != null : !e.getValue().equals(now)) {
                changed = true;
            }
        }
        if (!changed) {
            return null;
        }
        String[] keys = new String[w.size()];
        w.keySet().toArray(keys);
        return new Entry("HUD area and " + mode.label + " sign back to default", mode, keys, w);
    }

    /**
     * What turning a match switch over would change (D4, D6): the switch itself and, when it goes on, in every mode the other arrow taking
     * that mode's last dragged arrow's value, cut and moved off the car's boxes. One entry for all of it: its keys are the two switches and
     * every arrow key, so an Undo puts the switch and every arrow back. {@code height}: "Match height", else "Match distance from edges".
     */
    Entry prepareSwitch(boolean height) {
        Map<String, ?> m = store.read();
        boolean was = height ? HudArrows.matchHeight(m) : HudArrows.matchDistance(m);
        Map<String, Object> w = new HashMap<>();
        w.put(height ? SettingsCodec.HUD_MATCH_HEIGHT : SettingsCodec.HUD_MATCH_DISTANCE, !was);
        if (!was) {
            w.putAll(HudArrows.match(m, height, !height));
        }
        String name = height ? "Match height" : "Match distance from edges";
        return new Entry(name + (was ? " off" : " on"), mode(), HudArrows.allKeys(), w);
    }

    /**
     * What a place button would change: the chosen place, which each mode works out from its own car table (S154c P2). The edited
     * mode owns the entry, so an Undo shows it again. Null when the place is already the chosen one.
     */
    Entry prepareChoose(int choice) {
        if (HudPlaces.choice(store.read()) == choice) {
            return null;
        }
        HudMode mode = mode();
        return new Entry(HudPlaces.CHOICE_NAMES[choice - 1] + " · " + mode.label, mode, HudPlaces.placeKeys(), HudPlaces.choose(choice));
    }

    /** Makes the writes of {@link #prepareReset} or {@link #prepareChoose}. */
    void commit(Entry reset) {
        store.write(reset.writes);
        last = reset;
        sync();
    }

    /** After an Undo that restored an entry: the canvas shows the mode that entry belongs to, at its place; null when nothing was undone. */
    HudMode undone() {
        if (last == null) {
            return null;
        }
        HudMode mode = last.mode;
        last = null;
        part = Part.NONE;
        modes.edit(mode);
        sync();
        return mode;
    }

    /** Notes a change the position control made as the one an Undo takes back: the canvas then shows its mode (A3). */
    Entry record(String label, HudMode mode, String[] keys) {
        last = new Entry(label, mode, keys, null);
        return last;
    }

    /** The entry an Undo would take back now, or null. */
    Entry last() {
        return last;
    }

    /** A new owner for the Undo series of one Align: never a HUD mode and never another Align's, so an Align and a drag, or two Aligns, are never one entry (L8, L10a). */
    Object alignOwner() {
        return new Object();
    }

    /**
     * What Align all modes would change from the open mode (L8): one entry whose keys are every key it may touch and whose label is the result line.
     * Null when nothing would change. The page opens the Undo series of a new {@link #alignOwner} with these keys, then calls {@link #commitAlign}.
     */
    Entry prepareAlign() {
        LayoutAlign.Plan p = LayoutAlign.plan(store.read(), mode());
        return p.changed ? new Entry(p.line, p.source, p.keys, p.writes) : null;
    }

    /** Makes an Align: keeps what its keys held and what is stored after, for {@link #undoAlign}, and shows the mode it came from. */
    void commitAlign(Entry e) {
        alignedBefore = new HashMap<>();
        for (String k : e.keys) {
            alignedBefore.put(k, store.read().get(k));
        }
        store.write(e.writes);
        alignedAfter = new HashMap<String, Object>(store.read());
        aligned = e.mode;
        last = e;
        sync();
    }

    /** Whether "Undo align" is offered: an Align was made, the page has not been left, and nothing stored has changed since (L8). */
    boolean canUndoAlign() {
        return aligned != null && alignedAfter.equals(new HashMap<String, Object>(store.read()));
    }

    /** Takes the last Align back: every key as it was (a key that was absent is absent again); the mode it came from is shown. Null when it is no longer offered. */
    HudMode undoAlign() {
        if (!canUndoAlign()) {
            return null;
        }
        HudMode source = aligned;
        store.write(alignedBefore);
        aligned = null;
        last = null;
        part = Part.NONE;
        modes.edit(source);
        sync();
        return source;
    }

    /** The kinds of ghost: the sign, a turn-signal arrow, the power bar or meter. */
    static final int GHOST_SIGN = 0;
    static final int GHOST_ARROW = 1;
    static final int GHOST_POWER = 2;

    /** One item of another mode, drawn dashed in that mode's colour while the ghosts are on; never touchable, never stored. */
    static final class Ghost {
        final HudMode mode;
        final int kind;
        final int[] box;

        Ghost(HudMode mode, int kind, int[] box) {
            this.mode = mode;
            this.kind = kind;
            this.box = box;
        }
    }

    /** The other two modes' items that are on, as the HUD would draw them there; empty while the ghosts are off. A sign box is left, top, side, side. */
    java.util.List<Ghost> ghostItems() {
        java.util.List<Ghost> out = new java.util.ArrayList<>();
        if (!ghosts) {
            return out;
        }
        Map<String, ?> m = store.read();
        for (HudMode other : HudMode.values()) {
            if (other == mode()) {
                continue;
            }
            if (signOn()) {
                int[] b = HudPlaces.box(m, other);
                out.add(new Ghost(other, GHOST_SIGN, new int[] {b[0], b[1], b[2], b[2]}));
            }
            if (signalsOn() && SignalLook.arrowLook(SignalLook.look(m))) {
                for (int[] a : HudArrows.boxes(m, other)) {
                    out.add(new Ghost(other, GHOST_ARROW, a));
                }
            }
            PowerBar.Look look = PowerBar.look(m, other);
            int[] p = PowerHud.box(m, other);
            if (look.hudOn && !look.hudEdge() && PowerHud.room(p)) {
                out.add(new Ghost(other, GHOST_POWER, p));
            }
        }
        return out;
    }
}
