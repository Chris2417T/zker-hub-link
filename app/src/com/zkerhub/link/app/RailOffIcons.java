package com.zkerhub.link.app;

/**
 * The small icons by the rail's sign for the HUD, the chime and the visual warning (DECISIONS S149, S161, S161a, S161c), with no View
 * so that a plain JVM test can drive it. An icon shows while its warning is switched off (a slash drawn across it) or snoozed (three
 * sleeping Z's rise by it); a warning that is both off and snoozed shows the slash only. Each icon has one run through {@link Anim.Slide}:
 * the fade first, then the mark, and the other way round when it goes, so a mark never shows before the icon is opaque and a change
 * half-way goes back from where it is. The same value again changes nothing, so a repeated order never restarts a motion. A change
 * while the rail is not on show takes its end at once (S149a O4).
 */
final class RailOffIcons {
    static final int HUD = 0;
    static final int CHIME = 1;
    static final int VISUAL = 2;
    static final int COUNT = 3;

    private final Anim.Slide[] shown = new Anim.Slide[COUNT];
    private final Anim.Slide[] slashed = new Anim.Slide[COUNT];
    private final Anim.Slide[] asleep = new Anim.Slide[COUNT];
    private final boolean[] off = new boolean[COUNT];
    private final boolean[] sleep = new boolean[COUNT];
    private boolean hidden;

    RailOffIcons(Anim.Clock clock) {
        for (int i = 0; i < COUNT; i++) {
            shown[i] = new Anim.Slide(clock, Theme.Timing.RAIL_ICON);
            slashed[i] = new Anim.Slide(clock, Theme.Timing.RAIL_ICON_MARK);
            asleep[i] = new Anim.Slide(clock, Theme.Timing.RAIL_ICON_MARK);
        }
    }

    /** A warning is off or not, and a snooze holds it back or not; a snoozed warning that is off shows its slash. */
    void set(int icon, boolean isOff, boolean snoozed) {
        off[icon] = isOff;
        sleep[icon] = snoozed && !isOff;
        Anim.Slide[] all = {shown[icon], slashed[icon], asleep[icon]};
        boolean[] want = {isOff || sleep[icon], isOff, sleep[icon]};
        for (int i = 0; i < all.length; i++) {
            if (hidden) {
                all[i].snap(want[i]);
            } else {
                all[i].set(want[i]);
            }
        }
    }

    /** The state a drive starts in, or a rail that was not on show comes back in: at once, with no motion (S149a O4, O10). */
    void snapAll() {
        for (int i = 0; i < COUNT; i++) {
            shown[i].snap(off[i] || sleep[i]);
            slashed[i].snap(off[i]);
            asleep[i].snap(sleep[i]);
        }
    }

    /** The rail is a tab or covered by Hide everything: nothing moves, and what comes back is settled. */
    void hide(boolean on) {
        if (hidden != on) {
            hidden = on;
            snapAll();
        }
    }

    /** True when the icon is on its way or settled in. */
    boolean visible(int icon) {
        return fade(icon) > 0;
    }

    /** A bit for each icon that is asked for or has not yet faded out: the rail keeps its room for them from the frame they start until they are gone (S176b R4). */
    int showing() {
        int mask = 0;
        for (int i = 0; i < COUNT; i++) {
            if (shown[i].target() || shown[i].progress() > 0) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /** The icon's opacity, 0 to 1: it takes the first share of the run. */
    float fade(int icon) {
        return unit(shown[icon].progress() / Theme.RAIL_ICON_FADE_SHARE);
    }

    private float phase(int icon) {
        return unit((shown[icon].progress() - Theme.RAIL_ICON_FADE_SHARE) / (1 - Theme.RAIL_ICON_FADE_SHARE));
    }

    /** How much of the slash is drawn, 0 to 1: never before the icon is opaque. */
    float slash(int icon) {
        return Math.min(slashed[icon].progress(), phase(icon));
    }

    /** How far the sleeping Z's have risen, 0 to 1: the first, then the second, then the third. */
    float zzz(int icon) {
        return Math.min(asleep[icon].progress(), phase(icon));
    }

    /** True while any icon is moving: the drive keeps frames running (a hidden rail has snapped them all, so none). */
    boolean active() {
        for (int i = 0; i < COUNT; i++) {
            if (shown[i].active() || slashed[i].active() || asleep[i].active()) {
                return true;
            }
        }
        return false;
    }

    private static float unit(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
