package com.zkerhub.link.app;

/**
 * The car's Trip 2 figures for the charging page (charge-page CP13, CP17, CP21, CP29). Read only, through {@link ChargeReader.Source}: energy
 * (kWh) and average use (kWh/100 km) as floats, distance (0.1 km), average speed (0.1 km/h) and time (s) as whole numbers, and the energy used while
 * driving (kWh, a sensor). Plain Java: the source is the caller's.
 *
 * <p>A {@link Reading} keeps the raw numbers. A value the car does not give (255, or the smallest float, 1.4E-45) is missing, never 0; a 0 the car
 * does give is a figure. The car gives the distance (CP40); only when it gives none is it worked out, as the motion energy over the average use (CP21),
 * else the average speed times the time, and marked as calculated.</p>
 */
final class ChargeTrip {
    private ChargeTrip() {
    }

    private static int id(int high, int low) {
        return high << 24 | low;
    }

    private static final int ENERGY = id(0x00, 0x7060);
    private static final int AVERAGE = id(0x00, 0xF004);
    private static final int SPEED = id(0x00, 0x7042);
    private static final int TIME = id(0x00, 0x7041);
    private static final int DISTANCE = id(0x00, 0x7040);
    private static final int MOTION = id(0x00, 0x103200);
    /** The car's battery size figure (CP32): a float in area 0 on the Trip 2 link. */
    private static final int CAPACITY = id(0x00, 0x9083);

    /** What the car answers when it has no value: a whole 255, and the smallest float (which the lowest believed figure rules out). */
    private static final double NO_VALUE = 255;
    private static final double SPEED_PER_KMH = 10;
    private static final double MAX_KMH = 250;
    private static final double MAX_KWH = 1000;
    private static final double MIN_FIGURE = 0.1;
    private static final double MAX_AVERAGE = 100;
    private static final double MAX_HOURS = 1000;
    private static final double SECONDS_PER_HOUR = Theme.CHARGE_HOUR_MS / Theme.CHARGE_SECOND_MS;
    private static final double PER_100 = 100;

    /** The distance of Trip 2 worked out from its figures; {@link #calculated} is always true: it is only used when the car gives none. */
    static final class Distance {
        final double km;
        final boolean calculated = true;

        Distance(double km) {
            this.km = km;
        }
    }

    /** One look at Trip 2. A raw value that was not a number is NaN. */
    static final class Reading {
        final double rawEnergy;
        final double rawAverage;
        final double rawSpeed;
        final double rawTime;
        final double rawMotion;
        final double rawDistance;

        Reading(double rawEnergy, double rawAverage, double rawSpeed, double rawTime, double rawMotion) {
            this(rawEnergy, rawAverage, rawSpeed, rawTime, rawMotion, Double.NaN);
        }

        Reading(double rawEnergy, double rawAverage, double rawSpeed, double rawTime, double rawMotion, double rawDistance) {
            this.rawDistance = rawDistance;
            this.rawEnergy = rawEnergy;
            this.rawAverage = rawAverage;
            this.rawSpeed = rawSpeed;
            this.rawTime = rawTime;
            this.rawMotion = rawMotion;
        }

        /** Energy in kWh, or NaN when the car gave none or one that cannot be (a 0, or from 0.1 to under 1000, and not 255). */
        double energyKwh() {
            return inside(rawEnergy, MIN_FIGURE, MAX_KWH);
        }

        /** Average use in kWh/100 km, or NaN (a 0, or from 0.1 to under 100, and not 255). */
        double averageKwhPer100() {
            return inside(rawAverage, MIN_FIGURE, MAX_AVERAGE);
        }

        /** Average speed in km/h, or NaN (a 0, or above 0 up to 250 km/h; the car counts in 0.1 km/h, whole numbers). */
        double speedKmh() {
            return inside(rawSpeed, 1, MAX_KMH * SPEED_PER_KMH + 1) / SPEED_PER_KMH;
        }

        /** Time in seconds, or NaN (a 0, or above 0 to under 1000 h). */
        double timeSeconds() {
            return inside(rawTime, 1, MAX_HOURS * SECONDS_PER_HOUR);
        }

        /** The car's distance in km (CP40): the whole number counts 0.1 km, a 0 is a figure, 255 and a missing answer are NaN. */
        double distanceKm() {
            return inside(rawDistance, 1, MAX_KMH * SPEED_PER_KMH * MAX_HOURS) / SPEED_PER_KMH;
        }

        /** Energy used while driving in kWh (CP21), or NaN (the same range as the energy). */
        double motionKwh() {
            return inside(rawMotion, MIN_FIGURE, MAX_KWH);
        }

