package com.zkerhub.link.readings;

import io.nayuki.qrcodegen.QrCode;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Writes the cross-language test fixtures for Zker Hub's "Scan car probe" (handoff/reading-lab-scan-car-probe/).
 * The captures are SYNTHETIC: built with the real Capture/QrFrames code and plausible values, not read from a car.
 * Deterministic: the same output on every run, so the fixtures can be checked in.
 * Usage: java -cp <classes>;<test-classes> com.zkerhub.link.readings.FixtureGen <out dir>
 */
public final class FixtureGen {
    /** Fixed, so the fixtures stay byte-identical whatever the current build number is. */
    private static final String FIXTURE_APP_VERSION = "0.1.0";
    private static final long T0 = 1_792_200_000_000L; // fixed start time, 2026-10-17 (UTC)

    public static void main(String[] args) throws Exception {
        Path out = Paths.get(args[0]);
        Files.createDirectories(out);

        Capture summary = sample(false);
        String summaryText = summary.toJsonLines(Capture.Profile.SUMMARY, T0 + 420_000);
        Capture full = sample(true);
        String fullText = full.toJsonLines(Capture.Profile.FULL, T0 + 420_000);

        List<String> summaryFrames = QrFrames.encode(summaryText, "S0K1", QrFrames.DEFAULT_CHUNK_CHARS);
        List<String> fullFrames = QrFrames.encode(fullText, "F0K2", QrFrames.DEFAULT_CHUNK_CHARS);
        List<String> smallFrames = QrFrames.encode(summaryText, "C0K3", 120);
        List<String> single = QrFrames.encode("{\"type\":\"session\",\"v\":1}\n", "ONE1", QrFrames.DEFAULT_CHUNK_CHARS);
        List<String> tampered = QrFrames.encode(summaryText, "T0K4", 300);
        String victim = tampered.get(1);
        char last = victim.charAt(victim.length() - 1);
        tampered.set(1, victim.substring(0, victim.length() - 1) + (last == '0' ? '1' : '0'));

        write(out.resolve("summary.jsonl"), summaryText);
        write(out.resolve("summary.frames.txt"), String.join("\n", summaryFrames) + "\n");
        write(out.resolve("full.jsonl"), fullText);
        write(out.resolve("full.frames.txt"), String.join("\n", fullFrames) + "\n");
        write(out.resolve("small-chunks.frames.txt"), String.join("\n", smallFrames) + "\n");
        write(out.resolve("single.frames.txt"), String.join("\n", single) + "\n");
        write(out.resolve("tampered.frames.txt"), String.join("\n", tampered) + "\n");

        StringBuilder expected = new StringBuilder("{\n");
        expected.append("  \"note\": \"Synthetic captures made with the probe's own Capture and QrFrames code (probe v")
                .append(FIXTURE_APP_VERSION).append("). Values are plausible, not read from a car.\",\n");
        entry(expected, "summary", summaryText, summaryFrames, "S0K1");
        expected.append(",\n");
        entry(expected, "full", fullText, fullFrames, "F0K2");
        expected.append(",\n");
        expected.append("  \"smallChunks\": {\"frames\": ").append(smallFrames.size())
                .append(", \"decodesTo\": \"summary.jsonl\"},\n");
        expected.append("  \"single\": {\"frames\": 1, \"text\": ").append(Json.stringify("{\"type\":\"session\",\"v\":1}\n")).append("},\n");
        expected.append("  \"tampered\": {\"frames\": ").append(tampered.size())
                .append(", \"result\": \"CRC mismatch: frame 2 has its last character changed\"}\n");
        expected.append("}\n");
        write(out.resolve("expected.json"), expected.toString());

        write(out.resolve("car-screen-simulator.html"), simulator(summaryFrames, fullFrames));
        System.out.println("summary: " + summaryFrames.size() + " frames, full: " + fullFrames.size() + " frames -> " + out);
    }

    private static void entry(StringBuilder sb, String name, String text, List<String> frames, String id) throws Exception {
        int lines = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        byte[] gz = QrFrames.gzip(text);
        sb.append("  \"").append(name).append("\": {\"transferId\": \"").append(id).append("\", \"frames\": ").append(frames.size())
                .append(", \"crc\": \"").append(QrFrames.crcHex(gz)).append("\", \"gzipBytes\": ").append(gz.length)
                .append(", \"textChars\": ").append(text.length()).append(", \"lines\": ").append(lines)
                .append(", \"textSha256\": \"").append(sha256(text)).append("\"}");
    }

