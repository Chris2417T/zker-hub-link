package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The users of the common position control (fine-position F1 to F3), each a {@link PositionTarget} over the stored settings: the sign, a turn-signal
 * arrow or band, the HUD power bar, meter or edge band, and the floating bar on the centre screen. Pure Java over a {@link LayoutModel.Store}, so the
 * JVM tests run the real rules.
 *
 * <p>Every target answers {@code takes} with the clamp and fit of its own drag, so the arrows and the sliders move an item exactly as dragging it would
 * (F3b): every HUD item is cut to the visible area only and rests over the car's boxes (L11); the sign counts from its ring (D26 fault 4); the floating bar is cut to
 * the free area. A step is taken only when the item ends exactly that far further with the other axis unchanged.</p>
 */
final class PositionTargets {
    private PositionTargets() {
    }

    /** What the Layout page's Moves chips choose between. */
    static final int ITEM_SIGN = 0;
    static final int ITEM_LEFT = 1;
    static final int ITEM_RIGHT = 2;
    static final int ITEM_POWER = 3;
    /** How many items the Moves chips always offer. */
    static final int ITEMS = 4;
    /** The sprint meter's chip (builder-34 H20): a fifth, offered only while the meter's HUD switch is on. */
    static final int ITEM_SPRINT = 4;

    /** The item a touch on the Layout canvas chooses, or -1 for a side of the area (which chooses nothing). */
    static int itemOf(LayoutModel.Part p) {
        if (p == LayoutModel.Part.SIGN) {
            return ITEM_SIGN;
        }
        if (p == LayoutModel.Part.ARROW_LEFT || p == LayoutModel.Part.BAND_LEFT) {
            return ITEM_LEFT;
        }
        if (p == LayoutModel.Part.ARROW_RIGHT || p == LayoutModel.Part.BAND_RIGHT) {
            return ITEM_RIGHT;
        }
        if (p == LayoutModel.Part.SPRINT) {
            return ITEM_SPRINT;
        }
        return p == LayoutModel.Part.POWER ? ITEM_POWER : -1;
    }

    /** The item the Layout page really moves: the chosen one, or the sign when the chosen one is off the HUD now (the signals off, or the bar with no room). */
    static int usable(Map<String, ?> m, HudMode mode, int chosen) {
        if ((chosen == ITEM_LEFT || chosen == ITEM_RIGHT) && !HudArrows.signalsOn(m)) {
            return ITEM_SIGN;
        }
        if (chosen == ITEM_POWER && !(PowerBar.look(m).hudOn && PowerHud.room(PowerHud.box(m, mode)))) {
            return ITEM_SIGN;
        }
        if (chosen == ITEM_SPRINT && (!SprintHud.on(m) || SprintHud.box(m, mode) == null)) {
            return ITEM_SIGN;
        }
        return chosen;
    }

    /** The Moves items' names in the order of the ITEM_ numbers, named by the look: the Position card's title and the control's chips (L11). */
    static String[] itemNames(Map<String, ?> m) {
        boolean band = SignalLook.hasPlace(SignalLook.look(m));
        PowerBar.Look look = PowerBar.look(m);
        return new String[] {"Sign", band ? "Left band" : "Left arrow", band ? "Right band" : "Right arrow",
            look.hudEdge() ? "Power band" : look.hudMeter() ? "Power meter" : "Power bar"};
    }

    /** The target of a Layout item in a mode: a signal arrow, or its band on a band look. */
    static PositionTarget of(LayoutModel.Store store, HudMode mode, int item) {
        Map<String, ?> m = store.read();
        int side = item == ITEM_RIGHT ? HudArrows.RIGHT : HudArrows.LEFT;
        if (item == ITEM_LEFT || item == ITEM_RIGHT) {
            return SignalLook.hasPlace(SignalLook.look(m)) ? new Band(store, mode, side) : new Arrow(store, mode, side);
        }
        if (item == ITEM_SPRINT) {
            return new Sprint(store, mode);
        }
        return item == ITEM_POWER ? new Power(store, mode) : new Sign(store, mode);
    }

