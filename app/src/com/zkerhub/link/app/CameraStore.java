package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java codec for per-camera mutes and user-added "My cameras" (A6 P3, DECISIONS S126e, S126l).
 * User cameras live in a negative ID namespace (-1, -2, ...) so they can never collide with the
 * positive/unsigned IDs in {@code sg_cameras.bin}. Capped at {@link Theme#CAM_USER_MAX} (500).
 */
final class CameraStore {
    private static final double MICRO = 1e6;

    static final class UserCamera {
        final long id;
        final int latE6;
        final int lonE6;
        final int type;
        final int bearing;
        final int createdDay;

        UserCamera(long id, int latE6, int lonE6, int type, int bearing, int createdDay) {
            this.id = id;
            this.latE6 = latE6;
            this.lonE6 = lonE6;
            this.type = type;
            this.bearing = bearing;
            this.createdDay = createdDay;
        }
    }

    private CameraStore() {
    }

    /** Parses comma-separated muted camera IDs; malformed entries are skipped. */
    static Set<Long> parseMuted(String raw) {
        Set<Long> out = new HashSet<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] parts = raw.split(",");
        for (String p : parts) {
            String s = p.trim();
            if (s.isEmpty()) {
                continue;
            }
            try {
                out.add(Long.parseLong(s));
            } catch (NumberFormatException ignored) {
                // skip corrupt token
            }
        }
        return out;
    }

    /** Serializes muted camera IDs in sorted order for deterministic storage. */
    static String formatMuted(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        List<Long> sorted = new ArrayList<>(ids);
        Collections.sort(sorted);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(sorted.get(i));
        }
        return sb.toString();
    }

    /** Parses newline-separated user cameras ({@code id,latE6,lonE6,type,bearing,createdDay}). */
    static List<UserCamera> parseUsers(String raw) {
        List<UserCamera> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] lines = raw.split("\n");
        for (String line : lines) {
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            String[] parts = s.split(",");
            if (parts.length < 6) {
                continue;
            }
            try {
                long id = Long.parseLong(parts[0].trim());
                int latE6 = Integer.parseInt(parts[1].trim());
                int lonE6 = Integer.parseInt(parts[2].trim());
                int type = Integer.parseInt(parts[3].trim());
                int bearing = Integer.parseInt(parts[4].trim());
                int day = Integer.parseInt(parts[5].trim());
                if (id >= 0) {
                    continue;
                }
                if (bearing != CameraFile.BEARING_UNKNOWN && (bearing < 0 || bearing > 359)) {
                    bearing = CameraFile.BEARING_UNKNOWN;
                }
                if (type != CameraFile.TYPE_USER && type != CameraFile.TYPE_FIXED && type != CameraFile.TYPE_RED_LIGHT && type != CameraFile.TYPE_MOBILE) {
                    type = CameraFile.TYPE_USER;
                }
                out.add(new UserCamera(id, latE6, lonE6, type, bearing, day));
                if (out.size() >= Theme.CAM_USER_MAX) {
                    break;
                }
            } catch (NumberFormatException ignored) {
                // skip corrupt row
            }
        }
        return out;
    }

    /** Serializes user cameras as newline-separated rows. */
    static String formatUsers(List<UserCamera> list) {
        if (list == null || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(list.size(), Theme.CAM_USER_MAX);
        for (int i = 0; i < n; i++) {
            UserCamera u = list.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(u.id).append(',').append(u.latE6).append(',').append(u.lonE6).append(',')
                    .append(u.type).append(',').append(u.bearing).append(',').append(u.createdDay);
        }
        return sb.toString();
    }

    /** Next negative user camera ID, strictly lower than every existing user camera ID. */
    static long nextUserId(List<UserCamera> existing) {
        long min = 0;
        if (existing != null) {
            for (UserCamera u : existing) {
                if (u.id < min) {
                    min = u.id;
                }
            }
        }
        return min - 1;
    }

    /**
     * Builds and appends a new user camera at the current GPS position (S126e).
     * Stores the heading when speed is at least {@link DriveController#MIN_HEADING_KMH}; otherwise
     * stores {@link CameraFile#BEARING_UNKNOWN}. Returns {@code null} when the cap of
     * {@link Theme#CAM_USER_MAX} (500) is reached or the position is invalid.
     */
    static UserCamera markHere(List<UserCamera> list, double lat, double lon, double bearingDeg, double speedKmh, int yyyymmdd) {
        if (list == null || list.size() >= Theme.CAM_USER_MAX || Double.isNaN(lat) || Double.isNaN(lon)) {
            return null;
        }
        int latE6 = (int) Math.round(lat * MICRO);
        int lonE6 = (int) Math.round(lon * MICRO);
        int bear = CameraFile.BEARING_UNKNOWN;
        if (!Double.isNaN(bearingDeg) && !Double.isNaN(speedKmh) && speedKmh >= DriveController.MIN_HEADING_KMH) {
            int rounded = ((int) Math.round(bearingDeg)) % 360;
            if (rounded < 0) {
                rounded += 360;
            }
            bear = rounded;
        }
        UserCamera created = new UserCamera(nextUserId(list), latE6, lonE6, CameraFile.TYPE_USER, bear, yyyymmdd);
        list.add(created);
        return created;
    }

    /** Removes a user camera by ID; returns true if removed. */
    static boolean removeUser(List<UserCamera> list, long id) {
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) {
                list.remove(i);
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a new user camera (when {@code id >= 0}) or updates an existing user camera in place (when {@code id < 0}).
     * Returns the saved camera, or {@code null} when the list is full or the existing ID was not found.
     */
    static UserCamera saveUser(List<UserCamera> list, long id, int latE6, int lonE6, int type, int bearing, int yyyymmdd) {
        if (list == null) {
            return null;
        }
        int cleanType = type == CameraFile.TYPE_FIXED || type == CameraFile.TYPE_RED_LIGHT
                || type == CameraFile.TYPE_MOBILE || type == CameraFile.TYPE_USER ? type : CameraFile.TYPE_USER;
        int cleanBearing = bearing == CameraFile.BEARING_UNKNOWN ? CameraFile.BEARING_UNKNOWN : ((bearing % 360) + 360) % 360;
        if (id < 0) {
            for (int i = 0; i < list.size(); i++) {
                UserCamera u = list.get(i);
                if (u.id == id) {
                    UserCamera updated = new UserCamera(u.id, latE6, lonE6, cleanType, cleanBearing, u.createdDay);
                    list.set(i, updated);
                    return updated;
                }
            }
            return null;
        }
        if (list.size() >= Theme.CAM_USER_MAX) {
            return null;
        }
        UserCamera created = new UserCamera(nextUserId(list), latE6, lonE6, cleanType, cleanBearing, yyyymmdd);
        list.add(created);
        return created;
    }

    /** Cycles a user camera's type: My camera -> Fixed -> Red-light -> Mobile -> My camera (S126e parked edit). */
    static boolean cycleUserType(List<UserCamera> list, long id) {
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            UserCamera u = list.get(i);
            if (u.id == id) {
                int nextType = u.type == CameraFile.TYPE_USER ? CameraFile.TYPE_FIXED
                        : u.type == CameraFile.TYPE_FIXED ? CameraFile.TYPE_RED_LIGHT
                        : u.type == CameraFile.TYPE_RED_LIGHT ? CameraFile.TYPE_MOBILE
                        : CameraFile.TYPE_USER;
                list.set(i, new UserCamera(u.id, u.latE6, u.lonE6, nextType, u.bearing, u.createdDay));
                return true;
            }
        }
        return false;
    }

    /** Toggles a user camera's direction between Both ways and 0/reverse (flips 180 deg, or clears heading to Both ways; S126e). */
    static boolean cycleUserDirection(List<UserCamera> list, long id) {
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            UserCamera u = list.get(i);
            if (u.id == id) {
                int nextBearing = u.bearing == CameraFile.BEARING_UNKNOWN ? 0
                        : (u.bearing < 180 ? u.bearing + 180 : CameraFile.BEARING_UNKNOWN);
                list.set(i, new UserCamera(u.id, u.latE6, u.lonE6, u.type, nextBearing, u.createdDay));
                return true;
            }
        }
        return false;
    }

    /** Short display name for a user camera's type. */
    static String typeName(int type) {
        if (type == CameraFile.TYPE_RED_LIGHT) {
            return "Red-light";
        }
        if (type == CameraFile.TYPE_MOBILE) {
            return "Mobile";
        }
        if (type == CameraFile.TYPE_FIXED) {
            return "Fixed";
        }
        return "My camera";
    }
}
