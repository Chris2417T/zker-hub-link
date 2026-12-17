package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Pure-Java compact filter for {@link Capture.Profile#COMPACT}: keeps every live reading, every change/push in
 * {@code probe:rawBatch}, every {@code zeekr:}/{@code dim:}/{@code car:}/{@code display:}/{@code settings:}/{@code push:}
 * key, and the compact discovery blocks of {@code catalogue.detail}, while dropping static bulk tables and never-changed
 * "not available" sentinel snapshots ({@code i:255}, {@code f:1.4E-45/0x00000001}, etc.). Output remains 100% valid
 * {@code car-probe-v1} JSON Lines with densely remapped {@code probe:rawKeys} indices.
 */
final class CompactCapture {
    private static final Set<String> DEAD_SNAP = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "i:255",
            "i:-65535",
            "e:FunctionStatus.notavailable",
            "e:FunctionStatus.error",
            "e:FunctionStatus.active",
            "a[I]0:[]"
    )));

    private static final String[] SKIP_KEY_PREFIXES = {
            "ecarx:functionSupported:",
            "ecarx:supportedValue:",
            "ecarx:zoneSupported:",
            "ecarx:zones:",
            "ecarx:sensorSupported:"
    };

    private static final String[] ALWAYS_KEEP_PREFIXES = {
            "zeekr:", "dim:", "car:", "display:", "settings:", "push:"
    };

    private static final String[] COMPACT_CATALOGUE_DETAIL_KEYS = {
            "dimAndCar", "bootJars", "systemHmiClasses", "ipcpClasses"
    };

    private static final int CHUNK_SIZE = 200;

    private CompactCapture() {
    }

    /** Keeps only compact discovery keys from {@code catalogue.detail}; returns null for other sections. */
    static Json.Obj compactDetail(String sectionName, Json.Obj fullDetail) {
        if (fullDetail == null || !"catalogue".equals(sectionName)) {
            return null;
        }
        Json.Obj out = Json.obj();
        for (String k : COMPACT_CATALOGUE_DETAIL_KEYS) {
            Object v = fullDetail.get(k);
            if (v != null) {
                out.put(k, v);
            }
        }
        return out.size() > 0 ? out : null;
    }

    /** Filters and densely remaps {@code RawCapture} events; non-raw events pass through untouched. */
    static List<Json.Obj> compactEvents(List<Json.Obj> events) {
        List<String> keys = new ArrayList<>();
        boolean hasRawKeys = false;
        for (Json.Obj ev : events) {
            if (!isRead(ev, RawCapture.KEYS)) {
                continue;
            }
            String after = afterText(ev);
            if (after == null) {
                continue;
            }
            Object parsed = parseJson(after);
            if (!(parsed instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) parsed;
            Object fromObj = m.get("from");
            Object listObj = m.get("keys");
            if (!(fromObj instanceof Number) || !(listObj instanceof List)) {
                continue;
            }
            int from = ((Number) fromObj).intValue();
            if (from < 0) {
                continue;
            }
            while (keys.size() < from) {
                keys.add(null);
            }
            @SuppressWarnings("unchecked")
            List<Object> ks = (List<Object>) listObj;
            for (Object ko : ks) {
                keys.add(ko instanceof String ? (String) ko : null);
            }
            hasRawKeys = true;
        }
        if (!hasRawKeys) {
            return events;
        }

        // 1. Collect every key index referenced in probe:rawBatch (all live changes & pushed callbacks).
        Set<Integer> used = new TreeSet<>();
        for (Json.Obj ev : events) {
            if (!isRead(ev, RawCapture.BATCH)) {
                continue;
            }
            String after = afterText(ev);
            Object parsed = after == null ? null : parseJson(after);
            if (!(parsed instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Object rObj = ((Map<String, Object>) parsed).get("r");
            if (!(rObj instanceof List)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<Object> recs = (List<Object>) rObj;
            for (Object ro : recs) {
                if (ro instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Object> r = (List<Object>) ro;
                    if (r.size() >= 2 && r.get(1) instanceof Number) {
                        used.add(((Number) r.get(1)).intValue());
                    }
                }
            }
        }

        // 2. Keep non-dead snapshots and always-keep namespaces (zeekr, dim, car, display, settings, push).
        Map<Integer, String> keptSnaps = new TreeMap<>();
        for (Json.Obj ev : events) {
            if (!isRead(ev, RawCapture.SNAP)) {
                continue;
            }
            String after = afterText(ev);
            Object parsed = after == null ? null : parseJson(after);
            if (!(parsed instanceof List)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<Object> rows = (List<Object>) parsed;
            for (Object rowObj : rows) {
                if (!(rowObj instanceof List)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                List<Object> row = (List<Object>) rowObj;
                if (row.size() < 2 || !(row.get(0) instanceof Number) || !(row.get(1) instanceof String)) {
                    continue;
                }
                int idx = ((Number) row.get(0)).intValue();
                String val = (String) row.get(1);
                String key = (idx >= 0 && idx < keys.size()) ? keys.get(idx) : null;
                if (used.contains(idx) || alwaysKeepKey(key) || !isDeadSnapshot(key, val)) {
                    used.add(idx);
                    keptSnaps.put(idx, val);
                }
            }
        }

        // 3. Build dense oldIndex -> newIndex mapping.
        Map<Integer, Integer> remap = new HashMap<>();
        List<String> newKeys = new ArrayList<>();
        for (Integer idx : used) {
            if (idx >= 0 && idx < keys.size() && keys.get(idx) != null) {
                remap.put(idx, newKeys.size());
                newKeys.add(keys.get(idx));
            }
        }

        // 4. Emit filtered & remapped event list.
        List<Json.Obj> out = new ArrayList<>();
        boolean keysEmitted = false;
        boolean snapsEmitted = false;
        for (Json.Obj ev : events) {
            if (isRead(ev, RawCapture.DISCOVERY)) {
                continue;
            }
            if (isRead(ev, RawCapture.KEYS)) {
                if (!keysEmitted) {
                    keysEmitted = true;
                    for (int from = 0; from < newKeys.size(); from += CHUNK_SIZE) {
                        int to = Math.min(newKeys.size(), from + CHUNK_SIZE);
                        Json.Arr chunk = Json.arr();
                        for (int i = from; i < to; i++) {
                            chunk.add(newKeys.get(i));
                        }
                        out.add(cloneWithAfter(ev, Json.obj().put("from", from).put("keys", chunk).toString()));
                    }
                }
                continue;
            }
            if (isRead(ev, RawCapture.SNAP)) {
                if (!snapsEmitted) {
                    snapsEmitted = true;
                    List<Json.Arr> rows = new ArrayList<>();
                    for (Map.Entry<Integer, String> e : keptSnaps.entrySet()) {
                        Integer mapped = remap.get(e.getKey());
                        if (mapped != null) {
                            rows.add(Json.arrOf(mapped, e.getValue()));
                        }
                    }
                    for (int from = 0; from < rows.size(); from += CHUNK_SIZE) {
                        int to = Math.min(rows.size(), from + CHUNK_SIZE);
                        Json.Arr chunk = Json.arr();
                        for (int i = from; i < to; i++) {
                            chunk.add(rows.get(i));
                        }
                        out.add(cloneWithAfter(ev, chunk.toString()));
                    }
                }
                continue;
            }
            if (isRead(ev, RawCapture.BATCH)) {
                String after = afterText(ev);
                Object parsed = after == null ? null : parseJson(after);
                if (parsed instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) parsed;
                    Object rObj = m.get("r");
                    if (rObj instanceof List) {
                        Json.Obj rebuilt = Json.obj();
                        if (m.containsKey("at")) {
                            rebuilt.put("at", m.get("at"));
                        }
                        if (m.containsKey("kmh")) {
                            rebuilt.put("kmh", m.get("kmh"));
                        }
                        Json.Arr newRecs = Json.arr();
                        @SuppressWarnings("unchecked")
                        List<Object> recs = (List<Object>) rObj;
                        for (Object ro : recs) {
                            if (ro instanceof List) {
                                @SuppressWarnings("unchecked")
                                List<Object> r = (List<Object>) ro;
                                if (r.size() >= 2 && r.get(1) instanceof Number) {
                                    Integer mapped = remap.get(((Number) r.get(1)).intValue());
                                    if (mapped != null) {
                                        Json.Arr nr = Json.arr();
                                        nr.add(r.get(0));
                                        nr.add(mapped);
                                        for (int i = 2; i < r.size(); i++) {
                                            nr.add(r.get(i));
                                        }
                                        newRecs.add(nr);
                                    }
                                }
                            }
                        }
                        rebuilt.put("r", newRecs);
                        out.add(cloneWithAfter(ev, rebuilt.toString()));
                        continue;
                    }
                }
            }
            out.add(ev);
        }
        return out;
    }

    private static boolean alwaysKeepKey(String key) {
        if (key == null) {
            return false;
        }
        for (String p : ALWAYS_KEEP_PREFIXES) {
            if (key.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDeadSnapshot(String key, String val) {
        if (val == null || val.startsWith("!") || val.startsWith("f:1.4E-45/") || DEAD_SNAP.contains(val)) {
            return true;
        }
        if (key != null) {
            for (String p : SKIP_KEY_PREFIXES) {
                if (key.startsWith(p)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isRead(Json.Obj ev, String endpoint) {
        return "read".equals(ev.get("type")) && endpoint.equals(ev.get("endpoint"));
    }

    private static String afterText(Json.Obj ev) {
        Object ch = ev.get("changes");
        if (!(ch instanceof Json.Arr) || ((Json.Arr) ch).size() == 0) {
            return null;
        }
        Object first = ((Json.Arr) ch).list.get(0);
        if (!(first instanceof Json.Obj)) {
            return null;
        }
        Object after = ((Json.Obj) first).get("after");
        return after instanceof String ? (String) after : null;
    }

    private static Json.Obj cloneWithAfter(Json.Obj ev, String newAfter) {
        return Json.obj()
                .put("type", ev.get("type"))
                .put("at", ev.get("at"))
                .put("endpoint", ev.get("endpoint"))
                .put("stepId", ev.get("stepId"))
                .put("sinceMarkerMs", ev.get("sinceMarkerMs"))
                .put("changes", Json.arrOf(Json.obj().put("path", "value").put("before", null).put("after", newAfter)));
    }

    /* ------------------------------------------------------------------ minimal pure-Java JSON parser */

    static Object parseJson(String text) {
        try {
            Parser p = new Parser(text);
            return p.value();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) {
            this.s = s;
        }

        private void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                    i++;
                } else {
                    break;
                }
            }
        }

        Object value() {
            ws();
            if (i >= s.length()) {
                throw new IllegalArgumentException("eof");
            }
            char c = s.charAt(i);
            if (c == '{') {
                return obj();
            }
            if (c == '[') {
                return arr();
            }
            if (c == '"') {
                return str();
            }
            if (c == 't' && s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (c == 'f' && s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            if (c == 'n' && s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            return num();
        }

        private Map<String, Object> obj() {
            i++; // '{'
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            ws();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                ws();
                String k = str();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') {
                    throw new IllegalArgumentException("expected :");
                }
                i++;
                m.put(k, value());
                ws();
                if (i >= s.length()) {
                    throw new IllegalArgumentException("unclosed {");
                }
                char c = s.charAt(i++);
                if (c == '}') {
                    return m;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected , or }");
                }
            }
        }

        private List<Object> arr() {
            i++; // '['
            List<Object> a = new ArrayList<>();
            ws();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return a;
            }
            while (true) {
                a.add(value());
                ws();
                if (i >= s.length()) {
                    throw new IllegalArgumentException("unclosed [");
                }
                char c = s.charAt(i++);
                if (c == ']') {
                    return a;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected , or ]");
                }
            }
        }

        private String str() {
            if (i >= s.length() || s.charAt(i) != '"') {
                throw new IllegalArgumentException("expected \"");
            }
            i++;
            StringBuilder sb = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (i >= s.length()) {
                        throw new IllegalArgumentException("bad escape");
                    }
                    char e = s.charAt(i++);
                    if (e == '"' || e == '\\' || e == '/') {
                        sb.append(e);
                    } else if (e == 'b') {
                        sb.append('\b');
                    } else if (e == 'f') {
                        sb.append('\f');
                    } else if (e == 'n') {
                        sb.append('\n');
                    } else if (e == 'r') {
                        sb.append('\r');
                    } else if (e == 't') {
                        sb.append('\t');
                    } else if (e == 'u' && i + 4 <= s.length()) {
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    } else {
                        throw new IllegalArgumentException("bad escape");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("unclosed string");
        }

        private Number num() {
            int start = i;
            boolean fp = false;
            if (i < s.length() && s.charAt(i) == '-') {
                i++;
            }
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') {
                    i++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    fp = true;
                    i++;
                } else {
                    break;
                }
            }
            String sub = s.substring(start, i);
            return fp ? (Number) Double.valueOf(Double.parseDouble(sub)) : (Number) Long.valueOf(Long.parseLong(sub));
        }
    }
}
