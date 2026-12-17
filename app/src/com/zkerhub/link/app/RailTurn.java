package com.zkerhub.link.app;

/**
 * Which way one style's list opens and the toggle's half circle round the main sign when that changes (DECISIONS S145, S145a), with
 * no View so that a plain JVM test can drive it. {@code after} is the way the list opens from a toggle after the sign (down, or
 * right in a row), {@code before} the other. The motion runs through {@link Anim.Slide} over its own timing: 0 is the toggle after
 * the sign, 1 before it. A turn the other way mid-motion goes back from where it is, on the side it began on, and the same
 * direction again changes nothing. It needs frames only while it is moving.
 */
final class RailTurn {
    private final Anim.Slide slide;
    private final int after;
    private final int before;
    private int side = 1;

    RailTurn(Anim.Clock clock, int after, int before) {
        slide = new Anim.Slide(clock, Theme.Timing.RAIL_TURN);
        this.after = after;
        this.before = before;
    }

    /** The direction the list opens now, or will when the motion ends. */
    int dir() {
        return slide.target() ? before : after;
    }

    /** The direction to lay the head out for: the settled one, and while the toggle circles the sign the one after it, which holds the sign where it is. */
    int layoutDir() {
        return active() ? after : dir();
    }

    /** To {@code dir} at once, with no motion. */
    void snap(int dir) {
        slide.snap(dir == before);
    }

    /**
     * To {@code dir} on a half circle on {@code side} (+1 right or below, -1 left or above); 0 for no room, which snaps. The same
     * direction again does nothing, and a motion already on its way keeps its side. Returns true when a motion starts or turns back.
     */
    boolean set(int dir, int side) {
        if (dir == dir()) {
            return false;
        }
        if (side == 0) {
            snap(dir);
            return false;
        }
        if (!active()) {
            this.side = side;
        }
        slide.set(dir == before);
        return true;
    }

    /** How far round the sign the toggle is, 0 after it to 1 before it. */
    float u() {
        return slide.progress();
    }

    /** The side the half circle is on. */
    int side() {
        return side;
    }

    /** True while the toggle is on its way: the drive keeps frames running. */
    boolean active() {
        return slide.active();
    }

    /** Puts a motion on its way at its end at once. */
    void finish() {
        slide.snap(slide.target());
    }
}
