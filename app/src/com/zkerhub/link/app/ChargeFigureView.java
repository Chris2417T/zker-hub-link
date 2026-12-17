package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * One figure of the This charge page (charging-page CP9, CP24 f): a number in the page's bold size with its unit beside it in the small size, drawn by
 * hand so that a digit that changed can roll. The first part is the figure that rolls; a character that did not change stays still, and a figure that would be
 * wider than the room shrinks to fit, never below the plot's text size. The roll's progress comes from {@link ChargeMotion}; nothing here keeps time.
 */
final class ChargeFigureView extends View {
    private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final float mainPx;
    private final float unitPx;
    private final float minPx;
    private final float gap;
    private String[] parts = {"-", ""};
    private String was = "";
    private float progress = 1;
    private boolean up = true;
    private float scale = 1;

    /** {@code mainSp} and {@code unitSp}: the figure's size and its unit's. */
    ChargeFigureView(Context context, int mainSp, int unitSp) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        mainPx = mainSp * density;
        unitPx = unitSp * density;
        minPx = Theme.CHARGE_PLOT_TEXT_SP * density;
        gap = Theme.SPACE_XS_DP * density;
        main.setTypeface(Typeface.DEFAULT_BOLD);
        main.setTextAlign(Paint.Align.LEFT);
        unit.setTypeface(Typeface.DEFAULT);
        unit.setTextAlign(Paint.Align.LEFT);
    }

    /** New parts (figure, unit, figure, unit ...), no roll, in {@code colour}. */
    void set(String[] newParts, int colour) {
        parts = newParts;
        was = "";
        progress = 1;
        main.setColor(colour);
        unit.setColor(colour);
        requestLayout();
        invalidate();
    }

    /** The first figure rolls from {@code old} to its text, {@code done} of the way (0 to 1), upward when it grew. */
    void roll(String old, float done, boolean rollsUp) {
        was = old;
        progress = done;
        up = rollsUp;
        invalidate();
    }

    /** The colour of the figure and its unit, for a dimmed tile. */
    void colour(int colour) {
        main.setColor(colour);
        unit.setColor(colour);
        invalidate();
    }

    private float width(float k) {
        main.setTextSize(mainPx * k);
        unit.setTextSize(unitPx * k);
        float w = 0;
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 0) {
                w += main.measureText(parts[i]);
            } else if (!parts[i].isEmpty()) {
                w += gap * k + unit.measureText(parts[i]);
            }
        }
        return w;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int room = View.MeasureSpec.getSize(widthSpec);
        boolean bounded = room > 0;
        float natural = width(1);
        scale = bounded && natural > room ? Math.max(minPx / mainPx, room / natural) : 1;
        float w = width(scale);
        main.setTextSize(mainPx * scale);
        int h = Math.round(main.descent() - main.ascent());
        setMeasuredDimension(Math.round(w) + 1, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        width(scale);
        float top = 0;
        float bottom = getHeight();
        float base = -main.ascent();
        float x = 0;
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 1) {
                if (!parts[i].isEmpty()) {
                    x += gap * scale;
                    c.drawText(parts[i], x, base, unit);
                    x += unit.measureText(parts[i]);
                }
                continue;
            }
            String now = parts[i];
            boolean[] moved = i == 0 && progress < 1 ? ChargeMotion.changed(was, now) : new boolean[now.length()];
            for (int k = 0; k < now.length(); k++) {
                String ch = now.substring(k, k + 1);
                float w = main.measureText(ch);
                if (!moved[k]) {
                    c.drawText(ch, x, base, main);
                } else {
                    int old = was.length() - now.length() + k;
                    String gone = old < 0 ? " " : was.substring(old, old + 1);
                    float dir = up ? 1 : -1;
                    float e = progress;
                    c.save();
                    c.clipRect(x, top, x + w + 1, bottom);
                    c.drawText(ch, x, base + dir * (1 - e) * bottom, main);
                    c.drawText(gone, x, base - dir * e * bottom, main);
                    c.restore();
                }
                x += w;
            }
        }
    }
}
