package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * What the panel's view draws for a layout, in order (SP26c): each block with the box it is drawn in, and only blocks that are present (a layout has no head line, splits
 * column, App or Set up in some sizes); the resize marks are drawn after it, the left one always and the right one when laid out. The view draws exactly this list, so a test walks it for every layout without an Android canvas. Pure Java.
 */
final class SprintPlan {
    static final int SIGN = 0;
    static final int HEAD = 1;
    static final int AGAIN = 2;
    static final int SET_UP = 3;
    static final int METER = 4;
    static final int CLOCK = 5;
    static final int SPLITS = 6;
    static final int APP = 7;
    static final int CLOSE = 8;

    /** One block to draw: its kind and its box (left, top, width, height), never null. */
    static final class Item {
        final int kind;
        final int[] box;

        Item(int kind, int[] box) {
            this.kind = kind;
            this.box = box;
        }
    }

    private SprintPlan() {
    }

    /** The blocks of {@code l}: {@code standing} offers Again and Set up in the meter's place, {@code rows} says there are split rows to draw. */
    static List<Item> of(SprintLayout l, boolean standing, boolean rows) {
        List<Item> out = new ArrayList<>();
        out.add(new Item(SIGN, l.sign));
        add(out, HEAD, l.head);
        if (standing && l.again != null) {
            out.add(new Item(AGAIN, l.again));
            add(out, SET_UP, l.setUp);
        } else {
            out.add(new Item(METER, l.meter));
        }
        out.add(new Item(CLOCK, l.clock));
        if (rows && l.shown > 0) {
            add(out, SPLITS, l.splits);
        }
        add(out, APP, l.app);
        out.add(new Item(CLOSE, l.close));
        return out;
    }

    private static void add(List<Item> out, int kind, int[] box) {
        if (box != null) {
            out.add(new Item(kind, box));
        }
    }
}
