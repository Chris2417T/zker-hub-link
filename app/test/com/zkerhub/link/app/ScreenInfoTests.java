package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/** Plain-JVM tests for the About "Screen" line text (S119). */
public final class ScreenInfoTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(java.nio.file.Path probe) {
        passed = 0;
        failures.clear();
        run("3200x2000 at 240 dpi is 1.50 px/dp and 2133x1333 dp, with the font scale", () ->
                eq("Display 0 (Built-in) · 3200×2000 px · 240 dpi · 1.50 px/dp · 2133×1333 dp · font ×1.00",
                        ScreenInfo.line(0, "Built-in", 3200, 2000, 240, 1f)));
        run("3200x2000 at 320 dpi is 2.00 px/dp and 1600x1000 dp", () ->
                eq("Display 0 · 3200×2000 px · 320 dpi · 2.00 px/dp · 1600×1000 dp · font ×1.30",
                        ScreenInfo.line(0, "", 3200, 2000, 320, 1.3f)));
        run("3200x2000 at 160 dpi is 1.00 px/dp and the same size in dp; no font part for another display", () ->
                eq("Display 2 (HUD) · 3200×2000 px · 160 dpi · 1.00 px/dp · 3200×2000 dp",
                        ScreenInfo.line(2, "HUD", 3200, 2000, 160, -1f)));
        run("F2 the window line: px over the scale to whole dp, bars top, bottom, left, right, and the font scale", () ->
                eq("App window 2133×1267 dp · bars top 40, bottom 0, left 0, right 0 dp · font ×1.00",
                        ScreenInfo.windowLine(3200, 1900, 60, 0, 0, 0, 240, 1f)));
        run("F2 the window line at 320 dpi with every bar and font 1.30", () ->
                eq("App window 1500×900 dp · bars top 20, bottom 10, left 5, right 3 dp · font ×1.30",
                        ScreenInfo.windowLine(3000, 1800, 40, 20, 10, 6, 320, 1.3f)));
        run("F2 source pin: About prints the window line after layout and again on a configuration change", () -> {
            String src = new String(java.nio.file.Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/SettingsActivity.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (!src.contains("ScreenInfo.windowLine(") || !src.contains("RailWindow.barInsets(") || !src.contains("scroll.post(")) {
                throw new AssertionError("the window readout is not wired in SettingsActivity");
            }
            String rail = new String(java.nio.file.Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/RailWindow.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (!rail.contains("static int[] barInsets(") || !rail.contains("getCurrentWindowMetrics()")) {
                throw new AssertionError("the bar insets are not read from the window metrics in RailWindow");
            }
            if (src.split("refreshWindowLine\\(\\);", -1).length - 1 != 2) {
                throw new AssertionError("the readout must refresh after layout and on a configuration change");
            }
        });
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " screen cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   screen " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL screen " + name + ": " + t);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