    /** A store over the app's stored settings, for a page that makes targets. */
    static LayoutModel.Store store(final AppPrefs prefs) {
        return new LayoutModel.Store() {
            @Override
            public Map<String, ?> read() {
                return prefs.hudStored();
            }

            @Override
            public void write(Map<String, Object> changes) {
                prefs.writeHud(changes);
            }

            @Override
            public void stage(Map<String, Object> changes) {
                prefs.stageHud(changes);
            }

            @Override
            public void commit() {
                prefs.commitDrag();
            }

            @Override
            public void cancel() {
                AppPrefs.cancelDrag();
            }
        };
    }

    /** The screen the floating bar lives on: the free area (width, height, left, top) and the density, read when asked. */
    interface Room {
        int[] area();

        float density();
    }

    /** The screen the rail and the floating bar live on, as their window measures it. */
    static Room roomOf(final android.content.Context context) {
        return new Room() {
            @Override
            public int[] area() {
                return RailWindow.freeAreaOf(context);
            }

            @Override
            public float density() {
                return context.getResources().getDisplayMetrics().density;
            }
        };
    }

    /** The stored settings with {@code writes} laid over them (a null value removes the key): what a write would leave. */
    static Map<String, Object> overlay(Map<String, ?> m, Map<String, Object> writes) {
        Map<String, Object> out = new HashMap<>(m);
        for (Map.Entry<String, Object> w : writes.entrySet()) {
            if (w.getValue() == null) {
                out.remove(w.getKey());
            } else {
                out.put(w.getKey(), w.getValue());
            }
        }
        return out;
    }

    /** Whether {@code t} is still the item a touch began on ({owner, name} kept when it began; the sign's keys change when its first step clears a chosen place, so they are not the test); true when no touch is open. */
    static boolean sameItem(Object[] held, PositionTarget t) {
        return held == null || held[0].equals(t.owner()) && held[1].equals(t.name());
    }

    /** Whether a step of {@code k} units in the direction would be taken exactly: the axis is free and the item would stand there with the other axis unchanged. */
    static boolean fits(PositionTarget t, int dx, int dy, int k) {
        if (dx != 0 && t.locked(true) || dy != 0 && t.locked(false)) {
            return false;
        }
        int[] at = t.at();
        return t.takes(at[0] + dx * k, at[1] + dy * k);
    }

    /** Whether a bar drawn as {@code now} after a step stands at the asked place with the length it had ({@code was}): a step that would draw it shorter or longer is refused. */
    static boolean standsAt(int[] now, int[] area, int across, int down, int[] was) {
        return now[0] == area[0] + across && now[1] == area[1] + down && now[2] == was[2] && now[3] == was[3];
    }

    /** Whether the stored writes change anything now. */
    static boolean changes(Map<String, ?> m, Map<String, Object> writes) {
        for (Map.Entry<String, Object> w : writes.entrySet()) {
            Object now = m.get(w.getKey());
            if (w.getValue() == null ? now != null : !w.getValue().equals(now)) {
                return true;
            }
        }
        return false;
    }

    /** The line under the item's name: why an arrow is dimmed, or nothing. */
    static String state(PositionTarget t) {
        if (t.locked(true) && t.locked(false)) {
            return "No room for it here";
        }
        if (t.locked(false)) {
            return "A band moves along its edge only";
        }
        int[] at = t.at();
        int[] span = t.span();
        List<String> edges = new ArrayList<>();
        if (at[0] <= span[0]) {
            edges.add("left");
        }
        if (at[0] >= span[1]) {
            edges.add("right");
        }
        if (at[1] <= span[2]) {
            edges.add("top");
        }
        if (at[1] >= span[3]) {
            edges.add("bottom");
        }
        String joined = "";
        for (String edge : edges) {
            joined += (joined.isEmpty() ? "" : " and ") + edge;
        }
        return edges.isEmpty() ? "" : "At the area's " + joined + " edge";
    }

