package com.zkerhub.link.app;

/**
 * What the "Adjust on the HUD Layout" button hands to the Layout page (fine-position F12): the item to choose and the mode to show, kept until the page is built and
 * taken once. Pure Java, nothing is stored.
 */
final class LayoutPick {
    private static int item = -1;
    private static HudMode mode;

    private LayoutPick() {
    }

    /** The page that opens next chooses this item in this mode. */
    static void want(int chosen, HudMode shown) {
        item = chosen;
        mode = shown;
    }

    /** The item wanted, or -1 when none; it is taken, so a later build chooses nothing. */
    static int takeItem() {
        int taken = item;
        item = -1;
        return taken;
    }

    /** The mode wanted, or null; taken with the item. */
    static HudMode takeMode() {
        HudMode taken = mode;
        mode = null;
        return taken;
    }
}
