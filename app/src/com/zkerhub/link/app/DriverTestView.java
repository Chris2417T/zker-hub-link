package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * The driver screen test's box (DD2, DD3): a filled rectangle with {@link Theme#DRIVER_TEST_TEXT} in it, sized to fit. Static
 * drawing: no frames, no animation, nothing allocated while drawing.
 */
final class DriverTestView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float wantPx;
    private final int pad;

    /** {@code fontScale} is the owner's font setting: the text is sized as at that scale so the box is checked at the largest one. */
    DriverTestView(Context context, float fontScale) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        wantPx = DriverScreen.wantPx(Theme.DRIVER_TEST_TEXT_DP, density, fontScale);
        pad = DriverScreen.padPx(Theme.DRIVER_TEST_PAD_DP, density);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Theme.DRIVER_TEST_BG);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(Theme.DRIVER_TEST_INK);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        text.setTextSize(wantPx);
        text.setTextSize(DriverScreen.fit(wantPx, text.measureText(Theme.DRIVER_TEST_TEXT), text.descent() - text.ascent(), w, h, pad));
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawRect(0, 0, getWidth(), getHeight(), fill);
        c.drawText(Theme.DRIVER_TEST_TEXT, pad, (getHeight() - text.ascent() - text.descent()) / 2, text);
    }
}
