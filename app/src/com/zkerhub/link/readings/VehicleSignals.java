package com.zkerhub.link.readings;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Vehicle signals the probe reads. IDs are facts published by other projects, credited per row, and are
 * **unverified on this car** until the probe's guided steps confirm them. Pure Java.
 */
public final class VehicleSignals {
    public enum Kind { FUNCTION, FUNCTION_ZONE, CUSTOMIZE, SENSOR_EVENT, SENSOR_VALUE }

    public static final class Signal {
        public final String key;
        public final Kind kind;
        public final int id;
        public final int zone;
        /** What it should mean, and where the ID comes from. */
        public final String note;

        Signal(String key, Kind kind, int id, int zone, String note) {
            this.key = key;
            this.kind = kind;
            this.id = id;
            this.zone = zone;
            this.note = note;
        }

        /** Stable endpoint name for capture lines, e.g. {@code ecarx:sensorEvent:0x00200200}. */
        public String endpoint() {
            String k;
            switch (kind) {
                case FUNCTION:
                    k = "function";
                    break;
                case FUNCTION_ZONE:
                    k = "function";
                    break;
                case CUSTOMIZE:
                    k = "customize";
                    break;
                case SENSOR_EVENT:
                    k = "sensorEvent";
                    break;
                default:
                    k = "sensorValue";
            }
            String base = "ecarx:" + k + ":" + hex(id);
            return kind == Kind.FUNCTION_ZONE || kind == Kind.CUSTOMIZE ? base + "@" + hex(zone) : base;
        }

        public EcarxReader.Reading read(EcarxReader reader) {
            switch (kind) {
                case FUNCTION:
                    return reader.function(id);
                case FUNCTION_ZONE:
                    return reader.functionZone(id, zone);
                case CUSTOMIZE:
                    return reader.customize(id, zone);
                case SENSOR_EVENT:
                    return reader.sensorEvent(id);
                default:
                    return reader.sensorValue(id);
            }
        }
    }

    public static String hex(int value) {
        return String.format(Locale.US, "0x%08X", value);
    }

    private static final String DTS = "dts88/zeekr-shortcut-car (7X)";
    private static final String ZPT = "zee-power-toys (Zeekr 001)";

