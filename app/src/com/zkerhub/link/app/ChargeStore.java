package com.zkerhub.link.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The charging tracker's stored settings and notes (charge-tracker C5, C11, E3b): its own preferences file, so Reset all and the settings
 * codec never touch it. The defaults are the Theme's. The stop hold is stored (zero is none) and so survives the service and the process
 * (C11); a refused start is stored as a note for About (X1, X2).
 */
interface ChargeStore {
    boolean enabled();

    /** The wait for the plug after parking, in minutes; 0 is Off. */
    long waitMinutes();

    /** The wait for current while plugged, in hours; 0 is Off. */
    long plugHours();

    /** The wall time the stop hold began, or 0 when there is none. */
    long holdWall();

    void setHoldWall(long wall);

    /** Why the hold was set (e.g. FINISHED, FINISHED_FALLBACK, EXIT, STOPPED), or null when none or saved by an older version (F7). */
    default String holdReason() {
        return null;
    }

    /** Stores the hold time and reason together in one edit; {@code wall <= 0} clears both. */
    default void setHold(long wall, String reason) {
        setHoldWall(wall);
    }

    /** True when the user typed the pack's capacity and wants it used; the typed value in kWh. */
    boolean capacityTyped();

    double capacityKwh();

    /** The raw battery figure the car gave (CP32), or NaN when none yet; a store that keeps none (a test's fake) answers NaN. */
    default double carCapacityRaw() {
        return Double.NaN;
    }

    default void setCarCapacityRaw(double raw) {
    }

    /** Why the last start was refused, or null. */
    String failure();

    void setFailure(String why);

    /** How many charges stay in History (CP8): one of {@link Theme#CHARGE_KEEP_OPTIONS}, {@link Theme#CHARGE_KEEP_UNLIMITED} for no limit. Every caller of the log obeys it. */
    default int keptLimit() {
        return Theme.CHARGE_KEEP_DEFAULT;
    }

    /** The figures kept for sessions without a summary (typed figures, provider, Trip 2), or null where the store keeps none (a test's fake). */
    default ChargeSessions.Pending pending() {
        return null;
    }

    /** The stored one. */
    final class Prefs implements ChargeStore {
        static final String FILE = "charge";
        static final String ON = "charge_on";
        static final String WAIT_MIN = "charge_wait_min";
        static final String PLUG_HOURS = "charge_plug_hours";
        static final String HOLD = "charge_hold_wall";
        static final String HOLD_REASON = "charge_hold_reason";
        static final String CAP_ON = "charge_cap_on";
        static final String CAP_KWH = "charge_cap_kwh";
        static final String CAR_CAP_RAW = "charge_car_cap_raw";
        static final String FAILURE = "charge_failure";
        static final String RECORD = "charge_record";
        static final String KEEP = "charge_keep";
        static final String PEAK = "charge_peak_mark";
        static final String PROVIDERS = "charge_providers";
        private static final String NAME_SEP = "\n";

        private final SharedPreferences prefs;

