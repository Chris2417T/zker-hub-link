package com.zkerhub.link.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * Plays the chime on the channel the owner chose (DECISIONS S35): navigation guidance, so the car lowers the music under
 * it instead of stopping it, or the warning channel. Asks for audio focus only when a chime really plays (F22), and gives it
 * back when the chime ends or is cancelled. A cancel fades the volume to zero in {@link Theme#CHIME_FADE_MS} before it
 * stops, so there is no click. Which chime is held, and when it ends, is decided by {@link ChimeSequencer}: a chime always
 * ends at its length plus a Theme margin, and the track's end marker may end it earlier (S56). The sequencer is shared by
 * every player in the process, so a preview and a warning chime can never play together (K36). The volume is set on the
 * track; the car's own volume is never touched.
 */
final class ChimePlayer implements DriveController.ChimeSink, GearToneEngine.Sink {
    /** The one sequencer of the process. */
    private static ChimeSequencer shared;

    /** One chime in flight: the track and the focus request. */
    private static final class Playing implements ChimeSequencer.Handle, AudioTrack.OnPlaybackPositionUpdateListener {
        final AudioManager audio;
        final AudioTrack track;
        final ChimeFocus focus;
        final float volume;
        boolean done;

        Playing(AudioManager audio, AudioTrack track, ChimeFocus focus, float volume) {
            this.audio = audio;
            this.track = track;
            this.focus = focus;
            this.volume = volume;
        }

        @Override
        public void onMarkerReached(AudioTrack t) {
            release();
        }

        @Override
        public void onPeriodicNotification(AudioTrack t) {
        }

        @Override
        public boolean done() {
            return done;
        }

        /** Stops, releases the track and gives the audio focus back. Safe to call twice. */
        @Override
        public void release() {
            if (done) {
                return;
            }
            done = true;
            try {
                track.stop();
            } catch (IllegalStateException e) {
                // already stopped
            }
            track.release();
            focus.abandon();
        }

        @Override
        public void fadeOutAndRelease() {
            Anim.after(Theme.Timing.CHIME_STEP, new Ramp(this));
        }
    }

    /** The fade-out of a cancel: one volume step per Theme timing, then the end. */
    private static final class Ramp implements Runnable {
        private final Playing playing;
        private int step;

        Ramp(Playing playing) {
            this.playing = playing;
        }

        @Override
        public void run() {
            step++;
            if (playing.done || step >= Theme.CHIME_FADE_STEPS) {
                playing.release();
                return;
            }
            playing.track.setVolume(playing.volume * (1f - (float) step / Theme.CHIME_FADE_STEPS));
            Anim.after(Theme.Timing.CHIME_STEP, this);
        }
    }

    /** The real sound device. */
    private static final class Speaker implements ChimeSequencer.Device {
        private final AudioManager audio;
        /** Each request is a focus client of its own, with its own listener (G11a). */
        private final ChimeFocus.Audio clients = new ChimeFocus.Audio() {
            @Override
            public Object request(int channel) {
                AudioAttributes attrs = new AudioAttributes.Builder().setUsage(Theme.audioUsage(channel))
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
                AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs).setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                            @Override
                            public void onAudioFocusChange(int change) {
                            }
                        }).build();
                audio.requestAudioFocus(focus);
                return focus;
            }

            @Override
            public void abandon(Object token) {
                audio.abandonAudioFocusRequest((AudioFocusRequest) token);
            }
        };

        Speaker(AudioManager audio) {
            this.audio = audio;
        }

        @Override
        public ChimeSequencer.Handle start(int volumePct, long lengthMs, int sound, int channel) {
            short[] wave = ChimeWave.render(Theme.CHIME_RATE_HZ, lengthMs, Theme.CHIME_FADE_MS, Theme.PERCENT, sound);
            if (wave.length == 0) {
                return null;
            }
            AudioAttributes attrs = new AudioAttributes.Builder().setUsage(Theme.audioUsage(channel))
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            ChimeFocus focus = new ChimeFocus(clients);
            AudioTrack track;
            try {
                track = new AudioTrack.Builder().setAudioAttributes(attrs)
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(Theme.CHIME_RATE_HZ).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(wave.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            } catch (UnsupportedOperationException | IllegalArgumentException e) {
                return null;
            }
            float volume = Math.max(0, Math.min(Theme.PERCENT, volumePct)) / (float) Theme.PERCENT;
            Playing p = new Playing(audio, track, focus, volume);
            // If anything after the focus request throws, focus and track go back at once
            try {
                focus.request(channel);
                if (track.write(wave, 0, wave.length) != wave.length) {
                    p.release();
                    return null;
                }
                track.setVolume(volume);
                track.setNotificationMarkerPosition(wave.length);
                track.setPlaybackPositionUpdateListener(p);
                track.play();
            } catch (RuntimeException e) {
                p.release();
                return null;
            }
            return p;
        }

        /** A gear tone (G3): its own kept samples padded to the hold (G11), on the chime's channel, with transient audio focus of its own like the chime (G11, G11a), the volume set on the track once. */
        @Override
        public ChimeSequencer.Handle startGear(int volumePct, int tone, int channel) {
            short[] wave = GearToneWave.render(Theme.CHIME_RATE_HZ, tone);
            if (wave.length == 0) {
                return null;
            }
            wave = GearToneWave.held(wave, Theme.CHIME_RATE_HZ);
            AudioAttributes attrs = new AudioAttributes.Builder().setUsage(Theme.audioUsage(channel))
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            ChimeFocus focus = new ChimeFocus(clients);
            AudioTrack track;
            try {
                track = new AudioTrack.Builder().setAudioAttributes(attrs)
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(Theme.CHIME_RATE_HZ).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(wave.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            } catch (UnsupportedOperationException | IllegalArgumentException e) {
                return null;
            }
            float volume = Math.max(0, Math.min(Theme.PERCENT, volumePct)) / (float) Theme.PERCENT;
            Playing p = new Playing(audio, track, focus, volume);
            try {
                focus.request(channel);
                if (track.write(wave, 0, wave.length) != wave.length) {
                    p.release();
                    return null;
                }
                track.setVolume(volume);
                track.setNotificationMarkerPosition(wave.length);
                track.setPlaybackPositionUpdateListener(p);
                track.play();
            } catch (RuntimeException e) {
                p.release();
                return null;
            }
            return p;
        }
    }

    private final AppPrefs prefs;
    private final ChimeSequencer sequencer;
    private final Anim.Every poll;

    ChimePlayer(Context context) {
        final AppPrefs stored = new AppPrefs(context.getApplicationContext());
        prefs = stored;
        // Players are made and used on the main thread only
        if (shared == null) {
            AudioManager audio = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
            shared = new ChimeSequencer(new Speaker(audio), Anim::now, new ChimeSequencer.Choice() {
                @Override
                public int sound() {
                    return stored.settings().chimeSound;
                }

                @Override
                public int channel() {
                    return stored.settings().chimeChannel;
                }
            });
        }
        sequencer = shared;
        poll = new Anim.Every(Theme.Timing.CHIME_POLL, new Runnable() {
            @Override
            public void run() {
                sequencer.poll();
                if (!sequencer.active()) {
                    poll.stop();
                }
            }
        });
    }

    @Override
    public void play(int volumePct, long lengthMs) {
        sequencer.play(volumePct, lengthMs);
        if (sequencer.active()) {
            poll.start();
        }
    }

    /**
     * The test chime, with the stored volume, length, sound and channel. A second call while it plays stops it. A real
     * warning chime wins: a preview does not start over one, and one that starts replaces the preview.
     */
    boolean preview() {
        Settings s = prefs.settings();
        boolean started = sequencer.preview(s.volume, s.chimeLengthMs);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** The test chime from the start with the sound just chosen: a preview that plays is stopped first, never toggled off. */
    boolean previewAgain() {
        Settings s = prefs.settings();
        boolean started = sequencer.previewAgain(s.volume, s.chimeLengthMs);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** One test chime at a given volume, with the stored length, sound and channel; it starts over if a test chime plays. False if a warning chime holds the sequencer. */
    boolean previewAt(int volumePct) {
        boolean started = sequencer.previewAgain(volumePct, prefs.settings().chimeLengthMs);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** True while a real warning chime is the one held: not a test chime and not a gear tone. */
    @Override
    public boolean warningPlaying() {
        sequencer.poll();
        return sequencer.warning();
    }

    /** A gear tone (G3): dropped while a warning chime plays. True when it started. */
    @Override
    public boolean playTone(int volumePct, int tone) {
        boolean started = sequencer.playGear(volumePct, tone);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** Fades a gear tone out; a chime or a test is left alone. */
    @Override
    public void stopTone() {
        sequencer.cancelGear();
    }

    /** The test tone at a volume, on the chime's channel; a second call while it plays stops it, and a warning chime refuses it. */
    boolean previewGear(int tone, int volumePct) {
        boolean started = sequencer.previewGear(volumePct, tone);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** The test tone from the start: one that plays is stopped first (the tone sheet's tap). */
    boolean previewGearAgain(int tone, int volumePct) {
        boolean started = sequencer.previewGearAgain(volumePct, tone);
        if (sequencer.active()) {
            poll.start();
        }
        return started;
    }

    /** True while a test chime is held. */
    boolean testPlaying() {
        sequencer.poll();
        return sequencer.previewing();
    }

    /** Stops a preview; a warning chime goes on. For a screen that is leaving. */
    void stopPreview() {
        sequencer.stopPreview();
    }

    /** Fades out and stops. Safe when nothing is playing. */
    @Override
    public void cancel() {
        sequencer.cancel();
        poll.stop();
    }
}
