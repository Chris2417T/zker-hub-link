package com.zkerhub.link.app;

import android.content.Context;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The quick panel's views (DECISIONS S14, S67; quick-hub Q2, Q4, Q5): the Undo bar on top, the three tabs (Sign, Power bar, Turn signals), the
 * chosen tab's rows in an item area, and Hide everything pinned under it. Rows, tabs and the box are {@link QuickRow} and {@link QuickBox}, drawn by
 * {@link RailButtons} at the rail's size step, so the panel reads as the rail's own list opened sideways (QH14). The item area is one height for
 * every tab, the tallest tab's rows cut to the free area, and scrolls inside only when it cannot fit, so the tabs and Hide everything never move
 * (O2). The Undo bar keeps its room while the panel is open, for the same reason. A tap goes straight to the {@link QuickModel}, which changes the
 * setting and shows its message in the same frame. A touch outside the window arrives here as ACTION_OUTSIDE and closes the panel (S73 G7); the touch
 * itself still reaches the app below. The window is the owner's and is built in {@link RailWindow}.
 */
final class QuickPanel {
    private final Context context;
    private final QuickModel model;
    private final AppPrefs prefs;
    private final QuickSession session;
    private final QuickBox root;
    private final LinearLayout body;
    private final LinearLayout tabs;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final LinearLayout pinned;
    private final LinearLayout bar;
    private final TextView barText;
    private final TextView undo;
    private final Anim.Reveal reveal;
    private final RailButtons buttons = new RailButtons();
    private final View[] rows = new View[QuickItems.MAX];
    private final float[] rowAlpha = new float[QuickItems.MAX];
    private int rowCount;
    private int freeH;
    private boolean barShown;
    private float pivotX;
    private float pivotY;

