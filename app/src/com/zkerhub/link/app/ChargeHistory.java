package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * What History and the archive list show (charging-page CP6-CP8, T19-T28): the months with their lines, the figures of one row, the totals over every charge
 * and the footer. Pure Java with no view and no file read, so a plain JVM test runs the cases; {@link ChargeHistoryPage} draws the result. A trace is read
 * only through {@link Minis}, and only for a row the page has on show (T27).
 */
final class ChargeHistory {
    private static final String DASH = "–";
    private static final String DOT = " · ";
    private static final String[] MONTHS = ("January February March April May June July August September October November December").split(" ");

    private ChargeHistory() {
    }

    /** "December 2026". */
    static String monthName(ChargeText.Month m) {
        return MONTHS[m.month - 1] + " " + m.year;
    }

    /** "1 charge" or "12 charges". */
    static String count(int n) {
        return n + (n == 1 ? " charge" : " charges");
    }

    /** The energy of one charge: what the charger said when it was typed, else what the car measured; NaN when neither is a figure. */
    static double energy(ChargeLog.Summary s) {
        if (!Double.isNaN(s.chargerKwh) && s.chargerKwh > 0) {
            return s.chargerKwh;
        }
        return !Double.isNaN(s.carKwh) && s.carKwh > 0 ? s.carKwh : Double.NaN;
    }

    private static boolean fromCharger(ChargeLog.Summary s) {
        return !Double.isNaN(s.chargerKwh) && s.chargerKwh > 0;
    }

    static double energyOf(List<ChargeLog.Summary> list) {
        double sum = 0;
        for (ChargeLog.Summary s : list) {
            double e = energy(s);
            sum += Double.isNaN(e) ? 0 : e;
        }
        return sum;
    }

    /**
     * The line after a month's name: an open month says how many charges it has; a closed one adds the energy, the time and, in History, the average
     * efficiency when there is one. The archive list has no efficiency.
     */
    static String monthLine(ChargeText.Month m, boolean open, boolean withEfficiency) {
        if (open) {
            return count(m.count());
        }
        String line = count(m.count()) + DOT + ChargeText.kwh(energyOf(m.charges)) + DOT + ChargeText.duration(m.durationMs);
        if (withEfficiency && !Double.isNaN(m.avgEfficiencyPct)) {
            line += DOT + ChargeText.pct(m.avgEfficiencyPct) + " average efficiency";
        }
        return line;
    }

    /** The four tiles over every charge, archived ones included (CP8). */
    static final class Overview {
        int count;
        int ac;
        int dc;
        int archived;
        double kwh;
        /** How many charges have no charger figure, so the car's counts. */
        int fromCar;
        long durationMs;
        double efficiencyPct = Double.NaN;
        int efficiencyCount;

        /** "33 DC · 7 AC · 14 of them archived", each part only when it is not 0. */
        String split() {
            List<String> parts = new ArrayList<>();
            if (dc > 0) {
                parts.add(dc + " DC");
            }
            if (ac > 0) {
                parts.add(ac + " AC");
            }
            if (archived > 0) {
                parts.add(archived + " of them archived");
            }
            StringBuilder b = new StringBuilder();
            for (String p : parts) {
                b.append(b.length() == 0 ? "" : DOT).append(p);
            }
            return b.toString();
        }
    }

    static Overview overview(List<ChargeLog.Summary> all, double todayCapacity) {
        Overview o = new Overview();
        double effSum = 0;
        for (ChargeLog.Summary s : all) {
            o.count++;
            o.archived += s.archived ? 1 : 0;
            String kind = ChargeText.plugKind(s.plug);
            o.ac += "AC".equals(kind) ? 1 : 0;
            o.dc += "DC".equals(kind) ? 1 : 0;
            double e = energy(s);
            o.kwh += Double.isNaN(e) ? 0 : e;
            o.fromCar += Double.isNaN(s.chargerKwh) ? 1 : 0;
            o.durationMs += Math.max(0, s.durationMs);
            double eff = ChargeText.efficiency(s, todayCapacity);
            if (!Double.isNaN(eff)) {
                effSum += eff;
                o.efficiencyCount++;
            }
        }
        o.efficiencyPct = o.efficiencyCount > 0 ? effSum / o.efficiencyCount : Double.NaN;
        return o;
    }

    /** The figures of one charge row, as parts (figure, unit, figure, unit) for {@link ChargeSide#figure}, with the muted line under each. */
    static final class RowText {
        String when;
        String plug;
        /** The provider as typed; empty when none, and the page then offers "Add provider". */
        String provider;
        String[] energy;
        String energyNote;
        String[] battery;
        String batteryNote;
        String[] peak;
        String[] time;
        String[] efficiency;
        String efficiencyNote;
        String[] trip;
        String tripNote;
    }

    /** The efficiency cell's colour: the header average's green when the row has a figure, the page ink for a dash. */
    static int efficiencyInk(RowText r) {
        return r.efficiency.length == 1 && DASH.equals(r.efficiency[0]) ? Theme.pageInk : Theme.osmGreen;
    }

    /** "15 Dec, 17:45". */
    static String when(long wall, java.util.TimeZone zone) {
        String w = ChargeText.when(wall, zone);
        int at = w.lastIndexOf(" ");
        return w.substring(0, at) + "," + w.substring(at);
    }

