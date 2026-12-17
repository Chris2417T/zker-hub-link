package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.view.Display;

/**
 * The "Screen check" choice (DECISIONS S70, S101, S104): Off, Rulers, Matrix or Car graphics (S130), drawn over the whole HUD display and only
 * there, so the owner can report how much of it is really visible. The state lives in memory only: it is off when the app
 * starts and stays on until switched off or the process ends. Every look starts in any gear and stops itself when the car
 * moves, unless the developer switch keeps it (L13, L16). The window is a {@link Pane} so a test can use a fake.
 */
final class ScreenCheck {
    static final int OFF = 0;
    static final int RULERS = 1;
    static final int MATRIX = 2;
    static final int CAR_GRAPHICS = 3;
    static final int CAR_GRAPHICS_FINE = 4;

    /** The window the check puts up. */
    interface Pane {
        /** Shows a look ({@code mode} {@link #RULERS}, {@link #MATRIX} or {@link #CAR_GRAPHICS}); false if the system refused. */
        boolean show(int mode);

        /** Removes them at once. Safe to call twice. */
        void hide();
    }

    /** Reads the car while a check is on, wherever the user is (L16a): started with the check, stopped with it. */
    interface Watch {
        /** Starts reading; each good read goes to {@code check}'s carState. Safe to call twice. */
        void start(ScreenCheck check);

        /** Stops reading at once. Safe to call twice. */
        void stop();
    }

    private static ScreenCheck shared;

    private final Pane hud;
    private final Watch watch;
    private int mode = OFF;
    private boolean hidden;
    /** The last check ended because the car moved (L13); the home card says so until a check starts again. */
    private boolean stoppedByMotion;

    ScreenCheck(Pane hud) {
        this(hud, null);
    }

    ScreenCheck(Pane hud, Watch watch) {
        this.hud = hud;
        this.watch = watch;
    }

    /** The one switch of the app process. */
    static ScreenCheck get(Context context) {
        if (shared == null) {
            shared = new ScreenCheck(new HudPane(context.getApplicationContext()), new CarWatch(context.getApplicationContext()));
        }
        return shared;
    }

    /** Whether {@code mode} is one of the two car graphics looks. */
    static boolean isCar(int mode) {
        return mode == CAR_GRAPHICS || mode == CAR_GRAPHICS_FINE;
    }

    boolean isOn() {
        return mode != OFF;
    }

    /** Off, Rulers, Matrix, Car graphics or Car graphics, fine. */
    int mode() {
        return mode;
    }

    /** The mode after this one, wrapping from Car graphics to Off. */
    int nextMode() {
        return CheckGeometry.next(mode);
    }

    /**
     * Puts the rulers or the matrix up on the HUD, or takes them away for Off. False, and nothing shown, if there is no HUD
     * display or the system refused the window; the check is then Off.
     */
    boolean set(int next) {
        if (next == OFF) {
            off();
            return true;
        }
        hidden = false;
        stoppedByMotion = false;
        boolean shown = showNow(next);
        if (shown && watch != null) {
            watch.start(this);
        }
        return shown;
    }

    private boolean showNow(int next) {
        if (!hud.show(next)) {
            off();
            return false;
        }
        mode = next;
        return true;
    }

    /** Whether the car graphics are hidden for the "check off" photo (the check itself stays on). */
    boolean isHidden() {
        return hidden;
    }

    /**
     * Hides the car graphics for the second photo, or shows them again. Hidden: the window is gone and nothing runs.
     */
    void setHidden(boolean hide) {
        if (!isCar(mode) || hide == hidden) {
            return;
        }
        hidden = hide;
        hud.hide();
        if (!hide) {
            showNow(mode);
        }
    }

    /**
     * The car's gear and speed, read while a check is on: the first good read of moving ends it, with a note, unless {@code keep}
     * (the developer switch) is on (L13). A read that failed or says nothing keeps the state as it is.
     */
    void carState(Event.Gear gear, double kmh, boolean keep) {
        if (mode == OFF || keep || !CheckGeometry.moving(gear, kmh)) {
            return;
        }
        off();
        stoppedByMotion = true;
    }

    /** Whether the last check ended because the car moved. */
    boolean stoppedByMotion() {
        return stoppedByMotion;
    }