    /** {@code outside} runs when a touch lands outside the panel's window; {@code reveal} is how far open it is (S78). */
    QuickPanel(Context context, QuickModel model, AppPrefs prefs, QuickSession session, Anim.Reveal reveal,
            final Runnable outside) {
        this.context = context;
        this.model = model;
        this.prefs = prefs;
        this.session = session;
        this.reveal = reveal;
        root = new QuickBox(context);
        int pad = Ui.dp(context, Theme.GAP_DP);
        root.setPadding(pad, pad, pad, pad);
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    outside.run();
                    return true;
                }
                return false;
            }
        });
        bar = Ui.row(context);
        barText = Ui.text(context, "", false, false);
        barText.setMaxLines(Theme.QUICK_BAR_LINES);
        barText.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(barText, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1));
        undo = Ui.overlayButton(context, "Undo", true, new Runnable() {
            @Override
            public void run() {
                QuickPanel.this.model.undo();
            }
        });
        bar.addView(undo);
        root.addView(bar);
        body = Ui.column(context);
        tabs = Ui.row(context);
        body.addView(tabs, Ui.below(context, -1));
        scroll = new ScrollView(context);
        list = Ui.column(context);
        scroll.addView(list);
        body.addView(scroll, Ui.below(context, -1));
        pinned = Ui.row(context);
        body.addView(pinned, Ui.below(context, -1));
        root.addView(body);
        refresh(false);
    }

    View view() {
        return root;
    }

    /** The room the free area leaves, in pixels: the item area is cut to it when the tallest tab does not fit. */
    void setFree(int heightPx) {
        if (heightPx != freeH) {
            freeH = heightPx;
            refresh(body.getVisibility() == View.VISIBLE);
        }
    }

    /** The panel's height in pixels, computed and never measured (Q8): the window is laid out with exactly this. {@code listShown} false is the Undo pill alone. */
    int heightFor(boolean listShown) {
        float density = context.getResources().getDisplayMetrics().density;
        return QuickPlace.panelHeight(prefs.quickItems().length, density, scale(), font(), freeH, listShown);
    }

    /** Where the open and close motion grows from, in the panel's own pixels: the corner nearest the button. */
    void pivot(float x, float y) {
        pivotX = x;
        pivotY = y;
    }

    /** The owner's font scale: the Undo bar's room grows with it (Q9). */
    private float font() {
        return context.getResources().getConfiguration().fontScale;
    }

    private float scale() {
        return Theme.RAIL_SCALES[prefs.railSize()];
    }

    /**
     * Builds the bar and the rows again for the model's state and the Theme of the moment. {@code listShown} keeps the list
     * through the close motion, after the model has closed.
     */
    void refresh(boolean listShown) {
        float density = context.getResources().getDisplayMetrics().density;
        float scale = scale();
        root.setScale(scale);
        boolean message = model.message().length() > 0;
        // The message shows only while its Undo is there, or as a note on the same toast time, and goes then (Q13a, Q13b)
        barShown = message && model.showsMessage();
        // While the list shows, the bar keeps its room, so a tap that shows it moves no target (O2)
        bar.setVisibility(barShown ? View.VISIBLE : listShown ? View.INVISIBLE : View.GONE);
        bar.setMinimumHeight(listShown || barShown ? QuickPlace.barRoom(density, font()) : 0);
        barText.setTextColor(Theme.pageInk);
        barText.setText(Ui.label(model.message()));
        // The Undo button only while there is something to undo
        undo.setVisibility(model.undoShown() ? View.VISIBLE : View.GONE);
        body.setVisibility(listShown ? View.VISIBLE : View.GONE);
        tabs.removeAllViews();
        list.removeAllViews();
        pinned.removeAllViews();
        rowCount = 0;
        if (listShown) {
            int rowH = QuickRow.heightPx(density, scale);
            int gap = Ui.dp(context, Theme.TARGET_GAP_DP);
            QuickItems.Item[] sign = prefs.quickItems();
            int itemsH = QuickPlace.itemsArea(sign.length, density, scale, font(), freeH);
            LinearLayout.LayoutParams area = Ui.below(context, -1);
            area.height = itemsH;
            scroll.setLayoutParams(area);
            for (int t = 0; t < QuickTabs.COUNT; t++) {
                tabs.addView(tab(t, scale), Ui.weighted(context, 1, t > 0, rowH));
            }
            for (QuickItems.Item item : QuickTabs.items(model.tab(), sign)) {
                View r = row(item, scale, rowH);
                list.addView(r, Ui.below(context, -1));
                rows[rowCount] = r;
                rowAlpha[rowCount] = r.getAlpha();
                rowCount++;
            }
            pinned.addView(hideRow(scale), Ui.weighted(context, 1, false, rowH));
            boolean inSlots = false;
            for (QuickItems.Item item : sign) {
                if (item == QuickItems.Item.MARK_CAMERA) {
                    inSlots = true;
                    break;
                }
            }
            if (!inSlots && prefs.camOn() && session.camera() != null) {
                pinned.addView(pinnedRow(QuickItems.Item.MARK_CAMERA, scale), Ui.weighted(context, 1, true, rowH));
            }
        }
        follow();
    }

    /**
     * Sets the panel's grow and fade for how far open it is now (S78): the whole panel scales from the button's corner and
     * fades in, and each row follows the one before it. While the Undo bar shows, only the body moves, so the bar stays whole.
     */
    void follow() {
        float p = reveal.progress();
        View moving = barShown ? body : root;
        View still = barShown ? root : body;
        float scale = Theme.PANEL_SCALE_FROM + (1 - Theme.PANEL_SCALE_FROM) * p;
        moving.setPivotX(pivotX);
        moving.setPivotY(Math.max(0, Math.min(moving.getHeight(), pivotY)));
        moving.setScaleX(scale);
        moving.setScaleY(scale);
        moving.setAlpha(p);
        still.setScaleX(1);
        still.setScaleY(1);
        still.setAlpha(1);
        for (int i = 0; i < rowCount; i++) {
            rows[i].setAlpha(rowAlpha[i] * QuickPlace.itemProgress(p, i, rowCount));
        }
    }

    private View tab(final int t, float scale) {
        return new QuickRow(context, buttons, RailButtons.TAB, QuickTabs.NAMES[t], false, t == model.tab(), 1, scale, new Runnable() {
            @Override
            public void run() {
                model.selectTab(t);
            }
        });
    }

    private View hideRow(float scale) {
        return pinnedRow(QuickItems.Item.HIDE, scale);
    }

    private View pinnedRow(final QuickItems.Item item, float scale) {
        return new QuickRow(context, buttons, RailButtons.CENTRE, QuickItems.face(item, prefs, session),
                QuickItems.on(item, prefs, session), false, 1, scale, new Runnable() {
                    @Override
                    public void run() {
                        model.tap(item, 0);
                    }
                });
    }

    private View row(final QuickItems.Item item, float scale, int rowH) {
        String face = QuickItems.face(item, prefs, session);
        // Still tappable when it cannot act, so a tap gives its feedback; only dimmed
        float alpha = QuickItems.available(item) ? 1 : Theme.DISABLED_ALPHA;
        if (!QuickItems.isStepper(item)) {
            return new QuickRow(context, buttons, RailButtons.ROW, face, QuickItems.on(item, prefs, session), false, alpha, scale, new Runnable() {
                @Override
                public void run() {
                    model.tap(item, 0);
                }
            });
        }
        LinearLayout r = Ui.row(context);
        r.addView(step("−", item, -1, scale), Ui.weighted(context, 1, false, rowH));
        r.addView(new QuickRow(context, buttons, RailButtons.CENTRE, face, false, false, alpha, scale, null), Ui.weighted(context, item == QuickItems.Item.MARGIN ? Theme.QUICK_MARGIN_FACE_WEIGHT : 2, true, rowH));
        r.addView(step("+", item, 1, scale), Ui.weighted(context, 1, true, rowH));
        if (item == QuickItems.Item.MARGIN) {
            // The margin's unit on the same row (Q11): km/h | %, the stored one filled; the face takes 3 of the row's 7 parts
            boolean percent = prefs.settings().marginPercent;
            r.addView(unit("km/h", !percent, scale), Ui.weighted(context, 1, true, rowH));
            r.addView(unit("%", percent, scale), Ui.weighted(context, 1, false, rowH));
        }
        return r;
    }

    /** One half of the margin unit toggle: the stored unit is filled and does nothing; the other sets it. */
    private View unit(String name, boolean chosen, float scale) {
        return new QuickRow(context, buttons, RailButtons.TAB, name, false, chosen, 1, scale, chosen ? null : new Runnable() {
            @Override
            public void run() {
                model.tap(QuickItems.Item.UNIT, 0);
            }
        });
    }

    private View step(String sign, final QuickItems.Item item, final int dir, float scale) {
        return new QuickRow(context, buttons, RailButtons.CENTRE, sign, false, false, 1, scale, new Runnable() {
            @Override
            public void run() {
                model.tap(item, dir);
            }
        });
    }
}
