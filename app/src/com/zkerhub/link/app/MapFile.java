package com.zkerhub.link.app;

import android.content.Context;
import java.io.IOException;
import java.io.InputStream;

/** Reads the offline map file (limits.bin, in the app's raw resources) for the drive and for the corrections screen. */
final class MapFile {
    private MapFile() {
    }

    /** The parsed map, or null when the resource is missing or damaged. */
    static OsmLimits load(Context context) {
        int id = context.getResources().getIdentifier("limits", "raw", context.getPackageName());
        if (id == 0) {
            return null;
        }
        InputStream in = null;
        OsmLimits map = null;
        try {
            in = context.getResources().openRawResource(id);
            map = OsmLimits.load(in);
        } catch (IOException | RuntimeException e) {
            map = null;
        }
        if (in != null) {
            try {
                in.close();
            } catch (IOException e) {
                // nothing left to do
            }
        }
        return map;
    }

    /** The country background (mapbg.bin) placed in the metres of {@code geometry}, or null when it is missing or damaged: the map is then drawn without one. */
    static MapBackground loadBackground(Context context, MapGeometry geometry) {
        int id = context.getResources().getIdentifier("mapbg", "raw", context.getPackageName());
        if (id == 0) {
            return null;
        }
        InputStream in = null;
        MapBackground background = null;
        try {
            in = context.getResources().openRawResource(id);
            background = MapBackground.load(in, geometry);
        } catch (IOException | RuntimeException e) {
            background = null;
        }
        if (in != null) {
            try {
                in.close();
            } catch (IOException e) {
                // nothing left to do
            }
        }
        return background;
    }
}
