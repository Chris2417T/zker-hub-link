package com.zkerhub.link.app;

/**
 * How much of the sign shows in one place (the centre screen or the HUD) while nothing needs the driver's eye (DECISIONS SF1, SF3, NL1,
 * NL3). Two options fade it, one hides it, each off by default: "not over" dims it once the speed has been at or under the limit for a
 * while, "same limit" dims it once one number has shown for a while, "hide when no limit" takes it away after the limit has been lost
 * for {@link Theme#SIGN_NO_LIMIT_MS}. Pure: the clock comes in with every {@link #step}, and one object is made for each place and each
 * drive, so a new drive starts at full with both timers at 0 (O20).
 *
 * <p>The sign always comes back with a short fade in of {@link Theme.Timing#SIGN_FADE_IN} (HF3), which starts in the very same refresh as an
 * engine state, a warning or caution level above 0, or the speed going over the limit (SF3 P1 as amended by HF3). The warning itself, its edge, red
 * border, blink and chime, never reads this level, so it is never weaker or later. A speed camera alert on the HUD brings the sign there to full and
 * keeps it so until the alert ends (HF2). It falls in {@link Theme.Timing#FADE}. The fade is never under {@link Theme#SIGN_FADE_FLOOR}
 * percent of the whole sign (item Opacity times the fade, P2); hiding is not held to that.
 */
final class SignRest {
    /** One place's options. All off is {@link #OFF}. */
    static final class Config {
        static final Config OFF = new Config(false, false, Theme.SIGN_NOT_OVER_FADE_DEFAULT, Theme.SIGN_NOT_OVER_S_DEFAULT, false,
                Theme.SIGN_SAME_FADE_DEFAULT, Theme.SIGN_SAME_S_DEFAULT);

        final boolean hideNoLimit;
        final boolean fadeNot;
        /** The share of the sign left, in percent, and the wait, in seconds. */
        final int notPct;
        final int notSec;
        final boolean fadeSame;
        final int samePct;
        final int sameSec;

        Config(boolean hideNoLimit, boolean fadeNot, int notPct, int notSec, boolean fadeSame, int samePct, int sameSec) {
            this.hideNoLimit = hideNoLimit;
            this.fadeNot = fadeNot;
            this.notPct = notPct;
            this.notSec = notSec;
            this.fadeSame = fadeSame;
            this.samePct = samePct;
            this.sameSec = sameSec;
        }

        boolean any() {
            return hideNoLimit || fadeNot || fadeSame;
        }
    }

    /** What the service knows of one place: its options and opacity, whether the sign is drawn there, and whether something holds it full. */
    static final class Place {
        static final Place NONE = new Place(Config.OFF, true, false, Theme.ITEM_OPACITY_DEFAULT);

        final Config config;
        final boolean visible;
        final boolean hold;
        /** A camera alert tried from Settings shows in this place (HF2); a real one is the drive's own to know. */
        final boolean alert;
        final int opacity;

        Place(Config config, boolean visible, boolean hold, int opacity) {
            this(config, visible, hold, false, opacity);
        }

        Place(Config config, boolean visible, boolean hold, boolean alert, int opacity) {
            this.alert = alert;
            this.config = config;
            this.visible = visible;
            this.hold = hold;
            this.opacity = opacity;
        }
    }

    /** What one refresh tells the rest. {@code force}, {@code over} and the limit are the drive's; the rest are this place's. */
    static final class Input {
        Config config = Config.OFF;
        /** The sign is drawn in this place (not hidden for P, the screen switch off, Hide everything off...); the clocks run on while it is not. */
        boolean visible = true;
        /** The limit is known (fresh), and its text. */
        boolean limitKnown;
        String number = "";
        /** A speed the engine would use is known, and it is over the limit (rounded, fresh limit and speed; no warning switch is read). */
        boolean speedKnown;
        boolean over;
        /** The engine is not OFF, or a warning or caution level is above 0. */
        boolean force;
        /** A finger, a drag, the list, the tab or a page that adjusts the sign holds it full and shown (P5, O11, O16). */
        boolean hold;
        /** A speed camera alert shows beside the sign in this place: the fade is off until it ends; a sign hidden for no limit stays hidden (HF2). */
        boolean alert;
        boolean mismatch;
        /** The place's item Opacity in percent, for the floor. */
        int opacity = Theme.ITEM_OPACITY_DEFAULT;
    }

    /** A level that goes in a straight line from where it is to a target over a span. */
    private static final class Ramp {
        private float from = 1;
        private float to = 1;
        private long start;
        private long span;

        float at(long now) {
            if (span <= 0 || now - start >= span) {
                return to;
            }
            return from + (to - from) * Math.max(0, now - start) / span;
        }

