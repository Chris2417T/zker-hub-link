package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The sprint clock's figure as a draw plan (SP33): the whole part at the size, the point and tenths smaller and fainter on the same baseline, the whole centred on {@code cx} by the width
 * table. Pure Java, so a test reads the sizes, the places and the gap the view draws; the view replays the parts, left aligned.
 */
final class SprintFigure {
    /** One text to draw: its text, left edge and baseline in pixels, size in dp and ink strength in per cent. */
    static final class Part {
        final String text;
        final float x;
        final float baseline;
        final double sizeDp;
        final int alphaPct;

        Part(String text, float x, float baseline, double sizeDp, int alphaPct) {
            this.text = text;
            this.x = x;
            this.baseline = baseline;
            this.sizeDp = sizeDp;
            this.alphaPct = alphaPct;
        }
    }

    private SprintFigure() {
    }

    static int px(double dp, float density) {
        return Math.round((float) (dp * density));
    }

    /** The baseline that centres the bundled face's digits (their height, not the line) on {@code cy}. */
    static float digitBase(float cy, double sizeDp, float density) {
        return cy + px(sizeDp * Theme.SPRINT_B3_CAP_PCT / (double) Theme.PERCENT, density) / 2;
    }

    /** The parts of the clock text {@code t} at {@code sizeDp} centred on {@code cx} with its parts on {@code baseline}. */
    static List<Part> plan(String t, float cx, float baseline, double sizeDp, float density) {
        List<Part> out = new ArrayList<>();
        int dot = t.indexOf(Theme.SPRINT_DOT);
        String whole = dot < 0 ? t : t.substring(0, dot);
        String tail = dot < 0 ? "" : t.substring(dot);
        float x = cx - px(SprintWidth.clockDp(t, sizeDp), density) / 2;
        out.add(new Part(whole, x, baseline, sizeDp, Theme.PERCENT));
        if (!tail.isEmpty()) {
            out.add(new Part(tail, x + px(SprintWidth.set(whole) * sizeDp, density), baseline, sizeDp * Theme.SPRINT_B3_TENTH_PCT / (double) Theme.PERCENT, Theme.SPRINT_B3_TENTH_ALPHA_PCT));
        }
        return out;
    }
}