    private static String px(int v) {
        return v + " px";
    }

    /** The Up/down readout's number (CP49): the place counted from the bottom of the target's span, so its lowest place reads 0 and a step up reads one more. */
    static int fromBottom(PositionTarget t, int down) {
        return t.span()[3] - down;
    }

    /** A stored percent with its sign, "+12 %". */
    static String signedPercent(int v) {
        return (v > 0 ? "+" : "") + v + " %";
    }

    /** A band position in thousandths of its edge, shown as a percent with one decimal, "+1.2 %": one unit is 0.1 %. */
    static String bandText(int v) {
        int whole = Math.abs(v) / Theme.SIGNAL_POS_STEP;
        int tenth = Math.abs(v) % Theme.SIGNAL_POS_STEP;
        return (v > 0 ? "+" : v < 0 ? "-" : "") + whole + "." + tenth + " %";
    }

    /** The base: the settings now, and the pieces every target needs. */
    abstract static class Base implements PositionTarget {
        final LayoutModel.Store store;
        final Map<String, ?> m;
        private boolean staging;

        Base(LayoutModel.Store store) {
            this.store = store;
            this.m = store.read();
        }

        void apply(Map<String, Object> writes) {
            if (staging) {
                store.stage(writes);
            } else {
                store.write(writes);
            }
        }

        @Override
        public void stage(int across, int down) {
            staging = true;
            try {
                put(across, down);
            } finally {
                staging = false;
            }
        }

        @Override
        public void commit() {
            store.commit();
        }

        @Override
        public void write(Map<String, Object> writes) {
            store.write(writes);
        }

        @Override
        public boolean locked(boolean across) {
            return false;
        }

        @Override
        public String text(boolean across) {
            return px(across ? at()[0] : fromBottom(this, at()[1]));
        }

        /** A target of the same item over other stored settings (the settings with the reset made, for {@link #home}). */
        abstract PositionTarget again(LayoutModel.Store settings);

        @Override
        public int[] home() {
            Map<String, Object> writes = resetWrites();
            if (writes.isEmpty()) {
                return at();
            }
            return again(resetStore(writes)).at();
        }

        @Override
        public String homeText(boolean across) {
            Map<String, Object> writes = resetWrites();
            return writes.isEmpty() ? text(across) : again(resetStore(writes)).text(across);
        }

        /** The settings with the reset writes made, read only: a write to it goes nowhere. */
        private LayoutModel.Store resetStore(Map<String, Object> writes) {
            final Map<String, Object> reset = new HashMap<String, Object>(m);
            for (Map.Entry<String, Object> w : writes.entrySet()) {
                if (w.getValue() == null) {
                    reset.remove(w.getKey());
                } else {
                    reset.put(w.getKey(), w.getValue());
                }
            }
            return new LayoutModel.Store() {
                @Override
                public Map<String, ?> read() {
                    return reset;
                }

                @Override
                public void write(Map<String, Object> changes) {
                }
            };
        }

        /** The reset writes, or none when they change nothing: Reset then makes no Undo entry. */
        Map<String, Object> changing(Map<String, Object> writes) {
            return changes(m, writes) ? writes : new HashMap<String, Object>();
        }

        boolean inSpan(int across, int down) {
            int[] s = span();
            return across >= s[0] && across <= s[1] && down >= s[2] && down <= s[3];
        }
    }

    /** The speed limit sign of a mode: its place counts from its ring, 0 px being the ring on the area's edge (D26 fault 4), and it rests over the car's boxes (L11). Reset puts the place back and never the size. */
    static class Sign extends Base {
        private final HudMode mode;
        private final int[] area;
        private final int size;
        private final int margin;

        Sign(LayoutModel.Store store, HudMode mode) {
            super(store);
            this.mode = mode;
            this.area = HudPlaces.area(m);
            this.size = HudPlaces.size(m);
            this.margin = HudLayout.margin(size, area);
        }

        @Override
        public Object owner() {
            return mode;
        }

        @Override
        public String label() {
            return "HUD sign position";
        }