    /** A capture shaped like a real run: every section, every guided step, a few signal changes. */
    static Capture sample(boolean withDetail) {
        Random r = new Random(42);
        Capture c = new Capture(T0, FIXTURE_APP_VERSION);
        long t = T0 + 1_000;
        c.section(t, "platform", 182, "ok", Json.obj()
                .put("displayId", "zeekr_dhu_sa8295_ovs-userdebug 12").put("platform", "msmnile")
                .put("android", "12 / API 32").put("buildModelReported", "Google Pixel 3a").put("buildLooksSpoofed", true)
                .put("container", "vlite").put("installer", "com.puneetlj.box").put("apkBytes", 57344)
                .put("abis", Json.arrOf("arm64-v8a", "armeabi-v7a")).put("locale", "en_SG").put("timezone", "Asia/Singapore"),
                withDetail ? Json.obj().put("props", Json.obj().put("ro.build.display.id", "zeekr_dhu_sa8295_ovs-userdebug 12")
                        .put("ro.board.platform", "msmnile").put("ro.zeekr.version", null)) : null);
        c.section(t + 200, "device", 64, "ok", Json.obj().put("sleepSinceBootMin", 812).put("awakeSinceBootMin", 95)
                .put("displays", Json.arrOf(Json.obj().put("id", 0).put("name", "Built-in Screen").put("size", "2560x1440")
                        .put("densityDpi", 240).put("refreshHz", 60.0).put("state", 2)))
                .put("memTotalMb", 11520).put("memAvailMb", 4210).put("thermalStatus", 0)
                .put("network", Json.obj().put("activeNetwork", true).put("defaultTransports", Json.arrOf("cellular"))
                        .put("interfacesUp", Json.arrOf("rmnet_data0", "wlan0", "lo (loopback)")))
                .put("androidCarClass", false).put("cameraPermission", false), null);
        c.section(t + 300, "cameras", 41, "ok", Json.obj().put("permission", false).put("ids", Json.arrOf("0", "1", "2"))
                .put("cameras", Json.arrOf(
                        Json.obj().put("id", "0").put("facing", "front").put("level", 2).put("largestSurfaceTexture", "1920x1080"),
                        Json.obj().put("id", "1").put("facing", "back").put("level", 2).put("largestSurfaceTexture", "1920x1080"),
                        Json.obj().put("id", "2").put("facing", "external").put("level", 2).put("largestSurfaceTexture", "1280x5140")))
                .put("compositeSize", "1280x5140").put("compositeId", "2")
                .put("availability", Json.obj().put("states", Json.obj().put("0", "available").put("1", "available").put("2", "available"))
                        .put("replayCount", 3)), null);
        c.section(t + 400, "codecs", 230, "ok", Json.obj().put("video/avc", Json.arrOf(Json.obj().put("name", "c2.qti.avc.encoder")
                .put("hardware", true).put("maxInstances", 16).put("surfaceInput", true))), null);
        c.section(t + 700, "gl", 18, "ok", Json.obj().put("egl", "1.5").put("renderer", "Adreno (TM) 690")
                .put("version", "OpenGL ES 3.2").put("oesExternalImage", true).put("maxTextureSize", 16384), null);
        c.section(t + 800, "vehicle", 35, "ok", Json.obj().put("status", "connected").put("connectMs", 31)
                .put("values", Json.obj()
                        .put("gear", Json.obj().put("endpoint", "ecarx:sensorEvent:0x00200200").put("value", "2097712").put("error", null).put("us", 210))
                        .put("speed", Json.obj().put("endpoint", "ecarx:sensorValue:0x00100100").put("value", "0.0").put("error", null).put("us", 150))
                        .put("chargeCurrent", Json.obj().put("endpoint", "ecarx:customize:0x24140200@0x80000000").put("value", null)
                                .put("error", "no such method").put("us", 40))), null);
        Json.Obj constants = Json.obj();
        if (withDetail) {
            for (int i = 0; i < 40; i++) {
                Json.Obj fields = Json.obj();
                for (int j = 0; j < 60; j++) {
                    fields.put("SETTING_FUNC_" + Integer.toString(r.nextInt(1 << 20), 36).toUpperCase() + "_" + j,
                            VehicleSignals.hex(0x20000000 | r.nextInt(0x0FFFFFFF)));
                }
                constants.put("com.ecarx.xui.adaptapi.car.vehicle.IFeature" + i, fields);
            }
        }
        c.section(t + 900, "catalogue", 2400, "ok", Json.obj().put("status", "connected").put("methodCount", 41)
                .put("writeLikeMethods", 12).put("ecarxJars", Json.arrOf("/system/framework/ecarx-adaptapi.jar"))
                .put("classCount", 1830).put("interfaceCount", 212).put("constantCount", 9120)
                .put("chargeCandidates", Json.arrOf(Json.obj().put("name", "ICharging.SETTING_FUNC_CHARGING_CURRENT_LIMIT")
                        .put("id", "0x24FFFF01").put("function", "32").put("customize", "!no such method")))
                .put("chargeDomainCount", 2).put("chargeDomainIds", Json.arrOf("0x24FFFF01", "0x24140200")),
                withDetail ? Json.obj().put("constants", constants) : null);

        long s = T0 + 60_000;
        String gear = "ecarx:sensorEvent:0x00200200";
        c.marker(s, "gear", 0, GuidedSession.STEPS.get(0).instruction, null, "started");
        c.read(s + 10, gear, "gear", 10L, null, "2097712");
        c.read(s + 4_100, gear, "gear", 4_100L, "2097712", "2097728");
        c.read(s + 4_120, "ecarx:function:0x2031FE00", "gear", 4_120L, "2", "1");
        c.read(s + 9_600, gear, "gear", 9_600L, "2097728", "2097712");
        c.read(s + 9_700, "ecarx:function:0x2031FE00", "gear", 9_700L, "1", "2");
        c.marker(s + 15_000, "gear", 0, GuidedSession.STEPS.get(0).instruction, GuidedSession.STEPS.get(0).question, "Yes");
        s += 30_000;
        c.marker(s, "factory360", 1, GuidedSession.STEPS.get(1).instruction, null, "started");
        c.read(s + 2_000, "ecarx:function:0x2031FE00", "factory360", 2_000L, "2", "1");
        c.read(s + 6_000, "ecarx:function:0x2031FE00", "factory360", 6_000L, "1", "2");
        c.marker(s + 9_000, "factory360", 1, GuidedSession.STEPS.get(1).instruction, GuidedSession.STEPS.get(1).question, "Yes");
        s += 20_000;
        c.marker(s, "sentry", 2, GuidedSession.STEPS.get(2).instruction, null, "started");
        c.marker(s + 120_000, "sentry", 2, GuidedSession.STEPS.get(2).instruction, GuidedSession.STEPS.get(2).question, "timeout");
        s += 125_000;
        c.marker(s, "acLimit", 4, GuidedSession.STEPS.get(4).instruction, null, "started");
        String limit = "ecarx:function:0x24FFFF01";
        c.read(s + 20, limit, "acLimit", 20L, null, "32");
        c.read(s + 16_000, limit, "acLimit", 16_000L, "32", "16");
        c.read(s + 31_500, limit, "acLimit", 31_500L, "16", "8");
        c.read(s + 47_000, limit, "acLimit", 47_000L, "8", "32");
        c.marker(s + 60_000, "acLimit", 4, GuidedSession.STEPS.get(4).instruction, GuidedSession.STEPS.get(4).question, "32-16-8-32");
        return c;
    }

