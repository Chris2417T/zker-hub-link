package com.zkerhub.link.app;

/**
 * One chime at a time (DECISIONS S56). Pure Java: the sound device and the clock are passed in, so a test can drive it
 * with a track whose end marker never comes. A static AudioTrack never reports "stopped" by itself, so a chime always
 * ends at its length plus {@code Theme.CHIME_END_MARGIN_MS} by the clock, whether or not the device says it is done.
 * Which sound and which channel a chime has is asked for when it starts, so a change of either lets the chime that is
 * playing finish and applies from the next one (S73 G8). A preview is a chime the owner asked for: a real warning
 * replaces it, and a preview never starts over a warning (S73 G6). A gear tone (gear-tones G3) has its own sound and is below a warning
 * and above a preview: a warning fades it out, it is dropped while a warning plays, and it replaces a preview.
 */
final class ChimeSequencer implements DriveController.ChimeSink {
    /** A chime that was started. */
    interface Handle {
        /** The device has finished it already (the end marker came). */
        boolean done();

        /** Stops it and gives back the track and the audio focus. Safe to call twice. */
        void release();

        /** Fades the volume out, then releases. */
        void fadeOutAndRelease();
    }

    interface Device {
        /** Starts a chime; null if it could not be started (nothing is held then). */
        Handle start(int volumePct, long lengthMs, int sound, int channel);

        /** Starts a gear tone by its id, with transient audio focus; null if it could not be started. */
        default Handle startGear(int volumePct, int tone, int channel) {
            return null;
        }
    }

    /** The sound and the channel to use, read at the start of each chime. */
    interface Choice {
        int sound();

        int channel();
    }

    private static final Choice FIRST = new Choice() {
        @Override
        public int sound() {
            return 0;
        }

        @Override
        public int channel() {
            return Settings.CHANNEL_WARNING;
        }
    };

    private final Device device;
    private final Anim.Clock clock;
    private final Choice choice;
    private Handle current;
    private boolean preview;
    private boolean gear;
    private long endsAt;
    private long toneEndsAt;

    ChimeSequencer(Device device, Anim.Clock clock) {
        this(device, clock, FIRST);
    }

    ChimeSequencer(Device device, Anim.Clock clock, Choice choice) {
        this.device = device;
        this.clock = clock;
        this.choice = choice;
    }

    /** True while a chime is held, so the caller keeps polling. */
    boolean active() {
        return current != null;
    }

    /** True while a preview is the chime that is held. */
    boolean previewing() {
        return preview && current != null;
    }

    /** True while a real warning chime is the one held: not a preview, not a gear tone. */
    boolean warning() {
        return current != null && !preview && !gear;
    }

    /** True while a gear tone is the one held. */
    boolean gearPlaying() {
        return gear && current != null;
    }

    /** A warning chime. It replaces a preview at once and fades a gear tone out; it is dropped while another warning chime plays. */
    @Override
    public void play(int volumePct, long lengthMs) {
        poll();
        if (preview && current != null) {
            current.release();
            current = null;
        } else if (gear && current != null) {
            // At once, not faded: its focus goes back before the chime asks for its own (G11a)
            current.release();
            current = null;
        }
        if (current != null) {
            return;
        }
        begin(volumePct, lengthMs);
        preview = false;
        gear = false;
    }

    /** A gear tone. It replaces a preview; it is dropped, not queued, while a warning chime or another gear tone plays. True when it started. */
    boolean playGear(int volumePct, int tone) {
        poll();
        if (preview && current != null) {
            current.release();
            current = null;
        }
        if (gear && current != null && clock.now() >= toneEndsAt) {
            // Only the hold's silence is left: the next repeat takes over and the focus goes back
            current.release();
            current = null;
        }
        if (current != null) {
            return false;
        }
        beginGear(volumePct, tone);
        preview = false;
        gear = current != null;
        return gear;
    }

    /** The test button's gear tone: like {@link #preview}, with a gear tone's sound. A second call while it plays stops it and returns false. */
    boolean previewGear(int volumePct, int tone) {
        poll();
        if (previewing()) {
            stopPreview();
            // Only while the tone is audible does a tap just stop it; in the hold's silence it plays again (G11a)
            if (clock.now() < toneEndsAt) {
                return false;
            }
        }
        if (current != null) {
            return false;
        }
        beginGear(volumePct, tone);
        gear = false;
        preview = current != null;
        return preview;
    }

    /** A gear tone preview that always starts over: one that plays is stopped first. */
    boolean previewGearAgain(int volumePct, int tone) {
        poll();
        stopPreview();
        return previewGear(volumePct, tone);
    }

    /** Fades a gear tone out; a chime or a preview is left alone. */
    void cancelGear() {
        if (gear && current != null) {
            current.fadeOutAndRelease();
            current = null;
        }
        gear = false;
    }

    /**
     * The owner's test chime. A second call while it plays stops it and returns false. It does not start while a warning
     * chime plays. Returns true when a preview started.
     */
    boolean preview(int volumePct, long lengthMs) {
        poll();
        if (previewing()) {
            stopPreview();
            return false;
        }
        if (current != null) {
            return false;
        }
        begin(volumePct, lengthMs);
        preview = current != null;
        return preview;
    }

    /**
     * A preview that always starts over: one that plays is stopped, then a new one begins with the current choice. It does not
     * start while a warning chime plays. Returns true when a preview started.
     */
    boolean previewAgain(int volumePct, long lengthMs) {
        poll();
        stopPreview();
        return preview(volumePct, lengthMs);
    }

    /** Stops a preview and leaves a warning chime alone. */
    void stopPreview() {
        if (previewing()) {
            cancel();
        }
    }

    private void beginGear(int volumePct, int tone) {
        current = device.startGear(volumePct, tone, choice.channel());
        long length = GearToneCatalogue.lengthMs(tone);
        // The track is held to the hold minimum (G11); the next repeat may start from the tone's own end
        endsAt = clock.now() + Math.max(length, Theme.GEAR_TONE_HOLD_MIN_MS) + Theme.CHIME_END_MARGIN_MS;
        toneEndsAt = clock.now() + length + Theme.CHIME_END_MARGIN_MS;
    }

    private void begin(int volumePct, long lengthMs) {
        current = device.start(volumePct, lengthMs, choice.sound(), choice.channel());
        toneEndsAt = clock.now() + lengthMs + Theme.CHIME_END_MARGIN_MS;
        endsAt = clock.now() + lengthMs + Theme.CHIME_END_MARGIN_MS;
    }

    /** Called every Theme.Timing.CHIME_POLL while a chime is held: ends it when the device says so or the time is up. */
    void poll() {
        if (current != null && (current.done() || clock.now() >= endsAt)) {
            current.release();
            current = null;
        }
        if (current == null) {
            preview = false;
            gear = false;
        }
    }

    @Override
    public void cancel() {
        // The engine's cancel (P, mute, chime off) is for a warning: a gear tone has its own master (G7 N2)
        if (gear && current != null) {
            return;
        }
        if (current != null) {
            current.fadeOutAndRelease();
            current = null;
        }
        preview = false;
    }
}