        Prefs(Context context) {
            this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE));
        }

        Prefs(SharedPreferences store) {
            prefs = store;
        }

        /** A stored number kept as text, or the fallback when none is stored or it does not parse. */
        private static double number(String text, double fallback) {
            try {
                return text == null ? fallback : Double.parseDouble(text);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        @Override
        public boolean enabled() {
            return prefs.getBoolean(ON, true);
        }

        /** The stored count brought inside 0 to {@code most}, so a damaged file never starts a longer wait than the setting allows. */
        private static long inside(long value, long most) {
            return Math.max(0, Math.min(most, value));
        }

        @Override
        public long waitMinutes() {
            return inside(prefs.getInt(WAIT_MIN, (int) (Theme.CHARGE_WAIT_DEFAULT_MS / Theme.CHARGE_MINUTE_MS)), Theme.CHARGE_WAIT_MAX_MS / Theme.CHARGE_MINUTE_MS);
        }

        @Override
        public long plugHours() {
            return inside(prefs.getInt(PLUG_HOURS, (int) (Theme.CHARGE_PLUG_WAIT_DEFAULT_MS / Theme.CHARGE_HOUR_MS)), Theme.CHARGE_PLUG_WAIT_MAX_MS / Theme.CHARGE_HOUR_MS);
        }

        /** The Charging page's writes (E4): the page holds a Prefs, not the interface, so the fakes of the tracker's tests stay as they are. */
        void setEnabled(boolean on) {
            prefs.edit().putBoolean(ON, on).apply();
        }

        void setWaitMinutes(long minutes) {
            prefs.edit().putInt(WAIT_MIN, (int) inside(minutes, Theme.CHARGE_WAIT_MAX_MS / Theme.CHARGE_MINUTE_MS)).apply();
        }

        void setPlugHours(long hours) {
            prefs.edit().putInt(PLUG_HOURS, (int) inside(hours, Theme.CHARGE_PLUG_WAIT_MAX_MS / Theme.CHARGE_HOUR_MS)).apply();
        }

        @Override
        public int keptLimit() {
            int stored = prefs.getInt(KEEP, Theme.CHARGE_KEEP_DEFAULT);
            for (int option : Theme.CHARGE_KEEP_OPTIONS) {
                if (option == stored) {
                    return stored;
                }
            }
            return Theme.CHARGE_KEEP_DEFAULT;
        }

        /** Sets the limit; a number that is not one of the choices is ignored. */
        void setKeptLimit(int limit) {
            for (int option : Theme.CHARGE_KEEP_OPTIONS) {
                if (option == limit) {
                    prefs.edit().putInt(KEEP, limit).apply();
                }
            }
        }

        @Override
        public ChargeSessions.Pending pending() {
            return new ChargeSessions.Pending(prefs);
        }

        /** The saved provider names, newest used first. */
        List<String> providers() {
            List<String> out = new ArrayList<>();
            String stored = prefs.getString(PROVIDERS, "");
            for (String name : stored.split(NAME_SEP, -1)) {
                String clean = ChargeSessions.cleanProvider(name);
                if (!clean.isEmpty() && indexOf(out, clean) < 0) {
                    out.add(clean);
                }
            }
            return out;
        }

        private static int indexOf(List<String> names, String name) {
            String key = name.toLowerCase(Locale.ROOT);
            for (int i = 0; i < names.size(); i++) {
                if (names.get(i).toLowerCase(Locale.ROOT).equals(key)) {
                    return i;
                }
            }
            return -1;
        }

        private void storeProviders(List<String> names) {
            StringBuilder b = new StringBuilder();
            for (String name : names) {
                b.append(b.length() == 0 ? "" : NAME_SEP).append(name);
            }
            prefs.edit().putString(PROVIDERS, b.toString()).apply();
        }

        /**
         * Uses a typed provider (CP4): cleaned, and the saved spelling when the same name is already saved in other capitals (O19); it moves to the
         * front of the list. Returns the text to keep with the charge; empty text gives "" and saves nothing.
         */
        String useProvider(String typed) {
            String clean = ChargeSessions.cleanProvider(typed);
            if (clean.isEmpty()) {
                return "";
            }
            List<String> names = providers();
            int at = indexOf(names, clean);
            String use = at < 0 ? clean : names.remove(at);
            names.add(0, use);
            storeProviders(names);
            return use;
        }

        /** Takes a name off the saved list; the charges that carry it keep it. */
        void removeProvider(String name) {
            List<String> names = providers();
            int at = indexOf(names, ChargeSessions.cleanProvider(name));
            if (at >= 0) {
                names.remove(at);
                storeProviders(names);
            }
        }

        /** Removes a leftover status record written by an older version, once, without rewriting when absent. */
        void clearLegacyRecord() {
            if (prefs.getString(RECORD, null) != null) {
                prefs.edit().remove(RECORD).apply();
            }
        }

        /** The chart's Peak chip (CP42): on unless the owner turned it off. */
        boolean peakMark() {
            return prefs.getBoolean(PEAK, true);
        }

        void setPeakMark(boolean on) {
            prefs.edit().putBoolean(PEAK, on).apply();
        }

        void setCapacityTyped(boolean on) {
            prefs.edit().putBoolean(CAP_ON, on).apply();
        }

        void setCapacity(double kwh) {
            prefs.edit().putString(CAP_KWH, Double.toString(kwh)).apply();
        }

        @Override
        public long holdWall() {
            return (long) number(prefs.getString(HOLD, null), 0);
        }

        @Override
        public String holdReason() {
            return prefs.getString(HOLD_REASON, null);
        }

        @Override
        public void setHoldWall(long wall) {
            setHold(wall, null);
        }

        @Override
        public void setHold(long wall, String reason) {
            SharedPreferences.Editor e = prefs.edit().putString(HOLD, Long.toString(Math.max(0, wall)));
            if (wall <= 0 || reason == null || reason.isEmpty()) {
                e.remove(HOLD_REASON);
            } else {
                e.putString(HOLD_REASON, reason);
            }
            e.apply();
        }

        @Override
        public double carCapacityRaw() {
            return number(prefs.getString(CAR_CAP_RAW, null), Double.NaN);
        }

        @Override
        public void setCarCapacityRaw(double raw) {
            prefs.edit().putString(CAR_CAP_RAW, Double.toString(raw)).apply();
        }

        @Override
        public boolean capacityTyped() {
            return prefs.getBoolean(CAP_ON, false);
        }

        @Override
        public double capacityKwh() {
            return number(prefs.getString(CAP_KWH, null), Double.NaN);
        }

        @Override
        public String failure() {
            return prefs.getString(FAILURE, null);
        }

        @Override
        public void setFailure(String why) {
            if (why == null) {
                prefs.edit().remove(FAILURE).apply();
            } else {
                prefs.edit().putString(FAILURE, why).apply();
            }
        }
    }
}
