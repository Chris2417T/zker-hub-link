package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The developer readout of the regeneration estimate (power-bar D27a): what the estimate saw on its last step, as one line. {@link PowerFeed} puts
 * a line here after each step, on its own poll, so the readout has no timer of its own; the Power bar page listens while it is open in developer
 * mode. Pure Java, main thread only.
 */
final class RegenReadout {
    interface Listener {
        void onReadout(String line);
    }

    private static final RegenReadout SHARED = new RegenReadout();

    private final List<Listener> listeners = new ArrayList<>();
    private String line = "";

    static RegenReadout shared() {
        return SHARED;
    }

    /** The line for one step: the deceleration and the coast-down line in g, the pedal depth and the power-flow state. */
    static String text(RegenEstimate.Snapshot s) {
        return "a " + fixed(s.a, 2) + " g, coast " + fixed(s.coast, 2) + " g, pedal " + fixed(s.pedal, 0) + " %, flow " + (s.flow ? "regen" : "none");
    }

    /** A number with {@code places} decimals and a point, whatever the phone's language (a comma would be read wrong beside the car's own figures). */
    static String fixed(double v, int places) {
        long unit = 1;
        for (int i = 0; i < places; i++) {
            unit *= Theme.POWER_REGEN_DECIMAL;
        }
        long n = Math.round(Math.abs(v) * unit);
        String frac = String.valueOf(n % unit);
        while (frac.length() < places) {
            frac = "0" + frac;
        }
        return (v < 0 && n != 0 ? "-" : "") + (n / unit) + (places > 0 ? "." + frac : "");
    }

    boolean listening() {
        return !listeners.isEmpty();
    }

    String line() {
        return line;
    }

    void listen(Listener l) {
        if (!listeners.contains(l)) {
            listeners.add(l);
        }
    }

    void unlisten(Listener l) {
        listeners.remove(l);
    }

    /** Takes one step's line and tells the listeners. */
    void put(RegenEstimate.Snapshot s) {
        line = text(s);
        for (Listener l : new ArrayList<>(listeners)) {
            l.onReadout(line);
        }
    }
}
