package com.zkerhub.link.app;

/**
 * The maths and the state of one touch on a {@link Slider} (DECISIONS S83): a tap or a drag anywhere on the track gives the
 * value under the finger, snapped to the setting's step and held between its ends. {@link #entries()} counts the touches that
 * changed the value, which is the number of Undo entries: one for each such touch, however far it moves, and none for a touch
 * that changes nothing. A swipe across the track belongs to the page. Holds no view.
 */
final class SliderGesture {
    static final int IDLE = 0;
    static final int PENDING = 1;
    static final int DRAG = 2;
    static final int SCROLL = 3;

    /** The touch actions {@link #touch} understands; {@link #map} turns the system's onto these. */
    static final int DOWN = 0;
    static final int MOVE = 1;
    static final int UP = 2;
    static final int CANCEL = 3;
    static final int IGNORE = 4;

    /** The values of android.view.MotionEvent's ACTION_ constants, fixed by the platform and checked against it in the tests. */
    static final int ACTION_DOWN = 0;
    static final int ACTION_UP = 1;
    static final int ACTION_MOVE = 2;
    static final int ACTION_CANCEL = 3;

    /** What a touch does outside the gesture: the Undo snapshot, the value, the page's scroll, the end of a changing touch. */
    interface Host {
        /** The touch is about to make its first change: keep the Undo snapshot. Once per touch. */
        void begin();

        /** The value under the finger changed. */
        void set(long value);

        /** A drag is decided: the page must not take the touch. */
        void block();

        /** A touch that changed the value is over (lifted or cancelled). */
        void lift();
    }

    private long min;
    private long max;
    private final long step;
    private float left;
    private float right = 1;
    private long value;
    private int phase;
    private float downX;
    private float downY;
    private boolean opened;
    private int entries;

    SliderGesture(long min, long max, long step) {
        this.min = min;
        this.max = max;
        this.step = step;
        this.value = min;
    }

    /** The values' ends, for a gesture that lives as long as its slider while the item's range moves; ignored while a finger is down. */
    void range(long least, long most) {
        if (!dragging()) {
            min = least;
            max = Math.max(least, most);
        }
    }

    /** The track's ends in view pixels. */
    void setSpan(float left, float right) {
        this.left = left;
        this.right = right;
    }

    void set(long v) {
        value = snap(v, min, max, step);
    }

    long value() {
        return value;
    }

    int entries() {
        return entries;
    }

    /**
     * What a system touch event means to the gesture. {@code action} is the masked action and {@code pointerIndex} the index of the
     * finger it is about. Only the first finger counts: a second finger's down and up, and any action not listed, are IGNORE.
     */
    static int map(int action, int pointerIndex) {
        if (action == ACTION_MOVE) {
            return MOVE;
        }
        if (action == ACTION_CANCEL) {
            return CANCEL;
        }
        if (pointerIndex != 0) {
            return IGNORE;
        }
        if (action == ACTION_DOWN) {
            return DOWN;
        }
        if (action == ACTION_UP) {
            return UP;
        }
        return IGNORE;
    }

    /** A finger is down on the track and the page has not taken the touch. */
    boolean dragging() {
        return phase == PENDING || phase == DRAG;
    }

    /** A finger lands. Nothing is decided yet: the next moves tell a tap, a drag along the track and a swipe across it apart. */
    void press(float x, float y) {
        phase = PENDING;
        downX = x;
        downY = y;
        opened = false;
    }

    /**
     * The finger moves to (x, y); {@code slop} is the system touch slop. Past the slop across the track the touch is a SCROLL
     * (the page takes it); past the slop along the track it is a DRAG. A touch that was decided stays so until it ends.
     */
    int track(float x, float y, float slop) {
        if (phase == PENDING) {
            float dx = Math.abs(x - downX);
            float dy = Math.abs(y - downY);
            if (dy > slop && dy > dx) {
                phase = SCROLL;
            } else if (dx > slop) {
                phase = DRAG;
            }
        }
        return phase;
    }

    int phase() {
        return phase;
    }

    float downX() {
        return downX;
    }

    /**
     * Takes the value under x. True when it changed, and the first change of a touch opens its one Undo entry. A touch the page
     * took (SCROLL) or that has ended changes nothing.
     */
    boolean reach(float x) {
        if (phase != PENDING && phase != DRAG) {
            return false;
        }
        long next = valueAt(x, left, right, min, max, step);
        if (next == value) {
            return false;
        }
        value = next;
        if (!opened) {
            opened = true;
            entries++;
        }
        return true;
    }

    /** The touch is over (finger up, or the page took it). */
    void end() {
        phase = IDLE;
    }

    /**
     * One touch event, the whole of what the view does with it. {@code action} is DOWN, MOVE, UP, CANCEL or IGNORE (a second
     * finger); {@code x} and {@code y} are the first finger's. A lift is a tap only when no move was decided: it
     * takes the value under the press, not under the lift. A cancel (the page took the touch) changes nothing.
     */
    void touch(int action, float x, float y, float slop, Host host) {
        if (action == DOWN) {
            press(x, y);
        } else if (action == MOVE) {
            int before = phase;
            if (track(x, y, slop) == DRAG) {
                if (before != DRAG) {
                    host.block();
                }
                take(x, host);
            }
        } else if (action == UP) {
            if (phase == PENDING) {
                take(downX, host);
            }
            finish(host);
        } else if (action == CANCEL) {
            finish(host);
        }
    }

    /** Takes the value under x and tells the host: the Undo snapshot just before the touch's first change, then the value. */
    private void take(float x, Host host) {
        int before = entries;
        boolean changed = reach(x);
        if (entries != before) {
            host.begin();
        }
        if (changed) {
            host.set(value);
        }
    }

    /** Ends the touch once: a second UP or CANCEL finds it over and does nothing. */
    private void finish(Host host) {
        if (phase == IDLE) {
            return;
        }
        boolean changedSomething = opened;
        end();
        opened = false;
        if (changedSomething) {
            host.lift();
        }
    }

    /** The value under x on a track from {@code left} to {@code right}: on the step grid, never past either end. */
    static long valueAt(float x, float left, float right, long min, long max, long step) {
        float width = right - left;
        if (width <= 0) {
            return min;
        }
        float fraction = Math.max(0f, Math.min(1f, (x - left) / width));
        long steps = Math.round(fraction * (max - min) / (double) step);
        return snap(min + steps * step, min, max, step);
    }

    /** The nearest value on the grid that starts at {@code min}, held between the ends. */
    static long snap(long v, long min, long max, long step) {
        long held = Math.max(min, Math.min(max, v));
        long steps = Math.round((held - min) / (double) step);
        return Math.max(min, Math.min(max, min + steps * step));
    }

    /** One step of the minus (-1) or plus (+1) button. */
    static long nudge(long v, int direction, long min, long max, long step) {
        return snap(v + direction * step, min, max, step);
    }

    /** Where the thumb is, from 0 at {@code min} to 1 at {@code max}. */
    static float fraction(long v, long min, long max) {
        return max <= min ? 0f : Math.max(0f, Math.min(1f, (v - min) / (float) (max - min)));
    }
}
