package com.zkerhub.link.readings;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The one class in the probe that starts a process (DECISIONS S44, S45). {@code ClassGate} fails the build if any other probe
 * class refers to {@code Process} or {@code ProcessBuilder}. It runs exactly {@code getprop <key>}: one key per call, no key
 * means no process (a bare {@code getprop} would list every property, the serial number included), and the command array is
 * built here from the checked key only.
 */
final class Getprop {
    /** Lower-case letters, digits, dots and underscores: no option (a leading dash), no shell characters, no space. */
    static final Pattern KEY = Pattern.compile("[a-z0-9._]+");

    /** Processes started so far; the tests check that a refused key starts none. */
    static int started;

    private Getprop() {
    }

    private static synchronized void count() {
        started++;
    }

    /** The property's value, null when it is empty or the key is refused, or "!" and the error when the command fails. */
    static String read(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            return null;
        }
        Process p = null;
        try {
            count();
            p = new ProcessBuilder("getprop", key).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            String line = r.readLine();
            p.waitFor(2, TimeUnit.SECONDS);
            return line == null || line.isEmpty() ? null : line.trim();
        } catch (Throwable t) {
            return "!" + EcarxReader.describe(t);
        } finally {
            if (p != null) {
                p.destroy();
            }
        }
    }
}
