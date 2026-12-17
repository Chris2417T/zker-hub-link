package com.zkerhub.link.app;

/**
 * Where one app item of the real HUD is drawn while it glides between modes (DECISIONS S129d, S131, L12): the sign, each turn-signal arrow and the power bar
 * each have one. Pure Java on {@link Anim.Glide}, so the rules run on the JVM: a glide only when asked to and only when something is showing (a HUD that is
 * off, a sign that is hidden or a preview window snaps to the new place with no frames); a second flip mid-glide starts again from the place shown; the same
 * target again restarts nothing; a stored edit (the Layout page's drag) snaps; and the sign's size glides with its place (a size is the item's own number, the
 * sign's percent). The drawn box of the sign is cut to the area on every frame, so no frame of a glide, with a warning effect round the sign or not, is ever
 * outside it.
 */
final class HudSignMotion {
    private final Anim.Glide glide;
    private final Anim.Glide sizeGlide;
    private final Anim.Place at = new Anim.Place();
    private final Anim.Place sizeAt = new Anim.Place();
    private boolean placed;
    private int targetX;
    private int targetY;
    private int targetSize;

    HudSignMotion(Anim.Clock clock) {
        glide = new Anim.Glide(clock);
        sizeGlide = new Anim.Glide(clock);
    }

    /** As {@link #place(int, int, int, HudModes.Move, boolean)} for an item with no size of its own: the size stays 0. */
    boolean place(int px, int py, HudModes.Move move, boolean animatable) {
        return place(px, py, 0, move, animatable);
    }

    /**
     * Takes the place the item should be at (its left and top) and its size. {@link HudModes.Move#GLIDE} glides when {@code animatable};
     * {@link HudModes.Move#SNAP} and a glide that cannot show go there at once; {@link HudModes.Move#NONE} keeps a motion already
     * going to the same place, and snaps to a different one (an edit). Returns true while frames are needed.
     */
    boolean place(int px, int py, int size, HudModes.Move move, boolean animatable) {
        if (!placed) {
            placed = true;
            target(px, py, size);
            glide.snap(at);
            sizeGlide.snap(sizeAt);
            return false;
        }
        if (move == HudModes.Move.GLIDE && animatable) {
            target(px, py, size);
            glide.to(at);
            sizeGlide.to(sizeAt);
        } else if (move != HudModes.Move.NONE || px != targetX || py != targetY || size != targetSize) {
            target(px, py, size);
            glide.snap(at);
            sizeGlide.snap(sizeAt);
        }
        return active();
    }

    private void target(int px, int py, int size) {
        targetX = px;
        targetY = py;
        targetSize = size;
        at.x = px;
        at.y = py;
        sizeAt.x = size;
    }

    int targetX() {
        return targetX;
    }

    int targetY() {
        return targetY;
    }

    /** The item's left on this frame, in pixels. */
    int x() {
        return Math.round(glide.x());
    }

    int y() {
        return Math.round(glide.y());
    }

    /** The item's size on this frame (the sign's percent). */
    int size() {
        return Math.round(sizeGlide.x());
    }

    /** True while the item is on its way, so a frame is wanted. */
    boolean active() {
        return glide.active() || sizeGlide.active();
    }

    /** The drawn box on this frame: left, top, side, always inside {@code area}. */
    int[] box(int sizePct, int[] area) {
        return HudLayout.box(x(), y(), sizePct, area);
    }
}
