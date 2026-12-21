package com.zkerhub.link.app;

/**
 * The one colour of every power look (power-bar D12, D12a): the bar (solid and segmented), the five edge looks and the nineteen meters all ask {@link #colourAt}, and
 * none has colour code of its own. Pure Java.
 *
 * <p>Fixed is the side's chosen colour at every level. Changes with level: the acceleration runs from its chosen colour through amber (at
 * {@link Theme#POWER_LEVEL_MID}) to its colour at full; the regeneration runs from its chosen colour to its colour at full while the brake depth is read, and is its chosen colour with regen on or off (power-bar D12d). The zone meters (the zoned sweep, the
 * shift meter and the eco meter) keep their designed zones in both modes: the acceleration's colour, amber, then red, at the shares of {@link Theme#POWER_ZONE_EDGES};
 * the regeneration's colour. The share is cut into {@link Theme#POWER_LEVEL_STEPS} steps, so a colour (and a glow's gradient built from it) changes a few times over a
 * rise and never every frame.</p>
 */
final class PowerColour {
    private PowerColour() {
    }

    /** The side's chosen colour: what Fixed shows at every level, and the legend colour of a label. */
    static int base(PowerBar.Look look, boolean accelSide) {
        return Theme.POWER_COLOURS[accelSide ? look.accelColour : look.regenColour];
    }

    /** Which zone meter the look is (the row of {@link Theme#POWER_ZONE_EDGES}: zoned sweep, shift, eco), or -1 for any other look. */
    static int zone(PowerBar.Look look) {
        if (!look.hudMeter()) {
            return -1;
        }
        return look.hudLook == Theme.POWER_LOOK_ZONED ? 0 : look.hudLook == Theme.POWER_LOOK_SHIFT ? 1 : look.hudLook == Theme.POWER_LOOK_ECO ? 2 : -1;
    }

    /** Whether the colour runs with the level: Changes with level, on a look that has no zones of its own. */
    static boolean stepped(PowerBar.Look look) {
        return look.levelColour && zone(look) < 0;
    }

    /** The colour of a side at {@code share} (0 to 1) of its own full length, for a screen of the night tokens. */
    static int colourAt(PowerBar.Look look, boolean accelSide, double share) {
        return colourAt(look, accelSide, share, true);
    }

    /** The colour of a zone meter's band of the acceleration (0 its own colour, 1 amber, 2 red; the red is the meter token of the day or the night): the zone meters' one colour source. */
    static int zoneColour(PowerBar.Look look, int band, boolean night) {
        return band >= 2 ? Theme.POWER_METER_RED[night ? 1 : 0] : band == 1 ? Theme.POWER_M_AMBER : base(look, true);
    }

    /** The same by the day or the night tokens: a zone meter's red is the meter token. */
    static int colourAt(PowerBar.Look look, boolean accelSide, double share, boolean night) {
        return colourAt(look, zone(look), accelSide, share, night);
    }

    /** The colour a plain bar (solid or segmented) draws: never a zone meter's zones, whatever look the HUD shows (power-bar D12c). */
    static int barAt(PowerBar.Look look, boolean accelSide, double share) {
        return colourAt(look, -1, accelSide, share, true);
    }

    /** {@code zone} is the zone meter actually drawn here (a row of {@link Theme#POWER_ZONE_EDGES}), or -1 for a look with no zones. */
    private static int colourAt(PowerBar.Look look, int zone, boolean accelSide, double share, boolean night) {
        if (zone >= 0) {
            if (!accelSide) {
                return base(look, false);
            }
            double[] edges = Theme.POWER_ZONE_EDGES[zone];
            int at = look.show == PowerBar.SHOW_BOTH ? 0 : 2;
            return zoneColour(look, share > edges[at + 1] ? 2 : share > edges[at] ? 1 : 0, night);
        }
        if (!look.levelColour) {
            return base(look, accelSide);
        }
        double u = Math.round(Math.max(0, Math.min(1, share)) * Theme.POWER_LEVEL_STEPS) / (double) Theme.POWER_LEVEL_STEPS;
        if (!accelSide) {
            return look.brake ? mixVivid(base(look, false), Theme.POWER_COLOURS[look.fullRegen], u) : base(look, false);
        }
        int base = base(look, true);
        int full = Theme.POWER_COLOURS[look.fullColour];
        double mid = Theme.POWER_LEVEL_MID;
        double high = Theme.POWER_LEVEL_HIGH;
        double hs = Theme.POWER_LEVEL_HIGH_SHARE;
        if (u <= mid) {
            return mixAccelLow(base, Theme.POWER_M_AMBER, u / mid);
        }
        double k = u <= high ? hs * (u - mid) / (high - mid) : hs + (1 - hs) * (u - high) / (1 - high);
        return mixVivid(Theme.POWER_M_AMBER, full, k);
    }

