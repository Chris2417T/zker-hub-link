package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java speed-camera projection, tap hit-testing and road-side facing resolution for the offline map editor.
 *
 * <p>Singapore and Malaysia are left-hand traffic (LHT): on a two-way road segment {@code A -> B}, tapping on the
 * left side of {@code A -> B} places a camera facing traffic travelling {@code A -> B}, and tapping on the right side
 * faces traffic travelling {@code B -> A}. On a one-way road ({@link OsmLimits#onewayOf} 1 or 2), the camera always
 * faces the one-way direction of travel.
 */
final class MapCameraPlacement {
    /** One camera projected into map metres for display and tap hit-testing. */
    static final class MapCamera {
        final long id;
        final boolean user;
        final int latE6;
        final int lonE6;
        final float x;
        final float y;
        final int type;
        final boolean redLight;
        final int bearing;
        final boolean muted;

        MapCamera(long id, boolean user, int latE6, int lonE6, float x, float y, int type, boolean redLight, int bearing, boolean muted) {
            this.id = id;
            this.user = user;
            this.latE6 = latE6;
            this.lonE6 = lonE6;
            this.x = x;
            this.y = y;
            this.type = type;
            this.redLight = redLight;
            this.bearing = bearing;
            this.muted = muted;
        }
    }

    /** Resolved road-side camera placement for a map tap. */
    static final class Placement {
        final int latE6;
        final int lonE6;
        final int bearing;
        final String road;
        final String side;

        Placement(int latE6, int lonE6, int bearing, String road, String side) {
            this.latE6 = latE6;
            this.lonE6 = lonE6;
            this.bearing = bearing;
            this.road = road;
            this.side = side;
        }
    }

    private MapCameraPlacement() {
    }

    /** Combines built-in dataset cameras and user cameras, projected into map metres. */
    static List<MapCamera> collect(CameraFile file, List<CameraStore.UserCamera> users, Set<Long> muted, MapGeometry geo) {
        List<MapCamera> out = new ArrayList<>();
        if (geo == null) {
            return out;
        }
        if (file != null) {
            for (int i = 0; i < file.count(); i++) {
                long id = file.id(i);
                int latE6 = file.latE6(i);
                int lonE6 = file.lonE6(i);
                float x = (float) geo.xOf(lonE6 / Theme.MAP_CAM_MICRO);
                float y = (float) geo.yOf(latE6 / Theme.MAP_CAM_MICRO);
                boolean isMuted = muted != null && muted.contains(id);
                out.add(new MapCamera(id, false, latE6, lonE6, x, y, file.type(i), file.redLight(i), file.bearing(i), isMuted));
            }
        }
        if (users != null) {
            for (CameraStore.UserCamera u : users) {
                float x = (float) geo.xOf(u.lonE6 / Theme.MAP_CAM_MICRO);
                float y = (float) geo.yOf(u.latE6 / Theme.MAP_CAM_MICRO);
                boolean isMuted = muted != null && muted.contains(u.id);
                out.add(new MapCamera(u.id, true, u.latE6, u.lonE6, x, y, u.type, u.type == CameraFile.TYPE_RED_LIGHT, u.bearing, isMuted));
            }
        }
        return out;
    }

    /** Nearest camera within {@code radiusM} of map point {@code (tapX, tapY)}, or null if none. */
    static MapCamera hitTest(List<MapCamera> cameras, double tapX, double tapY, double radiusM) {
        if (cameras == null || cameras.isEmpty() || !(radiusM > 0)) {
            return null;
        }
        double bestD2 = radiusM * radiusM;
        MapCamera best = null;
        for (int i = 0; i < cameras.size(); i++) {
            MapCamera c = cameras.get(i);
            double dx = c.x - tapX;
            double dy = c.y - tapY;
            double d2 = dx * dx + dy * dy;
            if (d2 <= bestD2) {
                if (best == null || d2 < bestD2 || (c.user && !best.user)) {
                    bestD2 = d2;
                    best = c;
                }
            }
        }
        return best;
    }

    /**
     * Resolves a map tap at {@code (lat, lon)} into a camera placement whose facing follows the side of the nearest
     * road (LHT: left side of segment {@code A -> B} faces {@code A -> B}, right side faces {@code B -> A}; one-way
     * roads always face the one-way travel direction).
     */
    static Placement resolve(OsmLimits map, MapGeometry geo, double lat, double lon, double searchRadiusM) {
        int latE6 = (int) Math.round(lat * Theme.MAP_CAM_MICRO);
        int lonE6 = (int) Math.round(lon * Theme.MAP_CAM_MICRO);
        if (map == null || geo == null) {
            return new Placement(latE6, lonE6, CameraFile.BEARING_UNKNOWN, "", "");
        }
        double radius = Math.max(searchRadiusM, Theme.MAP_CAM_ROAD_SNAP_M);
        int[] near = map.near(lat, lon, radius, Theme.MAP_CANDIDATES);
        if (near.length == 0) {
            return new Placement(latE6, lonE6, CameraFile.BEARING_UNKNOWN, "", "");
        }
        double px = geo.xOf(lon);
        double py = geo.yOf(lat);
        int bestRec = -1;
        double bestD2 = -1;
        double bestDx = 0;
        double bestDy = 0;
        double bestAx = 0;
        double bestAy = 0;
        for (int r : near) {
            int count = map.nodesOf(r);
            for (int i = 1; i < count; i++) {
                double ax = geo.xOf(map.lonOf(r, i - 1) / Theme.MAP_CAM_MICRO);
                double ay = geo.yOf(map.latOf(r, i - 1) / Theme.MAP_CAM_MICRO);
                double bx = geo.xOf(map.lonOf(r, i) / Theme.MAP_CAM_MICRO);
                double by = geo.yOf(map.latOf(r, i) / Theme.MAP_CAM_MICRO);
                double dx = bx - ax;
                double dy = by - ay;
                double len2 = dx * dx + dy * dy;
                if (!(len2 > 0)) {
                    continue;
                }
                double t = ((px - ax) * dx + (py - ay) * dy) / len2;
                if (t < 0) {
                    t = 0;
                } else if (t > 1) {
                    t = 1;
                }
                double cx = ax + t * dx;
                double cy = ay + t * dy;
                double d2 = (px - cx) * (px - cx) + (py - cy) * (py - cy);
                if (bestRec < 0 || d2 < bestD2) {
                    bestD2 = d2;
                    bestRec = r;
                    bestDx = dx;
                    bestDy = dy;
                    bestAx = ax;
                    bestAy = ay;
                }
            }
        }
        if (bestRec < 0) {
            return new Placement(latE6, lonE6, CameraFile.BEARING_UNKNOWN, "", "");
        }
        int bearing = resolveBearing(bestDx, bestDy, px - bestAx, py - bestAy, map.onewayOf(bestRec));
        String road = map.nameOf(bestRec);
        if (road == null) {
            road = "";
        }
        int oneway = map.onewayOf(bestRec);
        String side = oneway != 0 ? "One-way" : ((bestDx * (py - bestAy) - bestDy * (px - bestAx)) >= 0 ? "Left lane" : "Right lane");
        return new Placement(latE6, lonE6, bearing, road, side);
    }

    /**
     * Pure bearing solver for a directed road segment {@code (segDx, segDy)} in east-north metres and tap offset
     * {@code (offX, offY)} from segment start, under left-hand traffic (Singapore & Malaysia).
     */
    static int resolveBearing(double segDx, double segDy, double offX, double offY, int oneway) {
        double fwdDeg = Math.toDegrees(Math.atan2(segDx, segDy));
        int fwd = normalizeBearing((int) Math.round(fwdDeg));
        if (oneway == 1) {
            return fwd;
        }
        if (oneway == 2) {
            return flipBearing(fwd);
        }
        // Two-way LHT: cross > 0 means tap is on the left of A->B (traffic moving A->B); cross < 0 means right of A->B (traffic moving B->A)
        double cross = segDx * offY - segDy * offX;
        return cross >= 0 ? fwd : flipBearing(fwd);
    }

    /** Normalizes any degree value into {@code 0..359}. */
    static int normalizeBearing(int deg) {
        int r = deg % Theme.MAP_CAM_FULL_TURN;
        return r < 0 ? r + Theme.MAP_CAM_FULL_TURN : r;
    }

    /** Flips a bearing by 180 degrees, or returns 0 when currently unknown. */
    static int flipBearing(int bearing) {
        if (bearing == CameraFile.BEARING_UNKNOWN) {
            return 0;
        }
        return (normalizeBearing(bearing) + Theme.MAP_CAM_HALF_TURN) % Theme.MAP_CAM_FULL_TURN;
    }

    /** Human-readable facing label, e.g. {@code "90° E"} or {@code "Both ways"}. */
    static String bearingLabel(int bearing) {
        if (bearing == CameraFile.BEARING_UNKNOWN) {
            return "Both ways";
        }
        int b = normalizeBearing(bearing);
        int idx = (int) Math.floor((b + Theme.MAP_CAM_FULL_TURN / (Theme.MAP_CAM_COMPASS.length * 2.0))
                / (Theme.MAP_CAM_FULL_TURN / (double) Theme.MAP_CAM_COMPASS.length)) % Theme.MAP_CAM_COMPASS.length;
        return b + "° " + Theme.MAP_CAM_COMPASS[idx];
    }

    /** Road name nearest to {@code (lat, lon)}, or empty string when none is within the road snap radius. */
    static String nearestRoad(OsmLimits map, MapGeometry geo, double lat, double lon) {
        return resolve(map, geo, lat, lon, Theme.MAP_CAM_ROAD_SNAP_M).road;
    }
}
