package com.zkerhub.link.app;

/**
 * Whether a Settings page that adjusts the sign holds it full and shown in a place (DECISIONS sign-fade SF3 P5, SF4): the Position cards, the
 * Layout page and the previews. Settings sets it from the open page, and clears it when it is covered or left; the drive reads it with every refresh,
 * so a faded or hidden sign is there to be moved and comes back to its timers when the page lets go. One flag a place, for the whole process.
 */
final class SignHold {
    private static volatile boolean screen;
    private static volatile boolean hud;

    private SignHold() {
    }

    /** True for a page that adjusts or previews the sign on the centre screen: the look pages and Layout. */
    static boolean screenPage(int page) {
        return SettingsPages.isLook(page) || page == SettingsPages.LAYOUT;
    }

    /** True for a page that adjusts or previews the sign on the HUD: the look pages, the HUD page and Layout. */
    static boolean hudPage(int page) {
        return SettingsPages.isLook(page) || page == SettingsPages.SPEED_HUD || page == SettingsPages.LAYOUT;
    }

    static void set(boolean onScreen, boolean onHud) {
        screen = onScreen;
        hud = onHud;
    }

    static void clear() {
        set(false, false);
    }

    static boolean screen() {
        return screen;
    }

    static boolean hud() {
        return hud;
    }
}
