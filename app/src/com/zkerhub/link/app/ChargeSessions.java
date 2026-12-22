package com.zkerhub.link.app;

import android.content.SharedPreferences;
import java.io.File;

/**
 * What the charging screens do with the stored sessions (charge-tracker E4): the live trace (the newest open file written lately), the typed start and
 * end percentages and the charger's kWh saved into a summary or, for a session that is still open, kept pending by its start; and the ratios of a stored
 * summary. Pure Java apart from the preferences interface, so the saves and the refusals run on the JVM. The screens never read the car: the files are
 * their only source (the service writes them).
 */
final class ChargeSessions {
    private ChargeSessions() {
    }

    /**
     * The open trace written within {@link Theme#CHARGE_LIVE_MS}, or null (attack 46). The files written lately are looked at newest first, whatever their
     * start (a clock set back gives an older start to the live one), and the first that is open and readable is it; a clock behind the file counts as
     * fresh. A trace that ended is never live, so a charge restored from the archive during a live one does not hide it.
     */
    static ChargeLog.Trace live(ChargeLog log, File dir, long wallNow) {
        return live(log, null, dir, wallNow);
    }

    /** {@link #live} preferring the open in-memory snapshot ({@link ChargeLive}) and falling back to the cached file on disk. */
    static ChargeLog.Trace live(ChargeLog log, ChargeLog.TraceCache cache, File dir, long wallNow) {
        ChargeLog.Trace mem = ChargeLive.trace(dir);
        if (mem != null) {
            return mem;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return null;
        }
        java.util.List<File> fresh = new java.util.ArrayList<>();
        for (File f : files) {
            String name = f.getName();
            if (name.startsWith("t") && name.endsWith(".zct") && Math.max(0, wallNow - f.lastModified()) <= Theme.CHARGE_LIVE_MS) {
                fresh.add(f);
            }
        }
        java.util.Collections.sort(fresh, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : fresh) {
            ChargeLog.Trace t = cache == null ? log.read(f) : cache.read(f);
            if (t != null && !t.damaged && t.reason == null) {
                return t;
            }
        }
        return null;
    }

    /** The pending figures of sessions that have no summary yet: three texts by the session's start. */
    static final class Pending {
        private static final String KEY = "charge_pending_";
        private static final String PROVIDER_KEY = "charge_provider_";
        private static final String TRIP_KEY = "charge_trip_";
        private static final String SEP = "\t";
        private final SharedPreferences prefs;

        Pending(SharedPreferences prefs) {
            this.prefs = prefs;
        }

        /** Start percentage, end percentage and charger kWh as typed, empty text where none; never null. */
        String[] get(long start) {
            String[] out = {"", "", ""};
            String stored = prefs.getString(KEY + start, null);
            if (stored != null) {
                String[] parts = stored.split(SEP, -1);
                for (int i = 0; i < out.length && i < parts.length; i++) {
                    out[i] = parts[i];
                }
            }
            return out;
        }

        void set(long start, String startText, String endText, String chargerText) {
            prefs.edit().putString(KEY + start, startText + SEP + endText + SEP + chargerText).apply();
        }

        /** Everything kept for the session: typed figures, provider and Trip 2. */
        void clear(long start) {
            prefs.edit().remove(KEY + start).remove(PROVIDER_KEY + start).remove(TRIP_KEY + start).apply();
        }

        /** The provider kept with a session that is still open, cleaned; "" when none. It survives the process and lands in the index when the session ends (CP12). */
        String provider(long start) {
            return cleanProvider(prefs.getString(PROVIDER_KEY + start, ""));
        }

        void setProvider(long start, String text) {
            String clean = cleanProvider(text);
            if (clean.isEmpty()) {
                prefs.edit().remove(PROVIDER_KEY + start).apply();
            } else {
                prefs.edit().putString(PROVIDER_KEY + start, clean).apply();
            }
        }