        @Override
        public String name() {
            return "Speed limit sign";
        }

        @Override
        public String[] keys() {
            return HudPlaces.choice(m) != 0 ? HudPlaces.placeKeys() : mode.keys.clone();
        }

        @Override
        public int[] at() {
            int[] b = HudPlaces.box(m, mode);
            return new int[] {b[0] - area[0] + margin, b[1] - area[1] + margin};
        }

        @Override
        public int[] span() {
            // the readout range of the ring (L11b 2): the box never leaves the display, so at a display edge the ring cannot reach the edge
            int[] lo = {HudLayout.cutX(-Theme.HUD_WIDTH_PX, size, area), HudLayout.cutY(-Theme.HUD_HEIGHT_PX, size, area)};
            int[] hi = {HudLayout.cutX(2 * Theme.HUD_WIDTH_PX, size, area), HudLayout.cutY(2 * Theme.HUD_HEIGHT_PX, size, area)};
            return new int[] {lo[0] - area[0] + margin, hi[0] - area[0] + margin, lo[1] - area[1] + margin, hi[1] - area[1] + margin};
        }

        @Override
        public boolean takes(int across, int down) {
            return inSpan(across, down);
        }

        @Override
        public void put(int across, int down) {
            int[] b = HudLayout.box(area[0] - margin + across, area[1] - margin + down, size, area);
            // A moved sign is a custom place: a chosen place is cleared first, each mode keeping what it shows (S154c P3)
            Map<String, Object> writes = HudPlaces.release(m, size);
            writes.putAll(HudPlaces.set(mode, b[0], b[1]));
            apply(writes);
        }

        @Override
        public int glyph() {
            return GLYPH_SIGN;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Sign(settings, mode);
        }

        @Override
        public Map<String, Object> resetWrites() {
            Map<String, Object> w = HudPlaces.release(m, size);
            w.putAll(HudPlaces.reset(m, mode, area));
            return changing(w);
        }
    }

    /** A turn-signal arrow of a mode: it rests wherever it is put, cut to the area only (L11), and the match switches move the partner as a drag does (D6). */
    static class Arrow extends Base {
        private final HudMode mode;
        private final int side;
        private final int[] area;
        private final int[] box;

        Arrow(LayoutModel.Store store, HudMode mode, int side) {
            super(store);
            this.mode = mode;
            this.side = side;
            this.area = HudPlaces.area(m);
            this.box = HudArrows.box(m, mode, side);
        }

        @Override
        public Object owner() {
            return mode;
        }

        @Override
        public String label() {
            return "HUD arrow · " + mode.label;
        }

        @Override
        public String name() {
            return side == HudArrows.LEFT ? "Left signal arrow" : "Right signal arrow";
        }

        @Override
        public String[] keys() {
            return HudArrows.keys(mode);
        }

        @Override
        public int[] at() {
            return new int[] {box[0] - area[0], box[1] - area[1]};
        }

        @Override
        public int[] span() {
            return new int[] {0, Math.max(0, area[2] - box[2]), 0, Math.max(0, area[3] - box[3])};
        }

        private Map<String, Object> drag(int across, int down) {
            return HudArrows.drag(m, mode, side, HudArrows.insetOf(m, side, area[0] + across), area[1] + down);
        }

        @Override
        public boolean takes(int across, int down) {
            if (!inSpan(across, down)) {
                return false;
            }
            Map<String, Object> w = drag(across, down);
            Map<String, Object> after = overlay(m, w);
            int[] me = HudArrows.box(after, mode, side);
            if (me[0] != area[0] + across || me[1] != area[1] + down) {
                return false;
            }
            // The partner is cut to the same area by the same rule, so it always stands where the switches say (L11: no car box holds it back)
            return true;
        }

        @Override
        public void put(int across, int down) {
            apply(drag(across, down));
        }

        /** The right arrow counts from the right edge of the area: its readout falls by one as the arrow goes one pixel right. */
        @Override
        public String text(boolean across) {
            if (across && side == HudArrows.RIGHT) {
                return px(area[2] - box[2] - (box[0] - area[0]));
            }
            return super.text(across);
        }

