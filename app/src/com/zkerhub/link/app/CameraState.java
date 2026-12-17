package com.zkerhub.link.app;

/**
 * Immutable speed-camera alert snapshot shared by the centre-screen rail and the HUD (A6 P3/P4, Phase 2).
 * Carries all 7 approved visual looks (S126i, S126j), banner coordinates, distance progress and spoken phrase.
 * Pure Java data holder with {@link #sameLook} and {@link #sameHud} so the HUD never redraws unnecessarily.
 */
final class CameraState {
    static final CameraState NONE = new CameraState(false, 0, CameraFile.TYPE_FIXED, false, false, 0,
            Theme.CAM_TRIGGER_EXPRESSWAY_M, false, false, false, false, false, Theme.CAM_LOOK_ICON_DIST,
            Theme.CAM_BANNER_X_DEF, Theme.CAM_BANNER_Y_DEF, Theme.CAM_HUD_BANNER_X_DEF, Theme.CAM_HUD_BANNER_Y_DEF);

    final boolean active;
    final long id;
    /** {@link CameraFile#TYPE_FIXED}, {@link CameraFile#TYPE_MOBILE}, {@link CameraFile#TYPE_RED_LIGHT}, or {@link CameraFile#TYPE_USER}. */
    final int type;
    final boolean redLight;
    final boolean user;
    /** Rounded distance to the camera, in metres (step {@link Theme#CAM_DIST_STEP_M}). */
    final int shownM;
    /** Active trigger distance for this camera in metres (for Distance bar fill ratio). */
    final int triggerM;
    /** True when the rail-shown camera is muted: shown dimmed on the rail for one-tap Unmute (S126l/S126m). */
    final boolean muted;
    /** True when driving above limit + camera margin in this camera's zone. */
    final boolean over;
    /** True when visual warning emphasis (red highlight) is permitted (not muted, not snoozed, Visual on). */
    final boolean warnVisual;
    /** True when the HUD should draw the camera indicator. */
    final boolean hudShow;
    /** True when the HUD should also draw the rounded distance beside the icon. */
    final boolean hudDist;
    /** Selected camera look (0..6: Icon & distance, Icon only, Distance bar, Badge on sign, Camera ring, Banner, Edge glow). */
    final int look;
    /** Banner position on centre screen (0..100 %, S126j). */
    final int bannerX;
    final int bannerY;
    /** Banner position on HUD (0..100 %, S126j). */
    final int hudBannerX;
    final int hudBannerY;

    CameraState(boolean active, long id, int type, boolean redLight, boolean user, int shownM, int triggerM,
            boolean muted, boolean over, boolean warnVisual, boolean hudShow, boolean hudDist,
            int look, int bannerX, int bannerY, int hudBannerX, int hudBannerY) {
        this.active = active;
        this.id = id;
        this.type = type;
        this.redLight = redLight;
        this.user = user;
        this.shownM = shownM;
        this.triggerM = Math.max(1, triggerM);
        this.muted = muted;
        this.over = over;
        this.warnVisual = warnVisual;
        this.hudShow = hudShow;
        this.hudDist = hudDist;
        this.look = look;
        this.bannerX = bannerX;
        this.bannerY = bannerY;
        this.hudBannerX = hudBannerX;
        this.hudBannerY = hudBannerY;
    }

    /** True when this alert is drawn on the HUD, whatever its look. */
    boolean onHud() {
        return active && !muted && hudShow;
    }

    /** True when this camera badge would draw identically on screen and HUD. */
    boolean sameLook(CameraState other) {
        if (other == null) {
            return false;
        }
        if (!active && !other.active) {
            return true;
        }
        return active == other.active
                && id == other.id
                && type == other.type
                && redLight == other.redLight
                && user == other.user
                && shownM == other.shownM
                && triggerM == other.triggerM
                && muted == other.muted
                && over == other.over
                && warnVisual == other.warnVisual
                && hudShow == other.hudShow
                && hudDist == other.hudDist
                && look == other.look
                && bannerX == other.bannerX
                && bannerY == other.bannerY
                && hudBannerX == other.hudBannerX
                && hudBannerY == other.hudBannerY;
    }

    /** True when the HUD drawing of this camera state matches {@code other}. */
    boolean sameHud(CameraState other) {
        boolean a = active && !muted && hudShow;
        boolean b = other != null && other.active && !other.muted && other.hudShow;
        if (!a && !b) {
            return true;
        }
        if (a != b) {
            return false;
        }
        return type == other.type
                && redLight == other.redLight
                && user == other.user
                && over == other.over
                && warnVisual == other.warnVisual
                && hudDist == other.hudDist
                && look == other.look
                && hudBannerX == other.hudBannerX
                && hudBannerY == other.hudBannerY
                && triggerM == other.triggerM
                && (!hudDist && look != Theme.CAM_LOOK_DIST_BAR && look != Theme.CAM_LOOK_BANNER || shownM == other.shownM);
    }

    /** Human-readable distance label, e.g. {@code "240 m"}. */
    String distanceText() {
        return shownM + " m";
    }

    /** Approach progress from 0 (at trigger edge) to 1 (at camera), for the Distance bar and Banner looks. */
    float progress() {
        float frac = 1f - (float) shownM / (float) triggerM;
        return Math.max(0f, Math.min(1f, frac));
    }

    /** Short camera type label for Banner look. */
    String typeLabel() {
        if (redLight) {
            return "Red-light camera";
        }
        if (user) {
            return "My camera";
        }
        if (type == CameraFile.TYPE_MOBILE) {
            return "Mobile camera";
        }
        return "Speed camera";
    }

    /** Spoken alert phrase for Android TTS (S126c item 5): e.g. {@code "Speed camera, 240 metres"}. */
    String spokenPhrase() {
        String kind = redLight ? "Red light camera"
                : user ? "Saved camera"
                : type == CameraFile.TYPE_MOBILE ? "Mobile camera"
                : "Speed camera";
        return shownM > 0 ? kind + ", " + shownM + " metres" : kind + " ahead";
    }
}
