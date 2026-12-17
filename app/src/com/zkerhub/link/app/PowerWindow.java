package com.zkerhub.link.app;

import android.content.Context;
import java.util.HashMap;
import java.util.Map;

/**
 * The power bar on the centre screen (power-bar D3, D4): its own floating window over other apps, exactly the bar's box (grown to the touch
 * floor) and the room the glow of Stand out on the map needs round it, placed in the free area. A long-press then a drag moves it anywhere on the free area; it is clamped there at every drop and again
 * whenever the area or the size changes (the drive calls {@link #apply} every tick, and the place is stored as shares of the room, so a
 * rotation or a split screen never leaves it outside). No keep-out from the rail or the Quick button: the user places it. A short tap shows
 * the button strip beside the bar (power-float-controls C1, C4: Minimize or Restore, Settings, Close, in {@link PowerStrip}'s own window); a meter or thick bar
 * minimized turns into the thin bar in place, with a place of its own, and Restore brings the look back at its stored place and size. Takes no focus, never keeps the screen on, never
 * covers more than its own box.
 */
final class PowerWindow implements PowerView.Host {
    private final Context context;
    private final AppPrefs prefs;
    private final RailWindow window;
    private final PowerView view;
    private final PowerStrip strip;
    private final float density;
    private PowerBar.Look look;
    private double accel;
    private double regen;
    /** True once the system refused the window; it is not asked again until the window is hidden. */
    private boolean refused;
    private boolean dragging;
    private int originX;
    private int originY;
    private int lastX;
    private int lastY;
    private int winX;
    private int winY;
    private int winW;
    private int winH;
    private int barW;
    private int barH;

    PowerWindow(Context context, AppPrefs prefs) {
        this.context = context;
        this.prefs = prefs;
        window = RailWindow.powerBar(context);
        view = new PowerView(context, this);
        density = context.getResources().getDisplayMetrics().density;
        strip = new PowerStrip(context, new PowerStrip.Actions() {
            @Override
            public void minimize() {
                minimizeBar();
            }

            @Override
            public void restore() {
                restoreBar();
            }

            @Override
            public void settings() {
                openSettings();
            }

            @Override
            public void close() {
                DriveService.closeFloat();
                hide();
            }
        });
    }

    boolean shown() {
        return window.shown();
    }

    /**
     * Brings the window up, moves it or takes it down: up while {@code wanted}, placed inside the free area of this moment. Runs at every tick,
     * so a change of area or size is cut to the area within a second.
     */
    void apply(boolean wanted, PowerBar.Look next) {
        look = next;
        if (!wanted) {
            hide();
            return;
        }
        place();
        if (!window.shown() && !refused) {
            refused = !window.show(view);
        }
    }

    /** The bar's box {left, top, width, height} in the free area while its window is up, else null (the sprint panel keeps clear of it). */
    int[] box() {
        return window.shown() ? new int[] {winX, winY, winW, winH} : null;
    }

    /** The sprint panel was added above this window: the bar and its strip go on top again, in that order (V5). */
    void raise() {
        if (window.shown()) {
            window.hide();
            refused = !window.show(view);
        }
        strip.raise();
    }

    /** The two bands now, from the feed. */
    void levels(double nextAccel, double nextRegen) {
        accel = nextAccel;
        regen = nextRegen;
        if (look != null) {
            view.set(look, barW, barH, accel, regen, window.shown());
        }
    }

    /** The feed stopped: the bar is 0 at once, with no glide and no frame loop. */
    void stop() {
        accel = 0;
        regen = 0;
        view.stop();
    }

    /** Takes the window down at once and forgets a drag in progress; the strip and its timer go with it. Safe to call twice. */
    void hide() {
        strip.hide();
        view.release();
        dragging = false;
        refused = false;
        window.hide();
    }

    private void place() {
        int[] area = window.freeArea();
        int[] size = look.mini ? PowerControls.miniSize(look, density, area) : PowerBar.floatSize(look, density, area);
        winW = size[0];
        winH = size[1];
        barW = size[2];
        barH = size[3];
        int[] at;
        if (dragging) {
            // A drag follows the finger, cut again to the area of this moment
            at = PowerBar.clampTo(lastX, lastY, winW, winH, area);
            lastX = at[0];
            lastY = at[1];
        } else {
            at = restAt(area);
        }
        winX = at[0];
        winY = at[1];
        strip.follow(new int[] {winX, winY, winW, winH}, look.vertical(), area, PowerControls.items(look));
        placeWindow();
        view.set(look, barW, barH, accel, regen, window.shown());
    }

