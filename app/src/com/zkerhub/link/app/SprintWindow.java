package com.zkerhub.link.app;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import java.util.Map;

/**
 * The sprint overlay's one window (SP5, designer-02 section 1): {@link RailWindow#sprint}, exactly the panel's box, added when Arm opens the sprint and removed by every end.
 * It is the {@link SprintOverlay.Host}: the windows round the panel and the free area are asked of the drive through {@link Around}, the size and place go to the store as
 * the keys of {@link SprintSize}. Takes no focus, never keeps the screen on, and covers nothing outside its own box. Main thread only.
 */
final class SprintWindow implements SprintOverlay.Host {
    /** The rest of the drive's windows: their boxes (null when one is not up), and putting them above the panel in the order of the z-rule (V5). */
    interface Around {
        int[] rail();

        int[] quick();

        int[][] bar();

        void raise();
    }

    private final Context context;
    private final AppPrefs prefs;
    private final RailWindow window;
    private final Around around;
    private SprintView view;
    private SprintGlideFrames frames;

    SprintWindow(Context context, AppPrefs prefs, Around around) {
        this.context = context;
        this.prefs = prefs;
        this.around = around;
        window = RailWindow.sprint(context);
        SprintFont.load(context);
    }

    /** The overlay this window shows; the view is made with it. */
    void attach(SprintOverlay overlay) {
        view = new SprintView(context, overlay);
        frames = new SprintGlideFrames(overlay);
    }

    boolean shown() {
        return window.shown();
    }

    /** Day or night changed: the panel is drawn again in place, with no window added (V21). */
    void restyle() {
        if (view != null) {
            view.restyle();
        }
    }

    @Override
    public boolean canDraw() {
        return android.provider.Settings.canDrawOverlays(context);
    }

    @Override
    public boolean show(int[] box) {
        window.placeRail(box[0], box[1], box[2], box[3]);
        return view != null && window.show(view);
    }

    @Override
    public void place(int[] box) {
        window.placeRail(box[0], box[1], box[2], box[3]);
    }

    @Override
    public void hide() {
        window.hide();
    }

    @Override
    public void raiseOthers() {
        around.raise();
    }

    @Override
    public int[] area() {
        return window.freeArea();
    }

    @Override
    public int[] rail() {
        return around.rail();
    }

    @Override
    public int[] quick() {
        return around.quick();
    }

    @Override
    public int[][] bar() {
        return around.bar();
    }

    @Override
    public void visible(boolean shown) {
        if (view != null) {
            view.setVisibility(shown ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public void redraw() {
        if (view != null) {
            view.invalidate();
        }
    }

    @Override
    public void frames(boolean on) {
        if (frames == null) {
            return;
        }
        if (on) {
            frames.start();
        } else {
            frames.stop();
        }
    }

    @Override
    public Map<String, ?> stored() {
        return prefs.snapshot();
    }

    @Override
    public void store(Map<String, Object> writes) {
        prefs.writeHud(writes);
    }

    @Override
    public void setUp() {
        context.startActivity(SettingsLink.to(context, SettingsPages.SPRINT));
    }

    @Override
    public void openApp() {
        if (SprintArm.fromSettings()) {
            setUp();
            return;
        }
        context.startActivity(new Intent(context, SpeedLimitActivity.class).addFlags(Theme.INTENT_NEW_TASK | Theme.INTENT_CLEAR_TOP | Theme.INTENT_SINGLE_TOP));
    }

    @Override
    public void panel(int[] inWindow) {
        if (view != null) {
            view.panel(inWindow);
        }
    }
}