        /**
         * The distance worked out (CP21): the energy used while driving over the average use, which counts driving only; when that energy is
         * missing, the average speed times the time; null when neither can be, never 0 for a missing figure.
         */
        Distance distance() {
            return ChargeTrip.distance(motionKwh(), averageKwhPer100(), speedKmh(), timeSeconds());
        }

        /** True when at least one of the five figures passes its check. */
        boolean hasFigures() {
            return !Double.isNaN(energyKwh()) || !Double.isNaN(motionKwh()) || !Double.isNaN(averageKwhPer100()) || !Double.isNaN(speedKmh()) || !Double.isNaN(timeSeconds());
        }
    }

    /**
     * The one distance (CP21, N9), from figures already checked: the energy used while driving over the average use, else the average speed times the
     * time; null when neither can be worked out. A figure that is missing, or not above 0, is no figure: never a 0 or an infinite distance.
     */
    static Distance distance(double motionKwh, double averageKwhPer100, double speedKmh, double seconds) {
        if (motionKwh > 0 && averageKwhPer100 > 0) {
            return new Distance(motionKwh / averageKwhPer100 * PER_100);
        }
        if (speedKmh > 0 && seconds > 0) {
            return new Distance(speedKmh * seconds / SECONDS_PER_HOUR);
        }
        return null;
    }

    /** A 0, or a value from {@code low} up to, not including, {@code above}, and not the car's 255, else NaN. */
    private static double inside(double raw, double low, double above) {
        if (Double.isNaN(raw) || raw == NO_VALUE || raw != 0 && (raw < low || raw >= above)) {
            return Double.NaN;
        }
        return raw;
    }

    /** A car text as a number; an error text (it starts with "!"), anything that is not a number and an infinite value are NaN. */
    static double number(String text) {
        if (text == null || text.startsWith("!")) {
            return Double.NaN;
        }
        try {
            double v = Double.parseDouble(text.trim());
            return Double.isInfinite(v) ? Double.NaN : v;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** One read of the car. Never throws; a failed read leaves that value missing. */
    static Reading read(ChargeReader.Source source) {
        return new Reading(number(source.readFloat(ENERGY)), number(source.readFloat(AVERAGE)), number(source.read(SPEED)), number(source.read(TIME)),
                number(source.read(MOTION)), number(source.read(DISTANCE)));
    }

    /** The car's battery size figure as the car gave it, or NaN when the read failed or the car has none (255, the smallest float, a 0 or less). */
    static double readCapacityRaw(ChargeReader.Source source) {
        double raw;
        try {
            raw = number(source.readFloat(CAPACITY));
        } catch (RuntimeException e) {
            return Double.NaN;
        }
        return Double.isNaN(raw) || raw == NO_VALUE || raw < MIN_FIGURE ? Double.NaN : raw;
    }

    /** The car's battery size in kWh (CP34): a raw from 140 to 155 amp-hours times the pack's volts, to one decimal; any other value, or none, is NaN. */
    static double carKwh(double raw) {
        return raw >= Theme.CHARGE_CAR_RAW_MIN && raw <= Theme.CHARGE_CAR_RAW_MAX ? Math.round(raw * Theme.CHARGE_PACK_VOLTS / 100) / 10.0 : Double.NaN;
    }

    /**
     * Reads the car's size when no usable one is stored: a stored raw that gives a size is settled and never read over; any other stored raw is replaced
     * by a new reading that gives a size. A failed, empty or unusable answer never replaces a stored value.
     */
    static void takeCapacity(ChargeReader.Source source, ChargeStore store) {
        double stored = store.carCapacityRaw();
        if (!Double.isNaN(carKwh(stored))) {
            return;
        }
        double raw = readCapacityRaw(source);
        if (!Double.isNaN(raw) && (Double.isNaN(stored) || !Double.isNaN(carKwh(raw)))) {
            store.setCarCapacityRaw(raw);
        }
    }

    /** {@link #takeCapacity(ChargeReader.Source, ChargeStore)} through the car's own door: the page calls this while it is open. */
    static void takeCapacity(ChargeStore store) {
        takeCapacity(ChargeReader.real(), store);
    }

    /** The battery size in use today (CP32): the typed one while its switch is on, else the car's, else NaN. */
    static double sizeInUse(ChargeStore store) {
        if (store.capacityTyped() && store.capacityKwh() > 0) {
            return store.capacityKwh();
        }
        return carKwh(store.carCapacityRaw());
    }

    /** Where {@link #sizeInUse} comes from: "typed", "car" or "none". */
    static String sourceInUse(ChargeStore store) {
        return store.capacityTyped() && store.capacityKwh() > 0 ? "typed" : Double.isNaN(carKwh(store.carCapacityRaw())) ? "none" : "car";
    }

    /** The raw figure as the page words it: a whole number without its ".0". */
    static String rawText(double raw) {
        return raw == Math.rint(raw) ? Long.toString((long) raw) : Double.toString(raw);
    }

}
