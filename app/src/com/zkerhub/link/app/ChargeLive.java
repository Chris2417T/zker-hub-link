package com.zkerhub.link.app;

import java.io.File;

/**
 * In-memory live charging state shared by {@link ChargeService} and {@link ChargeTracker} with the app's screens (charge-tracker F1, replacing
 * C19's periodic writes to storage). The app runs in one process, so the status record and a snapshot of the open session's trace stay in memory
 * and are cleared on every end path. Pure Java with no forbidden service dependencies (C13, C14).
 */
final class ChargeLive {
    private static final class OpenTrace {
        final String dirPath;
        final ChargeLog.Trace trace;

        OpenTrace(String dirPath, ChargeLog.Trace trace) {
            this.dirPath = dirPath;
            this.trace = trace;
        }
    }

    private static volatile String record;
    private static volatile OpenTrace open;

    private ChargeLive() {
    }

    /** The service's latest encoded {@link ChargeRecord}, or null when the service is not running. */
    static String record() {
        return record;
    }

    static void setRecord(String encoded) {
        record = encoded;
    }

    /** The latest in-memory snapshot of the open trace for {@code dir}, or null when none is live in that folder. */
    static ChargeLog.Trace trace(File dir) {
        OpenTrace o = open;
        if (o == null || dir == null || !o.dirPath.equals(dir.getPath()) || o.trace == null || o.trace.damaged || o.trace.reason != null) {
            return null;
        }
        return o.trace;
    }

    /** Publishes a fresh snapshot of the open trace for {@code dir}. */
    static void setTrace(File dir, ChargeLog.Trace snapshot) {
        open = dir == null || snapshot == null ? null : new OpenTrace(dir.getPath(), snapshot);
    }

    /** Clears the open trace snapshot when it belongs to {@code dir} (or unconditionally when {@code dir} is null). */
    static void clearTrace(File dir) {
        OpenTrace o = open;
        if (o != null && (dir == null || o.dirPath.equals(dir.getPath()))) {
            open = null;
        }
    }

    /** Clears both the status record and the open trace snapshot. */
    static void clear() {
        record = null;
        open = null;
    }
}
