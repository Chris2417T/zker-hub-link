package com.zkerhub.link.app;

import android.graphics.Path;

/**
 * The land of the country background as paths, one for each zoom band and one for the fine tier, made once when the map is loaded
 * (on the load thread, not in a frame) and kept across a change of day or night: a frame only draws them. Bands whose thinning is
 * the same share one path.
 */
final class BackgroundPaths {
    private final MapBackground background;
    private final Path[] land = new Path[MapBackground.bands()];
    private final Path fine;

    BackgroundPaths(MapBackground background) {
        this.background = background;
        for (int band = 0; band < land.length; band++) {
            if (band > 0 && background.landPoints(band) == background.landPoints(band - 1)) {
                land[band] = land[band - 1];
            } else {
                land[band] = path(background.landPoints(band), background.landStarts(band));
            }
        }
        fine = path(background.finePoints(), background.fineStarts());
    }

    private static Path path(float[] pts, int[] starts) {
        Path p = new Path();
        for (int r = 0; r + 1 < starts.length; r++) {
            int from = starts[r];
            int to = starts[r + 1];
            if (to - from < 3) {
                continue;
            }
            p.moveTo(pts[from * 2], pts[from * 2 + 1]);
            for (int i = from + 1; i < to; i++) {
                p.lineTo(pts[i * 2], pts[i * 2 + 1]);
            }
            p.close();
        }
        return p;
    }

    MapBackground background() {
        return background;
    }

    Path land(int band) {
        return land[Math.min(band, land.length - 1)];
    }

    Path fine() {
        return fine;
    }
}
