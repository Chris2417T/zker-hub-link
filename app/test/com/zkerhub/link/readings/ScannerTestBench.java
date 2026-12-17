package com.zkerhub.link.readings;

import io.nayuki.qrcodegen.QrCode;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Builds the scanner test bench: one HTML page that loops QR transfers for each phone-side check in the scanner spec
 * (handoff/reading-lab-scan-car-probe/SPEC.md T3, plus the refuse cases #39-43), with each check's expected result.
 * Every QR frame is made by the car's own QrFrames and QR encoder, so the phone sees what the car would show.
 * All captures are synthetic and deterministic. The page design lives in scanner-test-bench.template.html.
 * Usage: java -cp <classes>;<test-classes> com.zkerhub.link.readings.ScannerTestBench <template> <out html>
 */
public final class ScannerTestBench {
    private static final long T0 = 1_792_200_000_000L;
    private static final String MARK = "/*BENCH_DATA*/null";

    private final Json.Obj sets = Json.obj();

    public static void main(String[] args) throws Exception {
        String template = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        if (!template.contains(MARK)) {
            throw new IllegalStateException("Template has no " + MARK);
        }
        ScannerTestBench b = new ScannerTestBench();

        String summary = FixtureGen.sample(false).toJsonLines(Capture.Profile.SUMMARY, T0 + 420_000);
        String full = FixtureGen.sample(true).toJsonLines(Capture.Profile.FULL, T0 + 420_000);
        b.transfer("summary", "Summary capture (the handoff fixture)", summary, "S0K1", QrFrames.DEFAULT_CHUNK_CHARS, true);
        b.transfer("full", "Full capture (the handoff fixture)", full, "F0K2", QrFrames.DEFAULT_CHUNK_CHARS, true);

        List<String> tampered = QrFrames.encode(summary, "T0K4", 300);
        String victim = tampered.get(1);
        char last = victim.charAt(victim.length() - 1);
        tampered.set(1, victim.substring(0, victim.length() - 1) + (last == '0' ? '1' : '0'));
        b.frames("tampered", "Summary with frame 2 changed (the handoff fixture)", tampered, Json.obj()
                .put("transferId", "T0K4").put("result", "damaged: checksum does not match"));

        b.transfer("notProbeText", "Plain text, not a capture", "hello\n", "H0K6", QrFrames.DEFAULT_CHUNK_CHARS, false);
        b.transfer("notProbePhone", "A phone Reading Lab capture, not a car capture", phoneCapture(), "P0K7",
                QrFrames.DEFAULT_CHUNK_CHARS, false);
        b.transfer("broken", "Summary with 2 lines that are not JSON", broken(summary), "B0K5", QrFrames.DEFAULT_CHUNK_CHARS, true);
        b.transfer("watched", "Guided steps as the car records them (21 and 600 first values)", watched(), "W0K8",
                QrFrames.DEFAULT_CHUNK_CHARS, true);
        b.transfer("large", "Full capture at a real catalogue's size (about 9,000 constants)", large(), "L0K9",
                QrFrames.DEFAULT_CHUNK_CHARS, true);

        List<String> unrelated = new ArrayList<>();
        unrelated.add("https://example.com/not-a-car-probe");
        unrelated.add("Hello from a poster");
        unrelated.add("ZKP2:AB12:1:1:00000000:AA");
        b.frames("unrelated", "Three QR codes that are not car probe frames", unrelated, Json.obj().put("result", "ignored"));

        Json.Obj data = Json.obj().put("encoder", "car probe QrFrames, QR ECC M, " + QrFrames.DEFAULT_CHUNK_CHARS + "-character chunks")
                .put("probeVersion", BuildInfo.LABEL).put("sets", b.sets);
        // "</" would end the script element early
        String html = template.replace(MARK, data.toString().replace("</", "<\\/"));
        Path out = Paths.get(args[1]);
        Files.write(out, html.getBytes(StandardCharsets.UTF_8));
        System.out.println("wrote " + out + " (" + html.length() / 1024 + " KB)");
    }

    /** A text sent as a transfer, with what the phone should report for it. */
    private void transfer(String key, String title, String text, String id, int chunk, boolean car) throws Exception {
        List<String> frames = QrFrames.encode(text, id, chunk);
        byte[] gz = QrFrames.gzip(text);
        int lines = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        frames(key, title, frames, Json.obj().put("transferId", id).put("crc", QrFrames.crcHex(gz)).put("gzipBytes", gz.length)
                .put("textBytes", text.getBytes(StandardCharsets.UTF_8).length).put("lines", lines).put("sha256", sha256(text))
                .put("carCapture", car));
        System.out.println(key + ": " + frames.size() + " frames, CRC " + QrFrames.crcHex(gz) + ", " + text.length() + " chars");
    }

    private void frames(String key, String title, List<String> frames, Json.Obj facts) throws Exception {
        Json.Arr images = Json.arr();
        Json.Arr texts = Json.arr();
        int version = 0;
        for (String f : frames) {
            QrCode qr = QrCode.encodeText(f, QrCode.Ecc.MEDIUM);
            version = Math.max(version, qr.version);
            images.add(png(qr));
            texts.add(f);
        }
        sets.put(key, Json.obj().put("title", title).put("frames", frames.size()).put("qrVersion", version).put("facts", facts)
                .put("images", images).put("text", texts));
    }

    /** One frame as the car draws it: one pixel per module and a 4-module white border. */
    private static String png(QrCode qr) throws Exception {
        int border = 4;
        int size = qr.size + border * 2;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                img.setRGB(x, y, qr.getModule(x - border, y - border) ? 0x000000 : 0xFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    /** Shaped like a Zker Hub Reading Lab capture: its own session line and protocol, never car-probe-v1. */
    private static String phoneCapture() {
        StringBuilder sb = new StringBuilder();
        sb.append(Json.obj().put("type", "session").put("v", 2).put("at", T0).put("appVersion", "0.3.15")
                .put("protocol", "climate-basics").put("protocolTitle", "Climate basics").put("intervalMs", 5000)).append('\n');
        for (int i = 0; i < 40; i++) {
            sb.append(Json.obj().put("type", "read").put("at", T0 + i * 5000L).put("endpoint", "status")
                    .put("phase", i < 6 ? "baseline" : "step").put("httpStatus", 200)
                    .put("changes", Json.arrOf(Json.obj().put("path", "climateStatus.interiorTemp")
                            .put("before", String.valueOf(31 - i / 8)).put("after", String.valueOf(31 - (i + 1) / 8))))).append('\n');
        }
        sb.append(Json.obj().put("type", "end").put("at", T0 + 200_000).put("reason", "finished")).append('\n');
        return sb.toString();
    }

    /** The summary with line 4 cut short and line 11 replaced by plain text. */
    private static String broken(String summary) {
        String[] lines = summary.split("\n", -1);
        lines[3] = "{\"type\":";
        lines[10] = "not json";
        return String.join("\n", lines);
    }

    /** Guided steps as GuidedSession writes them: a first value for every watch, then the real changes. */
    private static String watched() {
        Capture c = new Capture(T0, "0.1.0");
        c.section(T0 + 1_000, "vehicle", 35, "ok", Json.obj().put("status", "connected").put("connectMs", 31), null);
        String gear = "ecarx:sensorEvent:0x00200200";
        String view = "ecarx:function:0x2031FE00";
        long s = T0 + 60_000;

        c.marker(s, "gear", 0, GuidedSession.STEPS.get(0).instruction, null, "started");
        firstValues(c, "gear", s, 0);
        c.read(s + 4_100, gear, "gear", 4_100L, "2097712", "2097728");
        c.read(s + 4_120, view, "gear", 4_120L, "2", "1");
        c.read(s + 9_600, gear, "gear", 9_600L, "2097728", "2097712");
        c.read(s + 9_700, view, "gear", 9_700L, "1", "2");
        c.marker(s + 15_000, "gear", 0, GuidedSession.STEPS.get(0).instruction, GuidedSession.STEPS.get(0).question, "Yes");

        s += 30_000;
        c.marker(s, "sentry", 2, GuidedSession.STEPS.get(2).instruction, null, "started");
        firstValues(c, "sentry", s, 0);
        c.marker(s + 120_000, "sentry", 2, GuidedSession.STEPS.get(2).instruction, GuidedSession.STEPS.get(2).question, "timeout");

        s += 125_000;
        c.marker(s, "acLimit", 4, GuidedSession.STEPS.get(4).instruction, null, "started");
        firstValues(c, "acLimit", s, 579);
        String limit = "ecarx:function:0x24FFFF01";
        c.read(s + 16_000, limit, "acLimit", 16_000L, "32", "16");
        c.read(s + 31_500, limit, "acLimit", 31_500L, "16", "8");
        c.read(s + 47_000, limit, "acLimit", 47_000L, "8", "32");
        c.read(s + 47_200, "ecarx:customize:0x24140200@0x80000000", "acLimit", 47_200L, "!no such method", "13.9");
        c.marker(s + 60_000, "acLimit", 4, GuidedSession.STEPS.get(4).instruction, GuidedSession.STEPS.get(4).question, "32-16-8-32");
        return c.toJsonLines(Capture.Profile.SUMMARY, s + 61_000);
    }

    /** The 21 known signals' first values, plus `extra` charging-domain IDs (the AC step watches about 600). */
    private static void firstValues(Capture c, String stepId, long s, int extra) {
        Random r = new Random(stepId.hashCode());
        for (VehicleSignals.Signal sig : VehicleSignals.ALL) {
            String value = sig.key.equals("gear") ? "2097712" : sig.key.equals("factory360") ? "2"
                    : sig.key.startsWith("charge") && sig.kind == VehicleSignals.Kind.CUSTOMIZE ? "!no such method" : String.valueOf(r.nextInt(3));
            c.read(s + 10, sig.endpoint(), stepId, 10L, null, value);
        }
        if (extra > 0) {
            c.read(s + 12, "ecarx:function:0x24FFFF01", stepId, 12L, null, "32");
        }
        for (int i = 1; i < extra; i++) {
            c.read(s + 12, "ecarx:function:" + VehicleSignals.hex(0x24000000 | (i * 0x100)), stepId, 12L, null, String.valueOf(r.nextInt(5)));
        }
    }

    /** A full capture with a catalogue the size a real head unit reports, with readable constant names. */
    private static String large() {
        String[] domains = {"charging", "climate", "seat", "light", "door", "window", "mirror", "drive", "parking", "media",
                "display", "safety", "battery", "power", "camera"};
        String[] words = {"MODE", "LEVEL", "STATE", "SWITCH", "TARGET", "LIMIT", "TIMER", "AUTO", "LEFT", "RIGHT", "FRONT",
                "REAR", "SPEED", "TEMP", "CURRENT", "VOLTAGE", "REQUEST", "STATUS", "ENABLE", "WARNING"};
        Random r = new Random(7);
        Json.Obj constants = Json.obj();
        int id = 0x20100000;
        for (int i = 0; i < 150; i++) {
            String domain = domains[i % domains.length];
            Json.Obj fields = Json.obj();
            for (int j = 0; j < 60; j++) {
                String name = "SETTING_FUNC_" + domain.toUpperCase() + "_" + words[r.nextInt(words.length)] + "_" + words[r.nextInt(words.length)] + "_" + j;
                id += 0x100;
                fields.put(name, VehicleSignals.hex(id));
            }
            constants.put("com.ecarx.xui.adaptapi.car." + domain + ".I" + Character.toUpperCase(domain.charAt(0)) + domain.substring(1) + i, fields);
        }
        Capture c = new Capture(T0, "0.1.0");
        c.section(T0 + 1_000, "platform", 182, "ok", Json.obj().put("displayId", "zeekr_dhu_sa8295_ovs-userdebug 12")
                .put("android", "12 / API 32").put("container", "vlite"), null);
        c.section(T0 + 2_000, "catalogue", 2400, "ok", Json.obj().put("status", "connected").put("classCount", 1830)
                .put("interfaceCount", 150).put("constantCount", 9000).put("writeLikeMethods", 12).put("chargeDomainCount", 0),
                Json.obj().put("constants", constants));
        return c.toJsonLines(Capture.Profile.FULL, T0 + 420_000);
    }

    private static String sha256(String text) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
