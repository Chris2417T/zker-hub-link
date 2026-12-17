package com.zkerhub.link.app;

/**
 * Whether the rail's list is open and how far (DECISIONS S93, S96), with no View so that a plain JVM test can drive it. The
 * target is the stored switch; the progress follows it through {@link Anim.Slide}. A rail that is hidden to its edge tab
 * moves nothing: it takes its state at once, and comes back in the state that is stored, with no motion (S93 case 8). It
 * needs frames only while it is moving and showing.
 */
final class RailMotion {
    private final Anim.Slide slide;
    private final Anim.Clock clock;
    private boolean hidden;
    /** When the nudge that tells a hold is ready began, by the clock; none yet. */
    private long nudgeStart = -Theme.Timing.RAIL_NUDGE.ms;
    /** Whether iOS-style jiggle mode is active (sign wiggles continuously and drags immediately without holding again). */
    private boolean jiggle;
    private boolean jigglePaused;
    private long jiggleStart;
    /** Auto-fade state for the chevron arrow and off-icons (no chime / no HUD): fades out when idle, fades in on touch. */
    private float chromeFrom = 1f;
    private float chromeTo = 1f;
    private long chromeStart;
    private long chromeSpan;
    /** Camera+ confirmation badge animation timestamp (negative when inactive). */
    private long camMarkStart = -Theme.CAM_MARK_EFFECT_MS;

    RailMotion(Anim.Clock clock) {
        this.clock = clock;
        slide = new Anim.Slide(clock);
    }

    /** The state is stored: the list is open or closed. The same state again is not an order, so a motion is never restarted. */
    void expand(boolean open) {
        if (hidden) {
            slide.snap(open);
        } else {
            slide.set(open);
        }
    }

    /** The state a drive starts in: at once, with no motion (S93 case 16). */
    void start(boolean open) {
        slide.snap(open);
    }

    /** A tap on the chevron: turns round from where the list is now, and returns the new target. */
    boolean toggle() {
        boolean next = !slide.target();
        expand(next);
        return next;
    }

    /** The rail goes to its edge tab, or comes back from it in its stored state, without a motion. */
    void hide(boolean on) {
        if (hidden != on) {
            hidden = on;
            if (on) {
                jiggle = false;
            }
            slide.snap(slide.target());
        }
    }

    /** A drag of the rail starts: the list is shut at once, with no slide, so the drag window never has to hold an open list (X1a). */
    void shut() {
        slide.snap(false);
    }

    /** A hold is ready to move the rail: the head nudges once (S183). It is a drawing only; the list and everything stored are not touched. */
    void nudge() {
        nudgeStart = clock.now();
    }

    /** How far the head is grown now: 1, up to {@link Theme#RAIL_NUDGE_SCALE} half way (ease out) and back to 1 (ease in) over {@link Theme.Timing#RAIL_NUDGE}. */
    float nudgeScale() {
        return nudgeScale(Theme.RAIL_NUDGE_SCALE);
    }

    /** The grown share the nudge reaches at this size: the token, or less where the grown ring and the shake of this look would leave the rail window (S183e, S183f). The glow may be clipped. */
    static float nudgePeak(RailLayout l, WarningLook look) {
        float d = SignRenderer.diameterOf(l.signBox[0]);
        float ring = d * Theme.SCALE_SIGN * Theme.RING_OUTER;
        float room = Math.min(Math.min(l.signCy[0], l.width / 2), l.windowHeightAt(0) - l.signCy[0]);
        // The shake is drawn inside the grown head, so it grows with it: the ring and the shake together must fit
        return Math.max(1, Math.min(Theme.RAIL_NUDGE_SCALE, room / (ring + SignRenderer.shakeAmp(look, d))));
    }

    /** As {@link #nudgeScale()}, with the peak given (see {@link #nudgePeak}). */
    float nudgeScale(float peak) {
        double t = (clock.now() - nudgeStart) / (double) Theme.Timing.RAIL_NUDGE.ms;
        if (t <= 0 || t >= 1) {
            return 1;
        }
        double out = t < 0.5 ? 1 - Math.pow(1 - 2 * t, Theme.EASE_POWER) : 1 - Math.pow(2 * t - 1, Theme.EASE_POWER);
        return 1 + (peak - 1) * (float) out;
    }

    /** True while the nudge or jiggle mode runs: the rail needs a frame. */
    boolean nudging() {
        long gone = clock.now() - nudgeStart;
        return (gone >= 0 && gone < Theme.Timing.RAIL_NUDGE.ms) || jiggling();
    }

    /** Enters iOS-style jiggle mode so the user can freely drag the sign without holding again. */
    void startJiggle() {
        if (!jiggle) {
            jiggle = true;
            jigglePaused = false;
            jiggleStart = clock.now();
        }
    }

    /** Temporarily pauses jiggle redraws while the finger is actively dragging so WindowManager stays 60 fps smooth. */
    void pauseJiggle(boolean paused) {
        jigglePaused = paused;
    }

    /** Exits iOS-style jiggle mode and settles the sign back in place. */
    void stopJiggle() {
        jiggle = false;
        jigglePaused = false;
    }

    /** True while jiggle mode is active: the rail keeps drawing frames and accepts immediate drag. */
    boolean jiggling() {
        return !hidden && jiggle && !jigglePaused;
    }

