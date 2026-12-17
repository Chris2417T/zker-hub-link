package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * The big Charging card's figures (home-cards HC16, HC26): up to three, side by side, each a value over a muted caption; the value's numbers are bold and its units smaller and regular on the same baseline. They share one value size, the
 * largest of CHARGE_CARD_FIGURE_SP down to CHARGE_CARD_FIGURE_MIN_SP at which they fit the view's width; when they do not fit even then, each line ends in an
 * ellipsis. {@link HomeCards} decides the size, the widths and the cuts; this view measures text for it and draws. Its height is that of the largest size, so
 * the card does not move when the values shrink.
 */
final class ChargeFigures extends View {
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final float scale;
    private String[][] figures = new String[0][];
    private int builtWidth = -1;
    private float[] at = new float[0];
    private String[] values = new String[0];
    private String[] captions = new String[0];
    private float valueSp = Theme.CHARGE_CARD_FIGURE_SP;
    private float valueBase;
    private float captionBase;

    ChargeFigures(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        scale = density * context.getResources().getConfiguration().fontScale;
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextSize(valueSp * scale);
        caption.setTextSize(Theme.CHARGE_CARD_CAPTION_SP * scale);
    }

    /** Sets the figures, each {value, caption}; true when they differ from what was shown. */
    boolean set(String[][] next) {
        if (java.util.Arrays.deepEquals(next, figures)) {
            return false;
        }
        figures = next;
        builtWidth = -1;
        requestLayout();
        invalidate();
        return true;
    }

    /** The widths of {@link HomeCards.Measure}: in dp, at a size in sp, bold or not. */
    private final HomeCards.Measure measure = new HomeCards.Measure() {
        @Override
        public float width(String text, float sp, boolean bold) {
            Paint p = bold ? value : caption;
            p.setTextSize(sp * scale);
            float w = p.measureText(text) / density;
            p.setTextSize((bold ? valueSp : Theme.CHARGE_CARD_CAPTION_SP) * scale);
            return w;
        }
    };

    /** A paint's line height in px at a size in sp, its size left as it was. */
    private float lineHeight(Paint p, float sp) {
        p.setTextSize(sp * scale);
        float h = p.descent() - p.ascent();
        p.setTextSize((p == value ? valueSp : Theme.CHARGE_CARD_CAPTION_SP) * scale);
        return h;
    }

    /** A paint's distance from the top of its line to the baseline in px at a size in sp, its size left as it was. */
    private float baseline(Paint p, float sp) {
        p.setTextSize(sp * scale);
        float b = -p.ascent();
        p.setTextSize((p == value ? valueSp : Theme.CHARGE_CARD_CAPTION_SP) * scale);
        return b;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float h = lineHeight(value, Theme.CHARGE_CARD_FIGURE_SP) + lineHeight(caption, Theme.CHARGE_CARD_CAPTION_SP);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(h));
    }

    /** The sizes, places and cut texts for this width. */
    private void plan(int width) {
        builtWidth = width;
        float room = width / density;
        float sp = HomeCards.figureSize(figures, measure, room);
        float[] wide = HomeCards.columnWidths(figures, measure, sp, room);
        valueSp = sp;
        value.setTextSize(sp * scale);
        valueBase = baseline(value, Theme.CHARGE_CARD_FIGURE_SP);
        captionBase = lineHeight(value, Theme.CHARGE_CARD_FIGURE_SP) + baseline(caption, Theme.CHARGE_CARD_CAPTION_SP);
        at = new float[figures.length];
        values = new String[figures.length];
        captions = new String[figures.length];
        float x = 0;
        for (int i = 0; i < figures.length; i++) {
            final float cell = wide[i];
            at[i] = x * density;
            x += cell + Theme.CHARGE_CARD_FIGURE_GAP_DP;
            values[i] = HomeCards.ellipsize(figures[i][0], new HomeCards.Fit() {
                @Override
                public float width(String text) {
                    return HomeCards.valueWidth(text, measure, valueSp);
                }
            }, cell);
            captions[i] = HomeCards.ellipsize(figures[i][1], new HomeCards.Fit() {
                @Override
                public float width(String text) {
                    return caption.measureText(text) / density;
                }
            }, cell);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() <= 0 || figures.length == 0) {
            return;
        }
        if (builtWidth != getWidth()) {
            plan(getWidth());
        }
        value.setColor(Theme.pageInk);
        caption.setColor(Theme.pageMuted);
        unit.setColor(Theme.pageInk);
        unit.setTextSize(HomeCards.unitSp(valueSp) * scale);
        for (int i = 0; i < figures.length; i++) {
            float x = at[i];
            for (String word : values[i].split(" ")) {
                Paint p = HomeCards.isUnit(word) ? unit : value;
                c.drawText(word, x, valueBase, p);
                x += p.measureText(word) + Theme.CHARGE_CARD_UNIT_GAP_DP * density;
            }
            c.drawText(captions[i], at[i], captionBase, caption);
        }
    }
}
