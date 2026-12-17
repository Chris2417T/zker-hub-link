package com.zkerhub.link.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.speech.tts.TextToSpeech;

/**
 * Optional Android text-to-speech spoken alert for speed cameras (A6 Phase 2, S126c item 5).
 * Default off, requires no permission, lazily initialized only on first speech request, and fails silently
 * if the head unit has no TTS engine installed. Uses the chime's configured audio channel so car media ducks smoothly.
 */
final class CameraSpeaker implements TextToSpeech.OnInitListener {
    private final Context context;
    private TextToSpeech tts;
    private boolean ready;
    private boolean failed;
    private boolean released;
    private String queuedPhrase;
    private int queuedChannel = Settings.CHANNEL_NAVIGATION;
    private Runnable onStatus;
    private static volatile String lastStatus = "";

    CameraSpeaker(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Optional listener invoked whenever TTS init or speak updates {@link #status()}. */
    void onStatus(Runnable listener) {
        onStatus = listener;
    }

    private void report(String msg) {
        lastStatus = msg;
        Runnable r = onStatus;
        if (r != null) {
            r.run();
        }
    }

    /** Human-readable status of the head unit's TTS engine after the first speak attempt. */
    static String status() {
        return lastStatus;
    }

    /** Speaks {@code phrase} using {@code channel} (navigation or warning); initializes TTS lazily on first call. */
    void speak(String phrase, int channel) {
        if (released || phrase == null || phrase.isEmpty()) {
            return;
        }
        queuedChannel = channel;
        if (tts == null) {
            queuedPhrase = phrase;
            try {
                tts = new TextToSpeech(context, this);
            } catch (RuntimeException e) {
                tts = null;
                queuedPhrase = null;
                failed = true;
                report("No text-to-speech engine found on this head unit");
            }
            return;
        }
        if (!ready) {
            queuedPhrase = phrase;
            return;
        }
        deliver(phrase, channel);
    }

    @Override
    public void onInit(int status) {
        if (released) {
            release();
            return;
        }
        if (status != TextToSpeech.SUCCESS || tts == null) {
            queuedPhrase = null;
            failed = true;
            report("Head unit has no text-to-speech engine installed");
            return;
        }
        ready = true;
        failed = false;
        report("Text-to-speech ready");
        if (queuedPhrase != null) {
            String p = queuedPhrase;
            queuedPhrase = null;
            deliver(p, queuedChannel);
        }
    }

    private void deliver(String phrase, int channel) {
        if (tts == null || !ready || released) {
            return;
        }
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(Theme.audioUsage(channel))
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            tts.setAudioAttributes(attrs);
            int res = tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "zker_cam");
            if (res == TextToSpeech.SUCCESS) {
                report("Spoke alert via head unit TTS");
            } else {
                report("Head unit TTS could not speak (no voice installed)");
            }
        } catch (RuntimeException ignored) {
            report("Text-to-speech could not play on this head unit");
        }
    }

    /** Stops any active speech without shutting down the engine. */
    void stop() {
        queuedPhrase = null;
        if (tts != null && ready) {
            try {
                tts.stop();
            } catch (RuntimeException ignored) {
                // ignore
            }
        }
    }

    /** Shuts down the TTS engine permanently; safe to call multiple times. */
    void release() {
        released = true;
        ready = false;
        queuedPhrase = null;
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (RuntimeException ignored) {
                // ignore
            }
            tts = null;
        }
    }
}
