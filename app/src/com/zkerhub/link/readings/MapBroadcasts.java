package com.zkerhub.link.readings;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Listens for the car's map app broadcasts during the drive step only. One receiver, registered in code (never in the
 * manifest) for the actions in {@link #ACTIONS}, and unregistered when the step ends. It only writes what the intent
 * carries into the capture; it sends nothing and starts nothing. Extras that could identify a place or a person are
 * dropped by key, and only plain numbers, booleans and short text are kept.
 *
 * <p>The filtering and counting ({@link Tap}) is pure Java and unit tested; the receiver is a thin Android wrapper.</p>
 */
final class MapBroadcasts {
    /**
     * The broadcast actions listened for, and the only place they are named. Amap auto's standard broadcast is
     * community-known and unverified on this car.
     */
    static final List<String> ACTIONS = Collections.unmodifiableList(Arrays.asList("AUTONAVI_STANDARD_BROADCAST_SEND"));

    /** Keys never kept: places, routes and people. Matched anywhere in the key, ignoring case. */
    static final Pattern PRIVATE_KEY = Pattern.compile(
            "(?i)(lat|lon|lng|location|address|road_?name|poi|name|phone|dest|city|coord|street|plate|vin|account|"
                    + "user|email|token|adcode|^x$|^y$|_x$|_y$)");

    static final int MAX_VALUE_CHARS = 200;
    static final int MAX_EXTRAS = 24;
    static final int MAX_LINE_CHARS = 300;

    /** Where lines go: the drive step's session. */
    interface Sink {
        void line(String endpoint, String before, String value);

        void repeat();
    }

    /** Filters one broadcast into one line. Pure; safe to call from any thread. */
    static final class Tap {
        private final Sink sink;
        private final Map<String, String> last = new HashMap<>();
        private boolean active = true;

        Tap(Sink sink) {
            this.sink = sink;
        }

        /** Ends the tap: later broadcasts write nothing. */
        void close() {
            synchronized (this) {
                active = false;
            }
        }

        /** One broadcast. Extras are already plain objects; anything unexpected is dropped, never thrown. */
        void accept(String action, Map<String, Object> extras) {
            try {
                if (action == null || !ACTIONS.contains(action)) {
                    return;
                }
                String endpoint = "broadcast:" + action;
                String value = format(extras);
                boolean repeat;
                synchronized (this) {
                    if (!active) {
                        return;
                    }
                    repeat = value.equals(last.get(endpoint));
                    last.put(endpoint, value);
                }
                // The sink takes the session's lock: never while holding this tap's. A broadcast is an event, not a
                // change, so its line has no "before".
                if (repeat) {
                    sink.repeat();
                } else {
                    sink.line(endpoint, null, value);
                }
            } catch (Throwable ignored) {
                // a broadcast must never crash the app
            }
        }
    }

    /** {@code key=value; key=value} in key order: primitives and short text only, private keys left out. */
    static String format(Map<String, Object> extras) {
        StringBuilder sb = new StringBuilder();
        if (extras != null) {
            int kept = 0;
            for (Map.Entry<String, Object> e : new TreeMap<>(extras).entrySet()) {
                String key = e.getKey();
                Object v = e.getValue();
                if (key == null || PRIVATE_KEY.matcher(key).find() || !plain(v)) {
                    continue;
                }
                String text = String.valueOf(v);
                if (v instanceof String && (text.trim().startsWith("{") || text.trim().startsWith("["))) {
                    continue;   // embedded JSON can carry anything
                }
                if (kept++ >= MAX_EXTRAS) {
                    break;
                }
                if (text.length() > MAX_VALUE_CHARS) {
                    text = text.substring(0, MAX_VALUE_CHARS) + "…";
                }
                sb.append(sb.length() == 0 ? "" : "; ").append(key).append('=').append(text);
            }
        }
        String line = sb.toString();
        return line.length() > MAX_LINE_CHARS ? line.substring(0, MAX_LINE_CHARS) + "…" : line;
    }

    private static boolean plain(Object v) {
        return v instanceof String || v instanceof Number || v instanceof Boolean || v instanceof Character;
    }

    /* ------------------------------------------------------------------ Android side */

    private final Tap tap;
    private final Runnable unregister;
    private final AtomicBoolean stopped = new AtomicBoolean();

    /** For tests and {@link #start}: {@code unregister} runs exactly once, whatever it does. */
    MapBroadcasts(Tap tap, Runnable unregister) {
        this.tap = tap;
        this.unregister = unregister;
    }

    /** Registers the receiver. Throws if the system refuses; nothing is left registered then. */
    static MapBroadcasts start(final Context context, Sink sink) {
        final Tap tap = new Tap(sink);
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                try {
                    tap.accept(intent.getAction(), plainExtras(intent));
                } catch (Throwable ignored) {
                    // an unreadable extra (unknown Parcelable) drops the broadcast
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        for (String action : ACTIONS) {
            filter.addAction(action);
        }
        // The sender is another app: the receiver must be exported on Android 13+
        int flags = Build.VERSION.SDK_INT >= 33 ? Context.RECEIVER_EXPORTED : 0;
        context.registerReceiver(receiver, filter, flags);
        return new MapBroadcasts(tap, new Runnable() {
            @Override
            public void run() {
                context.unregisterReceiver(receiver);
            }
        });
    }

    /** Ends the tap and unregisters, once, whichever thread and however often it is called. Never throws. */
    void stop() {
        if (!stopped.compareAndSet(false, true)) {
            return;
        }
        tap.close();
        try {
            unregister.run();
        } catch (Throwable ignored) {
            // already unregistered, or the context is gone
        }
    }

    @SuppressWarnings("deprecation")
    private static Map<String, Object> plainExtras(Intent intent) {
        Map<String, Object> out = new HashMap<>();
        Bundle b = intent.getExtras();
        if (b == null) {
            return out;
        }
        for (String key : b.keySet()) {
            try {
                out.put(key, b.get(key));
            } catch (Throwable ignored) {
                // this extra can't be read here: left out
            }
        }
        return out;
    }
}
