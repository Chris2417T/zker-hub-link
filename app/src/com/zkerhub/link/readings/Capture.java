package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.List;

/**
 * One probe run as Reading Lab-style JSON Lines (protocol/car-probe-capture.md). Pure Java.
 *
 * <p>Line types: {@code session}, {@code probe} (one per section), {@code marker} (guided step), {@code read}
 * (vehicle-signal change), {@code end}. Each probe section has a short summary and an optional full detail block;
 * the "summary" profile leaves the detail out so the QR transfer stays small.</p>
 */
public final class Capture {
    public static final int FORMAT_VERSION = 1;
    public static final String PROTOCOL = "car-probe-v1";

    public enum Profile { SUMMARY, COMPACT, FULL }

    private static final class Section {
        final long at;
        final String name;
        final long elapsedMs;
        final String status;
        final Json.Obj summary;
        final Json.Obj full;

        Section(long at, String name, long elapsedMs, String status, Json.Obj summary, Json.Obj full) {
            this.at = at;
            this.name = name;
            this.elapsedMs = elapsedMs;
            this.status = status;
            this.summary = summary;
            this.full = full;
        }
    }

    private long startedAt;
    private final String appVersion;
    private final List<Section> sections = new ArrayList<>();
    /** Markers and reads, already serialised, in arrival order. */
    private final List<Json.Obj> events = new ArrayList<>();
    private int markers;
    private int reads;
    private int errors;

    public Capture(long startedAt, String appVersion) {
        this.startedAt = startedAt;
        this.appVersion = appVersion;
    }

    /** Empties the capture; it starts again at {@code now}. */
    public synchronized void clear(long now) {
        startedAt = now;
        sections.clear();
        events.clear();
        markers = 0;
        reads = 0;
        errors = 0;
    }

    /** The two-tap confirm of "Clear capture": a second tap within {@link #CONFIRM_MS} clears; never while a step runs. */
    public static final class ClearArm {
        public enum Result { REFUSED, ARMED, CLEARED }

        public static final long CONFIRM_MS = 5_000;
        private long armedAt = -1;

        public Result tap(long now, boolean stepRunning) {
            if (stepRunning) {
                armedAt = -1;
                return Result.REFUSED;
            }
            if (armed(now)) {
                armedAt = -1;
                return Result.CLEARED;
            }
            armedAt = now;
            return Result.ARMED;
        }

        public boolean armed(long now) {
            return armedAt >= 0 && now - armedAt <= CONFIRM_MS;
        }
    }

    /** Adds or replaces a section result (re-running a section replaces it). */
    public synchronized void section(long at, String name, long elapsedMs, String status, Json.Obj summary, Json.Obj full) {
        for (int i = 0; i < sections.size(); i++) {
            if (sections.get(i).name.equals(name)) {
                sections.remove(i);
                break;
            }
        }
        if (!"ok".equals(status)) {
            errors++;
        }
        sections.add(new Section(at, name, elapsedMs, status, summary, full));
    }

    public synchronized void marker(long at, String stepId, int stepIndex, String instruction, String question, String answer) {
        marker(at, stepId, stepIndex, instruction, question, answer, null, false);
    }

    /**
     * As above; {@code limitMs} (the step's time limit) goes on a start marker, and {@code late} marks an answer given
     * after the time limit had ended the step.
     */
    public synchronized void marker(long at, String stepId, int stepIndex, String instruction, String question, String answer,
            Long limitMs, boolean late) {
        markers++;
        Json.Obj o = Json.obj().put("type", "marker").put("at", at).put("stepId", stepId).put("stepIndex", stepIndex)
                .put("instruction", instruction).put("question", question).put("answer", answer);
        if (limitMs != null) {
            o.put("limitMs", limitMs);
        }
        if (late) {
            o.put("late", true);
        }
        events.add(o);
    }

    /** A vehicle signal changed (or its first value during a watch). */
    public synchronized void read(long at, String endpoint, String stepId, Long sinceMarkerMs, String before, String after) {
        reads++;
        events.add(Json.obj().put("type", "read").put("at", at).put("endpoint", endpoint).put("stepId", stepId)
                .put("sinceMarkerMs", sinceMarkerMs)
                .put("changes", Json.arrOf(Json.obj().put("path", "value").put("before", before).put("after", after))));
    }

    public synchronized boolean hasSection(String name) {
        for (Section s : sections) {
            if (s.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    public synchronized int sectionCount() {
        return sections.size();
    }

    public synchronized Json.Obj summaryOf(String name) {
        for (Section s : sections) {
            if (s.name.equals(name)) {
                return s.summary;
            }
        }
        return null;
    }

    /** The capture as JSON Lines, ending with an {@code end} line stamped {@code now}. */
    public synchronized String toJsonLines(Profile profile, long now) {
        StringBuilder sb = new StringBuilder();
        String profileName = profile == Profile.FULL ? "full" : profile == Profile.COMPACT ? "compact" : "summary";
        line(sb, Json.obj().put("type", "session").put("v", FORMAT_VERSION).put("at", startedAt)
                .put("appVersion", appVersion).put("protocol", PROTOCOL).put("protocolTitle", "Car probe")
                .put("source", "car").put("profile", profileName));
        for (Section s : sections) {
            Json.Obj o = Json.obj().put("type", "probe").put("at", s.at).put("section", s.name)
                    .put("elapsedMs", s.elapsedMs).put("status", s.status).put("data", s.summary);
            if (profile == Profile.FULL && s.full != null) {
                o.put("detail", s.full);
            } else if (profile == Profile.COMPACT && s.full != null) {
                Json.Obj compact = CompactCapture.compactDetail(s.name, s.full);
                if (compact != null) {
                    o.put("detail", compact);
                }
            }
            line(sb, o);
        }
        List<Json.Obj> outEvents = profile == Profile.COMPACT ? CompactCapture.compactEvents(events) : events;
        for (Json.Obj e : outEvents) {
            line(sb, e);
        }
        line(sb, Json.obj().put("type", "end").put("at", now).put("reason", "finished").put("reads", reads)
                .put("markers", markers).put("errors", errors).put("durationMs", Math.max(0, now - startedAt)));
        return sb.toString();
    }

    private static void line(StringBuilder sb, Json.Obj o) {
        Json.write(sb, o);
        sb.append('\n');
    }
}
