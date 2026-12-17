package com.zkerhub.link.app;

/**
 * The chart's vertical line and the finger (CP42). With no line, a touch shows it and it follows the finger; lifting keeps it. With the line showing, a touch
 * changes nothing at first: a move past the touch slop carries the line with the finger, and lifting without such a move hides it. A cancelled touch hides
 * nothing. Pure; the view asks {@link #visible} and {@link #x} after each event.
 */
final class ChargeTouch {
    private final float slop;
    private boolean visible;
    private float x;
    private boolean down;
    private boolean followed;
    private float downX;

    ChargeTouch(float slop) {
        this.slop = slop;
    }

    boolean visible() {
        return visible;
    }

    /** The line's x in pixels from the plot's left; meaningful while {@link #visible}. */
    float x() {
        return x;
    }

    void down(float at) {
        down = true;
        downX = at;
        followed = !visible;
        if (!visible) {
            visible = true;
            x = at;
        }
    }

    void move(float at) {
        if (!down) {
            return;
        }
        if (!followed && Math.abs(at - downX) > slop) {
            followed = true;
        }
        if (followed) {
            x = at;
        }
    }

    /** Lifting: true when this hid the line. */
    boolean up() {
        boolean hide = down && !followed;
        down = false;
        if (hide) {
            visible = false;
        }
        return hide;
    }

    void cancel() {
        down = false;
    }
}