    /**
     * Acceleration's lower blend from {@code base} to {@code amber}: when {@code base} is blue (whose shorter HSV arc to amber crosses green),
     * hold pure blue over {@link Theme#POWER_BLUE_HOLD} and cross through bright warm-white so PWR never turns green like CHG.
     */
    static int mixAccelLow(int base, int amber, double k) {
        double[] hb = toHsv(base);
        double[] ha = toHsv(amber);
        if (hb[1] > Theme.POWER_HSV[0] && hb[0] >= Theme.POWER_HSV[3] && hb[0] <= Theme.POWER_HSV[4] && ha[0] < Theme.POWER_HSV[1]) {
            if (k <= Theme.POWER_BLUE_HOLD) {
                return mixRgb(base, Theme.POWER_BLUE_MID, k / Theme.POWER_BLUE_HOLD);
            }
            double t = Math.min(1, (k - Theme.POWER_BLUE_HOLD) / (1 - Theme.POWER_BLUE_HOLD));
            int bridge = Theme.POWER_BLUE_BRIDGE;
            double half = Theme.POWER_M_ZERO_AT;
            return t < half ? mixRgb(Theme.POWER_BLUE_MID, bridge, t / half)
                    : mixRgb(bridge, amber, (t - half) / (1 - half));
        }
        return mixVivid(base, amber, k);
    }

    private static int mixRgb(int a, int b, double u) {
        double k = Math.max(0, Math.min(1, u));
        int ar = (a >> Theme.POWER_M_CHANNEL_SHIFTS[0]) & Theme.ALPHA_MAX;
        int ag = (a >> Theme.POWER_M_CHANNEL_SHIFTS[1]) & Theme.ALPHA_MAX;
        int ab = (a >> Theme.POWER_M_CHANNEL_SHIFTS[2]) & Theme.ALPHA_MAX;
        int br = (b >> Theme.POWER_M_CHANNEL_SHIFTS[0]) & Theme.ALPHA_MAX;
        int bg = (b >> Theme.POWER_M_CHANNEL_SHIFTS[1]) & Theme.ALPHA_MAX;
        int bb = (b >> Theme.POWER_M_CHANNEL_SHIFTS[2]) & Theme.ALPHA_MAX;
        int r = (int) Math.round(ar + (br - ar) * k);
        int g = (int) Math.round(ag + (bg - ag) * k);
        int bl = (int) Math.round(ab + (bb - ab) * k);
        return (Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT) | (r << Theme.POWER_M_CHANNEL_SHIFTS[0]) | (g << Theme.POWER_M_CHANNEL_SHIFTS[1]) | bl;
    }

    /** The part classes of Visibility (power-bar D14a), indexes of {@link Theme#POWER_VIS_CEIL}: a mark, an empty part, a dim zone, a glass panel. */
    static final int MARK = 0;
    static final int EMPTY = 1;
    static final int ZONE = 2;
    static final int PANEL = 3;

    /** An alpha (0 to 1) of a part of this class lifted toward its ceiling by {@code pct} percent; a part with no alpha or already at the ceiling, and a 0 percent, come back as they were (power-bar D14a). */
    static double visible(double alpha, int cls, int pct) {
        double ceiling = Theme.POWER_VIS_CEIL[cls];
        if (pct <= 0 || alpha <= 0 || alpha >= ceiling) {
            return alpha;
        }
        return alpha + (ceiling - alpha) * Math.min(pct, Theme.POWER_VIS_MAX) / Theme.PERCENT;
    }

