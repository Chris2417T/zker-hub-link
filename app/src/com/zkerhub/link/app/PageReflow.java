package com.zkerhub.link.app;

/**
 * What a Settings page does when its window changes size (F4a attack 2, G12): the rows of the second column go back to the first, the
 * columns take the geometry of the new window, and the split is decided again once the page has been laid out at its new size; the menu brings the open page clear of its fades. The same
 * four steps on every change, whatever the old and the new sizes are; the screen does each step, a test runs the sequence on a fake one.
 */
final class PageReflow {
    private PageReflow() {
    }

    interface Host {
        void rowsToFirst();

        void shape();

        void splitAfterLayout();

        void menuInView();
    }

    /** The window's size in dp is not the one the page was last laid out at (a day or night flip, a locale change, an unchanged size: no). */
    static boolean resized(int lastW, int lastH, int w, int h) {
        return lastW != w || lastH != h;
    }

    /** Runs the reflow only when the size really changed (F5h); true when it ran. */
    static boolean runIfResized(Host host, int lastW, int lastH, int w, int h) {
        if (!resized(lastW, lastH, w, h)) {
            return false;
        }
        run(host);
        return true;
    }

    static void run(Host host) {
        host.rowsToFirst();
        host.shape();
        host.splitAfterLayout();
        host.menuInView();
    }
}
