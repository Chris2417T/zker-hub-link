package com.zkerhub.link.readings;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Settings;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The Navigation sweep's read of the three Settings tables (Global, System, Secure) by cursor: names and values, nothing
 * else. Reads only, and no permission: the one query below is the only call on the content resolver, and the tables are the
 * three public ones. A table the car refuses is noted and skipped. Names that look private are never read into the map.
 */
final class NavSettings {
    /** Rows kept per table. */
    static final int MAX_ROWS = 4000;
    /** Settings names that can hold an identifier or a credential, on top of the probe's own private-name filter. */
    static final Pattern PRIVATE_SETTING = Pattern.compile("(?i)(android_id|ssid|bluetooth|wifi|token|pass|pwd|secret|key|account|email|user|phone|device_name|ip_address)");

    private NavSettings() {
    }

    /** True for a Settings name that is never read into the sweep. */
    static boolean skip(String name) {
        return name == null || Probes.PRIVATE_NAME.matcher(name).find() || PRIVATE_SETTING.matcher(name).find();
    }

    /** {@code settings:global:<name>}, {@code settings:system:<name>}, {@code settings:secure:<name>} to value. */
    static Map<String, String> read(Context context, List<String> notes) {
        TreeMap<String, String> out = new TreeMap<>();
        table(context, "global", Settings.Global.CONTENT_URI, out, notes);
        table(context, "system", Settings.System.CONTENT_URI, out, notes);
        table(context, "secure", Settings.Secure.CONTENT_URI, out, notes);
        return out;
    }

    private static void table(Context context, String label, Uri uri, TreeMap<String, String> out, List<String> notes) {
        Cursor c = null;
        int rows = 0;
        try {
            c = context.getContentResolver().query(uri, new String[] {"name", "value"}, null, null, null);
            if (c == null) {
                notes.add(label + ": no cursor");
                return;
            }
            while (c.moveToNext() && rows < MAX_ROWS) {
                String name = c.getString(0);
                if (skip(name)) {
                    continue;
                }
                out.put("settings:" + label + ":" + name, String.valueOf(c.getString(1)));
                rows++;
            }
        } catch (Throwable t) {
            notes.add(label + ": " + EcarxReader.describe(t));
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                    // nothing left to release
                }
            }
        }
        notes.add(label + ": " + rows);
    }
}