    /** The colour with its alpha lifted by {@link #visible}, its channels kept; the same int when nothing is lifted, so a Visibility of 0 draws exactly what it drew. */
    static int lift(int colour, int cls, int pct) {
        double a = ((colour >>> Theme.POWER_ALPHA_SHIFT) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
        double v = visible(a, cls, pct);
        if (v == a) {
            return colour;
        }
        return (colour & Theme.POWER_ALPHA_KEEP) | (int) Math.round(v * Theme.ALPHA_MAX) << Theme.POWER_ALPHA_SHIFT;
    }

    /** {@code a} moved toward {@code b} by {@code u} (0 to 1) in HSV along the shorter hue arc so complementary pairs like blue-to-amber stay bright and saturated on HUD and screen. */
    static int mixVivid(int a, int b, double u) {
        double k = Math.max(0, Math.min(1, u));
        if (k <= 0) {
            return (Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT) | (a & Theme.POWER_ALPHA_KEEP);
        }
        if (k >= 1) {
            return (Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT) | (b & Theme.POWER_ALPHA_KEEP);
        }
        double[] ha = toHsv(a);
        double[] hb = toHsv(b);
        double eps = Theme.POWER_HSV[0];
        double half = Theme.POWER_HSV[3];
        double full = Theme.POWER_HSV[6];
        double h;
        if (ha[1] <= eps) {
            h = hb[0];
        } else if (hb[1] <= eps) {
            h = ha[0];
        } else {
            double dh = hb[0] - ha[0];
            if (dh > half) {
                dh -= full;
            } else if (dh < -half) {
                dh += full;
            }
            h = (ha[0] + dh * k + full) % full;
        }
        double s = ha[1] + (hb[1] - ha[1]) * k;
        double v = ha[2] + (hb[2] - ha[2]) * k;
        return fromHsv(h, s, v);
    }

    private static double[] toHsv(int c) {
        double r = ((c >> Theme.POWER_M_CHANNEL_SHIFTS[0]) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
        double g = ((c >> Theme.POWER_M_CHANNEL_SHIFTS[1]) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
        double b = ((c >> Theme.POWER_M_CHANNEL_SHIFTS[2]) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
        double max = Math.max(r, Math.max(g, b));
        double min = Math.min(r, Math.min(g, b));
        double d = max - min;
        double h = 0;
        if (d > 0) {
            double s60 = Theme.POWER_HSV[1];
            if (max == r) {
                h = s60 * (((g - b) / d) % Theme.POWER_HSV[7]);
            } else if (max == g) {
                h = s60 * (((b - r) / d) + 2);
            } else {
                h = s60 * (((r - g) / d) + Theme.POWER_HSV[8]);
            }
            if (h < 0) {
                h += Theme.POWER_HSV[6];
            }
        }
        double s = max == 0 ? 0 : d / max;
        return new double[] {h, s, max};
    }

    private static int fromHsv(double h, double s, double v) {
        double c = v * s;
        double x = c * (1 - Math.abs((h / Theme.POWER_HSV[1]) % 2 - 1));
        double m = v - c;
        double r1;
        double g1;
        double b1;
        if (h < Theme.POWER_HSV[1]) {
            r1 = c;
            g1 = x;
            b1 = 0;
        } else if (h < Theme.POWER_HSV[2]) {
            r1 = x;
            g1 = c;
            b1 = 0;
        } else if (h < Theme.POWER_HSV[3]) {
            r1 = 0;
            g1 = c;
            b1 = x;
        } else if (h < Theme.POWER_HSV[4]) {
            r1 = 0;
            g1 = x;
            b1 = c;
        } else if (h < Theme.POWER_HSV[5]) {
            r1 = x;
            g1 = 0;
            b1 = c;
        } else {
            r1 = c;
            g1 = 0;
            b1 = x;
        }
        int r = (int) Math.round((r1 + m) * Theme.ALPHA_MAX);
        int g = (int) Math.round((g1 + m) * Theme.ALPHA_MAX);
        int b = (int) Math.round((b1 + m) * Theme.ALPHA_MAX);
        return (Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT) | (r << Theme.POWER_M_CHANNEL_SHIFTS[0]) | (g << Theme.POWER_M_CHANNEL_SHIFTS[1]) | (b << Theme.POWER_M_CHANNEL_SHIFTS[2]);
    }

    /** {@code a} moved toward {@code b} by {@code u} (0 to 1), channel by channel, opaque. */
    static int mix(int a, int b, double u) {
        double k = Math.max(0, Math.min(1, u));
        int out = Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT;
        for (int shift : Theme.POWER_M_CHANNEL_SHIFTS) {
            int x = (a >> shift) & Theme.ALPHA_MAX;
            int y = (b >> shift) & Theme.ALPHA_MAX;
            out |= (int) Math.round(x + (y - x) * k) << shift;
        }
        return out;
    }

    private static final int[] toneKeys = new int[Theme.POWER_TEXT_CACHE];
    private static final int[] toneValues = new int[Theme.POWER_TEXT_CACHE];
    private static int toneCount;
    private static int toneNext;
    /** How many tones were worked out rather than looked up (a test counts it). */
    static int toneComputed;

    /** Forgets every remembered tone and outline answer: a colour setting changed (power-bar D13e). */
    static synchronized void clearTones() {
        toneCount = 0;
        toneNext = 0;
        PowerInk.clearFlags();
    }

    /**
     * The colour a text in the chosen {@code colour} is drawn in under the stand-out glow (power-bar D13d, D26a, D26b 2): the colour blended toward white by the smallest step that reads
     * {@link Theme#POWER_STAND_TEXT_MIN} to 1 over the glow core on every reference map tone, day and night both (one tone for both modes). A colour that already reads comes back as it is.
     * The answer is remembered per colour, so a frame only looks it up.
     */
    static int textTone(int colour) {
        // the tone is worked out and remembered for the colour at full strength; the colour's own alpha (a faded tape numeral) is kept
        int tone = toneOf(colour | ~Theme.POWER_ALPHA_KEEP);
        return (tone & Theme.POWER_ALPHA_KEEP) | (colour & ~Theme.POWER_ALPHA_KEEP);
    }

    private static synchronized int toneOf(int colour) {
        for (int i = 0; i < toneCount; i++) {
            if (toneKeys[i] == colour) {
                return toneValues[i];
            }
        }
        toneComputed++;
        int tone = Theme.POWER_TEXT_TARGET;
        for (int step = 0; step <= Theme.POWER_TEXT_STEPS; step++) {
            int c = step == 0 ? colour : mix(colour, Theme.POWER_TEXT_TARGET, step / (double) Theme.POWER_TEXT_STEPS);
            if (reads(c, false) && reads(c, true)) {
                tone = c;
                break;
            }
        }
        int at = toneCount < toneKeys.length ? toneCount++ : toneNext;
        toneKeys[at] = colour;
        toneValues[at] = tone;
        toneNext = (at + 1) % toneKeys.length;
        return tone;
    }

    private static boolean reads(int colour, boolean night) {
        return PowerInk.reads(colour, night, Theme.POWER_STAND_TEXT_MIN);
    }

    /** The WCAG contrast ratio of two colours (their channels; alpha is ignored), 1 to 21. */
    static double contrast(int a, int b) {
        double x = wcagLuminance(a);
        double y = wcagLuminance(b);
        return (Math.max(x, y) + Theme.POWER_WCAG[5]) / (Math.min(x, y) + Theme.POWER_WCAG[5]);
    }

    /** The WCAG relative luminance of the colour's red, green and blue. */
    private static double wcagLuminance(int colour) {
        double sum = 0;
        for (int i = 0; i < Theme.POWER_M_CHANNEL_SHIFTS.length; i++) {
            double v = ((colour >> Theme.POWER_M_CHANNEL_SHIFTS[i]) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
            sum += Theme.POWER_LUM_WEIGHTS[i] * (v <= Theme.POWER_WCAG[0] ? v / Theme.POWER_WCAG[1] : Math.pow((v + Theme.POWER_WCAG[2]) / Theme.POWER_WCAG[3], Theme.POWER_WCAG[4]));
        }
        return sum;
    }
}
