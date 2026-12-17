package com.zkerhub.link.app;

import android.content.Context;
import android.content.Intent;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Puts the quick button and its panel on screen and keeps them in step with the stored settings (DECISIONS S14, S67,
 * S73 G7). The button is a small window of its own that drags without a long-press and snaps to the left or right edge;
 * a tap opens the panel, a second tap within the double-tap time closes it and opens the app's home (CP44), and the panel closes 5 s after the last tap or at once on a tap outside it. Both windows are built in
 * {@link RailWindow}; this class owns no window params. The panel grows open and shrinks closed (S78) and the button dips
 * when pressed, both on one {@link Anim.Frames} loop that runs only while something moves; the panel's window is removed
 * only after the close motion has ended. The button is added after the rail so it is on top of it, and it
 * keeps clear of the rail's hidden tab. Turning the button off removes both windows; a refused window is not asked again
 * until the button is turned off and on, so a revoked overlay permission gives no retry loop. The rail's Quick tile opens the same panel
 * (quick-hub Q2): on Sign, docked flush to the rail, and it works with the button switched off, which removes the button's window only.
 * The panel opened from the rail closes when the rail is dragged or hidden and follows it when the rail grows or moves. Everything is
 * hidden: the button comes back whatever its switch says, so the way back is never gone.
 */
