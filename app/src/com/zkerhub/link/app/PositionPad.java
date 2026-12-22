package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Map;

/**
 * The one position control (fine-position F1, F2 option A): a 3 by 3 pad of four arrows with the glyph of what moves in its centre, the Across
 * slider above it and the Down slider, vertical, to its right, the values in the target's unit, and a side panel with the item's name, a line that says
 * why an arrow is dimmed, and Reset position. Every user (the sign, the signal arrows, the power bar and meters, the floating bar) supplies only a
 * {@link PositionTarget} through {@link Source}; the pad has one look from Theme. An arrow press moves one unit and a hold repeats ({@link PositionHold});
 * a slider drag sets the axis at the finger, cut and fitted as the target's own drag is. One touch is one Undo entry for the target's owner
 * ({@code Widgets.dragBegin}); the pad is a {@link Hold} of the page's widgets, so a page change, sleep or Exit ends a hold at once and leaves no timer.
 */
final class PositionPad {
    /** The target as the page has it now: read again after every write, so the pad never works from a stale reading. */
    interface Source {
        PositionTarget get();
    }

    /** What the page does besides the pad's own refresh. */
    interface Listener {
        /** A write was made (a step, a slider value or Reset): the page shows it on its preview and the HUD window. */
        void changed();

        /** A touch that changed the item is over, or Reset was made: the page notes whose change it was, so an Undo shows it again. */
        void entry(PositionTarget target);
    }

    private final Context context;
    private final Widgets widgets;
    private Source source;
    private final Listener listener;
    private final WrapRow root;
    private final LinearLayout side;
    private final TextView name;
    private final TextView view;
    private final TextView state;
    private final TextView acrossValue;
    private final TextView downValue;
    private final Axis across;
    private final Axis down;
    private final ResetButton resetButton;
    private final Arrow[] arrows = new Arrow[4];
    private final PositionHold core;
    private final Anim.Every every;
    private final Runnable begin;
    /** The reading the dimming asks about during a refresh, so one refresh reads the settings once; null otherwise. */
    private PositionTarget reading;
    /** The owner and name of the item a touch began on, until it ends; null between touches. */
    private Object[] heldItem;
    private final PositionPress press = new PositionPress();
    private final int moduleWidth;
    private final int moduleHeight;
    /** The HUD / Screen switch (7 Dec list e), or null on a pad that has none; its chip and the line under it are in the side panel. */
    private PadSides sides;
    private TextView chip;
    private TextView chipLine;
    private Runnable switched;
    private TextView sub;
    private String subHud;
    private String subScreen;

