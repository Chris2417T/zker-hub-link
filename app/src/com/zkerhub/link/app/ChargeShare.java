package com.zkerhub.link.app;

import java.util.List;

/**
 * Compact URL-hash encoder for sharing a charging session as a single static QR code.
 * Encodes session summary + up to {@link Theme#CHARGE_SHARE_POINTS} downsampled (kW, V, A, SoC%) points
 * into a binary payload wrapped in Base64url inside {@code #v1=...}, so nothing is ever sent to a server.
 */
final class ChargeShare {
    private static final int VERSION = 1;
    private static final int HEADER_BYTES = 26;
    private static final int POINT_BYTES = 8;
    private static final int NONE_U16 = 0xFFFF;
    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private ChargeShare() {
    }

    /** True when a base URL is set; a build without the charge_share_url resource (the public repo) has no Share. */
    static boolean available(String baseUrl) {
        return baseUrl != null && !baseUrl.trim().isEmpty();
    }

    /** Builds the full shareable URL ({@code <base>#v1=<base64url>}) for one charging session. */
    static String url(String baseUrl, ChargeLog.Summary s, List<ChargeMath.Pt> pts, double todayCapacity, int maxPoints) {
        return baseUrl + "#v1=" + encodePayload(s, pts, todayCapacity, maxPoints);
    }

    /** Encodes the session into a Base64url string (header + evenly downsampled curve points). */
    static String encodePayload(ChargeLog.Summary s, List<ChargeMath.Pt> pts, double todayCapacity, int maxPoints) {
        int n = pts == null || pts.isEmpty() ? 0 : Math.min(maxPoints, pts.size());
        byte[] buf = new byte[HEADER_BYTES + n * POINT_BYTES];
        int p = 0;
        buf[p++] = (byte) VERSION;
        long startSec = Math.max(0L, s.start / 1000L);
        buf[p++] = (byte) ((startSec >>> 24) & 0xFF);
        buf[p++] = (byte) ((startSec >>> 16) & 0xFF);
        buf[p++] = (byte) ((startSec >>> 8) & 0xFF);
        buf[p++] = (byte) (startSec & 0xFF);
        long durSec = Math.max(0L, Math.min(0xFFFFFFL, s.durationMs / 1000L));
        buf[p++] = (byte) ((durSec >>> 16) & 0xFF);
        buf[p++] = (byte) ((durSec >>> 8) & 0xFF);
        buf[p++] = (byte) (durSec & 0xFF);

        boolean hasCarSoc = pts != null && ChargePlot.hasRecordedSoc(pts);
        double targetSoc = pts == null ? Double.NaN : ChargePlot.latestTargetSoc(pts);
        int plugCode = "AC".equals(ChargeText.plugKind(s.plug)) ? 1 : "DC".equals(ChargeText.plugKind(s.plug)) ? 2 : 0;
        int flags = plugCode
                | (s.late ? 4 : 0)
                | (hasCarSoc ? 8 : 0)
                | (!Double.isNaN(targetSoc) ? 16 : 0);
        buf[p++] = (byte) flags;

        double capacity = ChargeSessions.capacity(s, todayCapacity);
        double peakKw = pts == null ? Double.NaN : ChargePlot.top(pts, ChargePlot.POWER);
        if (peakKw <= 0) {
            peakKw = Double.NaN;
        }
        double avgKw = ChargeText.avgKw(s.carKwh, s.durationMs);

        p = putU16(buf, p, scale(s.carKwh, 100));
        // a late charge's charger kWh covers the whole charge, not the window the app saw: the card gets none (O16)
        p = putU16(buf, p, scale(s.late ? Double.NaN : s.chargerKwh, 100));
        p = putU16(buf, p, scale(capacity, 10));
        p = putU16(buf, p, scale(s.startPct, 10));
        p = putU16(buf, p, scale(s.endPct, 10));
        p = putU16(buf, p, scale(targetSoc, 10));
        p = putU16(buf, p, scale(peakKw, 10));
        p = putU16(buf, p, scale(avgKw, 10));
        buf[p++] = (byte) n;

        if (n > 0) {
            int total = pts.size();
            for (int i = 0; i < n; i++) {
                int idx = n == 1 ? 0 : (int) Math.round((double) i * (total - 1) / (n - 1));
                ChargeMath.Pt pt = pts.get(idx);
                p = putU16(buf, p, scale(pt.kw, 10));
                p = putU16(buf, p, scale(pt.volts, 10));
                p = putU16(buf, p, scale(pt.amps, 10));
                p = putU16(buf, p, scale(pt.soc, 10));
            }
        }
        return base64Url(buf);
    }

    private static int scale(double v, int mult) {
        if (Double.isNaN(v) || Double.isInfinite(v) || v < 0) {
            return NONE_U16;
        }
        long r = Math.round(v * mult);
        return r >= NONE_U16 ? NONE_U16 - 1 : (int) r;
    }

    private static int putU16(byte[] buf, int p, int val) {
        buf[p++] = (byte) ((val >>> 8) & 0xFF);
        buf[p++] = (byte) (val & 0xFF);
        return p;
    }

    static String base64Url(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 4 + 2) / 3);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int b1 = i < data.length ? data[i++] & 0xFF : -1;
            int b2 = i < data.length ? data[i++] & 0xFF : -1;
            out.append(B64.charAt(b0 >>> 2));
            out.append(B64.charAt(((b0 & 3) << 4) | (b1 < 0 ? 0 : (b1 >>> 4))));
            if (b1 >= 0) {
                out.append(B64.charAt(((b1 & 0x0F) << 2) | (b2 < 0 ? 0 : (b2 >>> 6))));
            }
            if (b2 >= 0) {
                out.append(B64.charAt(b2 & 0x3F));
            }
        }
        return out.toString();
    }
}
