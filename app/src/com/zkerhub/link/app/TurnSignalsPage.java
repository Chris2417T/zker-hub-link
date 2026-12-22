package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import java.util.Map;

/**
 * The Turn signals page of Settings (hud-edge-glow D5, D6, D9): the switch, the look, the arrow shape, colour, sizes, the band's thickness, strength, reach,
 * length and position, the sweep's edge and the two match switches, with a live preview box, a "Preview 10 s" button and the "Also on HUD" switch. The
 * demo plays left, right, then both through {@link HudSignalFeed} over a scripted {@link SignalDemo}, so it blinks as the real path does; any real "1"
 * ends it, and it stops on page change, pause, stop, destroy, sleep and Exit. A row shows only while the switch is on and the Look uses it (SS4); the others are hidden, not dimmed.
 */
final class TurnSignalsPage {
    private final Context context;
    private final AppPrefs prefs;
    private final Widgets widgets;
    private final Runnable layoutPage;
    private SignalPreview preview;
    private android.widget.TextView previewButton;
    private HudSignalFeed feed;
    private final SignalDemo demo;
    private HudWindow window;
    private boolean ownWindow;
    private boolean ending;
    private android.widget.TextView note;
    /** The signal the Position card moves: PositionTargets.ITEM_LEFT or ITEM_RIGHT (not stored, no Undo entry). */
    private int moves = PositionTargets.ITEM_LEFT;
    private PositionPad pad;
    /** The Position card, whose own preview window the demo's window must not replace. */
    private HudPosition position;
    private final java.util.List<android.widget.TextView> chips = new java.util.ArrayList<android.widget.TextView>();

