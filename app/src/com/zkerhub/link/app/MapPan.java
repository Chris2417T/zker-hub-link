package com.zkerhub.link.app;

/**
 * The one move of the map that brings a picked road clear of the sheet (map redesign M4 C2): a straight move of {@code dx}, {@code dy}
 * pixels over {@link Theme#MAP_PAN_MS}, eased at both ends, read from a clock. A new move starts from where the view is, so a
 * second pick never jumps. The view asks it for the pixels moved since its last frame and stops its frame loop when it is done, so
 * a view at rest runs no loop. Pure Java.
 */
final class MapPan {
    private final Anim.Clock clock;
    private float dx;
    private float dy;
    private long start;
    private float doneShare;
    private boolean running;

    MapPan(Anim.Clock clock) {
        this.clock = clock;
    }

    /** Starts a move; one of zero length is no move. */
    void start(float moveX, float moveY) {
        running = moveX != 0 || moveY != 0;
        dx = moveX;
        dy = moveY;
        start = clock.now();
        doneShare = 0;
    }

    boolean running() {
        return running;
    }

    /** Writes the pixels to move now, since the last call, into {@code out} (x, y); a finished move writes zeros. */
    void step(float[] out) {
        out[0] = 0;
        out[1] = 0;
        if (!running) {
            return;
        }
        double t = (clock.now() - start) / (double) Theme.MAP_PAN_MS;
        if (t >= 1) {
            t = 1;
            running = false;
        }
        float share = (float) (t * t * (1 + 2 * (1 - t)));
        out[0] = dx * (share - doneShare);
        out[1] = dy * (share - doneShare);
        doneShare = share;
    }

    /** Stops the move where it is (a finger went down). */
    void cancel() {
        running = false;
    }
}
