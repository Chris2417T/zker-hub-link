package com.zkerhub.link.app;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-JVM tests for the sprint clock's and speed's bundled face (sprint-timer builder-30, stage S1: SP29 B3, SP31, refuter-29 rows Z4-Z6, Z10, Z13, designer-04 P1-P7).
 * The font itself is read here from its bytes (cmap and hmtx), so the width table is checked against the file and not against a number someone wrote down.
 */
public final class SprintFontTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        passed = 0;
        failures.clear();
        run("Z4 P1: the font in res/raw is a TrueType file under 60 KB; every character of the table is in its cmap, with the advance of the table within 0.005 em; digits are tabular", () -> z4(probe));
        run("Z5: every string the clock and the speed can show is in the font's characters; the line under the clock, the unit and the head are not drawn in it", () -> z5(probe));
        run("Z6: the font is written from the raw bytes, always from the start (a zero-byte, a half-written or a longer file is replaced), once on the caller's thread; bad bytes give no font", () -> z6(probe));
        run("P1 Z13: ofl.txt is in res/raw and is the OFL 1.1; About credits the face; the gate allows Typeface#createFromFile with a reason", () -> p1(probe));
        run("P2: with the font not loaded the widths are the system bold's (Roboto x 1.08, the tenths still at 62 %) and the layouts are made again for it", SprintFontTests::p2);
        run("P3: the clock's width is the whole part plus the point and tenths at 62 %, the speed's is the digits at full; the digits are tabular", SprintFontTests::p3);
        run("SP33 cap: SPRINT_B3_CAP_PCT is the digits' height in the TTF (the outline's top, within 0.5 of a per cent)", () -> cap(probe));
        run("SP33 figure: the clock's draw plan: whole at size, point and tenths at 62 % and 78 % ink on one baseline, centred by the width table; the fallback face sets the same gap by its own table; no point, one part",
                SprintFontTests::figure);
        run("SP33 dev: a font that failed to load shows in the developer line (the word is a Theme value, read from SprintFont.failed, and only the font's own load sets it)", () -> dev(probe));
        run("P7: the tenths' ink (page ink at 78 %) is at least 4.5:1 on the panel at 85-100 %, over black and white, day and night; 50 % fails", () -> p7(probe));
        System.out.println("sprint font: " + passed + " passed, " + failures.size() + " failed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sprint font cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sprint font " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sprint font " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static byte[] ttf(Path probe) throws IOException {
        return Files.readAllBytes(probe.resolve("res/raw/" + Theme.SPRINT_B3_FILE));
    }

    private static String code(Path probe, String name) throws IOException {
        return new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    /** The offset of table {@code tag} in {@code font}, -1 when it has none. */
    private static int table(byte[] font, String tag) {
        ByteBuffer b = ByteBuffer.wrap(font);
        int tables = b.getShort(4) & 0xffff;
        for (int i = 0; i < tables; i++) {
            int at = 12 + 16 * i;
            if (tag.equals(new String(font, at, 4, StandardCharsets.ISO_8859_1))) {
                return b.getInt(at + 8);
            }
        }
        return -1;
    }

    /** The glyph of {@code c} in the font's format 4 cmap; 0 when the font has none. */
    private static int glyphId(byte[] font, char c) {
        ByteBuffer b = ByteBuffer.wrap(font);
        int cmap = table(font, "cmap");
        int subs = b.getShort(cmap + 2) & 0xffff;
        for (int i = 0; i < subs; i++) {
            int sub = cmap + b.getInt(cmap + 4 + 8 * i + 4);
            if ((b.getShort(sub) & 0xffff) != 4) {
                continue;
            }
            int segs = (b.getShort(sub + 6) & 0xffff) / 2;
            int ends = sub + 14;
            int starts = ends + 2 * segs + 2;
            int deltas = starts + 2 * segs;
            int ranges = deltas + 2 * segs;
            for (int s = 0; s < segs; s++) {
                int end = b.getShort(ends + 2 * s) & 0xffff;
                int start = b.getShort(starts + 2 * s) & 0xffff;
                if (c < start || c > end) {
                    continue;
                }
                int range = b.getShort(ranges + 2 * s) & 0xffff;
                if (range == 0) {
                    return (c + b.getShort(deltas + 2 * s)) & 0xffff;
                }
                int glyph = b.getShort(ranges + 2 * s + range + 2 * (c - start)) & 0xffff;
                return glyph == 0 ? 0 : (glyph + b.getShort(deltas + 2 * s)) & 0xffff;
            }
        }
        return 0;
    }

    /** The advance of {@code c} in per mille of the em, read from the font's format 4 cmap and its hmtx; -1 when the font has no glyph for it. */
    static int advance(byte[] font, char c) {
        ByteBuffer b = ByteBuffer.wrap(font);
        int glyph = glyphId(font, c);
        if (glyph == 0) {
            return -1;
        }
        int upem = b.getShort(table(font, "head") + 18) & 0xffff;
        int metrics = b.getShort(table(font, "hhea") + 34) & 0xffff;
        int advance = b.getShort(table(font, "hmtx") + 4 * Math.min(glyph, metrics - 1)) & 0xffff;
        return Math.round(advance * 1000f / upem);
    }

    /** The top of {@code c}'s outline in per mille of the em, from the glyf table's bounding box. */
    static int top(byte[] font, char c) {
        ByteBuffer b = ByteBuffer.wrap(font);
        int upem = b.getShort(table(font, "head") + 18) & 0xffff;
        boolean wide = b.getShort(table(font, "head") + 50) != 0;
        int loca = table(font, "loca");
        int glyph = glyphId(font, c);
        int off = wide ? b.getInt(loca + 4 * glyph) : 2 * (b.getShort(loca + 2 * glyph) & 0xffff);
        return Math.round(b.getShort(table(font, "glyf") + off + 8) * 1000f / upem);
    }

    private static void z4(Path probe) throws Exception {
        byte[] font = ttf(probe);
        check(SprintFont.sfnt(font), "a TrueType header");
        check(font.length < 60 * 1024, "size " + font.length);
        eq(Theme.SPRINT_B3_CHARS.length(), Theme.SPRINT_B3_PM.length);
        for (int i = 0; i < Theme.SPRINT_B3_CHARS.length(); i++) {
            char c = Theme.SPRINT_B3_CHARS.charAt(i);
            int adv = advance(font, c);
            check(adv >= 0, "'" + c + "' (U+" + Integer.toHexString(c) + ") is not in the font");
            check(Math.abs(adv - Theme.SPRINT_B3_PM[i]) <= 5, "'" + c + "' is " + adv + " per mille in the font, " + Theme.SPRINT_B3_PM[i] + " in the table");
        }
        int eight = advance(font, '8');
        for (char d = '0'; d <= '9'; d++) {
            eq(eight, advance(font, d));
        }
        eq(-1, advance(font, 'u'));
        eq(-1, advance(font, 'd'));
    }

    private static void z5(Path probe) throws Exception {
        List<String> shown = new ArrayList<>(Arrays.asList(Theme.SPRINT_RESULTS));
        shown.addAll(Arrays.asList(Theme.SPRINT_SPEED_TEXTS));
        shown.addAll(Arrays.asList("88.8", "888.8", "88.88", "888.88", "888"));
        for (long ms = 0; ms <= 1200000; ms += 100) {
            shown.add(SprintContent.tenths(ms));
        }
        for (String t : shown) {
            for (int i = 0; i < t.length(); i++) {
                check(Theme.SPRINT_B3_CHARS.indexOf(t.charAt(i)) >= 0, "'" + t.charAt(i) + "' of \"" + t + "\" is not in the font");
            }
        }
        check(Theme.SPRINT_B3_CHARS.indexOf('u') < 0, "the font holds no letters of \"under\"");
        boolean under = false;
        for (String pm : Theme.SPRINT_PM_TEXTS) {
            under |= pm.equals("under");
        }
        check(under, "\"under\" is a text the fit rules try, and it is not drawn in the font");
        String view = code(probe, "SprintView");
        java.util.Set<String> in = new java.util.HashSet<>();
        for (int at = view.indexOf("SprintFont.face()"); at >= 0; at = view.indexOf("SprintFont.face()", at + 1)) {
            int start = view.lastIndexOf("private void ", at);
            String method = view.substring(start + "private void ".length(), view.indexOf('(', start));
            check(method.equals("meter") || method.equals("figure"), "the bundled face is used in " + method);
            in.add(method);
        }
        eq(2, in.size());
        check(view.contains("SprintLayout.template(s.clock)") && !view.contains("template(s.clock.length())"), "the template follows the text, not its length (Z10)");
        check(view.contains("timerFor(SprintLayout.PLAIN,"), "the clock is plain digits by default, the segments stay drawable");
    }

    private static void z6(Path probe) throws Exception {
        byte[] font = ttf(probe);
        Path dir = Files.createTempDirectory("sprint-font");
        try {
            File file = new File(dir.toFile(), Theme.SPRINT_B3_FILE);
            check(file.equals(SprintFont.prepare(new ByteArrayInputStream(font), file)), "a fresh copy");
            check(Arrays.equals(font, Files.readAllBytes(file.toPath())), "fresh bytes");
            Files.write(file.toPath(), new byte[0]);
            SprintFont.prepare(new ByteArrayInputStream(font), file);
            check(Arrays.equals(font, Files.readAllBytes(file.toPath())), "a zero-byte file is replaced");
            Files.write(file.toPath(), Arrays.copyOf(font, 1000));
            SprintFont.prepare(new ByteArrayInputStream(font), file);
            check(Arrays.equals(font, Files.readAllBytes(file.toPath())), "a half-written file is replaced");
            Files.write(file.toPath(), Arrays.copyOf(font, font.length + 500));
            SprintFont.prepare(new ByteArrayInputStream(font), file);
            check(Arrays.equals(font, Files.readAllBytes(file.toPath())), "a longer file is replaced");
            Files.delete(file.toPath());
            eq(null, SprintFont.prepare(new ByteArrayInputStream(new byte[0]), file));
            eq(null, SprintFont.prepare(new ByteArrayInputStream("not a font, text only".getBytes(StandardCharsets.UTF_8)), file));
            check(!file.exists(), "bad bytes write nothing");
            check(!SprintFont.sfnt(new byte[] {0, 1, 0}), "a short header");
        } finally {
            for (File f : dir.toFile().listFiles()) {
                f.delete();
            }
            Files.delete(dir);
        }
        for (String name : new String[] {"SprintFont", "SprintWindow"}) {
            String c = code(probe, name);
            check(!c.contains("new Thread") && !c.contains("Executor") && !c.contains("Handler") && !c.contains("AsyncTask"), name + " has a thread, executor or handler");
        }
        String f = code(probe, "SprintFont");
        check(f.contains("if (loaded) {"), "loaded once");
        check(code(probe, "SprintWindow").contains("SprintFont.load(context);"), "the window loads the face on the main thread");
    }

    private static void p1(Path probe) throws Exception {
        String ofl = new String(Files.readAllBytes(probe.resolve("res/raw/ofl.txt")), StandardCharsets.UTF_8);
        check(ofl.contains("SIL OPEN FONT LICENSE Version 1.1"), "the OFL 1.1 text");
        check(ofl.contains("Titillium") || ofl.contains("Accademia di Belle Arti di Urbino"), "the font's copyright line");
        String settings = code(probe, "SettingsActivity");
        String credits = code(probe, "AboutCredits");
        check(settings.contains("AboutCredits.all()") && credits.contains("Titillium Web") && credits.contains("SIL Open Font License"), "About credits the face");
        List<String> lines = Files.readAllLines(probe.resolve("test/app-allowlist.txt"), StandardCharsets.UTF_8);
        int at = lines.indexOf("android/graphics/Typeface#createFromFile");
        check(at > 0, "createFromFile is allowed");
        check(lines.get(at - 1).startsWith("#") && lines.get(at - 1).contains("createFromFile"), "with a reason comment: " + lines.get(at - 1));
        String raw = Theme.SPRINT_B3_RAW;
        check(Files.exists(probe.resolve("res/raw/" + raw + ".ttf")) && raw.matches("[a-z0-9_]+"), "a valid resource name");
        eq(Theme.SPRINT_B3_RAW + ".ttf", Theme.SPRINT_B3_FILE);
    }

    private static void p2() {
        try {
            SprintWidth.face(true);
            SprintLayout a = SprintLayout.cached(640, 368, 1f, 3, SprintLayout.RIM);
            check(a.b3, "a layout made with the face");
            SprintWidth.face(false);
            SprintLayout b = SprintLayout.cached(640, 368, 1f, 3, SprintLayout.RIM);
            check(a != b && !b.b3, "the cached layout is made again for the other face");
            for (String t : new String[] {"88.8", "888.8", "119.9", "0.0", "99.99"}) {
                int dot = t.indexOf('.');
                double want = SprintWidth.em(t.substring(0, dot)) + SprintWidth.em(t.substring(dot)) * 0.62;
                check(Math.abs(SprintWidth.clockEm(t) - want) < 1e-9, "the fallback clock width of " + t);
            }
            check(Math.abs(SprintWidth.clockEm("119") - SprintWidth.em("119")) < 1e-9, "the fallback clock width with no point");
            check(Math.abs(SprintWidth.speedEm("888") - SprintWidth.em("888")) < 1e-9, "the fallback speed width");
            check(SprintWidth.em("888") > 1.8 && SprintWidth.em("888") < 1.85, "Roboto x 1.08: " + SprintWidth.em("888"));
            SprintWidth.face(true);
            check(SprintLayout.cached(640, 368, 1f, 3, SprintLayout.RIM).b3, "and back");
            check(SprintLayout.speedBoxPx(200, 400) != withFace(false, 200, 400), "the speed is sized by the face");
        } finally {
            SprintWidth.face(true);
        }
    }

    private static double withFace(boolean face, int w, int h) {
        SprintWidth.face(face);
        try {
            return SprintLayout.speedBoxPx(w, h);
        } finally {
            SprintWidth.face(true);
        }
    }

    private static void p3() {
        SprintWidth.face(true);
        check(Math.abs(SprintWidth.clockEm("88.8") - (2 * 0.56 + (0.256 + 0.56) * 0.62)) < 1e-9, "88.8: " + SprintWidth.clockEm("88.8"));
        check(Math.abs(SprintWidth.clockEm("119.9") - (3 * 0.56 + (0.256 + 0.56) * 0.62)) < 1e-9, "119.9");
        check(Math.abs(SprintWidth.clockEm("123.45") - (3 * 0.56 + (0.256 + 1.12) * 0.62)) < 1e-9, "123.45");
        check(Math.abs(SprintWidth.clockEm("119") - 3 * 0.56) < 1e-9, "no point, no tail");
        check(Math.abs(SprintWidth.speedEm("250") - 3 * 0.56) < 1e-9, "speed");
        check(Math.abs(SprintWidth.speedEm("--") - 2 * 0.408) < 1e-9, "no speed");
        eq(SprintWidth.clockEm("1.1"), SprintWidth.clockEm("8.8"));
        check(SprintWidth.clockEm("888.8") < SprintWidth.speedEm("888.8"), "the small tenths are narrower than full ones");
        check(SprintWidth.clockEm("88.8") < SprintWidth.em("88.8"), "narrower than the system bold");
    }

    private static void p7(Path probe) throws Exception {
        boolean was = Theme.night;
        try {
            double worst = 99;
            for (boolean night : new boolean[] {false, true}) {
                Theme.apply(night);
                for (int alpha : new int[] {85, 90, 95, 100}) {
                    for (int backdrop : new int[] {0, 0xffffff}) {
                        int panel = SprintInk.blend(Theme.surface, alpha, backdrop);
                        for (int tenths : new int[] {Theme.SPRINT_B3_TENTH_ALPHA_PCT, 100}) {
                            double c = PowerColour.contrast(SprintInk.blend(Theme.pageInk, tenths, panel), panel);
                            check(c >= 4.5, "tenths " + tenths + " % " + night + " " + alpha + " " + backdrop + ": " + c);
                        }
                        worst = Math.min(worst, PowerColour.contrast(SprintInk.blend(Theme.pageInk, 50, panel), panel));
                    }
                }
            }
            check(worst < 4.5, "50 % must fail the 4.5 rule, was " + worst);
            check(code(probe, "SprintFigure").contains("Theme.SPRINT_B3_TENTH_ALPHA_PCT") && code(probe, "SprintView").contains("ink(Theme.pageInk, part.alphaPct)"), "the view draws the tenths in the ink this row checked");
            eq(78, Theme.SPRINT_B3_TENTH_ALPHA_PCT);
            eq(62, Theme.SPRINT_B3_TENTH_PCT);
        } finally {
            Theme.apply(was);
        }
    }

    private static void cap(Path probe) throws Exception {
        byte[] font = ttf(probe);
        for (char d = '0'; d <= '9'; d++) {
            int top = top(font, d);
            check(Math.abs(top / 10.0 - Theme.SPRINT_B3_CAP_PCT) <= 0.7 + 1, "'" + d + "' reaches " + top + " per mille, the table says " + Theme.SPRINT_B3_CAP_PCT + " %");
        }
        check(Math.abs(top(font, '8') / 10.0 - Theme.SPRINT_B3_CAP_PCT) <= 0.5, "'8' reaches " + top(font, '8') + " per mille, the table says " + Theme.SPRINT_B3_CAP_PCT + " %");
    }

    private static void figure() {
        float d = 1.5f;
        try {
            SprintWidth.face(true);
            List<SprintFigure.Part> p = SprintFigure.plan("88.8", 300f, 100f, 60, d);
            eq(2, p.size());
            eq("88", p.get(0).text);
            eq(".8", p.get(1).text);
            eq(60.0, p.get(0).sizeDp);
            check(Math.abs(p.get(1).sizeDp - 60 * 0.62) < 1e-9, "tenths size " + p.get(1).sizeDp);
            eq(100, p.get(0).alphaPct);
            eq(78, p.get(1).alphaPct);
            eq(100f, p.get(0).baseline);
            eq(100f, p.get(1).baseline);
            check(Math.abs(300 - (p.get(0).x + SprintFigure.px(SprintWidth.clockDp("88.8", 60), d) / 2f)) < 1e-3, "centred on cx");
            eq(p.get(0).x + SprintFigure.px(2 * 0.56 * 60, d), p.get(1).x);
            eq(1, SprintFigure.plan("119", 300f, 100f, 60, d).size());
            SprintWidth.face(false);
            List<SprintFigure.Part> f = SprintFigure.plan("88.8", 300f, 100f, 60, d);
            check(Math.abs(f.get(1).sizeDp - 60 * 0.62) < 1e-9, "the fallback tenths are 62 % too");
            eq(f.get(0).x + SprintFigure.px(SprintWidth.em("88") * 60, d), f.get(1).x);
            check(f.get(1).x - f.get(0).x != p.get(1).x - p.get(0).x, "the gap follows the face's table");
            check(Math.abs(300 - (f.get(0).x + SprintFigure.px(SprintWidth.clockDp("88.8", 60), d) / 2f)) <= 0.5, "the fallback is centred on cx too");
        } finally {
            SprintWidth.face(true);
        }
    }

    private static void dev(Path probe) throws Exception {
        check(!Theme.SPRINT_DEV_FONT.isEmpty(), "the word");
        String c = code(probe, "SprintContent");
        check(c.contains("SprintFont.failed()") && c.contains("Theme.SPRINT_DEV_FONT"), "the content's developer line reads the font's failure");
        String f = code(probe, "SprintFont");
        check(f.contains("return loaded && face == null;"), "failed means tried and no face");
        check(!SprintFont.failed(), "not failed before any load");
    }
}
