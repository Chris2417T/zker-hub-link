package com.zkerhub.link.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-JVM tests for History by month, the archive list and the Charges kept setting (charging-page brief 20; DECISIONS T19-T28, CP7, CP8, CP31). The storage
 * under them is ChargeTests'; these run what the page adds: the months and their lines, the row figures, the moves a button starts, the question a lower
 * limit asks, and what is read for a row. Expected values are written out here.
 */
public final class ChargeHistoryTests {
    private static Path probe;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static final List<Path> temps = new ArrayList<>();
    private static final long START = 1_800_000_000_000L;
    private static final long DAY = 86_400_000L;
    private static final java.util.TimeZone UTC = java.util.TimeZone.getTimeZone("UTC");

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    public static void runAll(Path probeDir) throws Exception {
        probe = probeDir;
        passed = 0;
        failures.clear();
        run("T19 a row keeps its own provider whatever the saved names hold; none says Add provider", ChargeHistoryTests::provider);
        run("T20 an old line with no new fields makes a row of dashes, never a crash or a 0", ChargeHistoryTests::oldLine);
        run("T21 the limit: a lower one asks with the count and stores nothing; yes stores and archives; Unlimited and a higher one store at once", ChargeHistoryTests::limit);
        run("T22 a kill after the compressed file is verified: the plain file stays and the charge is listed once", ChargeHistoryTests::killed);
        run("T23 restore a month: back in History, pinned, and a lower limit leaves it", ChargeHistoryTests::restored);
        run("T24 a damaged archive: the row has no chart, the restore is refused and nothing is deleted", ChargeHistoryTests::damaged);
        run("T25 delete from History and from the archive: both files and the line go", ChargeHistoryTests::deleted);
        run("T26 a month's button never moves the running charge", ChargeHistoryTests::running);
        run("T27 0, 1, 3, 90 and 1000 charges: the page model reads no trace; a chart is read only when asked", ChargeHistoryTests::many);
        run("T28 month edges, the year change and a change of zone; the lines of an open and a closed month", ChargeHistoryTests::months);
        run("T32 CP41: the efficiency cell is the header average's green with a figure and the page ink without", ChargeHistoryTests::efficiencyInk);
        run("T31 the columns of a row at 1600 dp and the widest texts", ChargeHistoryTests::fit);
        run("the page: charts only for rows on show, work off the main thread, the archive and delete in the source", ChargeHistoryTests::source);
        for (Path t : temps) {
            deleteTree(t.toFile());
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " history cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   history " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL history " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    private static String flat(String cls) throws Exception {
        String s = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + cls + ".java")), StandardCharsets.UTF_8);
        return s.replaceAll("//[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("\\s+", "");
    }

    private static File temp() throws Exception {
        Path p = Files.createTempDirectory("charge-history-test");
        temps.add(p);
        return p.toFile();
    }

    /** A stored charge with a real trace of six readings; recorded in the log. */
    private static ChargeLog.Summary stored(ChargeLog log, long start) {
        ChargeLog.Session x = log.open(start, "DC", false, 100.0, "typed");
        for (int i = 0; i < 6; i++) {
            x.add(i * 5000L, 400, 100, 40 + i, 20 + i * 0.1, 80);
        }
        x.close("FINISHED");
        ChargeLog.Summary s = ChargeLog.summarise(log.read(log.traceFile(start)), "FINISHED");
        check(log.record(s), "recorded");
        return s;
    }

    private static ChargeLog.Summary figures(long start) {
        ChargeLog.Summary s = new ChargeLog.Summary();
        s.start = start;
        s.durationMs = 600_000;
        s.plug = "DC";
        s.carKwh = 20;
        s.traceKept = false;
        return s;
    }

    private static ChargeLog.Summary find(ChargeLog log, long start) {
        for (ChargeLog.Summary s : log.summaries()) {
            if (s.start == start) {
                return s;
            }
        }
        return null;
    }

    private static void finish(ChargeLog.Batch b) throws Exception {
        for (int i = 0; i < 500 && !b.finished(); i++) {
            Thread.sleep(10);
        }
        check(b.finished(), "the batch ended");
    }

    /* ------------------------------------------------------------------ cases */

    private static void provider() {
        ChargeLog.Summary s = figures(START);
        s.provider = "Shell Recharge";
        eq("Shell Recharge", ChargeHistory.row(s, 100, UTC).provider);
        eq("", ChargeHistory.row(figures(START), 100, UTC).provider);
    }

    private static void oldLine() {
        ChargeLog.Summary s = new ChargeLog.Summary();
        s.start = START;
        ChargeHistory.RowText r = ChargeHistory.row(s, Double.NaN, UTC);
        eq("–", r.energy[0]);
        eq("–", r.battery[0]);
        eq("–", r.peak[0]);
        eq("–", r.efficiency[0]);
        eq("–", r.trip[0]);
        eq("not recorded", r.tripNote);
        eq("0 min", String.join("", r.time[0], " ", r.time[1]));
        eq("15 Dec, 17:45", ChargeHistory.when(1_797_356_700_000L, UTC));
    }

    private static void efficiencyInk() {
        Theme.apply(true, 100);
        ChargeLog.Summary bare = new ChargeLog.Summary();
        bare.start = START;
        check(ChargeHistory.efficiencyInk(ChargeHistory.row(bare, Double.NaN, UTC)) == Theme.pageInk, "no figure keeps the page ink");
        ChargeLog.Summary withPct = figures(START);
        withPct.carKwh = 59.3;
        withPct.carLow = 57.7;
        withPct.carHigh = 59.7;
        withPct.startPct = 30;
        withPct.endPct = 83;
        withPct.chargerKwh = 60.8;
        withPct.capacity = 100;
        ChargeHistory.RowText r = ChargeHistory.row(withPct, Double.NaN, UTC);
        check(!"–".equals(r.efficiency[0]), "the sample row has an efficiency");
        check(ChargeHistory.efficiencyInk(r) == Theme.osmGreen && Theme.osmGreen != Theme.pageInk, "a figure takes osmGreen");
    }

    private static void limit() throws Exception {
        ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
        ChargeStore.Prefs store = new ChargeStore.Prefs(mem);
        File dir = temp();
        ChargeLog log = new ChargeLog(dir, store);
        List<ChargeLog.Summary> list = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            list.add(figures(START + i * DAY));
        }
        check(log.save(list), "saved");
        eq(90, store.keptLimit());
        eq(90, store.keptLimit());
        eq(70, ChargeSettings.choose(store, log, 30));
        eq(90, store.keptLimit());
        eq(0, log.reads());
        eq("Change to 30? This moves 70 older charges to the archive. You can restore them.", ChargeHistory.keepQuestion(30, 70));
        eq("Change to 30? This moves 1 older charge to the archive. You can restore them.", ChargeHistory.keepQuestion(30, 1));
        ChargeLog.Batch b = ChargeSettings.confirm(store, log, 30);
        check(b != null, "a batch starts");
        finish(b);
        eq(30, store.keptLimit());
        eq(70, b.done());
        eq(30, ChargeSessions.history(log.summaries()).size());
        eq(70, ChargeSessions.archived(log.summaries()).size());
        eq(ChargeSettings.STORED, ChargeSettings.choose(store, log, Theme.CHARGE_KEEP_UNLIMITED));
        eq(Theme.CHARGE_KEEP_UNLIMITED, store.keptLimit());
        eq(ChargeSettings.STORED, ChargeSettings.choose(store, log, 365));
        eq(365, store.keptLimit());
        eq(30, ChargeSessions.history(log.summaries()).size());
        eq("Unlimited", ChargeSettings.keepName(0));
        check(ChargeSettings.UNLIMITED_NOTE.contains("3 KB") && ChargeSettings.KEEP_SUB.length() <= Theme.LABEL_MAX_CHARS, "the drawn words");
    }

    private static void killed() throws Exception {
        ChargeLog log = new ChargeLog(temp());
        ChargeLog.Summary s = stored(log, START);
        log.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-verified")) {
                    throw new IllegalStateException("killed");
                }
            }
        };
        try {
            log.batch(ChargeLog.Batch.ARCHIVE, java.util.Collections.singletonList(s.start)).run();
        } catch (IllegalStateException expected) {
            // the process died here
        }
        log.hook = null;
        check(log.traceFile(START).isFile(), "the plain file stays");
        ChargeLog fresh = new ChargeLog(log.traceFile(START).getParentFile());
        List<ChargeLog.Summary> all = fresh.summaries();
        eq(1, ChargeText.months(ChargeSessions.history(all), UTC, 100).get(0).count());
        eq(0, ChargeSessions.archived(all).size());
    }

    private static void restored() throws Exception {
        ChargeLog log = new ChargeLog(temp());
        List<Long> starts = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            starts.add(stored(log, START + i * 1000L).start);
        }
        ChargeLog.Batch a = log.batch(ChargeLog.Batch.ARCHIVE, starts);
        a.run();
        eq(3, a.done());
        eq(3, ChargeSessions.archived(log.summaries()).size());
        ChargeLog.Batch r = log.batch(ChargeLog.Batch.RESTORE, starts);
        r.run();
        eq(3, r.done());
        for (long st : starts) {
            check(!find(log, st).archived && find(log, st).pinned && log.traceFile(st).isFile() && !log.archiveFile(st).exists(), "back in History, pinned, plain file back");
        }
        ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
        ChargeStore.Prefs store = new ChargeStore.Prefs(mem);
        store.setKeptLimit(30);
        eq(0, new ChargeLog(log.traceFile(START).getParentFile(), store).wouldArchive(30));
    }

    private static void damaged() throws Exception {
        ChargeLog log = new ChargeLog(temp());
        ChargeLog.Summary s = stored(log, START);
        check(log.archive(START), "archived");
        Files.write(log.archiveFile(START).toPath(), new byte[] {1, 2, 3});
        check(new ChargeHistory.Minis(log).of(find(log, START)) == null, "no chart for an archive that cannot be read");
        check(find(log, START).start == s.start, "the figures stay");
        ChargeLog.Batch r = log.batch(ChargeLog.Batch.RESTORE, java.util.Collections.singletonList(START));
        r.run();
        eq(1, r.failed());
        check(log.archiveFile(START).isFile() && find(log, START).archived, "refused, nothing deleted");
    }

    private static void deleted() throws Exception {
        ChargeLog log = new ChargeLog(temp());
        stored(log, START);
        stored(log, START + 1000);
        check(log.archive(START + 1000), "archived");
        log.batch(ChargeLog.Batch.DELETE, java.util.Collections.singletonList(START)).run();
        log.batch(ChargeLog.Batch.DELETE, java.util.Collections.singletonList(START + 1000)).run();
        check(find(log, START) == null && find(log, START + 1000) == null, "the lines are gone");
        check(!log.traceFile(START).exists() && !log.archiveFile(START + 1000).exists(), "and the files");
    }

    private static void running() {
        List<ChargeLog.Summary> month = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            month.add(figures(START + i * 1000L));
        }
        List<Long> starts = ChargeHistory.starts(month, START + 2000L);
        eq(3, starts.size());
        check(!starts.contains(START + 2000L), "the running charge is left out");
        eq(4, ChargeHistory.starts(month, 0).size());
    }

    private static void many() throws Exception {
        check(flat("ChargeLog").contains("for(Longstart:starts){giveWay();"), "a batch lets the page and the tracker in between two charges");
        for (int n : new int[] {0, 1, 3, 90, 1000}) {
            ChargeLog log = new ChargeLog(temp());
            List<ChargeLog.Summary> list = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                ChargeLog.Summary s = figures(START + i * DAY);
                s.traceKept = true;
                list.add(s);
            }
            check(log.save(list), "saved");
            long t0 = System.nanoTime();
            List<ChargeLog.Summary> all = log.summaries();
            ChargeHistory.Overview o = ChargeHistory.overview(all, 100);
            List<ChargeText.Month> months = ChargeText.months(ChargeSessions.history(all), UTC, 100);
            check((System.nanoTime() - t0) / 1_000_000 < 3000, "the model of " + n + " charges is quick");
            eq(n, o.count);
            eq(n == 0 ? 0 : 1, Math.min(1, months.size()));
            int sum = 0;
            for (ChargeText.Month m : months) {
                sum += m.count();
            }
            eq(n, sum);
            eq(0, log.reads());
            ChargeHistory.Minis minis = new ChargeHistory.Minis(log);
            int shown = Math.min(n, 8);
            for (int i = 0; i < shown; i++) {
                minis.of(all.get(i));
                minis.of(all.get(i));
            }
            eq(shown, log.reads());
        }
    }

    private static void months() {
        // 31 Dec 23:59 and 1 Jan 00:00 UTC: two months of two years; a zone 13 h ahead puts both in January
        long dec = 1_798_761_540_000L;
        List<ChargeLog.Summary> list = new ArrayList<>();
        list.add(figures(dec));
        list.add(figures(dec + 60_000));
        list.add(figures(dec - 40 * DAY));
        List<ChargeText.Month> utc = ChargeText.months(list, UTC, 100);
        eq(3, utc.size());
        eq("January 2027", ChargeHistory.monthName(utc.get(0)));
        eq("December 2026", ChargeHistory.monthName(utc.get(1)));
        eq("November 2026", ChargeHistory.monthName(utc.get(2)));
        List<ChargeText.Month> nz = ChargeText.months(list, java.util.TimeZone.getTimeZone("Pacific/Auckland"), 100);
        eq(2, nz.size());
        eq(2, nz.get(0).count());
        eq("1 charge", ChargeHistory.count(1));
        eq("2 charges", ChargeHistory.monthLine(nz.get(0), true, true));
        ChargeText.Month m = utc.get(1);
        eq("1 charge · 20.0 kWh · 10 min", ChargeHistory.monthLine(m, false, true));
        eq("1 charge", ChargeHistory.monthLine(m, true, true));
    }

    private static void fit() {
        for (boolean night : new boolean[] {true, false}) {
            Theme.apply(night, 100);
            int fixed = 0;
            for (int w : Theme.CHARGE_HIST_COLS) {
                fixed += w + Theme.CHARGE_HIST_GAP_DP;
            }
            fixed += 3 * (Theme.APP_TOUCH_DP + Theme.CHARGE_HIST_GAP_DP) + 2 * Theme.SPACE_L_DP + 2 * Theme.CARD_BORDER_DP + 2 * Theme.PAGE_PAD_DP;
            check(1600 - fixed >= Theme.CHARGE_HIST_MINI_MIN_DP, "the power chart keeps " + (1600 - fixed) + " dp");
            int[] wide = {TextWidth.dp("999.9", Theme.TEXT_PRIMARY_SP, Theme.PERCENT) + Theme.SPACE_XS_DP + TextWidth.dp("kWh", Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT),
                TextWidth.dp("100 → 100 %", Theme.TEXT_PRIMARY_SP, Theme.PERCENT), TextWidth.dp("999.9", Theme.TEXT_PRIMARY_SP, Theme.PERCENT) + Theme.SPACE_XS_DP + TextWidth.dp("kW", Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT),
                TextWidth.dp("10 h 59 min", Theme.TEXT_PRIMARY_SP, Theme.PERCENT), TextWidth.dp("100.0 %", Theme.TEXT_PRIMARY_SP, Theme.PERCENT),
                TextWidth.dp("≈ 999 km", Theme.TEXT_PRIMARY_SP, Theme.PERCENT)};
            for (int i = 0; i < wide.length; i++) {
                check(wide[i] <= Theme.CHARGE_HIST_COLS[i + 1], "column " + (i + 1) + " holds its widest text: " + wide[i] + " of " + Theme.CHARGE_HIST_COLS[i + 1]);
            }
            int when = TextWidth.dp("30 Dec, 23:59", Theme.TEXT_PRIMARY_SP, Theme.PERCENT) + Theme.SPACE_S_DP + TextWidth.dp("DC", Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT) + 2 * Theme.SPACE_S_DP;
            check(when <= Theme.CHARGE_HIST_COLS[0], "date and badge fit: " + when);
            check(TextWidth.dp("abcdefghijklmnopqrstuvwx", Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT) <= Theme.CHARGE_HIST_COLS[0], "24 characters of provider");
            String line = ChargeHistory.monthLine(monthOf(99), false, true);
            check(TextWidth.dp(line, Theme.TEXT_SECONDARY_SP, Theme.PERCENT) < 1600 - 2 * Theme.PAGE_PAD_DP - 300 - TextWidth.dp("September 2026", Theme.TEXT_PRIMARY_SP, Theme.PERCENT), "a month of 99 charges: " + line);
            int tiles = (1600 - 2 * Theme.PAGE_PAD_DP - 3 * Theme.SPACE_S_DP) / 4 - 2 * Theme.SPACE_M_DP;
            check(TextWidth.dp("1120.4 kWh", Theme.TEXT_TITLE_SP, Theme.PERCENT) <= tiles && TextWidth.dp("999 h 59 min", Theme.TEXT_TITLE_SP, Theme.PERCENT) <= tiles, "the totals fit their tiles");
            int rows = Theme.PAGE_PAD_DP * 2 + Theme.APP_TOUCH_DP + 2 * Theme.SPACE_S_DP + 96 + 3 * Theme.CHARGE_HIST_MONTH_H_DP + 2 * Theme.CHARGE_HIST_ROW_H_DP;
            check(rows <= 849, "the tiles, the bar, three months and two rows stand in 849 dp: " + rows);
        }
    }

    private static ChargeText.Month monthOf(int n) {
        ChargeText.Month m = new ChargeText.Month(2026, 9);
        for (int i = 0; i < n; i++) {
            ChargeLog.Summary s = figures(START + i);
            s.durationMs = 3_600_000L * 10;
            s.carKwh = 99.9;
            m.charges.add(s);
            m.durationMs += s.durationMs;
        }
        m.avgEfficiencyPct = 99.9;
        return m;
    }

    private static void source() throws Exception {
        String page = flat("ChargeHistoryPage");
        eq(3, page.split("minis\\.of\\(", -1).length);
        String pass = page.substring(page.indexOf("privatevoidloadVisible()"));
        check(pass.contains("getLocationOnScreen(") && pass.contains("minis.of(s.summary)"), "a chart is read when its row is visible");
        check(!page.substring(0, page.indexOf("privatevoidloadVisible()")).contains("log.readTrace("), "no trace is read while the rows are built");
        check(page.contains("log.batch(op,starts).start()") && !page.contains("log.archive(") && !page.contains("log.delete(") && !page.contains("log.restore("), "archive, restore and delete run as batches off the main thread");
        check(page.contains("ChargeHistory.starts(m.charges,live)"), "a month's button leaves the running charge");
        check(page.contains("cell(t.efficiency,t.efficiencyNote,ChargeHistory.efficiencyInk(t))"), "the row's efficiency cell takes efficiencyInk");
        String act = flat("ChargeActivity");
        check(act.contains("hist.poll()") && act.contains("hist.closeArchive()"), "the page is made again when a batch ends; Back leaves the archive first");
        String set = flat("ChargeSettings");
        check(set.contains("log.archiveOverLimit()") && set.contains("log.wouldArchive(option)") && set.contains("rows.add(keptCard());"), "the setting asks with the count, then archives");
    }
}
