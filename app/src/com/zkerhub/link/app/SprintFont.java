package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The sprint clock's and speed's face (SP29 B3): Titillium Web Bold, digits and signs only (SIL Open Font License, res/raw/ofl.txt). The app packs no assets, so the font is a raw
 * resource; Typeface can only read a file, so {@link #prepare} writes it to the app's files folder, once per process, on the caller's (the main) thread. Any failure leaves the system
 * bold and its width table (SprintWidth.face(false)); nothing here ever throws.
 */
final class SprintFont {
    private static boolean loaded;
    private static Typeface face;

    private SprintFont() {
    }

    /** The bundled face, or null while the system bold draws the clock and the speed. */
    static Typeface face() {
        return face;
    }

    /** True when the load was tried and gave no font: the system bold is drawing (the developer line says so, SP33). */
    static boolean failed() {
        return loaded && face == null;
    }

    /** Loads the face once; later calls do nothing. The widths and the layouts follow the result. */
    static void load(Context context) {
        if (loaded) {
            return;
        }
        loaded = true;
        Typeface t = null;
        try {
            int id = context.getResources().getIdentifier(Theme.SPRINT_B3_RAW, "raw", context.getPackageName());
            if (id != 0) {
                File file = prepare(context.getResources().openRawResource(id), new File(context.getFilesDir(), Theme.SPRINT_B3_FILE));
                t = file == null ? null : Typeface.createFromFile(file);
            }
        } catch (IOException | RuntimeException e) {
            t = null;
        }
        face = t;
        SprintWidth.face(t != null);
    }

    /**
     * Writes the font from {@code raw} (closed here) to {@code file}, always from the start, so a half-written or empty file from an earlier run is replaced; null when the bytes are not
     * a TrueType font or the file cannot be written.
     */
    static File prepare(InputStream raw, File file) throws IOException {
        byte[] bytes;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[Theme.SPRINT_B3_BUFFER_BYTES];
            for (int n = raw.read(buf); n >= 0; n = raw.read(buf)) {
                out.write(buf, 0, n);
            }
            bytes = out.toByteArray();
        } finally {
            raw.close();
        }
        if (!sfnt(bytes)) {
            return null;
        }
        FileOutputStream to = new FileOutputStream(file);
        try {
            to.write(bytes);
            to.flush();
        } finally {
            to.close();
        }
        return file;
    }

    /** True when {@code b} starts like a TrueType font (version 1.0). */
    static boolean sfnt(byte[] b) {
        return b.length >= Theme.SPRINT_B3_HEADER_BYTES && b[0] == 0 && b[1] == 1 && b[2] == 0 && b[3] == 0;
    }
}
