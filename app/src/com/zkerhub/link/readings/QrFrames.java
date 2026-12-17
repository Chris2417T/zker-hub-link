package com.zkerhub.link.readings;

import io.nayuki.qrcodegen.QrCode;
import io.nayuki.qrcodegen.QrSegment;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * "ZKP1" animated-QR framing (protocol/zkp1-qr-transfer.md). The capture text is gzipped, Base45-encoded and cut into
 * chunks; each QR frame carries one chunk behind a header:
 *
 * <pre>ZKP1:&lt;transfer id&gt;:&lt;index 1..n&gt;:&lt;n&gt;:&lt;CRC-32 of the gzip bytes, 8 hex&gt;:&lt;Base45 chunk&gt;</pre>
 *
 * Every character is in the QR alphanumeric set. The car loops the frames; the phone keeps chunks by index until it
 * has all n, joins them, Base45-decodes, checks the CRC and gunzips. A missed frame just comes round again.
 * Pure Java: the decoder here is what the tests (and the phone implementation) follow.
 */
public final class QrFrames {
    public static final String MAGIC = "ZKP1";
    /** Base45 characters per frame. With the header, a full frame needs QR version 20 (97 modules) at ECC M. */
    public static final int DEFAULT_CHUNK_CHARS = 900;

    /** QR density presets on the car screen, from densest (default) to standard v20. Zero ZKP1 protocol changes. */
    public static final int[] DENSITY_CHUNKS = {2780, 2180, 1650, 900};
    public static final String[] DENSITY_NAME = {"Max (v32)", "High (v28)", "Dense (v24)", "Standard (v20)"};
    public static final boolean[] DENSITY_ECC_LOW = {true, true, true, false};
    /** Start with the most dense QR by default (~3.1x fewer frames than v20). */
    public static final int DEFAULT_DENSITY = 0;

    /** UI speed presets on the QR screen (ms per frame): Fastest -> Slowest. */
    public static final long[] UI_SPEED_MS = {100, 200, 280, 500, 800};
    public static final String[] UI_SPEED_NAME = {"Fastest", "Fast", "Medium", "Slow", "Slowest"};
    /** Slider track stops (ms per frame), from fastest (80 ms / 12.5 fps) to slowest (1000 ms / 1.0 fps). */
    public static final long[] SLIDER_MS = {
            80, 100, 120, 140, 160, 180, 200, 240, 280, 340, 420, 500, 600, 700, 800, 900, 1000
    };
    public static final long SLIDER_MIN_MS = 80;
    public static final long SLIDER_MAX_MS = 1000;
    public static final long SLIDER_STEP_MS = 20;

    public static QrCode.Ecc eccForDensity(int density) {
        int i = Math.max(0, Math.min(DENSITY_ECC_LOW.length - 1, density));
        return DENSITY_ECC_LOW[i] ? QrCode.Ecc.LOW : QrCode.Ecc.MEDIUM;
    }

    public static int chunksForDensity(int density) {
        int i = Math.max(0, Math.min(DENSITY_CHUNKS.length - 1, density));
        return DENSITY_CHUNKS[i];
    }

    public static long clampSpeedMs(long ms) {
        return Math.max(SLIDER_MIN_MS, Math.min(SLIDER_MAX_MS, ms));
    }

    /** Nearest slider stop index (0 .. SLIDER_MS.length - 1) for a frame interval in ms. */
    public static int nearestSliderIndex(long ms) {
        int best = 0;
        long bestDiff = Long.MAX_VALUE;
        for (int i = 0; i < SLIDER_MS.length; i++) {
            long d = Math.abs(SLIDER_MS[i] - ms);
            if (d < bestDiff) {
                bestDiff = d;
                best = i;
            }
        }
        return best;
    }

    /** Steps a 0-based frame index by {@code delta}, wrapping around [0, total). */
    public static int stepFrame(int index, int delta, int total) {
        if (total <= 0) {
            return 0;
        }
        int r = (index + delta) % total;
        return r < 0 ? r + total : r;
    }

    /**
     * Encodes every frame into a {@link QrCode} locked to one uniform QR version across the entire loop so the shorter
     * last frame never jumps dot size. {@code boostEcl = true} automatically upgrades the shorter last frame's ECC.
     */
    public static List<QrCode> render(List<String> frames, QrCode.Ecc ecc) {
        List<QrCode> codes = new ArrayList<>(frames.size());
        if (frames.isEmpty()) {
            return codes;
        }
        // Pick the longest frame (penultimate frame has both max chunk length and max index digits) to fix minVersion.
        int longest = 0;
        for (int i = 1; i < frames.size(); i++) {
            if (frames.get(i).length() > frames.get(longest).length()) {
                longest = i;
            }
        }
        QrCode probe = QrCode.encodeSegments(QrSegment.makeSegments(frames.get(longest)), ecc,
                QrCode.MIN_VERSION, QrCode.MAX_VERSION, -1, true);
        int minVersion = probe.version;
        for (int i = 0; i < frames.size(); i++) {
            if (i == longest) {
                codes.add(probe);
            } else {
                codes.add(QrCode.encodeSegments(QrSegment.makeSegments(frames.get(i)), ecc,
                        minVersion, QrCode.MAX_VERSION, -1, true));
            }
        }
        return codes;
    }

    private QrFrames() {
    }

