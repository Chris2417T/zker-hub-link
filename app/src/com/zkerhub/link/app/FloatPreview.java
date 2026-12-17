package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * The Power bar > Screen page's centre-screen tile (fine-position F2 O6, F3a): the screen drawn to scale with its free area outlined and the floating
 * bar where the position control puts it. The real floating window is hidden while our screens are in front, so this tile is the live feedback; the
 * window takes the new place when the user leaves Settings.
 */
final class FloatPreview extends View {
    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int[] screen = {1, 1};
    private int[] area = {1, 1, 0, 0};
    private int[] bar = {0, 0, 0, 0};

    FloatPreview(Context context) {
        super(context);
        this.context = context;
    }

    /** The screen's width and height, its free area (width, height, left, top) and the bar's box (left, top, width, height) in screen pixels. */
    void show(int[] screenPx, int[] freeArea, int[] barBox) {
        screen = screenPx.clone();
        area = freeArea.clone();
        bar = barBox.clone();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float scale = Math.min(getWidth() / (float) Math.max(1, screen[0]), getHeight() / (float) Math.max(1, screen[1]));
        float left = (getWidth() - screen[0] * scale) / 2;
        float top = (getHeight() - screen[1] * scale) / 2;
        float edge = Ui.dp(context, Theme.POS_RING_DP);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.raised);
        rect.set(left, top, left + screen[0] * scale, top + screen[1] * scale);
        c.drawRect(rect, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(edge);
        paint.setColor(Theme.line);
        rect.set(left + area[2] * scale, top + area[3] * scale, left + (area[2] + area[0]) * scale, top + (area[3] + area[1]) * scale);
        c.drawRect(rect, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.accent);
        rect.set(left + bar[0] * scale, top + bar[1] * scale, left + (bar[0] + bar[2]) * scale, top + (bar[1] + bar[3]) * scale);
        float radius = Math.min(rect.width(), rect.height()) / 2;
        c.drawRoundRect(rect, radius, radius, paint);
    }
}