    TurnSignalsPage(Context context, AppPrefs prefs, Widgets widgets, Runnable layoutPage) {
        this.context = context;
        this.prefs = prefs;
        this.widgets = widgets;
        this.layoutPage = layoutPage;
        this.demo = new SignalDemo(new CarFeed.Source() {
            @Override
            public String read(int id) {
                return HudSignalFeed.car().read(id);
            }
        }, new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        });
    }

    private Map<String, ?> m() {
        return prefs.hudStored();
    }

    private long number(String key, long fallback) {
        return SettingsCodec.integer(m(), key, (int) fallback);
    }

    private static long[] ids(int count) {
        long[] out = new long[count];
        for (int i = 0; i < count; i++) {
            out[i] = i;
        }
        return out;
    }

    /** The page's own preview column (D12), beside the settings like the Sign page's: the box, "Preview 10 s" and "Also on HUD"; it stays in view while the settings scroll. Built before {@link #build}. */
    LinearLayout previewColumn() {
        LinearLayout page = Ui.column(context);
        page.addView(Ui.text(context, "Live preview", false, true), Ui.previewTop(context));
        preview = new SignalPreview(context);
        page.addView(preview, Ui.below(context, Theme.WINDOW_WRAP));
        previewButton = Ui.button(context, Theme.SIGNAL_PREVIEW_LABEL, true, new Runnable() {
            @Override
            public void run() {
                if (demoRunning()) {
                    endDemo();
                } else {
                    playDemo();
                }
            }
        });
        page.addView(previewButton, Ui.cardBelow(context, -1));
        page.addView(widgets.toggle("Also on HUD", "Play the preview on the HUD too", SettingsCodec.HUD_PREVIEW, new Widgets.Value() {
            @Override
            public long get() {
                return prefs.hudPreview() ? 1 : 0;
            }
        }, true), Ui.cardBelow(context, -1));
        return page;
    }

    /** The settings rows of the page. */
    LinearLayout build() {
        LinearLayout page = Ui.column(context);
        page.addView(widgets.toggle("Turn signals", "Show the left and right turn signals on the HUD while driving", SettingsCodec.HUD_SIGNALS, new Widgets.Value() {
            @Override
            public long get() {
                return prefs.hudSignals() ? 1 : 0;
            }
        }), Ui.cardBelow(context, -1));
        long[] lookIds = new long[Theme.SIGNAL_LOOK_ORDER.length];
        String[] lookNames = new String[Theme.SIGNAL_LOOK_ORDER.length];
        for (int i = 0; i < lookIds.length; i++) {
            int id = Theme.SIGNAL_LOOK_ORDER[i];
            lookIds[i] = id;
            lookNames[i] = Theme.SIGNAL_LOOK_NAMES[id];
        }
        page.addView(row(Applies.Turn.LOOK, widgets.choice("Look", "", SettingsCodec.HUD_SIG_LOOK, lookIds, lookNames, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.look(m());
            }
        }, false)), Ui.cardBelow(context, -1));
        String[] shapeNames = ArrowShapes.NAMES;
        long[] shapeIds = new long[ArrowShapes.ORDER.length];
        for (int i = 0; i < shapeIds.length; i++) {
            shapeIds[i] = ArrowShapes.ORDER[i];
        }
        page.addView(row(Applies.Turn.SHAPE, widgets.choice("Arrow shape", "Car style is the default", SettingsCodec.HUD_SIG_SHAPE, shapeIds, shapeNames, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.shape(m());
            }
        }, false)), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.COLOUR, widgets.choice("Signal colour", "", SettingsCodec.HUD_SIG_COLOUR, ids(Theme.SIGNAL_COLOUR_NAMES.length), Theme.SIGNAL_COLOUR_NAMES,
                new Widgets.Value() {
                    @Override
                    public long get() {
                        return SignalLook.colour(m());
                    }
                }, false)), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.SWEEP_EDGE, widgets.choice("Sweep edge", "", SettingsCodec.HUD_SIG_SWEEP_EDGE, ids(Theme.SIGNAL_EDGE_NAMES.length), Theme.SIGNAL_EDGE_NAMES,
                new Widgets.Value() {
                    @Override
                    public long get() {
                        return SignalLook.sweepEdge(m());
                    }
                }, false)), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.STRENGTH, widgets.slider("Strength", "", SettingsCodec.HUD_SIG_STRENGTH, Theme.SIGNAL_STRENGTH_MIN, Theme.SIGNAL_STRENGTH_MAX, 1, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.strength(m());
            }
        }, Widgets.fixed(Theme.SIGNAL_STRENGTH_DEF), Widgets.withUnit(" %"))), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.REACH, widgets.slider("Reach", "", SettingsCodec.HUD_SIG_REACH, Theme.SIGNAL_REACH_MIN, Theme.SIGNAL_REACH_MAX, 1, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.reach(m());
            }
        }, Widgets.fixed(Theme.SIGNAL_REACH_DEF), Widgets.withUnit(" %"))), Ui.cardBelow(context, -1));
        // The one note kept: a look that does not glow ignores the Strength and Reach the user may look for (SS4)
        note = Ui.text(context, Theme.SIGNAL_NOTE_NO_GLOW, false, true);
        page.addView(row(Applies.Turn.LOOK, note), Ui.below(context, Theme.WINDOW_WRAP));
        page.addView(row(Applies.Turn.BAND, widgets.slider("Band thickness", "", SettingsCodec.HUD_SIG_BAND, Theme.SIGNAL_BAND_MIN, Theme.SIGNAL_BAND_MAX, 1, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.band(m());
            }
        }, Widgets.fixed(Theme.SIGNAL_BAND_DEF), Widgets.withUnit(" px"))), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.ARROW_W, widgets.sliderOf("Arrow width", "", Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX, 1, new Widgets.Value() {
            @Override
            public long get() {
                return HudArrows.size(m())[0];
            }
        }, new String[] {SettingsCodec.HUD_SIG_AW, SettingsCodec.HUD_SIG_AH}, new Widgets.Apply() {
            @Override
            public void to(long v) {
                prefs.writeHud(HudArrows.sizeWrites(m(), (int) v, HudArrows.size(m())[1]));
            }
        }, Widgets.fixed(Theme.SIGNAL_ARROW_DEFAULT_W), Widgets.withUnit(" px"))), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.ARROW_H, widgets.sliderOf("Arrow height", "", Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX, 1, new Widgets.Value() {
            @Override
            public long get() {
                return HudArrows.size(m())[1];
            }
        }, new String[] {SettingsCodec.HUD_SIG_AW, SettingsCodec.HUD_SIG_AH}, new Widgets.Apply() {
            @Override
            public void to(long v) {
                prefs.writeHud(HudArrows.sizeWrites(m(), HudArrows.size(m())[0], (int) v));
            }
        }, Widgets.fixed(Theme.SIGNAL_ARROW_DEFAULT_H), Widgets.withUnit(" px"))), Ui.cardBelow(context, -1));
        page.addView(row(Applies.Turn.LENGTH, widgets.slider("Length", "Of the edge", SettingsCodec.HUD_SIG_LEN, Theme.SIGNAL_LEN_MIN, Theme.PERCENT, 1, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.length(m(), SignalLook.look(m()));
            }
        }, new Widgets.Value() {
            @Override
            public long get() {
                return SignalLook.look(m()) == SignalLook.SWEEP ? Theme.SIGNAL_SWEEP_LEN_DEF : Theme.SIGNAL_LEN_DEF;
            }
        }, Widgets.withUnit(" %"))), Ui.cardBelow(context, -1));
        page.addView(widgets.slider("Opacity", "How see-through the turn signals are on the HUD: every arrow and band", SettingsCodec.SIGNAL_OP_HUD, Theme.ITEM_OPACITY_MIN, Theme.ITEM_OPACITY_MAX, Theme.ITEM_OPACITY_STEP,
                new Widgets.Value() {
                    @Override
                    public long get() {
                        return SettingsCodec.itemOpacity(m(), SettingsCodec.SIGNAL_OP_HUD);
                    }
                }, Widgets.fixed(Theme.ITEM_OPACITY_DEFAULT), Widgets.withUnit(" %")), Ui.cardBelow(context, -1));
        LinearLayout posRow = new LinearLayout(context);
        posRow.addView(row(Applies.Turn.PAD, padCard()), new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        LinearLayout posSide = Ui.column(context);
        posSide.addView(row(Applies.Turn.MATCH_HEIGHT, matchCard("Match height", "Both sides take the same height and position", true)),
                new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        posSide.addView(row(Applies.Turn.MATCH_DISTANCE, matchCard("Match distance from edges", "Both arrows keep the same distance from their edges", false)),
                Ui.cardBelow(context, -1));
        posSide.addView(row(Applies.Turn.RESET_POSITION, Ui.button(context, "Reset position", false, new Runnable() {
            @Override
            public void run() {
                widgets.changing("Turn signal band position", SettingsCodec.SIGNAL_POS_KEYS);
                prefs.writeHud(SignalLook.resetPosition());
                widgets.refreshAll();
            }
        })), Ui.cardBelow(context, -1));
        LinearLayout.LayoutParams posSideAt = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        posSideAt.leftMargin = Ui.dp(context, Theme.POS_COL_GAP_DP);
        posRow.addView(posSide, posSideAt);
        page.addView(posRow, Ui.cardBelow(context, -1));
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                sync();
            }
        });
        sync();
        return page;
    }

    /** A row of the page that shows only while the switch is on and the Look uses it (SS4): the rule is {@link Applies#turnRow}. */
    private <V extends View> V row(final Applies.Turn which, V view) {
        return widgets.dependent(view, new Dependents.Rule() {
            @Override
            public boolean applies() {
                Map<String, ?> m = m();
                return Applies.turnRow(which, prefs.hudSignals(), SignalLook.look(m), HudArrows.matchHeight(m));
            }
        });
    }

    /** The one Position card: Left and Right chips as Layout's Moves, and the common position control on that signal in the HUD mode shown now, live on the HUD, with the button to the Layout page (fine-position F10, F10a, F12). */
    private LinearLayout padCard() {
        chips.clear();
        HudPosition card = new HudPosition(context, prefs, widgets, new HudPosition.Item() {
            @Override
            public int get() {
                return moves;
            }
        }, true, new Dependents.Rule() {
            @Override
            public boolean applies() {
                Map<String, ?> m = m();
                return Applies.turnRow(Applies.Turn.PAD, prefs.hudSignals(), SignalLook.look(m), HudArrows.matchHeight(m));
            }
        }, new Runnable() {
            @Override
            public void run() {
                sync();
            }
        }, layoutPage, null, false, "Turn signals show on the HUD only");
        position = card;
        pad = card.control();
        WrapRow row = new WrapRow(context);
        String[] names = {"Left", "Right"};
        int[] items = {PositionTargets.ITEM_LEFT, PositionTargets.ITEM_RIGHT};
        for (int i = 0; i < names.length; i++) {
            final int item = items[i];
            android.widget.TextView chip = Ui.button(context, names[i], false, new Runnable() {
                @Override
                public void run() {
                    pad.release();
                    moves = item;
                    marks();
                    pad.refresh();
                }
            });
            chips.add(chip);
            row.addView(chip);
        }
        marks();
        return widgets.wide("Position", "In HUD pixels from the visible area's edges.", card.body(row), card.title());
    }

    private void marks() {
        Ui.mark(context, chips.get(0), moves == PositionTargets.ITEM_LEFT);
        Ui.mark(context, chips.get(1), moves == PositionTargets.ITEM_RIGHT);
    }

    /** One of the two match switches: a tap turns it over, copies when it goes on, and is one Undo entry. */
    private LinearLayout matchCard(final String label, String sub, final boolean height) {
        final SwitchView sw = new SwitchView(context);
        LinearLayout card = widgets.custom(label, sub, sw);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                widgets.changing(label, SignalLook.switchKeys());
                prefs.writeHud(SignalLook.switchWrites(m(), height));
                widgets.refreshAll();
            }
        });
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                sw.set(height ? HudArrows.matchHeight(m()) : HudArrows.matchDistance(m()));
            }
        });
        return card;
    }

    /** Everything a stored change touches: the preview, the note, and the open HUD window. The rows show and hide through {@link Dependents}. */
    private void sync() {
        if (preview == null) {
            return;
        }
        Map<String, ?> m = m();
        int look = SignalLook.look(m);
        preview.show(m);
        boolean fell = false;
        for (HudMode mode : HudMode.values()) {
            fell |= SignalScene.anyFellBack(m, mode);
        }
        note.setText(fell ? Theme.SIGNAL_NOTE_FALLBACK : SignalLook.glows(look) ? "" : Theme.SIGNAL_NOTE_NO_GLOW);
        if (window != null) {
            int[][] ar = HudArrows.boxes(m, HudModes.shared().shown());
            window.arrows(prefs.hudSignals(), ar[0], ar[1]);
            window.looks(SignalSpec.of(m, HudModes.shared().shown()));
        }
        int[][] live = HudArrows.boxes(m, HudModes.shared().shown());
        HudWindow.arrowsLayout(prefs.hudSignals(), live[0], live[1]);
        HudWindow.looksLayout(SignalSpec.of(m, HudModes.shared().shown()));
    }

    /** The gate for the demo on the real HUD, the same for the page's window and the drive's (D12). */
    private boolean demoOnHud() {
        return SignalDemo.onHud(prefs.hudPreview(), prefs.hudSignals(), prefs.hudOn());
    }

    /** The preview button: the demo runs on the page box, and on the HUD when its switch, the signals and the HUD sign are all on. */
    private void playDemo() {
        endDemo();
        demo.start();
        if (demoOnHud()) {
            openWindow();
        }
        feed = HudSignalFeed.with(demo, new HudSignalFeed.Listener() {
            @Override
            public void onSignals(boolean left, boolean right) {
                if (ending) {
                    return;
                }
                if (demo.ended()) {
                    endDemo();
                    return;
                }
                preview.demo(left, right);
                HudWindow.demo(demoOnHud(), left, right);
            }
        });
        feed.start();
        syncPreviewButton();
    }

    /** The drive's window takes the demo as it is; outside a drive the page opens its own preview window, as the sign's preview does. */
    private void openWindow() {
        if (DriveService.running() || HudWindow.previewing() || !android.provider.Settings.canDrawOverlays(context)) {
            return;
        }
        // The card's window is the demo's window while it is open: a second one would close it (fine-position F12c)
        if (position != null && position.window() != null && position.window().isOpen()) {
            return;
        }
        Map<String, ?> m = m();
        window = new HudWindow(context, true);
        ownWindow = true;
        int[][] ar = HudArrows.boxes(m, HudModes.shared().shown());
        int[] box = prefs.hudBox(HudModes.shared().shown());
        window.area(prefs.hudArea(), prefs.hudInsets());
        window.arrows(true, ar[0], ar[1]);
        window.looks(SignalSpec.of(m, HudModes.shared().shown()));
        window.openAt(box[0], box[1], prefs.hudSize());
    }

    /** The demo ends: the feed, the page box, the HUD's own lit sides and the page's window all go; the real readings take over at once. */
    void endDemo() {
        if (ending) {
            return;
        }
        ending = true;
        if (feed != null) {
            feed.stop();
            feed = null;
        }
        demo.stop();
        if (preview != null) {
            preview.demoEnd();
        }
        HudWindow.demo(false, false, false);
        if (window != null && ownWindow) {
            window.close();
        }
        window = null;
        ownWindow = false;
        ending = false;
        syncPreviewButton();
    }

    private void syncPreviewButton() {
        if (previewButton != null) {
            previewButton.setText(demoRunning() ? "■ Stop" : Theme.SIGNAL_PREVIEW_LABEL);
        }
    }

    /** Whether a demo is running. */
    boolean demoRunning() {
        return feed != null && feed.running();
    }

    /** Another page was opened. */
    void hide() {
        endDemo();
    }

    /** Settings paused, stopped or went; the guided setup took the screen. */
    void stop() {
        endDemo();
    }

    /** A stored change from elsewhere (an Undo, a Reset) reaches the page. */
    void refresh() {
        sync();
    }
}
