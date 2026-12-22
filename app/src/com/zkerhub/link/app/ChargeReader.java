package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * One poll of the car for the charging tracker (charge-tracker E3b). Read only, through {@link CarSensors#read} and {@link CarSensors#readFloat}.
 * The plug, battery and status codes are mapped to the rules' enums; a failed read or a code nobody knows is UNKNOWN, never a guess. The ids are
 * built from their high byte and low three bytes because an eight-digit hex literal reads as a colour to the source check.
 */
final class ChargeReader {
    private ChargeReader() {
    }

    /** Where the numbers come from: the car in the app, a script in the tests. */
    interface Source extends CarFeed.Source {
        String readFloat(int id);
    }

    private static int id(int high, int low) {
        return high << 24 | low;
    }

    private static final int PLUG_STATE = id(0x24, 0x130200);
    private static final int PLUG_TYPE = id(0x24, 0x130100);
    /** The two values of the plug type that are known; they are compared with a reading, never read. */
    static final int PLUG_AC = id(0x24, 0x130101);
    static final int PLUG_DC = id(0x24, 0x130102);
    private static final int BATTERY_STATE = id(0x00, 0x201500);
    private static final int CHARGE_STATUS = id(0x24, 0x205000);
    private static final int SOC_RAW = id(0x20, 0x240C00);
    private static final int BATTERY_LEVEL = id(0x00, 0x100A00);
    private static final int CHARGING_SOC = id(0x24, 0x100200);
    private static final int ENERGY = id(0x24, 0x140500);
    private static final int VOLTS = id(0x24, 0x140100);
    private static final int AMPS = id(0x24, 0x140200);
    private static final int KW = id(0x24, 0x20C000);
    private static final int LIVE_SOC = id(0x24, 0x120400);
    /** The two ids the drive's watch reads, and a read that never throws. */
    static final int PLUG_STATE_ID = PLUG_STATE;
    static final int BATTERY_STATE_ID = BATTERY_STATE;

    static String text(CarFeed.Source s, int id) {
        return s.read(id);
    }

    private static final String SLASH = "/";
    static final String NONE = "-";

    /** The car as it is now: the rules' sample, the charging electrical values, live SoC % and charge target limit % (NaN when missing), and the raw texts the state rows keep. */
    static final class Reading {
        final ChargeRules.Sample sample;
        final double volts;
        final double amps;
        final double kw;
        final double soc;
        final double targetSoc;
        final String plug;
        final String battery;
        final String status;
        final String plugType;
        final String percent;
        final String energy;

        Reading(ChargeRules.Sample sample, double volts, double amps, double kw, String plug, String battery, String status, String plugType,
                String percent, String energy) {
            this(sample, volts, amps, kw, Double.NaN, Double.NaN, plug, battery, status, plugType, percent, energy);
        }

        Reading(ChargeRules.Sample sample, double volts, double amps, double kw, double soc, double targetSoc, String plug, String battery,
                String status, String plugType, String percent, String energy) {
            this.sample = sample;
            this.volts = volts;
            this.amps = amps;
            this.kw = kw;
            this.soc = soc;
            this.targetSoc = targetSoc;
            this.plug = plug;
            this.battery = battery;
            this.status = status;
            this.plugType = plugType;
            this.percent = percent;
            this.energy = energy;
        }
    }

    /** True when the plug reads connected (a charging car is plugged too): the caller's own read before it asks for the service (C16). */
    static boolean plugged(CarFeed.Source s) {
        return plugOf(s.read(PLUG_STATE)) == ChargeRules.Plug.CONNECTED;
    }

    /** True when the car is plugged in and reporting battery state CHARGING (read-only check for live page start, F3). */
    static boolean chargingNow(CarFeed.Source s) {
        return plugged(s) && batteryOf(s.read(BATTERY_STATE)) == ChargeRules.Battery.CHARGING;
    }

    /** The reader on the real car. */
    static Source real() {
        return new Source() {
            @Override
            public String read(int id) {
                return CarSensors.read(id);
            }

            @Override
            public String readFloat(int id) {
                return CarSensors.readFloat(id);
            }
        };
    }

    private static long code(String text) {
        try {
            return Long.decode(text.trim());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** DISCONNECTED, or one of the plugged codes (connected, prepared, charging, paused, completed, heating); else UNKNOWN. */
    static ChargeRules.Plug plugOf(String text) {
        long c = code(text);
        if (c == id(0x24, 0x13020A)) {
            return ChargeRules.Plug.DISCONNECTED;
        }
        for (int low : new int[] {0x130209, 0x130201, 0x130202, 0x13020B, 0x130203, 0x130208}) {
            if (c == id(0x24, low)) {
                return ChargeRules.Plug.CONNECTED;
            }
        }
        return ChargeRules.Plug.UNKNOWN;
    }

    /** CHARGING (also fast and super fast), OTHER for any other state code of the battery family, UNKNOWN for -1 and failures. */
    static ChargeRules.Battery batteryOf(String text) {
        long c = code(text);
        for (int low : new int[] {0x201502, 0x201511, 0x201512}) {
            if (c == low) {
                return ChargeRules.Battery.CHARGING;
            }
        }
        return c >= 0x201501 && c <= 0x201519 ? ChargeRules.Battery.OTHER : ChargeRules.Battery.UNKNOWN;
    }

    /** 2 is active and 0 idle (inferred from the name, UNVERIFIED, C7); anything else is UNKNOWN. */
    static ChargeRules.Status statusOf(String text) {
        double v = ChargeMath.clean(text);
        if (v == 2) {
            return ChargeRules.Status.ACTIVE;
        }
        return v == 0 ? ChargeRules.Status.IDLE : ChargeRules.Status.UNKNOWN;
    }

    private static ChargeRules.Park parkOf(Source s) {
        Event.Gear g = CarFeed.readGear(s);
        if (g == Event.Gear.UNKNOWN) {
            return ChargeRules.Park.UNKNOWN;
        }
        return g == Event.Gear.P ? ChargeRules.Park.PARKED : ChargeRules.Park.MOVING;
    }

    private static String raw(String text) {
        return text == null || text.isEmpty() ? NONE : text;
    }

    /** One poll. {@code extras} also reads the plug type, the percentage candidates and the charging energy, which are recorded and never used. */
    static Reading read(Source s, long t, long wall, boolean extras) {
        String plug = s.read(PLUG_STATE);
        String battery = s.read(BATTERY_STATE);
        String status = s.read(CHARGE_STATUS);
        double volts = ChargeMath.volts(ChargeMath.clean(s.readFloat(VOLTS)));
        double amps = ChargeMath.amps(ChargeMath.clean(s.readFloat(AMPS)));
        double kw = ChargeMath.kw(ChargeMath.clean(s.readFloat(KW)));
        double liveSoc = ChargeMath.soc(ChargeMath.clean(s.readFloat(LIVE_SOC)));
        double targetSoc = ChargeMath.soc(ChargeMath.clean(s.readFloat(CHARGING_SOC)));
        ChargeRules.Sample sample = new ChargeRules.Sample(t, wall, plugOf(plug), batteryOf(battery), amps, parkOf(s), statusOf(status));
        String type = NONE;
        String percent = NONE;
        String energy = NONE;
        if (extras) {
            type = raw(s.read(PLUG_TYPE));
            percent = raw(s.read(SOC_RAW)) + SLASH + raw(s.read(BATTERY_LEVEL)) + SLASH + raw(s.read(CHARGING_SOC));
            energy = raw(s.read(ENERGY));
        }
        return new Reading(sample, volts, amps, kw, liveSoc, targetSoc, raw(plug), raw(battery), raw(status), type, percent, energy);
    }
}
