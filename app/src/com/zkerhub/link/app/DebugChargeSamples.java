package com.zkerhub.link.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Debug-only sample charging sessions seeded once on first launch of a {@code --debug} APK so the Charging page,
 * Home card, History list and Share QR can be walked through immediately without a live car. Never called in release builds.
 */
final class DebugChargeSamples {
    private static final String MARKER = ".debug-seeded";
    private static final double PACK_KWH = 100.0;
    private static final long HOUR_MS = 3600_000L;
    private static final long MIN_MS = 60_000L;

    private DebugChargeSamples() {
    }

    /** Seeds three realistic Zeekr 7X sessions once into an empty charge folder when {@link AppBuild#DEBUG} is true. */
    static void seedIfNeeded(File dir, ChargeLog log) {
        if (!AppBuild.DEBUG || dir == null || log == null) {
            return;
        }
        File marker = new File(dir, MARKER);
        if (marker.exists() || !log.summaries().isEmpty()) {
            return;
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return;
        }
        long now = System.currentTimeMillis();
        // 1. AC Home Wallbox (2 days ago, 3 h 18 m, 45.0 -> 85.0 %, 10.8 kW steady, with charger kWh)
        seedAc(log, now - 52L * HOUR_MS);
        // 2. DC Fast Charge (yesterday, 26 min, 18.2 -> 80.4 %, 185 kW peak, car-measured only — no charger kWh)
        seedDcFast(log, now - 26L * HOUR_MS);
        // 3. DC Ultra-Fast 800V (4 hours ago — newest, 19 min, 14.5 -> 80.2 %, 342 kW peak, with charger kWh + Trip 2)
        seedDcUltra(log, now - 4L * HOUR_MS);
        try (FileOutputStream out = new FileOutputStream(marker)) {
            out.write('1');
        } catch (IOException ignored) {
            // Best-effort marker; summaries().isEmpty() already guards against re-seeding
        }
    }

    private static void seedAc(ChargeLog log, long start) {
        ChargeLog.Session s = log.open(start, "AC", false, PACK_KWH, "car");
        int steps = 66; // 3 min intervals over 198 min (3h 18m)
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            long ms = i * 3L * MIN_MS;
            double kw = i == 0 ? 7.2 : (i == steps ? 4.8 : (f > 0.94 ? 10.8 * (1.0 - (f - 0.94) * 5.0) : 10.8));
            double v = 748.0 + 38.0 * f;
            double a = kw * 1000.0 / v;
            double soc = 45.0 + 40.0 * f;
            s.add(ms, v, a, kw, soc, 85.0);
        }
        s.close(ChargeRules.Reason.FINISHED.name());
        ChargeLog.Summary sum = ChargeLog.summarise(log.readTrace(start), ChargeRules.Reason.FINISHED.name());
        sum.provider = "Home Wallbox";
        sum.chargerKwh = 38.6;
        log.record(sum);
    }

    private static void seedDcFast(ChargeLog log, long start) {
        ChargeLog.Session s = log.open(start, "DC", false, PACK_KWH, "car");
        int steps = 52; // 30 s intervals over 26 min
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            long ms = i * 30_000L;
            double kw;
            if (f < 0.08) {
                kw = 65.0 + (f / 0.08) * 120.0;
            } else if (f < 0.52) {
                kw = 185.0 - (f - 0.08) * 28.0;
            } else if (f < 0.85) {
                kw = 172.7 - ((f - 0.52) / 0.33) * 68.0;
            } else {
                kw = 104.7 - ((f - 0.85) / 0.15) * 42.0;
            }
            double v = 724.0 + 62.0 * f;
            double a = kw * 1000.0 / v;
            double soc = 18.2 + 62.2 * Math.pow(f, 0.88);
            s.add(ms, v, a, kw, soc, 80.0);
        }
        s.close(ChargeRules.Reason.FINISHED.name());
        ChargeLog.Summary sum = ChargeLog.summarise(log.readTrace(start), ChargeRules.Reason.FINISHED.name());
        sum.provider = "Shell Recharge";
        log.record(sum);
    }

    private static void seedDcUltra(ChargeLog log, long start) {
        ChargeLog.Session s = log.open(start, "DC", false, PACK_KWH, "car");
        int steps = 57; // 20 s intervals over 19 min
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            long ms = i * 20_000L;
            double kw;
            if (f < 0.07) {
                kw = 110.0 + (f / 0.07) * 232.0;
            } else if (f < 0.38) {
                kw = 342.0 - (f - 0.07) * 85.0;
            } else if (f < 0.72) {
                kw = 315.6 - ((f - 0.38) / 0.34) * 135.0;
            } else {
                kw = 180.6 - ((f - 0.72) / 0.28) * 88.0;
            }
            double v = 732.0 + 60.0 * f;
            double a = kw * 1000.0 / v;
            double soc = 14.5 + 65.7 * Math.pow(f, 0.84);
            s.add(ms, v, a, kw, soc, 80.0);
        }
        s.close(ChargeRules.Reason.FINISHED.name());
        ChargeLog.Summary sum = ChargeLog.summarise(log.readTrace(start), ChargeRules.Reason.FINISHED.name());
        sum.provider = "Gentari 350 kW";
        sum.chargerKwh = Math.round(sum.carKwh / 0.935 * 10.0) / 10.0;
        sum.tripKwh = 48.2;
        sum.tripAvg = 17.8;
        sum.tripSpeed = 68.0;
        sum.tripSeconds = 14340.0;
        sum.tripKm = 271.0;
        sum.tripKmReal = true;
        sum.tripMotionKwh = 43.6;
        log.record(sum);
    }
}
