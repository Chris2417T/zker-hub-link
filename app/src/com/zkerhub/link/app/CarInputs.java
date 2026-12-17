package com.zkerhub.link.app;

/**
 * Where the drive gets its speed, position and gear. {@link GpsInputs} gives the position and GPS speed; {@link CarFeed} gives the car's own
 * speed and gear (DECISIONS S46, S57).
 * Every callback runs on the main thread.
 */
interface CarInputs {
    /** One position fix. A value the fix does not carry is NaN. Speed is in metres per second. */
    final class Fix {
        final double lat;
        final double lon;
        final double accuracyM;
        final double speedMps;
        final double bearingDeg;

        Fix(double lat, double lon, double accuracyM, double speedMps, double bearingDeg) {
            this.lat = lat;
            this.lon = lon;
            this.accuracyM = accuracyM;
            this.speedMps = speedMps;
            this.bearingDeg = bearingDeg;
        }
    }

    interface Sink {
        void onFix(Fix fix);

        void onCarSpeed(double kmh);

        void onGear(Event.Gear gear);

        /** Every gear poll's answer, for "Show the sign in P" (S187b): P, R, N or D for a good read, unknown for a failed read or an unknown code. */
        default void onGearRead(Event.Gear gear) {
        }

        /** Why the car feed has no value ("gate", "absent" or "error"), or null when its last read worked (S57). */
        void onCarStatus(String why);

        /** The source cannot give data (no permission, no GPS). */
        void onUnavailable();
    }

    void start(Sink sink);

    void stop();
}
