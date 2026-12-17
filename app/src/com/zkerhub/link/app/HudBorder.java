package com.zkerhub.link.app;

/**
 * When Display > HUD shows the visible-area border on the HUD (DECISIONS HF1, in place of S117 and S117b). Pure Java. The border is not there
 * when the page opens; it comes with the first change of the visible area, so the line can be seen to move, and goes in the same call as the page
 * is left. Nothing is stored and nothing lingers, so a border can never be carried into another page or a later drive. The Layout page keeps its
 * own lines up by itself ({@link HudWindow#hold}).
 */
final class HudBorder {
    private boolean open;
    private boolean lines;

    /** The HUD page is on screen. */
    void open() {
        open = true;
    }

    /** The page was left, or Settings closed: the border goes at once. */
    void stop() {
        open = false;
        lines = false;
    }

    /** The visible area changed. True when that brings the border up. */
    boolean changed() {
        if (!open || lines) {
            return false;
        }
        lines = true;
        return true;
    }

    boolean wanted() {
        return lines;
    }
}