        void go(float target, Theme.Timing time, long now) {
            if (target == to) {
                return;
            }
            from = at(now);
            to = target;
            start = now;
            span = time.ms;
        }
    }

    private final Ramp fade = new Ramp();
    private final Ramp show = new Ramp();
    private Config config = Config.OFF;
    private int opacity = Theme.ITEM_OPACITY_DEFAULT;
    private boolean visible;
    private boolean wasForce;
    private boolean wasHold;
    private boolean wasMismatch;
    private boolean letGo;
    /** When each wait started, and whether it runs: not over, the same number, and no limit. */
    private long notFrom;
    private long sameFrom;
    private long gapFrom;
    private boolean notOn;
    private boolean sameOn;
    private boolean gapOn;
    private String number;
    private long last;
    private boolean moving;

    /** Works out this refresh's level; call it once per refresh with the clock at that moment. */
    void step(long now, Input in) {
        last = now;
        config = in.config;
        opacity = in.opacity;
        boolean before = visible;
        visible = in.visible;
        if (in.force || in.over) {
            // A warning, a caution or the speed over the limit: the sign starts back to full in this very refresh, and the clocks start when it ends (SF3 P1, HF3)
            notOn = false;
            sameOn = false;
            gapOn = false;
            letGo = false;
            fade.go(1, Theme.Timing.SIGN_FADE_IN, now);
            show.go(1, Theme.Timing.SIGN_FADE_IN, now);
            number = in.limitKnown ? in.number : number;
            wasForce = true;
            wasHold = in.hold;
            wasMismatch = in.mismatch;
            moving = visible && (fade.at(now) != fade.to || show.at(now) != show.to);
            return;
        }
        boolean wake = wasForce || (wasHold && !in.hold) || (in.mismatch && !wasMismatch) || (visible && !before) || in.alert;
        wasForce = false;
        wasHold = in.hold;
        wasMismatch = in.mismatch;
        if (in.hold) {
            // Held: full and shown; the 3 s and both waits start again when it lets go (O16)
            letGo = false;
            gapOn = false;
            number = in.limitKnown ? in.number : number;
            fade.go(1, Theme.Timing.SIGN_FADE_IN, now);
            show.go(1, Theme.Timing.SIGN_FADE_IN, now);
            notFrom = now;
            notOn = true;
            sameFrom = now;
            sameOn = true;
            moving = visible && (fade.at(now) != fade.to || show.at(now) != show.to);
            return;
        }
        if (in.limitKnown) {
            // A limit back after the sign went, or a new number, wakes it; the same number after a short gap does not (F24)
            wake = wake || letGo || number == null || !number.equals(in.number);
            number = in.number;
            gapOn = false;
            letGo = false;
        } else {
            if (!gapOn) {
                gapOn = true;
                gapFrom = now;
            }
            if (!letGo && now - gapFrom >= Theme.SIGN_NO_LIMIT_MS) {
                letGo = true;
                number = null;
            }
        }
        if (wake) {
            notOn = false;
            sameOn = false;
        }
        // N counts only while a speed is known; S counts the same number shown, a short gap included
        if (!in.speedKnown) {
            notOn = false;
        } else if (!notOn) {
            notOn = true;
            notFrom = now;
        }
        if (!sameOn) {
            sameOn = true;
            sameFrom = now;
        }
        float target = 1;
        // Fade options also dim a dash ("no limit") after the configured wait when hideNoLimit is off
        if (config.fadeNot && notOn && now - notFrom >= config.notSec * Theme.MS_PER_S) {
            target = Math.min(target, config.notPct / (float) Theme.PERCENT);
        }
        if (config.fadeSame && sameOn && now - sameFrom >= config.sameSec * Theme.MS_PER_S) {
            target = Math.min(target, config.samePct / (float) Theme.PERCENT);
        }
        retarget(fade, target, now);
        retarget(show, config.hideNoLimit && letGo ? 0 : 1, now);
        moving = visible && (fade.at(now) != fade.to || show.at(now) != show.to);
    }

    private static void retarget(Ramp r, float target, long now) {
        r.go(target, target < r.to ? Theme.Timing.FADE : Theme.Timing.SIGN_FADE_IN, now);
    }

    /** The share of the sign drawn by the fade, 0 to 1: never under the floor of the whole sign (P2). */
    float fade() {
        float f = fade.at(last);
        return FadeSample.floored(f, opacity);
    }

    /** What the sign is multiplied by: the fade and the hide's own ramp. */
    float level() {
        return fade() * show.at(last);
    }

    /** True once the hide has run its course: the place draws no sign. */
    boolean hidden() {
        return show.at(last) <= 0;
    }

    /** True while a ramp is moving where the sign can be seen, so the drive needs frames; waiting for a timer needs none. */
    boolean active() {
        return moving;
    }
}
