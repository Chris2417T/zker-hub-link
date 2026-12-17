package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * The floating power bar's one-tap controls without a View (power-float-controls C1, C1a, C4): which buttons the strip offers, where it goes, which button a touch
 * is on, how big the thin bar is and where it goes when a meter or a thick bar is minimized into it, and how far a nudge may grow a bar inside its window. Every
 * place is in the free area's own coordinates, the ones {@link PowerBar#clampTo} cuts to, so a plain JVM test can drive it.
 */
final class PowerControls {
    /** The buttons: each is the index of its label in Theme.POWER_STRIP_LABELS. */
    static final int MINIMIZE = 0;
    static final int SETTINGS = 1;
    static final int CLOSE = 2;
    static final int RESTORE = 3;
    /** The intent extra that names the Settings page to open (by its "feature/page" key, so a page that moves still opens). */
    static final String EXTRA_PAGE = "com.zkerhub.link.app.PAGE";

    private PowerControls() {
    }

    /** The page {@code name} is (a "feature/page" key, or a name from before the pages were grouped), or -1 for a name that is no page (or none). */
    static int pageOf(String name) {
        return SettingsPages.pageOrNone(name);
    }

    /** One button's width and height in pixels: the Theme dp, wider and taller in step with the text size so a label never wraps, never under the touch floor. */
    static int[] buttonSize(float density, float fontScale) {
        int floor = Math.round(Theme.TOUCH_MIN_DP * density);
        int w = Math.round(Theme.POWER_STRIP_BTN_W_DP * density * Math.max(1f, fontScale));
        int h = Math.round(Theme.POWER_STRIP_BTN_H_DP * density * Math.max(1f, fontScale));
        return new int[] {Math.max(w, floor), Math.max(h, floor)};
    }

    /** Which buttons the strip offers for a floating look, in order (power-float-controls C4): Restore on the thin bar a look was minimized into; Minimize only on a meter or a bar thicker than the thin bar; Settings and Close always. */
    static int[] items(PowerBar.Look look) {
        if (look.mini) {
            return new int[] {RESTORE, SETTINGS, CLOSE};
        }
        return canMinimize(look) ? new int[] {MINIMIZE, SETTINGS, CLOSE} : new int[] {SETTINGS, CLOSE};
    }

    /** Whether the floating look is a meter or a bar thicker than the thin bar it would become: a thin bar has nothing to shrink to. */
    static boolean canMinimize(PowerBar.Look look) {
        return look.screenMeter() || look.thick > thinThickDp(look);
    }

    /** The thin bar's thickness in dp for a look: a meter's is the bar look's own stored thickness, else the Theme default, never under it (D31); a bar's is the share of its own thickness, never under the Theme floor. */
    static int thinThickDp(PowerBar.Look look) {
        if (look.screenMeter()) {
            return look.thickSet ? Math.max(look.thick, Theme.POWER_MINI_THICK_DEFAULT_DP) : Theme.POWER_MINI_THICK_DEFAULT_DP;
        }
        return Math.max(look.thick * Theme.POWER_MINI_THICK_PCT / Theme.PERCENT, Theme.POWER_MINI_THICK_MIN_DP);
    }

    /** The thin bar's thickness in dp before rounding: a meter's as {@link #thinThickDp}, a bar's the exact share of its own. */
    private static float thinThickF(PowerBar.Look look) {
        return look.screenMeter() ? thinThickDp(look) : look.thick * Theme.POWER_MINI_THICK_PCT / (float) Theme.PERCENT;
    }

    /** The thin bar's length in dp: a meter's is the bar look's own stored length, else the Theme default, never under it (D31); a bar's is the share of its own length. */
    static float thinLenDp(PowerBar.Look look) {
        if (look.screenMeter()) {
            return look.lenSet ? Math.max(look.len, Theme.POWER_MINI_LEN_DEFAULT_DP) : Theme.POWER_MINI_LEN_DEFAULT_DP;
        }
        return look.len * Theme.POWER_MINI_LEN_PCT / (float) Theme.PERCENT;
    }

