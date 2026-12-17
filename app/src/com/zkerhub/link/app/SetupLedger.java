package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What the guided setup keeps to put things back (DECISIONS S135a O8, S150 P4, P6): the stored values of its keys when it began,
 * which of those keys it has written, the value each held right after, and which steps were opened or skipped. "Undo all" puts
 * back only a key the setup wrote that still holds the value the setup left (a change made meanwhere else stays), and removes a
 * key that was not stored at the start (S150 E4). The whole ledger is one text kept in the preferences, so it survives the app
 * being closed. Pure Java.
 */
final class SetupLedger {
    private static final String LINE = "\n";
    private static final String TAB = "\t";
    private static final String NONE = "~";

    private final Map<String, Object> base = new TreeMap<>();
    private final Set<String> touched = new HashSet<>();
    private final Map<String, Object> last = new HashMap<>();
    private int opened;
    private int skipped;

    private SetupLedger() {
    }

    /** A ledger that starts now: the values of the setup's keys as they are. */
    static SetupLedger begin(Map<String, ?> now) {
        SetupLedger l = new SetupLedger();
        for (String key : WizardModel.KEYS) {
            l.base.put(key, now.get(key));
        }
        return l;
    }

    /** The values the setup began with, as the stored map would hold them (a key that was not stored is absent). */
    Map<String, Object> baseMap() {
        Map<String, Object> m = new HashMap<>();
        for (Map.Entry<String, Object> e : base.entrySet()) {
            if (e.getValue() != null) {
                m.put(e.getKey(), e.getValue());
            }
        }
        return m;
    }

    private static boolean known(String key) {
        for (String k : WizardModel.KEYS) {
            if (k.equals(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A setup control stored {@code value} under {@code key} (recorded where it is stored, S150a). A key the setup does not own is
     * ignored. Nothing else ever enters the ledger: a change made in the Quick panel, on the rail, on another page or while the
     * screen was away is never the setup's, so Undo all never touches it.
     */
    void record(String key, Object value) {
        if (known(key)) {
            touched.add(key);
            last.put(key, value);
        }
    }

    /** A step that changed is not Skipped any more (its tag is Changed, and Kept again if the change is put back). */
    void changed(int step, boolean changed) {
        if (changed) {
            unskip(step);
        }
    }

    /** Called on every refresh of the open step: a step that now differs from the start by value is no longer Skipped. */
    void settle(int step, Map<String, ?> now) {
        if (step >= WizardModel.WHEN) {
            changed(step, WizardModel.changed(step, baseMap(), now));
        }
    }

    boolean hasWritten() {
        return !touched.isEmpty();
    }

    /**
     * The writes that put the setup's keys back (null removes a key), and the ledger forgets them. Only a key the setup wrote and that
     * still holds the setup's value, and that is not already as it began.
     */
    Map<String, Object> undoAll(Map<String, ?> now) {
        Map<String, Object> writes = new HashMap<>();
        Set<String> restored = new HashSet<>();
        for (String key : touched) {
            Object has = now.get(key);
            boolean mine = last.containsKey(key) ? same(has, last.get(key)) : false;
            if (mine && !same(has, base.get(key))) {
                writes.put(key, base.get(key));
                restored.add(key);
            }
        }
        touched.removeAll(restored);
        last.keySet().removeAll(restored);
        return writes;
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    /* ------------------------------------------------------------------ opened and skipped steps */

    void open(int step) {
        opened |= 1 << step;
    }

    void skip(int step) {
        skipped |= 1 << step;
    }

    /** A step that changed is not Skipped any more. */
    void unskip(int step) {
        skipped &= ~(1 << step);
    }

    boolean opened(int step) {
        return (opened & (1 << step)) != 0;
    }

    boolean skipped(int step) {
        return (skipped & (1 << step)) != 0;
    }

    /* ------------------------------------------------------------------ the text kept in the preferences */

    private static String enc(Object v) {
        if (v == null) {
            return NONE;
        }
        String text = v.toString().replace("\\", "\\\\").replace(TAB, "\\t").replace(LINE, "\\n");
        char kind = v instanceof Boolean ? 'b' : v instanceof Integer ? 'i' : v instanceof Long ? 'l' : 's';
        return kind + text;
    }

    private static Object dec(String t) {
        if (t.isEmpty() || NONE.equals(t)) {
            return null;
        }
        String body = t.substring(1).replace("\\t", TAB).replace("\\n", LINE).replace("\\\\", "\\");
        try {
            switch (t.charAt(0)) {
                case 'b':
                    return Boolean.valueOf(body);
                case 'i':
                    return Integer.valueOf(body);
                case 'l':
                    return Long.valueOf(body);
                default:
                    return body;
            }
        } catch (NumberFormatException e) {
            return null;
        }
    }

    String encode() {
        StringBuilder b = new StringBuilder("m" + TAB + opened + TAB + skipped);
        for (Map.Entry<String, Object> e : base.entrySet()) {
            String key = e.getKey();
            b.append(LINE).append(key).append(TAB).append(enc(e.getValue())).append(TAB)
                    .append(touched.contains(key) ? enc(last.get(key)) : "").append(TAB).append(touched.contains(key) ? "1" : "0");
        }
        return b.toString();
    }

    /** The ledger in the text, or null when there is none or it is damaged (the setup then begins a new one). */
    static SetupLedger decode(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        String[] lines = text.split(LINE, -1);
        String[] head = lines[0].split(TAB, -1);
        if (head.length != 3 || !"m".equals(head[0])) {
            return null;
        }
        SetupLedger l = new SetupLedger();
        try {
            l.opened = Integer.parseInt(head[1]);
            l.skipped = Integer.parseInt(head[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].split(TAB, -1);
            if (f.length != 4 || !known(f[0])) {
                return null;
            }
            seen.add(f[0]);
            l.base.put(f[0], dec(f[1]));
            if ("1".equals(f[3])) {
                l.touched.add(f[0]);
                l.last.put(f[0], dec(f[2]));
            }
        }
        return seen.size() == WizardModel.KEYS.length ? l : null;
    }
}
