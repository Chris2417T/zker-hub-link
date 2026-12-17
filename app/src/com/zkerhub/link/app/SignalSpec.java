package com.zkerhub.link.app;

import java.util.Arrays;
import java.util.Map;

/**
 * Everything the HUD needs to draw the turn-signal looks, taken from the stored settings for one HUD mode (hud-edge-glow D4, D9, D10): the look and its
 * settings, the visible area and the boxes the bands keep off. Pure Java and immutable; {@link #sameAs} says whether a new one would look different, so the
 * view rebuilds its scene (and its gradients) only then, never per frame.
 */
final class SignalSpec {
    final int look;
    final int strength;
    final int reach;
    final int band;
    final int shape;
    final int rgb;
    final boolean sweepBottom;
    final int length;
    final int[] pos;
    final int[] area;
    final int[][] obstacles;
    /** The signals' Opacity on the HUD, in percent (power-bar D28a): every part's alpha is multiplied by it. */
    final int opacity;

    SignalSpec(int look, int strength, int reach, int band, int shape, int rgb, boolean sweepBottom, int length, int[] pos, int[] area, int[][] obstacles) {
        this(look, strength, reach, band, shape, rgb, sweepBottom, length, pos, area, obstacles, Theme.ITEM_OPACITY_DEFAULT);
    }

    SignalSpec(int look, int strength, int reach, int band, int shape, int rgb, boolean sweepBottom, int length, int[] pos, int[] area, int[][] obstacles, int opacity) {
        this.look = look;
        this.strength = strength;
        this.reach = reach;
        this.band = band;
        this.shape = shape;
        this.rgb = rgb;
        this.sweepBottom = sweepBottom;
        this.length = length;
        this.pos = pos.clone();
        this.area = area.clone();
        this.obstacles = obstacles;
        this.opacity = opacity;
    }

    /** The spec of a stored map for a mode. */
    static SignalSpec of(Map<String, ?> m, HudMode mode) {
        int look = SignalLook.look(m);
        return new SignalSpec(look, SignalLook.strength(m), SignalLook.reach(m), SignalLook.band(m), SignalLook.shape(m), SignalLook.rgb(m),
                SignalLook.sweepOnBottom(m), SignalLook.length(m, look), new int[] {SignalLook.position(m, SignalLook.LEFT), SignalLook.position(m, SignalLook.RIGHT)},
                HudPlaces.area(m), EdgeBands.obstacles(mode), SettingsCodec.itemOpacity(m, SettingsCodec.SIGNAL_OP_HUD));
    }

    /** Today's look: the arrow, Car style, Car green. */
    static SignalSpec standard(HudMode mode) {
        return of(new java.util.HashMap<String, Object>(), mode);
    }

    /** Whether nothing a drawing reads differs. */
    boolean sameAs(SignalSpec o) {
        return o != null && look == o.look && strength == o.strength && reach == o.reach && band == o.band && shape == o.shape && rgb == o.rgb && opacity == o.opacity
                && sweepBottom == o.sweepBottom && length == o.length && Arrays.equals(pos, o.pos) && Arrays.equals(area, o.area)
                && Arrays.deepEquals(obstacles, o.obstacles);
    }

    /**
     * The thickness of the signal band on an edge (0 top, 1 bottom, 2 left, 3 right), 0 where the look puts none: the sweep's band on its edge, the side
     * looks' bands on the two sides. The one function the power edge looks read to stack inside it (D10).
     */
    int bandThickness(int edge) {
        if (look == SignalLook.SWEEP) {
            return edge == (sweepBottom ? 1 : 0) ? band : 0;
        }
        if (SignalLook.arrowLook(look)) {
            return 0;
        }
        return edge >= 2 ? band : 0;
    }
}
