package com.zkerhub.link.app;

import java.util.Collections;
import java.util.List;

/** What {@link WarningEngine} answers to one event. Immutable. */
final class Output {
    enum State { OFF, PENDING, ON, FADING }

    enum Source { CAR, GPS, NONE }

    /** One chime to start: when (the evaluating event's time) and how loud, in whole percent. */
    static final class Chime {
        final long time;
        final int volume;

        Chime(long time, int volume) {
            this.time = time;
            this.volume = volume;
        }

        @Override
        public String toString() {
            return "CHIME(" + time + "," + volume + "%)";
        }
    }

    final long time;
    final State state;
    final Source source;
    /** False when the visual warning is switched off: the state is still reported, nothing should be drawn. */
    final boolean visual;
    /** At most one entry per event. */
    final List<Chime> chimes;
    /** CHIME_CANCEL: stop any chime that is playing. */
    final boolean cancel;
    /** True when this very event was dropped (earlier time or out-of-range value). */
    final boolean dropped;
    /** Dropped events so far. */
    final int droppedTotal;

    Output(long time, State state, Source source, boolean visual, List<Chime> chimes, boolean cancel,
            boolean dropped, int droppedTotal) {
        this.time = time;
        this.state = state;
        this.source = source;
        this.visual = visual;
        this.chimes = Collections.unmodifiableList(chimes);
        this.cancel = cancel;
        this.dropped = dropped;
        this.droppedTotal = droppedTotal;
    }

    @Override
    public String toString() {
        return time + " " + state + " " + source + (visual ? "" : " novisual") + " " + chimes
                + (cancel ? " CANCEL" : "") + (dropped ? " DROPPED" : "") + " d=" + droppedTotal;
    }
}
