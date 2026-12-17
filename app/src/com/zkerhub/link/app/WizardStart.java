package com.zkerhub.link.app;

/**
 * The order in which the Guided setup page is started (F4, G7): the screen stops listening to stored changes, the page is made (its
 * constructor writes a setting), and only then the screen listens again. A change heard while the page does not exist yet would reach
 * a screen with no page to refresh. The host does each step; a test runs the sequence against a fake one.
 */
final class WizardStart {
    private WizardStart() {
    }

    interface Host {
        void unlisten();

        void make();

        void listen();
    }

    /** Runs the start; {@code listening} is whether the screen is listening now (it is not before its first resume). */
    static void run(Host host, boolean listening) {
        if (listening) {
            host.unlisten();
        }
        host.make();
        if (listening) {
            host.listen();
        }
    }
}
