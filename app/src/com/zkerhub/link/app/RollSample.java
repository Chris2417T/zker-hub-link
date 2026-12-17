package com.zkerhub.link.app;

/**
 * The Preview of the Number change setting on the Sign page's tiles (DECISIONS sign-roll SR5, designer-03 section 4): the sign rolls from
 * {@link Theme#SIGN_ROLL_SAMPLE_FROM} to {@link Theme#SIGN_ROLL_SAMPLE}, holds {@link Theme#SIGN_ROLL_HOLD_MS}, and rolls back, ending at the settled
 * rest number. Pure: the clock comes with each call. It touches the page's tiles only; the real sign and the HUD never see it.
 */
final class RollSample {
    private static final String FROM = String.valueOf(Theme.SIGN_ROLL_SAMPLE_FROM);
    private static final String TO = String.valueOf(Theme.SIGN_ROLL_SAMPLE);

    private boolean on;
    private long start;
    private SignRoll out;
    private SignRoll back;

    /** A tap, also on the chosen style: plays from the start, whatever was playing. */
    void play(int style, long now) {
        out = SignRoll.start(FROM, TO, style, now);
        back = SignRoll.start(TO, FROM, style, now);
        on = out != null && back != null;
        start = now;
    }

    /** Ends it now: another Preview started, the page was left, a Reset or an Undo. */
    void stop() {
        on = false;
    }

    private long first() {
        return out.ms;
    }

    private long second() {
        return first() + Theme.SIGN_ROLL_HOLD_MS;
    }

    /** True while the sample plays, its hold included. */
    boolean active(long now) {
        return on && now - start < second() + back.ms;
    }

    /** The number the tile shows: the sample's high number until it rolls back, then {@code rest}. */
    String text(long now, String rest) {
        if (!active(now)) {
            return rest;
        }
        return now - start < second() ? TO : FROM;
    }

    /** The roll of this moment, or null in the hold and when it is over. */
    SignRoll roll(long now) {
        if (!active(now)) {
            return null;
        }
        long t = now - start;
        if (t < first()) {
            return out.at(t);
        }
        return t < second() ? null : back.at(t - second());
    }
}