    /** Clears the "Stopped: the car moved" note once a fresh reading confirms the car is parked or stopped again. */
    void clearStoppedIfParked(Event.Gear gear, double kmh) {
        if (stoppedByMotion && (gear != Event.Gear.UNKNOWN || !Double.isNaN(kmh)) && !CheckGeometry.moving(gear, kmh)) {
            stoppedByMotion = false;
        }
    }

    /** The page the check is controlled from went out of sight: the car graphics end with it. */
    void leftPage() {
        if (isCar(mode)) {
            off();
        }
    }

    /** Removes the HUD window. */
    void off() {
        if (watch != null) {
            watch.stop();
        }
        hud.hide();
        mode = OFF;
        hidden = false;
        stoppedByMotion = false;
    }

    /** The car's gear and speed on one timer that lives only while a check is on; its own reads, apart from the drive's feed. */
    private static final class CarWatch implements Watch, CarInputs.Sink {
        private final Context context;
        private final CarFeed feed = CarFeed.real();
        private Anim.Every timer;
        private ScreenCheck check;
        private Event.Gear gear = Event.Gear.UNKNOWN;
        private double kmh = Double.NaN;

        CarWatch(Context context) {
            this.context = context;
            feed.bind(this);
        }

        @Override
        public void start(ScreenCheck target) {
            check = target;
            if (timer == null) {
                timer = new Anim.Every(Theme.Timing.CAR_SPEED_POLL, new Runnable() {
                    @Override
                    public void run() {
                        read();
                    }
                });
                timer.start();
            }
        }

        @Override
        public void stop() {
            if (timer != null) {
                timer.stop();
                timer = null;
            }
        }

        private void read() {
            gear = Event.Gear.UNKNOWN;
            kmh = Double.NaN;
            feed.pollSpeed();
            feed.pollGear();
            check.carState(gear, kmh, new AppPrefs(context).keepChecks());
        }

        @Override
        public void onFix(CarInputs.Fix fix) {
        }

        @Override
        public void onCarSpeed(double speed) {
            kmh = speed;
        }

        @Override
        public void onGear(Event.Gear read) {
            gear = read;
        }

        @Override
        public void onCarStatus(String why) {
        }

        @Override
        public void onUnavailable() {
        }
    }

    /** Finds the HUD by its size on every display event, like {@link HudWindow}, and covers it with the frames. */
    private static final class HudPane implements Pane, DisplayManager.DisplayListener {
        private static final int NONE = -1;
        private final Context context;
        private final DisplayManager displays;
        private boolean open;
        private int shownId = NONE;
        private RailWindow window;
        private int mode = RULERS;
        private int shownMode = OFF;

        HudPane(Context context) {
            this.context = context;
            displays = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        }

        @Override
        public boolean show(int next) {
            mode = next;
            if (!open) {
                open = true;
                displays.registerDisplayListener(this, null);
            }
            recheck();
            return window != null;
        }

        @Override
        public void hide() {
            if (open) {
                open = false;
                displays.unregisterDisplayListener(this);
            }
            drop();
        }

        private void drop() {
            if (window != null) {
                window.hide();
            }
            window = null;
            shownId = NONE;
            shownMode = OFF;
        }

        private void recheck() {
            if (!open) {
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
            int at = HudLayout.pick(ids, widths, heights);
            if (at < 0 || all[at].getState() == Display.STATE_OFF) {
                drop();
                return;
            }
            if (window != null && ids[at] == shownId && shownMode == mode) {
                return;
            }
            drop();
            RailWindow w;
            try {
                w = RailWindow.checkWindowOn(context, all[at]);
            } catch (RuntimeException e) {
                return;
            }
            if (w.show(new CheckView(w.context(), mode, AppBuild.LABEL, new AppPrefs(context).hudInsets()))) {
                window = w;
                shownId = ids[at];
                shownMode = mode;
            }
        }

        @Override
        public void onDisplayAdded(int displayId) {
            recheck();
        }

        @Override
        public void onDisplayRemoved(int displayId) {
            recheck();
        }

        @Override
        public void onDisplayChanged(int displayId) {
            recheck();
        }
    }
}
