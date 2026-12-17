package com.zkerhub.link.app;

import java.util.Arrays;

/**
 * What the HUD view knows about the turn-signal looks (hud-signals D3, D5; hud-edge-glow D4a, D12): whether they are shown, where the two arrow boxes are,
 * the look settings, which sides are lit and since when. Pure Java, so the rule "redraw only when it would look different" and what a frame draws run on the
 * JVM: {@link #set}, {@link #looks} and {@link #lit} say whether anything changed, and the view invalidates only then; {@link #play} draws the lit sides of
 * the scene onto any {@link SignalScene.Sink}.
 */
final class HudArrowDraw {
    private boolean seen;
    private boolean on;
    private int[] left = new int[4];
    private int[] right = new int[4];
    private float[] leftShape = new float[0];
    private float[] rightShape = new float[0];
    private boolean litLeft;
    private boolean litRight;
    private SignalSpec spec = SignalSpec.standard(HudMode.STANDARD);
    private SignalScene scene;
    private final SignalAnim anim = new SignalAnim();

    /** Takes the shown flag and the two boxes (left, top, width, height); true when they differ from the last ones. */
    boolean set(boolean show, int[] leftBox, int[] rightBox) {
        boolean same = seen && on == show && Arrays.equals(left, leftBox) && Arrays.equals(right, rightBox);
        if (same) {
            return false;
        }
        seen = true;
        on = show;
        left = leftBox.clone();
        right = rightBox.clone();
        leftShape = HudArrows.shape(left, true);
        rightShape = HudArrows.shape(right, false);
        scene = SignalScene.build(spec, left, right);
        return true;
    }

    /** Takes the look settings; true when they would look different, and the scene is made again then only. */
    boolean looks(SignalSpec next) {
        if (next.sameAs(spec) && scene != null) {
            return false;
        }
        spec = next;
        scene = SignalScene.build(spec, left, right);
        return true;
    }

    /** Takes which arrows are lit at {@code now}; true when that differs from the last. A side that turns on starts its run from now. */
    boolean lit(boolean leftLit, boolean rightLit, long now) {
        anim.lit(leftLit, rightLit, now);
        if (litLeft == leftLit && litRight == rightLit) {
            return false;
        }
        litLeft = leftLit;
        litRight = rightLit;
        return true;
    }

    boolean on() {
        return on;
    }

    boolean litLeft() {
        return litLeft;
    }

    boolean litRight() {
        return litRight;
    }

    int[] leftBox() {
        return left.clone();
    }

    int[] rightBox() {
        return right.clone();
    }

    SignalScene scene() {
        return scene;
    }

    SignalSpec spec() {
        return spec;
    }

    /** Whether a frame loop is needed at {@code now}: the pair is shown and a sweep is running or a march is lit. */
    boolean frames(long now) {
        return on && anim.running(spec.look, now);
    }

    /** The box to redraw for the lit sides, or null when none. */
    int[] bounds() {
        return scene == null ? null : scene.bounds(litLeft, litRight);
    }

    /** The window went or the feed stopped: nothing is remembered as lit. */
    void clear() {
        anim.clear();
    }

    /** Draws the lit sides of a shown pair; {@code frozen} (the Layout page, a preview) shows each at the fixed frame of its run. */
    void play(SignalScene.Sink sink, boolean frozen, long now) {
        if (!on || scene == null) {
            return;
        }
        long fixed = SweepMotion.previewElapsed();
        scene.play(sink, litLeft ? (frozen ? fixed : anim.elapsed(0, now)) : Theme.SIGNAL_DARK,
                litRight ? (frozen ? fixed : anim.elapsed(1, now)) : Theme.SIGNAL_DARK);
    }

    /** The silhouette (x, y corners) of each arrow to draw now: none while the pair is not shown. */
    float[][] drawn() {
        if (!on) {
            return new float[0][];
        }
        if (litLeft && litRight) {
            return new float[][] {leftShape, rightShape};
        }
        return litLeft ? new float[][] {leftShape} : litRight ? new float[][] {rightShape} : new float[0][];
    }
}
