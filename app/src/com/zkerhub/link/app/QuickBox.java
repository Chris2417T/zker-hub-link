package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.LinearLayout;

/** The quick panel's box: the rail's list background and border, drawn by {@link RailButtons} like the rail's own list and the floating button (QH14). */
final class QuickBox extends LinearLayout {
    private final RailButtons buttons = new RailButtons();
    private final float density;
    private float scale = 1;

    QuickBox(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        density = context.getResources().getDisplayMetrics().density;
    }

    /** The rail's size step scale: the corner radius and the border follow it. */
    void setScale(float next) {
        scale = next;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        buttons.list(c, 0, 0, getWidth(), getHeight(), Theme.RAIL_RADIUS_DP * density * scale, Theme.RAIL_LINE_DP * density * scale);
    }
}
