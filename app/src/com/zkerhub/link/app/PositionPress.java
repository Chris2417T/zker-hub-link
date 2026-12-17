package com.zkerhub.link.app;

/**
 * Who has the position control's touch (fine-position F7): idle, one of the four arrows, or one of the two sliders. A finger claims an arrow or a slider at
 * its touch down, and only while the control is idle; every other down is ignored until the owner's up or cancel releases it. The claim is made at the
 * down, never at the first change of a value, so a finger resting on a slider still keeps an arrow out. Pure: the views ask it, it holds no view.
 */
final class PositionPress {
    static final int IDLE = -1;
    /** The sliders' ids; the arrows' are their index, 0 to 3. */
    static final int FLAT = 4;
    static final int UPRIGHT = 5;

    /** What an event means to the owner (F8): nothing, the owner's down, its move, its lift, or the touch cancelled. */
    static final int NONE = 0;
    static final int DOWN = 1;
    static final int MOVE = 2;
    static final int UP = 3;
    static final int CANCEL = 4;
    /** The values of MotionEvent's ACTION_ constants, fixed by the platform and checked against it in the tests. */
    static final int ACTION_DOWN = 0;
    static final int ACTION_UP = 1;
    static final int ACTION_MOVE = 2;
    static final int ACTION_CANCEL = 3;
    static final int ACTION_POINTER_UP = 6;

    private int owner = IDLE;
    private int pointer;

    /** Takes the touch for {@code id}, for the finger {@code pointerId}, when nobody has it. */
    boolean claim(int id, int pointerId) {
        if (owner != IDLE) {
            return false;
        }
        owner = id;
        pointer = pointerId;
        return true;
    }

    /** The finger that owns the touch. */
    int pointer() {
        return pointer;
    }

    /**
     * What an event about {@code pointerId} (the finger the action is about) means to the owner: only the owner's finger counts. Its ACTION_UP or
     * ACTION_POINTER_UP lifts, a cancel cancels, a move is the owner's to read at its own pointer index, and every other finger's down, move-as-lift or up is
     * nothing, wherever Android routes it.
     */
    int mean(int action, int pointerId) {
        if (action == ACTION_DOWN) {
            return DOWN;
        }
        if (owner == IDLE) {
            return NONE;
        }
        if (action == ACTION_MOVE) {
            return MOVE;
        }
        if (action == ACTION_CANCEL) {
            return CANCEL;
        }
        if ((action == ACTION_UP || action == ACTION_POINTER_UP) && pointerId == pointer) {
            return UP;
        }
        return NONE;
    }

    boolean owns(int id) {
        return owner == id;
    }

    boolean idle() {
        return owner == IDLE;
    }

    /** The owner's finger is up or the touch was cancelled; another id's release changes nothing. */
    void release(int id) {
        if (owner == id) {
            owner = IDLE;
        }
    }

    /** The page is leaving: nobody has the touch. */
    void reset() {
        owner = IDLE;
    }
}
