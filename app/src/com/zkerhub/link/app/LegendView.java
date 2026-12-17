package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * The legend card of the map page: a swatch and a word for each colour, wrapped into rows within the width it is given (it
 * sits bottom left, so it never reaches the sheet or the pill: {@link MapLayout#legendMaxWidth}). It is not a touch target. A card is
 * made again, not changed, when day or night changes; {@link #show} swaps the entries (Coverage, or the grey layer coming and going).
 */
final class LegendView extends View {
    private final float density;
    private final Paint swatch = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] widest = new float[1];
    private String[] labels = new String[0];
    private int[] colours = new int[0];
    private float maxWidthPx;
    private float rowPx;
    private float[] widths = new float[0];

    LegendView(Context context, float fontScale) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        text.setColor(Theme.pageInk);
        text.setTextSize(Theme.TEXT_SECONDARY_SP * density * fontScale);
        rowPx = text.descent() - text.ascent() + Theme.GAP_DP * density;
    }

    /** The words and colours to show now, one colour for each word. */
    void show(String[] words, int[] swatches) {
        labels = words;
        colours = swatches;
        widths = new float[words.length];
        for (int i = 0; i < words.length; i++) {
            widths[i] = itemWidth(words[i]);
        }
        requestLayout();
        invalidate();
    }

    /** The widest the card may be, in dp. */
    void setMaxWidthDp(float dp) {
        maxWidthPx = dp * density;
        requestLayout();
    }

    private float itemWidth(String word) {
        return Theme.MAP_SWATCH_DP * density + Theme.GAP_DP * density + text.measureText(word) + Theme.MAP_OVERLAY_GAP_DP * density;
    }

    private float pad() {
        return Theme.MAP_OVERLAY_GAP_DP * density;
    }

    /** The rows the entries fall into within {@code inner} px; the widest row's width is written to {@code widest[0]}. */
    private int wrap(float inner) {
        int r = 1;
        float at = 0;
        float most = 0;
        for (int i = 0; i < widths.length; i++) {
            if (at > 0 && at + widths[i] > inner) {
                r++;
                most = Math.max(most, at);
                at = 0;
            }
            at += widths[i];
        }
        widest[0] = Math.max(most, at);
        return r;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float limit = maxWidthPx > 0 ? Math.min(maxWidthPx, MeasureSpec.getSize(widthSpec)) : MeasureSpec.getSize(widthSpec);
        int rows = wrap(limit - 2 * pad() + Theme.MAP_OVERLAY_GAP_DP * density);
        float w = Math.min(limit, widest[0] + 2 * pad() - Theme.MAP_OVERLAY_GAP_DP * density);
        float h = rows * rowPx + 2 * pad() - Theme.GAP_DP * density;
        setMeasuredDimension((int) Math.ceil(w), (int) Math.ceil(h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float inner = getWidth() - 2 * pad() + Theme.MAP_OVERLAY_GAP_DP * density;
        float x = pad();
        float y = pad();
        float side = Theme.MAP_SWATCH_DP * density;
        float corner = Theme.MAP_SWATCH_RADIUS_DP * density;
        for (int i = 0; i < labels.length; i++) {
            if (x > pad() && x - pad() + widths[i] > inner) {
                x = pad();
                y += rowPx;
            }
            swatch.setColor(colours[i]);
            float top = y + (rowPx - Theme.GAP_DP * density - side) / 2;
            c.drawRoundRect(x, top, x + side, top + side, corner, corner, swatch);
            c.drawText(labels[i], x + side + Theme.GAP_DP * density, y - text.ascent(), text);
            x += widths[i];
        }
    }
}
