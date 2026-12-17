package com.zkerhub.link.app;

/**
 * The Power bar page's demo (hud-edge-glow D6, D6a): idle, light acceleration, full, hold, release, the regeneration at the Regen length, idle, and round again.
 * Pure Java over the Theme's keys. What it gives is the reading the car's poll would give, one value per poll step, so the view's own glide shows the real timing.
 */
final class PowerDemo {
    private PowerDemo() {
    }

    /** The accelerator pedal's share at a time in the loop, between the keys of the Theme's table. */
    private static double pedal(long ms) {
        double[][] k = Theme.POWER_DEMO_PEDAL;
        for (int i = 1; i < k.length; i++) {
            if (ms <= k[i][0]) {
                double span = k[i][0] - k[i - 1][0];
                return span <= 0 ? k[i][1] : k[i - 1][1] + (k[i][1] - k[i - 1][1]) * (ms - k[i - 1][0]) / span;
            }
        }
        return k[k.length - 1][1];
    }

    /** The two readings the poll would give at {@code ms} into the demo: acceleration, then regeneration at {@code regenPct} percent of its side. */
    static double[] at(long ms, int regenPct) {
        long step = Math.max(0, ms) / Theme.POWER_POLL_MS * Theme.POWER_POLL_MS;
        long t = step % Theme.POWER_DEMO_LOOP_MS;
        boolean regen = t >= Theme.POWER_DEMO_REGEN_MS[0] && t < Theme.POWER_DEMO_REGEN_MS[1];
        return new double[] {pedal(t), regen ? regenPct / (double) Theme.PERCENT : 0};
    }
}
