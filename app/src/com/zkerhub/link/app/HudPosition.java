package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Map;

/**
 * The Position card of the three HUD pages (fine-position F12): Speed limit > HUD, Power bar > HUD and Turn signals. It moves the item in the HUD mode the car shows
 * now ({@link HudModes#shown}), through the same target the Layout page makes for that mode, so the stored keys, the look's kind and the stops are Layout's, and it
 * follows the mode when the car flips it (the card's title says which). Every step is shown at once: the drive's open window takes the layout in the same call, and a
 * page with no window of its own opens a preview window while no drive runs, as the Layout page does. Under the control a button opens Display > Layout with this item
 * and mode chosen. Nothing is written when the card opens. The card is a {@link Hold} of the page's widgets: a page change or a pause ends it, and the next refresh after
 * a pause starts it again.
 */
final class HudPosition implements Hold {
    /** What the card moves now, one of PositionTargets.ITEM_; read at every step, so a page with chips changes it. */
    interface Item {
        int get();
    }

    private final Context context;
    private final AppPrefs prefs;
    private final Item item;
    /** Whether the page shows the card now (its dependent rule); null: always. */
    private final Dependents.Rule visible;
    private final Runnable moved;
    private final Runnable openLayout;
    /** The window this card opens while no drive runs; null when the page keeps its own preview window. */
    private final HudWindow own;
    private final PositionPad pad;
    private final TextView title;
    private boolean live;
    private boolean fed;
    private final HudModes.Listener follow = new HudModes.Listener() {
        @Override
        public void onShown(HudModes.Move move) {
            follow(move);
        }
    };