    PositionPad(Context context, Widgets widgets, Source source, Listener listener, boolean named) {
        this.context = context;
        this.widgets = widgets;
        this.source = source;
        this.listener = listener;
        core = new PositionHold(new PositionHold.Host() {
            @Override
            public boolean fits(int dx, int dy, int k) {
                PositionTarget t = reading != null ? reading : PositionPad.this.source.get();
                // A hold ends when the item it began on is no longer the one the page moves (the bar was minimized, a look changed): nothing is written to the other
                return PositionTargets.sameItem(heldItem, t) && PositionTargets.fits(t, dx, dy, k);
            }

            @Override
            public void begin() {
                touchBegins();
            }

            @Override
            public void step(int dx, int dy, int k) {
                PositionTarget t = PositionPad.this.source.get();
                int[] at = t.at();
                t.stage(at[0] + dx * k, at[1] + dy * k);
                wrote();
            }

            @Override
            public void lift() {
                touchEnds();
            }
        });
        every = new Anim.Every(Theme.Timing.HOLD_REPEAT, new Runnable() {
            @Override
            public void run() {
                if (!core.tick(Anim.now())) {
                    release();
                }
            }
        });
        begin = new Runnable() {
            @Override
            public void run() {
                every.start();
            }
        };
        float density = context.getResources().getDisplayMetrics().density;
        float font = Math.max(1f, context.getResources().getConfiguration().fontScale);
        int arrowPx = Ui.dp(context, Theme.POS_ARROW_DP);
        int gapPx = Ui.dp(context, Theme.POS_GAP_DP);
        int padPx = 3 * arrowPx + 2 * gapPx;
        // The readout of each axis is two lines (the value and its default), so the label row is one small line taller (U24b)
        int labelPx = Math.round((Theme.POS_LABEL_DP + Theme.POS_DEFAULT_LINE_DP) * density * font);
        int rowPx = Ui.dp(context, Theme.POS_SLIDER_DP);
        boolean big = font > 1f;
        // The widest readout any target gives (a place across the HUD, in pixels) with its default under it: the cell is as wide as that at this UI and text size, so neither line wraps (U24c)
        String widest = Theme.HUD_WIDTH_PX + " px";
        int fitDp = SliderPlan.readoutDp(new String[] {widest}, new String[] {Ui.defaultText(widest)}, Theme.sz(Theme.TEXT_SECONDARY_SP, Ui.pct(context)), Math.round(font * Theme.PERCENT));
        int downPx = Math.max(Ui.dp(context, big ? Theme.POS_DOWN_COL_BIG_DP : Theme.POS_DOWN_COL_DP), Ui.dp(context, fitDp));

        across = new Axis(true);
        down = new Axis(false);
        resetButton = new ResetButton();
        acrossValue = Ui.text(context, "", false, false);
        downValue = Ui.text(context, "", false, false);
        downValue.setGravity(Theme.GRAVITY_CENTER);

        LinearLayout colA = Ui.column(context);
        LinearLayout labels = new LinearLayout(context);
        labels.setGravity(Theme.GRAVITY_LEFT_BOTTOM);
        TextView acrossName = Ui.text(context, "Left / right", false, true);
        labels.addView(acrossName, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1));
        labels.addView(acrossValue, new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Theme.WINDOW_WRAP));
        colA.addView(labels, new LinearLayout.LayoutParams(padPx, labelPx));
        colA.addView(across, new LinearLayout.LayoutParams(padPx, rowPx));
        colA.addView(new View(context), new LinearLayout.LayoutParams(padPx, Ui.dp(context, Theme.POS_ROW_GAP_DP)));
        colA.addView(grid(arrowPx, gapPx), new LinearLayout.LayoutParams(padPx, padPx));

        LinearLayout colC = Ui.column(context);
        LinearLayout downLabels = new LinearLayout(context);
        downLabels.setGravity(Theme.GRAVITY_LEFT_BOTTOM);
        TextView downName = Ui.text(context, "Up / down", false, true);
        downName.setGravity(Theme.GRAVITY_CENTER_HORIZONTAL);
        downLabels.addView(downName, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1));
        colC.addView(downLabels, new LinearLayout.LayoutParams(downPx, labelPx));
        colC.addView(downValue, new LinearLayout.LayoutParams(downPx, rowPx));
        colC.addView(new View(context), new LinearLayout.LayoutParams(downPx, Ui.dp(context, Theme.POS_ROW_GAP_DP)));
        colC.addView(down, new LinearLayout.LayoutParams(downPx, padPx));

        moduleWidth = padPx + Ui.dp(context, Theme.POS_COL_GAP_DP) + downPx;
        moduleHeight = moduleHeightPx(labelPx, rowPx, Ui.dp(context, Theme.POS_ROW_GAP_DP), padPx);
        LinearLayout module = new LinearLayout(context);
        module.addView(colA);
        module.addView(new View(context), new LinearLayout.LayoutParams(Ui.dp(context, Theme.POS_COL_GAP_DP), 1));
        module.addView(colC);

        side = Ui.column(context);
        if (named) {
            side.setMinimumWidth(Ui.dp(context, Theme.POS_SIDE_MIN_DP));
        }
        name = Ui.text(context, "", true, false);
        view = Ui.quiet(context);
        state = Ui.quiet(context);
        if (named) {
            side.addView(name, new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Theme.WINDOW_WRAP));
            side.addView(view, Ui.below(context, Theme.WINDOW_WRAP));
        }
        side.addView(state, Ui.below(context, Theme.WINDOW_WRAP));

        root = new WrapRow(context);
        root.addView(module);
        root.addView(side);
        widgets.track(new Hold() {
            @Override
            public void done(boolean show) {
                release();
            }
        }, false);
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        });
    }

    /** The width of the pad and the Down slider together, in pixels: a page that wants the side panel under them gives the control this width. */
    int moduleWidth() {
        return moduleWidth;
    }

    /** The height of the pad and the sliders together, in pixels: a page that sets a column beside them gives it this height. */
    int moduleHeight() {
        return moduleHeight;
    }

    /** The module's height from its parts: the label row, the slider row, the gap, and the 3 by 3 grid. */
    static int moduleHeightPx(int labelPx, int rowPx, int rowGapPx, int gridPx) {
        return labelPx + rowPx + rowGapPx + gridPx;
    }

    /**
     * Where the thumb is along its track from {@code from} to {@code to} (view pixels from the top of an upright slider and from the left of a flat one):
     * the least value at the start, the most at the end, so an upright thumb going down is the item going down and its value rising (F4).
     */
    static float thumbAt(long value, long least, long most, float from, float to) {
        return from + (to - from) * SliderGesture.fraction(value, least, most);
    }

    /** The control to put on a page. */
    View view() {
        return root;
    }

    /**
     * Gives the pad its HUD / Screen switch: a chip at the top of the side panel that shows the side the pad moves now and, when tapped, moves the other
     * (dimmed with a line when the item has none). A switch ends any hold first, writes nothing and adds no Undo entry; {@code switched} is what the page
     * does once the pad has the other side (the HUD window opens or closes).
     */
    void sides(PadSides s, Runnable switched) {
        sides = s;
        source = s.source();
        this.switched = switched;
        chip = Ui.button(context, s.label(), false, new Runnable() {
            @Override
            public void run() {
                flip();
            }
        });
        Ui.enable(chip, !sides.dimmed());
        chipLine = Ui.quiet(context);
        Ui.say(chipLine, s.line());
        side.addView(chipLine, 0, Ui.below(context, Theme.WINDOW_WRAP));
        side.addView(chip, 0, new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Theme.WINDOW_WRAP));
    }

    /** The card's sub-line {@code line} (from {@link Widgets#subOf}) says {@code hud} on the HUD side and {@code screen} on the Screen side, and follows the switch. */
    void subtitle(TextView line, String hud, String screen) {
        sub = line;
        subHud = hud;
        subScreen = screen;
        showSub();
    }

    private void showSub() {
        if (sub != null) {
            sub.setText(Ui.label(onHud() ? subHud : subScreen));
        }
    }

    /** Whether the pad moves the HUD side now (a pad with no switch moves its one target and says so by its page). */
    boolean onHud() {
        return sides == null || sides.onHud();
    }

    /** The switch was tapped: any hold ends, the pad takes the other side and shows it. */
    void flip() {
        release();
        if (sides == null || !sides.flip()) {
            return;
        }
        source = sides.source();
        chip.setText(sides.label());
        showSub();
        refresh();
        if (switched != null) {
            switched.run();
        }
    }

    /** The side panel, for a page to add its own rows under Reset (the Layout page's match chips). */
    LinearLayout side() {
        return side;
    }

    /** A line under the item's name for what the page's view is ("Standard view"); empty shows nothing. */
    void viewLine(String text) {
        Ui.say(view, text);
    }

    /** Whether a finger is on an arrow or a slider. */
    boolean busy() {
        return !press.idle();
    }

    /** Ends a hold now, with its Undo entry closed and no timer left: another control took the touch, or the page is leaving. */
    void release() {
        Anim.cancel(begin);
        every.stop();
        core.release();
        across.cancel();
        down.cancel();
        source.get().commit();
        for (Arrow a : arrows) {
            a.up();
        }
        press.reset();
    }

    /** The target, the arrows' dimming, the sliders, the values and the side panel take the stored settings. */
    void refresh() {
        PositionTarget t = source.get();
        int[] at = t.at();
        int[] span = t.span();
        reading = t;
        for (Arrow a : arrows) {
            a.enable(core.can(a.dx, a.dy));
        }
        reading = null;
        int[] home = t.home();
        across.show(at[0], span[0], span[1], !t.locked(true), home[0]);
        down.show(at[1], span[2], span[3], !t.locked(false), home[1]);
        Ui.defaultLine(acrossValue, t.text(true) + "\n" + Ui.defaultText(t.homeText(true)));
        Ui.defaultLine(downValue, t.text(false) + "\n" +Ui.defaultText(t.homeText(false)));
        name.setText(t.name());
        Ui.say(state, PositionTargets.state(t));
        resetButton.enable(!t.resetWrites().isEmpty());
    }

    private LinearLayout grid(int arrowPx, int gapPx) {
        int[][] moves = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        int[] at = {3, 5, 1, 7};
        LinearLayout grid = Ui.column(context);
        for (int r = 0; r < 3; r++) {
            LinearLayout line = new LinearLayout(context);
            for (int c = 0; c < 3; c++) {
                View cell = null;
                int cellAt = r * 3 + c;
                for (int i = 0; i < arrows.length; i++) {
                    if (at[i] == cellAt) {
                        arrows[i] = new Arrow(i, moves[i][0], moves[i][1]);
                        cell = arrows[i];
                    }
                }
                if (cell == null) {
                    cell = cellAt == 4 ? resetButton : new View(context);
                }
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(arrowPx, arrowPx);
                p.leftMargin = c > 0 ? gapPx : 0;
                line.addView(cell, p);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Theme.WINDOW_WRAP);
            lp.topMargin = r > 0 ? gapPx : 0;
            grid.addView(line, lp);
        }
        return grid;
    }

    /** The first change of a touch: the Undo snapshot of the item's keys, in the series of its owner (A4: never an owner that joins any series). */
    private void touchBegins() {
        PositionTarget t = source.get();
        heldItem = new Object[] {t.owner(), t.name()};
        widgets.dragBegin(t.owner(), t.keys());
    }

    /** A write was made: the Undo window starts again, the page shows it, and every row takes the stored value. */
    private void wrote() {
        widgets.dragStep();
        listener.changed();
        widgets.refreshAll();
    }

    /** The finger is up after a touch that moved the item: the bar shows once, and the page notes whose entry it was. */
    private void touchEnds() {
        heldItem = null;
        PositionTarget t = source.get();
        t.commit();
        widgets.dragLift(t.label(), true);
        listener.entry(t);
    }

    private void reset() {
        PositionTarget t = source.get();
        Map<String, Object> w = t.resetWrites();
        if (w.isEmpty()) {
            return;
        }
        release();
        String[] keys = w.keySet().toArray(new String[0]);
        widgets.resetFor(t.owner(), t.label() + " reset", keys);
        t.write(w);
        listener.changed();
        listener.entry(t);
        widgets.refreshAll();
    }

    /** One of the four arrows: a chevron on a raised face, dimmed and dead where the item cannot move, with the accent ring while held. */
    private final class Arrow extends View implements View.OnTouchListener {
        final int dx;
        final int dy;
        private final int direction;
        private final Icons icons = new Icons();
        private boolean mine;

        Arrow(int direction, int dx, int dy) {
            super(context);
            this.direction = direction;
            this.dx = dx;
            this.dy = dy;
            setOnTouchListener(this);
            face(false);
        }

        /** Dimmed at a stop but never disabled: a disabled view stops getting its touch, so a hold that reached the stop would never end (F6). */
        void enable(boolean on) {
            setAlpha(on ? 1 : Theme.DISABLED_ALPHA);
        }

        private void face(boolean pressed) {
            GradientDrawable d = Ui.box(context, pressed ? Theme.posPressed() : Theme.raised);
            d.setStroke(Ui.dp(context, pressed ? Theme.POS_RING_DP : Theme.CONTROL_EDGE_DP), pressed ? Theme.accent : Theme.control);
            setBackground(d);
        }

        /** This arrow's finger is up, or the page took the touch. */
        void up() {
            if (mine) {
                mine = false;
                face(false);
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(Ui.dp(context, Theme.POS_ARROW_DP), Ui.dp(context, Theme.POS_ARROW_DP));
        }

        @Override
        protected void onDraw(Canvas c) {
            float size = Ui.dp(context, Theme.ICON_MID_DP);
            icons.arrow(c, direction, (getWidth() - size) / 2, (getHeight() - size) / 2, size, Theme.pageInk);
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                // A dimmed arrow claims nothing and shows no ring; any other arrow claims the touch here, at the down, and only while nobody has it (F7)
                if (!core.can(dx, dy) || !press.claim(direction, e.getPointerId(e.getActionIndex()))) {
                    return true;
                }
                int result = core.press(dx, dy, Anim.now());
                mine = true;
                face(true);
                if (result == PositionHold.MOVED) {
                    Anim.after(Theme.Timing.HOLD_DELAY, begin);
                }
                return true;
            }
            if (press.owns(direction)) {
                int event = press.mean(action, e.getPointerId(e.getActionIndex()));
                if (event == PositionPress.UP || event == PositionPress.CANCEL) {
                    release();
                    refresh();
                }
                return true;
            }
            return true;
        }
    }

    /** One slider of the pad, flat or upright: the whole length is the touch area; the thumb sits at the item's place and a drag sets the axis there. */
    private final class Axis extends View {
        private final boolean flat;
        /** The slider's one gesture, for the pad's life: a refresh changes its range and value only between touches, never replaces it. */
        private final SliderGesture gesture = new SliderGesture(0, 0, 1);
        private final SliderGesture.Host host;
        private final int id;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float slop;
        private final boolean[] sent = new boolean[1];
        private long min;
        private long max;
        private long last;
        /** Where Reset position puts the item along this axis: the default mark's place (U23). */
        private long dflt;
        private boolean on = true;

        Axis(boolean flat) {
            super(context);
            this.flat = flat;
            this.id = flat ? PositionPress.FLAT : PositionPress.UPRIGHT;
            this.slop = ViewConfiguration.get(context).getScaledTouchSlop();
            this.host = new SliderGesture.Host() {
                @Override
                public void begin() {
                    touchBegins();
                }

                @Override
                public void set(long value) {
                    long v = Slider.pull(value, new long[] {(min + max) >> 1}, min, max);
                    if (v != value) {
                        gesture.set(v);
                    }
                    if (!sent[0] || v != last) {
                        sent[0] = true;
                        last = v;
                        write(v);
                    }
                    invalidate();
                }

                @Override
                public void block() {
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }

                @Override
                public void lift() {
                    touchEnds();
                }
            };
        }

        /** The page is leaving or Reset was pressed: a finger on this slider is cancelled, its entry closed, its claim let go. */
        void cancel() {
            if (gesture.dragging()) {
                gesture.touch(SliderGesture.CANCEL, 0, 0, slop, host);
            }
            press.release(id);
            free();
        }

        /** The page may scroll again: the slider's finger is up. */
        private void free() {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
        }

        void show(long value, long least, long most, boolean enabled, long home) {
            on = enabled && most > least;
            dflt = home;
            setAlpha(on ? 1 : Theme.DISABLED_ALPHA);
            if (gesture.dragging()) {
                return;
            }
            min = least;
            max = most;
            gesture.range(least, most);
            gesture.setSpan(span()[0], span()[1]);
            gesture.set(value);
            invalidate();
        }

        private float[] span() {
            float thumb = Ui.dp(context, Theme.SLIDER_THUMB_DP);
            return new float[] {thumb / 2, (flat ? getWidth() : getHeight()) - thumb / 2};
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int row = Ui.dp(context, Theme.POS_SLIDER_DP);
            setMeasuredDimension(flat ? MeasureSpec.getSize(widthSpec) : row, flat ? row : MeasureSpec.getSize(heightSpec));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            gesture.setSpan(span()[0], span()[1]);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            int pointerId = e.getPointerId(e.getActionIndex());
            int kind;
            int at = e.getActionIndex();
            if (action == MotionEvent.ACTION_DOWN) {
                // The claim is made here, at the down, for this finger, whether or not a value ever changes (F7, F8); a dimmed slider claims nothing
                if (!on || !press.claim(id, pointerId)) {
                    return false;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                sent[0] = false;
                gesture.range(min, max);
                gesture.setSpan(span()[0], span()[1]);
                gesture.set(valueNow());
                kind = SliderGesture.DOWN;
            } else {
                if (!press.owns(id)) {
                    return false;
                }
                int event = press.mean(action, pointerId);
                if (event == PositionPress.NONE) {
                    return true;
                }
                kind = event == PositionPress.MOVE ? SliderGesture.MOVE : event == PositionPress.UP ? SliderGesture.UP : SliderGesture.CANCEL;
                // Only the owner's finger is read, wherever it is in this event
                at = e.findPointerIndex(press.pointer());
                if (at < 0) {
                    return true;
                }
            }
            float along = flat ? e.getX(at) : e.getY(at);
            float cross = flat ? e.getY(at) : e.getX(at);
            gesture.touch(kind, along, cross, slop, host);
            if (kind == SliderGesture.UP || kind == SliderGesture.CANCEL) {
                press.release(id);
                free();
                // The thumb, the readout and the dimming come from the item's real place, which a car box or an end may have held back from the finger
                refresh();
            }
            invalidate();
            return true;
        }

        private long valueNow() {
            int[] at = source.get().at();
            return at[flat ? 0 : 1];
        }

        private void write(long v) {
            PositionTarget t = source.get();
            int[] at = t.at();
            t.stage(flat ? (int) v : at[0], flat ? at[1] : (int) v);
            wrote();
        }

        @Override
        protected void onDraw(Canvas c) {
            float thumb = Ui.dp(context, Theme.SLIDER_THUMB_DP);
            float r = Ui.dp(context, Theme.SLIDER_TRACK_DP) / 2f;
            float len = flat ? getWidth() : getHeight();
            float mid = (flat ? getHeight() : getWidth()) / 2f;
            float from = thumb / 2;
            float to = len - thumb / 2;
            float at = thumbAt(gesture.value(), min, max, from, to);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? Theme.control : Theme.raised);
            slab(c, from - r, to + r, mid - r, mid + r, r);
            paint.setColor(Theme.accent);
            slab(c, from - r, at + r, mid - r, mid + r, r);
            // The one detent, at the middle of the range
            float tick = Ui.dp(context, Theme.SLIDER_TICK_W_DP);
            paint.setColor(Theme.pageMuted);
            float centre = from + (to - from) / 2;
            slab(c, centre - tick / 2, centre + tick / 2, mid + r, mid + r + Ui.dp(context, Theme.SLIDER_TICK_H_DP), 0);
            // The default mark (U23), across the track at the item's default place, under the thumb
            float mark = thumbAt(dflt, min, max, from, to);
            float markW = Ui.dp(context, Theme.SLIDER_DEFAULT_W_DP);
            float markH = Ui.dp(context, Theme.SLIDER_DEFAULT_H_DP);
            float outline = Ui.dp(context, Theme.SLIDER_DEFAULT_OUTLINE_DP);
            paint.setColor(Theme.pageInk);
            slab(c, mark - markW / 2 - outline, mark + markW / 2 + outline, mid - markH / 2 - outline, mid + markH / 2 + outline, 0);
            paint.setColor(Theme.sliderDefault);
            slab(c, mark - markW / 2, mark + markW / 2, mid - markH / 2, mid + markH / 2, 0);
            float face = Ui.dp(context, Theme.SLIDER_THUMB_DP) / 2f;
            float ring = r / 2;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.onAccent);
            dot(c, at, mid, face);
            paint.setColor(Theme.accent);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ring);
            dot(c, at, mid, face - ring / 2);
        }

        /** A rounded bar from {@code a0} to {@code a1} along the slider and {@code c0} to {@code c1} across it. */
        private void slab(Canvas c, float a0, float a1, float c0, float c1, float radius) {
            if (flat) {
                rect.set(a0, c0, a1, c1);
            } else {
                rect.set(c0, a0, c1, a1);
            }
            c.drawRoundRect(rect, radius, radius, paint);
        }

        private void dot(Canvas c, float along, float cross, float radius) {
            c.drawCircle(flat ? along : cross, flat ? cross : along, radius, paint);
        }
    }

    /** The centre of the arrow pad: an icon-only Reset position button, dimmed when the item is already at its default place. */
    private final class ResetButton extends TextView {
        private final Icons icons = new Icons();
        private boolean active;

        ResetButton() {
            super(context);
            TextView self = this;
            self.setContentDescription("Reset position");
            self.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        face(active && a == MotionEvent.ACTION_DOWN);
                    }
                    return false;
                }
            });
            self.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    reset();
                }
            });
            face(false);
        }

        void enable(boolean on) {
            active = on;
            setAlpha(on ? 1 : Theme.DISABLED_ALPHA);
        }

        private void face(boolean pressed) {
            GradientDrawable d = Ui.box(context, pressed ? Theme.posPressed() : Theme.raised);
            d.setStroke(Ui.dp(context, pressed ? Theme.POS_RING_DP : Theme.CONTROL_EDGE_DP), pressed ? Theme.accent : Theme.control);
            setBackground(d);
        }

        @Override
        protected void onDraw(Canvas c) {
            float size = Ui.dp(context, Theme.ICON_MID_DP);
            icons.reset(c, (getWidth() - size) / 2, (getHeight() - size) / 2, size, Theme.pageInk);
        }
    }
}
