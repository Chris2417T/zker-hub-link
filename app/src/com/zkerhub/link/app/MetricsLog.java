package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The screen metrics each home or Settings screen saw at every create and configuration change (DN2): density, font scale, window in dp
 * and the day or night bit. The last {@link #KEEP} are kept in memory, newest last, and shown on About in developer mode. Pure Java.
 * {@link #differs} is the one rule for "the views were built for other metrics": any of the four, not the size alone.
 */
final class MetricsLog {
    static final int KEEP = 20;
    /** Configuration.UI_MODE_NIGHT_MASK and UI_MODE_NIGHT_YES, kept here so the class stays plain Java. */
    private static final int NIGHT_MASK = 0x30;
    private static final int NIGHT_YES = 0x20;
    private static final List<String> entries = new ArrayList<>();

    private MetricsLog() {
    }

    static synchronized void add(String who, String event, float density, float fontScale, int widthDp, int heightDp, int uiMode) {
        entries.add(line(who, event, density, fontScale, widthDp, heightDp, uiMode));
        while (entries.size() > KEEP) {
            entries.remove(0);
        }
    }

    static String line(String who, String event, float density, float fontScale, int widthDp, int heightDp, int uiMode) {
        return who + " " + event + " · density " + fixed(density, 1000) + " · font ×" + fixed(fontScale, 100) + " · " + widthDp + "×" + heightDp + " dp · "
                + ((uiMode & NIGHT_MASK) == NIGHT_YES ? "night" : "day");
    }

    /** A positive number to the places the scale gives (100 is two, 1000 is three), no String.format (the class gate). */
    private static String fixed(float v, int scale) {
        long n = Math.round(v * scale);
        String frac = String.valueOf(n % scale + scale).substring(1);
        return (n / scale) + "." + frac;
    }

    static synchronized List<String> entries() {
        return new ArrayList<>(entries);
    }

    /** The log as the text About shows, one entry a line, newest first. */
    static synchronized String text() {
        if (entries.isEmpty()) {
            return "Screen metrics: none yet.";
        }
        StringBuilder b = new StringBuilder("Screen metrics, newest first:");
        for (int i = entries.size() - 1; i >= 0; i--) {
            b.append('\n').append(entries.get(i));
        }
        return b.toString();
    }

    static synchronized void clear() {
        entries.clear();
    }

    /** Density or font scale alone: what a Settings screen rebuilds for (a size change is its reflow). */
    static boolean scaleDiffers(float density0, float font0, float density, float font) {
        return density != density0 || font != font0;
    }

    /** Whether the metrics now differ from those a screen was built with in density, font scale or either size. */
    static boolean differs(float density0, float font0, int w0, int h0, float density, float font, int w, int h) {
        return density != density0 || font != font0 || w != w0 || h != h0;
    }
}
