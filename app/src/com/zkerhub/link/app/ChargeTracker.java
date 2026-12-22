package com.zkerhub.link.app;

import java.io.File;

/**
 * One charging session end to end (charge-tracker E3b): {@link ChargeRules} says the state, {@link ChargeReader} reads the car, {@link ChargeLog}
 * keeps the file and the summary, {@link ChargeStore} keeps the settings and the stop hold. Pure Java: the clock, the car and the folder are the
 * caller's, so the tests run it with a fake clock and a script. The service calls {@link #begin} once, {@link #poll} on its tick and
 * {@link #stop} when it ends; {@link #alive} says whether it should go on. Reads are every tick while tracking or checking and every
 * {@link Theme#CHARGE_SLOW_MS} while waiting for the plug or for current. A session that starts from nothing (no wait was running) is marked late.
 */
final class ChargeTracker {
    /** The two clocks: milliseconds that only go forward, and the wall time. */
    interface Clock {
        long elapsed();

        long wall();
    }

    /** Who asked for the service (C16): the drive at screen off, the drive's watch, a screen opening. */
    static final int HANDOVER = 0;
    static final int WATCH = 1;
    static final int OPEN = 2;

    private final ChargeReader.Source source;
    private final Clock clock;
    private final ChargeStore store;
    private final File dir;
    private final ChargeLog log;
    private final ChargeRules.Config config = new ChargeRules.Config();
    private final ChargeRules rules = new ChargeRules(config);
    private ChargeLog.Session session;
    private ChargeLog.Trace head;
    private ChargeReader.Reading last;
    private long lastRead;
    private boolean readOnce;
    private long lastExtras;
    private boolean extrasOnce;
    private long checkUntil;
    private long lastNote;
    private boolean noted;
    private ChargeRules.State notedState = ChargeRules.State.OFF;
    private long waitStart;
    private boolean firstGood;
    private boolean alreadyCharging;
    private boolean awaySeen;
    private long tripUntil;

    ChargeTracker(ChargeReader.Source source, Clock clock, ChargeStore store, File dir) {
        this.source = source;
        this.clock = clock;
        this.store = store;
        this.dir = dir;
        this.log = new ChargeLog(dir, store);
    }

    ChargeRules.State state() {
        return rules.state();
    }

    ChargeLog log() {
        return log;
    }

    private void loadConfig() {
        config.enabled = store.enabled();
        config.waitMinutes(store.waitMinutes());
        config.plugHours(store.plugHours());
    }

    /**
     * The service starts for {@code origin}. A HANDOVER (screen off, drive ending) runs the wait for the plug when the car is in P. A WATCH or OPEN
     * is a one-shot check; a session it starts is late when the car was already charging at the first good reading of this process and none of its
     * readings, nor {@link #seenAway}, saw it unplugged or driving since (CP19). Returns false when there is nothing to do:
     * off, held (nothing shows while the hold is on), moving at a hand-over, or nothing to watch.
     */
    boolean begin(int origin) {
        loadConfig();
        long t = clock.elapsed();
        long wall = clock.wall();
        ChargeReader.Reading r = ChargeReader.read(source, t, wall, true);
        if (store.holdWall() > 0) {
            rules.restoreHold(store.holdWall(), store.holdReason());
        }
        ChargeLog.Recovery rec = log.recover(wall, ChargeRules.charging(r.sample));
        log.fillOld();
        log.resumeTrim();
        if (rec.resume != null) {
            session = rec.resume;
            head = log.read(log.traceFile(session.start()));
            tripAttempt(t, wall, true);
            rules.resumeTracking(t, session.ageMs());
            publishLive();
            last = r;
            lastRead = t;
            readOnce = true;
            return true;
        }
        if (!config.enabled || origin == HANDOVER && r.sample.park != ChargeRules.Park.PARKED) {
            return false;
        }
        checkUntil = t + Theme.CHARGE_CHECK_MS;
        boolean stepped = false;
        if (origin == HANDOVER && rules.held()) {
            // A stale hold is cleared by this read first, so it no longer blocks the plug wait (C17 A5)
            handle(r, t, wall);
            stepped = true;
        }
        if (origin == HANDOVER && !rules.held()) {
            waitStart = t;
            rules.beginWait(t);
        }
        if (!stepped || rules.state() == ChargeRules.State.WAITING_FOR_PLUG) {
            handle(r, t, wall);
        }
        if (rules.held()) {
            checkUntil = 0;
            return false;
        }
        return alive();
    }

    /** True while the rules are out of OFF: the service shows its notification only then (C16). */
    boolean visible() {
        return rules.running();
    }

    /** A second start while the service runs: a hand-over after a one-shot check began the plug wait now. */
    void again(int origin) {
        long t = clock.elapsed();
        if (origin == HANDOVER && rules.state() == ChargeRules.State.OFF) {
            loadConfig();
            ChargeReader.Reading r = ChargeReader.read(source, t, clock.wall(), true);
            if (r.sample.park == ChargeRules.Park.PARKED) {
                waitStart = t;
                rules.beginWait(t);
                handle(r, t, clock.wall());
            }
        }
    }

