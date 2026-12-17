package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Renders a {@link QrMatrix} on a pure white quiet-zone plate for reliable scanning from a car head unit.
 * Zero per-frame allocations and zero raw colours or numbers above 8.
 */
final class QrView extends View {
    private final Paint bg = new Paint();
    private final Paint fg = new Paint();
    private QrMatrix qr;

    QrView(Context context) {
        super(context);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(Theme.DRIVER_TEST_BG);
        fg.setStyle(Paint.Style.FILL);
        fg.setColor(Theme.DRIVER_TEST_INK);
    }

    void setQr(QrMatrix matrix) {
        qr = matrix;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        c.drawRect(0, 0, w, h, bg);
        if (qr == null) {
            return;
        }
        int quiet = Theme.CHARGE_QR_QUIET;
        int total = qr.size + quiet + quiet;
        int side = Math.min(w, h);
        float cell = (float) side / total;
        float ox = (w - cell * total) / 2f;
        float oy = (h - cell * total) / 2f;
        for (int y = 0; y < qr.size; y++) {
            float top = oy + (y + quiet) * cell;
            float bot = top + cell;
            for (int x = 0; x < qr.size; x++) {
                if (qr.get(x, y)) {
                    float left = ox + (x + quiet) * cell;
                    c.drawRect(left, top, left + cell, bot, fg);
                }
            }
        }
    }
}
