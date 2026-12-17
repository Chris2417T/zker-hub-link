package com.zkerhub.link.app;

import android.content.BroadcastReceiver;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The driver screen test (DD2, DD3), developer mode only, on About: one labelled box on the car's 2560x536 display for
 * {@link Theme.Timing#DRIVER_TEST}, parked and stopped only. SettingsActivity holds the one instance, so it outlives About rebuilds;
 * the window is the instance's, one at most, and {@link #stop()} is the only way it goes, from every path: the timer, the Stop
 * button, About left, Settings paused, developer mode off, sleep, the display removed, and the car not in P and stopped. Reads the car
 * fresh each time, never the drive's feed. Read-only on the car; the window is built in {@link RailWindow}.
 */
final class DriverScreenTest implements DisplayManager.DisplayListener {
    private final ContextWrapper context;
    private final CarFeed.Source source;
    private final DisplayManager displays;
    private RailWindow window;
    private int shownId = -1;
    /** The last result, kept until the next test. */
    private String result = "";
    private TextView resultView;
    private TextView hintView;
    private TextView testButton;
    private TextView stopButton;
    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            stop();
        }
    };
    private final Anim.Every poll = new Anim.Every(Theme.Timing.DRIVER_TEST_POLL, new Runnable() {
        @Override
        public void run() {
            if (!DriverScreen.allowed(CarFeed.readGear(source), CarFeed.readKmh(source))) {
                stop();
            }
        }
    });
    /** Keeps the buttons right while the row is in sight: the gear can change after About was built. */
    private final Anim.Every watch = new Anim.Every(Theme.Timing.PAGE_REFRESH, new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    });
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            stop();
        }
    };

    DriverScreenTest(ContextWrapper context, DisplayManager displays) {
        this.context = context;
        this.displays = displays;
        source = CarFeed.sensors();
    }

    /** The About rows: the display list, the test and Stop buttons, why the test is off, and the last result. Starts the watch. */
    View row() {
        LinearLayout c = Ui.column(context);
        c.addView(Ui.text(context, "Driver screen test", true, false));
        for (Display d : displays.getDisplays()) {
            DisplayMetrics m = new DisplayMetrics();
            d.getRealMetrics(m);
            TextView t = Ui.text(context, DriverScreen.displayLine(d.getDisplayId(), d.getName(), m.widthPixels, m.heightPixels, m.densityDpi,
                    d.getFlags(), d.getState()), false, true);
            t.setTextIsSelectable(true);
            c.addView(t);
        }
        testButton = Ui.button(context, "Driver screen test (" + Theme.DRIVER_TEST_MS / Theme.MS_PER_S + " s)", false, new Runnable() {
            @Override
            public void run() {
                press();
            }
        });
        // The buttons are as wide as their text, at the left, not the width of the page (designer-20 F11)
        c.addView(testButton, Ui.wrap(context, false));
        hintView = Ui.text(context, "", false, true);
        c.addView(hintView);
        stopButton = Ui.button(context, "Stop", false, new Runnable() {
            @Override
            public void run() {
                stop();
            }
        });
        c.addView(stopButton, Ui.wrap(context, false));
        resultView = Ui.text(context, result, false, true);
        resultView.setTextIsSelectable(true);
        c.addView(resultView);
        refresh();
        watch.start();
        return c;
    }

    /** The row went out of sight (About left, Settings paused, developer mode off, the activity ending): the window and the watch end. */
    void leave() {
        watch.stop();
        stop();
    }

    /** Settings is in sight again with the row still on the page: its buttons follow the car again. */
    void resume() {
        if (testButton != null) {
            refresh();
            watch.start();
        }
    }

    /** The row is no longer on the page: nothing writes to its views. */
    void detach() {
        testButton = null;
        stopButton = null;
        hintView = null;
        resultView = null;
    }

    /** The buttons from a fresh gear read: the test only in P, Stop only while the window is up. */
    private void refresh() {
        if (testButton == null) {
            return;
        }
        boolean inP = CarFeed.readGear(source) == Event.Gear.P;
        Ui.enable(testButton, inP);
        Ui.enable(stopButton, window != null);
        hintView.setText(inP ? "" : "Only in P");
        resultView.setText(result);
    }

    private void press() {
        if (window != null) {
            return;
        }
        if (!DriverScreen.allowed(CarFeed.readGear(source), CarFeed.readKmh(source))) {
            finish(DriverScreen.ONLY_IN_P, -1);
            return;
        }
        Display[] all = displays.getDisplays();
        int[] ids = new int[all.length];
        int[] widths = new int[all.length];
        int[] heights = new int[all.length];
        Point size = new Point();
        for (int i = 0; i < all.length; i++) {
            all[i].getRealSize(size);
            ids[i] = all[i].getDisplayId();
            widths[i] = size.x;
            heights[i] = size.y;
        }
        int at = DriverScreen.pick(ids, widths, heights);
        if (at < 0) {
            finish(DriverScreen.NONE, -1);
            return;
        }
        int[] box = DriverScreen.box(widths[at], heights[at]);
        final float font = context.getResources().getConfiguration().fontScale;
        RailWindow.Made made = RailWindow.driverTest(context, all[at], box[0], box[1], box[2], box[3], new RailWindow.Maker() {
            @Override
            public View make(android.content.Context displayContext) {
                return new DriverTestView(displayContext, font);
            }
        });
        if (made.window == null) {
            finish(made.error, ids[at]);
            return;
        }
        window = made.window;
        shownId = ids[at];
        displays.registerDisplayListener(this, null);
        context.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        poll.start();
        Anim.after(Theme.Timing.DRIVER_TEST, timeout);
        finish(DriverScreen.ACCEPTED, shownId);
    }

    private void finish(String outcome, int displayId) {
        result = DriverScreen.result(outcome, displayId, System.currentTimeMillis());
        refresh();
    }

    /** Removes the window at once, whatever took it down. Safe to call twice. */
    void stop() {
        Anim.cancel(timeout);
        poll.stop();
        if (window != null) {
            window.hide();
            window = null;
            shownId = -1;
            displays.unregisterDisplayListener(this);
            context.unregisterReceiver(screenOff);
        }
        refresh();
    }

    @Override
    public void onDisplayAdded(int displayId) {
    }

    @Override
    public void onDisplayRemoved(int displayId) {
        if (displayId == shownId) {
            stop();
        }
    }

    @Override
    public void onDisplayChanged(int displayId) {
    }
}
