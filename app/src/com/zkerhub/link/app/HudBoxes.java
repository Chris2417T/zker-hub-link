package com.zkerhub.link.app;

/**
 * What goes inside the car's boxes on the Layout canvas (L1): the label each box shows, the live gear letter and the
 * part of the canvas a gear change redraws. Pure Java over the rows and tokens in {@link Theme}; the box geometry itself is
 * {@link HudCar}'s and is not touched here.
 */
final class HudBoxes {
    private HudBoxes() {
    }

    /** Text width in pixels at the size the caller has set. */
    interface Measure {
        float width(String text);
    }

    /** The full form if it fits the box, else the short one if that fits, else null: the label is dropped rather than clipped (J16). */
    static String pick(String full, String shortForm, Measure m, float textHeight, int[] box) {
        if (HudCar.fits(m.width(full), textHeight, box)) {
            return full;
        }
        return HudCar.fits(m.width(shortForm), textHeight, box) ? shortForm : null;
    }

    /** The label size in HUD pixels for a canvas that shows the whole 1440 pixel display: {@link #labelPx(float, float, float, float)}. */
    static float labelPx(float canvasPx, float density, float fontScale) {
        return labelPx(canvasPx, Theme.HUD_WIDTH_PX, density, fontScale);
    }

    /**
     * The label size in HUD pixels: Theme's, or more where the scaled canvas would show it under the least dp (at the font scale); the canvas is
     * {@code canvasPx} wide for a view {@code viewPx} HUD pixels wide (L8).
     */
    static float labelPx(float canvasPx, float viewPx, float density, float fontScale) {
        float scale = canvasPx / viewPx;
        return Math.max(Theme.HUD_GUIDE_TEXT_PX, Theme.LAYOUT_BOX_TEXT_MIN_DP * density * Math.max(1f, fontScale) / scale);
    }

    /**
     * The hatch of the blockage (L4): 45 degree lines, {@code gap} apart along each side, as x1, y1, x2, y2 for each, every end on or inside the box.
     * Made once for a box and kept by the caller.
     */
    static float[] hatch(int[] box, float gap) {
        int n = (int) Math.floor((box[2] + box[3]) / gap) + 1;
        float[] out = new float[4 * n];
        for (int i = 0; i < n; i++) {
            float d = i * gap;
            float x1 = Math.min(d, box[2]);
            float y2 = Math.min(d, box[3]);
            out[4 * i] = box[0] + x1;
            out[4 * i + 1] = box[1] + d - x1;
            out[4 * i + 2] = box[0] + d - y2;
            out[4 * i + 3] = box[1] + y2;
        }
        return out;
    }

    /** The gear box's inside: {letter size, the letter's centre y}; a letter that would be under {@code minPx} is dropped (size 0), never clipped. */
    static float[] gear(int[] box, float minPx) {
        return new float[] {letterPx(box[2], box[3], minPx), box[1] + box[3] / 2f};
    }

    /**
     * Where "Gear" goes: just above the gear box, outside it, as {centre x, bottom y}; null when the label would leave the display or lie over
     * another car box ({@code rows} and {@code more}, which may be null) or over the sign (left, top, side; a side of 0 is no sign) (L2).
     */
    static float[] above(int[] box, float w, float h, int[][] rows, int[][] more, float signLeft, float signTop, float signSide) {
        float bottom = box[1] - Theme.LAYOUT_LABEL_GAP_PX;
        float top = bottom - h;
        float left = Math.max(0, Math.min(Theme.HUD_WIDTH_PX - w, box[0] + box[2] / 2f - w / 2));
        if (top < 0 || w > Theme.HUD_WIDTH_PX
                || (signLeft < left + w && signLeft + signSide > left && signTop < bottom && signTop + signSide > top)
                || over(left, top, w, h, box, rows) || over(left, top, w, h, box, more)) {
            return null;
        }
        return new float[] {left + w / 2, bottom};
    }

    private static boolean over(float left, float top, float w, float h, int[] self, int[][] rows) {
        if (rows == null) {
            return false;
        }
        for (int[] r : rows) {
            if (r != self && r[0] < left + w && r[0] + r[2] > left && r[1] < top + h && r[1] + r[3] > top) {
                return true;
            }
        }
        return false;
    }

    private static float letterPx(float w, float h, float minPx) {
        float px = Math.min(Theme.LAYOUT_GEAR_LETTER_PX, Math.min(h * Theme.LAYOUT_LETTER_H, w / Theme.LAYOUT_LETTER_W));
        return px < minPx ? 0 : px;
    }

    /** P, R, N or D; the dash when the gear is not known (not driving, or a failed read). */
    static String letter(Event.Gear gear) {
        return gear == null || gear == Event.Gear.UNKNOWN ? Theme.HUD_GEAR_UNKNOWN : gear.name();
    }

    /** The gear's box in the state this mode shows: the one the canvas redraws on a gear change. */
    static int[] shiftBox(HudMode mode) {
        return HudCar.gearBox(mode, HudCar.navigating());
    }

    /** The rectangle of a canvas drawn at {@code scale} that a box covers, a pixel wider each way: left, top, right, bottom. */
    static int[] dirty(int[] box, float scale) {
        return dirty(box, scale, 0, 0);
    }

    /** As above for a canvas whose view starts at HUD pixel ({@code viewX}, {@code viewY}) (L8): the box's place in the view, then scaled. */
    static int[] dirty(int[] box, float scale, float viewX, float viewY) {
        return new int[] {(int) Math.floor((box[0] - viewX) * scale) - 1, (int) Math.floor((box[1] - viewY) * scale) - 1,
            (int) Math.ceil((box[0] + box[2] - viewX) * scale) + 1, (int) Math.ceil((box[1] + box[3] - viewY) * scale) + 1};
    }
}
