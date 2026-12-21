package com.zkerhub.link.app;

/**
 * When a charging session starts and ends (charge-tracker C2, C5, C6; designer-02 section 3.2). Pure Java: it is fed one {@link Sample} per
 * poll and says what state the tracker is in; the service that polls, the file and the notification are elsewhere. Times are milliseconds on
 * a clock that only goes forward ({@code elapsedRealtime}); the wall clock is used only to age the stop hold, and a negative age counts as
 * zero. The tracker runs only in WAITING_FOR_PLUG (at most the wait window), PLUGGED (at most the plug wait) and TRACKING (at most the cap):
 * {@link #running} is false in every other case, and every end turns it false.
 *
 * <p>Two predicates that cannot both be true (C9): {@link #charging} (the car reports charging AND the current is above the floor) starts a
 * session on 2 reads, {@link #carSaysDone} (the car reports it is not charging) ends one on 2 reads, and only while tracking, so a done signal
 * from before the start never counts. A Stop, Exit or a finished session (FINISHED, FINISHED_FALLBACK) holds the tracker off for this plug-in:
 * the hold clears when the plug reads DISCONNECTED, the gear leaves P or after 24 hours of wall time. PLUGGED is entered only from the wait for
 * the plug (WAITING_FOR_PLUG): a plug seen with no wait running never starts anything by itself.</p>
 */
final class ChargeRules {
    enum State { OFF, WAITING_FOR_PLUG, PLUGGED, TRACKING }

    /** Why a session ended. A class of constants, not an enum: nine values would put a 9 in a UI class (the number rule). */
    static final class Reason {
        private static final java.util.List<Reason> ALL = new java.util.ArrayList<>();
        static final Reason UNPLUGGED = new Reason("UNPLUGGED");
        /** The car's own signal that charging stopped (C7). */
        static final Reason FINISHED = new Reason("FINISHED");
        /** The A under 0.5 fallback (C6.C, C7). */
        static final Reason FINISHED_FALLBACK = new Reason("FINISHED_FALLBACK");
        static final Reason LOST_READINGS = new Reason("LOST_READINGS");
        static final Reason DRIVEN_OFF = new Reason("DRIVEN_OFF");
        static final Reason STOPPED = new Reason("STOPPED");
        static final Reason EXIT = new Reason("EXIT");
        static final Reason TURNED_OFF = new Reason("TURNED_OFF");
        static final Reason TIME_CAP = new Reason("TIME_CAP");
        private final String name;

        private Reason(String name) {
            this.name = name;
            ALL.add(this);
        }

        String name() {
            return name;
        }

