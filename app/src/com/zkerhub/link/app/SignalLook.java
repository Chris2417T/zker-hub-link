package com.zkerhub.link.app;

import java.util.Map;

/**
 * The turn-signal look settings, read from the stored map (hud-edge-glow D4, D4a, D7, D9). Pure Java: every reader cuts a stored value to its range and
 * gives the default when there is no key, so an old store (no key at all) reads as look 0, Car style, in today's size. The looks: 0 Arrow, 1 Edge strip,
 * 2 Soft glow, 3 Sweep, 4 Corner glow, 5 Arrow with halo, 6 Neon line, 7 Chevron march.
 */
final class SignalLook {
    static final int ARROW = 0;
    static final int STRIP = 1;
    static final int SOFT = 2;
    static final int SWEEP = 3;
    static final int CORNER = 4;
    static final int HALO = 5;
    static final int NEON = 6;
    static final int MARCH = 7;
    static final int LEFT = HudArrows.LEFT;
    static final int RIGHT = HudArrows.RIGHT;

    private SignalLook() {
    }

    private static int clamp(int v, int low, int high) {
        return Math.max(low, Math.min(high, v));
    }

    static int look(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_LOOK, ARROW), ARROW, Theme.SIGNAL_LOOK_NAMES.length - 1);
    }

    /** Looks drawn as an arrow in its box (and dragged on the Layout page): the Arrow and the Arrow with halo. */
    static boolean arrowLook(int look) {
        return look == ARROW || look == HALO;
    }

    /** Whether the look has a glow, so Strength and Reach do something (D4a: not on the Arrow and the Edge strip). */
    static boolean glows(int look) {
        return look != ARROW && look != STRIP;
    }

    /** Whether Band thickness does something: every look but the two arrows. */
    static boolean hasBand(int look) {
        return !arrowLook(look);
    }

    /** Whether Length and Position do something: the edge looks, but not the corner glow, whose arms have a length of their own. */
    static boolean hasPlace(int look) {
        return !arrowLook(look) && look != CORNER;
    }

    static int strength(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_STRENGTH, Theme.SIGNAL_STRENGTH_DEF), Theme.SIGNAL_STRENGTH_MIN, Theme.SIGNAL_STRENGTH_MAX);
    }

    static int reach(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_REACH, Theme.SIGNAL_REACH_DEF), Theme.SIGNAL_REACH_MIN, Theme.SIGNAL_REACH_MAX);
    }

    static int band(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_BAND, Theme.SIGNAL_BAND_DEF), Theme.SIGNAL_BAND_MIN, Theme.SIGNAL_BAND_MAX);
    }

    /** The stored shape id, 2 to 9 and 11 to 13 (a stored 1 or 10 is Car style, 7 Dec list f); with none stored, Car style (13), the default for everyone who has not chosen one (D8, D9). */
    static int shape(Map<String, ?> m) {
        return ArrowShapes.valid(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_SHAPE, ArrowShapes.CAR_STYLE));
    }

    static int colour(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_COLOUR, 0), 0, Theme.SIGNAL_COLOURS.length - 1);
    }

    /** The sweep's edge: 0 top (default), 1 bottom. */
    static int sweepEdge(Map<String, ?> m) {
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_SWEEP_EDGE, 0), 0, 1);
    }

    static boolean sweepOnBottom(Map<String, ?> m) {
        return sweepEdge(m) == 1;
    }

    /** The share of its edge a band covers, 20 to 100 %: 100 by default, 50 for the sweep's run. */
    static int length(Map<String, ?> m, int look) {
        int def = look == SWEEP ? Theme.SIGNAL_SWEEP_LEN_DEF : Theme.SIGNAL_LEN_DEF;
        return clamp(SettingsCodec.integer(m, SettingsCodec.HUD_SIG_LEN, def), Theme.SIGNAL_LEN_MIN, Theme.PERCENT);
    }

    /** A side's band position in thousandths of its edge from the centre, -500 to +500; none stored is 0. */
    static int position(Map<String, ?> m, int side) {
        String key = side == LEFT ? SettingsCodec.HUD_SIG_POS_LEFT : SettingsCodec.HUD_SIG_POS_RIGHT;
        return clamp(SettingsCodec.integer(m, key, 0), -Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE);
    }

    /** The side whose band was moved last (0 left, 1 right); the left one when none was. */
    static int lastMoved(Map<String, ?> m) {
        return SettingsCodec.integer(m, SettingsCodec.HUD_SIG_POS_LAST, LEFT) == RIGHT ? RIGHT : LEFT;
    }

    static int rgb(Map<String, ?> m) {
        return Theme.SIGNAL_COLOURS[colour(m)];
    }

    /** Whether the band looks run along the top or bottom edge (the sweep), else along a side. */
    static boolean horizontal(int look) {
        return look == SWEEP;
    }

    /** A side's band centre along its edge, in HUD pixels, from the stored length and position. */
    static float bandCentre(Map<String, ?> m, int[] area, int look, int side) {
        boolean h = horizontal(look);
        int[] span = EdgeBands.span(h ? area[0] : area[1], h ? area[2] : area[3], length(m, look), position(m, side));
        return (span[0] + span[1]) / 2f;
    }

    /** The position (thousandths from the edge's centre, on the step, in range) that puts a band's centre at {@code centre} along its edge. */
    static int positionOf(int[] area, int look, float centre) {
        boolean h = horizontal(look);
        float origin = h ? area[0] : area[1];
        float len = h ? area[2] : area[3];
        int raw = Math.round((centre - (origin + len / 2f)) / len * (float) Theme.SIGNAL_PERMILLE / Theme.SIGNAL_POS_STEP) * Theme.SIGNAL_POS_STEP;
        return clamp(raw, -Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE);
    }

    /** The writes of a move of a side's band: with "Match height" on both sides take the position, off only that side; the side is remembered as the last moved. */
    static Map<String, Object> moveWrites(Map<String, ?> m, int side, int position) {
        Map<String, Object> out = new java.util.HashMap<>();
        int p = clamp(position, -Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE);
        out.put(SettingsCodec.HUD_SIG_POS_LAST, side);
        out.put(side == LEFT ? SettingsCodec.HUD_SIG_POS_LEFT : SettingsCodec.HUD_SIG_POS_RIGHT, p);
        if (HudArrows.matchHeight(m)) {
            out.put(side == LEFT ? SettingsCodec.HUD_SIG_POS_RIGHT : SettingsCodec.HUD_SIG_POS_LEFT, p);
        }
        return out;
    }

    /** The writes that put both band positions back to the centre. */
    static Map<String, Object> resetPosition() {
        Map<String, Object> out = new java.util.HashMap<>();
        for (String k : SettingsCodec.SIGNAL_POS_KEYS) {
            out.put(k, null);
        }
        return out;
    }

    /** Every key a match switch may change: the arrows' and the band positions'. */
    static String[] switchKeys() {
        java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList(HudArrows.allKeys()));
        all.addAll(java.util.Arrays.asList(SettingsCodec.SIGNAL_POS_KEYS));
        return all.toArray(new String[0]);
    }

    /** Turning a match switch over (D9): the switch and, when it goes on, the arrows copied in every mode and, for "Match height", the last moved band's position copied to the other side. */
    static Map<String, Object> switchWrites(Map<String, ?> m, boolean height) {
        boolean was = height ? HudArrows.matchHeight(m) : HudArrows.matchDistance(m);
        Map<String, Object> w = new java.util.HashMap<>();
        w.put(height ? SettingsCodec.HUD_MATCH_HEIGHT : SettingsCodec.HUD_MATCH_DISTANCE, !was);
        if (!was) {
            w.putAll(HudArrows.match(m, height, !height));
            if (height) {
                int from = lastMoved(m);
                w.put(from == LEFT ? SettingsCodec.HUD_SIG_POS_RIGHT : SettingsCodec.HUD_SIG_POS_LEFT, position(m, from));
            }
        }
        return w;
    }
}