        @Override
        public int glyph() {
            return side == HudArrows.LEFT ? GLYPH_LEFT : GLYPH_RIGHT;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Arrow(settings, mode, side);
        }

        @Override
        public Map<String, Object> resetWrites() {
            return changing(HudArrows.reset(mode));
        }
    }

    /** A band of the turn-signal looks: it moves along its edge only, in its stored unit, thousandths of the edge from its centre (Theme.SIGNAL_POS_RANGE). */
    static final class Band extends Base {
        private final HudMode mode;
        private final int side;
        private final boolean horizontal;

        Band(LayoutModel.Store store, HudMode mode, int side) {
            super(store);
            this.mode = mode;
            this.side = side;
            this.horizontal = SignalLook.horizontal(SignalLook.look(m));
        }

        @Override
        public Object owner() {
            return mode;
        }

        @Override
        public String label() {
            return "Turn signal band · " + mode.label;
        }

        @Override
        public String name() {
            return side == SignalLook.LEFT ? "Left signal band" : "Right signal band";
        }

        @Override
        public String[] keys() {
            return SettingsCodec.SIGNAL_POS_KEYS.clone();
        }

        @Override
        public int[] at() {
            int p = SignalLook.position(m, side);
            return horizontal ? new int[] {p, 0} : new int[] {0, p};
        }

        @Override
        public int[] span() {
            return horizontal ? new int[] {-Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE, 0, 0} : new int[] {0, 0, -Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE};
        }

        @Override
        public boolean locked(boolean across) {
            return across != horizontal;
        }

        @Override
        public boolean takes(int across, int down) {
            return inSpan(across, down);
        }

        @Override
        public void put(int across, int down) {
            apply(SignalLook.moveWrites(m, side, horizontal ? across : down));
        }

        @Override
        public String text(boolean across) {
            return across == horizontal ? bandText(across ? at()[0] : fromBottom(this, at()[1])) : "–";
        }

        @Override
        public int glyph() {
            return GLYPH_BAND;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Band(settings, mode, side);
        }

        @Override
        public Map<String, Object> resetWrites() {
            return changing(SignalLook.resetPosition());
        }
    }

    /** The power bar, analog meter or edge band on the HUD in a mode: stops flush at the car's boxes; an edge band moves along its edge only, in percent. */
    static class Power extends Base {
        private final HudMode mode;
        private final int[] area;
        private final PowerBar.Look look;
        private final int[] box;

        Power(LayoutModel.Store store, HudMode mode) {
            super(store);
            this.mode = mode;
            this.area = HudPlaces.area(m);
            this.look = PowerBar.look(m);
            this.box = PowerHud.box(m, mode);
        }

        @Override
        public Object owner() {
            return mode;
        }

        @Override
        public String label() {
            return "HUD power bar · " + mode.label;
        }

        @Override
        public String name() {
            return look.hudEdge() ? "Power edge band" : look.hudMeter() ? "Power meter" : "Power bar";
        }

        @Override
        public String[] keys() {
            return PowerHud.dragKeys(m, mode);
        }

        @Override
        public int[] at() {
            if (look.hudEdge()) {
                return new int[] {look.edgePos, 0};
            }
            return new int[] {box[0] - area[0], box[1] - area[1]};
        }

        @Override
        public int[] span() {
            if (look.hudEdge()) {
                return new int[] {Theme.POWER_EDGE_POS_MIN, Theme.POWER_EDGE_POS_MAX, 0, 0};
            }
            return new int[] {0, Math.max(0, area[2] - box[2]), 0, Math.max(0, area[3] - box[3])};
        }

        @Override
        public boolean locked(boolean across) {
            return look.hudEdge() ? !across : !PowerHud.room(box);
        }

        @Override
        public boolean takes(int across, int down) {
            if (!inSpan(across, down)) {
                return false;
            }
            if (look.hudEdge()) {
                return true;
            }
            return standsAt(PowerHud.box(overlay(m, PowerHud.drag(m, mode, area[0] + across, area[1] + down)), mode), area, across, down, box);
        }

