package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * The small picture on the Power bar's Look page (ui-audit U3 P2, U5 Q8): one bar of two colours that says which way is which: regeneration grows left (down) from
 * the middle in the regeneration colour and acceleration grows right (up) in the acceleration colour, at the Theme's demo shares. It draws once from the default
 * colours, and holds no state.
 */
final class PowerKey extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Context context;

    PowerKey(Context context) {
        super(context);
        this.context = context;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Ui.dp(context, Theme.POWER_KEY_W_DP), Ui.dp(context, Theme.POWER_KEY_H_DP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float radius = h / Theme.HALF_DIV;
        paint.setColor(Theme.line);
        rect.set(0, 0, w, h);
        c.drawRoundRect(rect, radius, radius, paint);
        float half = w / Theme.HALF_DIV;
        paint.setColor(Theme.POWER_COLOURS[Theme.POWER_REGEN_COLOUR_DEFAULT]);
        rect.set(half - half * Theme.POWER_KEY_REGEN_PCT / Theme.PERCENT, 0, half, h);
        c.drawRoundRect(rect, radius, radius, paint);
        paint.setColor(Theme.POWER_COLOURS[Theme.POWER_ACCEL_COLOUR_DEFAULT]);
        rect.set(half, 0, half + half * Theme.POWER_KEY_ACCEL_PCT / Theme.PERCENT, h);
        c.drawRoundRect(rect, radius, radius, paint);
    }
}