        /** The Trip 2 reading kept for a session that is still open (CP13), or null when none. */
        Trip trip(long start) {
            String stored = prefs.getString(TRIP_KEY + start, null);
            if (stored == null) {
                return null;
            }
            String[] f = stored.split(SEP, -1);
            if (f.length != 7) {
                return null;
            }
            try {
                Trip t = new Trip();
                t.kwh = number(f[0]);
                t.avg = number(f[1]);
                t.speed = number(f[2]);
                t.seconds = number(f[3]);
                t.km = number(f[4]);
                t.kmReal = "1".equals(f[5]);
                t.motionKwh = number(f[6]);
                return t;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        void setTrip(long start, Trip t) {
            if (t == null) {
                prefs.edit().remove(TRIP_KEY + start).apply();
                return;
            }
            prefs.edit().putString(TRIP_KEY + start, text(t.kwh) + SEP + text(t.avg) + SEP + text(t.speed) + SEP + text(t.seconds) + SEP + text(t.km) + SEP
                    + (t.kmReal ? "1" : "0") + SEP + text(t.motionKwh)).apply();
        }

        private static String text(double v) {
            return Double.isNaN(v) ? "-" : Double.toString(v);
        }

        private static double number(String s) {
            return "-".equals(s) ? Double.NaN : Double.parseDouble(s);
        }

        /** The starts of the sessions that have anything kept. */
        java.util.List<Long> starts() {
            java.util.List<Long> out = new java.util.ArrayList<>();
            for (String key : prefs.getAll().keySet()) {
                for (String prefix : new String[] {KEY, PROVIDER_KEY, TRIP_KEY}) {
                    if (key.startsWith(prefix)) {
                        try {
                            Long start = Long.parseLong(key.substring(prefix.length()));
                            if (!out.contains(start)) {
                                out.add(start);
                            }
                        } catch (NumberFormatException e) {
                            prefs.edit().remove(key).apply();
                        }
                    }
                }
            }
            return out;
        }
    }

    /** Trip 2 as the car gave it (CP13), NaN where a figure is missing: energy kWh, average kWh/100 km, speed km/h, time in seconds, and the distance in km. */
    static final class Trip {
        double kwh = Double.NaN;
        double avg = Double.NaN;
        double speed = Double.NaN;
        double seconds = Double.NaN;
        double km = Double.NaN;
        /** The energy used while driving, in kWh (CP21); NaN when the car gave none. */
        double motionKwh = Double.NaN;
        /** True when {@link #km} came from the car; false when it is worked out. */
        boolean kmReal;
    }

    /**
     * A provider text as it is stored (CP4): control characters, tabs and line breaks become one space, runs of spaces one, trimmed, and at most
     * {@link Theme#CHARGE_PROVIDER_CHARS} characters. The cut is never inside a character: a pair of surrogates, or a letter with its marks, joiner or
     * variation selector, goes whole or not at all.
     */
    private static final String SPACE = " ";

    static String cleanProvider(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        boolean space = true;
        for (int i = 0; i < raw.length(); ) {
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.isISOControl(cp) || Character.isSpaceChar(cp)) {
                if (!space) {
                    b.append(SPACE);
                    space = true;
                }
            } else {
                b.appendCodePoint(cp);
                space = false;
            }
        }
        String s = b.toString().trim();
        int max = Theme.CHARGE_PROVIDER_CHARS;
        if (s.codePointCount(0, s.length()) <= max) {
            return s;
        }
        int end = s.offsetByCodePoints(0, max);
        while (end > 0 && joins(s.codePointAt(end)) || end > 0 && Character.getType(s.codePointBefore(end)) == Theme.CHARGE_TYPE_FORMAT) {
            end = s.offsetByCodePoints(end, -1);
        }
        int run = 0;
        for (int at = end; at > 0 && regional(s.codePointBefore(at)); at = s.offsetByCodePoints(at, -1)) {
            run++;
        }
        if (run % 2 == 1 && end < s.length() && regional(s.codePointAt(end))) {
            end = s.offsetByCodePoints(end, -1);   // a flag is two letters: the cut is not between them (N7)
        }
        return s.substring(0, end).trim();
    }

    private static boolean regional(int cp) {
        return cp >= Theme.CHARGE_REGIONAL_FIRST && cp <= Theme.CHARGE_REGIONAL_LAST;
    }

    /**
     * A code point that belongs to the one before it: a mark (this takes the variation selectors), a format character (the joiner and the tags) or a
     * modifier (a skin tone).
     */
    private static boolean joins(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Theme.CHARGE_TYPE_FORMAT || type == Theme.CHARGE_TYPE_MODIFIER;
    }

    /** True when two provider names are the same name in other capitals (never locale dependent). */
    static boolean sameProvider(String a, String b) {
        return cleanProvider(a).toLowerCase(java.util.Locale.ROOT).equals(cleanProvider(b).toLowerCase(java.util.Locale.ROOT));
    }

    /** The first note of the three typed texts that is refused, or "" when all are fine (an empty text is fine: it clears the field). */
    private static String refusal(String startText, String endText, String chargerText) {
        for (ChargeMath.Typed t : new ChargeMath.Typed[] {ChargeMath.parsePercent(startText), ChargeMath.parsePercent(endText), ChargeMath.parseKwh(chargerText)}) {
            if (t.note != null) {
                return t.note;
            }
        }
        return "";
    }

    /** Saves typed figures into a stored summary and the index; "" when saved, the note when refused (nothing changes then). */
    static String apply(ChargeLog log, ChargeLog.Summary s, String startText, String endText, String chargerText) {
        String note = refusal(startText, endText, chargerText);
        if (!note.isEmpty()) {
            return note;
        }
        double typedStart = ChargeMath.parsePercent(startText).value;
        double typedEnd = ChargeMath.parsePercent(endText).value;
        if (!same(typedStart, s.startPct) || !same(typedEnd, s.endPct)) {
            s.carPct = false;   // a percentage the user changed is theirs, not the car's (O15)
            s.startPct = typedStart;
            s.endPct = typedEnd;
        }
        s.chargerKwh = ChargeMath.parseKwh(chargerText).value;
        return log.record(s) ? "" : "Not saved: storage";
    }

