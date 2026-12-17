package com.zkerhub.link.readings;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Plain-JVM tests for the Car readings metrics log and its rebuild on a change of density, font scale or window size (DN3). */
final class MetricsTests {
    private MetricsTests() {
    }

    static void runAll(Path probeDir) throws Exception {
        eq("Readings create · density 1.500 · font ×1.30 · 1600×849 dp · night", MetricsLog.line("create", 1.5f, 1.3f, 1600, 849, 0x21));
        eq("Readings config · density 2.000 · font ×1.00 · 1200×600 dp · day", MetricsLog.line("config", 2f, 1f, 1200, 600, 0x11));
        MetricsLog.clear();
        eq("Screen metrics: none yet.", MetricsLog.text());
        for (int i = 0; i < 25; i++) {
            MetricsLog.add("config", 1.5f, 1f, 1000 + i, 800, 0);
        }
        eq(20, MetricsLog.entries().size());
        check(MetricsLog.entries().get(0).contains("1005×800"), "the oldest kept is the sixth added");
        check(MetricsLog.text().split("\n")[1].contains("1024×800"), "the newest is first in the text");
        MetricsLog.clear();
        // no rebuild loop: what a build records is not seen as a change again
        check(!MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1f, 1600, 849), "same metrics: no rebuild");
        check(MetricsLog.differs(1.5f, 1f, 1600, 849, 2f, 1f, 1600, 849), "density alone");
        check(MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1.3f, 1600, 849), "font scale alone");
        check(MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1f, 1200, 849), "width alone");
        check(MetricsLog.differs(1.5f, 1f, 1600, 849, 1.5f, 1f, 1600, 697), "height alone");
        String main = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java")), StandardCharsets.UTF_8);
        String real = flat(main);
        eq(java.util.Collections.<String>emptyList(), issues(real));
        // plants: each must be caught
        check(!issues(real.replace("MetricsLog.differs(laidDensity,laidFont,laidW,laidH,density(),fontNow(),widthDp(),heightDp())", "false")).isEmpty(), "plant: no metrics test");
        check(!issues(real.replace("MetricsLog.differs(laidDensity,laidFont,laidW,laidH,", "MetricsLog.differs(laidDensity,laidFont,laidW,laidW,")).isEmpty(), "plant: height ignored");
        check(!issues(real.replace("ui.post(newRunnable(){", "(newRunnable(){")).isEmpty(), "plant: not posted");
        check(!issues(real.replace("redrawPosted=true;", "")).isEmpty(), "plant: no pending guard");
        check(!issues(real.replace("laidW=widthDp();", "")).isEmpty(), "plant: metrics not recorded (a loop)");
        check(!issues(real.replace("followLook(\"resume\");", "")).isEmpty(), "plant: resume not followed");
        check(!issues(real.replace("followLook(\"config\");", "")).isEmpty(), "plant: config change not followed");
        check(!issues(real.replace("openStep(screenStep);break;", "showHome();break;")).isEmpty(), "plant: running step dropped on rebuild");
        // DN3b / refuter-07 plants
        check(!issues(real.replace("redrawPosted=false;if(session", "if(session")).isEmpty(), "plant P1: guard never reset");
        check(!issues(real.replace("{redraw(event);}", "{applyLook();}")).isEmpty(), "plant P2: applyLook instead of redraw");
        check(!issues(real.replace("privatevoidredraw(Stringevent){logMetrics(event);", "privatevoidredraw(Stringevent){")).isEmpty(), "plant P3: no logMetrics in redraw");
        check(!issues(real.replace("showQr(qrProfile,true)", "showQr(qrProfile,false)")).isEmpty(), "plant: QR redraw starts a new transfer");
        check(!issues(real.replace("if(!same){", "if(true){")).isEmpty(), "plant: showQr ignores same");
        check(!issues(real.replace("qrIndex=0;qrShownAt=SystemClock.elapsedRealtime();}", "}qrIndex=0;qrShownAt=SystemClock.elapsedRealtime();")).isEmpty(), "plant: index and start time reset on a redraw");
        check(!issues(real.replace("ui.removeCallbacks(qrTick);ui.postDelayed", "ui.postDelayed")).isEmpty(), "plant: second tick");
        check(!issues(real + "recreate();").isEmpty(), "plant: recreate");
        check(!issues(real.replace("logMetrics(\"create\");", "")).isEmpty(), "plant: create not logged");
    }

    /** What the rebuild guard must hold in MainActivity (flattened source); empty when it does. */
    static java.util.List<String> issues(String m) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String[] must = {
            "MetricsLog.differs(laidDensity,laidFont,laidW,laidH,density(),fontNow(),widthDp(),heightDp())",
            "if(!metrics&&ReadingsLook.nightFor(this)==ReadingsLook.night){return;}redrawPosted=true;ui.post(newRunnable(){",
            "laidDensity=density();laidFont=fontNow();laidW=widthDp();laidH=heightDp();MetricsLog.add(",
            "super.onConfigurationChanged(c);followLook(\"config\");",
            "screenHidden=false;followLook(\"resume\");",
            "logMetrics(\"create\");",
            "case SCREEN_STEP:openStep(screenStep);break;".replace(" ", ""),
            "MetricsLog.text()",
            "redrawPosted=false;if(session!=null&&!isFinishing()){redraw(event);}",
            "privatevoidredraw(Stringevent){logMetrics(event);applyLook();",
            "caseSCREEN_QR:showQr(qrProfile,true);break;",
            "if(!same){if(guided.running()){guided.stop(\"senttophone\");}",
            "qrIndex=0;qrShownAt=SystemClock.elapsedRealtime();}",
            "drawQr();ui.removeCallbacks(qrTick);ui.postDelayed(qrTick,qrFrameMs);",
        };
        for (String s : must) {
            if (!m.contains(s)) {
                out.add("missing " + s);
            }
        }
        if (m.contains("recreate()")) {
            out.add("recreate");
        }
        return out;
    }

    private static String flat(String s) {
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
}
