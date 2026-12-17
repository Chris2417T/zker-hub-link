package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import java.util.Map;

/**
 * The live preview box of the Turn signals and Blind spot pages (hud-edge-glow D6, D9, hud-bsm): the HUD at the page's width, the car's boxes faintly under
 * the chosen look, drawn by {@link HudView#paint} so it shows what the HUD draws. Without the demo it shows a still frame (both sides lit, no frames); while
 * a demo runs it runs its own frame loop, which ends with the demo.
 */
final class SignalPreview extends View {
    private final HudView hud;
    private final Anim.Frames frames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            invalidate();
        }
    });
    private final Context context;
    private final boolean bsmOnly;
    private boolean demo;
    private boolean bsmDemo;
    private HudBsm.Config bsmCfg = HudBsm.Config.DEFAULT;

    SignalPreview(Context context) {
        this(context, false);
    }

    SignalPreview(Context context, boolean bsmOnly) {
        super(context);
        this.context = context;
        this.bsmOnly = bsmOnly;
        hud = new HudView(context);
        hud.signalFrozen(true);
        hud.bsmFrozen(true);
        hud.signShown(false);
        hud.carLayer(HudMode.STANDARD);
        if (bsmOnly) {
            hud.signals(false, false);
            hud.bsmConfig(bsmCfg.withOn(true));
            hud.bsm(HudBsm.LIT, HudBsm.BLINK);
        } else {
            hud.signals(true, true);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, Math.min(w * Theme.HUD_HEIGHT_PX / Theme.HUD_WIDTH_PX, Ui.dp(context, Theme.SIGNAL_PREVIEW_H_DP)));
    }

    /** Takes the stored settings: the turn-signal look (on Turn signals) or the blind-spot alert (on Blind spot) and the area. */
    void show(Map<String, ?> stored) {
        hud.setArea(HudPlaces.area(stored), HudPlaces.insets(stored), false);
        if (bsmOnly) {
            bsmCfg = HudBsm.config(stored);
            hud.arrows(false, new int[4], new int[4]);
            hud.bsmConfig(bsmCfg.withOn(true));
            if (!bsmDemo) {
                hud.bsmFrozen(true);
                hud.bsm(HudBsm.LIT, HudBsm.BLINK);
            }
        } else {
            int[][] ar = HudArrows.boxes(stored, HudMode.STANDARD);
            hud.arrows(true, ar[0], ar[1]);
            hud.looks(SignalSpec.of(stored, HudMode.STANDARD));
            hud.bsmConfig(HudBsm.Config.DEFAULT);
        }
        invalidate();
    }

    /** The demo lights these sides now. */
    void demo(boolean left, boolean right) {
        if (!demo) {
            demo = true;
            hud.signalFrozen(false);
            frames.start();
        }
        hud.signals(left, right);
        invalidate();
    }

    /** Plays the blind-spot alert live in the preview box (calm pulse or fast blink), or returns to the still frame when stopped. */
    void bsmDemo(int left, int right) {
        boolean active = left != HudBsm.OFF || right != HudBsm.OFF;
        bsmDemo = active;
        if (active) {
            hud.bsmConfig(bsmCfg.withOn(true));
            hud.bsmFrozen(false);
            hud.bsm(left, right);
            frames.start();
        } else {
            frames.stop();
            hud.bsmStop();
            if (bsmOnly) {
                hud.bsmConfig(bsmCfg.withOn(true));
                hud.bsmFrozen(true);
                hud.bsm(HudBsm.LIT, HudBsm.BLINK);
            }
        }
        invalidate();
    }

    /** The demo ended, or the page was left: no frames, the still frame again. */
    void demoEnd() {
        frames.stop();
        hud.signalStop();
        hud.bsmStop();
        demo = false;
        bsmDemo = false;
        hud.signalFrozen(true);
        hud.bsmFrozen(true);
        if (bsmOnly) {
            hud.signals(false, false);
            hud.bsmConfig(bsmCfg.withOn(true));
            hud.bsm(HudBsm.LIT, HudBsm.BLINK);
        } else {
            hud.signals(false, false);
            hud.signals(true, true);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float scale = Math.min(getWidth() / (float) Theme.HUD_WIDTH_PX, getHeight() / (float) Theme.HUD_HEIGHT_PX);
        c.save();
        c.scale(scale, scale);
        hud.paint(c);
        c.restore();
    }
}
