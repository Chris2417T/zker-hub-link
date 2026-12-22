package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.View;
import java.util.Map;

/**
 * The Power bar page's live preview (hud-edge-glow D6, D6a): the HUD as the chosen look draws it, scaled into a tile, with the car's boxes faint under it. At rest it
 * shows a light share at once. "Preview" plays {@link PowerDemo} for {@link Theme#POWER_DEMO_RUN_MS} on one {@link Anim.Frames} loop, the readings stepping at the poll's
 * pace through the real {@link PowerGlide}; with the page's "Also on HUD" it plays on the HUD window too ({@link HudWindow#powerDemo}, the drive's window or its own).
 * On the Screen page ({@link #form}) the tile draws the centre-screen bar or meter alone, as the floating window draws it (the screen's own Look, size,
 * Visibility and Opacity), never the HUD layout (power-bar D26 fault 2, D30). The demo never reads or writes the car. It ends by its time, on {@link #stop}, and the loop count is 0 after.
 */
final class PowerPreview extends View {
    private final HudView hud;
    private final PowerGlide glide;
    private final Anim.Frames frames;
    private HudWindow own;
    private boolean playing;
    private boolean mirror;
    private Runnable onState;
    private long start;
    private Map<String, ?> stored;
    /** The Screen page's form: the centre-screen bar or meter alone, from its own draw and plate. */
    private boolean screenForm;
    private final PowerBarDraw screenDraw = new PowerBarDraw();
    private final DisplayMetrics metrics;
    private final float density;
    private PowerBar.Look screenLook;
    private int[] screenBox = {0, 0};