    /** Where the window rests: the stored place, or for the thin bar a minimized look turned into, its own stored place. */
    private int[] restAt(int[] area) {
        int[] fine = look.mini ? prefs.powerMiniPlace() : prefs.powerPlace();
        return PowerBar.floatBox(fine[0], fine[1], winW, winH, area);
    }

    /**
     * Puts the window at the rest place ({@code lastX}, {@code lastY} while a drag is on, else {@code winX}, {@code winY}). The full-size meter's window is
     * grown about the meter for a drag, so the hold nudge has room (power-float-controls C3); it is the rest size again when the drag ends.
     */
    private void placeWindow() {
        int[] grow = dragging && look != null && look.meterShown() ? PowerControls.meterGrow(barW, barH, winW, winH, density, window.freeArea()) : new int[] {0, 0};
        int x = dragging ? lastX : winX;
        int y = dragging ? lastY : winY;
        int[] area = window.freeArea();
        grow[0] = Math.min(grow[0], 2 * Math.max(0, Math.min(x, area[0] - (x + winW))));
        grow[1] = Math.min(grow[1], 2 * Math.max(0, Math.min(y, area[1] - (y + winH))));
        int[] box = PowerBar.clampTo(x - grow[0] / 2, y - grow[1] / 2, winW + grow[0], winH + grow[1], area);
        // The window is the look's box grown by the glow's reach on every side (power-bar D26b 1), so the glow is never cut; the look's own place and the stored shares are the box's
        int margin = look != null && look.stand ? (int) Math.ceil(Theme.POWER_HALO_MARGIN_DP * density) : 0;
        int[] room = PowerControls.glowBox(box[0], box[1], winW + grow[0], winH + grow[1], margin, area);
        window.placeRail(room[0], room[1], room[2], room[3]);
        view.room(room[4], room[5], room[6], room[7]);
    }

    @Override
    public void dragStart() {
        if (look == null) {
            return;
        }
        strip.hide();
        int[] at = restAt(window.freeArea());
        originX = at[0];
        originY = at[1];
        lastX = at[0];
        lastY = at[1];
        dragging = true;
        placeWindow();
    }

    @Override
    public void dragMove(float rawX, float rawY, float startRawX, float startRawY) {
        if (!dragging) {
            return;
        }
        int[] area = window.freeArea();
        int[] at = PowerBar.clampTo(originX + Math.round(rawX - startRawX), originY + Math.round(rawY - startRawY), winW, winH, area);
        lastX = at[0];
        lastY = at[1];
        placeWindow();
    }

    @Override
    public void dragEnd(boolean cancelled) {
        if (!dragging) {
            return;
        }
        dragging = false;
        // A hold lifted where it was saves no place
        if (!cancelled && PowerControls.moved(originX, originY, lastX, lastY)) {
            int[] fine = PowerBar.floatFine(lastX, lastY, winW, winH, window.freeArea());
            prefs.writeHud(PowerBar.floatWrites(look, fine[0], fine[1]));
        }
        if (look != null) {
            place();
        }
    }

    /** A short tap shows the button strip, or hides it when it is up. */
    @Override
    public void tap() {
        if (look == null) {
            return;
        }
        strip.tapBar(new int[] {winX, winY, winW, winH}, look.vertical(), window.freeArea(), PowerControls.items(look));
    }

    /** Minimize: the meter or thick bar becomes the thin bar, centred where it was and cut to the free area; its own place is stored and the drive shows it with the stored change. The strip and the quick panel both come here. */
    void minimizeBar() {
        // A look is kept while the window is down (hidden or closed): there is no bar to minimize then, so nothing is written
        if (look == null || !window.shown()) {
            return;
        }
        prefs.writeHud(PowerControls.minimizeWrites(look, density, winX, winY, winW, winH, window.freeArea()));
    }

    /** Restore: the look comes back at its stored place and size (neither was changed by the thin bar). */
    private void restoreBar() {
        prefs.writeHud(PowerControls.restoreWrites());
    }

    /** Settings opens at the Power bar Screen page (the floating bar is the screen bar), from any app or the home screen, as the rail's Settings button opens it. */
    private void openSettings() {
        SettingsLink.open(context, SettingsPages.POWER_SCREEN);
    }
}
