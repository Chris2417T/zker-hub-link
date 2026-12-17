package com.zkerhub.link.app;

/**
 * One timestamped input to {@link WarningEngine}. Time is whole milliseconds and comes only from the event. Build
 * one with the static factories.
 */
final class Event {
    enum Type { CAR_SPEED, GPS_SPEED, LIMIT, GEAR, SETTINGS, MUTE, VISUAL, DISPLAY, TICK }

    enum Gear { P, R, N, D, UNKNOWN }

    final Type type;
    final long time;
    /** Km/h, for the two speed events. */
    final double speed;
    /** Km/h, for a limit event; ignored when {@link #noLimit} is set. */
    final int limit;
    /** A limit event that says "no limit known". */
    final boolean noLimit;
    /** For a limit event: the value is the OSM default. For mute, visual and display: the new on/shown state. */
    final boolean flag;
    final Gear gear;
    final Settings settings;

    private Event(Type type, long time, double speed, int limit, boolean noLimit, boolean flag, Gear gear,
            Settings settings) {
        this.type = type;
        this.time = time;
        this.speed = speed;
        this.limit = limit;
        this.noLimit = noLimit;
        this.flag = flag;
        this.gear = gear;
        this.settings = settings;
    }

    static Event carSpeed(long time, double kmh) {
        return new Event(Type.CAR_SPEED, time, kmh, 0, false, false, null, null);
    }

    static Event gpsSpeed(long time, double kmh) {
        return new Event(Type.GPS_SPEED, time, kmh, 0, false, false, null, null);
    }

    static Event limit(long time, int kmh, boolean isOsmDefault) {
        return new Event(Type.LIMIT, time, 0, kmh, false, isOsmDefault, null, null);
    }

    static Event noLimit(long time) {
        return new Event(Type.LIMIT, time, 0, 0, true, false, null, null);
    }

    static Event gear(long time, Gear gear) {
        return new Event(Type.GEAR, time, 0, 0, false, false, gear, null);
    }

    static Event settings(long time, Settings settings) {
        return new Event(Type.SETTINGS, time, 0, 0, false, false, null, settings);
    }

    static Event mute(long time, boolean muted) {
        return new Event(Type.MUTE, time, 0, 0, false, muted, null, null);
    }

    static Event visual(long time, boolean on) {
        return new Event(Type.VISUAL, time, 0, 0, false, on, null, null);
    }

    static Event display(long time, boolean shown) {
        return new Event(Type.DISPLAY, time, 0, 0, false, shown, null, null);
    }

    static Event tick(long time) {
        return new Event(Type.TICK, time, 0, 0, false, false, null, null);
    }
}
