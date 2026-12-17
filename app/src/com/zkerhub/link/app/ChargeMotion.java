package com.zkerhub.link.app;

/**
 * The This charge page's motion (charging-page CP9, CP24 f, g), with no view so that a plain JVM test can drive it with a clock of its own. A new reading
 * starts ONE clock; the number, the bar and the curve tips all glide from where they are shown to the new values over {@link Theme.Timing#CHARGE_GLIDE},
 * and a digit that changed rolls over {@link Theme.Timing#CHARGE_ROLL} from the same start (attack 38). The light, the breath and the tips' pulse run
 * from the clock while a charge is live and fresh; the end is one glow and a change to the finished figures. With motion off (Android's "remove
 * animations") every value is the new one at once and nothing runs. Everything is worked out from the clock on each call, never from an animator.
 */
final class ChargeMotion {
    /** The numbers the page draws at one reading. NaN where the car gave none. */
    static final class Frame {
        final double kw;
        final double volts;
        final double amps;
        final double kwh;
        final double soc;
        final long spanMs;

        Frame(double kw, double volts, double amps, double kwh, double soc, long spanMs) {
            this.kw = kw;
            this.volts = volts;
            this.amps = amps;
            this.kwh = kwh;
            this.soc = soc;
            this.spanMs = spanMs;
        }

        boolean same(Frame o) {
            return o != null && Double.compare(kw, o.kw) == 0 && Double.compare(volts, o.volts) == 0 && Double.compare(amps, o.amps) == 0
                    && Double.compare(kwh, o.kwh) == 0 && Double.compare(soc, o.soc) == 0 && spanMs == o.spanMs;
        }
    }

    private final Anim.Clock clock;
    private final boolean animate;
    private Frame from;
    private Frame to;
    private long readStart;
    private boolean ended;
    private boolean glowing;
    private long endStart;

    ChargeMotion(Anim.Clock clock, boolean animate) {
        this.clock = clock;
        this.animate = animate;
    }

    /* ------------------------------------------------------------------ one reading, one clock */

    /** The values at once with no glide and no roll: the first draw, a page that came back, a rebuild for a new theme (T8: nothing is replayed). */
    void snap(Frame f) {
        from = f;
        to = f;
        readStart = clock.now() - Theme.Timing.CHARGE_GLIDE.ms;
    }

    /**
     * A reading. The same one again (the page looks every two seconds, the car gives one every five) changes nothing; a new one starts the clock and the
     * glide from what is shown now, so a reading that comes mid-glide never makes a jump. Returns true when it started a glide.
     */
    boolean read(Frame f) {
        if (to == null || !animate) {
            snap(f);
            return false;
        }
        if (to.same(f)) {
            return false;
        }
        from = shown();
        to = f;
        readStart = clock.now();
        return true;
    }

    /** The eased share of the glide done, 0 to 1, from the reading's clock. */
    float glide() {
        if (!animate || to == null) {
            return 1;
        }
        float t = (clock.now() - readStart) / (float) Theme.Timing.CHARGE_GLIDE.ms;
        return t >= 1 ? 1 : t <= 0 ? 0 : (float) (1 - Math.pow(1 - t, Theme.EASE_POWER));
    }

    /** The share of the digit roll done, 0 to 1, from the same clock as {@link #glide}. */
    float roll() {
        if (!animate || to == null) {
            return 1;
        }
        float t = (clock.now() - readStart) / (float) Theme.Timing.CHARGE_ROLL.ms;
        return t >= 1 ? 1 : t <= 0 ? 0 : (float) (1 - Math.pow(1 - t, Theme.EASE_POWER));
    }

    private static double mix(double a, double b, float p) {
        return Double.isNaN(a) || Double.isNaN(b) ? b : a + (b - a) * p;
    }

    /** The values as shown now: the glided ones. */
    Frame shown() {
        if (to == null) {
            return null;
        }
        float p = glide();
        if (p >= 1) {
            return to;
        }
        return new Frame(mix(from.kw, to.kw, p), mix(from.volts, to.volts, p), mix(from.amps, to.amps, p), mix(from.kwh, to.kwh, p), mix(from.soc, to.soc, p),
                Math.round(mix(from.spanMs, to.spanMs, p)));
    }

    /** The values the reading arrived with. */
    Frame target() {
        return to;
    }

    /** The values before the reading: what a rolling digit rolls away from. */
    Frame before() {
        return from;
    }

    boolean gliding() {
        return animate && to != null && clock.now() - readStart < Theme.Timing.CHARGE_GLIDE.ms;
    }

    /**
     * Which characters of {@code now} changed from {@code was}, as the page's digit roll needs it: the texts are compared from the right, a position that
     * has no old character counts as changed, and a text that did not change has no rolling place.
     */
    static boolean[] changed(String was, String now) {
        boolean[] out = new boolean[now.length()];
        for (int i = 0; i < now.length(); i++) {
            int old = was.length() - now.length() + i;
            out[i] = old < 0 || was.charAt(old) != now.charAt(i);
        }
        return out;
    }

