package com.zkerhub.link.app;

/**
 * The arrow shapes of the Turn signals page (hud-edge-glow D2, D8, D9): ids 1 to 12 are designer-03's (1 and 10 are no longer offered, 7 Dec list f), 13 is Car style (the default, drawn from
 * {@link HudArrows#shape}). Pure Java: {@link #build} gives the path of a shape in a box as commands and points, tip toward the left for the left arrow and
 * mirrored for the right; a line shape is inset by half its line width so the stroke stays inside the box. Shapes are stored by id. The shape data itself
 * (unit-box points, kinds, names) is in Theme.
 */
final class ArrowShapes {
    static final int CAR_STYLE = Theme.SIGNAL_SHAPE_CAR;
    /** What a shape is drawn as: a fill, an open line, a closed line, or a fill with a rounded line. */
    static final int FILL = 0;
    static final int STROKE = 1;
    static final int OUTLINE = 2;
    static final int ROUND = 3;
    /** Path commands: move, line, cubic, close. */
    static final int M = 0;
    static final int L = 1;
    static final int C = 2;
    static final int Z = 3;

    /** The ids in the order the page lists them: Car style first (D9). */
    static final int[] ORDER = Theme.SIGNAL_SHAPE_ORDER;
    static final String[] NAMES = Theme.SIGNAL_SHAPE_NAMES;

    /** A shape placed in a box: how to draw it, the line width in pixels (0 for a fill), and the path. */
    static final class Built {
        final int kind;
        final float lineW;
        final int[] cmd;
        final float[] pts;

        Built(int kind, float lineW, int[] cmd, float[] pts) {
            this.kind = kind;
            this.lineW = lineW;
            this.cmd = cmd;
            this.pts = pts;
        }
    }

    private ArrowShapes() {
    }

    /** The id kept in range: anything unknown, and a shape that is no longer offered (Current arrow, Curved turn arrow), is Car style. */
    static int valid(int id) {
        for (int gone : Theme.SIGNAL_SHAPE_GONE) {
            if (id == gone) {
                return CAR_STYLE;
            }
        }
        return id >= 1 && id <= CAR_STYLE ? id : CAR_STYLE;
    }

    /** The shape {@code id} (1 to 13) in {@code box} (left, top, width, height); {@code left}: the tip is at the box's left side, else the same path mirrored. */
    static Built build(int id, int[] box, boolean left) {
        id = valid(id);
        if (id == CAR_STYLE) {
            float[] p = HudArrows.shape(box, left);
            int[] cmd = new int[p.length / 2 + 1];
            cmd[0] = M;
            for (int i = 1; i < cmd.length - 1; i++) {
                cmd[i] = L;
            }
            cmd[cmd.length - 1] = Z;
            return new Built(FILL, 0, cmd, p);
        }
        int at = id - 1;
        int kind = Theme.SIGNAL_SHAPE_KIND[at];
        float[] unit = Theme.SIGNAL_SHAPE_PTS[at];
        float lw = kind == FILL ? 0 : Theme.SIGNAL_SHAPE_LW[at] * Math.min(box[2], box[3]);
        float ins = lw / 2f;
        float iw = box[2] - 2 * ins;
        float ih = box[3] - 2 * ins;
        float[] out = new float[unit.length];
        for (int i = 0; i < out.length; i += 2) {
            out[i] = left ? box[0] + ins + unit[i] * iw : box[0] + box[2] - ins - unit[i] * iw;
            out[i + 1] = box[1] + ins + unit[i + 1] * ih;
        }
        return new Built(kind, lw, Theme.SIGNAL_SHAPE_CMD[at], out);
    }
}