    /** The safety-gate and charging signals, in display order. */
    public static final List<Signal> ALL = Collections.unmodifiableList(Arrays.asList(
            new Signal("gear", Kind.SENSOR_EVENT, 0x00200200, 0,
                    "Gear. P 0x00200230, R 0x00200240, N 0x00200210, D 0x00200220. " + DTS),
            // 0x00200500 was read here as "gearAlt" (zee-power-toys). The 7X's own catalogue names it
            // SENSOR_TYPE_ENGINE_COOLANT_LEVEL (first car run, 17 Oct 2026), so it is labelled as such and kept only
            // for comparison with earlier captures.
            new Signal("coolantLevel", Kind.SENSOR_EVENT, 0x00200500, 0,
                    "Engine coolant level per the car's catalogue (not a gear signal; 255 on the 7X). " + ZPT),
            new Signal("speed", Kind.SENSOR_VALUE, 0x00100100, 0, "Speed in m/s. " + DTS),
            new Signal("ignition", Kind.FUNCTION, 0x20259000, 0,
                    "Ignition. ACC 0x00200104, ON 0x00200105, DRIVING 0x00200107. " + DTS),
            new Signal("brakePedal", Kind.FUNCTION, 0x20317A00, 0, "Brake pedal pressed. " + DTS),
            new Signal("factory360", Kind.FUNCTION, 0x2031FE00, 0,
                    "Factory 360 shown: 2 not shown, 1 full view, 0 side window. " + DTS),
            new Signal("factoryPopup", Kind.FUNCTION, 0x2031B200, 0, "Factory camera popup shown: 1. " + DTS),
            new Signal("parkAssist", Kind.FUNCTION, 0x23030100, 0, "Parking camera active. " + DTS),
            new Signal("reverseLamp", Kind.FUNCTION, 0x21050E00, 0, "Reverse lamp. " + DTS),
            new Signal("mirrorDipDriver", Kind.FUNCTION_ZONE, 0x2031EF00, 0x1,
                    "Mirror dip for reverse: 1 normal, 4 dipping, 2 down, 3 returning. " + DTS),
            // IDs below are from the 7X's own catalogue (first car run, 17 Oct 2026), for the low-speed turn signal step
            new Signal("turnLeft", Kind.FUNCTION, 0x21051100, 0, "Left turn signal (BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL). 7X catalogue"),
            new Signal("turnRight", Kind.FUNCTION, 0x21051200, 0, "Right turn signal (BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL). 7X catalogue"),
            new Signal("hazard", Kind.FUNCTION, 0x21050F00, 0, "Hazard flashers (BCM_FUNC_LIGHT_HAZARD_FLASHERS). 7X catalogue"),
            new Signal("turnWideView", Kind.FUNCTION, 0x20260600, 0,
                    "Setting: wide view when turning (SETTING_FUNC_TURN_ENTRY_AG_WIDE_VIS). 7X catalogue"),
            new Signal("sentry", Kind.FUNCTION, 0x20240100, 0, "Sentry: 0 off, 1 on, 2 armed after locking. " + DTS),
            new Signal("screenPower", Kind.FUNCTION, 0x20290300, 0, "Centre screen dark: 0 on, 1 dark. " + DTS),
            new Signal("doorDriver", Kind.FUNCTION_ZONE, 0x21020100, 0x1, "Door 0x1 (right front on RHD). " + DTS),
            new Signal("doorLeftFront", Kind.FUNCTION_ZONE, 0x21020100, 0x4, "Door 0x4 (left front). " + DTS),
            new Signal("chargePort", Kind.FUNCTION, 0x21020500, 0, "Charge port flap. " + DTS),
            new Signal("plugState", Kind.FUNCTION, 0x24130200, 0, "Charging plug state enum. " + ZPT),
            new Signal("chargeSoc", Kind.FUNCTION, 0x24100200, 0, "Charging SOC %. " + ZPT),
            new Signal("chargeCurrent", Kind.CUSTOMIZE, 0x24140200, EcarxReader.ZONE_GLOBAL,
                    "Live charge current A (float, only while charging). " + ZPT),
            new Signal("chargeVoltage", Kind.CUSTOMIZE, 0x24140100, EcarxReader.ZONE_GLOBAL,
                    "Live charge voltage V. " + ZPT),
            new Signal("chargePower", Kind.CUSTOMIZE, 0x2420C000, EcarxReader.ZONE_GLOBAL, "Live charge power kW. " + ZPT),
            new Signal("batteryState", Kind.SENSOR_EVENT, 0x00201500, 0, "Battery charging/discharging/idle. " + ZPT)));

    /** The signal's short name for an endpoint, or the endpoint itself (catalogue IDs have no name). */
    public static String nameFor(String endpoint) {
        if (endpoint.startsWith(CameraAvailability.PREFIX)) {
            return "camera " + endpoint.substring(CameraAvailability.PREFIX.length());
        }
        if (endpoint.equals(CameraAvailability.PRIORITIES)) {
            return "camera priority changes";
        }
        if (endpoint.equals(WatchEvents.WATCH)) {
            return "background watch";
        }
        if (endpoint.equals(WatchEvents.SCREEN)) {
            return "app screen";
        }
        if (endpoint.endsWith(GuidedSession.SPEED_STEPS)) {
            return "speed km/h (5 km/h steps)";
        }
        for (Signal s : ALL) {
            if (s.endpoint().equals(endpoint)) {
                return s.key;
            }
        }
        return endpoint;
    }

    /** A value with its meaning where we know it (gear letters, 360 view state); the raw value always stays visible. */
    public static String describe(String endpoint, String value) {
        if (value == null) {
            return "-";
        }
        String key = nameFor(endpoint);
        String meaning = null;
        if (key.equals("gear")) {
            meaning = value.equals("2097712") ? "P" : value.equals("2097728") ? "R" : value.equals("2097680") ? "N"
                    : value.equals("2097696") ? "D" : null;
        } else if (key.equals("factory360")) {
            meaning = value.equals("2") ? "not shown" : value.equals("1") ? "full view" : value.equals("0") ? "side view" : null;
        } else if (key.equals("sentry")) {
            meaning = value.equals("0") ? "off" : value.equals("1") ? "on" : value.equals("2") ? "armed" : null;
        }
        return meaning == null ? value : meaning + " (" + value + ")";
    }

    private VehicleSignals() {
    }
}