        static java.util.List<Reason> values() {
            return ALL;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** Plug state, battery state and whether the gear is P, as read; UNKNOWN when the read failed. */
    enum Plug { UNKNOWN, CONNECTED, DISCONNECTED }

    enum Battery { UNKNOWN, CHARGING, OTHER }

    /** The charging or discharging status: IDLE is a candidate for "the car stopped charging" (UNVERIFIED, C7). */
    enum Status { UNKNOWN, ACTIVE, IDLE }

    enum Park { UNKNOWN, PARKED, MOVING }

    /** One poll. {@code amps} is NaN when it could not be read. */
    static final class Sample {
        final long t;
        final long wall;
        final Plug plug;
        final Battery battery;
        final double amps;
        final Park park;
        final Status status;

        Sample(long t, long wall, Plug plug, Battery battery, double amps, Park park) {
            this(t, wall, plug, battery, amps, park, Status.UNKNOWN);
        }

        Sample(long t, long wall, Plug plug, Battery battery, double amps, Park park, Status status) {
            this.status = status;
            this.t = t;
            this.wall = wall;
            this.plug = plug;
            this.battery = battery;
            this.amps = ChargeMath.amps(amps);
            this.park = park;
        }

        /** True when at least one of the plug state and the current could be read. */
        boolean good() {
            return plug != Plug.UNKNOWN || !Double.isNaN(amps);
        }
    }

    /** What a call did: the state after it, and the reason when it ended a recorded session. */
    static final class Out {
        final State state;
        final Reason ended;
        final boolean started;

        Out(State state, Reason ended, boolean started) {
            this.state = state;
            this.ended = ended;
            this.started = started;
        }
    }

    /** The user's settings (C5). Zero means Off. */
    static final class Config {
        boolean enabled = true;
        long waitMs = Theme.CHARGE_WAIT_DEFAULT_MS;
        long plugWaitMs = Theme.CHARGE_PLUG_WAIT_DEFAULT_MS;

        /** The wait for the plug after parking, in whole minutes: 0 is Off, at most the Theme limit (30). */
        void waitMinutes(long minutes) {
            waitMs = Math.max(0, Math.min(minutes * Theme.CHARGE_MINUTE_MS, Theme.CHARGE_WAIT_MAX_MS));
        }

        /** The wait for current while plugged, in whole hours: 0 is Off, at most the Theme limit (24). */
        void plugHours(long hours) {
            plugWaitMs = Math.max(0, Math.min(hours * Theme.CHARGE_HOUR_MS, Theme.CHARGE_PLUG_WAIT_MAX_MS));
        }
    }

    private final Config config;
    private State state = State.OFF;
    private long waitStart;
    private long plugSince;
    private long trackStart;
    private long lastGood;
    private long lowSince;
    private boolean low;
    private int chargingReads;
    private int unpluggedReads;
    private int doneReads;
    private int notPReads;
    private boolean held;
    private long holdWall;
    private String holdReason;

    ChargeRules(Config config) {
        this.config = config;
    }

    State state() {
        return state;
    }

    boolean running() {
        return state != State.OFF;
    }

    boolean held() {
        return held;
    }

    long holdWall() {
        return holdWall;
    }

    String holdReason() {
        return held ? holdReason : null;
    }

    /** True when the hold reason came from a charge that finished normally (F7). */
    static boolean isFinishedHold(String reason) {
        return Reason.FINISHED.name().equals(reason) || Reason.FINISHED_FALLBACK.name().equals(reason);
    }

    /** Restores a hold stored by an earlier process (legacy hold with no reason). */
    void restoreHold(long wall) {
        restoreHold(wall, null);
    }

    /** Restores a hold and its reason stored by an earlier process. */
    void restoreHold(long wall, String reason) {
        held = true;
        holdWall = wall;
        holdReason = reason;
    }

    /** The car says it is charging: the battery state is CHARGING or the charging status is active (both UNVERIFIED as end signals, measured as start signals). */
    private static boolean carReportsCharging(Sample s) {
        return s.battery == Battery.CHARGING || s.status == Status.ACTIVE;
    }

    /** The one test for "the car is charging", for every state: plugged, the car reports charging, and the current is above the floor. */
    static boolean charging(Sample s) {
        return s.plug == Plug.CONNECTED && carReportsCharging(s) && s.amps > Theme.CHARGE_MIN_AMPS;
    }

    /**
     * The car's own word that charging has stopped (C7): the battery state left CHARGING or the status went idle, with no report of charging.
     * Which of the two the 7X gives at the end of a charge is UNVERIFIED, so both are candidates behind this one predicate; the probe settles it.
     * Never true together with {@link #charging}: a sample that reports charging is not a done signal, whatever the other signal says.
     */
    static boolean carSaysDone(Sample s) {
        return s.plug == Plug.CONNECTED && !carReportsCharging(s) && (s.battery == Battery.OTHER || s.status == Status.IDLE);
    }

    /** The process died and the session carries on (X9, C9): tracking again with its own age, so the 24 h cap counts from the session's start. */
    void resumeTracking(long t, long ageMs) {
        state = State.TRACKING;
        trackStart = t - ageMs;
        lastGood = t;
        resetCounts();
    }

    /** The screen went off in P and the wait is on: starts WAITING_FOR_PLUG. Does nothing when off, held, running or the wait is Off. */
    void beginWait(long t) {
        if (!config.enabled || held || state != State.OFF || config.waitMs <= 0) {
            return;
        }
        state = State.WAITING_FOR_PLUG;
        waitStart = t;
        resetCounts();
    }

    /** A Stop, Exit or switch-off. Stop and Exit hold the tracker off for this plug-in. */
    Out end(Reason reason, long wall) {
        boolean recorded = state == State.TRACKING;
        if (reason == Reason.STOPPED || reason == Reason.EXIT) {
            held = true;
            holdWall = wall;
            holdReason = reason.name();
        }
        state = State.OFF;
        resetCounts();
        return new Out(state, recorded ? reason : null, false);
    }

    /** One poll. */
    Out step(Sample s) {
        updateHold(s);
        if (!config.enabled) {
            return end(Reason.TURNED_OFF, s.wall);
        }
        if (s.plug == Plug.DISCONNECTED) {
            unpluggedReads++;
        } else if (s.plug == Plug.CONNECTED) {
            unpluggedReads = 0;
        }
        chargingReads = charging(s) ? chargingReads + 1 : 0;
        doneReads = state == State.TRACKING && carSaysDone(s) ? doneReads + 1 : 0;
        notPReads = s.park == Park.MOVING ? notPReads + 1 : s.park == Park.PARKED ? 0 : notPReads;
        switch (state) {
            case OFF:
                return held ? off() : fromIdle(s, false);
            case WAITING_FOR_PLUG:
                if (config.waitMs <= 0 || s.t - waitStart >= config.waitMs || notPReads >= Theme.CHARGE_END_READS) {
                    state = State.OFF;
                    return off();
                }
                return fromIdle(s, true);
            case PLUGGED:
                return plugged(s);
            default:
                return tracking(s);
        }
    }

    private Out off() {
        return new Out(State.OFF, null, false);
    }

    /** OFF or WAITING_FOR_PLUG: two charging reads start a session; a plug without charging waits only while the plug window runs. */
    private Out fromIdle(Sample s, boolean waiting) {
        if (chargingReads >= Theme.CHARGE_START_READS) {
            return startTracking(s);
        }
        if (waiting && s.plug == Plug.CONNECTED) {
            state = State.PLUGGED;
            plugSince = s.t;
            return new Out(state, null, false);
        }
        return new Out(state, null, false);
    }

    private Out plugged(Sample s) {
        if (notPReads >= Theme.CHARGE_END_READS) {
            state = State.OFF;
            return off();
        }
        if (chargingReads >= Theme.CHARGE_START_READS) {
            return startTracking(s);
        }
        if (unpluggedReads >= Theme.CHARGE_END_READS) {
            state = State.OFF;
            return off();
        }
        long limit = config.plugWaitMs > 0 ? config.plugWaitMs : Theme.CHARGE_PLUG_OFF_MS;
        if (s.t - plugSince >= limit) {
            state = State.OFF;
            return off();
        }
        return new Out(state, null, false);
    }

    private Out startTracking(Sample s) {
        state = State.TRACKING;
        trackStart = s.t;
        lastGood = s.t;
        low = false;
        doneReads = 0;
        return new Out(state, null, true);
    }

    private Out tracking(Sample s) {
        // The fresh read comes first: a long suspend then a good read is a gap, not lost readings
        if (s.good()) {
            lastGood = s.t;
        } else if (s.t - lastGood >= Theme.CHARGE_LOST_MS) {
            return finish(Reason.LOST_READINGS, s.wall);
        }
        if (unpluggedReads >= Theme.CHARGE_END_READS) {
            return finish(Reason.UNPLUGGED, s.wall);
        }
        if (notPReads >= Theme.CHARGE_END_READS) {
            return finish(Reason.DRIVEN_OFF, s.wall);
        }
        if (s.t - trackStart >= Theme.CHARGE_CAP_MS) {
            return finish(Reason.TIME_CAP, s.wall);
        }
        if (doneReads >= Theme.CHARGE_END_READS) {
            return finish(Reason.FINISHED, s.wall);   // the car's own signal
        }
        if (!Double.isNaN(s.amps)) {
            if (s.amps < Theme.CHARGE_MIN_AMPS) {
                if (!low) {
                    low = true;
                    lowSince = s.t;
                }
            } else {
                low = false;
            }
        }
        // The fallback (C6.C, C7): only a current under the floor counts, never a car that still reports charging with current
        if (low && s.t - lowSince >= Theme.CHARGE_DONE_MS) {
            return finish(Reason.FINISHED_FALLBACK, s.wall);
        }
        return new Out(state, null, false);
    }

    /** Ends a session. A finished one holds the tracker off for this plug-in (C9), so the same charge is not started again. */
    private Out finish(Reason reason, long wall) {
        if (reason == Reason.FINISHED || reason == Reason.FINISHED_FALLBACK) {
            held = true;
            holdWall = wall;
            holdReason = reason.name();
        }
        state = State.OFF;
        resetCounts();
        return new Out(state, reason, false);
    }

    private void resetCounts() {
        chargingReads = 0;
        unpluggedReads = 0;
        doneReads = 0;
        notPReads = 0;
        low = false;
    }

    /** The hold clears on a DISCONNECTED read, the gear leaving P, or 24 hours of wall time (a clock gone back counts as zero age). */
    private void updateHold(Sample s) {
        if (!held) {
            return;
        }
        long age = Math.max(0, s.wall - holdWall);
        if (s.plug == Plug.DISCONNECTED || s.park == Park.MOVING || age >= Theme.CHARGE_HOLD_MS) {
            held = false;
            holdWall = 0;
            holdReason = null;
        }
    }
}
