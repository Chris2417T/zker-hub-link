package com.zkerhub.link.app;

import android.content.Context;
import android.os.SystemClock;
import java.io.File;

/**
 * What the screens read to show the charging tracker (charge-tracker E4, C2, C4): the status record the service writes to its store (C19, read
 * without naming the service, C13), and the newest stored summary, read again only when the index file changed.
 * It starts, stops and cancels nothing.
 */
final class ChargeStatus {
    private static final String INDEX = "index";

    private final Context context;
    private final File dir;
    private long indexStamp;
    private boolean indexRead;
    private ChargeLog.Summary last;
    private final ChargeLog log;
    private final ChargeLog.TraceCache cache;

    ChargeStatus(Context context) {
        this.context = context;
        this.dir = new File(context.getFilesDir(), "charge");
        ChargeStore.Prefs prefs = new ChargeStore.Prefs(context);
        prefs.clearLegacyRecord();
        this.log = new ChargeLog(dir, prefs);
        if (AppBuild.DEBUG) {
            DebugChargeSamples.seedIfNeeded(dir, log);
        }
        this.cache = new ChargeLog.TraceCache(log);
    }

    /** The one trace cache of the screens: the live page and the home card read through it, so a file is parsed again only when its size or time changed. */
    ChargeLog.TraceCache cache() {
        return cache;
    }

    File dir() {
        return dir;
    }

    /** The title and text of the service's in-memory status record (F1), or null when none or stale (the service is gone). */
    String[] note() {
        return ChargeRecord.live(ChargeLive.record(), SystemClock.elapsedRealtime(), ChargeRecord.boot(context));
    }

    /** The figures typed for sessions that have no summary yet. */
    ChargeSessions.Pending pending() {
        return new ChargeSessions.Pending(context.getSharedPreferences(ChargeStore.Prefs.FILE, Context.MODE_PRIVATE));
    }

    /** The newest stored summary with its pending typed figures, or null. */
    ChargeLog.Summary last() {
        long stamp = new File(dir, INDEX).lastModified();
        if (!indexRead || stamp != indexStamp) {
            indexRead = true;
            indexStamp = stamp;
            java.util.List<ChargeLog.Summary> all = log.summaries();
            last = all.isEmpty() ? null : all.get(all.size() - 1);
        }
        return last == null ? null : ChargeSessions.withPending(last, pending());
    }

    /** The trace of the newest stored summary (the plain file, else the archive's), cached by file name, size and time, or null when none is kept. */
    ChargeLog.Trace lastTrace(ChargeLog.Summary summary) {
        return summary == null ? null : cache.of(summary.start);
    }
}