        @Override
        public void put(int across, int down) {
            if (look.hudEdge()) {
                Map<String, Object> w = new HashMap<>();
                w.put(SettingsCodec.POWER_EDGE_POS, PowerBar.clamp(across, Theme.POWER_EDGE_POS_MIN, Theme.POWER_EDGE_POS_MAX));
                apply(w);
                return;
            }
            if (PowerHud.room(box)) {
                apply(PowerHud.drag(m, mode, area[0] + across, area[1] + down));
            }
        }

        @Override
        public String text(boolean across) {
            if (look.hudEdge()) {
                return across ? signedPercent(look.edgePos) : "–";
            }
            return super.text(across);
        }

        @Override
        public int glyph() {
            return look.hudEdge() ? GLYPH_BAND : look.hudMeter() ? GLYPH_METER : GLYPH_BAR;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Power(settings, mode);
        }

        @Override
        public Map<String, Object> resetWrites() {
            return changing(PowerHud.reset(m, mode));
        }
    }

    /** The sprint meter on the HUD in a mode (builder-34 H20): cut to the area and moved the least that clears the sign, as its drag is. Reset removes the mode's two keys. */
    static class Sprint extends Base {
        private final HudMode mode;
        private final int[] area;
        private final int[] box;

        Sprint(LayoutModel.Store store, HudMode mode) {
            super(store);
            this.mode = mode;
            this.area = HudPlaces.area(m);
            this.box = SprintHud.box(m, mode);
        }

        @Override
        public Object owner() {
            return mode;
        }

        @Override
        public String label() {
            return "HUD sprint meter · " + mode.label;
        }

        @Override
        public String name() {
            return Theme.SPRINT_HUD_PART_NAME;
        }

        @Override
        public String[] keys() {
            return SprintHud.placeKeys();
        }

        @Override
        public int[] at() {
            return box == null ? new int[] {0, 0} : new int[] {box[0] - area[0], box[1] - area[1]};
        }

        @Override
        public int[] span() {
            return box == null ? new int[] {0, 0, 0, 0} : new int[] {0, Math.max(0, area[2] - box[2]), 0, Math.max(0, area[3] - box[3])};
        }

        @Override
        public boolean locked(boolean across) {
            return box == null;
        }

        @Override
        public boolean takes(int across, int down) {
            if (box == null || !inSpan(across, down)) {
                return false;
            }
            int[] now = SprintHud.box(overlay(m, SprintHud.drag(m, mode, area[0] + across, area[1] + down)), mode);
            return now != null && standsAt(now, area, across, down, box);
        }

        @Override
        public void put(int across, int down) {
            if (box != null) {
                apply(SprintHud.drag(m, mode, area[0] + across, area[1] + down));
            }
        }

        @Override
        public int glyph() {
            return GLYPH_METER;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Sprint(settings, mode);
        }

        @Override
        public Map<String, Object> resetWrites() {
            return changing(SprintHud.reset(mode));
        }
    }

    /**
     * The sign and its rail on the centre screen, as the finger drags them (fine-position F11, F12): the head's left and top in pixels of the free area. The place is stored
     * as the drag stores it, in hundredths of a percent of the room the head leaves ({@link RailDrag#fine}, {@link RailPlace#span}), and written with the keys of
     * {@code AppPrefs.setSpot}, so the finger and the control share one place. A flat row moves along its edge only, and a hidden tab does not move here (the drag hides and
     * shows it). Reset puts the place and style back to the defaults and never the side switches.
     */
    static final class Rail extends Base {
        /** The owner of the rail's Undo entries: no HUD mode and not the floating bar, so it never shares an entry with either. */
        static final Object OWNER = new Object();
        /** The hidden tab's height key, the one AppPrefs.setSpot removes (a test pins the two spellings together). */
        static final String TAB_Y = "o_ty";
        private final Room room;
        private final int[] area;
        private final Options options;
        private final int[] head;
        private final int spanX;
        private final int span;

