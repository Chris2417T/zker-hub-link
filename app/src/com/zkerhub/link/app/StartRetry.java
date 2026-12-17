package com.zkerhub.link.app;

/**
 * One more try at the drive's start a second after Android refused it as the screen opened. A second refusal does nothing more;
 * the next resume lifts the limit. Pause cancels a waiting try, and the try runs only while the one start rule still holds.
 */
final class StartRetry implements Runnable {
    /** Starts the drive and says whether Android accepted it. */
    interface Attempt {
        boolean start();
    }

    /** Whether a start is still wanted (the rule of {@link OpenStart#startNow}). */
    interface Wanted {
        boolean now();
    }

    private final Anim.Poster poster;
    private final Anim.Delay delay;
    private final Wanted wanted;
    private final Attempt attempt;
    private boolean used;
    private boolean pending;

    StartRetry(Anim.Poster poster, Anim.Delay delay, Wanted wanted, Attempt attempt) {
        this.poster = poster;
        this.delay = delay;
        this.wanted = wanted;
        this.attempt = attempt;
    }

    /** A new resume: one retry is allowed again. */
    void resumed() {
        used = false;
    }

    /** The start was refused: wait once, then try again. */
    void refused() {
        if (!used && !pending) {
            used = true;
            pending = true;
            poster.post(this, delay);
        }
    }

    /** Pause: no try waits any more. */
    void cancel() {
        pending = false;
        poster.cancel(this);
    }

    @Override
    public void run() {
        if (!pending) {
            return;
        }
        pending = false;
        if (wanted.now()) {
            attempt.start();
        }
    }
}