    /** True when the digits roll up (the new figure is the larger), false when down; a text that is no number rolls up. */
    static boolean rollsUp(String was, String now) {
        try {
            return Double.parseDouble(now) >= Double.parseDouble(was);
        } catch (NumberFormatException e) {
            return true;
        }
    }

    /* ------------------------------------------------------------------ the light, the breath and the pulse */

    /** The light's cycle in ms: fast from 100 kW, medium from 22 kW, else slow (CP9). */
    static long lightPeriod(double kw) {
        return kw >= Theme.CHARGE_FAST_KW ? Theme.Timing.CHARGE_LIGHT_FAST.ms : kw >= Theme.CHARGE_MID_KW ? Theme.Timing.CHARGE_LIGHT_MID.ms : Theme.Timing.CHARGE_LIGHT_SLOW.ms;
    }

    /** Where the light is in its run, 0 to 1; -1 when it is not drawn (motion off). The caller draws it only while a charge is live and fresh. */
    float light(double kw) {
        if (!animate) {
            return -1;
        }
        long period = lightPeriod(kw);
        return (clock.now() % period) / (float) period;
    }

    /** The share the pill's dot and the tips' glow breathe at, Theme's lowest to 1; 1 with motion off. */
    float breath() {
        if (!animate) {
            return 1;
        }
        double ph = (clock.now() % Theme.Timing.CHARGE_BREATH.ms) / (double) Theme.Timing.CHARGE_BREATH.ms;
        double low = Theme.CHARGE_BREATH_LOW_PCT / (double) Theme.PERCENT;
        return (float) (low + (1 - low) * (Theme.CHARGE_PCT_HALF + Theme.CHARGE_PCT_HALF * Math.cos(Theme.TAU * ph)));
    }

    /** The tips' pulse, 0 to 1 over the breath's 2 s; 0 with motion off. */
    float pulse() {
        return animate ? (clock.now() % Theme.Timing.CHARGE_BREATH.ms) / (float) Theme.Timing.CHARGE_BREATH.ms : 0;
    }

    /* ------------------------------------------------------------------ the end */

    /**
     * The charge ended while the page was in front: a change to the finished figures over {@link Theme.Timing#CHARGE_END} and, when {@code glow}, one
     * green glow over {@link Theme.Timing#CHARGE_GLOW}. Called once; a second call changes nothing, so a rebuild cannot play it again (attack 34).
     */
    void end(boolean glow) {
        if (ended) {
            return;
        }
        ended = true;
        glowing = glow && animate;
        endStart = clock.now();
    }

    /** The page opened or came back with the charge already over: the finished figures at once, no glow (T10). */
    void endedAtOnce() {
        ended = true;
        glowing = false;
        endStart = clock.now() - Theme.Timing.CHARGE_GLOW.ms - Theme.Timing.CHARGE_END.ms;
    }

    boolean ended() {
        return ended;
    }

    /** Back to a running charge (a new session on show): the end is forgotten. */
    void restart() {
        ended = false;
        glowing = false;
    }

    private long sinceEnd() {
        return Math.max(0, clock.now() - endStart);
    }

    /** The glow's strength, 0 to 1 and back to 0 over its time; 0 when there is none. */
    float glow() {
        if (!ended || !glowing) {
            return 0;
        }
        float t = sinceEnd() / (float) Theme.Timing.CHARGE_GLOW.ms;
        return t >= 1 ? 0 : (float) Math.sin(Theme.TAU / 2 * t);
    }

    /** How far the change to the finished figures is, 0 to 1: they fade in over the end time. 1 when motion is off or the end is not new. */
    float figures() {
        if (!ended) {
            return 0;
        }
        if (!animate) {
            return 1;
        }
        float t = sinceEnd() / (float) Theme.Timing.CHARGE_END.ms;
        return t >= 1 ? 1 : t;
    }

    /** The count-up of the finished figures, 0 to 1, a little after the fade has begun and eased. */
    float countUp() {
        if (!ended) {
            return 0;
        }
        if (!animate) {
            return 1;
        }
        float t = (sinceEnd() - Theme.Timing.CHARGE_ROLL.ms) / (float) Theme.Timing.CHARGE_END.ms;
        return t >= 1 ? 1 : t <= 0 ? 0 : (float) (1 - Math.pow(1 - t, Theme.EASE_POWER));
    }

    boolean ending() {
        return animate && ended && sinceEnd() < Math.max(Theme.Timing.CHARGE_GLOW.ms, Theme.Timing.CHARGE_END.ms + Theme.Timing.CHARGE_ROLL.ms);
    }

    /* ------------------------------------------------------------------ frames */

    /**
     * Whether the page wants display frames (T8, attack 39): only while it is in front, on the This charge tab, and either a charge is live with fresh
     * readings (the light, the breath and the pulse run) or something is still settling (a glide or the end).
     */
    boolean wantsFrames(boolean liveFresh, boolean thisTab, boolean inFront) {
        return animate && inFront && thisTab && (liveFresh || gliding() || ending());
    }
}
