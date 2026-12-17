package com.zkerhub.link.app;

import android.content.Context;

/**
 * The status record ChargeService writes to its store on every tick and state change (charge-tracker C19, C20): the rules' state, when that state began
 * (wall time, for show), the notification's words, and when it was written on the clock that only goes forward together with the boot it was written in.
 * About and the home card read it. A record is stale, and reads as none (the tracker shows Off), when it is from another boot, from the future of this
 * boot's clock, or older than {@link Theme#CHARGE_STALE_MS}: no change of the wall clock can make a dead service look alive. Pure Java apart from {@link #boot}.
 */
final class ChargeRecord {
    private static final String SEP = "\t";
    private static final String BOOT_COUNT = "boot_count";
    final String state;
    final long since;
    final long elapsed;
    final long boot;
    final String title;
    final String text;

    ChargeRecord(String state, long since, long elapsed, long boot, String title, String text) {
        this.state = state;
        this.since = since;
        this.elapsed = elapsed;
        this.boot = boot;
        this.title = title;
        this.text = text;
    }

    String encode() {
        return state + SEP + since + SEP + elapsed + SEP + boot + SEP + title + SEP + text;
    }

    /** The boot count of the device, which changes with every start; 0 when the system does not say. */
    static long boot(Context context) {
        return android.provider.Settings.Global.getInt(context.getContentResolver(), BOOT_COUNT, 0);
    }

    /** The record in the text, or null for none or a damaged one. */
    static ChargeRecord decode(String stored) {
        if (stored == null) {
            return null;
        }
        String[] f = stored.split(SEP, -1);
        try {
            return f.length == Theme.CHARGE_RECORD_FIELDS ? new ChargeRecord(f[0], Long.parseLong(f[1]), Long.parseLong(f[2]), Long.parseLong(f[3]), f[4], f[5]) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The title and text to show, or null when there is no record or it is stale: another boot, written after now on this clock, or older than the tick allows. */
    static String[] live(String stored, long elapsedNow, long bootNow) {
        ChargeRecord r = decode(stored);
        boolean fresh = r != null && r.boot == bootNow && elapsedNow >= r.elapsed && elapsedNow - r.elapsed <= Theme.CHARGE_STALE_MS;
        return fresh ? new String[] {r.title, r.text} : null;
    }
}