    static RowText row(ChargeLog.Summary s, double todayCapacity, java.util.TimeZone zone) {
        RowText r = new RowText();
        r.when = when(s.start, zone);
        r.plug = ChargeText.plugKind(s.plug);
        r.provider = s.provider == null ? "" : s.provider;
        double e = energy(s);
        r.energy = Double.isNaN(e) ? new String[] {DASH} : new String[] {ChargeFace.fix1(e), "kWh"};
        r.energyNote = Double.isNaN(e) ? "" : fromCharger(s) ? "from the charger" : "measured by the car";
        double capacity = ChargeSessions.capacity(s, todayCapacity);
        if (!Double.isNaN(s.startPct) && !Double.isNaN(s.endPct)) {
            r.battery = new String[] {ChargeText.pct(s.startPct).replace(" %", "") + " → " + ChargeText.pct(s.endPct)};
            double gain = s.endPct - s.startPct;
            r.batteryNote = gain >= 0 ? "+" + ChargeText.pct(gain) : "";
        } else {
            double est = ChargePlot.chargedPct(s.carKwh, capacity);
            r.battery = Double.isNaN(est) ? new String[] {DASH} : new String[] {"+" + ChargeText.pct(est)};
            r.batteryNote = Double.isNaN(est) ? "" : "estimated";
        }
        r.peak = Double.isNaN(s.peakKw) || s.peakKw <= 0 ? new String[] {DASH} : new String[] {ChargeFace.fix1(s.peakKw), "kW"};
        r.time = ChargeFace.durationParts(s.durationMs);
        double eff = ChargeText.efficiency(s, todayCapacity);
        r.efficiency = Double.isNaN(eff) ? new String[] {DASH} : new String[] {ChargeText.pct(eff)};
        r.efficiencyNote = Double.isNaN(eff) && (Double.isNaN(s.startPct) || Double.isNaN(s.endPct)) ? "no battery %" : "";
        List<ChargeFace.Cell> cells = ChargeFace.strip(s);
        r.trip = Double.isNaN(s.tripKm) ? new String[] {DASH} : cells.get(0).parts;
        r.tripNote = Double.isNaN(s.tripAvg) ? cells.isEmpty() ? "not recorded" : "" : ChargeFace.fix1(s.tripAvg) + " kWh/100 km";
        return r;
    }

    /** The footer under History: what stays, and what the folder uses. */
    static String footer(int limit, long diskBytes) {
        String used = ChargeText.bytes(diskBytes) + " used";
        if (limit == Theme.CHARGE_KEEP_UNLIMITED) {
            return "Nothing moves to the archive by itself" + DOT + used;
        }
        return "The newest " + limit + " charges stay here; older ones move to the archive" + DOT + used;
    }

    /** The head of the archive list: "14 charges · 38 KB, compressed from 190 KB"; the unpacked size is left out when a charge does not know it. */
    static String archiveHead(List<ChargeLog.Summary> archived, long packedBytes) {
        double unpacked = 0;
        boolean known = !archived.isEmpty();
        for (ChargeLog.Summary s : archived) {
            if (Double.isNaN(s.unpackedBytes)) {
                known = false;
            } else {
                unpacked += s.unpackedBytes;
            }
        }
        String line = count(archived.size()) + DOT + ChargeText.bytes(packedBytes);
        return known && unpacked > 0 ? line + ", compressed from " + ChargeText.bytes(Math.round(unpacked)) : line;
    }

    /** The starts a month's button moves: every charge of the month but the one that is running (T26). */
    static List<Long> starts(List<ChargeLog.Summary> charges, long liveStart) {
        List<Long> out = new ArrayList<>();
        for (ChargeLog.Summary s : charges) {
            if (s.start != liveStart) {
                out.add(s.start);
            }
        }
        return out;
    }

    /** The line under the archive list. */
    static final String RESTORE_NOTE = "A restored charge goes back to History and stays there until you archive it again.";

    /** The question that stands in place of a lower limit (CP8): nothing changes until it is answered. */
    static String keepQuestion(int to, int count) {
        return "Change to " + to + "? This moves " + count + " older " + (count == 1 ? "charge" : "charges") + " to the archive. You can restore them.";
    }

    /**
     * The power charts of the rows on show. A chart is read from its trace the first time its row asks, never before, so opening History with a thousand
     * charges reads none (T27). {@link ChargeLog#reads} counts what was read.
     */
    static final class Minis {
        private final ChargeLog log;
        private final java.util.Map<Long, List<ChargeMath.Pt>> read = new java.util.HashMap<>();

        Minis(ChargeLog log) {
            this.log = log;
        }

        /** The points of the charge, or null when its trace is gone or cannot be read (the row then draws no chart). */
        List<ChargeMath.Pt> of(ChargeLog.Summary s) {
            if (!s.traceKept) {
                return null;
            }
            if (!read.containsKey(s.start)) {
                ChargeLog.Trace t = log.readTrace(s.start);
                read.put(s.start, t.unreadable || t.damaged && t.points.isEmpty() ? null : t.points);
            }
            return read.get(s.start);
        }
    }
}
