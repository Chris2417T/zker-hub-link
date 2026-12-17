package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where the sprint overlay sits (SP7, SP19, designer-02 section 1): shares of the room, and the least move that keeps the panel clear of the rail and its sign,
 * the quick button and the floating bar with its strip. The shape of {@link QuickPlace#clear}, but exact: it tries every edge that can bound the free
 * places, so the move is the smallest there is, from any side. Pure Java in pixels; boxes are {left, top, width, height}, the room {left, top, right, bottom}.
 */
final class SprintPlace {
    private SprintPlace() {
    }

    /** The room: the free area less {@code margin} on every side, so a change of area never puts the panel off screen. */
    static int[] room(int areaW, int areaH, int margin) {
        return new int[] {margin, margin, Math.max(margin, areaW - margin), Math.max(margin, areaH - margin)};
    }

    /** The panel's left and top for a stored place (hundredths of a percent of the room the panel leaves), inside the room. */
    static int[] spot(int fineX, int fineY, int w, int h, int[] room) {
        return new int[] {room[0] + RailDrag.finePx(fineX, room[2] - room[0], w), room[1] + RailDrag.finePx(fineY, room[3] - room[1], h)};
    }

    /** The stored place for a left and top: it comes back to within a pixel through {@link #spot}. */
    static int[] fine(int left, int top, int w, int h, int[] room) {
        return new int[] {RailDrag.fine(left - room[0], room[2] - room[0], w), RailDrag.fine(top - room[1], room[3] - room[1], h)};
    }

    /** {@code x}, {@code y} pulled inside the room (a panel wider than it sits at its left). */
    static int[] inside(int x, int y, int w, int h, int[] room) {
        return new int[] {Math.max(room[0], Math.min(room[2] - w, x)), Math.max(room[1], Math.min(room[3] - h, y))};
    }

    /**
     * The panel's {x, y} moved the least that keeps it {@code gap} clear of every obstacle and inside the room. The obstacles come in groups of falling
     * importance: the rail's window, the quick button, then the bar and its strip. When no place is clear of all of them the least important group is let
     * go, then the next (SP19.4); when not even the rail leaves a place, the panel is only held inside the room. A null group is not there.
     */
    static int[] clear(int x, int y, int w, int h, int[] room, int gap, int[] rail, int[] quick, int[][] bar) {
        List<int[][]> groups = new ArrayList<>();
        groups.add(rail == null ? new int[0][] : new int[][] {rail});
        groups.add(quick == null ? new int[0][] : new int[][] {quick});
        groups.add(bar == null ? new int[0][] : bar);
        int[] from = inside(x, y, w, h, room);
        for (int use = groups.size(); use > 0; use--) {
            List<int[]> boxes = new ArrayList<>();
            for (int g = 0; g < use; g++) {
                boxes.addAll(Arrays.asList(groups.get(g)));
            }
            int[] at = least(from, w, h, room, gap, boxes);
            if (at != null) {
                return at;
            }
        }
        return from;
    }

    /** What a place is given for a drop, a size change, a rail move or a change of area: a Running panel is only held inside the room (the rail is drawn above it), any other is cleared. */
    static int[] settle(boolean running, int x, int y, int w, int h, int[] room, int gap, int[] rail, int[] quick, int[][] bar) {
        return running ? inside(x, y, w, h, room) : clear(x, y, w, h, room, gap, rail, quick, bar);
    }

    /** The stored place cleared: the default place (bottom-right of the room) when nothing was stored. */
    static int[] place(SprintSize.Record r, int w, int h, int[] room, int gap, int[] rail, int[] quick, int[][] bar) {
        int[] at = spot(r.x, r.y, w, h, room);
        return clear(at[0], at[1], w, h, room, gap, rail, quick, bar);
    }

    /** True when a panel at {@code x}, {@code y} is clear of every box by {@code gap}. */
    static boolean isClear(int x, int y, int w, int h, int gap, List<int[]> boxes) {
        for (int[] b : boxes) {
            if (QuickPlace.near(x, y, w, h, b, gap)) {
                return false;
            }
        }
        return true;
    }

    private static int[] least(int[] from, int w, int h, int[] room, int gap, List<int[]> boxes) {
        List<Integer> xs = new ArrayList<>();
        List<Integer> ys = new ArrayList<>();
        xs.add(from[0]);
        ys.add(from[1]);
        xs.add(room[0]);
        xs.add(room[2] - w);
        ys.add(room[1]);
        ys.add(room[3] - h);
        for (int[] b : boxes) {
            xs.add(b[0] + b[2] + gap);
            xs.add(b[0] - gap - w);
            ys.add(b[1] + b[3] + gap);
            ys.add(b[1] - gap - h);
        }
        int[] best = null;
        long bestD = 0;
        for (int cx : xs) {
            if (cx < room[0] || cx + w > room[2]) {
                continue;
            }
            for (int cy : ys) {
                if (cy < room[1] || cy + h > room[3] || !isClear(cx, cy, w, h, gap, boxes)) {
                    continue;
                }
                long dx = cx - from[0];
                long dy = cy - from[1];
                long d = dx * dx + dy * dy;
                if (best == null || d < bestD) {
                    bestD = d;
                    best = new int[] {cx, cy};
                }
            }
        }
        return best;
    }
}
