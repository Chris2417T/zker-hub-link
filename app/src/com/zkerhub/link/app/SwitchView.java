package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * An on/off switch drawn as a pill with a round knob (DECISIONS S83): green ({@code stateOk}) with the knob at the right when on,
 * grey with the knob at the left when off. The whole pill is the touch target; its row sets the click listener.
 */
final class SwitchView extends View {
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final int width;
    private final int height;
    private final float inset;
    private boolean on;

    SwitchView(Context context) {
        super(context);
        width = Ui.dpk(context, Theme.SWITCH_WIDTH_DP);
        height = Ui.dpk(context, Theme.SWITCH_HEIGHT_DP);
        inset = Ui.dpk(context, Theme.SWITCH_INSET_DP);
        paint.setAntiAlias(true);
        setMinimumHeight(Ui.dp(context, UiSize.touchDp(Ui.sizeIndex(context))));
    }

    void set(boolean state) {
        if (state != on) {
            on = state;
            invalidate();
        }
    }

    boolean isOn() {
        return on;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(width, Math.max(height, getMinimumHeight()));
    }

    @Override
    protected void onDraw(Canvas c) {
        float top = (getHeight() - height) / 2f;
        float r = height / 2f;
        paint.setColor(on ? Theme.stateOk : Theme.control);
        rect.set(0, top, width, top + height);
        c.drawRoundRect(rect, r, r, paint);
        float knob = r - inset;
        paint.setColor(on ? Theme.onAccent : Theme.pageInk);
        c.drawCircle(on ? width - r : r, top + r, knob, paint);
    }
}