        Rail(LayoutModel.Store store, Room room) {
            super(store);
            this.room = room;
            this.area = room.area();
            this.options = SettingsCodec.options(m);
            float scale = Theme.RAIL_SCALES[SettingsCodec.railSize(m)];
            boolean osm = options.osm == Options.ON;
            boolean car = options.car == Options.ON;
            float density = room.density();
            RailLayout layout = options.style == Options.ROW ? RailLayout.rowOf(density, scale, osm, car, hudChoice(options))
                    : RailLayout.of(density, scale, osm, car, hudChoice(options));
            float[] h = RailPlace.headSize(layout);
            this.head = new int[] {Math.round(h[0]), Math.round(h[1])};
            this.spanX = RailPlace.spanX(layout, area[0]);
            this.span = RailPlace.span(layout, area[1], RailPlace.gap(density));
        }

        /** The source the HUD takes with no limit yet, as the drive's state has it: the one chosen if it is on, else the car, then OSM. */
        static int hudChoice(Options o) {
            if (o.hudSource == Options.OSM && o.osm == Options.ON) {
                return Options.OSM;
            }
            if (o.hudSource == Options.CAR && o.car == Options.ON) {
                return Options.CAR;
            }
            return o.car == Options.ON ? Options.CAR : o.osm == Options.ON ? Options.OSM : Options.NONE;
        }

        /** What a drop stores for a place, the writes of {@code AppPrefs.setSpot}: the side the place is nearer to, the whole percents beside the fine values, the style, shown. */
        static Map<String, Object> spot(int xFine, int yFine, int style) {
            Map<String, Object> w = new HashMap<>();
            w.put(SettingsCodec.SIDE, xFine * 2 < Options.FINE_MAX ? Options.LEFT : Options.RIGHT);
            w.put(SettingsCodec.X, Math.round(xFine / (float) Options.FINE_UNIT));
            w.put(SettingsCodec.Y, Math.round(yFine / (float) Options.FINE_UNIT));
            w.put(SettingsCodec.XF, xFine);
            w.put(SettingsCodec.YF, yFine);
            w.put(SettingsCodec.STYLE, style);
            w.put(SettingsCodec.HIDDEN, false);
            w.put(Rail.TAB_Y, null);
            return w;
        }

        @Override
        public Object owner() {
            return OWNER;
        }

        @Override
        public String label() {
            return "Sign position on the screen";
        }

        @Override
        public String name() {
            return "Sign and rail";
        }

        @Override
        public String[] keys() {
            return new String[] {SettingsCodec.SIDE, SettingsCodec.X, SettingsCodec.Y, SettingsCodec.XF, SettingsCodec.YF, SettingsCodec.STYLE, SettingsCodec.HIDDEN, Rail.TAB_Y};
        }

        @Override
        public int[] at() {
            return new int[] {RailDrag.finePx(options.xFine, spanX, head[0]), RailDrag.finePx(options.yFine, span, head[1])};
        }

        @Override
        public int[] span() {
            return new int[] {0, Math.max(0, spanX - head[0]), 0, Math.max(0, span - head[1])};
        }

        @Override
        public boolean locked(boolean across) {
            return options.hidden || !across && options.style == Options.ROW;
        }

        @Override
        public boolean takes(int across, int down) {
            if (!inSpan(across, down)) {
                return false;
            }
            return RailDrag.finePx(RailDrag.fine(across, spanX, head[0]), spanX, head[0]) == across
                    && RailDrag.finePx(RailDrag.fine(down, span, head[1]), span, head[1]) == down;
        }

        @Override
        public void put(int across, int down) {
            int yFine = options.style == Options.ROW ? options.yFine : RailDrag.fine(down, span, head[1]);
            apply(spot(RailDrag.fine(across, spanX, head[0]), yFine, options.style));
        }

        @Override
        public int glyph() {
            return GLYPH_SIGN;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Rail(settings, room);
        }

