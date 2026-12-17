package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/**
 * The rail list's one drawing of a button, a text row and the list's own box (quick-hub Q4, QH13, QH14): {@link RailView} draws its HUD, Chime, Visual,
 * Settings and Quick buttons with it, and the floating quick button and the quick panel's rows draw with the very same routines, so they read as the
 * rail's own menu opened sideways and cannot drift from it. Everything is in pixels at the screen's density and the rail's size step; every colour
 * is the Theme's of the moment, so the rail's opacity and day and night follow.
 */
final class RailButtons {
    /** What a quick-panel row looks like: a list row, a tab (the chosen one filled), or a centred label such as a stepper's sign. */
    static final int ROW = 0;
    static final int TAB = 1;
    static final int CENTRE = 2;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Icons glyphs = new Icons();

    /** A list button's or row's height: the rail list's own, at this size step, never under the touch minimum. */
    static float rowHeight(float screenDensity, float scale) {
        return RailLayout.buttonHeight(screenDensity, scale);
    }

    /** The list's box: the rail's background (its opacity from the Rail background setting) with the list border, {@code line} pixels wide, drawn inside its edge. */
    void list(Canvas c, float left, float top, float right, float bottom, float radius, float line) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Theme.railBg);
        c.drawRoundRect(left, top, right, bottom, radius, radius, fill);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(line);
        fill.setColor(Theme.line);
        c.drawRoundRect(left + line / 2, top + line / 2, right - line / 2, bottom - line / 2, radius, radius, fill);
        fill.setStyle(Paint.Style.FILL);
    }

    /**
     * A list button: its icon (the slash across it while the thing is off) and a short word under it. {@code which} is a {@link RailLayout} button
     * index: HUD, Chime and Visual draw their off-able icon, Settings the gear, Quick the sliders; {@code crossed} draws the crossed eye for the
     * floating button while everything is hidden.
     */
    void tile(Canvas c, float[] box, int which, boolean off, float radius, float screenDensity, float scale, boolean crossed) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Theme.buttonBg);
        c.drawRoundRect(box[0], box[1], box[2], box[3], radius, radius, fill);
        float word = Math.max(Theme.BUTTON_TEXT_DP * screenDensity * scale, RailLayout.textFloor(screenDensity, scale));
        float[] at = RailLayout.buttonContent(box, screenDensity, scale, word);
        if (crossed) {
            glyphs.crossedEye(c, at[0], at[1], at[2], Theme.signRed);
        } else if (which == RailLayout.BTN_SETTINGS) {
            glyphs.gear(c, at[0], at[1], at[2], Theme.buttonInk);
        } else if (which == RailLayout.BTN_QUICK) {
            glyphs.sliders(c, at[0], at[1], at[2], Theme.accent);
        } else {
            glyphs.off(c, which, at[0], at[1], at[2], Theme.buttonInk, Theme.buttonBg, 1, off ? 1 : 0, 0);
        }
        float shown = fitted(RailLayout.WORDS[which], word, (box[2] - box[0]) * Theme.BUTTON_TEXT_SHARE, true, screenDensity, scale);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(crossed ? Theme.signRed : Theme.buttonInk);
        text.setTextSize(shown);
        c.drawText(RailLayout.WORDS[which], (box[0] + box[2]) / 2, at[3], text);
    }

    /** Circular floating quick button: same diameter as the speed limit sign, app Z-logo (or crossed eye when hidden), no text. */
    void quickCircle(Canvas c, float size, float screenDensity, float scale, boolean crossed) {
        float cx = size / 2;
        float cy = size / 2;
        float line = Theme.RAIL_LINE_DP * screenDensity * scale;
        float r = size / 2 - line / 2;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Theme.railBg);
        c.drawCircle(cx, cy, r, fill);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(line);
        fill.setColor(Theme.line);
        c.drawCircle(cx, cy, r, fill);
        fill.setStyle(Paint.Style.FILL);
        if (crossed) {
            float icon = size * Theme.QUICK_CIRCLE_ICON_SHARE;
            glyphs.crossedEye(c, cx - icon / 2, cy - icon / 2, icon, Theme.signRed);
        } else {
            float markH = size * Theme.QUICK_CIRCLE_LOGO_SHARE;
            float markW = markH * Theme.LOGO_MARK_W / Theme.LOGO_MARK_H;
            glyphs.bare(c, cx - markW / 2, cy - markH / 2, markH);
        }
    }

    /**
     * A text row of the quick panel in the list button's style: the same fill and corner radius, its label centred at the quick panel's text size (Q12). {@code on} marks a switch that is on
     * (accent text); a chosen tab is filled with the accent; {@code pressed} shows the touch at once; {@code alpha} dims a row that cannot act.
     */
    void row(Canvas c, float[] box, int kind, String label, boolean on, boolean chosen, boolean pressed, float alpha, float radius,
            float screenDensity, float scale) {
        boolean filled = kind == TAB && chosen;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(filled ? Theme.accent : pressed ? Theme.line : Theme.buttonBg);
        if (alpha < 1) {
            fill.setAlpha((int) (Theme.ALPHA_MAX * alpha));
        }
        c.drawRoundRect(box[0], box[1], box[2], box[3], radius, radius, fill);
        float pad = Theme.RAIL_PAD_DP * screenDensity;
        float size = Theme.QUICK_ROW_TEXT_DP * screenDensity * scale;
        boolean bold = filled || on || kind != ROW;
        float shown = fitted(label, size, box[2] - box[0] - 2 * pad, bold, screenDensity, scale);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(filled ? Theme.onAccent : on ? Theme.accent : Theme.buttonInk);
        if (alpha < 1) {
            text.setAlpha((int) (Theme.ALPHA_MAX * alpha));
        }
        text.setTextSize(shown);
        float base = (box[1] + box[3]) / 2 - (text.ascent() + text.descent()) / 2;
        c.drawText(label, (box[0] + box[2]) / 2, base, text);
    }

    /** The size a text is drawn at: its own, shrunk to fit {@code maxWidth}, never under the list's text floor. */
    private float fitted(String s, float size, float maxWidth, boolean bold, float screenDensity, float scale) {
        text.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        text.setStyle(Paint.Style.FILL);
        text.setTextSize(size);
        return Math.max(RailLayout.textFloor(screenDensity, scale), SignRenderer.fit(size, text.measureText(s), maxWidth));
    }
}
