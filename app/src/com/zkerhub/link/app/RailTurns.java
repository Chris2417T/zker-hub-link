package com.zkerhub.link.app;

/**
 * Everything that decides when the rail's toggle circles the main sign (DECISIONS S145, S145a), with no View so that a plain JVM test
 * can drive it: the two styles' {@link RailTurn}s, what the owner decided from the place, and the list's stored state. A style that
 * is not showing, or a rail that is a tab, takes a new direction at once. A style that is showing closes its list first, turns, and
 * then the list opens again if it is stored open (O5); the stored state itself is never changed by this. It needs frames while a
 * turn is on its way or waits for the list to close.
 */
final class RailTurns {
    final RailTurn up;
    final RailTurn row;
    private final RailMotion motion;
    private final Anim.Slide style;
    private int wantUp = RailLayout.DOWN;
    private int wantRow = RailLayout.RIGHT;
    private int sideUp = 1;
    private int sideRow = 1;
    private boolean wantOpen;
    private boolean hidden;
    /** A finger is dragging the rail: the list stays shut for it, whatever is stored (S179). */
    private boolean held;

    /** @param motion the list's open and close, which this closes and opens round a turn; @param style the style's motion, 0 upright to 1 flat row */
    RailTurns(Anim.Clock clock, RailMotion motion, Anim.Slide style) {
        up = new RailTurn(clock, RailLayout.DOWN, RailLayout.UP);
        row = new RailTurn(clock, RailLayout.RIGHT, RailLayout.LEFT);
        this.motion = motion;
        this.style = style;
    }

    /**
     * The way the list opens in each style, decided from the place when the rail has settled, and the side of the sign the toggle
     * circles on if that changes it (S145a).
     */
    void decide(int upDir, int rowDir, int upSide, int rowSide) {
        wantUp = upDir;
        wantRow = rowDir;
        sideUp = upSide;
        sideRow = rowSide;
        advance();
    }

    /** The same with no motion: a rail first put up, back from its tab or turned upright at once (S145a O1, O3). */
    void snap(int upDir, int rowDir) {
        wantUp = upDir;
        wantRow = rowDir;
        up.snap(upDir);
        row.snap(rowDir);
        advance();
    }

    /** A turn on its way ends where it was going, for a long-press that starts a drag (S145a O9). */
    void finish() {
        up.finish();
        row.finish();
        advance();
    }

    /** The rail goes to its tab or comes back: nothing moves while it is a tab, so a turn ends where it was going. */
    void hide(boolean on) {
        hidden = on;
        if (on) {
            up.finish();
            row.finish();
        }
        advance();
    }

    /** A drag starts or ends: the list snaps shut for the drag (X1a) and, with the stored state still open, opens again after it, on the side the toggle settled on (S179). */
    void hold(boolean on) {
        held = on;
        if (on) {
            motion.shut();
        }
        advance();
    }

    /** The list's stored state. */
    void open(boolean open) {
        wantOpen = open;
        advance();
    }

    /** The state a drive starts in, with no motion. */
    void start(boolean open) {
        wantOpen = open;
        motion.start(open);
    }

    /** A tap on the toggle: the stored state turns round and the new one is returned. */
    boolean toggle() {
        wantOpen = !wantOpen;
        advance();
        return wantOpen;
    }

    /** True while the toggle is on its way round the sign, or waits for the list to close first. */
    boolean turning() {
        return !hidden && (up.active() || row.active() || up.dir() != wantUp || row.dir() != wantRow);
    }

    /** True when a frame is needed for the list or a turn. */
    boolean moving() {
        return motion.moving() || turning();
    }

    private void advance() {
        // The crossfade is the style's time, not its value, which is still the old end in the millisecond it is set (S178)
        boolean fading = style.active();
        float s = style.progress();
        step(up, wantUp, sideUp, fading ? Show.CROSSFADE : s == 0 ? Show.ALONE : Show.GONE);
        step(row, wantRow, sideRow, fading ? Show.CROSSFADE : s == 1 ? Show.ALONE : Show.GONE);
        motion.expand(wantOpen && !turning() && !held);
    }

    /** How a style shows: alone (it may turn), in the style crossfade (it waits for the end of it, O7) or not at all (it snaps). */
    private enum Show {
        ALONE, CROSSFADE, GONE
    }

    private void step(RailTurn turn, int want, int side, Show show) {
        if (turn.dir() == want || show == Show.CROSSFADE && !hidden) {
            return;
        }
        if (hidden || show == Show.GONE) {
            turn.snap(want);
        } else if (turn.active() || motion.progress() <= 0) {
            turn.set(want, side);
        }
    }
}