    /** True when jiggle mode is armed (even if paused mid-drag). */
    boolean jiggleArmed() {
        return !hidden && jiggle;
    }

    /** Horizontal jiggle offset in pixels at the current clock time (0 when not jiggling). */
    float jiggleX(float density) {
        if (!jiggling()) {
            return 0;
        }
        double phase = (clock.now() - jiggleStart) / (double) Theme.RAIL_JIGGLE_MS * Theme.LAYOUT_FULL_TURN;
        return (float) Math.sin(phase) * Theme.RAIL_JIGGLE_AMP_DP * density;
    }

    /** Vertical jiggle micro-bounce in pixels at the current clock time (0 when not jiggling). */
    float jiggleY(float density) {
        if (!jiggling()) {
            return 0;
        }
        double phase = (clock.now() - jiggleStart) / (double) Theme.RAIL_JIGGLE_MS * Theme.LAYOUT_FULL_TURN;
        return (float) Math.cos(2 * phase) * Theme.RAIL_JIGGLE_AMP_DP * Theme.RAIL_JIGGLE_Y_SHARE * density;
    }

    /** Subtle scale pulse during jiggle mode so it is immediately unmistakable without Canvas.rotate (1 when not jiggling). */
    float jiggleScale() {
        if (!jiggling()) {
            return 1;
        }
        double phase = (clock.now() - jiggleStart) / (double) Theme.RAIL_JIGGLE_MS * Theme.LAYOUT_FULL_TURN;
        return 1 + (float) Math.sin(2 * phase) * Theme.RAIL_JIGGLE_SCALE_AMP;
    }

    /** Fades the chevron arrow and off-icons in (on first touch or state change). */
    void chromeShow() {
        float cur = chromeAlphaRaw();
        if (chromeTo == 1f && cur >= 1f) {
            return;
        }
        chromeFrom = cur;
        chromeTo = 1f;
        chromeStart = clock.now();
        chromeSpan = Theme.RAIL_CHROME_FADE_IN_MS;
    }

    /** Fades the chevron arrow and off-icons out after being idle without touch. */
    void chromeHide() {
        float cur = chromeAlphaRaw();
        if (chromeTo == 0f && cur <= 0f) {
            return;
        }
        chromeFrom = cur;
        chromeTo = 0f;
        chromeStart = clock.now();
        chromeSpan = Theme.RAIL_CHROME_FADE_OUT_MS;
    }

    private float chromeAlphaRaw() {
        if (chromeSpan <= 0) {
            return chromeTo;
        }
        long gone = clock.now() - chromeStart;
        if (gone <= 0) {
            return chromeFrom;
        }
        if (gone >= chromeSpan) {
            return chromeTo;
        }
        float t = gone / (float) chromeSpan;
        return chromeFrom + (chromeTo - chromeFrom) * t;
    }

    /** Current opacity (0..1) of the chevron arrow and off-icons; always 1 while expanded or jiggling. */
    float chromeAlpha() {
        if (slide.target() || slide.progress() > 0 || jiggling()) {
            return 1f;
        }
        return chromeAlphaRaw();
    }

    /** True while the chevron / off-icons are actively fading in or out. */
    boolean chromeMoving() {
        if (chromeSpan <= 0 || slide.target() || slide.progress() > 0 || jiggling()) {
            return false;
        }
        long gone = clock.now() - chromeStart;
        return gone >= 0 && gone < chromeSpan;
    }

    /** Starts the Camera+ visual confirmation badge animation on the sign or hidden tab. */
    void markCamera() {
        camMarkStart = clock.now();
    }

    /** True while the Camera+ confirmation badge is visible. */
    boolean camMarkActive() {
        long gone = clock.now() - camMarkStart;
        return gone >= 0 && gone < Theme.CAM_MARK_EFFECT_MS;
    }

    /** Opacity (0..1) of the Camera+ confirmation badge: fast pop-in, hold, then smooth fade-out. */
    float camMarkAlpha() {
        long gone = clock.now() - camMarkStart;
        if (gone < 0 || gone >= Theme.CAM_MARK_EFFECT_MS) {
            return 0f;
        }
        if (gone < Theme.CAM_MARK_IN_MS) {
            return gone / (float) Theme.CAM_MARK_IN_MS;
        }
        long rem = Theme.CAM_MARK_EFFECT_MS - gone;
        if (rem < Theme.CAM_MARK_OUT_MS) {
            return rem / (float) Theme.CAM_MARK_OUT_MS;
        }
        return 1f;
    }

    /** Scale of the Camera+ confirmation badge: eases from CAM_MARK_SCALE_FROM to 1 on entry. */
    float camMarkScale() {
        long gone = clock.now() - camMarkStart;
        if (gone < 0 || gone >= Theme.CAM_MARK_IN_MS) {
            return 1f;
        }
        float t = gone / (float) Theme.CAM_MARK_IN_MS;
        float eased = 1f - (1f - t) * (1f - t);
        return Theme.CAM_MARK_SCALE_FROM + (1f - Theme.CAM_MARK_SCALE_FROM) * eased;
    }

    boolean target() {
        return slide.target();
    }

    float progress() {
        return slide.progress();
    }

    /** True while the list is moving where it can be seen: the rail needs a frame. */
    boolean moving() {
        return !hidden && slide.active();
    }
}
