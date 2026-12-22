package com.zkerhub.link.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The charging tracker's files (charge-tracker designer-02 section 5, refuter-03 X9, X13). Pure Java: the folder is given to the constructor. One
 * trace file per session, {@code t<start>.zct}: a header line, then one text row per sample, appended and flushed every minute, closed by an end
 * row. One index file of one summary line per session, saved with a temp file, a backup and a rename like {@link EditStore}. A failed write keeps
 * what is in memory and sets {@link #saveFailed}; it never throws. A cut or damaged line is never read as a number: a row without its newline,
 * or one that does not parse, counts as damaged and the rest stays readable; a damaged index falls back to its backup.
 *
 * <p>A sample's offset is in milliseconds from the session start on a clock that only goes forward; the file keeps whole seconds. A session that
 * is resumed after the process died continues after its last row plus the wall-clock gap, a negative gap counting as zero, so a clock that
 * moved never changes the energy. Past the kept limit (CP8) the oldest unpinned charges move to the archive, a lossless gzip of the trace read
 * back equal before the plain file goes; nothing is deleted except by the user's own delete. Every change of the index or of a charge's files runs
 * under one lock shared by all instances, so a batch on a thread of its own and the tracker never lose each other's change. A trace with no summary
 * (the process died before the index line, or its header is damaged) gets one at the next start. Samples beyond what a charger can be
 * (V 0-1000, A 0-700, kW 0-400) are written as no reading.</p>
 */
final class ChargeLog {
    private static final String TAB = "\t";
    private static final String NL = "\n";
    private static final String CR = "\r";
    private static final String SPACE = " ";
    private static final String TRACE_HEADER = "ZCT1";
    private static final String INDEX_HEADER = "ZCI1";
    private static final String FOOTER = "END";
    static final String ENDED_UNSEEN = "ENDED_UNSEEN";
    /** The reason a record gets when none was given: a record always states one. */
    static final String UNKNOWN = "UNKNOWN";
    /** The reason of a summary made for a trace whose header could not be read. */
    static final String DAMAGED = "DAMAGED";
    /** The name of the untouched copy of a 0.20.79 index. */
    static final String OLD_COPY = "index.0.20.79";
    /** The last field of a row that was cut and closed off: it makes the whole row fail to parse, and the row counts as damaged (CP25). */
    private static final String CUT_MARK = "\u0001";

    /** One state row: the plug, the battery state, the charge status, the battery percent and the charging energy, as the car gave them. */
    static final class State {
        final long t;
        final String plug;
        final String battery;
        final String status;
        final String percent;
        final String energy;

        State(long t, String plug, String battery, String status, String percent, String energy) {
            this.t = t;
            this.plug = plug;
            this.battery = battery;
            this.status = status;
            this.percent = percent;
            this.energy = energy;
        }
    }

    /** A trace read back. */
    static final class Trace {
        long start;
        String plug = "";
        boolean late;
        double capacity = Double.NaN;
        String capSource = "";
        final List<ChargeMath.Pt> points = new ArrayList<>();
        final List<State> states = new ArrayList<>();
        String reason;
        long endMs;
        int damagedRows;
        boolean damaged;
        /** The file could not be read at all (not the same as a file that reads as damaged). */
        boolean unreadable;
        /** The unpacked size of the file in bytes. */
        long size;

        /** The offset of the last good row. */
        long lastMs() {
            long last = 0;
            for (ChargeMath.Pt p : points) {
                last = Math.max(last, p.t);
            }
            for (State s : states) {
                last = Math.max(last, s.t);
            }
            return last;
        }
    }

    /** One line of the index. Percentages and the charger figure are NaN until typed. */
    static final class Summary {
        long start;
        long durationMs;
        String plug = "";
        String reason = "";
        /** True when the A under 0.5 fallback ended the session and not the car's own signal (C7). */
        boolean fallback;
        boolean late;
        double capacity = Double.NaN;
        String capSource = "";
        double startPct = Double.NaN;
        double endPct = Double.NaN;
        double carKwh = Double.NaN;
        double carLow = Double.NaN;
        double carHigh = Double.NaN;
        double chargerKwh = Double.NaN;
        boolean traceKept = true;
        /** The provider as the user typed it (CP4); empty when none, never "-". */
        String provider = "";
        /** Kept in History whatever the limit (a restored charge) and archived (gzip trace, out of History and the limit). */
        boolean pinned;
        boolean archived;
        /** The highest power, the charge limit the car showed last and the unpacked size of the trace; NaN when not known (never 0). */
        double peakKw = Double.NaN;
        double limitPct = Double.NaN;
        double unpackedBytes = Double.NaN;
        /** Trip 2 as the car gave it before the charge (CP13): kWh, average kWh/100 km, speed km/h, seconds, and the distance in km. */
        double tripKwh = Double.NaN;
        double tripAvg = Double.NaN;
        double tripSpeed = Double.NaN;
        double tripSeconds = Double.NaN;
        double tripKm = Double.NaN;
        /** True when {@link #tripKm} was read from the car; false when it is the calculation (speed x time). */
        boolean tripKmReal;
        /** The energy Trip 2 used while driving, in kWh (CP21); NaN when the car gave none. */
        double tripMotionKwh = Double.NaN;
        /** True when the start and end percentages are the car's own readings of the trace, false when they were typed (O15). */
        boolean carPct;
        /** True once peak, limit, size and {@link #carPct} were worked out from the trace: by {@link #summarise} or by {@link ChargeLog#fillOld}. An old line is not filled until that ran on it. */
        boolean filled;

        /** A copy with every field; the test checks this by reflection, so a field added to the class cannot be left out. */
        Summary copy() {
            Summary c = new Summary();
            c.start = start;
            c.durationMs = durationMs;
            c.plug = plug;
            c.reason = reason;
            c.fallback = fallback;
            c.late = late;
            c.capacity = capacity;
            c.capSource = capSource;
            c.startPct = startPct;
            c.endPct = endPct;
            c.carKwh = carKwh;
            c.carLow = carLow;
            c.carHigh = carHigh;
            c.chargerKwh = chargerKwh;
            c.traceKept = traceKept;
            c.provider = provider;
            c.pinned = pinned;
            c.archived = archived;
            c.peakKw = peakKw;
            c.limitPct = limitPct;
            c.unpackedBytes = unpackedBytes;
            c.tripKwh = tripKwh;
            c.tripAvg = tripAvg;
            c.tripSpeed = tripSpeed;
            c.tripSeconds = tripSeconds;
            c.tripKm = tripKm;
            c.tripKmReal = tripKmReal;
            c.tripMotionKwh = tripMotionKwh;
            c.carPct = carPct;
            c.filled = filled;
            return c;
        }
    }

    /** The one lock of every change to the index or to a charge's files, shared by all instances (the tracker's, the page's, a batch's). */
    private static final Object LOCK = new Object();

    /** Called after each step of an archive, restore or delete: a test throws from it to stand for a kill at that step. Null in the app. */
    interface Hook {
        void at(String step, long start);
    }

    private final File dir;
    private final File index;
    private final ChargeStore store;
    private boolean saveFailed;
    private boolean indexDamaged;
    private boolean indexRepaired;
    private volatile int reads;
    private volatile int flushCount;
    Hook hook;

    ChargeLog(File dir) {
        this(dir, null);
    }

    /** {@code store} gives the kept limit and the pending figures of sessions without a summary; null means the default limit and none. */
    ChargeLog(File dir, ChargeStore store) {
        this.dir = dir;
        this.index = new File(dir, "index");
        this.store = store;
    }

    /** How many traces this instance has parsed: the tests count it, since a page must not read what it does not show. */
    int reads() {
        return reads;
    }

    /** Number of successful trace flushes performed by sessions of this log. */
    int flushes() {
        return flushCount;
    }

    /** The kept limit now: a count, or {@link Theme#CHARGE_KEEP_UNLIMITED}. */
    int keptLimit() {
        return store == null ? Theme.CHARGE_KEEP_DEFAULT : store.keptLimit();
    }

    private void step(String name, long start) {
        if (hook != null) {
            hook.at(name, start);
        }
    }

    /** True once a write has failed; the live view carries on. */
    boolean saveFailed() {
        return saveFailed;
    }

    /** True when the index could not be read from the file or its backup. */
    boolean indexDamaged() {
        return indexDamaged;
    }

    /** True when the last {@link #summaries} found neither file intact and took the good lines of what was left (O4). */
    boolean indexRepaired() {
        return indexRepaired;
    }

    File traceFile(long start) {
        return new File(dir, "t" + start + ".zct");
    }

    /** The compressed trace of an archived charge. Its name does not end in {@code .zct}, so the live page and the recovery of open traces never see it. */
    File archiveFile(long start) {
        return new File(dir, "t" + start + ".zct.gz");
    }

    private File partFile(long start, boolean compressed) {
        return new File(dir, "t" + start + (compressed ? ".zct.gz.part" : ".zct.part"));
    }

    private File markerFile(long start) {
        return new File(dir, "t" + start + ".del");
    }

    /* ------------------------------------------------------------------ a live session */

    /** The open trace of one session. Samples are buffered and written by {@link #flush}, which {@link #add} calls once a minute. */
    final class Session {
        private final File file;
        private final long start;
        private final List<ChargeMath.Pt> points = new ArrayList<>();
        private final StringBuilder pending = new StringBuilder();
        private long lastMs;
        private long anchor;
        private boolean anchored;
        private long base;
        private long lastFlush;
        private boolean flushedOnce;
        private State lastState;
        private boolean closed;

        private Session(File file, long start, long lastMs, long gapMs) {
            this.file = file;
            this.start = start;
            this.lastMs = lastMs;
            this.base = lastMs + gapMs;
        }

        long start() {
            return start;
        }

        /** The session's age in ms at the next sample: where a resumed session carries on, so the rules count the 24 h cap from the real start. */
        long ageMs() {
            return base;
        }

        List<ChargeMath.Pt> points() {
            return points;
        }

        /** The offset the clock {@code elapsedMs} maps to. */
        private long offset(long elapsedMs) {
            if (!anchored) {
                anchored = true;
                anchor = elapsedMs;
            }
            return base + Math.max(0, elapsedMs - anchor);
        }

        /** Adds a power sample at the elapsed time; false when it is past the cap or the session is closed. */
        boolean add(long elapsedMs, double volts, double amps, double kw) {
            return add(elapsedMs, volts, amps, kw, Double.NaN, Double.NaN);
        }

        /** Adds a power sample with optional live SoC % (0.1 % resolution) and charge target limit %. */
        boolean add(long elapsedMs, double volts, double amps, double kw, double soc, double targetSoc) {
            long off = offset(elapsedMs);
            if (closed || off > Theme.CHARGE_CAP_MS) {
                return false;
            }
            volts = ChargeMath.volts(volts);
            amps = ChargeMath.amps(amps);
            kw = ChargeMath.kw(kw);
            soc = ChargeMath.soc(soc);
            targetSoc = ChargeMath.soc(targetSoc);
            ChargeMath.Pt p = new ChargeMath.Pt(off, volts, amps, kw, soc, targetSoc);
            points.add(p);
            lastMs = off;
            pending.append("P\t").append(off / Theme.CHARGE_SECOND_MS).append(TAB).append(num(volts, 1)).append(TAB).append(num(amps, 1)).append(TAB)
                    .append(num(kw, 2));
            if (!Double.isNaN(soc) || !Double.isNaN(targetSoc)) {
                pending.append(TAB).append(num(soc, 1)).append(TAB).append(num(targetSoc, 1));
            }
            pending.append(NL);
            maybeFlush(elapsedMs);
            return true;
        }

        /** Adds a state row, only when something differs from the last one. */
        void state(long elapsedMs, String plug, String battery, String status, String percent, String energy) {
            long off = offset(elapsedMs);
            State s = new State(off, field(plug), field(battery), field(status), field(percent), field(energy));
            State l = lastState;
            if (closed || l != null && l.plug.equals(s.plug) && l.battery.equals(s.battery) && l.status.equals(s.status)
                    && l.percent.equals(s.percent) && l.energy.equals(s.energy)) {
                return;
            }
            lastState = s;
            lastMs = Math.max(lastMs, off);
            pending.append("S\t").append(off / Theme.CHARGE_SECOND_MS).append(TAB).append(s.plug).append(TAB).append(s.battery).append(TAB).append(s.status)
                    .append(TAB).append(s.percent).append(TAB).append(s.energy).append(NL);
            maybeFlush(elapsedMs);
        }

        private void maybeFlush(long elapsedMs) {
            if (!flushedOnce) {
                flushedOnce = true;
                flush();
                lastFlush = elapsedMs;
                return;
            }
            if (elapsedMs - lastFlush >= Theme.CHARGE_FLUSH_MS) {
                flush();
                lastFlush = elapsedMs;
            }
        }

        /** Appends what is pending and syncs. A failure keeps the rows pending and sets the flag. */
        void flush() {
            if (pending.length() == 0) {
                return;
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(pending.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
                pending.setLength(0);
                flushCount++;
            } catch (IOException | RuntimeException e) {
                saveFailed = true;
            }
        }

        /** A trace cut in the middle of a row gets its newline before anything is appended, so the cut row stays one damaged row and the rows after it are whole (N5). */
        void closeOffCutRow() {
            byte[] bytes = plainBytes(file);
            if (bytes != null && bytes.length > 0 && !new String(bytes, StandardCharsets.UTF_8).endsWith(NL)) {
                pending.append(TAB).append(CUT_MARK).append(NL);
            }
        }

        /** Writes the end row and the rest. The reason is recorded as given. */
        void close(String reason) {
            if (closed) {
                return;
            }
            pending.append("E\t").append(lastMs / Theme.CHARGE_SECOND_MS).append(TAB).append(field(reason)).append(NL);
            flush();
            closed = true;
        }
    }

    /** Starts a session: writes the header at once (the file exists from the first moment). Null when the folder cannot be made. */
    Session open(long startWall, String plug, boolean late, double capacity, String capSource) {
        File f = traceFile(startWall);
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                saveFailed = true;
                return new Session(f, startWall, 0, 0);
            }
            String head = TRACE_HEADER + TAB + startWall + TAB + field(plug) + TAB + (late ? 1 : 0) + TAB + capacity + TAB + field(capSource) + NL;
            try (FileOutputStream out = new FileOutputStream(f, false)) {
                out.write(head.getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
        } catch (IOException | RuntimeException e) {
            saveFailed = true;
        }
        return new Session(f, startWall, 0, 0);
    }


    /* ------------------------------------------------------------------ reading a trace */

    /**
     * The one reader of a charge file (CP25): plain or gzip by the name. It alone says who the charge is, the start in the file name and never the
     * header's, and which rows count: a row that was cut, or closed off after a cut, is damaged and never a reading. A missing, unreadable or damaged
     * file is a damaged, empty trace. No other code reads a header or a row.
     */
    Trace read(File file) {
        reads++;
        boolean packed = file.getName().endsWith(".gz");
        Long named = startOf(file.getName(), packed ? ".zct.gz" : ".zct");
        byte[] bytes = packed ? unzip(file) : plainBytes(file);
        Trace t;
        if (bytes == null) {
            t = new Trace();
            t.damaged = true;
            t.unreadable = true;
        } else {
            t = parse(bytes, named != null);
            t.size = bytes.length;
        }
        if (named != null) {
            t.start = named;
        }
        return t;
    }

    /** The trace of one charge: the plain file, else the compressed one of an archived charge. A charge with neither is a damaged, empty trace. */
    Trace readTrace(long start) {
        File plain = traceFile(start);
        return read(plain.isFile() || !archiveFile(start).isFile() ? plain : archiveFile(start));
    }

    private static byte[] plainBytes(File f) {
        try {
            return Files.readAllBytes(f.toPath());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The unpacked bytes of a gzip file, or null when it cannot be read whole (cut short, damaged, missing). */
    private static byte[] unzip(File f) {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(f.toPath())))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[Theme.CHARGE_COPY_BYTES];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean writePlain(File f, byte[] bytes) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(bytes);
            out.flush();
            out.getFD().sync();
            return true;
        } catch (IOException | RuntimeException e) {
            f.delete();
            return false;
        }
    }

    private static boolean writeGzip(File f, byte[] bytes) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            GZIPOutputStream gz = new GZIPOutputStream(out);
            gz.write(bytes);
            gz.finish();
            out.flush();
            out.getFD().sync();
            gz.close();
            return true;
        } catch (IOException | RuntimeException e) {
            f.delete();
            return false;
        }
    }

    private static boolean move(File from, File to) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static Trace parse(byte[] bytes, boolean named) {
        Trace t = new Trace();
        String text = new String(bytes, StandardCharsets.UTF_8);
        int pos = 0;
        boolean first = true;
        while (pos < text.length()) {
            int nl = text.indexOf(NL, pos);
            if (nl < 0) {
                t.damagedRows++;   // a last line without its newline was cut off
                break;
            }
            String[] f = text.substring(pos, nl).split("\t", -1);
            pos = nl + 1;
            try {
                if (!first && CUT_MARK.equals(f[f.length - 1])) {
                    t.damagedRows++;   // a cut row that was closed off
                } else if (first) {
                    first = false;
                    if (!TRACE_HEADER.equals(f[0]) || f.length < 6) {
                        t.damaged = true;
                        return t;
                    }
                    if (!named) {
                        t.start = Long.parseLong(f[1]);   // only for a file whose name is no charge's; a charge's start is its name's
                    }
                    t.plug = f[2];
                    t.late = "1".equals(f[3]);
                    t.capacity = Double.parseDouble(f[4]);
                    t.capSource = f[5];
                } else if ("P".equals(f[0]) && (f.length == 5 || f.length == 7)) {
                    double soc = f.length == 7 ? parse(f[5]) : Double.NaN;
                    double targetSoc = f.length == 7 ? parse(f[6]) : Double.NaN;
                    t.points.add(new ChargeMath.Pt(Long.parseLong(f[1]) * Theme.CHARGE_SECOND_MS, parse(f[2]), parse(f[3]), parse(f[4]), soc, targetSoc));
                } else if ("S".equals(f[0]) && f.length == 7) {
                    t.states.add(new State(Long.parseLong(f[1]) * Theme.CHARGE_SECOND_MS, f[2], f[3], f[4], f[5], f[6]));
                } else if ("E".equals(f[0]) && f.length == 3) {
                    t.endMs = Long.parseLong(f[1]) * Theme.CHARGE_SECOND_MS;
                    t.reason = f[2];
                } else {
                    t.damagedRows++;
                }
            } catch (NumberFormatException e) {
                if (first) {
                    t.damaged = true;
                    return t;
                }
                t.damagedRows++;
            }
        }
        if (first) {
            t.damaged = true;
        }
        return t;
    }

    private static double parse(String s) {
        return "-".equals(s) ? Double.NaN : Double.parseDouble(s);
    }

    private static String num(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "-";
        }
        double scale = 1;
        for (int i = 0; i < decimals; i++) {
            scale *= Theme.CHARGE_TEN;
        }
        return Double.toString(Math.round(v * scale) / scale);
    }

    private static String field(String s) {
        if (s == null || s.isEmpty()) {
            return "-";
        }
        String c = s.replace(TAB, SPACE).replace(NL, SPACE).replace(CR, SPACE);
        return c.length() > Theme.CHARGE_FIELD_CHARS ? c.substring(0, Theme.CHARGE_FIELD_CHARS) : c;
    }

    /** One trace read kept by its name, size and time, so a page that asks every two seconds parses it again only when the file changed (attack 42). */
    static final class TraceCache {
        private final ChargeLog log;
        private final List<String> names = new ArrayList<>();
        private final List<long[]> stamps = new ArrayList<>();
        private final List<Trace> traces = new ArrayList<>();
        private int reads;

        TraceCache(ChargeLog log) {
            this.log = log;
        }

        /** The trace of the file, or null when there is no such file. The same object comes back until the file's size or time changes. */
        Trace read(File f) {
            if (!f.isFile()) {
                return null;
            }
            long[] stamp = {f.length(), f.lastModified()};
            String name = f.getName();
            int at = names.indexOf(name);
            if (at >= 0 && Arrays.equals(stamps.get(at), stamp)) {
                return traces.get(at);
            }
            if (at >= 0) {
                names.remove(at);
                stamps.remove(at);
                traces.remove(at);
            }
            Trace t = log.read(f);
            reads++;
            names.add(name);
            stamps.add(stamp);
            traces.add(t);
            while (names.size() > Theme.CHARGE_CACHE_TRACES) {
                names.remove(0);
                stamps.remove(0);
                traces.remove(0);
            }
            return t;
        }

        /** The trace of one charge: the plain file, else the archive's. */
        Trace of(long start) {
            File plain = log.traceFile(start);
            return read(plain.isFile() ? plain : log.archiveFile(start));
        }

        /** How many times a file was really parsed. */
        int reads() {
            return reads;
        }
    }

    /* ------------------------------------------------------------------ the index */

    /**
     * The summaries, oldest first (O4): the index when it is intact, else its backup when that is, else the good lines of both files; a line that
     * does not parse is lost alone. With nothing readable the list is empty and {@link #indexDamaged} says so.
     */
    List<Summary> summaries() {
        List<Summary> out = readLines();
        removeDeleted(out);
        return out;
    }

    /** The lines of the index file, its backup or their good lines, before the deleted charges are taken out. */
    private List<Summary> readLines() {
        indexDamaged = false;
        indexRepaired = false;
        File bak = new File(index.getPath() + ".bak");
        List<Summary> out = readIndex(index);
        if (out == null) {
            out = readIndex(bak);
        }
        if (out == null) {
            out = goodLines(index);
            List<Summary> older = goodLines(bak);
            if (out == null) {
                out = older;
            } else if (older != null) {
                for (Summary o : older) {
                    boolean has = false;
                    for (Summary s : out) {
                        has |= s.start == o.start;
                    }
                    if (!has) {
                        out.add(o);
                    }
                }
            }
            if (out == null || out.isEmpty()) {
                indexDamaged = index.exists();
                return new ArrayList<>();
            }
            sort(out);
            indexRepaired = true;
        }
        return out;
    }

    /** Takes out of the list every charge that has a delete marker: a charge the user deleted never comes back from the backup or a stale save (CP22, N2). */
    private void removeDeleted(List<Summary> list) {
        if (list.isEmpty()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            Long st = startOf(f.getName(), ".del");
            int at = st == null ? -1 : find(list, st);
            if (at >= 0) {
                list.remove(at);
            }
        }
    }

    /** True when the index file lists the charge: read whole, else by its good lines. */
    private boolean listed(File f, long start) {
        List<Summary> l = readIndex(f);
        if (l == null) {
            l = goodLines(f);
        }
        return l != null && find(l, start) >= 0;
    }

    /** A delete marker goes once neither the index nor its backup lists the charge. */
    private void sweepMarkers() {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        File bak = new File(index.getPath() + ".bak");
        for (File f : files) {
            Long st = startOf(f.getName(), ".del");
            if (st != null && !listed(index, st) && !listed(bak, st) && !traceFile(st).exists() && !archiveFile(st).exists()) {
                f.delete();
            }
        }
    }

    /** One index line, or null when it is not a whole line of the old (16 fields) or the new format. */
    private static Summary parseLine(String line) {
        String[] f = line.split("\t", -1);
        if (f.length != Theme.CHARGE_OLD_INDEX_FIELDS && f.length != Theme.CHARGE_INDEX_FIELDS || !"S".equals(f[0])) {
            return null;
        }
        try {
            int c = 0;
            Summary s = new Summary();
            s.start = Long.parseLong(f[++c]);
            s.durationMs = Long.parseLong(f[++c]);
            s.plug = f[++c];
            s.reason = f[++c];
            s.late = "1".equals(f[++c]);
            s.capacity = parse(f[++c]);
            s.capSource = f[++c];
            s.startPct = parse(f[++c]);
            s.endPct = parse(f[++c]);
            s.carKwh = parse(f[++c]);
            s.carLow = parse(f[++c]);
            s.carHigh = parse(f[++c]);
            s.chargerKwh = parse(f[++c]);
            s.traceKept = "1".equals(f[++c]);
            s.fallback = "1".equals(f[++c]);
            if (f.length == Theme.CHARGE_INDEX_FIELDS) {
                String p = f[++c];
                s.provider = p.startsWith("p") ? p.substring(1) : "";
                s.pinned = "1".equals(f[++c]);
                s.archived = "1".equals(f[++c]);
                s.peakKw = parse(f[++c]);
                s.limitPct = parse(f[++c]);
                s.unpackedBytes = parse(f[++c]);
                s.tripKwh = parse(f[++c]);
                s.tripAvg = parse(f[++c]);
                s.tripSpeed = parse(f[++c]);
                s.tripSeconds = parse(f[++c]);
                s.tripKm = parse(f[++c]);
                s.tripKmReal = "1".equals(f[++c]);
                s.carPct = "1".equals(f[++c]);
                s.tripMotionKwh = parse(f[++c]);
                s.filled = "1".equals(f[++c]);
            }
            return s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** All lines of the file when its header, footer count and checksum are right; null otherwise (one bad line makes the file bad). */
    private List<Summary> readIndex(File f) {
        if (!f.isFile()) {
            return null;
        }
        try {
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            int end = text.lastIndexOf(FOOTER + TAB);
            if (!text.startsWith(INDEX_HEADER + NL) || end < 0 || !text.endsWith("\n")) {
                return null;
            }
            String body = text.substring(0, end);
            String[] foot = text.substring(end, text.length() - 1).split("\t", -1);
            CRC32 crc = new CRC32();
            crc.update(body.getBytes(StandardCharsets.UTF_8));
            List<Summary> out = new ArrayList<>();
            String[] lines = body.split("\n", -1);
            for (int i = 1; i < lines.length - 1; i++) {
                Summary s = parseLine(lines[i]);
                if (s == null) {
                    return null;
                }
                out.add(s);
            }
            if (foot.length != 3 || Integer.parseInt(foot[1]) != out.size() || Long.parseLong(foot[2]) != crc.getValue()) {
                return null;
            }
            return out;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The lines of a damaged file that are whole and parse (a last line without its newline was cut and is not one); null when it has no header. */
    private List<Summary> goodLines(File f) {
        if (!f.isFile()) {
            return null;
        }
        try {
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (!text.startsWith(INDEX_HEADER + NL)) {
                return null;
            }
            List<Summary> out = new ArrayList<>();
            String[] lines = text.split("\n", -1);
            for (int i = 1; i < lines.length - 1; i++) {
                Summary s = parseLine(lines[i]);
                boolean has = false;
                for (Summary o : out) {
                    has |= s != null && o.start == s.start;
                }
                if (s != null && !has) {
                    out.add(s);
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Saves the index: temp file, copy of the last good file to the backup (a damaged one is never copied), rename. False on a failure (and {@link #saveFailed} is set). */
    boolean save(List<Summary> list) {
        File tmp = new File(index.getPath() + ".tmp");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                saveFailed = true;
                return false;
            }
            StringBuilder body = new StringBuilder(INDEX_HEADER).append(NL);
            for (Summary s : list) {
                body.append("S\t").append(s.start).append(TAB).append(s.durationMs).append(TAB).append(field(s.plug)).append(TAB)
                        .append(field(s.reason)).append(TAB).append(s.late ? 1 : 0).append(TAB).append(d(s.capacity)).append(TAB)
                        .append(field(s.capSource)).append(TAB).append(d(s.startPct)).append(TAB).append(d(s.endPct)).append(TAB)
                        .append(d(s.carKwh)).append(TAB).append(d(s.carLow)).append(TAB).append(d(s.carHigh)).append(TAB)
                        .append(d(s.chargerKwh)).append(TAB).append(s.traceKept ? 1 : 0).append(TAB).append(s.fallback ? 1 : 0).append(TAB)
                        .append(providerField(s.provider)).append(TAB).append(s.pinned ? 1 : 0).append(TAB).append(s.archived ? 1 : 0).append(TAB)
                        .append(d(s.peakKw)).append(TAB).append(d(s.limitPct)).append(TAB).append(d(s.unpackedBytes)).append(TAB)
                        .append(d(s.tripKwh)).append(TAB).append(d(s.tripAvg)).append(TAB).append(d(s.tripSpeed)).append(TAB)
                        .append(d(s.tripSeconds)).append(TAB).append(d(s.tripKm)).append(TAB).append(s.tripKmReal ? 1 : 0).append(TAB)
                        .append(s.carPct ? 1 : 0).append(TAB).append(d(s.tripMotionKwh)).append(TAB).append(s.filled ? 1 : 0).append(NL);
            }
            CRC32 crc = new CRC32();
            crc.update(body.toString().getBytes(StandardCharsets.UTF_8));
            body.append(FOOTER).append(TAB).append(list.size()).append(TAB).append(crc.getValue()).append(NL);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            File old = new File(dir, OLD_COPY);
            if (!old.exists() && oldFormat(index)) {
                Files.copy(index.toPath(), old.toPath());
            }
            if (readIndex(index) != null) {
                Files.copy(index.toPath(), new File(index.getPath() + ".bak").toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(tmp.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            sweepMarkers();
            return true;
        } catch (IOException | RuntimeException e) {
            tmp.delete();
            saveFailed = true;
            return false;
        }
    }

    /** True when the file is an index of the 0.20.79 format: lines of 16 fields. Its copy is kept once, untouched, before the first new save (O22). */
    private static boolean oldFormat(File f) {
        if (!f.isFile()) {
            return false;
        }
        try {
            String[] lines = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n", -1);
            return lines.length > 2 && lines[1].split("\t", -1).length == Theme.CHARGE_OLD_INDEX_FIELDS;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String d(double v) {
        return Double.isNaN(v) ? "-" : Double.toString(v);
    }

    /** The provider as one index field: "-" for none, else "p" and the cleaned text, so a provider typed as "-" is never read back as none. */
    private static String providerField(String provider) {
        String c = ChargeSessions.cleanProvider(provider);
        return c.isEmpty() ? "-" : "p" + c;
    }

    private static void sort(List<Summary> list) {
        Collections.sort(list, new Comparator<Summary>() {
            @Override
            public int compare(Summary a, Summary b) {
                return Long.compare(a.start, b.start);
            }
        });
    }

    /** The summary of a trace: its times, what the car measured and the energy range. Percentages and the charger figure are for the user to add. */
    static Summary summarise(Trace t, String reason) {
        Summary s = new Summary();
        s.start = t.start;
        s.durationMs = Math.max(t.endMs, t.lastMs());
        s.plug = t.plug;
        s.reason = reason == null || reason.isEmpty() || "-".equals(reason) ? UNKNOWN : reason;
        s.fallback = ChargeRules.Reason.FINISHED_FALLBACK.name().equals(s.reason);
        s.late = t.late;
        s.capacity = t.capacity;
        s.capSource = t.capSource;
        ChargeMath.Energy e = ChargeMath.energy(t.points);
        s.carKwh = e.kwh;
        s.carLow = e.low;
        s.carHigh = e.high;
        for (ChargeMath.Pt p : t.points) {
            if (!Double.isNaN(p.soc)) {
                if (Double.isNaN(s.startPct)) {
                    s.startPct = p.soc;
                }
                s.endPct = p.soc;
            }
            if (!Double.isNaN(p.kw) && p.kw > 0 && (Double.isNaN(s.peakKw) || p.kw > s.peakKw)) {
                s.peakKw = p.kw;
            }
            if (!Double.isNaN(p.targetSoc)) {
                s.limitPct = p.targetSoc;
            }
        }
        s.carPct = !Double.isNaN(s.startPct);
        s.filled = true;
        return s;
    }

    private static int find(List<Summary> list, long start) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).start == start) {
                return i;
            }
        }
        return -1;
    }

    /** Adds a summary (replacing one of the same start, which keeps its archive and pin flags: only archive and restore change those), saves the index, then applies the limit. */
    boolean record(Summary s) {
        synchronized (LOCK) {
            if (s.reason == null || s.reason.isEmpty()) {
                s.reason = UNKNOWN;
            }
            s.fallback = ChargeRules.Reason.FINISHED_FALLBACK.name().equals(s.reason);
            if (markerFile(s.start).exists()) {
                return false;   // deleted: a page's stale copy cannot bring it back
            }
            if (Double.isNaN(s.unpackedBytes) && traceFile(s.start).isFile()) {
                s.unpackedBytes = traceFile(s.start).length();
            }
            List<Summary> list = summaries();
            for (int i = list.size() - 1; i >= 0; i--) {
                if (list.get(i).start == s.start) {
                    s.archived = list.get(i).archived;
                    s.pinned = list.get(i).pinned;
                    list.remove(i);
                }
            }
            list.add(s);
            return saveAndTrim(list, s.start);
        }
    }

    /** {@link #record} for a session that just ended: its pending figures, provider and Trip 2 (kept by the page or the service while it was open) are merged in first and cleared after the save. */
    boolean recordClosed(Summary s) {
        ChargeSessions.Pending pending = store == null ? null : store.pending();
        Summary merged = pending == null ? s : ChargeSessions.withPending(s, pending);
        boolean saved = record(merged);
        if (saved && pending != null) {
            pending.clear(merged.start);
        }
        return saved;
    }

    private Summary merged(List<Summary> list, int at) {
        ChargeSessions.Pending pending = store == null ? null : store.pending();
        if (pending == null) {
            return list.get(at);
        }
        Summary m = ChargeSessions.withPending(list.get(at), pending);
        list.set(at, m);
        return m;
    }

    /** Sorts, saves and then moves the oldest charges over the kept limit to the archive, a few at a time ({@link Theme#CHARGE_ARCHIVE_STEP}); false when the save failed. */
    boolean saveAndTrim(List<Summary> list) {
        return saveAndTrim(list, NO_START);
    }

    private static final long NO_START = Theme.CHARGE_NO_START;
    /** Files that could not be read in this process: the trim skips them instead of trying them first on every save (N6). */
    private static final Set<String> UNREADABLE = new HashSet<>();

    /** {@code keep} is the charge this save is for: it is never archived by its own trim, whatever its date (N3). */
    private boolean saveAndTrim(List<Summary> list, long keep) {
        synchronized (LOCK) {
            sort(list);
            if (!save(list)) {
                return false;
            }
            int attempts = 0;
            for (Summary o : overLimit(list, keptLimit(), keep)) {
                if (attempts >= Theme.CHARGE_ARCHIVE_STEP) {
                    break;   // three tries a save, done or failed (CP25)
                }
                if (!UNREADABLE.contains(traceFile(o.start).getPath())) {
                    attempts++;
                    archiveOne(list, find(list, o.start));
                }
            }
            return true;
        }
    }

    /** The oldest charges past {@code limit}: pinned and archived ones count in neither the limit nor the result (O3); Unlimited gives none. */
    private static List<Summary> overLimit(List<Summary> list, int limit, long keep) {
        List<Summary> out = new ArrayList<>();
        if (limit == Theme.CHARGE_KEEP_UNLIMITED) {
            return out;
        }
        List<Summary> shown = new ArrayList<>();
        for (Summary s : list) {
            if (!s.archived && !s.pinned) {
                shown.add(s);
            }
        }
        sort(shown);
        int extra = shown.size() - limit;
        for (Summary c : shown) {
            if (out.size() >= extra) {
                break;
            }
            if (c.start != keep) {
                out.add(c);
            }
        }
        return out;
    }

    /** How many charges moving to {@code limit} would archive: the question's number. */
    int wouldArchive(int limit) {
        return overLimit(summaries(), limit, NO_START).size();
    }

    /* ------------------------------------------------------------------ archive, restore, delete */

    /**
     * Moves one charge to the archive, in the order of O2: write the gzip under a temporary name, sync, rename it, read it back and compare, save the
     * index, delete the plain file. A failure before the index leaves the plain file and no archive; a kill after any step is finished by
     * {@link #recover}. A charge with no file at all is marked archived as figures only. The caller holds the lock and has fresh {@code list}.
     */
    private boolean archiveOne(List<Summary> list, int at) {
        if (at < 0) {
            return false;
        }
        Summary s = merged(list, at);
        if (s.archived) {
            return true;
        }
        File plain = traceFile(s.start);
        File gz = archiveFile(s.start);
        boolean had = plain.isFile();
        byte[] bytes = had ? plainBytes(plain) : null;
        if (had && bytes == null) {
            UNREADABLE.add(plain.getPath());
            return false;
        }
        if (had) {
            File part = partFile(s.start, true);
            if (!writeGzip(part, bytes)) {
                return false;
            }
            step("gz-written", s.start);
            if (!move(part, gz)) {
                part.delete();
                return false;
            }
            step("gz-renamed", s.start);
            if (!Arrays.equals(unzip(gz), bytes)) {
                gz.delete();
                return false;
            }
            step("gz-verified", s.start);
        }
        boolean wasPinned = s.pinned;
        boolean wasKept = s.traceKept;
        s.archived = true;
        s.pinned = false;
        s.traceKept = had || gz.isFile();
        if (!save(list)) {
            s.archived = false;
            s.pinned = wasPinned;
            s.traceKept = wasKept;
            if (had) {
                gz.delete();
            }
            return false;
        }
        step("index-saved", s.start);
        if (store != null && store.pending() != null) {
            store.pending().clear(s.start);
        }
        if (had) {
            plain.delete();
        }
        step("plain-deleted", s.start);
        return true;
    }

    /**
     * Puts one archived charge back, the mirror of {@link #archiveOne}: unpack under a temporary name, sync, rename, read back, save the index
     * (not archived, pinned), delete the gzip. An archive that cannot be read, or a charge with no file, is refused and nothing is deleted.
     */
    private boolean restoreOne(List<Summary> list, int at) {
        if (at < 0) {
            return false;
        }
        Summary s = list.get(at);
        if (!s.archived) {
            return true;
        }
        File plain = traceFile(s.start);
        File gz = archiveFile(s.start);
        if (!plain.isFile() && !gz.isFile()) {
            // a charge kept as figures only (CP22): there is nothing to unpack, it goes back to History
            s.archived = false;
            s.pinned = true;
            if (!save(list)) {
                s.archived = true;
                s.pinned = false;
                return false;
            }
            return true;
        }
        if (!plain.isFile()) {
            byte[] bytes = gz.isFile() ? unzip(gz) : null;
            if (bytes == null) {
                return false;
            }
            File part = partFile(s.start, false);
            if (!writePlain(part, bytes)) {
                return false;
            }
            step("plain-written", s.start);
            if (!move(part, plain)) {
                part.delete();
                return false;
            }
            step("plain-renamed", s.start);
            if (!Arrays.equals(plainBytes(plain), bytes)) {
                plain.delete();
                return false;
            }
            step("plain-verified", s.start);
        }
        s.archived = false;
        s.pinned = true;
        if (!save(list)) {
            s.archived = true;
            s.pinned = false;
            return false;
        }
        step("index-saved", s.start);
        gz.delete();
        step("gz-deleted", s.start);
        return true;
    }

    /** Deletes one charge with a marker first, so a kill between the index and the files never brings it back (attack 1): the next {@link #recover} finishes it. */
    private boolean deleteOne(long start) {
        List<Summary> list = summaries();
        int at = find(list, start);
        if (at < 0) {
            return false;
        }
        File marker = markerFile(start);
        if (!writePlain(marker, new byte[] {1})) {
            return false;
        }
        step("marker", start);
        list.remove(at);
        if (!save(list)) {
            marker.delete();
            return false;
        }
        step("index-saved", start);
        traceFile(start).delete();
        archiveFile(start).delete();
        partFile(start, true).delete();
        partFile(start, false).delete();
        step("files-deleted", start);
        return true;   // the marker stays until neither index file lists the charge: save() sweeps it
    }

    /** Removes one charge, its files and its line; false when it has no line (an open session is never deleted this way). */
    boolean delete(long start) {
        synchronized (LOCK) {
            return deleteOne(start);
        }
    }

    /** Moves one stored charge to the archive; false when it has no line (the open session is never touched) or a step failed. */
    boolean archive(long start) {
        synchronized (LOCK) {
            List<Summary> list = summaries();
            return archiveOne(list, find(list, start));
        }
    }

    /** Puts one archived charge back in History, pinned; false when it has no line or the archive cannot be read. */
    boolean restore(long start) {
        synchronized (LOCK) {
            List<Summary> list = summaries();
            return restoreOne(list, find(list, start));
        }
    }

    /** Pins or unpins a stored charge. */
    boolean setPinned(long start, boolean pinned) {
        synchronized (LOCK) {
            List<Summary> list = summaries();
            int at = find(list, start);
            if (at < 0) {
                return false;
            }
            list.get(at).pinned = pinned;
            return save(list);
        }
    }

    /** A list of moves run one charge at a time, each under the lock alone, so the screen and the tracker are never held for long (CP8). */
    static final class Batch implements Runnable {
        static final int ARCHIVE = 0;
        static final int RESTORE = 1;
        static final int DELETE = 2;
        /** Archive what is still past the kept limit: the limit, the pin and the archive flag are checked again before each charge (CP25). */
        static final int TRIM = 3;
        private final ChargeLog log;
        private final int op;
        private final List<Long> starts;
        private volatile int done;
        private volatile int failed;
        private volatile boolean finished;

        Batch(ChargeLog log, int op, List<Long> starts) {
            this.log = log;
            this.op = op;
            this.starts = new ArrayList<>(starts);
        }

        int total() {
            return starts.size();
        }

        int done() {
            return done;
        }

        int failed() {
            return failed;
        }

        boolean finished() {
            return finished;
        }

        @Override
        public void run() {
            try {
                for (Long start : starts) {
                    giveWay();
                    if (op == TRIM) {
                        int result = log.archiveIfOver(start);
                        if (result == SKIPPED) {
                            continue;
                        }
                        if (result == DONE) {
                            done++;
                        } else {
                            failed++;
                        }
                        continue;
                    }
                    boolean ok = op == ARCHIVE ? log.archive(start) : op == RESTORE ? log.restore(start) : log.delete(start);
                    if (ok) {
                        done++;
                    } else {
                        failed++;
                    }
                }
            } finally {
                finished = true;
            }
        }

        /** Lets go of the lock between two charges, so the page and the tracker wait for one charge at most, never for the whole batch. */
        private static void giveWay() {
            synchronized (LOCK) {
                try {
                    LOCK.wait(Theme.CHARGE_BATCH_REST_MS);
                } catch (Exception e) {
                    // nothing interrupts a batch; without the rest it only goes on at once
                }
            }
        }

        /** Runs the batch on a thread of its own (the app's screens call this, never {@link #run}); returns itself for the progress reads. */
        Batch start() {
            Thread t = new Thread(this);
            t.setDaemon(true);
            t.start();
            return this;
        }
    }

    Batch batch(int op, List<Long> starts) {
        return new Batch(this, op, starts);
    }

    private static Batch trimming;

    /**
     * Carries on a trim that was cut short (a killed batch, a lowered limit): starts the batch of everything still past the kept limit on its own thread
     * and returns it, or null when nothing is over or one is already running. The tracker calls it at every start (N1).
     */
    Batch resumeTrim() {
        synchronized (ChargeLog.class) {
            if (trimming != null && !trimming.finished()) {
                return null;
            }
            Batch b = archiveOverLimit();
            if (b.total() == 0) {
                return null;
            }
            trimming = b;
            return b.start();
        }
    }

    /** The batch that moves everything past the kept limit to the archive; its {@code total} is {@link #wouldArchive}. */
    Batch archiveOverLimit() {
        List<Long> starts = new ArrayList<>();
        for (Summary s : overLimit(summaries(), keptLimit(), NO_START)) {
            starts.add(s.start);
        }
        return batch(Batch.TRIM, starts);
    }

    private static final int SKIPPED = 2;
    private static final int DONE = 1;

    /** The one move of a trim batch: the charge is archived only if it is still unpinned, not archived and past the limit as it stands now; else it is skipped. */
    int archiveIfOver(long start) {
        synchronized (LOCK) {
            List<Summary> list = summaries();
            int at = find(list, start);
            if (at < 0 || list.get(at).archived || list.get(at).pinned) {
                return SKIPPED;
            }
            boolean over = false;
            for (Summary o : overLimit(list, keptLimit(), NO_START)) {
                over |= o.start == start;
            }
            if (!over) {
                return SKIPPED;
            }
            return archiveOne(list, at) ? DONE : 0;
        }
    }

    /** Fills peak, charge limit, unpacked size and the percentages' source for lines that lack them, once: a line with a trace and no size is read; every other is left (attack 45, O12, O15). */
    int fillOld() {
        synchronized (LOCK) {
            List<Summary> list = summaries();
            int n = 0;
            for (Summary s : list) {
                if (!s.traceKept || s.filled) {
                    continue;
                }
                File f = traceFile(s.start).isFile() ? traceFile(s.start) : archiveFile(s.start);
                if (!f.isFile()) {
                    continue;
                }
                Trace t = read(f);
                if (t.unreadable) {
                    continue;   // not read, so not filled: the next start tries again
                }
                s.unpackedBytes = t.size;
                s.filled = true;
                n++;
                if (!t.damaged) {
                    Summary x = summarise(t, s.reason);
                    s.peakKw = Double.isNaN(s.peakKw) ? x.peakKw : s.peakKw;
                    s.limitPct = Double.isNaN(s.limitPct) ? x.limitPct : s.limitPct;
                    s.carPct = x.carPct;
                }
            }
            if (n > 0) {
                save(list);
            }
            return n;
        }
    }

    /** Total bytes the charging folder uses, from the file sizes: nothing is read. */
    long diskBytes() {
        File[] files = dir.listFiles();
        if (files == null) {
            return 0;
        }
        long total = 0;
        for (File f : files) {
            total += f.isFile() ? f.length() : 0;
        }
        return total;
    }

    /** Size in bytes of one charge's file on disk (the plain trace, else the archive), or 0 when none. */
    long traceBytes(long start) {
        File f = traceFile(start).isFile() ? traceFile(start) : archiveFile(start);
        return f.isFile() ? f.length() : 0;
    }

    /* ------------------------------------------------------------------ at the next start */

    /** A summary for a trace with no readable header: the start comes from the file name, so the limit can age it. */
    private static Summary damagedSummary(long start) {
        Summary s = new Summary();
        s.start = start;
        s.reason = DAMAGED;
        return s;
    }

    /** The start in a trace file's name {@code t<start><suffix>}, or null for any other name. */
    private static Long startOf(String name, String suffix) {
        if (!name.startsWith("t") || !name.endsWith(suffix) || name.length() <= 1 + suffix.length()) {
            return null;
        }
        try {
            return Long.parseLong(name.substring(1, name.length() - suffix.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** What {@link #recover} found. */
    static final class Recovery {
        /** The open session to carry on, or null. */
        Session resume;
        final List<Summary> added = new ArrayList<>();
    }

    /**
     * Finishes what a kill left half done (O2): temporary files go, a delete with a marker is completed, and where a charge has both a plain and a
     * compressed file the index decides: archived and equal, the plain goes; archived and not equal, the plain stays and the charge is not archived;
     * not archived, the compressed one goes. A compressed file alone is an archive. True when the list changed.
     */
    private boolean finishHalfDone(File[] files, List<Summary> list) {
        boolean changed = false;
        Set<String> names = new HashSet<>();
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith("t") && (n.endsWith(".zct.part") || n.endsWith(".zct.gz.part"))) {
                f.delete();
                continue;
            }
            Long st = startOf(n, ".del");
            if (st != null) {
                int at = find(list, st);
                if (at >= 0) {
                    list.remove(at);
                }
                changed = true;   // saved without the charge, so the marker can go
                traceFile(st).delete();
                archiveFile(st).delete();
                continue;   // the marker stays until a save without the charge has gone round the backup
            }
            names.add(n);
        }
        for (Summary s : list) {
            File plain = traceFile(s.start);
            File gz = archiveFile(s.start);
            boolean hasPlain = names.contains(plain.getName()) && plain.isFile();
            boolean hasGz = names.contains(gz.getName()) && gz.isFile();
            byte[] packed = hasPlain && hasGz ? unzip(gz) : null;
            byte[] unpacked = hasPlain && hasGz ? plainBytes(plain) : null;
            if (hasPlain && hasGz && unpacked != null) {   // a file that cannot be read is never deleted (N4)
                if (s.archived && packed != null && Arrays.equals(packed, unpacked)) {
                    plain.delete();
                } else {
                    gz.delete();
                    if (s.archived) {
                        s.archived = false;
                        changed = true;
                    }
                }
            } else if (hasGz && !s.archived) {
                s.archived = true;
                s.pinned = false;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Run at the start of the process. Half-done moves are finished first. A trace with no summary gets one (X13), and only such a trace is parsed;
     * an open trace (no end row) is closed as {@link #ENDED_UNSEEN} at its last row, except the newest one when the car is still charging and its last
     * row is at most 30 minutes old in wall time: that session is resumed, with the wall-clock gap, never negative, as its next step. A compressed
     * trace with no summary is listed as archived.
     */
    Recovery recover(long wallNow, boolean stillCharging) {
        Recovery r = new Recovery();
        synchronized (LOCK) {
            File[] files = dir.listFiles();
            if (files == null) {
                return r;
            }
            List<Summary> list = summaries();
            boolean changed = finishHalfDone(files, list);
            files = dir.listFiles();
            if (files == null) {
                return r;
            }
            Set<Long> known = new HashSet<>();
            for (Summary s : list) {
                known.add(s.start);
            }
            Set<Long> plains = new HashSet<>();
            for (File f : files) {
                Long st = startOf(f.getName(), ".zct");
                if (st != null) {
                    plains.add(st);
                }
            }
            ChargeSessions.Pending pending = store == null ? null : store.pending();
            List<Trace> open = new ArrayList<>();
            for (File f : files) {
                String n = f.getName();
                boolean gz = n.endsWith(".zct.gz");
                Long st = startOf(n, gz ? ".zct.gz" : ".zct");
                if (st == null || known.contains(st) || gz && plains.contains(st)) {
                    continue;
                }
                Trace t = read(f);
                if (t.damaged) {
                    Summary d = damagedSummary(st);
                    d.archived = gz;
                    d = pending == null ? d : ChargeSessions.withPending(d, pending);   // every way in merges the pending figures (MF3)
                    list.add(d);
                    r.added.add(d);
                    known.add(st);
                } else if (!gz && t.reason == null) {
                    open.add(t);
                } else {
                    Summary s = summarise(t, t.reason == null ? ENDED_UNSEEN : t.reason);
                    s.archived = gz;
                    s.unpackedBytes = t.size;   // a charge closed here has its size too (N1)
                    s = pending == null ? s : ChargeSessions.withPending(s, pending);
                    list.add(s);
                    r.added.add(s);
                    known.add(st);
                }
            }
            Collections.sort(open, new Comparator<Trace>() {
                @Override
                public int compare(Trace a, Trace b) {
                    return Long.compare(a.start, b.start);
                }
            });
            for (int i = 0; i < open.size(); i++) {
                Trace t = open.get(i);
                long age = Math.max(0, wallNow - (t.start + t.lastMs()));
                boolean newest = i == open.size() - 1;
                if (newest && stillCharging && age <= Theme.CHARGE_RESUME_MS) {
                    r.resume = new Session(traceFile(t.start), t.start, t.lastMs(), age);
                    r.resume.points.addAll(t.points);
                    r.resume.closeOffCutRow();
                    continue;
                }
                Session s = new Session(traceFile(t.start), t.start, t.lastMs(), 0);
                s.closeOffCutRow();
                s.close(ENDED_UNSEEN);
                if (!known.contains(t.start)) {
                    Trace closed = read(traceFile(t.start));
                    Summary sum = summarise(closed, ENDED_UNSEEN);
                    sum.unpackedBytes = closed.unreadable ? Double.NaN : closed.size;
                    sum = pending == null ? sum : ChargeSessions.withPending(sum, pending);
                    list.add(sum);
                    r.added.add(sum);
                    known.add(t.start);
                }
            }
            if (changed || !r.added.isEmpty()) {
                boolean saved = saveAndTrim(list);
                if (saved && pending != null) {
                    for (Summary a : r.added) {
                        pending.clear(a.start);
                    }
                }
            }
        }
        return r;
    }
}
