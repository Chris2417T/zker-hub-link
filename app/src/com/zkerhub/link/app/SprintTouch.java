package com.zkerhub.link.app;

import android.view.MotionEvent;

/**
 * The panel view's touch events as the overlay hears them, apart from the view so a test can send them (SP22.4): one tracked finger, the first. Its own pointer-up under a
 * second finger ends the gesture with no action; a second finger's events change nothing. Pure Java.
 */
final class SprintTouch {
    static final int DOWN = 0;
    static final int MOVE = 1;
    static final int UP = 2;
    static final int CANCEL = 3;
    static final int POINTER_UP = 4;
    /** No finger tracked. */
    private static final int NONE = -1;

    private final SprintOverlay overlay;
    private int pointer = NONE;

    SprintTouch(SprintOverlay overlay) {
        this.overlay = overlay;
    }

    /** The tracked finger's id, or -1. */
    int pointer() {
        return pointer;
    }

    /**
     * One Android motion event by its masked action: {@code actionId} is the finger the action is about, {@code firstId} the first finger's id (a down is always the first),
     * and the point is the tracked finger's raw screen position and its position in the view (SP26.1). The view passes its events here whole, so a test sends the real action codes (SP22.4, S15).
     */
    void motion(int action, int actionId, int firstId, float rawX, float rawY, float viewX, float viewY) {
        if (action == MotionEvent.ACTION_DOWN) {
            event(DOWN, firstId, rawX, rawY, viewX, viewY);
        } else if (action == MotionEvent.ACTION_MOVE) {
            event(MOVE, pointer, rawX, rawY, viewX, viewY);
        } else if (action == MotionEvent.ACTION_UP) {
            event(UP, pointer, rawX, rawY, viewX, viewY);
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            event(POINTER_UP, actionId, rawX, rawY, viewX, viewY);
        } else if (action == MotionEvent.ACTION_CANCEL) {
            event(CANCEL, pointer, rawX, rawY, viewX, viewY);
        }
    }

    /** One event: {@code id} is the finger it is about; the point is its raw screen position and its position in the view. */
    void event(int kind, int id, float rawX, float rawY, float viewX, float viewY) {
        if (kind == DOWN) {
            pointer = id;
            overlay.touchDown(id, rawX, rawY, viewX, viewY);
        } else if (kind == MOVE) {
            overlay.touchMove(pointer, rawX, rawY);
        } else if (kind == UP) {
            overlay.touchUp(pointer, rawX, rawY, viewX, viewY);
            pointer = NONE;
        } else if (kind == POINTER_UP) {
            if (id == pointer) {
                overlay.touchLost(pointer);
                pointer = NONE;
            }
        } else {
            overlay.touchCancel();
            pointer = NONE;
        }
    }
}
