package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Align all modes on the Layout page (DECISIONS L8, L8b; designer-24 item 5). Pure Java over the stored settings, like {@link HudPlaces}: {@link #plan}
 * gives the writes that copy the open mode's sign, turn-signal arrows and power bar or meter places, as the absolute pixels they are drawn at, into the
 * other two modes, and the result line. Positions only, never looks (O-F): every item is copied as it is, with no fit (L11), so what is stored is what is drawn, over the car's boxes too.
 * A chosen sign place becomes a custom one (O6).
 */
final class LayoutAlign {
    private LayoutAlign() {
    }

    /** What an Align would do: the writes (a null value removes the key), every key they may touch, the result line, and whether anything would change. */
    static final class Plan {
        final HudMode source;
        final Map<String, Object> writes;
        final String[] keys;
        final String line;
        final boolean changed;

        Plan(HudMode source, Map<String, Object> writes, String[] keys, String line, boolean changed) {
            this.source = source;
            this.writes = writes;
            this.keys = keys;
            this.line = line;
            this.changed = changed;
        }
    }

    /** The plan for aligning every mode to {@code source} in the stored settings {@code m}. */
    static Plan plan(Map<String, ?> m, HudMode source) {
        Map<String, Object> w = new HashMap<>();
        List<String> keys = new ArrayList<>();
        sign(m, source, w, keys);
        if (HudArrows.signalsOn(m)) {
            arrows(m, source, w);
        }
        for (HudMode mode : HudMode.values()) {
            if (mode != source) {
                for (String k : HudArrows.keys(mode)) {
                    keys.add(k);
                }
            }
        }
        for (String k : HudArrows.keys(source)) {
            keys.add(k);
        }
        PowerBar.Look look = PowerBar.look(m);
        if (!look.hudEdge()) {
            power(m, source, w);
            for (HudMode mode : HudMode.values()) {
                if (mode != source) {
                    for (String k : PowerHud.keys(m, mode)) {
                        keys.add(k);
                    }
                }
            }
        }
        // Only keys that exist in the writes are touched; the others stay out of the entry
        List<String> touched = new ArrayList<>();
        for (String k : keys) {
            if (w.containsKey(k) && !touched.contains(k)) {
                touched.add(k);
            }
        }
        String line = "Aligned to " + source.label;
        return new Plan(source, w, touched.toArray(new String[0]), line, PositionTargets.changes(m, w));
    }

    private static void sign(Map<String, ?> m, HudMode source, Map<String, Object> w, List<String> keys) {
        int[] src = HudPlaces.box(m, source);
        boolean preset = HudPlaces.choice(m) != 0;
        for (HudMode mode : HudMode.values()) {
            if (mode == source) {
                continue;
            }
            w.putAll(HudPlaces.set(mode, src[0], src[1]));
            keys.add(mode.keys[0]);
            keys.add(mode.keys[1]);
        }
        if (preset) {
            // A chosen place is custom once the sign is aligned: all three modes hold their place themselves (O6)
            w.putAll(HudPlaces.set(source, src[0], src[1]));
            w.put(SettingsCodec.HUD_PLACE, null);
            keys.add(source.keys[0]);
            keys.add(source.keys[1]);
            keys.add(SettingsCodec.HUD_PLACE);
        } else {
            // A source that follows Standard must not move because Standard was copied elsewhere
            int[] now = HudPlaces.box(PositionTargets.overlay(m, w), source);
            if (now[0] != src[0] || now[1] != src[1]) {
                w.putAll(HudPlaces.set(source, src[0], src[1]));
                keys.add(source.keys[0]);
                keys.add(source.keys[1]);
            }
        }
    }

    private static void arrows(Map<String, ?> m, HudMode source, Map<String, Object> w) {
        String[] sk = HudArrows.keys(source);
        for (HudMode mode : HudMode.values()) {
            if (mode == source) {
                continue;
            }
            for (int side = HudArrows.LEFT; side <= HudArrows.RIGHT; side++) {
                HudArrows.put(w, mode, side, HudArrows.place(m, source, side));
            }
            w.put(HudArrows.keys(mode)[4], m.get(sk[4]));
        }
    }

    private static void power(Map<String, ?> m, HudMode source, Map<String, Object> w) {
        int[] sb = PowerHud.box(m, source);
        if (!PowerHud.room(sb)) {
            return;
        }
        for (HudMode mode : HudMode.values()) {
            if (mode != source) {
                w.putAll(PowerHud.drag(m, mode, sb[0], sb[1]));
            }
        }
    }
}
