package com.zkerhub.link.app;

/** The display-frame loop of the sprint meter's glide: runs only while the needle moves and asks the overlay to draw on each frame. Main thread only. */
final class SprintGlideFrames {
    private final Anim.Frames loop;

    SprintGlideFrames(final SprintOverlay overlay) {
        loop = new Anim.Frames(new Runnable() {
            @Override
            public void run() {
                overlay.frame();
            }
        });
    }

    void start() {
        loop.start();
    }

    void stop() {
        loop.stop();
    }
}
