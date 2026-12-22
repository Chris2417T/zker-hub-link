package com.zkerhub.link.app;

import android.content.Context;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/**
 * Puts the rail on top of other apps (the overlay permission) at the driver edge, and the HUD sign on the HUD display.
 * The only class that names {@code WindowManager.LayoutParams} (DECISIONS S48 G3, amended by S54 item 2), so the window
 * flags are set in one place: never keep the screen on, never take focus, and leave every touch outside the rail to the
 * app underneath. The HUD window is an overlay on its own display, not focusable and not touchable, so it can never take
 * BACK. The screen-edge window covers the whole screen with the same flags and an alpha of at most 0.8. The numbers come from {@link Theme} (S55), and {@link #spec()} and {@link #hudSpec} are exactly what the windows
 * are built from, so a test can check them.
 */
final class RailWindow {
    private final Context context;
    private final WindowManager windows;
    private final boolean hud;
    private final boolean check;
    private final boolean edge;
    private final int[] box = new int[4];
    /** The quick panel: the rail's window with its own flags, gravity and width (S73 G7). */
    private boolean panel;
    private boolean railRight = true;
    private int railX;
    private int railY;
    /** The rail's height in pixels; zero wraps the view. */
    private int railH;
    /** The rail's width in pixels; zero wraps the view. */
    private int railW;
    private View view;
    /** The free area as last read: asking the system for the insets every frame of a drag would be a call each time. */
    private int[] area;
    private long areaAt;

    RailWindow(Context context) {
        this(context, false, false, false);
    }