    /** The same percentage as the page shows it: within the half of a tenth, so a stored 45.300003 and the typed 45.3 are one value (N8). */
    private static boolean same(double a, double b) {
        return Double.isNaN(a) ? Double.isNaN(b) : Math.abs(a - b) < Theme.CHARGE_PCT_HALF / Theme.CHARGE_TEN;
    }

    /** Keeps typed figures for a session that is still open: "" when kept, the note when refused. */
    static String keep(Pending pending, long start, String startText, String endText, String chargerText) {
        String note = refusal(startText, endText, chargerText);
        if (note.isEmpty()) {
            pending.set(start, startText.trim(), endText.trim(), chargerText.trim());
        }
        return note;
    }

    /** Drops the pending figures of sessions that are gone: no summary and no trace file (retention removed them, C20). A session still open has its trace. */
    static void prune(Pending pending, ChargeLog log, java.util.List<ChargeLog.Summary> all) {
        for (long start : pending.starts()) {
            boolean kept = log.traceFile(start).exists() || log.archiveFile(start).exists();
            for (ChargeLog.Summary s : all) {
                kept |= s.start == start;
            }
            if (!kept) {
                pending.clear(start);
            }
        }
    }

    /** {@link #prune} with every stored charge, archived ones included: an archived charge's pending figures are kept (attack 19). */
    static void prune(Pending pending, ChargeLog log) {
        prune(pending, log, log.summaries());
    }

    /** A copy of the summary (every field) with its empty typed figures, provider and Trip 2 taken from the pending ones; its own figures win. */
    static ChargeLog.Summary withPending(ChargeLog.Summary s, Pending pending) {
        ChargeLog.Summary c = s.copy();
        String[] p = pending.get(s.start);
        if (Double.isNaN(c.startPct)) {
            c.startPct = ChargeMath.parsePercent(p[0]).value;
        }
        if (Double.isNaN(c.endPct)) {
            c.endPct = ChargeMath.parsePercent(p[1]).value;
        }
        if (Double.isNaN(c.chargerKwh)) {
            c.chargerKwh = ChargeMath.parseKwh(p[2]).value;
        }
        if (c.provider.isEmpty()) {
            c.provider = pending.provider(s.start);
        }
        Trip t = pending.trip(s.start);
        if (t != null) {
            c.tripKwh = Double.isNaN(c.tripKwh) ? t.kwh : c.tripKwh;
            c.tripAvg = Double.isNaN(c.tripAvg) ? t.avg : c.tripAvg;
            c.tripSpeed = Double.isNaN(c.tripSpeed) ? t.speed : c.tripSpeed;
            c.tripSeconds = Double.isNaN(c.tripSeconds) ? t.seconds : c.tripSeconds;
            c.tripMotionKwh = Double.isNaN(c.tripMotionKwh) ? t.motionKwh : c.tripMotionKwh;
            if (Double.isNaN(c.tripKm)) {
                ChargeTrip.Distance worked = Double.isNaN(t.km) ? ChargeTrip.distance(c.tripMotionKwh, c.tripAvg, c.tripSpeed, c.tripSeconds) : null;
                c.tripKm = !Double.isNaN(t.km) ? t.km : worked == null ? Double.NaN : worked.km;
                c.tripKmReal = !Double.isNaN(t.km) && t.kmReal;
            }
        }
        return c;
    }

    /** The capacity a session is worked out with (CP35): the size in use now, every charge alike; its own recorded one only when there is none now (NaN when neither). */
    static double capacity(ChargeLog.Summary s, double today) {
        return Double.isNaN(today) ? s.capacity : today;
    }

    /**
     * The three ratios of a stored summary. A late session (CP14, O15) whose percentages are the car's own has only the car ratio: the car's figures
     * cover the same window, the charger's kWh covers the whole charge and is never divided by. A late session whose start was typed has only the
     * charger ratio.
     */
    static ChargeMath.Ratios ratios(ChargeLog.Summary s, double todayCapacity) {
        ChargeMath.Energy car = new ChargeMath.Energy(s.carKwh, s.carLow, s.carHigh, 1, false, 0, 1);
        boolean lateKnown = s.late && !Double.isNaN(s.startPct);
        return ChargeMath.ratios(car, s.startPct, s.endPct, capacity(s, todayCapacity), s.chargerKwh, lateKnown && !s.carPct, lateKnown && s.carPct);
    }

    /** The charges that show in History: not archived. */
    static java.util.List<ChargeLog.Summary> history(java.util.List<ChargeLog.Summary> all) {
        java.util.List<ChargeLog.Summary> out = new java.util.ArrayList<>();
        for (ChargeLog.Summary s : all) {
            if (!s.archived) {
                out.add(s);
            }
        }
        return out;
    }

    /** The archived charges, for "Archived (n)". */
    static java.util.List<ChargeLog.Summary> archived(java.util.List<ChargeLog.Summary> all) {
        java.util.List<ChargeLog.Summary> out = new java.util.ArrayList<>();
        for (ChargeLog.Summary s : all) {
            if (s.archived) {
                out.add(s);
            }
        }
        return out;
    }
}
