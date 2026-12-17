package com.zkerhub.link.app;

/**
 * One sound's audio focus (gear-tones G11a): asked for once when its track starts and given back once when it ends. Each instance
 * asks through {@link Audio} for a focus client of its own, so a gear tone giving its focus back can never take the focus of a warning
 * chime that began meanwhile (the platform treats requests with no listener as one client). Pure Java, so a test can model the
 * clients.
 */
final class ChimeFocus {
    /** The platform side: {@code request} makes a new focus client and returns its token; {@code abandon} gives that token back. */
    interface Audio {
        Object request(int channel);

        void abandon(Object token);
    }

    private final Audio audio;
    private Object token;

    ChimeFocus(Audio audio) {
        this.audio = audio;
    }

    void request(int channel) {
        if (token == null) {
            token = audio.request(channel);
        }
    }

    /** Safe to call twice: the second call gives back nothing. */
    void abandon() {
        if (token != null) {
            Object t = token;
            token = null;
            audio.abandon(t);
        }
    }
}
