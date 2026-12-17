package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * The floating power bar's button strip (power-float-controls C1, C1a, C4): Minimize or Restore (by the look), Settings and Close in a small window of its own beside the
 * bar, so the bar's window never grows or moves for it. It has the rail's flags (no focus, touches outside go to the app below, no new flag),
 * is placed in the free area across the bar's thin side and cut into it, and appears and goes at once. Its hide timer is the one Theme timing,
 * started with the strip and cancelled by every way it goes ({@link PowerStripState}).
 */
final class PowerStrip implements PowerStripState.Host {
    /** What a button does. */
    interface Actions {
        void minimize();

        void restore();

        void settings();

        void close();
    }

    private final RailWindow window;
    private final Actions actions;
    private final PowerStripState state = new PowerStripState(this);
    private final StripView view;
    private final float density;
    private final float fontScale;
    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            state.timeout();
        }
    };
    private int[] bar = new int[4];
    private boolean vertical;
    private int[] area = new int[4];
    /** The buttons now offered, in order (PowerControls.items). */
    private int[] items = new int[0];

    PowerStrip(Context context, Actions actions) {
        this.actions = actions;
        window = RailWindow.powerStrip(context);
        view = new StripView(context);
        density = context.getResources().getDisplayMetrics().density;
        fontScale = context.getResources().getConfiguration().fontScale;
    }

    boolean shown() {
        return state.shown();
    }

    /** A short tap on the bar, whose window is {@code box} (left, top, width, height) in {@code free}, with the buttons {@code offered}: the strip shows, or goes when it is up. */
    void tapBar(int[] box, boolean isVertical, int[] free, int[] offered) {
        follow(box, isVertical, free, offered);
        state.tapBar();
    }

    /** The bar's window, the free area or the offered buttons changed: a strip that is up is placed again, cut to the area. */
    void follow(int[] box, boolean isVertical, int[] free, int[] offered) {
        items = offered.clone();
        bar = box.clone();
        vertical = isVertical;
        area = free.clone();
        if (state.shown()) {
            placeAt();
        }
    }

    /** The sprint panel was added above this window: a strip that is up goes on top again (V5). */
    void raise() {
        if (window.shown()) {
            window.hide();
            window.show(view);
        }
    }

    /** A button, a drag, sleep, Exit or a window that goes away: the strip and its timer go. Safe to call twice. */
    void hide() {
        state.hide();
    }

    private void placeAt() {
        int[] size = PowerControls.stripSize(vertical, density, fontScale, area, items.length);
        int[] at = PowerControls.stripAt(bar, size[0], size[1], vertical, Math.round(Theme.POWER_STRIP_GAP_DP * density), area);
        window.placeRail(at[0], at[1], size[0], size[1]);
        view.arrange(vertical, size[0], size[1]);
    }

    @Override
    public void showStrip() {
        placeAt();
        window.show(view);
        view.invalidate();
    }

    @Override
    public void hideStrip() {
        window.hide();
    }

    @Override
    public void arm() {
        Anim.cancel(timeout);
        Anim.after(Theme.Timing.POWER_CONTROLS_HIDE, timeout);
    }

    @Override
    public void disarm() {
        Anim.cancel(timeout);
    }

    private void press(int button) {
        state.hide();
        if (button == PowerControls.MINIMIZE) {
            actions.minimize();
        } else if (button == PowerControls.RESTORE) {
            actions.restore();
        } else if (button == PowerControls.SETTINGS) {
            actions.settings();
        } else if (button == PowerControls.CLOSE) {
            actions.close();
        }
    }

    /** The offered buttons, drawn in Theme colours: an outline icon over its label. */
    private final class StripView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Icons icons = new Icons();
        private boolean tall;
        private int stripW;
        private int stripH;
        private int down = -1;

        StripView(Context context) {
            super(context);
        }

        void arrange(boolean isTall, int w, int h) {
            tall = isTall;
            stripW = w;
            stripH = h;
        }

        private int buttonW() {
            return tall ? stripW : stripW / items.length;
        }

        private int buttonH() {
            return tall ? stripH / items.length : stripH;
        }

        @Override
        protected void onDraw(Canvas c) {
            float radius = Theme.RAIL_RADIUS_DP * density;
            float edge = Theme.CONTROL_EDGE_DP * density;
            float pad = Theme.RAIL_PAD_DP * density;
            float icon = Theme.ICON_LARGE_DP * density;
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Theme.railInk);
            for (int i = 0; i < items.length; i++) {
                int item = items[i];
                float left = tall ? 0 : i * buttonW();
                float top = tall ? i * buttonH() : 0;
                float right = left + buttonW();
                float bottom = top + buttonH();
                fill.setStyle(Paint.Style.FILL);
                fill.setColor(Theme.railBg);
                c.drawRoundRect(left, top, right, bottom, radius, radius, fill);
                fill.setStyle(Paint.Style.STROKE);
                fill.setStrokeWidth(edge);
                fill.setColor(Theme.control);
                c.drawRoundRect(left + edge / 2, top + edge / 2, right - edge / 2, bottom - edge / 2, radius, radius, fill);
                float iconLeft = (left + right - icon) / 2;
                float iconTop = top + pad / 2;
                if (item == PowerControls.SETTINGS) {
                    icons.sliders(c, iconLeft, iconTop, icon, Theme.accent);
                } else {
                    icons.strip(c, item == PowerControls.CLOSE ? 1 : item == PowerControls.RESTORE ? 2 : 0, iconLeft, iconTop, icon, item == PowerControls.CLOSE ? Theme.signRed : Theme.accent);
                }
                float size = Theme.BUTTON_TEXT_DP * density * Math.max(1f, fontScale);
                text.setTextSize(size);
                text.setTextSize(SignRenderer.fit(size, text.measureText(Theme.POWER_STRIP_LABELS[item]), buttonW() - pad));
                c.drawText(Theme.POWER_STRIP_LABELS[item], (left + right) / 2, bottom - pad, text);
            }
        }

        /** A touch that lifts on the button it landed on presses it; one that lands or lifts elsewhere does nothing. */
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int at = PowerControls.buttonAt(e.getX(), e.getY(), tall, buttonW(), buttonH(), stripW, stripH);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = at;
                    return true;
                case MotionEvent.ACTION_UP:
                    int pressed = at >= 0 && at == down ? at : -1;
                    down = -1;
                    if (pressed >= 0 && pressed < items.length) {
                        press(items[pressed]);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    down = -1;
                    return true;
                default:
                    return true;
            }
        }
    }
}