final class QuickControl implements QuickButton.Host {
    private final Context context;
    private final AppPrefs prefs;
    private final QuickSession session;
    private final Runnable changed;
    private final RailWindow buttonWindow;
    private final RailWindow panelWindow;
    private final QuickButton button;
    private final QuickModel model;
    private final QuickPanel panel;
    private final RailPlacer rail;
    private boolean refused;
    private boolean dragging;
    private int originX;
    private int originY;
    private int lastX;
    private int lastY;
    private boolean outsideClosed;
    private long outsideClosedAt;
    /** True while the panel was opened from the rail's Quick tile: it is docked to the rail and not to the button. */
    private boolean fromRail;
    /** Whether the outside touch that last closed the panel closed one opened from the rail: the tile's tap that follows it is the toggle, not an open. */
    private boolean outsideClosedRail;
    /** Where the panel's open motion grows from, in the panel's own pixels: the opener's middle, from {@link QuickPlace#place} (Q8). */
    private float pivotX;
    private float pivotY;
    private boolean toggleClose;
    private final QuickDoubleTap doubleTap = new QuickDoubleTap();
    private final Anim.Reveal reveal = new Anim.Reveal(Anim::now);
    private final Anim.Press press = new Anim.Press(Anim::now);
    private final Anim.Frames frames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            onFrame();
        }
    });

    /** {@code changed} runs after a tap changed something the drive must carry on: a session switch or a stored setting. */
    QuickControl(Context context, AppPrefs prefs, QuickSession session, RailPlacer rail, Runnable changed) {
        this.context = context;
        this.rail = rail;
        this.prefs = prefs;
        this.session = session;
        this.changed = changed;
        buttonWindow = RailWindow.quickButton(context);
        panelWindow = RailWindow.quickPanel(context);
        button = new QuickButton(context, this);
        model = new QuickModel(prefs, session, new QuickModel.Timer() {
            @Override
            public void after(Theme.Timing delay, Runnable r) {
                Anim.after(delay, r);
            }

            @Override
            public void cancel(Runnable r) {
                Anim.cancel(r);
            }
        }, new Runnable() {
            @Override
            public void run() {
                onModelChanged();
            }
        });
        model.setOpener(new QuickModel.Opener() {
            @Override
            public void open(int page) {
                SettingsLink.open(QuickControl.this.context, page);
            }
        });
        panel = new QuickPanel(context, model, prefs, session, reveal, new Runnable() {
            @Override
            public void run() {
                outside();
            }
        });
    }

    private DisplayMetrics screen() {
        return context.getResources().getDisplayMetrics();
    }

    /** The rail's edge gap at its current size step (S148b). */
    private int keep() {
        return QuickPlace.keepOut(screen().density, prefs.railSize());
    }

    /** Brings the button and panel in line with the stored settings and the rail. Safe to call at every tick. */
    void apply(Options o) {
        // The switch removes the button's window only: the rail's Quick tile still opens the panel (QH8). While everything is hidden the
        // button stays, so there is always a way back
        if (!QuickPlace.buttonShown(prefs.quickOn(), session.hidden())) {
            refused = false;
            if (buttonWindow.shown()) {
                dragging = false;
                button.release();
                button.setPress(1);
                buttonWindow.hide();
            }
        } else if (!buttonWindow.shown() && !refused) {
            refused = !buttonWindow.show(button);
        }
        button.setStep(prefs.railSize());
        placePanel(o);
        place(o);
        face();
    }

    /** The rail has moved or changed size: the open panel docks to it now, with no wait for the tick (Q7). */
    void dock(Options o) {
        placePanel(o);
    }

    /** The rail's Quick tile: the panel opens on Sign, beside the rail, and the stored tab is not touched (Q2). */
    void openFromRail() {
        // A touch on the tile arrives outside the open panel first and closes it: the lift that follows is then the toggle, not a new open
        boolean justClosed = outsideClosedRail && Anim.now() - outsideClosedAt <= Theme.QUICK_RAIL_TOGGLE_MS;
        int what = QuickPlace.railTap(model.isOpen(), fromRail, justClosed);
        if (what == QuickPlace.RAIL_CLOSE) {
            model.close();
            return;
        }
        if (what == QuickPlace.RAIL_NOTHING) {
            outsideClosedRail = false;
            return;
        }
        fromRail = true;
        model.openOnSign();
        layoutPanel();
    }

    /** The rail is on the centre screen (U27f): it is not hidden and its Screen switch is on. Every place that docks to the rail or keeps clear of it asks this. */
    private boolean railOnScreen() {
        return session.railShown() && prefs.slScreen();
    }

    /** Closes a panel the rail's tile opened when the rail is dragged, hidden or gone, then docks the panel for the rail as it is now (Q8). */
    private void placePanel(Options o) {
        if (fromRail && model.isOpen() && !QuickPlace.railPanelStays(o.hidden, rail.dragging(), railOnScreen())) {
            model.close();
        }
        layoutPanel();
    }

    /**
     * Docks the panel with {@link QuickPlace#place}, from the panel's computed height (Q8): beside the rail while the rail's tile opened it, else beside the
     * button, moved off a rail in its way. The one call every open, size, font, tab, rail and colour change goes through, before the window is shown or
     * relaid out, so the first frame is already in place.
     */
    private void layoutPanel() {
        int[] area = panelWindow.freeArea();
        int gap = Ui.dp(context, Theme.QUICK_PANEL_GAP_DP);
        int[] railRect = railOnScreen() ? rail.rect() : null;
        int opener = fromRail && railRect != null ? QuickPlace.OPEN_RAIL : QuickPlace.OPEN_BUTTON;
        Options stored = prefs.options();
        int railStyle = QuickPlace.styleFor(stored.style == Options.ROW, stored.hidden);
        panel.setFree(QuickPlace.freeHeight(railRect, railStyle, area[1], gap));
        int width = Ui.dp(context, Theme.QUICK_PANEL_WIDTH_DP);
        int panelH = panel.heightFor(QuickPlace.listShown(model.isOpen(), reveal.active()));
        int[] at = QuickPlace.place(railRect, railStyle, buttonRect(), opener, width, panelH, area, gap);
        int[] win = QuickPlace.windowAt(at[0], at[1], width, panelH, area);
        panelWindow.dockPanel(win[0] == 1, win[1], win[2], width, panelH);
        pivotX = at[2];
        pivotY = at[3];
    }

    /** The floating button's window {left, top, width, height} where {@link #place} puts it (or would put it), for the panel to sit beside. */
    private int[] buttonRect() {
        int[] area = buttonWindow.freeArea();
        int size = button.sizePx();
        int[] railRect = railOnScreen() ? rail.rect() : null;
        int[] spot = QuickPlace.spot(prefs.quickSide() == Options.RIGHT, prefs.quickY(), area[0], area[1], size, keep(), railRect,
                Ui.dp(context, Theme.QUICK_RAIL_GAP_DP));
        return new int[] {spot[0], spot[1] + button.offsetPx(), size, button.heightPx()};
    }

    private void place(Options o) {
        if (dragging || !buttonWindow.shown()) {
            return;
        }
        int[] area = buttonWindow.freeArea();
        int size = button.sizePx();
        boolean right = prefs.quickSide() == Options.RIGHT;
        int keep = keep();
        // It keeps clear of the rail, or of the tab while the rail is hidden: the button moves, never the rail (S136a O7)
        int[] railRect = railOnScreen() ? rail.rect() : null;
        int[] spot = QuickPlace.spot(right, prefs.quickY(), area[0], area[1], size, keep, railRect, Ui.dp(context, Theme.QUICK_RAIL_GAP_DP));
        if (spot[2] == 1) {
            buttonWindow.dock(right, keep, spot[1] + button.offsetPx(), 0);
        } else {
            buttonWindow.dragTo(spot[0], spot[1] + button.offsetPx());
        }
    }

    /** The crossed eye on the button's face while everything is hidden (Q8). */
    private void face() {
        button.setFace(session.hidden());
    }

    /** A tap on the rail's Visual button: the Quick panel's Visual item, so the engine, the rail and an open panel follow in the same frame (S161b O5), but with no Undo pill (S161d). */
    void visualTap() {
        model.tap(QuickItems.Item.VISUAL, 0, false);
    }

    /** Double-tap on the speed limit sign (visible or hidden tab): marks a camera and shows the Undo pill beside the rail. */
    void markCameraFromSign() {
        fromRail = true;
        model.tap(QuickItems.Item.MARK_CAMERA, 0, true);
    }

    /** The model changed: the rows, the face and the drive's switches follow in the same frame (Q8, Q11). */
    private void onModelChanged() {
        // A turn-round (a tap during the open or the close) starts from where the panel is, so it never jumps (S78)
        reveal.set(model.isOpen());
        sync();
        face();
        changed.run();
    }

    /**
     * Brings the panel's views, its window and the frame loop in line with the model and the motion. The window is added
     * when the panel opens and removed only when nothing is left to show: not open, no Undo, and the close motion over (S78).
     */
    private void sync() {
        boolean moving = reveal.active();
        panel.refresh(QuickPlace.listShown(model.isOpen(), moving));
        if (QuickPlace.panelUp(model.isOpen(), model.undoShown(), moving)) {
            // Placed before the window is added or relaid out, from the computed height: the first frame is in place (Q8)
            layoutPanel();
            if (!panelWindow.shown()) {
                panelWindow.show(panel.view());
            }
            aim();
        } else {
            fromRail = false;
            panelWindow.hide();
        }
        if (moving || press.active()) {
            frames.start();
        } else {
            frames.stop();
        }
    }

    /** Points the motion at the opener: the pivot {@link QuickPlace#place} gave. */
    private void aim() {
        panel.pivot(pivotX, pivotY);
    }

    /** One display frame of the panel's motion or the button's press; the loop stops itself when both are over. */
    private void onFrame() {
        aim();
        panel.follow();
        button.setPress(press.scale());
        if (!reveal.active() && !press.active()) {
            panel.follow();
            button.setPress(press.scale());
            sync();
        }
    }

    /** Colours again after day or night changed. */
    void restyle() {
        button.restyle();
        sync();
    }

    private void takeDown() {
        model.stop();
        frames.stop();
        reveal.reset();
        button.setPress(1);
        panelWindow.hide();
        buttonWindow.hide();
    }

    /** Puts the button on top again, after the rail was added again (K57). */
    void raise() {
        if (buttonWindow.shown()) {
            buttonWindow.hide();
            refused = !buttonWindow.show(button);
        }
    }

    /** The sprint panel was added above everything: an open quick panel goes on top again, after the button (V5). */
    void raisePanel() {
        panelWindow.raise(panel.view());
    }

    /** The button's window box {left, top, width, height} in the free area while it is up, else null (the sprint panel keeps clear of it). */
    int[] box() {
        return buttonWindow.shown() ? buttonRect() : null;
    }

    /** Removes both windows and every timer. */
    void stop() {
        fromRail = false;
        // The drive's hooks go with it, so the shared session never holds a dead service
        session.setPower(null);
        button.release();
        takeDown();
    }

    /** The tap-outside callback of the panel's window: close, and remember when, for the button's toggle. */
    private void outside() {
        outsideClosed = model.isOpen();
        outsideClosedRail = outsideClosed && fromRail;
        outsideClosedAt = Anim.now();
        model.outside();
    }

    @Override
    public void press() {
        // A touch on the button while the panel is up arrives outside the panel first: that touch closes the panel
        toggleClose = outsideClosed && Anim.now() - outsideClosedAt <= Theme.QUICK_TOGGLE_MS;
        outsideClosed = false;
        press.start();
        frames.start();
    }

    @Override
    public void tap() {
        // A second tap in time: the panel (opened by the first, or closed by this touch landing outside it) is closed, and the app's home opens
        if (doubleTap.tap(Anim.now(), ViewConfiguration.getDoubleTapTimeout())) {
            toggleClose = false;
            model.close();
            context.startActivity(new Intent(context, SpeedLimitActivity.class).addFlags(Theme.INTENT_NEW_TASK));
            return;
        }
        if (toggleClose) {
            toggleClose = false;
            return;
        }
        fromRail = false;
        model.open();
        layoutPanel();
    }

    @Override
    public void dragStart() {
        dragging = true;
        doubleTap.drag();
        model.close();
        int[] m = buttonWindow.freeArea();
        int size = button.sizePx();
        int keep = keep();
        originX = QuickPlace.sideX(prefs.quickSide() == Options.RIGHT, m[0], size, keep);
        originY = QuickPlace.topY(prefs.quickY(), m[1], size, keep);
        lastX = originX;
        lastY = originY;
    }

    @Override
    public void dragMove(float rawX, float rawY, float startRawX, float startRawY) {
        if (!dragging) {
            return;
        }
        int[] m = buttonWindow.freeArea();
        int size = button.sizePx();
        int keep = keep();
        lastX = QuickPlace.dragClamp(originX + Math.round(rawX - startRawX), m[0], size, keep);
        lastY = QuickPlace.dragClamp(originY + Math.round(rawY - startRawY), m[1], size, keep);
        buttonWindow.dragTo(lastX, lastY + button.offsetPx());
    }

    @Override
    public void dragEnd(float rawX, boolean cancelled) {
        if (!dragging) {
            return;
        }
        dragging = false;
        if (!cancelled) {
            DisplayMetrics m = screen();
            prefs.setQuickPlace(QuickPlace.sideAt(rawX, m.widthPixels), QuickPlace.yPct(lastY, buttonWindow.freeArea()[1], button.sizePx(), keep()));
        }
        place(prefs.options());
    }
}
