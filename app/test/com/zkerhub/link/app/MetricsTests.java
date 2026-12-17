package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Plain-JVM tests for the screen metrics log and the rebuild on a change of density or font scale (DN2). */
public final class MetricsTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static Path probeDir;

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("DN2 an entry names the screen, event, density, font scale, window in dp and the night bit", () -> {
            eq("Home create · density 1.500 · font ×1.30 · 1600×849 dp · night", MetricsLog.line("Home", "create", 1.5f, 1.3f, 1600, 849, 0x21));
            eq("Settings config · density 2.000 · font ×1.00 · 1200×600 dp · day", MetricsLog.line("Settings", "config", 2f, 1f, 1200, 600, 0x11));
        });
        run("DN2 only the last 20 are kept, the newest first in the text", () -> {
            MetricsLog.clear();
            eq("Screen metrics: none yet.", MetricsLog.text());
            for (int i = 0; i < 25; i++) {
                MetricsLog.add("Home", "config", 1.5f, 1f, 1000 + i, 800, 0);
            }
            eq(20, MetricsLog.entries().size());
            check(MetricsLog.entries().get(0).contains("1005×800"), "the oldest kept is the sixth added");
            check(MetricsLog.text().split("\n")[1].contains("1024×800"), "the newest is first in the text");
            MetricsLog.clear();
        });
        run("DN2 density or font scale alone is a difference; nothing changed is none", () -> {
            check(!MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1f, 1600, 849), "same metrics: no rebuild");
            check(MetricsLog.differs(1.5f, 1f, 1600, 849, 2f, 1f, 1600, 849), "density alone");
            check(MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1.3f, 1600, 849), "font scale alone");
            check(MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1f, 1200, 849), "size alone");
            check(!MetricsLog.scaleDiffers(1.5f, 1f, 1.5f, 1f), "settings: none");
            check(MetricsLog.scaleDiffers(1.5f, 1f, 1.5f, 1.3f) && MetricsLog.scaleDiffers(1.5f, 1f, 2f, 1f), "settings: either");
        });
        run("DN2 source pins: both screens log at create and config, and rebuild on the shared rule", () -> {
            String home = flat("SpeedLimitActivity");
            check(home.contains("MetricsLog.differs(laidDensity,laidFont,laidW,laidH,density(),fontScale(),windowDp(),heightDp())"), "home compares density and font too");
            check(home.contains("laidDensity=density();laidFont=fontScale();"), "home records them when it builds");
            check(home.contains("logMetrics(\"create\");") && home.contains("logMetrics(\"config\");"), "home logs both");
            String set = flat("SettingsActivity");
            check(set.contains("logMetrics(\"create\");") && set.contains("logMetrics(\"config\");"), "settings logs both");
            check(set.contains("RailWindow.paintBars(this);builtDensity=getResources().getDisplayMetrics().density;builtFont=getResources().getConfiguration().fontScale;"), "settings records them when it builds");
            check(set.contains("if(!wizardOn&&!whatsNewShown&&!noticeShown&&scroll!=null&&builtMetricsDiffer()){inty=scroll.getScrollY();build();restoreScroll(y);return;}"), "settings rebuilds and keeps the scroll");
            check(set.contains("MetricsLog.scaleDiffers(builtDensity,builtFont,"), "settings compares density and font");
            check(set.contains("if(prefs.devMode()){") && set.indexOf("add(metricsView());") > set.indexOf("if(prefs.devMode()){add(widgets.toggle(DevMode.KEEP_LABEL"), "the log is in About's developer section");
        });
        run("DN2 home rebuilds once for one metrics change: what it records is what it reads, set only when it builds", () -> {
            // the model: build records the metrics, a later check finds none different
            float d = 1.5f;
            float f = 1.3f;
            check(MetricsLog.differs(1f, 1f, 1600, 849, d, f, 1600, 849), "the change is seen");
            check(!MetricsLog.differs(d, f, 1600, 849, d, f, 1600, 849), "after the build records them it is not seen again");
            String home = flat("SpeedLimitActivity");
            eq(1, home.split("laidDensity=", -1).length - 1);
            eq(1, home.split("laidFont=", -1).length - 1);
            check(home.contains("laidDensity=density();laidFont=fontScale();"), "recorded from the live values");
        });
        run("DN2 day/night shrink recovery across Settings, Charging, Map Editor and Home", () -> {
            String set = flat("SettingsActivity");
            check(set.contains("checkMetrics();") && set.contains("fitHeader(){if(!metricsPosted&&scroll!=null&&builtMetricsDiffer())"), "Settings recovers metrics on resume and layout");
            String ch = flat("ChargeActivity");
            check(ch.contains("MetricsLog.scaleDiffers(builtDensity,builtFont,") && ch.contains("onWindowFocusChanged(booleanfocus)"), "Charging tracks and recovers density/fontScale");
            String map = flat("CorrectionsActivity");
            check(map.contains("nightNow!=night||builtMetricsDiffer()") && map.contains("onWindowFocusChanged(booleanfocus)"), "Map Editor rethemes when density/fontScale settles");
            String home = flat("SpeedLimitActivity");
            check(home.contains("onWindowFocusChanged(booleanfocus){super.onWindowFocusChanged(focus);if(focus){followTheme();}}"), "Home checks metrics on window focus");
        });
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " metrics cases failed: " + failures);
        }
    }

    private static String flat(String cls) throws Exception {
        String s = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + cls + ".java")), StandardCharsets.UTF_8);
        return s.replaceAll("//[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("\\s+", "");
    }

    private static void check(boolean c, String m) {
        if (!c) {
            throw new AssertionError(m);
        }
    }

    private static void eq(Object e, Object a) {
        if (!e.equals(a)) {
            throw new AssertionError("expected <" + e + "> but was <" + a + ">");
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   metrics " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL metrics " + name + ": " + t);
        }
    }
}
