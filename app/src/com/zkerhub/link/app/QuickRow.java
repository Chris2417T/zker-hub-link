package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

/**
 * One row, tab or label of the quick panel (quick-hub Q4, QH14). It is drawn by {@link RailButtons}, the code the rail's list buttons are drawn with, at
 * the rail's size step, so the panel's rows have the rail list's height, corner radius, fill and text sizes. A touch shows its press at once and a
 * lift inside the row is the tap; a row with no action only shows (a stepper's value). Colours are the Theme of the moment, so the panel is built
 * again after a change.
 */
final class QuickRow extends View {
    private final RailButtons buttons;
    private final int kind;
    private final String label;
    private final boolean on;
    private final boolean chosen;
    private final float alpha;
    private final Runnable action;
    private final float density;
    private final float scale;
    private final float[] box = new float[4];
    private boolean pressed;

    QuickRow(Context context, RailButtons buttons, int kind, String label, boolean on, boolean chosen, float alpha, float scale, Runnable action) {
        super(context);
        this.buttons = buttons;
        this.kind = kind;
        this.label = label;
        this.on = on;
        this.chosen = chosen;
        this.alpha = alpha;
        this.scale = scale;
        this.action = action;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    /** The row's height in pixels: the rail list button's. */
    static int heightPx(float density, float scale) {
        return Math.round(RailButtons.rowHeight(density, scale));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(getDefaultSize(0, widthSpec), heightPx(density, scale));
    }

    @Override
    protected void onDraw(Canvas c) {
        box[2] = getWidth();
        box[3] = getHeight();
        buttons.row(c, box, kind, label, on, chosen, pressed, alpha, Theme.RAIL_RADIUS_DP * density * scale, density, scale);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (action == null) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                boolean inside = e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight();
                pressed = false;
                invalidate();
                if (inside) {
                    action.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
