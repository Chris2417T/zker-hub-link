package com.zkerhub.link.app;

/**
 * The HUD / Screen switch of a position pad, without a view (7 Dec list e): which of two {@link PositionPad.Source}s the pad moves now. The choice is not
 * stored: a page opens on its own side. {@code screen} null means the item has no screen side (Turn signals): the switch is dimmed, a tap does nothing, and
 * {@link #line} says why. A switch writes nothing and adds no Undo entry: the pad ends any hold before it asks for it.
 */
final class PadSides {
    private final PositionPad.Source hud;
    private final PositionPad.Source screen;
    private final String noScreen;
    private boolean onHud;

    PadSides(PositionPad.Source hud, PositionPad.Source screen, boolean startOnHud, String noScreen) {
        this.hud = hud;
        this.screen = screen;
        this.noScreen = noScreen;
        this.onHud = startOnHud || screen == null;
    }

    boolean onHud() {
        return onHud;
    }

    /** What the pad moves now. */
    PositionPad.Source source() {
        return onHud ? hud : screen;
    }

    /** What the switch says: the side the pad moves now. */
    String label() {
        return onHud ? "HUD" : "Screen";
    }

    /** Whether the switch is dimmed: the item has no other side. */
    boolean dimmed() {
        return screen == null;
    }

    /** The line under a dimmed switch, empty otherwise. */
    String line() {
        return screen == null ? noScreen : "";
    }

    /** A tap: the other side. False, and nothing changes, when there is none. */
    boolean flip() {
        if (screen == null) {
            return false;
        }
        onHud = !onHud;
        return true;
    }
}