    public static byte[] gzip(String text) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            GZIPOutputStream gz = new GZIPOutputStream(bytes);
            gz.write(text.getBytes(StandardCharsets.UTF_8));
            gz.close();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String gunzip(byte[] data) {
        try {
            InputStream in = new GZIPInputStream(new ByteArrayInputStream(data));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Not valid gzip", e);
        }
    }

    public static String crcHex(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length);
        return String.format(Locale.US, "%08X", crc.getValue());
    }

    /** Frames for the text. {@code transferId}: 4 characters of [0-9A-Z]. */
    public static List<String> encode(String text, String transferId, int chunkChars) {
        if (!transferId.matches("[0-9A-Z]{4}")) {
            throw new IllegalArgumentException("transfer id must be 4 characters of 0-9A-Z");
        }
        if (chunkChars < 3) {
            throw new IllegalArgumentException("chunk too small");
        }
        byte[] gz = gzip(text);
        String b45 = Base45.encode(gz);
        String crc = crcHex(gz);
        int total = Math.max(1, (b45.length() + chunkChars - 1) / chunkChars);
        List<String> frames = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            String chunk = b45.substring(i * chunkChars, Math.min(b45.length(), (i + 1) * chunkChars));
            frames.add(MAGIC + ":" + transferId + ":" + (i + 1) + ":" + total + ":" + crc + ":" + chunk);
        }
        return frames;
    }

    /** How long the QR screen stays: this many full passes of the frames at the current speed, within the limits. */
    public static final int HOLD_PASSES = 6;

    /** The QR speeds, in the order the screen offers them: how long each frame shows. */
    public static final long[] SPEED_MS = {200, 330, 500};
    public static final String[] SPEED_NAME = {"Fast", "Medium", "Slow"};

    /** The QR screen stays at least this long and at most that, whatever the passes say. */
    public static final long MIN_MS = 3 * 60_000;
    public static final long MAX_MS = 30 * 60_000;

    /** The pass the {@code shown}th frame (counted from 1) belongs to, counted from 1. */
    public static int pass(int shown, int frames) {
        return (Math.max(1, shown) - 1) / frames + 1;
    }

    /** True when the screen closes: past the maximum, or past the minimum with {@link #HOLD_PASSES} passes of frames shown. */
    public static boolean done(int shown, int frames, long elapsedMs, long minMs, long maxMs) {
        if (elapsedMs > maxMs) {
            return true;
        }
        return elapsedMs >= minMs && shown >= (long) HOLD_PASSES * frames;
    }

    public static long holdMs(int frames, long frameMs, long minMs, long maxMs) {
        return Math.max(minMs, Math.min(maxMs, (long) HOLD_PASSES * frames * frameMs));
    }

    /** Builds the capture text for a given "now". */
    public interface TextSource {
        String text(long now);
    }

    /** The transfer on show: showing the same profile again with the capture unchanged keeps its text, frames and id. */
    public static final class Memo {
        private String profile;
        private String text;
        private String id;
        private long now;
        private List<String> frames;

        /** @return true when a new transfer was built, false when the one held was kept. */
        public boolean prepare(String profileKey, TextSource source, long nowIfNew, String newId, int chunkChars) {
            if (text != null && profileKey.equals(profile) && text.equals(source.text(now))) {
                return false;
            }
            profile = profileKey;
            now = nowIfNew;
            id = newId;
            text = source.text(nowIfNew);
            frames = encode(text, newId, chunkChars);
            return true;
        }

        /** Forgets the held transfer: the next prepare builds a new one. */
        public void clear() {
            profile = null;
            text = null;
            id = null;
            frames = null;
        }

        public String text() {
            return text;
        }

        public String id() {
            return id;
        }

        public List<String> frames() {
            return frames;
        }
    }

    /** Collects scanned frames in any order, with repeats; the reference decoder for the phone side. */
    public static final class Assembler {
        private String transferId;
        private String crc;
        private String[] chunks;
        private int have;

        /** @return true when the frame was new and accepted. Frames from another transfer reset the assembler. */
        public boolean accept(String frame) {
            String[] parts = frame.split(":", 6);
            if (parts.length != 6 || !MAGIC.equals(parts[0])) {
                return false;
            }
            int index;
            int total;
            try {
                index = Integer.parseInt(parts[2]);
                total = Integer.parseInt(parts[3]);
            } catch (NumberFormatException e) {
                return false;
            }
            if (total < 1 || index < 1 || index > total) {
                return false;
            }
            if (chunks == null || !parts[1].equals(transferId) || !parts[4].equals(crc) || chunks.length != total) {
                transferId = parts[1];
                crc = parts[4];
                chunks = new String[total];
                have = 0;
            }
            if (chunks[index - 1] != null) {
                return false;
            }
            chunks[index - 1] = parts[5];
            have++;
            return true;
        }

        public int received() {
            return have;
        }

        public int total() {
            return chunks == null ? 0 : chunks.length;
        }

        public boolean complete() {
            return chunks != null && have == chunks.length;
        }

        /** The original text; throws if incomplete or the CRC does not match. */
        public String text() {
            if (!complete()) {
                throw new IllegalStateException("missing frames: " + have + "/" + total());
            }
            StringBuilder sb = new StringBuilder();
            for (String c : chunks) {
                sb.append(c);
            }
            byte[] gz = Base45.decode(sb.toString());
            if (!crcHex(gz).equals(crc)) {
                throw new IllegalArgumentException("CRC mismatch");
            }
            return gunzip(gz);
        }
    }
}