    /**
     * @param item what the card moves
     * @param ownWindow whether the card opens the preview window itself
     * @param visible the rule that shows the card on its page, or null when it always shows: the window is open only while it applies
     * @param moved what the page does besides the card's own live push (the sign page moves its own window)
     * @param openLayout how the page opens Display > Layout
     * @param screen what the pad moves on the Screen side (7 Dec list e), or null when the item has none
     * @param startOnScreen whether the page opens on the Screen side (a Screen page)
     * @param noScreen the line under the dimmed switch when there is no Screen side
     */
    HudPosition(Context context, final AppPrefs prefs, Widgets widgets, Item item, boolean ownWindow, Dependents.Rule visible, Runnable moved, Runnable openLayout,
            PositionPad.Source screen, boolean startOnScreen, String noScreen) {
        this.context = context;
        this.prefs = prefs;
        this.item = item;
        this.visible = visible;
        this.moved = moved;
        this.openLayout = openLayout;
        this.own = ownWindow ? new HudWindow(context, true) : null;
        PositionPad.Source hud = new PositionPad.Source() {
            @Override
            public PositionTarget get() {
                return target(PositionTargets.store(prefs), HudPosition.this.item.get());
            }
        };
        pad = new PositionPad(context, widgets, hud, new PositionPad.Listener() {
            @Override
            public void changed() {
                // A step on the Screen side moves the screen's own item: the HUD window and the page's preview are not touched
                if (pad.onHud()) {
                    push(HudModes.Move.NONE);
                    HudPosition.this.moved.run();
                } else {
                    DriveService.refreshScreenPosition();
                }
            }

            @Override
            public void entry(PositionTarget target) {
            }
        }, true);
        pad.sides(new PadSides(hud, screen, !startOnScreen, noScreen), new Runnable() {
            @Override
            public void run() {
                sync(HudModes.Move.NONE);
                HudPosition.this.moved.run();
            }
        });
        title = Ui.text(context, mode().label, true, false);
        widgets.track(this, false);
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                if (!live) {
                    start();
                } else {
                    sync(HudModes.Move.NONE);
                }
            }
        });
        start();
    }

    /** The mode the card moves things in: the one the HUD shows now. */
    static HudMode mode() {
        return HudModes.shared().shown();
    }

    /** What the card moves: the item in the mode shown, the very target the Layout page makes for it. */
    static PositionTarget target(LayoutModel.Store store, int item) {
        return PositionTargets.of(store, mode(), item);
    }

    PositionPad control() {
        return pad;
    }

    /** The mode name that follows "Position" in the card's title. */
    TextView title() {
        return title;
    }

    /** The preview window this card opened, or null. */
    HudWindow window() {
        return own;
    }

    /** The card's body: {@code top} (the page's own row, or null) and the control, with the Layout button tucked into the pad's side panel so no extra row is wasted. */
    LinearLayout body(View top) {
        LinearLayout body = Ui.column(context);
        if (top != null) {
            body.addView(top, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        }
        pad.side().addView(Ui.button(context, "Adjust on the HUD Layout", false, new Runnable() {
            @Override
            public void run() {
                adjust();
            }
        }), Ui.below(context, Theme.WINDOW_WRAP));
        body.addView(pad.view(), top == null ? new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP) : Ui.below(context, Theme.WINDOW_WRAP));
        return body;
    }

    /** The button: the Layout page opens with this item and the mode shown chosen. */
    private void adjust() {
        pad.release();
        LayoutPick.want(item.get(), mode());
        openLayout.run();
    }

    /** The card is on screen: it follows the mode shown, the car's Dynamic switch is read for it, and the preview opens when no drive owns the HUD. */
    private void start() {
        if (live) {
            return;
        }
        live = true;
        HudModes.shared().listen(follow);
        if (!fed) {
            HudModeFeed.real().acquire();
            fed = true;
        }
        title.setText(mode().label);
        sync(HudModes.Move.NONE);
    }

    /** The page changed or Settings paused: the listener, the feed and the card's own window go. */
    private void stop() {
        live = false;
        HudModes.shared().unlisten(follow);
        if (fed) {
            HudModeFeed.real().release();
            fed = false;
        }
        if (own != null) {
            own.close();
        }
    }

    @Override
    public void done(boolean show) {
        stop();
    }

    /** The mode shown changed (the car flipped it): the title, the control and the preview take that mode. */
    private void follow(HudModes.Move move) {
        title.setText(mode().label);
        pad.release();
        pad.refresh();
        sync(move);
        moved.run();
    }

    /** Whether the card's own window is wanted: the card is live and shown, no drive owns the HUD, the HUD may be drawn on and no Preview window holds it. */
    static boolean wantsWindow(boolean live, boolean shown, boolean drive, boolean mayDraw, boolean previewing) {
        return live && shown && !drive && mayDraw && !previewing;
    }

    /**
     * The card's own window is made to match the stored settings: opened while it is wanted, redrawn with the mode's place, arrows, looks, power bar and sample opacity on every
     * call (every stored change of the page reaches it through the widgets' refresh, not only a step of the control), closed when it is not wanted.
     */
    private void sync(HudModes.Move move) {
        if (own == null) {
            return;
        }
        boolean wanted = wantsWindow(live, visible == null || visible.applies(), DriveService.running(), android.provider.Settings.canDrawOverlays(context), HudWindow.previewing());
        if (!wanted || !pad.onHud()) {
            own.close();
            return;
        }
        Map<String, ?> m = prefs.hudStored();
        HudMode mode = mode();
        int[] box = HudPlaces.box(m, mode);
        show(m, mode);
        if (own.isOpen()) {
            own.placeAt(box[0], box[1], HudPlaces.size(m), move);
        } else {
            own.openAt(box[0], box[1], HudPlaces.size(m));
        }
    }

    /** One step or Reset was written: the open windows show it in this call, before the next frame. */
    private void push(HudModes.Move move) {
        Map<String, ?> m = prefs.hudStored();
        HudMode mode = mode();
        sync(move);
        int[] box = HudPlaces.box(m, mode);
        int[][] arrows = HudArrows.boxes(m, mode);
        HudWindow.layout(HudPlaces.area(m), HudPlaces.insets(m), box[0], box[1], HudPlaces.size(m));
        HudWindow.arrowsLayout(HudArrows.signalsOn(m), arrows[0], arrows[1]);
        HudWindow.looksLayout(SignalSpec.of(m, mode));
        PowerBar.Look bar = PowerBar.look(m, mode);
        HudWindow.powerLayout(bar.hudOn, bar, PowerHud.box(m, mode));
    }

    /** The card's own window takes the mode's area, arrows, looks and power bar; the sign's place follows. */
    private void show(Map<String, ?> m, HudMode mode) {
        int[][] arrows = HudArrows.boxes(m, mode);
        PowerBar.Look bar = PowerBar.look(m, mode);
        own.area(HudPlaces.area(m), HudPlaces.insets(m));
        own.arrows(HudArrows.signalsOn(m), arrows[0], arrows[1]);
        own.looks(SignalSpec.of(m, mode));
        own.power(bar.hudOn, bar, PowerHud.box(m, mode));
        own.sampleOpacity(prefs.signOpacity(true));
    }
}
