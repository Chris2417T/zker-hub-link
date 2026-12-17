package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Where an edge band may be drawn (hud-edge-glow D4a, D7, D9). Pure Java over the visible area and the car's boxes: {@link #span} gives the stretch of an edge
 * a band covers for its length and position, and {@link #pieces} cuts that stretch around the car's boxes (with a gap) and drops what is too short. Everything
 * is in HUD pixels, along one axis at a time.
 */
final class EdgeBands {
    private EdgeBands() {
    }

    /** The boxes an edge band must keep off for a mode: none (L11, L11a: an edge band is cut by nothing the car draws). */
    static int[][] obstacles(HudMode mode) {
        return new int[0][];
    }

    /**
     * The stretch {start, end} of an edge from {@code origin} of {@code length} that a band of {@code lenPct} percent covers, its centre {@code posPermille}
     * thousandths of the edge from the edge's centre; the band is moved in so it never runs past the edge.
     */
    static int[] span(int origin, int length, int lenPct, int posPermille) {
        int len = Math.max(0, Math.min(length, Math.round(length * Math.max(0, Math.min(Theme.PERCENT, lenPct)) / (float) Theme.PERCENT)));
        float centre = origin + length / 2f + length * posPermille / (float) Theme.SIGNAL_PERMILLE;
        int start = Math.round(centre - len / 2f);
        start = Math.max(origin, Math.min(origin + length - len, start));
        return new int[] {start, start + len};
    }

    /**
     * The pieces {start, end} of the stretch [{@code start}, {@code end}] along one axis that are clear of every obstacle: an obstacle counts when its
     * extent across the band meets [{@code crossLo}, {@code crossHi}) once both are widened by {@code gap}, and it cuts the stretch by its own extent plus
     * the gap. A piece shorter than {@code minLen} is dropped. {@code alongX}: the stretch runs along x (a top or bottom band), else along y.
     */
    static int[][] pieces(int start, int end, int crossLo, int crossHi, boolean alongX, int[][] obstacles, int gap, int minLen) {
        List<int[]> cuts = new ArrayList<>();
        for (int[] o : obstacles) {
            int oa = alongX ? o[0] : o[1];
            int oal = alongX ? o[2] : o[3];
            int oc = alongX ? o[1] : o[0];
            int ocl = alongX ? o[3] : o[2];
            if (oc - gap < crossHi && oc + ocl + gap > crossLo) {
                cuts.add(new int[] {oa - gap, oa + oal + gap});
            }
        }
        List<int[]> out = new ArrayList<>();
        int at = start;
        while (at < end) {
            int next = end;
            int resume = -1;
            for (int[] c : cuts) {
                if (c[0] <= at && c[1] > at) {
                    resume = Math.max(resume, c[1]);
                }
            }
            if (resume >= 0) {
                at = resume;
                continue;
            }
            for (int[] c : cuts) {
                if (c[0] > at && c[0] < next) {
                    next = c[0];
                }
            }
            if (next - at >= minLen && next - at > 0) {
                out.add(new int[] {at, next});
            }
            at = next;
        }
        return out.toArray(new int[0][]);
    }

    /** The total length of pieces. */
    static int total(int[][] pieces) {
        int n = 0;
        for (int[] p : pieces) {
            n += p[1] - p[0];
        }
        return n;
    }
}