    private RailWindow(Context context, boolean hud, boolean check, boolean edge) {
        this.context = context;
        this.hud = hud;
        this.check = check;
        this.edge = edge;
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    /** A window on the HUD display, through that display's own context (S54 item 2). */
    static RailWindow onDisplay(Context context, Display display) {
        return new RailWindow(context.createDisplayContext(display), true, false, false);
    }

    /** Builds the view for the window once its display context exists. */
    interface Maker {
        View make(Context displayContext);
    }

    /** The driver screen test window, or why there is none: the exception's class and message, never swallowed (DD3). */
    static final class Made {
        final RailWindow window;
        final String error;

        Made(RailWindow window, String error) {
            this.window = window;
            this.error = error;
        }
    }

    /**
     * The driver screen test (DD3): a HUD-flags window at x, y, width, height on {@code display}, its context made in the same try
     * as the add, so any refusal comes back as text and nothing is left behind.
     */
    static Made driverTest(Context context, Display display, int x, int y, int width, int height, Maker maker) {
        try {
            RailWindow w = new RailWindow(context.createDisplayContext(display), true, false, false);
            w.box[0] = x;
            w.box[1] = y;
            w.box[2] = width;
            w.box[3] = height;
            View v = maker.make(w.context());
            w.windows.addView(v, w.params());
            w.view = v;
            return new Made(w, null);
        } catch (RuntimeException e) {
            return new Made(null, e.getClass().getName() + ": " + e.getMessage());
        }
    }

    /** The full-screen frames of the screen check on the HUD display (S70). */
    static RailWindow checkWindowOn(Context context, Display display) {
        return new RailWindow(context.createDisplayContext(display), false, true, false);
    }

    /** The full-screen window of the screen-edge warning: it takes no touch, no focus and never keeps the screen on. */
    static RailWindow edge(Context context) {
        return new RailWindow(context, false, false, true);
    }

    /**
     * The quick button's window (S67): placed and dragged like the rail, with the rail's flags, so it takes no focus and a
     * touch outside it goes to the app below. It is added after the rail, so it sits on top of it.
     */
    static RailWindow quickButton(Context context) {
        return new RailWindow(context);
    }

    /**
     * The centre-screen power bar's window (power-bar D3, D4): the rail's flags, so it takes no focus and a touch outside it goes to the app
     * below, and exactly the bar's box in size (never full-screen); placed from the free area's left and top by {@link #placeRail}.
     */
    static RailWindow powerBar(Context context) {
        return new RailWindow(context);
    }

    /** The power bar's button strip window (power-float-controls C1a): the same flags, its own small box beside the bar, so the bar's window never changes for it. */
    static RailWindow powerStrip(Context context) {
        return new RailWindow(context);
    }

    /** The quick panel's window: the same, and it is also told of a touch outside it, to close (S73 G7). */
    static RailWindow quickPanel(Context context) {
        RailWindow w = new RailWindow(context);
        w.panel = true;
        return w;
    }

    /**
     * The sprint panel's window (SP5, designer-02 section 1): the rail's flags and alpha 1 (not the edge's 0.8), never keep-screen-on, exactly the panel's box (grown only for
     * a resize), placed from the free area's left and top by {@link #placeRail}. It takes the touches in its box and none outside it.
     */
    static RailWindow sprint(Context context) {
        return new RailWindow(context);
    }

    /** What the sprint window is built from at a box: width, height, type, flags, pixel format, gravity, then x and y from the free area's left and top. */
    static int[] sprintSpec(int x, int y, int width, int height) {
        return spec(false, x, y, width, height);
    }

    /** The button's params: the rail's, at a side, {@code x} from that edge and {@code y} from the top. */
    static int[] quickButtonSpec(boolean right, int x, int y) {
        return spec(right, x, y);
    }

    /** The panel's flags: not focusable, outside touches pass on, and a touch outside is reported to the panel. */
    static int quickPanelFlags() {
        return Theme.QUICK_PANEL_FLAGS;
    }

    /** The panel's params with its height wrapped and no offset: flags, type and gravity are the same as below. */
    static int[] quickPanelSpec(boolean right, int x, int width) {
        return quickPanelSpec(right, x, 0, width, 0);
    }

    /** The panel's params: {@code width} by {@code height} (the panel's computed height, Q8), {@code x} from the side's edge and {@code y} pixels from the centre line. */
    static int[] quickPanelSpec(boolean right, int x, int y, int width, int height) {
        return new int[] {width, height > 0 ? height : Theme.WINDOW_WRAP, Theme.WINDOW_TYPE, quickPanelFlags(), Theme.WINDOW_FORMAT,
            right ? Theme.WINDOW_GRAVITY_CENTER_RIGHT : Theme.WINDOW_GRAVITY_CENTER_LEFT, x, y};
    }

    /** Places the panel at a side, {@code x} from that edge, {@code y} from the centre line, {@code width} by {@code height}. Moves it at once when it is already up. */
    void dockPanel(boolean right, int x, int y, int width, int height) {
        if (railRight == right && railX == x && railY == y && box[2] == width && box[3] == height) {
            return;
        }
        railRight = right;
        railX = x;
        railY = y;
        box[2] = width;
        box[3] = height;
        refit();
    }

    /** The context the window lives in; views for the HUD are made with it so they match that display. */
    Context context() {
        return context;
    }

    /** The window flags: not focusable, and touches outside the rail go to the window below. */
    static int flags() {
        return Theme.WINDOW_FLAGS;
    }

    /** The HUD window flags: not focusable, not touchable. */
    static int hudFlags() {
        return Theme.HUD_WINDOW_FLAGS;
    }

    /** What the rail window is built from at the right edge, top: width, height, type, flags, pixel format, gravity, x, y. */
    static int[] spec() {
        return spec(true, 0, 0);
    }

    /**
     * The rail window params for a docked rail ({@code right} edge or left, {@code x} from that edge) at {@code y} from
     * the top, or a rail being dragged (left, x and y from the top-left corner). Width and height wrap the view.
     */
    static int[] spec(boolean right, int x, int y) {
        return spec(right, x, y, 0);
    }

    /**
     * As above, with the window {@code height} pixels high; zero wraps the view. The rail's window is exactly as high as the
     * rail now is, so a touch below a collapsed rail goes to the app under it (S96 C2).
     */
    static int[] spec(boolean right, int x, int y, int height) {
        return spec(right, x, y, 0, height);
    }

    /** As above, and {@code width} pixels wide as well; zero wraps. A free rail is placed from its left and top, with its own size (S88). */
    static int[] spec(boolean right, int x, int y, int width, int height) {
        return new int[] {width > 0 ? width : Theme.WINDOW_WRAP, height > 0 ? height : Theme.WINDOW_WRAP, Theme.WINDOW_TYPE, flags(),
            Theme.WINDOW_FORMAT, right ? Theme.WINDOW_GRAVITY_RIGHT : Theme.WINDOW_GRAVITY_LEFT, x, y};
    }

    /** Docks the rail to an edge at {@code y} from the top (S65 G1). Moves it at once when it is already up. */
    void dock(boolean right, int y) {
        dock(right, y, 0);
    }

    /**
     * Docks the rail at {@code y} and {@code height} in one update, so the position and the size of a frame arrive together
     * (S96 C2). Does nothing when neither changed.
     */
    void dock(boolean right, int y, int height) {
        dock(right, 0, y, height);
    }

    /** As above, {@code x} pixels in from the edge it is docked to (the quick button keeps clear of the edge, S148). */
    void dock(boolean right, int x, int y, int height) {
        if (railRight == right && railX == x && railY == y && railH == height) {
            return;
        }
        railRight = right;
        railX = x;
        railY = y;
        railH = height;
        refit();
    }

    /** Follows the finger while dragging: the top-left corner, in pixels (S65 G1). */
    void dragTo(int x, int y) {
        dragTo(x, y, railH);
    }

    void dragTo(int x, int y, int height) {
        railRight = false;
        railX = x;
        railY = y;
        railH = height;
        refit();
    }


    /**
     * Places the free rail: its left, top, width and height in the free area, in one update (S96 C2, S136a). Does nothing when none
     * changed.
     */
    void placeRail(int x, int y, int width, int height) {
        if (!railRight && railX == x && railY == y && railW == width && railH == height) {
            return;
        }
        railRight = false;
        railX = x;
        railY = y;
        railW = width;
        railH = height;
        refit();
    }

    /**
     * The room a window can use: the width and height of the screen less the status bar and the dock, then the left and top inset.
     * Windows with these flags are laid out inside the bars, so placement is in this room and not in the display's pixels (S136a,
     * refuter 172 H3). Android 10 and older, or a refusal, gives the whole display.
     */
    int[] freeArea() {
        long now = Anim.now();
        if (area != null && now - areaAt < Theme.AREA_CACHE_MS) {
            return area.clone();
        }
        area = measureArea();
        areaAt = now;
        return area.clone();
    }

    /** The system-bar insets of a window now, in px: top, bottom, left, right; zeros where they cannot be read (F2, About). */
    static int[] barInsets(Context c) {
        if (android.os.Build.VERSION.SDK_INT < Theme.BARS_CONTROLLER_SDK) {
            return new int[4];
        }
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            android.graphics.Insets in = wm.getCurrentWindowMetrics().getWindowInsets()
                    .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars());
            return new int[] {in.top, in.bottom, in.left, in.right};
        } catch (RuntimeException e) {
            return new int[4];
        }
    }

    /** The free area of the screen as a window gets it, for the Settings page that places the floating bar: width, height, left and top. */
    static int[] freeAreaOf(Context context) {
        return measure(context, (WindowManager) context.getSystemService(Context.WINDOW_SERVICE));
    }

    private int[] measureArea() {
        return measure(context, windows);
    }

    private static int[] measure(Context context, WindowManager windows) {
        android.util.DisplayMetrics d = context.getResources().getDisplayMetrics();
        int[] whole = {d.widthPixels, d.heightPixels, 0, 0};
        if (android.os.Build.VERSION.SDK_INT < Theme.BARS_CONTROLLER_SDK) {
            return whole;
        }
        try {
            android.view.WindowMetrics m = windows.getCurrentWindowMetrics();
            android.graphics.Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            android.graphics.Rect b = m.getBounds();
            int w = b.width() - in.left - in.right;
            int h = b.height() - in.top - in.bottom;
            return w > 0 && h > 0 ? new int[] {w, h, in.left, in.top} : whole;
        } catch (RuntimeException e) {
            return whole;
        }
    }

    private void refit() {
        if (view != null && !hud) {
            try {
                windows.updateViewLayout(view, params());
            } catch (RuntimeException e) {
                // the window is gone; show() reports it when it is next tried
            }
        }
    }

    /**
     * Paints the system status and navigation bars in the page canvas with dark or light icons to match (S65), so the car's
     * top panel does not show the default Material tint. Here because this is the one class that names {@code Window}.
     */
    static void paintBars(android.app.Activity activity) {
        android.view.Window w = activity.getWindow();
        w.setStatusBarColor(Theme.pageBg);
        w.setNavigationBarColor(Theme.pageBg);
        w.getDecorView().setSystemUiVisibility(Theme.night ? 0 : Theme.BARS_LIGHT_FLAGS);
        // The window keeps the appearance its theme gave it at creation; the controller changes it live (S89)
        if (android.os.Build.VERSION.SDK_INT >= Theme.BARS_CONTROLLER_SDK) {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(Theme.barsAppearance(Theme.night), Theme.BARS_LIGHT_APPEARANCE);
            }
        }
    }

    /** The edge window flags: not focusable, not touchable, and laid out over the whole screen. */
    static int edgeFlags() {
        return Theme.EDGE_WINDOW_FLAGS;
    }

    /**
     * The window opacity of the edge window. Android 12 drops touches that pass through another app's full-screen
     * overlay unless its alpha is at most 0.8, so this is that limit (refuter-67 K20).
     */
    static float edgeAlpha() {
        return Theme.EDGE_WINDOW_ALPHA;
    }

    /** The alpha the window is built with: the edge window is capped (above), every other window is opaque. */
    static float windowAlpha(boolean edge) {
        return edge ? edgeAlpha() : 1;
    }

    /** What the edge window is built from: width, height, type, flags, pixel format and gravity. */
    static int[] edgeSpec() {
        return new int[] {Theme.WINDOW_FILL, Theme.WINDOW_FILL, Theme.WINDOW_TYPE, edgeFlags(), Theme.WINDOW_FORMAT,
                Theme.EDGE_WINDOW_GRAVITY};
    }

    /** What the HUD window is built from: width, height, type, flags, pixel format, gravity, then x and y in display pixels. */
    static int[] hudSpec(int x, int y, int width, int height) {
        return new int[] {width, height, Theme.WINDOW_TYPE, hudFlags(), Theme.WINDOW_FORMAT, Theme.HUD_WINDOW_GRAVITY, x, y};
    }

    /** The screen check window flags: not focusable, not touchable, laid out over the system bars. */
    static int checkFlags() {
        return Theme.SCREEN_CHECK_FLAGS;
    }

    /** How see-through the frames are. */
    static float checkAlpha() {
        return Theme.SCREEN_CHECK_ALPHA;
    }

    /** What the screen check window is built from: width, height, type, flags, pixel format and gravity. */
    static int[] checkSpec() {
        return new int[] {Theme.SCREEN_CHECK_MATCH, Theme.SCREEN_CHECK_MATCH, Theme.WINDOW_TYPE, checkFlags(), Theme.WINDOW_FORMAT,
                Theme.HUD_WINDOW_GRAVITY};
    }

    private WindowManager.LayoutParams params() {
        if (check) {
            int[] s = checkSpec();
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(s[0], s[1], s[2], s[3], s[4]);
            p.gravity = s[5];
            p.alpha = checkAlpha();
            return p;
        }
        if (hud) {
            int[] s = hudSpec(box[0], box[1], box[2], box[3]);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(s[0], s[1], s[2], s[3], s[4]);
            p.gravity = s[5];
            p.x = s[6];
            p.y = s[7];
            return p;
        }
        int[] s = edge ? edgeSpec() : panel ? quickPanelSpec(railRight, railX, railY, box[2], box[3]) : spec(railRight, railX, railY, railW, railH);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(s[0], s[1], s[2], s[3], s[4]);
        p.gravity = s[5];
        if (!edge) {
            p.x = s[6];
            p.y = s[7];
        }
        p.alpha = windowAlpha(edge);
        return p;
    }

    boolean shown() {
        return view != null;
    }

    /** HUD only: where the window sits and how big it is. Moves it at once when it is already up. */
    void place(int x, int y, int width, int height) {
        if (box[0] == x && box[1] == y && box[2] == width && box[3] == height) {
            return;
        }
        box[0] = x;
        box[1] = y;
        box[2] = width;
        box[3] = height;
        if (view != null) {
            try {
                windows.updateViewLayout(view, params());
            } catch (RuntimeException e) {
                // the display went away; the display listener will notice
            }
        }
    }

    /** Adds the view; false if the system refused (the permission is gone, or the display is gone). */
    boolean show(View v) {
        if (view != null) {
            return true;
        }
        try {
            windows.addView(v, params());
        } catch (RuntimeException e) {
            return false;
        }
        view = v;
        return true;
    }

    /** Puts the view on top of the windows added since: removed and added again, while it is up. False when the system refused it this time. */
    boolean raise(View v) {
        if (view == null) {
            return true;
        }
        hide();
        return show(v);
    }

    /** App Lab overrides density at onCreate (e.g. 2.0) but drops to physical display density (1.5) on uiMode config changes; restore it. */
    @SuppressWarnings("deprecation")
    static boolean restoreDensity(android.content.res.Resources r, float createDensity, int createDensityDpi) {
        android.util.DisplayMetrics m = r.getDisplayMetrics();
        if (createDensity <= 0f || m.density <= 0f || (m.density == createDensity && m.densityDpi == createDensityDpi)) {
            return false;
        }
        m.scaledDensity = m.scaledDensity * (createDensity / m.density);
        m.density = createDensity;
        m.densityDpi = createDensityDpi;
        return true;
    }

    /** Removes the view at once. Safe to call twice. */
    void hide() {
        if (view == null) {
            return;
        }
        View v = view;
        view = null;
        try {
            windows.removeViewImmediate(v);
        } catch (RuntimeException e) {
            // already gone
        }
    }
}
