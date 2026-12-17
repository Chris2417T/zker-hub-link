package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

/**
 * The controls of the map page (map redesign U9, Q7): 44 dp to look at, 48 dp to touch. A control is a button at least
 * {@link Theme#MAP_TARGET_DP} high and wide whose drawn shape is inset by the pad of {@link MapLayout#pad()} on each side, so the
 * target is the shape and an invisible pad. The page's other buttons stay at 56 dp ({@link Ui#button}).
 */
final class MapUi {
    private MapUi() {
    }

    /** The shape of a control {@code visualDp} high for a fill colour: the edged button shape, inset so the rest of the target is an invisible pad. */
    static Drawable shape(Context c, int fill, int visualDp) {
        LayerDrawable layers = new LayerDrawable(new Drawable[] {Ui.edged(c, fill)});
        int pad = Ui.dp(c, MapLayout.pad(visualDp));
        layers.setLayerInset(0, pad, pad, pad, pad);
        return layers;
    }

    /** A button {@code minWidthDp} wide at least and {@code visualDp} high to look at, text at the map page's size, darkening on a press as {@link Ui#button} does. */
    static TextView button(final Context c, String s, boolean filled, int minWidthDp, final int visualDp, final Runnable action) {
        final TextView b = new TextView(c);
        b.setText(s);
        b.setTextSize(Theme.MAP_BUTTON_SP);
        b.setGravity(Theme.GRAVITY_CENTER);
        b.setMinHeight(Ui.dp(c, Theme.MAP_TARGET_DP));
        b.setMinWidth(Ui.dp(c, minWidthDp));
        b.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        b.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        int side = Ui.dp(c, Theme.TARGET_GAP_DP);
        b.setPadding(side, 0, side, 0);
        b.setTag(filled ? Theme.accent : Theme.raised);
        b.setTextColor(filled ? Theme.onAccent : Theme.pageInk);
        b.setBackground(shape(c, filled ? Theme.accent : Theme.raised, visualDp));
        final int pressed = filled ? Theme.pageMuted : Theme.line;
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    b.setBackground(shape(c, pressed, visualDp));
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    b.setBackground(shape(c, (Integer) b.getTag(), visualDp));
                }
                return false;
            }
        });
        if (action != null) {
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    action.run();
                }
            });
        }
        return b;
    }

    /** A cell of the zoom pill: {@link Theme#MAP_TARGET_DP} square at least, no shape of its own, a shade while pressed. */
    static TextView cell(final Context c, String s, final Runnable action) {
        final TextView b = new TextView(c);
        b.setText(s);
        b.setTextSize(Theme.MAP_BUTTON_SP);
        b.setGravity(Theme.GRAVITY_CENTER);
        b.setMinHeight(Ui.dp(c, Theme.MAP_TARGET_DP));
        b.setMinWidth(Ui.dp(c, Theme.MAP_TARGET_DP));
        b.setPadding(0, 0, 0, 0);
        b.setTextColor(Theme.pageInk);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    b.setBackground(Ui.box(c, Theme.line));
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    b.setBackground(null);
                }
                return false;
            }
        });
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return b;
    }

    /** Large tap-friendly cell for zoom (+ / -) in the map pill: {@link Theme#MAP_PILL_W_DP} x {@link Theme#MAP_PILL_H_DP} dp. */
    static TextView zoomCell(final Context c, String symbol, final Runnable action) {
        TextView b = cell(c, symbol, action);
        b.setTextSize(Theme.MAP_PILL_SYMBOL_SP);
        b.setMinWidth(Ui.dp(c, Theme.MAP_PILL_W_DP));
        b.setMinHeight(Ui.dp(c, Theme.MAP_PILL_H_DP));
        return b;
    }

    /** Large tap-friendly GPS navigation-arrow cell for "My location" in the map pill. */
    static View gpsCell(final Context c, final Runnable action) {
        final int wPx = Ui.dp(c, Theme.MAP_PILL_W_DP);
        final int hPx = Ui.dp(c, Theme.MAP_PILL_H_DP);
        final float sizePx = Ui.dp(c, Theme.MAP_PILL_ICON_DP);
        return new View(c) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                setMeasuredDimension(wPx, hPx);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                float half = sizePx / 2f;
                float left = cx - half;
                float top = cy - half;
                path.reset();
                float[] pts = Theme.MAP_GPS_ARROW_PTS;
                path.moveTo(left + sizePx * pts[0], top + sizePx * pts[1]);
                path.lineTo(left + sizePx * pts[2], top + sizePx * pts[3]);
                path.lineTo(left + sizePx * pts[4], top + sizePx * pts[5]);
                path.lineTo(left + sizePx * pts[6], top + sizePx * pts[7]);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Theme.pageInk);
                canvas.drawPath(path, paint);
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    setBackground(Ui.box(c, Theme.line));
                    return true;
                }
                if (a == MotionEvent.ACTION_UP) {
                    setBackground(null);
                    action.run();
                    return true;
                }
                if (a == MotionEvent.ACTION_CANCEL) {
                    setBackground(null);
                    return true;
                }
                return true;
            }
        };
    }

    /** The button of the option that is chosen now: accent fill; the others raised. */
    static void mark(Context c, TextView b, boolean on, int visualDp) {
        b.setTag(on ? Theme.accent : Theme.raised);
        b.setBackground(shape(c, on ? Theme.accent : Theme.raised, visualDp));
        b.setTextColor(on ? Theme.onAccent : Theme.pageInk);
    }
}