    PowerPreview(Context context) {
        super(context);
        metrics = context.getResources().getDisplayMetrics();
        density = metrics.density;
        hud = new HudView(context);
        // The demo's own frame loop drives the glide, so the glide's loop is none
        glide = new PowerGlide(new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        }, new PowerGlide.Loop() {
            @Override
            public void start() {
            }

            @Override
            public void stop() {
            }
        });
        frames = new Anim.Frames(new Runnable() {
            @Override
            public void run() {
                tick();
            }
        });
    }

    boolean playing() {
        return playing;
    }

    /** Called whenever the demo starts or stops so the Preview button updates its label. */
    void onState(Runnable r) {
        onState = r;
    }

    /** Which form the tile draws: the centre screen's ({@code screen}, the Power bar > Screen page) or the HUD's (the other two pages). */
    void form(boolean screen) {
        if (screenForm != screen) {
            screenForm = screen;
            if (stored != null) {
                show(stored);
            }
        }
    }

    /** Takes the stored settings: the look at a light share, or the demo's drawn value while it plays; redraws only for what changed. */
    void show(Map<String, ?> settings) {
        stored = settings;
        PowerBar.Look look = PowerBar.look(settings);
        if (screenForm) {
            showScreen(look);
            return;
        }
        HudMode mode = HudModes.shared().shown();
        int[] area = HudPlaces.area(settings);
        hud.setArea(area, HudPlaces.insets(settings), false);
        hud.signShown(false);
        int[] box = PowerHud.box(settings, mode);
        double a = playing ? glide.accel() : Theme.POWER_PREVIEW_ACCEL_PCT / (double) Theme.PERCENT;
        double r = playing ? glide.regen() : look.regenLen / (double) Theme.PERCENT;
        glide.show(look.show);
        glide.oneSide(look.hudMeter());
        glide.riseOn(PowerBar.riseWanted(look.hudMeter(), look));
        hud.showRise(playing ? glide.rise() : look.riseGlow ? Theme.POWER_RISE_DEMO : 0);
        hud.power(true, look, box, a, r, false);
        invalidate();
        if (playing && mirror) {
            HudWindow.powerDemo(true, a, r);
        }
    }

    /** The screen form: the look with the screen's place settings, its shares, and the bar's size as the floating window would have it. */
    private void showScreen(PowerBar.Look look) {
        double a = playing ? glide.accel() : Theme.POWER_PREVIEW_ACCEL_PCT / (double) Theme.PERCENT;
        double r = playing ? glide.regen() : look.regenLen / (double) Theme.PERCENT;
        boolean meter = look.screenMeter();
        glide.show(look.show);
        glide.oneSide(meter);
        glide.peakOn(meter && look.peak);
        glide.riseOn(PowerBar.riseWanted(meter, look));
        screenLook = look.forScreen();
        int[] size = PowerBar.floatSize(look, density, new int[] {metrics.widthPixels, metrics.heightPixels, 0, 0});
        screenBox = new int[] {size[2], size[3]};
        screenDraw.meter(meter, Theme.night, glide.peak());
        screenDraw.rise(playing ? glide.rise() : look.riseGlow ? Theme.POWER_RISE_DEMO : 0);
        screenDraw.place(screenLook.vis, screenLook.op, screenLook.hudLook);
        screenDraw.set(screenLook, screenLook.vertical(), screenBox[0], screenBox[1], a, r);
        invalidate();
        if (playing && mirror) {
            HudWindow.powerDemo(true, a, r);
        }
    }

    /** Plays the demo from its start, for {@link Theme#POWER_DEMO_RUN_MS}; {@code alsoHud} mirrors it on the HUD. */
    void play(boolean alsoHud, Context context, Map<String, ?> settings) {
        stop();
        stored = settings;
        playing = true;
        mirror = alsoHud;
        start = Anim.now();
        glide.stop();
        if (mirror && !HudWindow.up() && HudWindow.displayFound(context)) {
            own = new HudWindow(context, true);
            own.signShown(false);
            own.area(HudPlaces.area(settings), HudPlaces.insets(settings));
            own.power(true, PowerBar.look(settings), PowerHud.box(settings, HudModes.shared().shown()));
            own.openAt(0, 0, HudLayout.clampSize(0));
        }
        frames.start();
        if (onState != null) {
            onState.run();
        }
        tick();
    }

    private void tick() {
        long t = Anim.now() - start;
        if (!playing || t >= Theme.POWER_DEMO_RUN_MS) {
            stop();
            return;
        }
        double[] v = PowerDemo.at(t, PowerBar.look(stored).regenLen);
        glide.to(v[0], v[1]);
        show(stored);
    }

    /** Ends the demo: no frame loop, the HUD shows its real readings again, the page box a still frame. */
    void stop() {
        boolean was = playing;
        playing = false;
        frames.stop();
        glide.stop();
        if (was && mirror) {
            HudWindow.powerDemo(false, 0, 0);
        }
        mirror = false;
        if (own != null) {
            own.close();
            own = null;
        }
        if (was && stored != null) {
            show(stored);
        }
        if (was && onState != null) {
            onState.run();
        }
    }

    /** The window went (screen off, Exit, another app on top) or the view was taken off: the demo ends, no frame loop is left (D6). */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != View.VISIBLE) {
            stop();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (screenForm) {
            drawScreen(c);
            return;
        }
        c.save();
        float scale = getWidth() / (float) Theme.HUD_WIDTH_PX;
        c.scale(scale, scale);
        hud.paint(c);
        c.restore();
    }

    /** The bar or meter alone on the page's surface, scaled down only to fit the tile; the plate and the outline of Stand out are the floating window's alone (D13). */
    private void drawScreen(Canvas c) {
        c.drawColor(Theme.raised);
        if (screenLook == null || screenBox[0] <= 0 || screenBox[1] <= 0) {
            return;
        }
        float fit = Math.min(1f, Math.min(getWidth() * Theme.POWER_PREVIEW_FIT / screenBox[0], getHeight() * Theme.POWER_PREVIEW_FIT / screenBox[1]));
        c.save();
        c.translate(getWidth() / 2f, getHeight() / 2f);
        c.scale(fit, fit);
        c.translate(-screenBox[0] / 2f, -screenBox[1] / 2f);
        screenDraw.draw(c, 0, 0);
        c.restore();
    }
}