    /** A page that loops the frames like the car screen, so the phone scanner can be tested without the car. */
    private static String simulator(List<String> summary, List<String> full) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("<title>Car screen simulator</title><style>body{margin:0;background:#121418;color:#ebeef2;font:16px system-ui,sans-serif;")
                .append("display:flex;flex-direction:column;align-items:center;gap:12px;padding:16px}img{width:min(90vh,92vw);image-rendering:pixelated;")
                .append("background:#fff}button{font:inherit;padding:10px 16px;margin:0 4px}</style></head><body>")
                .append("<div>Synthetic probe capture. Scan with Zker Hub &rarr; Reading Lab &rarr; Scan car probe.</div>")
                .append("<div><button onclick=\"pick('summary')\">Summary</button><button onclick=\"pick('full')\">Full</button>")
                .append("<button onclick=\"slow=!slow\">Slower / faster</button><button onclick=\"skip=!skip\">Drop every 3rd frame</button></div>")
                .append("<div id=\"cap\"></div><img id=\"qr\" alt=\"QR frame\"><script>const sets={summary:");
        images(sb, summary);
        sb.append(",full:");
        images(sb, full);
        sb.append("};let set='summary',i=0,slow=false,skip=false,shown=0;const qr=document.getElementById('qr'),cap=document.getElementById('cap');")
                .append("function pick(s){set=s;i=0}function tick(){const f=sets[set];i=(i+1)%f.length;shown++;")
                .append("if(!(skip&&shown%3===0)){qr.src=f[i];cap.textContent=set+' \\u00b7 frame '+(i+1)+' of '+f.length+(slow?' \\u00b7 2 fps':' \\u00b7 5 fps')+(skip?' \\u00b7 dropping':'')}")
                .append("setTimeout(tick,slow?500:200)}tick()</script></body></html>\n");
        return sb.toString();
    }

    private static void images(StringBuilder sb, List<String> frames) throws Exception {
        sb.append('[');
        for (int n = 0; n < frames.size(); n++) {
            QrCode qr = QrCode.encodeText(frames.get(n), QrCode.Ecc.MEDIUM);
            int border = 4;
            int size = qr.size + border * 2;
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    img.setRGB(x, y, qr.getModule(x - border, y - border) ? 0x000000 : 0xFFFFFF);
                }
            }
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(img, "png", png);
            sb.append(n == 0 ? "" : ",").append("'data:image/png;base64,").append(Base64.getEncoder().encodeToString(png.toByteArray())).append('\'');
        }
        sb.append(']');
    }

    private static String sha256(String text) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static void write(Path p, String text) throws Exception {
        Files.write(p, text.getBytes(StandardCharsets.UTF_8));
    }
}
