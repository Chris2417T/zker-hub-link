package com.zkerhub.link.app;

/**
 * Runs the one move of {@link MapPan} on the map view: a frame loop that exists only while the move does (frameLoops is 0 again when
 * it ends or is cancelled), pans the viewport by what {@link MapPan#step} says and asks for a redraw.
 */
final class MapMotion {
    private final MapViewport viewport;
    private final Runnable redraw;
    private final float[] step = new float[2];
    private final MapPan pan = new MapPan(new Anim.Clock() {
        @Override
        public long now() {
            return Anim.now();
        }
    });
    private final Anim.Frames frames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            frame();
        }
    });

    MapMotion(MapViewport viewport, Runnable redraw) {
        this.viewport = viewport;
        this.redraw = redraw;
    }

    /** Moves the view by {@code dx}, {@code dy} pixels over the Theme time; a zero move starts nothing and stops one in progress. */
    void start(float dx, float dy) {
        pan.start(dx, dy);
        if (pan.running()) {
            frames.start();
        } else {
            frames.stop();
        }
    }

    /** A finger went down, or the screen is leaving: the move stops where it is. */
    void cancel() {
        pan.cancel();
        frames.stop();
    }

    boolean running() {
        return pan.running();
    }

    private void frame() {
        pan.step(step);
        viewport.pan(step[0], step[1]);
        redraw.run();
        if (!pan.running()) {
            frames.stop();
        }
    }
}
