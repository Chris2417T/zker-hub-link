package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Hands one refresh to every place that shows the sign: the rail and the HUD (DECISIONS S53 H11, S54). The sign state is
 * made once per refresh and the same object goes to each, so their warning, opacity and pulse phase cannot drift apart.
 */
final class SignFeed {
    interface Sink {
        void show(RailState state, SignState sign);
    }

    private final List<Sink> sinks = new ArrayList<>();

    void add(Sink sink) {
        sinks.add(sink);
    }

    void push(RailState state) {
        SignState sign = state.sign();
        for (Sink sink : sinks) {
            sink.show(state, sign);
        }
    }
}