    /** True while the service should keep running: a state other than OFF, or the one-shot check still open. */
    boolean alive() {
        return rules.running() || clock.elapsed() < checkUntil;
    }

    private long period() {
        boolean fast = rules.state() == ChargeRules.State.TRACKING || clock.elapsed() < checkUntil;
        return fast ? Theme.CHARGE_POLL_MS : Theme.CHARGE_SLOW_MS;
    }

    /** One tick of the service: reads when due and applies it. Returns {@link #alive}. */
    boolean poll() {
        long t = clock.elapsed();
        if (readOnce && t - lastRead < period() - Theme.CHARGE_SLACK_MS) {
            return alive();
        }
        loadConfig();
        boolean extras = !extrasOnce || t - lastExtras >= Theme.CHARGE_STATE_MS - Theme.CHARGE_SLACK_MS
                || rules.state() != ChargeRules.State.TRACKING;
        ChargeReader.Reading r = ChargeReader.read(source, t, clock.wall(), extras);
        if (extras) {
            extrasOnce = true;
            lastExtras = t;
        }
        handle(r, t, clock.wall());
        return alive();
    }

    /**
     * Says the car was seen driving or unplugged (CP19): a session that starts after this is not late. The tracker also notes it from its own readings;
     * the drive service, which reads the gear and the plug without this tracker running, calls it.
     */
    void seenAway() {
        awaySeen = true;
    }

    private void handle(ChargeReader.Reading r, long t, long wall) {
        last = r;
        lastRead = t;
        readOnce = true;
        ChargeRules.State before = rules.state();
        boolean good = r.sample.plug != ChargeRules.Plug.UNKNOWN;
        if (good && !firstGood) {
            firstGood = true;
            alreadyCharging = ChargeRules.charging(r.sample);
        } else if (good && (r.sample.plug == ChargeRules.Plug.DISCONNECTED || r.sample.park == ChargeRules.Park.MOVING)) {
            awaySeen = true;
        }
        ChargeRules.Out out = rules.step(r.sample);
        if (out.started) {
            // late (CP19): already charging at the first good reading of this process, and nothing in it saw the car unplugged or driving since
            open(r, t, wall, alreadyCharging && !awaySeen && before == ChargeRules.State.OFF);
        } else if (session != null && out.ended == null) {
            tripAttempt(t, wall, false);
        }
        if (out.ended != null) {
            close(out.ended);
        } else if (session != null && rules.state() == ChargeRules.State.TRACKING) {
            if (session.add(t, r.volts, r.amps, r.kw, r.soc, r.targetSoc)) {
                publishLive();
            }
            if (!ChargeReader.NONE.equals(r.percent)) {
                session.state(t, r.plug, r.battery, r.status, r.percent, r.energy);
            }
        }
        syncHold();
    }

    private void open(ChargeReader.Reading r, long t, long wall, boolean late) {
        ChargeTrip.takeCapacity(source, store);
        double capacity = ChargeTrip.sizeInUse(store);
        String capSource = ChargeTrip.sourceInUse(store);
        session = log.open(wall, r.plugType, late, capacity, capSource);
        head = new ChargeLog.Trace();
        head.start = wall;
        head.plug = r.plugType;
        head.late = late;
        head.capacity = capacity;
        head.capSource = capSource;
        checkUntil = 0;
        tripAttempt(t, wall, true);
        publishLive();
    }

    /** Publishes an immutable snapshot of the open trace to memory so the live screen sees new readings between 30 s flushes (F1). */
    private void publishLive() {
        if (session == null || head == null) {
            ChargeLive.clearTrace(dir);
            return;
        }
        ChargeLog.Trace snap = new ChargeLog.Trace();
        snap.start = head.start;
        snap.plug = head.plug;
        snap.late = head.late;
        snap.capacity = head.capacity;
        snap.capSource = head.capSource;
        snap.points.addAll(session.points());
        snap.states.addAll(head.states);
        snap.endMs = session.ageMs();
        ChargeLive.setTrace(dir, snap);
    }