    /** The strip's width and height for {@code count} buttons: a row beside a horizontal bar, a column beside a vertical one; cut to the free area. */
    static int[] stripSize(boolean vertical, float density, float fontScale, int[] area, int count) {
        int[] b = buttonSize(density, fontScale);
        int w = vertical ? b[0] : b[0] * count;
        int h = vertical ? b[1] * count : b[1];
        return new int[] {Math.min(w, area[0]), Math.min(h, area[1])};
    }

    /**
     * The strip's left and top, across the bar's thin side, on the side with more room in the free area (the lower side or the right one when
     * the room is the same); centred on the bar along its length; cut into the free area where there is no room. {@code bar} is the bar's
     * window: left, top, width, height.
     */
    static int[] stripAt(int[] bar, int stripW, int stripH, boolean vertical, int gap, int[] area) {
        int x;
        int y;
        if (vertical) {
            int after = area[0] - (bar[0] + bar[2]);
            x = after >= bar[0] ? bar[0] + bar[2] + gap : bar[0] - gap - stripW;
            y = bar[1] + (bar[3] - stripH) / 2;
        } else {
            int after = area[1] - (bar[1] + bar[3]);
            y = after >= bar[1] ? bar[1] + bar[3] + gap : bar[1] - gap - stripH;
            x = bar[0] + (bar[2] - stripW) / 2;
        }
        return PowerBar.clampTo(x, y, stripW, stripH, area);
    }

    /** The button a touch at {@code x}, {@code y} in the strip is on, or -1 for none. */
    static int buttonAt(float x, float y, boolean vertical, int buttonW, int buttonH, int stripW, int stripH) {
        if (x < 0 || y < 0 || x >= stripW || y >= stripH) {
            return -1;
        }
        int i = (int) (vertical ? y / buttonH : x / buttonW);
        return i >= 0 ? i : -1;
    }

    /**
     * The thin bar's window and the bar in it, in pixels: window width and height, then the bar's. The bar is the look's stored length and thickness, or the Theme default when none is stored, never under the default and the touch floor on its length; the window is its box grown to the touch floor on the thin
     * side, cut to the free area.
     */
    static int[] miniSize(PowerBar.Look look, float density, int[] area) {
        int floor = Math.round(Theme.TOUCH_MIN_DP * density);
        int length = Math.max(Math.round(thinLenDp(look) * density), floor);
        int thick = Math.max(Math.round(thinThickF(look) * density), Math.round(Theme.POWER_MINI_THICK_MIN_DP * density));
        length = Math.min(length, look.vertical() ? area[1] : area[0]);
        thick = Math.min(thick, look.vertical() ? area[0] : area[1]);
        int barW = look.vertical() ? thick : length;
        int barH = look.vertical() ? length : thick;
        return new int[] {Math.min(Math.max(barW, floor), area[0]), Math.min(Math.max(barH, floor), area[1]), barW, barH};
    }

    /**
     * The stored writes of Minimize: the thin bar, centred where the look was and cut to the free area {@code area}, with its own stored place; the look's place is not
     * touched. {@code winX}, {@code winY}, {@code winW} and {@code winH} are the look's window. The strip's Minimize and the quick panel's share this one rule.
     */
    static Map<String, Object> minimizeWrites(PowerBar.Look look, float density, int winX, int winY, int winW, int winH, int[] area) {
        int[] mini = miniSize(look, density, area);
        int[] at = miniAt(new int[] {winX, winY, winW, winH}, mini[0], mini[1], area);
        int[] fine = PowerBar.floatFine(at[0], at[1], mini[0], mini[1], area);
        Map<String, Object> w = new HashMap<>();
        w.put(SettingsCodec.POWER_MINI, true);
        w.put(SettingsCodec.POWER_MINI_X, fine[0]);
        w.put(SettingsCodec.POWER_MINI_Y, fine[1]);
        return w;
    }

    /** The stored writes that bring the full bar back from the thin bar, at its place and size: the thin bar's Restore and the quick panel's Restore bar. */
    static Map<String, Object> restoreWrites() {
        Map<String, Object> w = new HashMap<>();
        w.put(SettingsCodec.POWER_MINI, false);
        return w;
    }

