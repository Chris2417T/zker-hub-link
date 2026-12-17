package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Short, readable lines for the car screen from a section's summary, shown as each check finishes, so the owner
 * sees what was read straight away. Unknown sections fall back to clipped JSON. Pure Java (unit tested).
 */
final class Highlights {
    static final int MAX_LINE = 120;

    private Highlights() {
    }

    static List<String> of(String section, Json.Obj s) {
        List<String> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        if (s.get("error") != null) {
            out.add("Error: " + s.get("error"));
        }
        switch (section) {
            case "platform":
                add(out, "Firmware", s.get("displayId"));
                add(out, "Android", s.get("android"));
                add(out, "Reports itself as", s.get("buildModelReported") + (Boolean.TRUE.equals(s.get("buildLooksSpoofed")) ? " (spoofed)" : ""));
                add(out, "App Lab container", s.get("container"));
                add(out, "Installed by", s.get("installer"));
                break;
            case "device":
                for (Object d : list(s.get("displays"))) {
                    if (d instanceof Json.Obj) {
                        Json.Obj o = (Json.Obj) d;
                        add(out, "Display " + o.get("id"), o.get("size") + " @ " + o.get("refreshHz") + " Hz");
                    }
                }
                add(out, "Memory free", s.get("memAvailMb") + " of " + s.get("memTotalMb") + " MB");
                add(out, "Asleep since boot", s.get("sleepSinceBootMin") + " min (awake " + s.get("awakeSinceBootMin") + " min)");
                Object net = s.get("network");
                if (net instanceof Json.Obj) {
                    add(out, "Network in use", join(((Json.Obj) net).get("defaultTransports"), "none"));
                }
                add(out, "Thermal status", s.get("thermalStatus"));
                break;
            case "cameras":
            case "camerasGranted":
                add(out, "Camera permission", Boolean.TRUE.equals(s.get("permission")) ? "allowed" : "not allowed");
                for (Object c : list(s.get("cameras"))) {
                    if (c instanceof Json.Obj) {
                        Json.Obj o = (Json.Obj) c;
                        add(out, "Camera " + o.get("id"), o.get("facing") + ", largest " + o.get("largestSurfaceTexture")
                                + (o.get("error") != null ? ", error " + o.get("error") : ""));
                    }
                }
                add(out, "Surround composite", s.get("compositeId") == null ? "not found"
                        : "camera " + s.get("compositeId") + " (" + s.get("compositeSize") + ")");
                Object avail = s.get("availability");
                if (avail instanceof Json.Obj && ((Json.Obj) avail).get("states") instanceof Json.Obj) {
                    StringBuilder sb = new StringBuilder();
                    for (Map.Entry<String, Object> e : ((Json.Obj) ((Json.Obj) avail).get("states")).map.entrySet()) {
                        sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
                    }
                    add(out, "In use by the car?", sb.length() == 0 ? "no report" : sb.toString());
                }
                break;
            case "codecs":
                Object avc = s.get("video/avc");
                String hw = null;
                for (Object e : list(avc)) {
                    if (e instanceof Json.Obj && !Boolean.FALSE.equals(((Json.Obj) e).get("hardware"))) {
                        hw = String.valueOf(((Json.Obj) e).get("name"));
                        break;
                    }
                }
                add(out, "H.264 hardware encoder", hw == null ? "none found" : hw);
                add(out, "H.264 encoders", list(avc).size());
                add(out, "HEVC encoders", list(s.get("video/hevc")).size());
                break;
            case "gl":
                add(out, "GPU", s.get("renderer"));
                add(out, "OpenGL", s.get("version"));
                add(out, "Camera textures (OES)", s.get("oesExternalImage"));
                break;
            case "vehicle":
                add(out, "Vehicle interface", s.get("status") + (s.get("connectMs") != null ? " in " + s.get("connectMs") + " ms" : ""));
                Object values = s.get("values");
                if (values instanceof Json.Obj) {
                    for (Map.Entry<String, Object> e : ((Json.Obj) values).map.entrySet()) {
                        if (e.getValue() instanceof Json.Obj) {
                            Json.Obj v = (Json.Obj) e.getValue();
                            add(out, e.getKey(), v.get("error") != null ? "error: " + v.get("error")
                                    : VehicleSignals.describe(String.valueOf(v.get("endpoint")), v.get("value") == null ? null : String.valueOf(v.get("value"))));
                        }
                    }
                }
                break;
            case "catalogue":
                add(out, "Vehicle interface", s.get("status"));
                add(out, "ECARX classes", s.get("classCount") + ", interfaces " + s.get("interfaceCount") + ", constants " + s.get("constantCount"));
                add(out, "Write-like methods (never called)", s.get("writeLikeMethods"));
                for (Object c : list(s.get("chargeCandidates"))) {
                    if (c instanceof Json.Obj) {
                        Json.Obj o = (Json.Obj) c;
                        add(out, String.valueOf(o.get("name")), o.get("id") + " = " + o.get("function"));
                    }
                }
                add(out, "Charging IDs to watch", s.get("chargeDomainCount"));
                add(out, "Reading IDs listed", s.get("readingIdCount"));
                break;
            case "supported":
                add(out, "Listed / checked", s.get("listed") + " / " + s.get("checked")
                        + (!Boolean.TRUE.equals(s.get("stoppedEarly")) ? ""
                                : "ceiling".equals(s.get("stoppedBy")) ? " (stopped at the value limit)"
                                : " (stopped at the time limit)"));
                add(out, "Supported by this car", s.get("supported"));
                add(out, "Values read", s.get("readable") + " in " + s.get("elapsedMs") + " ms");
                Object answers = s.get("supportAnswers");
                if (answers instanceof Json.Obj) {
                    StringBuilder sb = new StringBuilder();
                    for (Map.Entry<String, Object> e : ((Json.Obj) answers).map.entrySet()) {
                        sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
                    }
                    add(out, "Car's answers", sb.toString());
                }
                Object byClass = s.get("supportedByClass");
                if (byClass instanceof Json.Obj) {
                    StringBuilder sb = new StringBuilder();
                    for (Map.Entry<String, Object> e : ((Json.Obj) byClass).map.entrySet()) {
                        sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
                    }
                    add(out, "By area", sb.toString());
                }
                break;
            case "unnamedIds":
                add(out, "Asked / groups", s.get("queried") + " / " + s.get("groups")
                        + (Boolean.TRUE.equals(s.get("stoppedEarly")) ? " (stopped at the " + s.get("stoppedBy") + " limit)" : ""));
                add(out, "Unnamed IDs the car says it supports", s.get("supported"));
                if (Boolean.TRUE.equals(s.get("unreliable"))) {
                    add(out, "Warning", "the car said yes to IDs that can't exist, so these answers mean little");
                }
                break;
            case "carProperties":
                add(out, "Android car properties", s.get("status"));
                add(out, "Listed / read", s.get("propertyCount") + " / " + s.get("read"));
                add(out, "Need a permission", s.get("denied"));
                add(out, "Not read (private or unnamed text)", s.get("skippedPrivate") + " / " + s.get("skippedUnnamed"));
                break;
            case "packages":
                add(out, "System apps listed", s.get("listed") + " of " + s.get("systemCount")
                        + (Boolean.TRUE.equals(s.get("truncated")) ? " (stopped at the " + s.get("truncatedBy") + " limit)" : ""));
                add(out, "Other apps (counted only)", s.get("userInstalledCount"));
                add(out, "Car and map packages", list(s.get("carPackages")).size());
                break;
            default:
                out.add(clip(s.toString()));
        }
        return out;
    }

    private static void add(List<String> out, String label, Object value) {
        out.add(clip(label + ": " + (value == null ? "-" : value)));
    }

    private static List<Object> list(Object o) {
        return o instanceof Json.Arr ? ((Json.Arr) o).list : new ArrayList<Object>();
    }

    private static String join(Object o, String empty) {
        StringBuilder sb = new StringBuilder();
        for (Object v : list(o)) {
            sb.append(sb.length() == 0 ? "" : ", ").append(v);
        }
        return sb.length() == 0 ? empty : sb.toString();
    }

    static String clip(String s) {
        return s.length() <= MAX_LINE ? s : s.substring(0, MAX_LINE - 1) + "…";
    }
}
