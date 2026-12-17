package com.zkerhub.link.app;

/**
 * The nudge of the floating power bar and its mini bar (power-float-controls C2): the rail's own fitted nudge ({@link RailMotion#nudge}, the
 * Theme scale over RAIL_NUDGE_MS, once per hold), drawn only, so the window and the stored place never move for it. Its frame loop is
 * Anim.Frames and ends with the nudge, so there are no frames after it.
 */
final class PowerNudge {
    private final RailMotion motion = new RailMotion(new Anim.Clock() {
        @Override
        public long now() {
            return Anim.now();
        }
    });
    private final Anim.Frames frames;
    private final Runnable redraw;

    PowerNudge(Runnable redraw) {
        this.redraw = redraw;
        frames = new Anim.Frames(new Runnable() {
            @Override
            public void run() {
                frame();
            }
        });
    }

    /** A hold is ready to drag: one nudge, from now. */
    void start() {
        motion.nudge();
        frames.start();
    }

    /** The grown share of a bar {@code bar} pixels thick in a window {@code win} pixels thick, now. */
    float scale(int bar, int win, float density) {
        return motion.nudgeScale(PowerControls.nudgePeak(bar, win, density));
    }

    /** The grown share of the full-size meter {@code barW} by {@code barH} in a window {@code winW} by {@code winH}, now (power-float-controls C3). */
    float scaleMeter(int barW, int barH, int winW, int winH, float density) {
        return motion.nudgeScale(PowerControls.meterPeak(barW, barH, winW, winH, density));
    }

    private void frame() {
        redraw.run();
        if (!motion.nudging()) {
            frames.stop();
        }
    }

    /** The window is going away: no more frames. */
    void stop() {
        frames.stop();
    }
}