    /**
     * The thin bar's window left and top when a floating look whose window is {@code full} (left, top, width, height) is minimized into it: centred on where the look was, cut
     * to the free area. Never docked to an edge.
     */
    static int[] miniAt(int[] full, int miniW, int miniH, int[] area) {
        return PowerBar.clampTo(full[0] + full[2] / 2 - miniW / 2, full[1] + full[3] / 2 - miniH / 2, miniW, miniH, area);
    }

    /** Whether a hold that became a drag actually moved the bar: a hold lifted where it was changes nothing and saves nothing. */
    static boolean moved(int originX, int originY, int lastX, int lastY) {
        return originX != lastX || originY != lastY;
    }

    /**
     * How far a hold nudge grows a bar {@code bar} pixels thick in a window {@code win} pixels thick (power-float-controls C2a): to the larger of
     * the Theme share and the Theme dp added, never past the touch size nor the window. Never under 1. The length is not grown.
     */
    static float nudgePeak(int bar, int win, float density) {
        if (bar <= 0) {
            return 1;
        }
        float peak = Math.max(Theme.POWER_NUDGE_SCALE, (bar + Theme.POWER_NUDGE_ADD_DP * density) / bar);
        float room = Math.min(win, Theme.TOUCH_MIN_DP * density);
        return Math.max(1f, Math.min(peak, room / bar));
    }

    /**
     * How far a hold nudge grows the full-size meter {@code barW} by {@code barH} pixels in a window {@code winW} by {@code winH} (power-float-controls C3): the
     * C2a share for its short side, as one scale for both sides so the meter keeps its shape, never past the window. The touch size does not cap it: the
     * meter is already thicker than that. Never under 1.
     */
    static float meterPeak(int barW, int barH, int winW, int winH, float density) {
        int thick = Math.min(barW, barH);
        if (thick <= 0) {
            return 1;
        }
        float peak = Math.max(Theme.POWER_NUDGE_SCALE, (thick + Theme.POWER_NUDGE_ADD_DP * density) / thick);
        return Math.max(1f, Math.min(peak, Math.min(winW / (float) barW, winH / (float) barH)));
    }

    /**
     * The window of a look whose own box is {@code w} by {@code h} at {@code x}, {@code y} (power-bar D26b 1): the box grown by {@code margin} pixels on every side, cut to the free
     * {@code area} (a window at the area's edge cannot reach past it, so its glow is cut there only). Left, top, width, height of the window, then the room left, top, right and
     * bottom between the window's edge and the box. The box itself never moves, so the look's place and its stored shares are as they were; with a margin of 0 the window is the box.
     */
    static int[] glowBox(int x, int y, int w, int h, int margin, int[] area) {
        int bw = Math.min(w + 2 * margin, area[0]);
        int bh = Math.min(h + 2 * margin, area[1]);
        int[] at = PowerBar.clampTo(x - margin, y - margin, bw, bh, area);
        return new int[] {at[0], at[1], bw, bh, Math.max(0, x - at[0]), Math.max(0, y - at[1]), Math.max(0, at[0] + bw - (x + w)), Math.max(0, at[1] + bh - (y + h))};
    }

    /** How much wider and taller than its rest size the meter's window is for a drag, so the nudge has room: the C3 peak's size, cut to the free area; 0 and 0 for no room. */
    static int[] meterGrow(int barW, int barH, int winW, int winH, float density, int[] area) {
        int thick = Math.min(barW, barH);
        if (thick <= 0) {
            return new int[] {0, 0};
        }
        float peak = Math.max(Theme.POWER_NUDGE_SCALE, (thick + Theme.POWER_NUDGE_ADD_DP * density) / thick);
        int w = Math.min((int) Math.ceil(barW * peak), area[0]);
        int h = Math.min((int) Math.ceil(barH * peak), area[1]);
        return new int[] {Math.max(0, w - winW), Math.max(0, h - winH)};
    }
}
