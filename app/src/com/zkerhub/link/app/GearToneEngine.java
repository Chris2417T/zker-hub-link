package com.zkerhub.link.app;

/**
 * When a gear tone plays (DECISIONS G3, G7). Pure Java: the clock comes only from the reads, in whole milliseconds, and the sound goes
 * to a {@link Sink}. A good read of a gear other than the one in hand is a candidate; when it has read the same for
 * the Settle time ({@link GearTones#settleMs}, 0 by default: the first read, G13a) it settles, and its tone plays (with a settle, a quick P-R-D plays only D); a new gear's tone replaces one that is sounding. The first good read of a drive is the
 * baseline and never plays, and a failed read is no change: the same gear back after one is not a change. A gear that repeats plays
 * again one gap after its last tone ended, stops when another gear has settled (at once with no settle), is paused (not caught up) by a failed read,
 * and is dropped, not queued, while a warning chime plays. Call it from one thread.
 */
final class GearToneEngine {
    /** The sound side: the shared chime player in the app, a script in the tests. */
    interface Sink {
        /** Starts a gear tone at a volume in whole percent; false when it did not start (a warning chime holds the player, or the device refused). */
        boolean playTone(int volumePct, int tone);

        /** True while a real warning chime is the one that is held: a gear tone never plays over it. */
        boolean warningPlaying();

        /** Stops a gear tone that is sounding, with the fade of a cancel; a chime or a preview is left alone. */
        void stopTone();
    }

    private final Sink sink;
    private GearTones gears = GearTones.defaults();
    private boolean haveBase;
    /** The gear last settled on, once there is one. */
    private Event.Gear current = Event.Gear.UNKNOWN;
    private Event.Gear candidate = Event.Gear.UNKNOWN;
    private long candidateSince;
    private boolean repeating;
    private boolean paused;
    /** A tone was dropped for a warning chime: the next one comes a gap after the warning ends. */
    private boolean deferred;
    private long nextAt;

    GearToneEngine(Sink sink) {
        this.sink = sink;
    }

    /** True while a repeat is going: for the caller's own checks. */
    boolean repeating() {
        return repeating;
    }

    /**
     * The stored settings changed. Master off ends everything at once and forgets the baseline. A repeating gear whose tone was switched off stops
     * with a fade; one set to Once stops repeating and its tone finishes. Tone, gap and volume apply from the next tone.
     */
    void settings(GearTones next) {
        gears = next;
        if (!next.on) {
            stop();
        } else if (repeating) {
            GearTones.Plan p = next.plan(current);
            if (p == null) {
                stopRepeat();
                sink.stopTone();
            } else if (!p.repeat) {
                stopRepeat();
            }
        }
    }

    /** Ends everything: no repeat, no candidate, no baseline, and a tone that sounds is faded out. */
    void stop() {
        stopRepeat();
        haveBase = false;
        current = Event.Gear.UNKNOWN;
        candidate = Event.Gear.UNKNOWN;
        sink.stopTone();
    }

    private void stopRepeat() {
        repeating = false;
        paused = false;
        deferred = false;
    }

    /** One fresh read of the gear: P, R, N or D, or UNKNOWN for a failed read. */
    void read(Event.Gear gear, long now) {
        if (!gears.on) {
            return;
        }
        if (gear == Event.Gear.UNKNOWN) {
            if (repeating) {
                paused = true;
            }
            return;
        }
        if (!haveBase) {
            haveBase = true;
            current = gear;
            return;
        }
        if (gear == current) {
            candidate = Event.Gear.UNKNOWN;
            resume(now);
            repeatDue(now);
            return;
        }
        // Another gear: a repeat of the one in hand waits (no catch-up) and ends only when that gear has settled (G9), so a flicker keeps it
        if (repeating) {
            paused = true;
        }
        if (candidate != gear) {
            candidate = gear;
            candidateSince = now;
        }
        if (now - candidateSince >= gears.settleMs) {
            settle(gear, now);
        }
    }

    /** A good read of the same gear after a pause: the repeat goes on, and a tone that fell due meanwhile is not made up. */
    private void resume(long now) {
        if (paused) {
            paused = false;
            GearTones.Plan p = gears.plan(current);
            if (p != null && nextAt <= now) {
                nextAt = now + p.gapMs;
            }
        }
    }

    private void settle(Event.Gear gear, long now) {
        current = gear;
        candidate = Event.Gear.UNKNOWN;
        stopRepeat();
        // A newly settled gear stops a tone that sounds, even one with no tone of its own (G13a, G13c); its own replaces it, no queue
        sink.stopTone();
        GearTones.Plan p = gears.plan(gear);
        if (p != null) {
            fire(p, now);
        }
    }

    /** One tone of the plan now, unless a warning chime plays: then it is dropped, and a repeating gear tries again a gap after the warning. */
    private void fire(GearTones.Plan p, long now) {
        if (sink.warningPlaying()) {
            if (p.repeat) {
                repeating = true;
                deferred = true;
            }
            return;
        }
        boolean started = sink.playTone(p.volume, p.tone);
        if (p.repeat) {
            repeating = true;
            nextAt = now + (started ? GearToneCatalogue.lengthMs(p.tone) : 0) + p.gapMs;
        }
    }

    private void repeatDue(long now) {
        if (!repeating || paused) {
            return;
        }
        if (sink.warningPlaying()) {
            deferred = true;
            return;
        }
        GearTones.Plan p = gears.plan(current);
        if (p == null || !p.repeat) {
            stopRepeat();
            return;
        }
        if (deferred) {
            deferred = false;
            nextAt = now + p.gapMs;
            return;
        }
        if (now >= nextAt) {
            fire(p, now);
        }
    }
}