    /**
     * Gives the open session the Trip 2 figures the car has (CP29): read at the session's start, kept in the session's pending figures, which survive
     * a kill. A figure the car does not give yet is read again for {@link Theme#CHARGE_TRIP_RETRY_MS}, each one taken as soon as the car gives it and
     * never replaced. A resumed session that already has figures never reads again.
     */
    private void tripAttempt(long t, long wall, boolean first) {
        ChargeSessions.Pending pending = store.pending();
        if (pending == null || session == null) {
            return;
        }
        if (first) {
            tripUntil = t + Theme.CHARGE_TRIP_RETRY_MS;
        }
        ChargeSessions.Trip trip = pending.trip(session.start());
        if (tripUntil == 0 || first && trip != null || t > tripUntil) {
            tripUntil = 0;
            return;
        }
        ChargeTrip.takeCapacity(source, store);
        ChargeTrip.Reading r = ChargeTrip.read(source);
        trip = trip == null ? new ChargeSessions.Trip() : trip;
        trip.kwh = Double.isNaN(trip.kwh) ? r.energyKwh() : trip.kwh;
        trip.avg = Double.isNaN(trip.avg) ? r.averageKwhPer100() : trip.avg;
        trip.speed = Double.isNaN(trip.speed) ? r.speedKmh() : trip.speed;
        trip.seconds = Double.isNaN(trip.seconds) ? r.timeSeconds() : trip.seconds;
        trip.motionKwh = Double.isNaN(trip.motionKwh) ? r.motionKwh() : trip.motionKwh;
        double car = r.distanceKm();
        // The car's distance replaces a worked-out one, never the reverse (CP40)
        if (!trip.kmReal && !Double.isNaN(car)) {
            trip.km = car;
            trip.kmReal = true;
        }
        boolean any = !Double.isNaN(trip.kwh) || !Double.isNaN(trip.avg) || !Double.isNaN(trip.speed) || !Double.isNaN(trip.seconds)
                || !Double.isNaN(trip.motionKwh) || trip.kmReal;
        if (any) {
            if (!trip.kmReal) {
                ChargeTrip.Distance distance = ChargeTrip.distance(trip.motionKwh, trip.avg, trip.speed, trip.seconds);
                trip.km = distance == null ? Double.NaN : distance.km;
            }
            pending.setTrip(session.start(), trip);
        }
        // A missing distance alone counts as not whole, so the retry goes on
        boolean whole = trip.kmReal && !Double.isNaN(trip.kwh) && !Double.isNaN(trip.avg) && !Double.isNaN(trip.speed) && !Double.isNaN(trip.seconds)
                && !Double.isNaN(trip.motionKwh);
        if (whole) {
            tripUntil = 0;
        }
    }

    private void close(ChargeRules.Reason reason) {
        checkUntil = 0;
        if (session == null) {
            return;
        }
        session.close(reason.name());
        head.points.clear();
        head.points.addAll(session.points());
        head.endMs = session.ageMs();
        log.recordClosed(ChargeLog.summarise(head, reason.name()));
        tripUntil = 0;
        session = null;
        head = null;
        ChargeLive.clearTrace(dir);
    }

    private void syncHold() {
        long stored = store.holdWall();
        String storedReason = store.holdReason();
        if (rules.held()) {
            String reason = rules.holdReason();
            boolean sameReason = reason == null ? storedReason == null : reason.equals(storedReason);
            if (stored != rules.holdWall() || !sameReason) {
                store.setHold(rules.holdWall(), reason);
            }
        } else if (stored != 0 || storedReason != null) {
            store.setHold(0, null);
        }
    }

    /** The service ends from outside (Stop, Exit, the setting off): the open session is closed with the reason, and Stop and Exit hold the tracker off. */
    void stop(ChargeRules.Reason reason) {
        ChargeRules.Out out = rules.end(reason, clock.wall());
        if (out.ended != null) {
            close(out.ended);
        }
        ChargeLive.clearTrace(dir);
        syncHold();
    }

    /** True when the notification should be posted again: the state changed, or {@link Theme#CHARGE_NOTE_MS} passed. */
    boolean noteDue() {
        long t = clock.elapsed();
        if (!noted || notedState != rules.state() || t - lastNote >= Theme.CHARGE_NOTE_MS) {
            noted = true;
            notedState = rules.state();
            lastNote = t;
            return true;
        }
        return false;
    }

    private static String tenths(double v) {
        return String.valueOf(Math.round(v * Theme.CHARGE_TEN) / Theme.CHARGE_TEN);
    }

    private static String span(long ms) {
        long minutes = ms / Theme.CHARGE_MINUTE_MS;
        long hours = minutes / (Theme.CHARGE_HOUR_MS / Theme.CHARGE_MINUTE_MS);
        long rest = minutes % (Theme.CHARGE_HOUR_MS / Theme.CHARGE_MINUTE_MS);
        return hours > 0 ? hours + " h " + rest + " min" : rest + " min";
    }

    /** The notification's title and text. */
    String[] note() {
        long t = clock.elapsed();
        ChargeRules.State state = rules.state();
        if (state == ChargeRules.State.TRACKING) {
            String power = last == null || Double.isNaN(last.kw) ? "no power reading" : tenths(last.kw) + " kW";
            String age = session == null ? "" : " · " + span(session.ageMs());
            String kwh = session == null ? "" : tenths(ChargeMath.energy(session.points()).kwh) + " kWh in";
            String saved = log.saveFailed() ? " · Not saved: storage" : "";
            return new String[] {"Charging tracker · " + power + age, kwh + saved};
        }
        if (state == ChargeRules.State.WAITING_FOR_PLUG) {
            long left = Math.max(0, config.waitMs - (t - waitStart));
            return new String[] {"Charging tracker", "Waiting for the plug · " + span(left) + " left"};
        }
        if (state == ChargeRules.State.PLUGGED) {
            return new String[] {"Charging tracker", "Plugged, waiting for charge"};
        }
        return new String[] {"Charging tracker", "Checking the car"};
    }
}
