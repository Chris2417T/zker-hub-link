package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The editor sheet over the map (DECISIONS S66; map redesign Option A): a card {@link Theme#MAP_SHEET_W_DP} wide docked right, left of
 * the zoom pill, with the stretch that was tapped, its map limit and the owner's own, a stepper for the new limit, Save, and Remove
 * for a stretch that is already edited, and a close button. When a tap reaches several roads (a flyover over a road) the sheet offers
 * the next one. A school-zone stretch takes no edit (S68): Save, the stepper and the chips are hidden and a badge says the limit stays
 * (U9, Q6). The limit steps and their range come from {@link EditStore}, never from here. Under the stepper two rows of quick limits
 * set the same pending value: only Save writes. The sheet is as tall as its content and scrolls when that passes the map less a gap
 * above and below ({@link MapLayout#sheetRoom}). Its controls are 44 dp to look at and 48 dp to touch ({@link MapUi}).
 */
final class EditorPanel {
    /** What the panel asks of its owner. */
    interface Host {
        /** An edit was saved or removed. */
        void changed();

        /** The stretch now shown, so the map can mark it; null for none. */
        void selected(Corrections.Stretch s);
    }

    /** What the panel says of a school zone, here and when a save is tried on one. */
    static final String ZONE_TEXT = "School zone: the limit stays.";

    /** The limit that is chosen but not saved: set by the stepper, a quick chip or a redraw from the store. */
    static final class Pending {
        private int value;

        /** The store was read again: the value is the stored one. */
        void reset(int limit) {
            value = limit;
        }

        /** A quick chip was touched. */
        void pick(int limit) {
            value = limit;
        }

        void step(int direction) {
            value = EditStore.step(value, direction);
        }

        int value() {
            return value;
        }

        /** The chip of this limit is the filled one. */
        boolean filled(int chip) {
            return chip == value;
        }
    }

    /** The value the panel starts from: the owner's limit for the stretch, else the map's. */
    static int initial(EditStore.Edit e, int shown) {
        return e != null ? e.limit : shown;
    }

    private final Context context;
    private final Corrections corrections;
    private final Host host;
    private final LinearLayout view;
    private final ScrollView scroll;
    private final TextView title;
    private final TextView badge;
    private final TextView info;
    private final TextView value;
    private final LinearLayout stepper;
    private final LinearLayout chips;
    private final TextView[] chipViews = new TextView[Theme.MAP_QUICK_LIMITS.length];
    private final LinearLayout actions;
    private final LinearLayout buttons;
    private final TextView next;
    private final TextView remove;
    private final TextView saveButton;
    private List<Corrections.Stretch> found = new ArrayList<>();
    /** The sheet is on the map (a stretch or a message); the scroll's own visibility is only ever set, never read. */
    private boolean visible;
    private int shown;
    private final Pending pending = new Pending();

    EditorPanel(Context context, Corrections corrections, Host host) {
        this.context = context;
        this.corrections = corrections;
        this.host = host;
        scroll = new ScrollView(context);
        view = Ui.column(context);
        scroll.addView(view);
        view.setBackground(Ui.edged(context, Theme.surface));
        int pad = Ui.dp(context, Theme.MAP_SHEET_PAD_DP);
        view.setPadding(pad, pad, pad, pad);
        LinearLayout head = Ui.row(context);
        title = Ui.text(context, "", true, false);
        head.addView(title, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1));
        head.addView(MapUi.button(context, "×", false, Theme.MAP_TARGET_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                close();
            }
        }));
        view.addView(head);
        info = Ui.text(context, "", false, true);
        view.addView(info);
        badge = Ui.text(context, ZONE_TEXT, false, false);
        badge.setBackground(Ui.box(context, Theme.raised));
        badge.setPadding(pad, Ui.dp(context, Theme.TARGET_GAP_DP), pad, Ui.dp(context, Theme.TARGET_GAP_DP));
        badge.setVisibility(View.GONE);
        view.addView(badge, Ui.below(context, Theme.WINDOW_WRAP));
        stepper = Ui.row(context);
        stepper.addView(MapUi.button(context, "−", false, Theme.MAP_TARGET_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                move(-1);
            }
        }), new LinearLayout.LayoutParams(Ui.dp(context, Theme.MAP_TARGET_DP), Theme.WINDOW_WRAP));
        value = Ui.text(context, "", true, false);
        value.setTextSize(Theme.MAP_VALUE_SP);
        value.setGravity(Theme.GRAVITY_CENTER);
        stepper.addView(value, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1));
        stepper.addView(MapUi.button(context, "+", false, Theme.MAP_TARGET_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                move(1);
            }
        }), new LinearLayout.LayoutParams(Ui.dp(context, Theme.MAP_TARGET_DP), Theme.WINDOW_WRAP));
        view.addView(stepper, Ui.below(context, -1));
        chips = Ui.column(context);
        quickChips();
        view.addView(chips, Ui.below(context, -1));
        actions = Ui.column(context);
        buttons = Ui.row(context);
        saveButton = MapUi.button(context, "Save", true, Theme.MAP_ACTION_MIN_W_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                save();
            }
        });
        buttons.addView(saveButton, Ui.wrap(context, false));
        remove = MapUi.button(context, "Remove edit", false, Theme.MAP_ACTION_MIN_W_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                removeEdit();
            }
        });
        next = MapUi.button(context, "Next road", false, Theme.MAP_ACTION_MIN_W_DP, Theme.MAP_VISUAL_DP, new Runnable() {
            @Override
            public void run() {
                shown = (shown + 1) % found.size();
                refresh();
            }
        });
        buttons.addView(next, Ui.wrap(context, false));
        // Save and Next road share a row; Remove edit has its own below, so the row fits the sheet at the largest font
        actions.addView(buttons, Ui.below(context, Theme.WINDOW_WRAP));
        actions.addView(remove, Ui.wrap(context, false));
        view.addView(actions, Ui.below(context, -1));
        scroll.setVisibility(View.GONE);
    }

    private void showSheet(boolean on) {
        visible = on;
        scroll.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** The quick limits in rows of {@link Theme#MAP_CHIP_COLUMNS}: a chip sets the pending value and nothing else; Save writes it. */
    private void quickChips() {
        LinearLayout row = null;
        for (int i = 0; i < chipViews.length; i++) {
            final int limit = Theme.MAP_QUICK_LIMITS[i];
            if (i % Theme.MAP_CHIP_COLUMNS == 0) {
                row = Ui.row(context);
                chips.addView(row, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
            }
            chipViews[i] = MapUi.button(context, String.valueOf(limit), false, Theme.MAP_TARGET_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    pending.pick(limit);
                    value.setText(pending.value() + " km/h");
                    markChips();
                }
            });
            row.addView(chipViews[i], Ui.weighted(context, 1, false));
        }
    }

    /** The chip equal to the pending value is filled, the others are not. */
    private void markChips() {
        for (int i = 0; i < chipViews.length; i++) {
            MapUi.mark(context, chipViews[i], pending.filled(Theme.MAP_QUICK_LIMITS[i]), Theme.MAP_CHIP_DP);
        }
    }

    View view() {
        return scroll;
    }

    /** True while a stretch is shown in the sheet (not a message only): the sheet is then in the way of the map's right side. */
    boolean open() {
        return !found.isEmpty() && visible;
    }

    /** The limit chosen but not saved, kept across a change of day or night (the page is built again). */
    int pendingValue() {
        return pending.value();
    }

    /** Puts a kept limit back after the page was built again. */
    void restorePending(int limit) {
        pending.reset(limit);
        value.setText(pending.value() + " km/h");
        markChips();
    }

    /** The close button: nothing is picked any more. */
    private void close() {
        show(new ArrayList<Corrections.Stretch>(), "");
    }

    /** The stretches under a tap, nearest first. An empty list shows the {@code why} message. */
    void show(List<Corrections.Stretch> stretches, String why) {
        found = new ArrayList<>(stretches);
        shown = 0;
        if (found.isEmpty()) {
            showSheet(!why.isEmpty());
            title.setText(why);
            info.setText("");
            badge.setVisibility(View.GONE);
            stepper.setVisibility(View.GONE);
            chips.setVisibility(View.GONE);
            actions.setVisibility(View.GONE);
            host.selected(null);
            return;
        }
        refresh();
    }

    /** The stretch shown now, or null. */
    Corrections.Stretch current() {
        return found.isEmpty() ? null : found.get(shown);
    }

    /** Draws the panel again from the stretch and the store: after a save, a remove, an undo or a change from another screen. */
    void refresh() {
        Corrections.Stretch s = current();
        if (s == null) {
            return;
        }
        showSheet(true);
        EditStore.Edit e = corrections.editOf(s);
        // An edit that is not the stretch's own (an old whole-way edit) shows here with Change and its own Remove (M6)
        boolean exact = corrections.exact(s, e);
        pending.reset(initial(e, s.shown()));
        String road = s.road == null ? "Unnamed road" : s.road;
        title.setText(Ui.label(road + " · " + corrections.lengthM(s) + " m"));
        StringBuilder text = new StringBuilder("Map: ").append(s.mapText());
        if (!s.zone) {
            if (e != null) {
                text.append(". ").append(Corrections.yoursText(e, exact));
            }
            if (s.zoneRecords > 0) {
                text.append(". School-zone parts (").append(s.zoneRecords).append(") keep their limit.");
            }
        }
        info.setText(Ui.label(text.toString()));
        // A school-zone stretch: the badge instead of Save, the stepper and the chips (the limit stays)
        badge.setVisibility(s.zone ? View.VISIBLE : View.GONE);
        stepper.setVisibility(s.zone ? View.GONE : View.VISIBLE);
        chips.setVisibility(s.zone ? View.GONE : View.VISIBLE);
        saveButton.setVisibility(s.zone ? View.GONE : View.VISIBLE);
        actions.setVisibility(View.VISIBLE);
        value.setText(pending.value() + " km/h");
        markChips();
        remove.setVisibility(e != null ? View.VISIBLE : View.GONE);
        if (e != null) {
            remove.setText(Ui.label(Corrections.removeText(e, exact)));
        }
        saveButton.setText(Ui.label(Corrections.saveText(e, exact)));
        next.setVisibility(found.size() > 1 ? View.VISIBLE : View.GONE);
        host.selected(s);
    }

    private void move(int direction) {
        pending.step(direction);
        value.setText(pending.value() + " km/h");
        markChips();
    }

    private void save() {
        Corrections.Stretch s = current();
        if (s == null) {
            return;
        }
        int code = corrections.edit(s, pending.value(), Corrections.yyyymmdd(System.currentTimeMillis()));
        if (code == EditStore.FULL) {
            info.setText("The list of corrections is full. Remove one first.");
        } else if (code == EditStore.ZONE) {
            info.setText(ZONE_TEXT);
        } else if (code == EditStore.SAVE_FAILED) {
            // The host shows the failure in its notice and leaves the drive on the saved edits; the panel draws again, then says so
            host.changed();
            refresh();
            info.setText("Could not write the file. The change is kept until the app closes.");
        } else if (code == EditStore.OK) {
            host.changed();
            refresh();
        } else {
            info.setText("That limit cannot be used.");
        }
    }

    private void removeEdit() {
        Corrections.Stretch s = current();
        EditStore.Edit e = s == null ? null : corrections.editOf(s);
        if (e != null && corrections.remove(s, e)) {
            host.changed();
            refresh();
        }
    }
}
