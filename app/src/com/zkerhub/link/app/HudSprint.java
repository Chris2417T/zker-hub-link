package com.zkerhub.link.app;

/**
 * The sprint meter as the HUD window keeps it (builder-34 S3): whether it is wanted, its box, the picture, and its own motion, which glides to another mode's place with the sign (L12). Pure Java on
 * {@link HudSignMotion}, so the rules run on the JVM: a meter that goes (hidden, no clear place) or a window that goes snaps its motion at once, so no frame loop is left ticking for something not drawn
 * (Z11); the latest picture is kept while the window is away and shown when it is back, with nothing replayed (Z12); and on every frame the box is moved clear of the sign's box of that frame (Z8).
 */
final class HudSprint {
    /** What {@link #set} changed: nothing, only the picture (the view redraws the meter's box), or whether it shows or where (the window is applied again). */
    static final int NOTHING = 0;
    static final int PICTURE = 1;
    static final int MOVED = 2;
    private final HudSignMotion motion;
    private boolean on;
    private int[] box = new int[4];
    private SprintHud.Picture picture;

    HudSprint(Anim.Clock clock) {
        motion = new HudSignMotion(clock);
    }

    /**
     * Takes what the drive wants now. {@code wanted} with a box and a picture shows the meter; {@code move} says how it reaches the box (a glide only while {@code visible}, the window really up).
     * Gives {@link #NOTHING} for the same thing again, {@link #PICTURE} when only the picture is new, else {@link #MOVED}.
     */
    int set(boolean wanted, int[] next, SprintHud.Picture pic, HudModes.Move move, boolean visible) {
        boolean now = wanted && next != null && pic != null;
        boolean place = now != on || now && !java.util.Arrays.equals(box, next);
        boolean same = !place && pic == picture;
        if (same && move == HudModes.Move.NONE) {
            return NOTHING;
        }
        if (!place && move == HudModes.Move.NONE) {
            picture = pic;
            return PICTURE;
        }
        on = now;
        picture = pic;
        if (next != null) {
            box = next.clone();
        }
        // a meter that is not shown is simply at its place: no glide goes on under it
        motion.place(box[0], box[1], now ? move : HudModes.Move.SNAP, visible && now);
        return MOVED;
    }

    boolean on() {
        return on;
    }

    SprintHud.Picture picture() {
        return picture;
    }

    /** Whether the meter is on its way, so a frame is wanted. */
    boolean active() {
        return motion.active();
    }

    /** The window went: the meter is at its place, no frames. */
    void drop() {
        motion.place(box[0], box[1], HudModes.Move.SNAP, false);
    }

    /** The meter's box on this frame (where its motion has it) moved clear of {@code signBox} of the same frame, or null when it is not shown or has no clear place. */
    int[] frame(int[] signBox, int[] area) {
        if (!on) {
            return null;
        }
        return SprintHud.frame(new int[] {motion.x(), motion.y(), box[2], box[3]}, signBox, area);
    }

    /** Whether an arrow shows lit: a preview window or the open Layout page (with the arrows' switch on) lights both, else the car's signal (CP46). */
    static boolean arrowLit(boolean preview, boolean editing, boolean arrowsOn, boolean car) {
        return preview || editing && arrowsOn || car;
    }

    /** The drive wants its own meter: switched on, with a box and a picture. */
    static boolean real(boolean wanted, int[] box, SprintHud.Picture pic) {
        return wanted && box != null && pic != null;
    }

    /** The Layout page is open and has a box for the meter. */
    static boolean edit(boolean editing, int[] box) {
        return editing && box != null;
    }
}
