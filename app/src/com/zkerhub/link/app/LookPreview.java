package com.zkerhub.link.app;

/**
 * The Preview of the Visual page (DECISIONS S73 G6, refuter-87 K47): a made-up warning that rises, holds and fades, so the
 * user can see a look without being over the limit. It is a sign state for the tiles and nothing else: it holds no engine,
 * sends no event, opens no window and starts no loop (the page runs one frame loop while {@link #needsFrames} is true). It
 * ends on a second tap, when the page is left, when a real warning shows, when the drive starts or stops, and at the Theme
 * limit. The chime plays only when the chime setting is on.
 */
final class LookPreview {
    /** What the drive is doing, read from outside so this class names neither the drive nor the engine. */
    interface World {
        /** A real warning is showing on the rail. */
        boolean warning();

        /** The drive is running. */
        boolean driving();
    }

    private final Anim.Clock clock;
    private final DriveController.ChimeSink chime;
    private final World world;
    private final Anim.Fx fx;
    /** The HUD tile's double blink while the preview holds: its own schedule on the page's clock, the screen tile never takes it (overlimit-blink O3). */
    private final DoubleBlink pairs = new DoubleBlink();
    private float hudPair = SignState.NO_PAIR;
    private boolean running;
    private boolean fading;
    private boolean playedChime;
    private boolean drivingAtStart;
    private long startedAt;
    private long holdMs;

    LookPreview(Anim.Clock clock, DriveController.ChimeSink chime, World world) {
        this.clock = clock;
        this.chime = chime;
        this.world = world;
        this.fx = new Anim.Fx(clock);
    }

    boolean running() {
        return running;
    }

    /** True while the tiles need a frame each time the display draws. */
    boolean needsFrames() {
        return running;
    }

    /** The hard limit of a preview held {@code holdMs}: the hold, the fade and the Theme margin (S87). */
    static long capMs(long holdMs) {
        return holdMs + Theme.FADE_MS + Theme.PREVIEW_MARGIN_MS;
    }

    /** Starts a preview that holds {@code holdMs} (read now, so a later change does not touch it); false when a real warning is showing, which always wins. Starting twice keeps one preview. */
    boolean start(boolean chimeOn, int volumePct, long lengthMs, long holdMs) {
        if (running) {
            return true;
        }
        if (world.warning()) {
            return false;
        }
        running = true;
        fading = false;
        this.holdMs = holdMs;
        startedAt = clock.now();
        drivingAtStart = world.driving();
        fx.update(Output.State.ON);
        playedChime = chimeOn;
        if (chimeOn) {
            chime.play(volumePct, lengthMs);
        }
        return true;
    }

    /** The tap on the Preview button: stops a running preview, starts a stopped one. True if it runs afterwards. */
    boolean toggle(boolean chimeOn, int volumePct, long lengthMs, long holdMs) {
        if (running) {
            // The second tap lets the sign ease back; leaving the page is what stops it at once (S141a O3)
            if (!fading) {
                fading = true;
                fx.update(Output.State.FADING);
                if (playedChime) {
                    playedChime = false;
                    chime.cancel();
                }
            }
            return false;
        }
        return start(chimeOn, volumePct, lengthMs, holdMs);
    }

    /** Called on every frame. False when the preview is over, and then it is stopped. */
    boolean tick() {
        if (!running) {
            return false;
        }
        long since = clock.now() - startedAt;
        if (world.warning() || world.driving() != drivingAtStart || since >= capMs(holdMs)) {
            stop();
            return false;
        }
        if (!fading && since >= holdMs) {
            fading = true;
            fx.update(Output.State.FADING);
        }
        if (fading && fx.alpha() <= 0 && fx.grow() <= 0) {
            // The end of its own fade: any chime has long finished, so it is not cut
            playedChime = false;
            stop();
            return false;
        }
        return true;
    }

    /** Stops now, at once, from any state. A chime this preview started is cancelled. Safe to call twice. */
    void stop() {
        if (!running) {
            return;
        }
        running = false;
        fading = false;
        fx.reset();
        if (playedChime) {
            playedChime = false;
            chime.cancel();
        }
    }

    /** The half-length of the HUD tile's pairs (7 Dec list b), given before each {@link #pair}. */
    void blinkHalf(long ms) {
        pairs.half(ms);
    }

    /** The HUD tile's double blink level now: its pairs run only while the preview holds with the switch on, from the preview's own start. */
    float pair(boolean on, long lengthMs, long gapMs) {
        long now = clock.now();
        pairs.update(now, on && running && !fading, false, lengthMs, gapMs, false);
        hudPair = pairs.level(now);
        return hudPair;
    }

    /** The sign the tiles draw now: the look at the preview's opacity and pulse phase, or at rest when stopped. */
    SignState sign(WarningLook look, String text) {
        return sign(look, text, Theme.ITEM_OPACITY_DEFAULT);
    }

    /** As {@link #sign(WarningLook, String)}, drawn at the place's Opacity in percent (power-bar D28a). Only the HUD's Preview run asks for it, so it takes the double blink level {@link #pair} last gave. */
    SignState sign(WarningLook look, String text, int opacity) {
        return sign(look, text, opacity, 1, null, hudPair);
    }

    /** As above, at the rest's fade level {@code fade}, for a slider's sample on the Sign page's tile (sign-fade O19). */
    SignState sign(WarningLook look, String text, int opacity, float fade) {
        return sign(look, text, opacity, fade, null);
    }

    /** As above, with the number rolling to {@code text} at this moment, for the Number change Preview (sign-roll); null at rest. */
    SignState sign(WarningLook look, String text, int opacity, float fade, SignRoll roll) {
        return sign(look, text, opacity, fade, roll, SignState.NO_PAIR);
    }

    /** As above, with the HUD double blink's level {@code pair} ({@link #pair}); the screen tile passes none. */
    SignState sign(WarningLook look, String text, int opacity, float fade, SignRoll roll, float pair) {
        float warn = running ? fx.alpha() : 0;
        return new SignState(text, warn, running ? fx.phase() : 0, false, false, running ? 1 : 0, look, false, running ? fx.grow() : 0, opacity, fade, roll, pair);
    }
}
