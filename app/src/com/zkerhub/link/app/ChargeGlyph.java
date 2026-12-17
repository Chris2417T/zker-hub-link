package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The small icons of the Charging pages, drawn by hand: the "i" of an explanation, the QR mark of Share, the archive box and the bin of History. */
final class ChargeGlyph extends View {
    static final int INFO = 0;
    static final int QR = 1;
    static final int ARCHIVE = 2;
    static final int BIN = 3;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind;
    private final float density;
    private final float stroke;

    ChargeGlyph(Context context, int kind, int colour) {
        super(context);
        this.kind = kind;
        density = context.getResources().getDisplayMetrics().density;
        paint.setColor(colour);
        stroke = Theme.CHARGE_LINE_DP * density;
        paint.setStrokeWidth(stroke);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float side = Math.min(w, h);
        float cx = w / 2;
        float cy = h / 2;
        paint.setStyle(Paint.Style.STROKE);
        if (kind == INFO) {
            float r = side / 2 - stroke;
            c.drawCircle(cx, cy, r, paint);
            c.drawLine(cx, cy, cx, cy + r / 2, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy - r / 2, stroke / 2, paint);
            return;
        }
        float cell = side / 2 - stroke;
        float u = cell / 2;
        float q = u / 2;
        if (kind == ARCHIVE) {
            // a lid over a box with a slot
            c.drawRect(cx - cell, cy - cell, cx + cell, cy - u, paint);
            c.drawRect(cx - cell + q, cy - u, cx + cell - q, cy + cell, paint);
            c.drawLine(cx - u, cy + q, cx + u, cy + q, paint);
            return;
        }
        if (kind == BIN) {
            // a lid with a handle over a body that narrows
            c.drawLine(cx - cell, cy - u, cx + cell, cy - u, paint);
            c.drawLine(cx - q, cy - u, cx - q, cy - cell, paint);
            c.drawLine(cx + q, cy - u, cx + q, cy - cell, paint);
            c.drawLine(cx - q, cy - cell, cx + q, cy - cell, paint);
            c.drawLine(cx - cell + q, cy - u, cx - u, cy + cell, paint);
            c.drawLine(cx + cell - q, cy - u, cx + u, cy + cell, paint);
            c.drawLine(cx - u, cy + cell, cx + u, cy + cell, paint);
            return;
        }
        c.drawRect(cx - cell, cy - cell, cx - cell + u, cy - cell + u, paint);
        c.drawRect(cx, cy - cell, cx + u, cy - cell + u, paint);
        c.drawRect(cx - cell, cy, cx - cell + u, cy + u, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawRect(cx + u, cy + u, cx + cell, cy + cell, paint);
    }
}
