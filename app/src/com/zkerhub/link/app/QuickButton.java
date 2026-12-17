package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

/**
 * The floating quick button (DECISIONS S14, S67; quick-hub Q4, Q13): the rail's own Quick tile, the sliders icon and the word Quick, or a crossed eye
 * while everything is hidden, as wide and as high as a rail button. It is drawn by {@link RailButtons}, the code the rail draws its buttons with, at the
 * rail's size step, so shape, colours, rail opacity and day and night are the rail's (QH13). A tap opens the panel; a move past the touch slop
 * is a drag at once, with no long-press (S67), so it never clashes with the rail's long-press. The owner places the window and stores the place.
 */
final class QuickButton extends View {
    /** What the button asks its owner to do. */
    interface Host {
        /** The finger went down on the button. */
        void press();

        void tap();

        void dragStart();

        void dragMove(float rawX, float rawY, float startRawX, float startRawY);

        /** The finger lifted ({@code cancelled} false) or the touch was taken away (true). */
        void dragEnd(float rawX, boolean cancelled);
    }

    private final Host host;
    private final float density;
    private final RailButtons buttons = new RailButtons();
    private final float[] tile = new float[4];
    private int railSize = Theme.RAIL_SIZE_DEFAULT;
    private boolean hidden;
    private boolean dragging;
    private float downX;
    private float downY;

    QuickButton(Context context, Host host) {
        super(context);
        this.host = host;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    private float dp(float v) {
        return v * density;
    }

    /** The face: whether everything is hidden (the crossed eye). Draws again only when it changed. */
    void setFace(boolean nextHidden) {
        if (nextHidden != hidden) {
            hidden = nextHidden;
            invalidate();
        }
    }

    /** The rail's size step: the button is as big as the rail's step makes it, never under the touch minimum. A new step lays it out again. */
    void setStep(int step) {
        if (step != railSize) {
            railSize = step;
            requestLayout();
            invalidate();
        }
    }

    /** The press feedback (S78): the button drawn at this fraction of its size, about its centre. */
    void setPress(float scale) {
        setScaleX(scale);
        setScaleY(scale);
    }

    /** Colours again, after day or night changed. */
    void restyle() {
        invalidate();
    }

    int sizePx() {
        return (int) dp(Theme.quickButtonDp(railSize));
    }

    /** Circular floating quick button: height matches width (same diameter as the speed limit sign). */
    int heightPx() {
        return sizePx();
    }

    /** How far the window's top sits below the square the place maths works in: the tile's centre stays where the square's was (Q13a). */
    int offsetPx() {
        return (sizePx() - heightPx()) / 2;
    }

    private float scale() {
        return Theme.RAIL_SCALES[Math.max(0, Math.min(Theme.RAIL_SCALES.length - 1, railSize))];
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(sizePx(), heightPx());
    }

    @Override
    protected void onDraw(Canvas c) {
        buttons.quickCircle(c, getWidth(), density, scale(), hidden);
    }

    /** A move past the slop is a drag; a release without one is a tap. */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float rawX = e.getRawX();
        float rawY = e.getRawY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                host.press();
                downX = rawX;
                downY = rawY;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    host.dragMove(rawX, rawY, downX, downY);
                } else if (RailDrag.slipped(rawX - downX, rawY - downY, density)) {
                    dragging = true;
                    host.dragStart();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging = false;
                    host.dragEnd(rawX, false);
                } else {
                    host.tap();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    host.dragEnd(rawX, true);
                }
                return true;
            default:
                return true;
        }
    }

    /** Drops a drag under the finger, for a window that is going away. */
    void release() {
        dragging = false;
    }
}
