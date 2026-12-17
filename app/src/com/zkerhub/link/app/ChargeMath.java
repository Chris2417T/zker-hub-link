package com.zkerhub.link.app;

import java.util.List;

/**
 * The charging tracker's maths (charge-tracker designer-02 section 7, refuter-03 X8, X10, X14). Pure Java. Energy the car measured comes from the
 * trapezoid sum of the reported power over time differences of a clock that only goes forward; a longer step is a gap with honest bounds; the
 * battery gain comes from two typed or read percentages and a capacity; three ratios are shown with ranges, and a number only when its range is
 * narrow enough. A value that is 255, NaN, infinite or negative is "no reading" (NaN here), never a number.
 */
final class ChargeMath {
    private static final String DIGITS = "0123456789";
    private static final String DOT = ".";
    private static final String COMMA = ",";

    private ChargeMath() {
    }

    /** One sample: the offset in ms from the session start (a clock that only goes forward), the three electrical readings, and optional live SoC % and charge target limit %. */
    static final class Pt {
        final long t;
        final double volts;
        final double amps;
        final double kw;
        final double soc;
        final double targetSoc;

        Pt(long t, double volts, double amps, double kw) {
            this(t, volts, amps, kw, Double.NaN, Double.NaN);
        }

        Pt(long t, double volts, double amps, double kw, double soc, double targetSoc) {
            this.t = t;
            this.volts = volts;
            this.amps = amps;
            this.kw = kw;
            this.soc = soc;
            this.targetSoc = targetSoc;
        }
    }

