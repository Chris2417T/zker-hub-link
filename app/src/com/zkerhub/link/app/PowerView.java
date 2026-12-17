package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

/**
 * The centre-screen power bar's view (power-bar D3, D4): the bar drawn in the middle of its window, which is the bar's box grown to the touch
 * floor. A long-press then a drag moves it, like the rail, and the bar nudges once when the hold is ready (power-float-controls C2); a short
 * tap is the host's (the button strip), and a press that wanders off before the long-press is no drag and no tap.
 * The window is the view's size, so a touch outside it goes to the app below. A solid, thin or smooth segmented bar and the analog meter glide to each new reading on display
 * frames while its window is up (the meter also while its peak falls); a stepped segmented bar, a view that is not up and a stopped one show the value at once and ask for no frame
 * (power-bar D6a, D8a, D10).
 */
final class PowerView extends View {
    /** What the view asks its owner to do. */
    interface Host {
        void dragStart();

        /** A short tap: no long-press, and the finger stayed under the slop. */
        void tap();

        void dragMove(float rawX, float rawY, float startRawX, float startRawY);

        /** The finger lifted ({@code cancelled} false) or the touch was taken away (true). */
        void dragEnd(boolean cancelled);
    }

    private final Host host;
    private final float density;
    private final PowerBarDraw draw = new PowerBarDraw();
    /** The room round the look's own box inside this window (power-bar D26b 1): where the glow of Stand out on the map has room; 0 on every side when the effect is off. */
    private int padLeft;
    private int padTop;
    private int padRight;
    private int padBottom;
    private final PowerGlide glide = PowerBarDraw.glide(new Runnable() {
        @Override
        public void run() {
            frame();
        }
    });
    private PowerBar.Look look;
    /** True while the window is up and the bar glides or is a meter: the only time a frame loop may run. */
    private boolean up;
    /** True while the view draws the full-size meter: the meter look, and not minimized to the thin bar (C3, C4). */
    private boolean meter;
    private final PowerNudge nudge = new PowerNudge(new Runnable() {
        @Override
        public void run() {
            invalidate();
        }
    });
    private boolean dragging;
    private boolean slipped;
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private int barW;
    private int barH;
    private final Runnable hold = new Runnable() {
        @Override
        public void run() {
            if (!slipped && !dragging) {
                dragging = true;
                downX = lastX;
                downY = lastY;
                host.dragStart();
                nudge.start();
            }
        }
    };

    PowerView(Context context, Host host) {
        super(context);
        this.host = host;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    /**
     * Takes the look, the bar's own size in the window and the newest two shares; draws again only when something changed. {@code up} is whether
     * the window is up: a view that is not up shows the value at once.
     */
    void set(PowerBar.Look next, int w, int h, double accel, double regen, boolean up) {
        glide.show(next.show);
        look = next;
        barW = w;
        barH = h;
        meter = next.meterShown();
        this.up = up && PowerBar.glides(meter, next.style, next.fill, next.vertical() ? w : h);
        glide.oneSide(meter);
        glide.peakOn(meter && next.peak);
        glide.riseOn(PowerBar.riseWanted(meter, next));
        if (this.up) {
            glide.to(accel, regen);
        } else {
            glide.snap(accel, regen);
        }
        draw.meter(meter, Theme.night, glide.peak());
        draw.rise(glide.rise());
        draw.stand(next.stand, density, next.glowPct, next.outlineMode);
        draw.place(next.visCentre, next.opCentre, next.screenLook);
        if (draw.set(next, next.vertical(), w, h, glide.accel(), glide.regen())) {
            invalidate();
        }
    }

    /** Says how much of this window is room for the glow round the look's own box, on each side (power-bar D26b 1); draws again when it changed. */
    void room(int left, int top, int right, int bottom) {
        if (left != padLeft || top != padTop || right != padRight || bottom != padBottom) {
            padLeft = left;
            padTop = top;
            padRight = right;
            padBottom = bottom;
            invalidate();
        }
    }

    /** One display frame of the glide; a view that is no longer up asks for no more. */
    private void frame() {
        if (!up || look == null) {
            glide.stop();
            return;
        }
        glide.frame();
        draw.meter(meter, Theme.night, glide.peak());
        draw.rise(glide.rise());
        if (draw.set(look, look.vertical(), barW, barH, glide.accel(), glide.regen())) {
            invalidate();
        }
    }

    /** The feed or the window ended: 0 at once, no frame loop, and the next value is taken as it is. */
    void stop() {
        up = false;
        glide.stop();
    }

    @Override
    protected void onDraw(Canvas c) {
        // The look's own box is the window less the room kept for the glow (power-bar D26b 1); the glow is the bar's own drawing and nudges with it
        int boxW = getWidth() - padLeft - padRight;
        int boxH = getHeight() - padTop - padBottom;
        float x = padLeft + (boxW - barW) / 2f;
        float y = padTop + (boxH - barH) / 2f;
        // The nudge grows the bar's thickness (not its length) about its centre as far as its window has room: drawn only (C2)
        // The full-size meter grows whole, by the same rule for its short side, in the room its window has for the drag (C3)
        float sx = meter ? nudge.scaleMeter(barW, barH, boxW, boxH, density) : barW < barH ? nudge.scale(barW, boxW, density) : 1f;
        float sy = meter ? sx : barW < barH ? 1f : nudge.scale(barH, boxH, density);
        paint(c, draw, x, y, sx, sy, x + barW / 2f, y + barH / 2f);
    }

    /** The one draw of the look: between a save and its restore, scaled about the pivot (move there, scale, move back), and nothing else on the canvas (C3). */
    static void paint(Canvas c, PowerBarDraw draw, float x, float y, float sx, float sy, float pivotX, float pivotY) {
        c.save();
        c.translate(pivotX, pivotY);
        c.scale(sx, sy);
        c.translate(-pivotX, -pivotY);
        draw.draw(c, x, y);
        c.restore();
    }

    /** A press that rests for the hold time is a drag; a lift under the slop before it is a tap; a press that slips first is neither. */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float rawX = e.getRawX();
        float rawY = e.getRawY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = rawX;
                downY = rawY;
                lastX = rawX;
                lastY = rawY;
                slipped = false;
                dragging = false;
                Anim.after(Theme.Timing.DRAG_HOLD, hold);
                return true;
            case MotionEvent.ACTION_MOVE:
                lastX = rawX;
                lastY = rawY;
                if (dragging) {
                    host.dragMove(rawX, rawY, downX, downY);
                } else if (!slipped && RailDrag.slipped(rawX - downX, rawY - downY, density)) {
                    slipped = true;
                    Anim.cancel(hold);
                }
                return true;
            case MotionEvent.ACTION_UP:
                end(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                end(true);
                return true;
            default:
                return true;
        }
    }

    private void end(boolean cancelled) {
        Anim.cancel(hold);
        boolean was = dragging;
        boolean tap = !was && !slipped && !cancelled;
        dragging = false;
        slipped = false;
        if (was) {
            host.dragEnd(cancelled);
        } else if (tap) {
            host.tap();
        }
    }

    /** Drops a drag or a pending long-press, for a window that is going away. */
    void release() {
        up = false;
        glide.stop();
        nudge.stop();
        Anim.cancel(hold);
        dragging = false;
        slipped = false;
    }
}
