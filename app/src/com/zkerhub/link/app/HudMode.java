package com.zkerhub.link.app;

/**
 * The three HUD modes the sign has its own place for (DECISIONS S131): the car's normal HUD, its Dynamic mode, which moves the gear
 * and other items, and Navigation, where the direction or minimap pushes items left. The car's Dynamic switch is read (S129f);
 * Navigation is never chosen automatically (S131), only on the Layout page.
 */
enum HudMode {
    STANDARD("Standard", SettingsCodec.HUD_PX_STANDARD_X, SettingsCodec.HUD_PX_STANDARD_Y),
    DYNAMIC("Dynamic", SettingsCodec.HUD_PX_DYNAMIC_X, SettingsCodec.HUD_PX_DYNAMIC_Y),
    NAVIGATION("Navigation", SettingsCodec.HUD_PX_NAVIGATION_X, SettingsCodec.HUD_PX_NAVIGATION_Y);

    final String label;
    /** The two stored keys of this mode's sign place: the drawn box's left and top, in HUD pixels. */
    final String[] keys;

    HudMode(String label, String keyX, String keyY) {
        this.label = label;
        this.keys = new String[] {keyX, keyY};
    }
}