    /** A reading as text to a number, or NaN: 255, NaN, infinite, negative and every failure text ({@code !error} and the others) are no reading. */
    static double clean(String text) {
        if (text == null) {
            return Double.NaN;
        }
        double v;
        try {
            v = Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
        if (Double.isNaN(v) || Double.isInfinite(v) || v < 0 || v == Theme.CHARGE_NO_READING) {
            return Double.NaN;
        }
        return v;
    }

    /** Volts, amps and kW inside what a charger can be, else NaN (a bad read). Negative is no reading (T32). */
    static double volts(double v) {
        return plausible(v, Theme.CHARGE_MAX_VOLTS);
    }

    static double amps(double v) {
        return plausible(v, Theme.CHARGE_MAX_AMPS);
    }

    static double kw(double v) {
        return plausible(v, Theme.CHARGE_MAX_KW);
    }

    /** Battery SoC or charge target percentage inside 0 to 100 %, else NaN. */
    static double soc(double v) {
        return plausible(v, Theme.CHARGE_PERCENT);
    }

    private static double plausible(double v, double most) {
        return Double.isNaN(v) || v < 0 || v > most ? Double.NaN : v;
    }

    /** A value with its bounds. */
    static final class Range {
        final double value;
        final double low;
        final double high;

        Range(double value, double low, double high) {
            this.value = value;
            this.low = low;
            this.high = high;
        }
    }

    /** What the car measured: the energy with its bounds, how much of the time was covered by readings, and whether power came from V x A. */
    static final class Energy {
        final double kwh;
        final double low;
        final double high;
        final double coverage;
        final boolean fromVxA;
        final double tolerance;
        final int phases;

        Energy(double kwh, double low, double high, double coverage, boolean fromVxA, double tolerance, int phases) {
            this.kwh = kwh;
            this.low = low;
            this.high = high;
            this.coverage = coverage;
            this.fromVxA = fromVxA;
            this.tolerance = tolerance;
            this.phases = phases;
        }
    }

    /**
     * {@code E_car} (7.1). A step of at most 15 s is summed as a trapezoid. A longer step has the same point estimate and bounds of
     * [min x dt, max x dt] up to 2 minutes, [0, session maximum x dt] beyond. A step with a missing power is such a gap too. The tolerance k is
     * the larger of the kW step over the mean power and the disagreement between the mean power and the mean V x A, where V x A is counted
     * once or three times, whichever fits (a three-phase charger reports per-phase volts and amps, X10). Power is never taken from V x A while the
     * car reports it; where it does not, V x A (times the phases seen) stands in and the result says so.
     */
    static Energy energy(List<Pt> pts) {
        int phases = phases(pts);
        int n = pts.size();
        double[] p = new double[n];
        boolean fromVxA = false;
        double max = 0;
        for (int i = 0; i < n; i++) {
            Pt q = pts.get(i);
            double kw = q.kw;
            if (Double.isNaN(kw) && !Double.isNaN(q.volts) && !Double.isNaN(q.amps)) {
                kw = phases * q.volts * q.amps / Theme.CHARGE_W_PER_KW;
                fromVxA = true;
            }
            p[i] = kw;
            if (!Double.isNaN(kw)) {
                max = Math.max(max, kw);
            }
        }
        double covered = 0;
        double point = 0;
        double gapPoint = 0;
        double gapLow = 0;
        double gapHigh = 0;
        long coveredMs = 0;
        for (int i = 1; i < n; i++) {
            long dt = pts.get(i).t - pts.get(i - 1).t;
            if (dt <= 0) {
                continue;
            }
            double a = p[i - 1];
            double b = p[i];
            boolean aOk = !Double.isNaN(a);
            boolean bOk = !Double.isNaN(b);
            double h = dt / Theme.CHARGE_MS_PER_HOUR;
            if (aOk && bOk && dt <= Theme.CHARGE_STEP_MS) {
                covered += (a + b) / 2 * h;
                coveredMs += dt;
                continue;
            }
            double mean = aOk && bOk ? (a + b) / 2 : aOk ? a : bOk ? b : 0;
            gapPoint += mean * h;
            if (aOk && bOk && dt <= Theme.CHARGE_GAP_NEAR_MS) {
                gapLow += Math.min(a, b) * h;
                gapHigh += Math.max(a, b) * h;
            } else {
                gapHigh += max * h;
            }
        }
        point = covered + gapPoint;
        double k = tolerance(pts, p, phases);
        long total = n < 2 ? 0 : pts.get(n - 1).t - pts.get(0).t;
        double coverage = total <= 0 ? 0 : (double) coveredMs / total;
        return new Energy(point, covered * (1 - k) + gapLow, covered * (1 + k) + gapHigh, coverage, fromVxA, k, phases);
    }

    /** 3 when V x A times three fits the reported power better than V x A does, over the samples that have all three, else 1. */
    private static int phases(List<Pt> pts) {
        double va = 0;
        double kw = 0;
        for (Pt q : pts) {
            if (!Double.isNaN(q.kw) && !Double.isNaN(q.volts) && !Double.isNaN(q.amps)) {
                va += q.volts * q.amps / Theme.CHARGE_W_PER_KW;
                kw += q.kw;
            }
        }
        return kw > 0 && Math.abs(Theme.CHARGE_PHASES * va - kw) < Math.abs(va - kw) ? Theme.CHARGE_PHASES : 1;
    }

    private static double tolerance(List<Pt> pts, double[] p, int phases) {
        double va = 0;
        double kw = 0;
        int count = 0;
        for (int i = 0; i < pts.size(); i++) {
            Pt q = pts.get(i);
            if (!Double.isNaN(q.kw) && !Double.isNaN(q.volts) && !Double.isNaN(q.amps)) {
                va += phases * q.volts * q.amps / Theme.CHARGE_W_PER_KW;
                kw += q.kw;
                count++;
            }
        }
        double meanKw = 0;
        double sum = 0;
        int powered = 0;
        for (double v : p) {
            if (!Double.isNaN(v)) {
                sum += v;
                powered++;
            }
        }
        if (powered > 0) {
            meanKw = sum / powered;
        }
        if (meanKw <= 0) {
            return 0;
        }
        double k = Theme.CHARGE_KW_STEP / meanKw;
        if (count > 0 && kw > 0) {
            k = Math.max(k, Math.abs(va / count - kw / count) / (kw / count));
        }
        return k;
    }

    /** {@code G} (7.2): the gain in kWh from the two percentages and the capacity; whole percents have half-point bounds, 0.1 % car SoC has 0.05 % bounds. NaN value when an input is missing. */
    static Range gain(double startPct, double endPct, double capacity) {
        if (Double.isNaN(startPct) || Double.isNaN(endPct) || Double.isNaN(capacity)) {
            return new Range(Double.NaN, Double.NaN, Double.NaN);
        }
        boolean tenths = startPct != Math.rint(startPct) || endPct != Math.rint(endPct);
        double r = tenths ? Theme.CHARGE_PCT_HALF / Theme.CHARGE_TEN : Theme.CHARGE_PCT_HALF;
        return new Range((endPct - startPct) / Theme.CHARGE_PERCENT * capacity,
                Math.max(0, (endPct - startPct - 2 * r) / Theme.CHARGE_PERCENT * capacity), (endPct - startPct + 2 * r) / Theme.CHARGE_PERCENT * capacity);
    }

    /** One ratio in percent with its range, or a reason it is blank. {@code show} is false while the range is wider than the Theme limit. */
    static final class Ratio {
        final Range range;
        final boolean show;
        final String blank;

        Ratio(Range range, boolean show, String blank) {
            this.range = range;
            this.show = show;
            this.blank = blank;
        }
    }

    /** The three ratios, the loss and the charger warning. */
    static final class Ratios {
        final Ratio intoBatteryOverCar;
        final Ratio intoBatteryOverCharger;
        final Ratio carOverCharger;
        final double lossKwh;
        final boolean checkCharger;

        Ratios(Ratio a, Ratio b, Ratio c, double lossKwh, boolean checkCharger) {
            this.intoBatteryOverCar = a;
            this.intoBatteryOverCharger = b;
            this.carOverCharger = c;
            this.lossKwh = lossKwh;
            this.checkCharger = checkCharger;
        }
    }

    static final String NO_CAPACITY = "Add the battery capacity in Settings";
    static final String NO_PERCENT = "Add the battery percentages";
    static final String NO_GAIN = "No battery gain";
    static final String NO_CHARGER = "Add the charger's kWh";
    static final String CHECK_FIGURES = "Check the figures";
    static final String STARTED_LATE = "Started late";

    /**
     * The ratios of 7.4. {@code charger} is the typed figure (NaN when none). {@code lateTyped} is a late session whose start percentage was
     * typed at plug-in: only the charger ratio is valid then.
     */
    static Ratios ratios(Energy car, double startPct, double endPct, double capacity, double charger, boolean lateTyped) {
        return ratios(car, startPct, endPct, capacity, charger, lateTyped, false);
    }

    /**
     * {@link #ratios} with {@code lateCar}: a late session whose percentages are the car's (CP14). Its car ratio stands; the two ratios that divide by the
     * charger's kWh, which covers the whole charge, are blank "Started late", and the charger warning is off.
     */
    static Ratios ratios(Energy car, double startPct, double endPct, double capacity, double charger, boolean lateTyped, boolean lateCar) {
        String need = Double.isNaN(capacity) ? NO_CAPACITY : Double.isNaN(startPct) || Double.isNaN(endPct) ? NO_PERCENT
                : endPct <= startPct ? NO_GAIN : null;
        Range g = need == null ? gain(startPct, endPct, capacity) : null;
        boolean hasCharger = !Double.isNaN(charger);
        boolean chargerOk = hasCharger && charger > Theme.CHARGE_CHARGER_DIGIT;
        double d = Theme.CHARGE_CHARGER_DIGIT;
        boolean carOk = car.kwh > 0;
        Ratio a = need != null ? blank(need) : lateTyped ? blank(STARTED_LATE) : !carOk ? blank(CHECK_FIGURES)
                : ratio(g.value / car.kwh, g.low / car.high, g.high / car.low);
        Ratio b = need != null ? blank(need) : lateCar ? blank(STARTED_LATE) : !hasCharger ? blank(NO_CHARGER) : !chargerOk ? blank(CHECK_FIGURES)
                : ratio(g.value / charger, g.low / (charger + d), g.high / (charger - d));
        Ratio c = !hasCharger ? blank(NO_CHARGER) : lateTyped || lateCar ? blank(STARTED_LATE) : !chargerOk || !carOk ? blank(CHECK_FIGURES)
                : ratio(car.kwh / charger, car.low / (charger + d), car.high / (charger - d));
        double loss = g == null ? Double.NaN : car.kwh - g.value;
        return new Ratios(a, b, c, loss, !lateCar && hasCharger && car.low > charger + d);
    }

    private static Ratio blank(String why) {
        return new Ratio(null, false, why);
    }

    /** A ratio in percent. Hidden (blank, never a clamped number) when any figure is not finite or beyond the cap: an input of 0 or a wrong one (C9). */
    private static Ratio ratio(double value, double low, double high) {
        double cap = Theme.CHARGE_RATIO_CAP;
        for (double v : new double[] {value, low, high}) {
            if (Double.isNaN(v) || Double.isInfinite(v) || v > cap) {
                return blank(CHECK_FIGURES);
            }
        }
        double pc = Theme.CHARGE_PERCENT;
        return new Ratio(new Range(value * pc, low * pc, high * pc), (high - low) * pc <= Theme.CHARGE_SHOW_POINTS, null);
    }

    /** A typed result: the value, or NaN with a note when refused; an empty text is NaN with no note (the field is cleared). */
    static final class Typed {
        final double value;
        final String note;

        Typed(double value, String note) {
            this.value = value;
            this.note = note;
        }
    }

    /** True for 1 to {@code most} ASCII digits and nothing else. */
    private static boolean digits(String t, int most) {
        if (t.isEmpty() || t.length() > most) {
            return false;
        }
        for (int i = 0; i < t.length(); i++) {
            if (DIGITS.indexOf(t.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    /** One to three digits, then optionally a dot or comma and one to three decimals. */
    private static boolean kwhText(String t) {
        int sep = Math.max(t.indexOf(DOT), t.indexOf(COMMA));
        return sep < 0 ? digits(t, 3) : digits(t.substring(0, sep), 3) && digits(t.substring(sep + 1), 3);
    }

    /** A battery percentage: 0 to 100, whole number or up to one decimal place (matches car's 0.1 % charging SoC). */
    static Typed parsePercent(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return new Typed(Double.NaN, null);
        }
        int sep = Math.max(t.indexOf(DOT), t.indexOf(COMMA));
        boolean ok = sep < 0 ? digits(t, 3) : digits(t.substring(0, sep), 3) && digits(t.substring(sep + 1), 1);
        if (!ok) {
            return new Typed(Double.NaN, "Type a number from 0 to 100 (up to 1 decimal)");
        }
        double v = Double.parseDouble(t.replace(COMMA, DOT));
        return v > Theme.CHARGE_PERCENT ? new Typed(Double.NaN, "Type a number from 0 to 100 (up to 1 decimal)") : new Typed(v, null);
    }

    /** The charger's kWh: 0 to 999.999 with up to three decimals (T43). */
    static Typed parseKwh(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return new Typed(Double.NaN, null);
        }
        if (!kwhText(t)) {
            return new Typed(Double.NaN, "Type kWh from 0 to 999.999");
        }
        return new Typed(Double.parseDouble(t.replace(COMMA, DOT)), null);
    }
}
