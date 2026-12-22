package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Brief 255 (S180, S180a, S186a, S186b, S186c): the sign starts on any app screen, stays in P, and the developer switch keeps it
 * through sleep. The pure rules run in DriveTests; the activities and the service cannot run on a JVM, so they are pinned by source
 * here, and the stored switch runs over a fake store. Rows only a car check covers: a real sleep and wake, the notification's Stop,
 * a process kill and the overlay screen.
 */
public final class AnyStartTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        run("S186a rows 1-3, 11, A5: every Activity of the app calls AppStart.resumed in onResume and AppStart.stopped in onStop", AnyStartTests::everyActivity);
        run("S186c A5, row 10: the shared helper starts only with the overlay allowed, asks for nothing, reads the screen state for sleep", AnyStartTests::helper);
        run("S186c A1, A6, A10, A12: the drive's screen-off receiver reads isInteractive, clears the Stop, ANDs the switch with developer mode", AnyStartTests::screenOff);
        run("S186c A8, S180a O1: a second start is guarded by controller == null; no park path remains", AnyStartTests::guardAndPark);
        run("S186c A7, A9: Exit sets the latch first, a launch lifts it; What's new waits unless the car moves", AnyStartTests::exitAndWhatsNew);
        run("S186b rows 12-15, A10, A11: the switch is stored off by default, reset with developer mode, shown only in developer mode", AnyStartTests::devSwitch);
        run("F17: a refused start of the drive does not throw, one retry after a second, none after pause, Stop or Exit", AnyStartTests::refusedStart);
        run("F17: the QR page's Done button has a gap from the text beside it", AnyStartTests::doneGap);
        System.out.println("any-start: " + passed + " passed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " any-start cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   any-start " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL any-start " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    /** The source without comments, whitespace taken out. */
    private static String flat(String name) throws Exception {
        String raw = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(raw);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            char first = m.group().charAt(0);
            m.appendReplacement(out, Matcher.quoteReplacement(first == '"' || first == '\'' ? m.group() : ""));
        }
        m.appendTail(out);
        return out.toString().replaceAll("\\s+", "");
    }

    /** The braced body of the first member after the marker, whitespace taken out. */
    private static String body(String flat, String marker) {
        int at = flat.indexOf(marker);
        check(at >= 0, "no " + marker);
        int open = flat.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < flat.length(); i++) {
            depth += flat.charAt(i) == '{' ? 1 : flat.charAt(i) == '}' ? -1 : 0;
            if (depth == 0) {
                return flat.substring(open, i + 1);
            }
        }
        throw new AssertionError("no end of " + marker);
    }

    private static void everyActivity() throws Exception {
        List<String> names = new ArrayList<>();
        try (Stream<Path> s = Files.list(probeDir.resolve("src/com/zkerhub/link/app"))) {
            for (Path p : s.collect(Collectors.toList())) {
                String file = p.getFileName().toString();
                String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                if (text.contains("extends Activity")) {
                    names.add(file.substring(0, file.length() - ".java".length()));
                }
            }
        }
        check(names.size() == 4, "the app has four activities (the sprint setup page went into Settings, settings-tidy S1), found " + names);
        for (String n : names) {
            String f = flat(n);
            String resume = body(f, "protectedvoidonResume()");
            check(resume.contains(n.equals("SpeedLimitActivity") ? "AppStart.resumed(this,open)" : "AppStart.resumed(this,null)"),
                    n + ".onResume does not call the shared start helper");
            check(body(f, "protectedvoidonStop()").contains("AppStart.stopped(this);"), n + ".onStop does not clear the Stop on sleep");
        }
    }

    private static void helper() throws Exception {
        String f = flat("AppStart");
        String resumed = body(f, "staticbooleanresumed(");
        check(resumed.contains("OpenStart.startNow(OpenStart.stopped(),OpenStart.exited(),running)"), "the helper does not use the one rule");
        check(resumed.contains("android.provider.Settings.canDrawOverlays(c)"), "a missing overlay permission must block a start");
        check(resumed.contains("ACTION_START"), "the helper starts the drive");
        check(!resumed.contains("requestPermissions") && !resumed.contains("ACTION_MANAGE_OVERLAY") && !resumed.contains("startActivity"),
                "another screen asks for nothing");
        check(!resumed.contains("GpsInputs"), "a missing location never blocks a start");
        check(resumed.contains("if(home!=null){returnhome.shouldStart(running);}"), "the home screen asks for itself");
        String stopped = body(f, "staticvoidstopped(");
        check(stopped.equals("{OwnScreen.stopped();if(!c.getSystemService(PowerManager.class).isInteractive()){OpenStart.onSleep();}}"), "sleep read: " + stopped);
        check(!f.contains("WakeLock") && !f.contains("KeepScreenOn"), "no wake lock");
    }

    /** A poster of its own: queues what is posted and runs it when the test says. */
    private static final class Queue implements Anim.Poster {
        final List<Runnable> waiting = new ArrayList<>();
        long lastDelay = -1;

        @Override
        public void post(Runnable r, Anim.Delay delay) {
            waiting.add(r);
            lastDelay = delay.ms();
        }

        @Override
        public void cancel(Runnable r) {
            waiting.remove(r);
        }

        void runAll() {
            List<Runnable> now = new ArrayList<>(waiting);
            waiting.clear();
            for (Runnable r : now) {
                r.run();
            }
        }
    }

    private static void refusedStart() throws Exception {
        check(!AppStart.tryStart(() -> {
            throw new IllegalStateException("Not allowed to start service");
        }), "a refusal returns false");
        check(AppStart.tryStart(() -> { }), "an accepted start returns true");
        try {
            AppStart.tryStart(() -> {
                throw new SecurityException("other");
            });
            check(false, "another exception must pass through");
        } catch (SecurityException expected) {
            // passes through
        }
        check(Theme.START_RETRY_MS == 1000, "the retry waits a second, from Theme");
        Queue q = new Queue();
        boolean[] wanted = {true};
        int[] tries = new int[1];
        boolean[] accept = {false};
        StartRetry retry = new StartRetry(q, () -> Theme.START_RETRY_MS, () -> wanted[0], () -> {
            tries[0]++;
            return accept[0];
        });
        retry.refused();
        retry.refused();
        check(q.waiting.size() == 1 && q.lastDelay == 1000, "one retry is waiting, a second long");
        q.runAll();
        check(tries[0] == 1, "the retry ran once");
        retry.refused();
        check(q.waiting.isEmpty(), "a second refusal does nothing more");
        retry.resumed();
        retry.refused();
        check(q.waiting.size() == 1, "a later resume asks again");
        retry.cancel();
        check(q.waiting.isEmpty(), "pause cancels the pending try");
        q.runAll();
        check(tries[0] == 1, "nothing runs after pause");
        retry.resumed();
        retry.refused();
        wanted[0] = false;
        q.runAll();
        check(tries[0] == 1, "after Stop or Exit the try does not start");
        String f = flat("SpeedLimitActivity");
        check(body(f, "privatevoidsend(").contains("AppStart.startDrive(this,action)") && !f.contains("startService("), "the hub starts only through AppStart");
        check(body(f, "protectedvoidonPause()").contains("startRetry.cancel();"), "pause cancels the retry");
        check(body(f, "protectedvoidonResume()").contains("startRetry.resumed();"), "a resume lifts the one-retry limit");
        check(flat("AppStart").contains("catch(IllegalStateExceptione)"), "the guard catches IllegalStateException only");
    }

    private static void doneGap() throws Exception {
        String f = flat("../readings/MainActivity");
        int at = f.indexOf("topRow.addView(button(\"Done\"");
        check(at >= 0, "no Done button");
        int end = f.indexOf("panel.addView(topRow);", at);
        check(f.substring(at, end).endsWith("}),rightOf());"), "Done carries rightOf()");
    }

    private static void screenOff() throws Exception {
        String f = flat("DriveService");
        String recv = body(f, "screenOff=newBroadcastReceiver()");
        check(recv.contains("booleanawake=getSystemService(PowerManager.class).isInteractive();"), "reads isInteractive when it runs");
        check(recv.contains("if(!awake){OpenStart.onSleep();}"), "a sleep clears the Stop");
        check(recv.contains("if(OpenStart.endsOnScreenOff(awake,prefs.devMode(),prefs.keepSign())){stopDrive();}"),
                "ends only through the one rule, with developer mode and the stored switch read now");
        check(f.contains("registerReceiver(screenOff,newIntentFilter(Intent.ACTION_SCREEN_OFF))"), "the receiver is for screen off");
        check(!recv.contains("stopDrive();}}") || recv.contains("endsOnScreenOff"), "no unconditional stop");
    }

    private static void guardAndPark() throws Exception {
        String f = flat("DriveService");
        check(body(f, "publicintonStartCommand(").contains("}elseif(controller==null){"), "a running drive is never begun again");
        check(!f.contains("ACTION_PARK") && !f.contains("onPark") && !f.contains("stopDrive(true)") && !f.contains("booleanpark"),
                "the park path is gone");
        check(f.contains("privatevoidstopDrive(){teardown();stopForeground(true);stopSelf();}"), "stopDrive has no park parameter");
        String c = flat("DriveController");
        check(!c.contains("leftPark") && !c.contains("parkHandler") && !c.contains("voidpark("), "the controller has no park path");
    }

    private static void exitAndWhatsNew() throws Exception {
        String f = flat("SpeedLimitActivity");
        check(body(flat("AppExit"), "staticvoidall(Contextc)").startsWith("{OpenStart.markExited();"), "Exit sets the latch before anything closes (in AppExit, shared by the hub and the notification)");
        check(body(f, "privatevoidexit()").startsWith("{AppExit.all(this);"), "the hub Exit goes through AppExit");
        check(body(f, "protectedvoidonCreate(").contains("if(saved==null){OpenStart.launched();}"), "a launch lifts the Exit latch");
        check(!body(f, "privatevoidonStartTapped(").contains("whatsNewPending"), "an auto start must not clear What's new by itself");
        check(body(f, "protectedvoidonResume()").contains("if(carMoving()){whatsNewPending=false;}"), "a moving car takes What's new away");
        String o = flat("OpenStart");
        check(!body(o, "voidopened()").contains("clearStopped"), "coming to the front must not clear the Stop");
    }

    private static void devSwitch() throws Exception {
        WizardTests.Store store = new WizardTests.Store();
        AppPrefs prefs = new AppPrefs(store);
        check(!prefs.keepSign(), "row 14: the stored default is off");
        check(!AppPrefs.KEEP_SIGN.isEmpty() && "keep_sign".equals(AppPrefs.KEEP_SIGN), "the key");
        store.edit().putBoolean(AppPrefs.KEEP_SIGN, true).apply();
        prefs.setDevMode(true);
        check(prefs.keepSign(), "row 12: the switch stays on while developer mode is on");
        check(!OpenStart.endsOnScreenOff(false, prefs.devMode(), prefs.keepSign()), "row 12: sleep keeps the drive");
        prefs.setDevMode(false);
        check(!prefs.keepSign(), "row 13 / A11: developer mode off turns the switch off");
        check(OpenStart.endsOnScreenOff(false, prefs.devMode(), prefs.keepSign()), "row 13: the next sleep ends the drive");
        prefs.setDevMode(true);
        check(!prefs.keepSign(), "row 13: turning developer mode back on does not bring the switch back");
        store.edit().putBoolean(AppPrefs.KEEP_SIGN, true).apply();
        prefs.setDevMode(false);
        check(OpenStart.endsOnScreenOff(false, prefs.devMode(), true), "A10: a stored switch alone, developer mode off, keeps nothing");
        // Shown only while developer mode is on, with the owner's label and note, inside the developer block of About
        String s = flat("SettingsActivity");
        String about = body(s, "privatevoidabout()");
        int dev = about.indexOf("if(prefs.devMode()){");
        int off = about.indexOf("DevMode.OFF_LABEL");
        int div = about.indexOf("content.addView(Ui.divider(this),Ui.dividerAt(this));joins.add(true);");
        int sw = about.indexOf("widgets.toggle(DevMode.KEEP_LABEL,DevMode.KEEP_NOTE,AppPrefs.KEEP_SIGN,");
        check(dev >= 0 && off > dev && div > off && sw > div, "the switch sits in the developer block, below the Turn off button and divider");
        int driverRow = about.indexOf("join(driverTest().row());");
        check(driverRow > div && driverRow == about.lastIndexOf("join(driverTest().row());"),
                "DD3: the driver screen test rows sit inside the developer block, below the Turn off button and divider, once");
        check(about.indexOf("widgets.toggle(DevMode.KEEP_LABEL") == about.lastIndexOf("widgets.toggle(DevMode.KEEP_LABEL"), "one switch");
        check(flat("DevMode").contains("KEEP_LABEL=\"Keepthesignwhenthescreensleeps\""), "label");
        check(flat("DevMode").contains("KEEP_NOTE=\"Fortesting.Off:sleependsthesign.\""), "note");
        // No default-on anywhere: the only read of the key defaults to false
        String p = flat("AppPrefs");
        check(p.contains("prefs.getBoolean(KEEP_SIGN,false)") && !p.contains("getBoolean(KEEP_SIGN,true)"), "default off");
        check(body(p, "voidsetDevMode(booleanon)").contains("if(!on){prefs.edit().remove(KEEP_SIGN).apply();}"), "reset with developer mode");
    }
}
