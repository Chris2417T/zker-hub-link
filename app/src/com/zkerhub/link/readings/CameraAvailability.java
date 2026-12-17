package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Camera2 availability during a guided step, so the capture shows whether a camera turns "unavailable" while the
 * factory 360 or reverse view uses it. Fed by CameraManager's availability callback, which opens nothing; read by the
 * step's polling like any other value. Pure Java (unit tested on the JVM).
 */
public final class CameraAvailability {
    public static final String PREFIX = "camera2:availability:";
    public static final String PRIORITIES = "camera2:accessPrioritiesChanged";

    private final Map<String, String> states = new HashMap<>();
    private int priorityChanges;

    public synchronized void set(String cameraId, boolean available) {
        states.put(cameraId, available ? "available" : "unavailable");
    }

    /** Another app's camera access priority changed (for example the factory camera app came to the front). */
    public synchronized void priorityChanged() {
        priorityChanges++;
    }

    synchronized String state(String cameraId) {
        return states.get(cameraId);
    }

    synchronized int priorityChanges() {
        return priorityChanges;
    }

    /** One watch per camera ID, plus a count of access-priority changes. */
    public List<GuidedSession.Watch> watches(List<String> cameraIds) {
        List<GuidedSession.Watch> out = new ArrayList<>();
        for (final String id : cameraIds) {
            out.add(new GuidedSession.Watch(PREFIX + id, new GuidedSession.Source() {
                @Override
                public EcarxReader.Reading read() {
                    String s = state(id);
                    return s == null ? new EcarxReader.Reading(null, "not reported yet", 0) : new EcarxReader.Reading(s, null, 0);
                }
            }));
        }
        out.add(new GuidedSession.Watch(PRIORITIES, new GuidedSession.Source() {
            @Override
            public EcarxReader.Reading read() {
                return new EcarxReader.Reading(String.valueOf(priorityChanges()), null, 0);
            }
        }));
        return out;
    }
}