        @Override
        public Map<String, Object> resetWrites() {
            Map<String, Object> w = new HashMap<>();
            for (String key : new String[] {SettingsCodec.SIDE, SettingsCodec.X, SettingsCodec.Y, SettingsCodec.XF, SettingsCodec.YF, SettingsCodec.STYLE}) {
                w.put(key, null);
            }
            return changing(w);
        }
    }

    /**
     * The floating bar on the centre screen, whichever form shows, the full bar or the thin one (F2 O7). Its place is stored as hundredths of a percent of the
     * free room; this target moves it in screen pixels of the free area through the same two functions the window uses ({@link PowerBar#floatBox} and
     * {@link PowerBar#floatFine}), and takes a pixel only when it comes back from the stored value as the same pixel.
     */
    static final class Floating extends Base {
        /** The owner of the floating bar's Undo entries: no HUD mode, so it never shares an entry with the sign's. */
        static final Object OWNER = new Object();
        private final int[] area;
        private final PowerBar.Look look;
        private final int[] win;
        private final Room room;

        Floating(LayoutModel.Store store, Room room) {
            super(store);
            this.room = room;
            this.area = room.area();
            this.look = PowerBar.look(m);
            this.win = look.mini ? PowerControls.miniSize(look, room.density(), area) : PowerBar.floatSize(look, room.density(), area);
        }

        @Override
        public Object owner() {
            return OWNER;
        }

        @Override
        public String label() {
            return "Floating power bar position";
        }

        @Override
        public String name() {
            return look.mini ? "Thin power bar" : look.screenMeter() ? "Floating power meter" : "Floating power bar";
        }

        @Override
        public String[] keys() {
            return PowerBar.floatKeys(look);
        }

        private int[] fine() {
            return look.mini ? new int[] {PowerBar.miniX(m), PowerBar.miniY(m)} : new int[] {PowerBar.floatX(m), PowerBar.floatY(m)};
        }

        @Override
        public int[] at() {
            int[] f = fine();
            return PowerBar.floatBox(f[0], f[1], win[0], win[1], area);
        }

        @Override
        public int[] span() {
            return new int[] {0, Math.max(0, area[0] - win[0]), 0, Math.max(0, area[1] - win[1])};
        }

        /** The bar's box in screen pixels: left, top, width, height (the free area's own left and top added), for the page's preview tile. */
        int[] screenBox() {
            int[] at = at();
            return new int[] {area[2] + at[0], area[3] + at[1], win[0], win[1]};
        }

        int[] area() {
            return area.clone();
        }

        @Override
        public boolean takes(int across, int down) {
            if (!inSpan(across, down)) {
                return false;
            }
            int[] f = PowerBar.floatFine(across, down, win[0], win[1], area);
            int[] back = PowerBar.floatBox(f[0], f[1], win[0], win[1], area);
            return back[0] == across && back[1] == down;
        }

        @Override
        public void put(int across, int down) {
            int[] f = PowerBar.floatFine(across, down, win[0], win[1], area);
            apply(places(f[0], f[1]));
        }

        private Map<String, Object> places(int x, int y) {
            return PowerBar.floatWrites(look, x, y);
        }

        @Override
        public int glyph() {
            return look.screenMeter() ? GLYPH_METER : GLYPH_BAR;
        }

        @Override
        PositionTarget again(LayoutModel.Store settings) {
            return new Floating(settings, room);
        }

        @Override
        public Map<String, Object> resetWrites() {
            // Reset removes the current look's own place and its kind's last-set place, like the HUD's, so a dragged look returns to its kind's default (L11c)
            Map<String, Object> w = new HashMap<>();
            if (!look.mini) {
                for (String key : keys()) {
                    w.put(key, null);
                }
            }
            if (look.mini) {
                int[] def = PowerBar.groupFloatDefault(PowerBar.GROUP_BAR);
                int[] f = fine();
                return f[0] == def[0] && f[1] == def[1] ? w : places(def[0], def[1]);
            }
            return changing(w);
        }
    }
}
