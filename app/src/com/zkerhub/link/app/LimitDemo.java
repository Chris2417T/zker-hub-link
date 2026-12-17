package com.zkerhub.link.app;

/**
 * The "Limit change" Preview of the Sign page's tiles (7 Dec list h): the sign shows {@link Theme#LIMIT_DEMO_SCRIPT} one after the other, each held
 * {@link Theme#LIMIT_DEMO_HOLD_MS}, and rolls from one number to the next in the owner's roll style. Where the "same limit" fade is on for a place,
 * that place's sign dims to its stored share after {@link Theme#LIMIT_DEMO_SAME_S} s of the same number (the real wait is longer; the page says so) and
 * comes back at each change, through a real {@link SignRest} so the ramps are the drive's own. Pure: the clock comes with each call. It touches the page's
 * tiles and the Preview's HUD only; a warning, a drive or any other Preview ends it, and a warning is never dimmed because it stops this first.
 */
final class LimitDemo {
    private static final int PLACES = 2;
    private boolean on;
    private long start;
    private SignRoll[] rolls = new SignRoll[Theme.LIMIT_DEMO_SCRIPT.length];
    private final SignRest[] rest = {new SignRest(), new SignRest()};
    private final SignRest.Input[] in = {new SignRest.Input(), new SignRest.Input()};

    /** A tap: plays from the first number, whatever was playing. {@code configs} and {@code opacity} are the screen's then the HUD's. */
    void play(int style, SignRest.Config[] configs, int[] opacity, long now) {
        for (int i = 1; i < rolls.length; i++) {
            rolls[i] = SignRoll.start(String.valueOf(Theme.LIMIT_DEMO_SCRIPT[i - 1]), String.valueOf(Theme.LIMIT_DEMO_SCRIPT[i]), style, now);
        }
        for (int p = 0; p < PLACES; p++) {
            rest[p] = new SignRest();
            SignRest.Config c = configs[p];
            in[p] = new SignRest.Input();
            in[p].config = new SignRest.Config(false, false, c.notPct, c.notSec, c.fadeSame, c.samePct, Math.min(c.sameSec, Theme.LIMIT_DEMO_SAME_S));
            in[p].opacity = opacity[p];
            in[p].limitKnown = true;
        }
        on = true;
        start = now;
    }

    /** Ends it now: another Preview started, the page was left, a Reset, an Undo, a warning or a drive. */
    void stop() {
        on = false;
    }

    /** True while the script runs, the last number's hold included. */
    boolean active(long now) {
        return on && now - start < Theme.LIMIT_DEMO_HOLD_MS * Theme.LIMIT_DEMO_SCRIPT.length;
    }

    /** The number of the script shown at {@code now}, as an index. */
    int step(long now) {
        return (int) Math.min(Theme.LIMIT_DEMO_SCRIPT.length - 1, (now - start) / Theme.LIMIT_DEMO_HOLD_MS);
    }

    /** Whether the fade of a place waits for the demo's shortened time rather than its own (the page's note). */
    static boolean shortened(SignRest.Config c) {
        return c.fadeSame && c.sameSec > Theme.LIMIT_DEMO_SAME_S;
    }

    /** The number the tile shows: the script's while it plays, else {@code rest}. */
    String text(long now, String rest) {
        return active(now) ? String.valueOf(Theme.LIMIT_DEMO_SCRIPT[step(now)]) : rest;
    }

    /** The roll of this moment, or null in a hold and when it is over. */
    SignRoll roll(long now) {
        if (!active(now)) {
            return null;
        }
        int s = step(now);
        long t = (now - start) - s * Theme.LIMIT_DEMO_HOLD_MS;
        return s >= 1 && rolls[s] != null && t < rolls[s].ms ? rolls[s].at(t) : null;
    }

    /** The share of the sign drawn at a place ({@code hud} false: the screen's), 1 when the demo is not playing; steps the place's ramps to {@code now}. */
    float level(boolean hud, long now) {
        if (!active(now)) {
            return 1;
        }
        int p = hud ? 1 : 0;
        in[p].number = text(now, "");
        rest[p].step(now, in[p]);
        return rest[p].level();
    }
}
