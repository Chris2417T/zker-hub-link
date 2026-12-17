package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the car screen shows: the readings grouped by section in a fixed order (re-running a section replaces its
 * group), the guided steps as one group, and a short list of notes. Pure Java (unit tested); MainActivity draws it.
 * Thread-safe: sections finish on the worker thread.
 */
final class ResultBoard {
    static final String STEPS = "steps";
    static final String NOTES = "notes";
    /** Display order of the groups. */
    static final List<String> ORDER = Collections.unmodifiableList(Arrays.asList(
            "platform", "device", "cameras", "camerasGranted", "codecs", "gl", "vehicle", "catalogue", "supported",
            "unnamedIds", "carProperties", "packages", STEPS, NOTES));
    static final int MAX_NOTES = 8;

    enum State { RUNNING, OK, ERROR, INFO }

    static final class Group {
        final String key;
        final String title;
        final State state;
        final String meta;
        final List<String> lines;

        Group(String key, String title, State state, String meta, List<String> lines) {
            this.key = key;
            this.title = title;
            this.state = state;
            this.meta = meta;
            this.lines = Collections.unmodifiableList(new ArrayList<>(lines));
        }

        /** "✓ Car system · 182 ms", "▶ Graphics · reading…". */
        String header() {
            String mark = state == State.RUNNING ? "▶ " : state == State.OK ? "✓ " : state == State.ERROR ? "✗ " : "";
            return mark + title + (meta == null || meta.isEmpty() ? "" : " · " + meta);
        }
    }

    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<String, String> stepLines = new LinkedHashMap<>();
    private final List<String> notes = new ArrayList<>();
    private String status = "Ready. Pick a step, or Run all checks for a full read.";

    synchronized void running(String key, String title, String progress) {
        groups.put(key, new Group(key, title, State.RUNNING, "reading…", Collections.<String>emptyList()));
        status = "Reading " + title + (progress == null ? "" : " " + progress) + "…";
    }

    synchronized void finished(String key, String title, boolean ok, long elapsedMs, List<String> lines) {
        groups.put(key, new Group(key, title, ok ? State.OK : State.ERROR, elapsedMs + " ms", lines));
    }

    /** A guided step's outcome; steps keep their own order, a re-run replaces the line. */
    synchronized void step(String stepId, String title, String answer, int changes) {
        stepLines.put(stepId, title + ": " + answer + " · " + changes + (changes == 1 ? " change" : " changes"));
        groups.put(STEPS, new Group(STEPS, "Guided steps", State.INFO, stepLines.size() + " done", new ArrayList<>(stepLines.values())));
    }

    synchronized void note(String text) {
        notes.add(0, text);
        while (notes.size() > MAX_NOTES) {
            notes.remove(notes.size() - 1);
        }
        groups.put(NOTES, new Group(NOTES, "Notes", State.INFO, null, notes));
    }

    /** Clear capture: nothing of the earlier readings stays on screen. */
    synchronized void clear() {
        groups.clear();
        stepLines.clear();
        notes.clear();
        status = "Ready. Pick a step, or Run all checks for a full read.";
    }

    synchronized void status(String text) {
        status = text;
    }

    synchronized String status() {
        return status;
    }

    /** Groups in display order; unknown keys come after the known ones, in arrival order. */
    synchronized List<Group> groups() {
        List<Group> out = new ArrayList<>();
        for (String key : ORDER) {
            if (groups.containsKey(key)) {
                out.add(groups.get(key));
            }
        }
        for (Map.Entry<String, Group> e : groups.entrySet()) {
            if (!ORDER.contains(e.getKey())) {
                out.add(e.getValue());
            }
        }
        return out;
    }
}
