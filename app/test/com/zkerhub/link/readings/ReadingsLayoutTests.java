package com.zkerhub.link.readings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Car readings layout (U28, U28a, U28b; refuter-30 J1 to J14). The home is a fixed bar over a run column and a right side whose
 * Readings card scrolls inside; the steps list is a grid of tiles under a fixed bar; the step page has a fixed bar with its actions
 * over three columns (30/36/34) that scroll each on their own; the QR screen has no bar. The numbers (column widths, weights, the
 * grid order, which results group goes in which column, the QR side) are pure functions; the activity is not on the JVM, so its
 * wiring is pinned from the source. How it looks and fits (1600x849 and 1600x697 dp) needs the car or an emulator (C1 to C9).
 */
final class ReadingsLayoutTests {
    private ReadingsLayoutTests() {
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

    static void runAll(Path probeDir) throws IOException {
        homeLayout();
        gridOrder();
        resultColumns();
        stepWeights();
        qrSide();
        tokens();
        textFit();
        homeSource(probeDir);
        stepsSource(probeDir);
        stepSource(probeDir);
        qrSource(probeDir);
        qrWiringSource(probeDir);
        boardSource(probeDir);
    }

    /* ------------------------------------------------------------------ pure */

    /** J2: the run column is 440 dp, the right side 1096, the Readings card keeps its least height at both car heights; narrow is one column. */
    static void homeLayout() {
        for (int h : new int[] {849, 697}) {
            int[] l = ReadingsLook.homeLayout(1600, h);
            eq(2, l[0]);
            eq(440, l[1]);
            eq(1096, l[2]);
            eq(h - 76 - 48 - 16, l[3]);
            check(l[4] >= ReadingsLook.RESULTS_MIN_HEIGHT_DP, "the Readings card keeps " + ReadingsLook.RESULTS_MIN_HEIGHT_DP + " dp at " + h + ": " + l[4]);
            check(l[1] + 16 + l[2] == 1600 - 48, "the two sides and the gutter fill the window");
        }
        eq(709, ReadingsLook.homeLayout(1600, 849)[3]);
        eq(557, ReadingsLook.homeLayout(1600, 697)[3]);
        eq(1200, ReadingsLook.HOME_WIDE_MIN_DP);
        for (int w : new int[] {1199, 1000, 800, 0}) {
            int[] n = ReadingsLook.homeLayout(w, 849);
            eq(1, n[0]);
            eq(n[1], n[2]);
            eq(160, n[4]);
        }
        eq(2, ReadingsLook.homeLayout(1200, 849)[0]);
        eq(1, ReadingsLook.stepsColumns(1199));
        eq(2, ReadingsLook.stepsColumns(1200));
    }

    /** J3, J7: the order the cells are filled in: the 8 watch tiles 4 x 2 row by row, the 10 steps 2 x 5 down the first column first. */
    static void gridOrder() {
        eq("[0, 1, 2, 3, 4, 5, 6, 7]", Arrays.toString(ReadingsLook.gridOrder(8, 4, false)));
        eq("[0, 5, 1, 6, 2, 7, 3, 8, 4, 9]", Arrays.toString(ReadingsLook.gridOrder(10, 2, true)));
        eq("[0, 1, 2, 3, 4, 5, 6, 7, 8, 9]", Arrays.toString(ReadingsLook.gridOrder(10, 1, true)));
        eq("[0, 1, 2, 3, 4, -1]", Arrays.toString(ReadingsLook.gridOrder(5, 3, false)));
        eq("[]", Arrays.toString(ReadingsLook.gridOrder(0, 2, true)));
        // every tile is in the order once
        for (boolean major : new boolean[] {false, true}) {
            for (int count = 1; count <= 12; count++) {
                for (int columns = 1; columns <= 4; columns++) {
                    int seen = 0;
                    boolean[] once = new boolean[count];
                    for (int i : ReadingsLook.gridOrder(count, columns, major)) {
                        if (i >= 0) {
                            check(!once[i], "tile " + i + " twice");
                            once[i] = true;
                            seen++;
                        }
                    }
                    eq(count, seen);
                }
            }
        }
        // the watch tiles are the nine background steps, in the steps' own order
        List<String> ids = new ArrayList<>();
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            if (GuidedSession.allowsBackgroundWatch(s)) {
                ids.add(s.id);
            }
        }
        eq(11, ids.size());
        eq(13, GuidedSession.STEPS.size());
    }

    /** J5: whole groups, each to the shortest column so far (the first on a tie), the order kept in each column. */
    static void resultColumns() {
        eq("[]", Arrays.toString(ReadingsLook.resultColumns(new int[0], 2)));
        eq("[0]", Arrays.toString(ReadingsLook.resultColumns(new int[] {5}, 2)));
        eq("[0, 1, 0]", Arrays.toString(ReadingsLook.resultColumns(new int[] {5, 5, 5}, 2)));
        eq("[0, 1, 1, 1]", Arrays.toString(ReadingsLook.resultColumns(new int[] {10, 3, 3, 3}, 2)));
        eq("[0, 1, 1, 1, 1]", Arrays.toString(ReadingsLook.resultColumns(new int[] {200, 4, 4, 4, 4}, 2)));
        eq("[0, 0, 0]", Arrays.toString(ReadingsLook.resultColumns(new int[] {3, 3, 3}, 1)));
        eq(3, ReadingsLook.groupWeight(1));
        int[] fourteen = new int[14];
        Arrays.fill(fourteen, 6);
        int[] at = ReadingsLook.resultColumns(fourteen, 2);
        int zero = 0;
        for (int a : at) {
            zero += a == 0 ? 1 : 0;
        }
        eq(7, zero);
        // a group never splits: one column per group, and the columns' order is the groups' order
        int[] mixed = {7, 2, 9, 1, 4, 4, 8};
        int[] where = ReadingsLook.resultColumns(mixed, 2);
        int[] height = new int[2];
        for (int g = 0; g < mixed.length; g++) {
            check(where[g] == (height[0] <= height[1] ? 0 : 1), "group " + g + " goes to the shortest column");
            height[where[g]] += mixed[g];
        }
    }

    /** J11: the weights, wide, wide at a large font, and (U28b 4) below the wide width. Each sums to 100. */
    static void stepWeights() {
        for (float font : new float[] {0.85f, 1.0f, 1.1f, 1.24f}) {
            eq(Arrays.toString(new int[] {30, 36, 34}), Arrays.toString(ReadingsLook.stepWeights(font, 1600)));
            eq(Arrays.toString(new int[] {30, 36, 34}), Arrays.toString(ReadingsLook.stepWeights(font, 1200)));
        }
        for (float font : new float[] {1.25f, 1.3f, 1.5f, 2.0f}) {
            eq(Arrays.toString(new int[] {30, 70, 0}), Arrays.toString(ReadingsLook.stepWeights(font, 1600)));
        }
        eq(Arrays.toString(new int[] {66, 0, 34}), Arrays.toString(ReadingsLook.stepWeights(1.0f, 1199)));
        eq(Arrays.toString(new int[] {66, 0, 34}), Arrays.toString(ReadingsLook.stepWeights(1.0f, 900)));
        eq(Arrays.toString(new int[] {100, 0, 0}), Arrays.toString(ReadingsLook.stepWeights(1.3f, 1199)));
        for (float font : new float[] {1.0f, 1.3f}) {
            for (int width : new int[] {1600, 1199}) {
                int sum = 0;
                for (int w : ReadingsLook.stepWeights(font, width)) {
                    sum += w;
                }
                eq(100, sum);
            }
        }
    }

    /** J13: the code is as high as the window body and no wider than leaves the 480 dp panel and the gaps. */
    static void qrSide() {
        eq(801, ReadingsLook.qrSide(1600, 801));
        eq(Math.min(801, 1600 - 48 - 480 - 24), ReadingsLook.qrSide(1600, 801));
        eq(649, ReadingsLook.qrSide(1600, 649));
        eq(1048, ReadingsLook.qrSide(1600, 2000));
        eq(448, ReadingsLook.qrSide(1000, 800));
        eq(480, ReadingsLook.QR_PANEL_MIN_DP);
        eq(4, ReadingsLook.QR_BORDER_MODULES);
    }

    /** J14: the new layout tokens and their values (the _DP ones are also pinned in OneLookTests). */
    static void tokens() {
        eq(440, ReadingsLook.HOME_RUN_COLUMN_DP);
        eq(4, ReadingsLook.WATCH_TILE_COLUMNS);
        eq(2, ReadingsLook.RESULT_COLUMNS);
        eq(2, ReadingsLook.STEPS_GRID_COLUMNS);
        eq(1, ReadingsLook.STEPS_GRID_COLUMNS_NARROW);
        eq(88, ReadingsLook.STEP_TILE_HEIGHT_DP);
        eq(2, ReadingsLook.TAP_GRID_COLUMNS);
        eq(2, ReadingsLook.PICKER_GRID_COLUMNS);
        eq(24, ReadingsLook.CANCEL_GAP_DP);
        eq(30, ReadingsLook.STEP_LEFT_PCT);
        eq(36, ReadingsLook.STEP_MIDDLE_PCT);
        eq(34, ReadingsLook.STEP_RIGHT_PCT);
    }

    /** A generous width of a text, in dp: every character 0.55 em wide, at the text size. */
    private static int width(String text, int sp) {
        return (int) Math.ceil(text.length() * 0.55 * sp);
    }

    private static int lines(String text, int sp, int box) {
        int lines = 1;
        int used = 0;
        for (String word : text.split(" ")) {
            int w = width(word, sp);
            int space = width(" ", sp);
            if (used > 0 && used + space + w > box) {
                lines++;
                used = 0;
            }
            used += (used > 0 ? space : 0) + w;
        }
        return lines;
    }

    /**
     * J12: the texts fit their cells on a generous estimate (not a measured font): a watch title in a tile and a step title in a step
     * tile at most two lines, "✓ 30 min" in a chip and the longest tap label in a tap cell at most two.
     */
    static void textFit() {
        int pad = 2 * ReadingsLook.SPACE_L_DP;
        int right = ReadingsLook.homeLayout(1600, 849)[2];
        int watchCell = (right - pad - 3 * ReadingsLook.TARGET_GAP_DP) / ReadingsLook.WATCH_TILE_COLUMNS - pad;
        int stepCell = (1600 - 2 * ReadingsLook.PAGE_PAD_DP - ReadingsLook.TARGET_GAP_DP) / ReadingsLook.STEPS_GRID_COLUMNS - pad;
        int a = (1600 - 2 * ReadingsLook.PAGE_PAD_DP - 2 * ReadingsLook.SPACE_L_DP) * ReadingsLook.STEP_LEFT_PCT / 100;
        int b = (1600 - 2 * ReadingsLook.PAGE_PAD_DP - 2 * ReadingsLook.SPACE_L_DP) * ReadingsLook.STEP_MIDDLE_PCT / 100;
        int chipCell = (a - ReadingsLook.TARGET_GAP_DP) / ReadingsLook.PICKER_GRID_COLUMNS - 2 * ReadingsLook.BUTTON_PAD_DP;
        int tapCell = (b - ReadingsLook.TARGET_GAP_DP) / ReadingsLook.TAP_GRID_COLUMNS - 2 * ReadingsLook.BUTTON_PAD_DP;
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            GuidedSession.Step s = GuidedSession.STEPS.get(i);
            if (GuidedSession.allowsBackgroundWatch(s)) {
                check(lines(s.title, ReadingsLook.TEXT_PRIMARY_SP, watchCell) <= 2, "watch tile fits two lines: " + s.title);
            }
            check(lines((i + 1) + ". " + s.title, ReadingsLook.TEXT_PRIMARY_SP, stepCell) <= 2, "step tile fits two lines: " + s.title);
        }
        for (Long ms : GuidedSession.WATCH_LENGTHS_MS) {
            check(lines("✓ " + (ms / 60_000) + " min", ReadingsLook.TEXT_PRIMARY_SP, chipCell) == 1, "chip on one line: " + ms);
        }
        List<String> labels = new ArrayList<>(GuidedSession.DRIVE_TAPS);
        labels.addAll(GuidedSession.REGEN_TAPS);
        labels.addAll(NavSweep.MARKS);
        for (String label : labels) {
            check(lines(label, ReadingsLook.TEXT_PRIMARY_SP, tapCell) <= 2, "tap cell fits two lines: " + label);
        }
        // the estimate does bite: one more long word does not fit
        check(lines("Regen setting changed Regen setting changed Regen setting changed", ReadingsLook.TEXT_PRIMARY_SP, tapCell) > 2, "the estimate counts lines");
    }

    /* ------------------------------------------------------------------ source */

    private static String code(Path p) throws IOException {
        String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        s = s.replaceAll("(?s)/\\*.*?\\*/", " ");
        return s.replaceAll("(?m)//.*$", " ");
    }

    private static String between(String s, String from, String to) {
        int a = s.indexOf(from);
        int b = s.indexOf(to, a + 1);
        check(a >= 0 && b > a, "found in source: " + from);
        return s.substring(a, b);
    }

    private static int count(String s, String part) {
        int n = 0;
        for (int at = s.indexOf(part); at >= 0; at = s.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    /** The names root.addView( is called with in a piece of flat source. */
    private static List<String> rootChildren(String flat) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("root\\.addView\\((\\w+)").matcher(flat);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /** J1, J6, J10 for the home. Empty means fine. */
    static String homeIssues(String code) {
        String flat = code.replaceAll("\\s+", "");
        String home = between(flat, "privatevoidshowHome(){", "privateLinearLayouttopBar(){");
        String wide = between(home, "if(wide){", "}else{");
        StringBuilder issues = new StringBuilder();
        if (!home.contains("scrolling(false);") || home.contains("scrolling(true);")) {
            issues.append("the home page does not scroll as a whole; ");
        }
        if (!home.contains("ReadingsLook.homeLayout(widthDp(),heightDp())")) {
            issues.append("the layout comes from the window in dp; ");
        }
        // one scrolling run column on the left, the Readings card the only scroll on the right
        if (count(wide, "newScrollView(this)") != 2 || !wide.contains("run.addView(runContent);") || !wide.contains("inner.addView(results);")
                || !wide.contains("readings.addView(inner,")) {
            issues.append("a run column that scrolls and a Readings card that scrolls inside, nothing else; ");
        }
        if (!wide.contains("body.addView(run,newLinearLayout.LayoutParams(dp(layout[ReadingsLook.HOME_RUN_AT]),-1));")) {
            issues.append("the run column has the layout's width; ");
        }
        if (wide.indexOf("right.addView(watches);") < 0 || wide.indexOf("right.addView(watches);") > wide.indexOf("right.addView(readings,")) {
            issues.append("Watches over the Readings card on the right; ");
        }
        // the bar and the body are the only children of root
        for (String child : rootChildren(home)) {
            if (!child.equals("bar") && !child.equals("body")) {
                issues.append("root holds ").append(child).append("; ");
            }
        }
        if (!home.contains("root.addView(bar,barParams());")) {
            issues.append("the fixed bar is the first child of root; ");
        }
        // the run column: Before you start, Checks, then the metrics log at its foot (settings-tidy R5)
        String run = between(wide, "runContent.setOrientation", "run.addView(runContent);");
        int b = run.indexOf("runContent.addView(before);");
        int c = run.indexOf("runContent.addView(checks,");
        int m = run.indexOf("runContent.addView(metrics,");
        if (b < 0 || c < b || m < c) {
            issues.append("the run column is Before you start, Checks, the metrics log; ");
        }
        if (!home.contains("MetricsLog.text()")) {
            issues.append("the metrics log is shown; ");
        }
        // Send to phone is in the bar; the status line and Clear capture are in the Readings header (R3, R4)
        String bar = between(home, "LinearLayoutbar=topBar();", "root.addView(bar,");
        if (!bar.contains("button(\"Sendtophone\"") || !bar.contains("button(\"Summary\"") || !bar.contains("button(\"Full\"")
                || !bar.contains("showQr(Capture.Profile.SUMMARY,false)") || !bar.contains("showQr(Capture.Profile.FULL,false)")) {
            issues.append("Send to phone is in the bar; ");
        }
        if (!home.contains("head.addView(statusView,") || !home.contains("head.addView(clearButton,")) {
            issues.append("the status line and Clear capture are in the Readings header; ");
        }
        String checksBlock = between(home, "LinearLayoutchecks=card(\"Checks\");", "LinearLayoutbefore=card(null);");
        for (String label : new String[] {"\"Runallchecks\"", "\"Morechecks›\"", "\"Cameradetails\"", "\"Allsteps\""}) {
            if (!checksBlock.contains(label)) {
                issues.append("Checks has ").append(label).append("; ");
            }
        }
        if (!home.contains("grid(tiles,ReadingsLook.WATCH_TILE_COLUMNS,false)")) {
            issues.append("the Watches tiles are a grid of 4 columns, row by row; ");
        }
        if (!home.contains("results.setOrientation(LinearLayout.HORIZONTAL);") || !home.contains("results.setMinimumHeight(dp(ReadingsLook.RESULTS_MIN_HEIGHT_DP));")) {
            issues.append("the results area holds its columns and keeps its least height; ");
        }
        // narrow: one scrolling body, the same order
        String narrow = between(home, "}else{", "renderBoard();");
        if (count(narrow, "newScrollView(this)") != 1 || narrow.indexOf("content.addView(before);") < 0
                || narrow.indexOf("content.addView(checks,") < narrow.indexOf("content.addView(before);")
                || narrow.indexOf("content.addView(watches,") < narrow.indexOf("content.addView(checks,")
                || narrow.indexOf("content.addView(readings,") < narrow.indexOf("content.addView(watches,")
                || narrow.indexOf("content.addView(metrics,") < narrow.indexOf("content.addView(readings,")) {
            issues.append("below the wide width one body scrolls, in the same order; ");
        }
        if (!home.endsWith("renderBoard();}") && !home.contains("renderBoard();")) {
            issues.append("the readings are drawn; ");
        }
        return issues.toString();
    }

    static void homeSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        eq("", homeIssues(main));
        // plants: each fails
        check(!homeIssues(main.replace("private void showHome() {\n        screen = SCREEN_HOME;\n        guided.clearLate();\n        stopQr();\n        scrolling(false);",
                "private void showHome() {\n        screen = SCREEN_HOME;\n        guided.clearLate();\n        stopQr();\n        scrolling(true);")).isEmpty(), "J1 plant: scrolling(true)");
        check(!homeIssues(main.replace("right.addView(watches);", "ScrollView extra = new ScrollView(this);\n            extra.addView(watches);\n            right.addView(extra);")).isEmpty(),
                "J1 plant: the Watches card in a scroll too");
        check(!homeIssues(main.replace("inner.addView(results);", "right.addView(results);")).isEmpty(), "J1 plant: no scroll in the Readings card");
        check(!homeIssues(main.replace("root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));\n        } else {",
                "root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));\n            root.addView(checks);\n        } else {")).isEmpty(), "J10 plant: a card in root");
        check(!homeIssues(main.replace("            runContent.addView(metrics, below());\n", "")).isEmpty(), "J6 plant: the metrics log deleted from the run column");
        check(!homeIssues(main.replace("            runContent.addView(metrics, below());\n", "")
                .replace("            right.addView(watches);\n", "            right.addView(watches);\n            right.addView(metrics, below());\n")).isEmpty(),
                "J6 plant: the metrics log moved off the run column");
        check(!homeIssues(main.replace("grid(tiles, ReadingsLook.WATCH_TILE_COLUMNS, false)", "grid(tiles, ReadingsLook.WATCH_TILE_COLUMNS, true)")).isEmpty(), "J3 plant: watch tiles column by column");
        check(!homeIssues(main.replace("sendChoices.addView(button(\"Full\"", "root.addView(button(\"Full\"")).isEmpty(), "O2 plant: Send to phone out of the bar");
        check(!homeIssues(main.replace("head.addView(statusView,", "root.addView(statusView,")).isEmpty(), "O3 plant: the status line out of the header");
        check(!homeIssues(main.replace("new LinearLayout.LayoutParams(dp(layout[ReadingsLook.HOME_RUN_AT]), -1)", "new LinearLayout.LayoutParams(0, -1, 1)")).isEmpty(), "J2 plant: the run column has no fixed width");
    }

    /** J7: the steps list. */
    static String stepsIssues(String code) {
        String flat = code.replaceAll("\\s+", "");
        String steps = between(flat, "privatevoidshowSteps(){", "privatevoidopenStep(");
        StringBuilder issues = new StringBuilder();
        if (!steps.contains("scrolling(false);") || steps.contains("scrolling(true);")) {
            issues.append("the page does not scroll as a whole; ");
        }
        if (!steps.contains("bar.addView(button(\"‹Back\",newView.OnClickListener(){@OverridepublicvoidonClick(Viewv){showHome();}}));")) {
            issues.append("Back is in the bar and shows the home; ");
        }
        if (steps.contains("button(\"Back\"")) {
            issues.append("a Back button below the tiles; ");
        }
        if (!steps.contains("grid(tiles,ReadingsLook.stepsColumns(widthDp()),true)")) {
            issues.append("the tiles are a grid, down the first column first; ");
        }
        if (!steps.contains("tile.setOnClickListener(newView.OnClickListener(){@OverridepublicvoidonClick(Viewv){openStep(index);}});")
                || !steps.contains("finalintindex=i;") || count(steps, "openStep(") != 1) {
            issues.append("each tile opens its own step; ");
        }
        if (!steps.contains("\"Backgroundwatch\":\"Infrontonly\"") && !steps.contains("allowsBackgroundWatch(s)?\"Backgroundwatch\":\"Infrontonly\"")) {
            issues.append("a tile's second line says Background watch or In front only; ");
        }
        if (!steps.contains("Stringstatus=connectReader();")) {
            issues.append("the list connects the reader; ");
        }
        for (String child : rootChildren(steps)) {
            if (!child.equals("bar") && !child.equals("body")) {
                issues.append("root holds ").append(child).append("; ");
            }
        }
        return issues.toString();
    }

    static void stepsSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        eq("", stepsIssues(main));
        check(!stepsIssues(main.replace("grid(tiles, ReadingsLook.stepsColumns(widthDp()), true)", "grid(tiles, ReadingsLook.stepsColumns(widthDp()), false)")).isEmpty(), "J7 plant: row-major tiles");
        check(!stepsIssues(main.replace("                    openStep(index);\n                }\n            });\n            tiles.add(tile);", "                    openStep(0);\n                }\n            });\n            tiles.add(tile);")).isEmpty(),
                "J7 plant: every tile opens step 0");
        check(!stepsIssues(main.replace("        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));\n    }\n\n    /** The one way",
                "        root.addView(button(\"Back\", null), below());\n        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));\n    }\n\n    /** The one way")).isEmpty()
                || !stepsIssues(main.replace("bar.addView(barTitle(text(\"Guided steps\"", "root.addView(button(\"Back\", null), below());\n        bar.addView(barTitle(text(\"Guided steps\"")).isEmpty(),
                "J7 plant: a bottom Back");
        check(!stepsIssues(main.replace("                showHome();\n            }\n        }));\n        bar.addView(barTitle(text(\"Guided steps\"", "                finish();\n            }\n        }));\n        bar.addView(barTitle(text(\"Guided steps\"")).isEmpty(),
                "J7 plant: Back in the bar does not show the home");
    }

    /** J8, J9, J10 for the step page. Empty means fine. */
    static String stepIssues(String code) {
        String flat = code.replaceAll("\\s+", "");
        String step = between(flat, "privatevoidshowStep(finalintindex){", "privateLinearLayout[]stepColumns(){");
        String columns = between(flat, "privateLinearLayout[]stepColumns(){", "privateNavSweepstartSweep(");
        StringBuilder issues = new StringBuilder();
        if (!step.contains("scrolling(false);") || step.contains("scrolling(true);")) {
            issues.append("the step page's root does not scroll; ");
        }
        // J10: the bar and the column row only
        if (!rootChildren(step).equals(Arrays.asList("bar")) || !rootChildren(columns).equals(Arrays.asList("row"))) {
            issues.append("only the bar and the column row sit in root; ");
        }
        if (!columns.contains("ReadingsLook.stepWeights(getResources().getConfiguration().fontScale,widthDp())")) {
            issues.append("the weights come from the font scale and the window width; ");
        }
        if (!columns.contains("stepColumn(row,weights[0])") || !columns.contains("weights[1]>0?stepColumn(row,weights[1]):stackedUnder(left)")
                || !columns.contains("weights[2]>0?stepColumn(row,weights[2]):stackedUnder(")) {
            issues.append("three columns of their own weights, or under the one before; ");
        }
        if (!columns.contains("newLinearLayout.LayoutParams(0,-1,weight)") || !flat.contains("ScrollViewscroll=newScrollView(this);LinearLayoutcontent=newLinearLayout(this);")) {
            issues.append("each column scrolls on its own; ");
        }
        // J8: the bar's parts in order, the gap, and the visibility and disable rules unchanged
        int cancel = step.indexOf("bar.addView(button(\"Cancel\"");
        int start = step.indexOf("bar.addView(startButton,startParams);");
        int finish = step.indexOf("bar.addView(finishView,rightOf());");
        if (cancel < 0 || start < cancel || finish < start) {
            issues.append("the bar holds Cancel, Start watching, Finished in that order; ");
        }
        if (!step.contains("startParams.leftMargin=dp(ReadingsLook.CANCEL_GAP_DP);")) {
            issues.append("Cancel is 24 dp from Start; ");
        }
        if (!step.contains("guided.stop(\"cancelled\");endStep(index);") || !step.contains("guided.stopStep(step.id,GuidedSession.FINISHED);if(guided.lateOpen(index)){")) {
            issues.append("Cancel and Finished keep their handlers; ");
        }
        if (!step.contains("finishView.setVisibility(resumed&&!late?View.VISIBLE:View.GONE);") || !step.contains("if(finishView!=null){finishView.setVisibility(View.VISIBLE);}")) {
            issues.append("Finished shows while resumed and not late, and when Start is tapped; ");
        }
        if (!step.contains("if(needsChecks){startButton.setEnabled(false);") || !step.contains("if(sweepNeedsChecks){startButton.setEnabled(false);")
                || !step.contains("if(resumed){enable(startButton,false);lockPicker(picker);}")) {
            issues.append("Start keeps its disable paths; ");
        }
        // J9: column B in order: the live line, the question, the answers, the marks, the taps; A and C hold theirs
        int live = step.indexOf("middle.addView(live);");
        int question = step.indexOf("middle.addView(question);");
        int answers = step.indexOf("middle.addView(answers,below());");
        int marks = step.indexOf("middle.addView(marks,fullBelow());");
        int markLine = step.indexOf("middle.addView(markLine);");
        int taps = step.indexOf("middle.addView(taps,fullBelow());");
        int tapLine = step.indexOf("middle.addView(tapLine);");
        if (live < 0 || question < live || answers < question || marks < answers || markLine < marks || taps < markLine || tapLine < taps) {
            issues.append("column B is the live line, the question, the answers, the marks, the taps and their lines; ");
        }
        // the question and answers stay hidden while a background step runs (N-PROBE-10)
        if (!step.contains("finalbooleanquestionShown=!background||late;") || !step.contains("question.setVisibility(questionShown?View.VISIBLE:View.GONE);")
                || !step.contains("answers.setVisibility(resumed&&questionShown?View.VISIBLE:View.GONE);") || !step.contains("if(!background){answers.setVisibility(View.VISIBLE);}")) {
            issues.append("the question and answers are hidden while a background step runs; ");
        }
        for (String part : new String[] {"left.addView(instructionView);", "right.addView(changesView);", "right.addView(changesHead);"}) {
            if (!step.contains(part)) {
                issues.append(part).append(" is in its column; ");
            }
        }
        if (step.contains("left.addView(startButton") || step.contains("left.addView(question") || step.contains("left.addView(answers")
                || step.contains("left.addView(taps") || step.contains("left.addView(marks") || step.contains("left.addView(finishView")) {
            issues.append("a control left in column A; ");
        }
        // A: the switch and its line, the chips, then the instruction
        int sw = step.indexOf("addWatchSwitch(chosenMs[0],left)");
        int picker = step.indexOf("addLengthPicker(step,chosenMs,instructionView,watchSwitch,left)");
        int instruction = step.indexOf("left.addView(instructionView);");
        if (sw < 0 || picker < sw || instruction < picker) {
            issues.append("column A is the switch, the length chips, the instruction; ");
        }
        // the question shows when the step has stopped, and takes Finished away
        String showQuestion = between(flat, "privatevoidshowQuestion(){", "privatebooleandevGate(){");
        if (!showQuestion.contains("questionView.setVisibility(View.VISIBLE);") || !showQuestion.contains("answersRow.setVisibility(View.VISIBLE);")
                || !showQuestion.contains("finishView.setVisibility(View.GONE);")) {
            issues.append("a stopped step shows its question and drops Finished; ");
        }
        if (!step.contains("stackColumns();")) {
            issues.append("stacked columns are joined last; ");
        }
        return issues.toString();
    }

    static void stepSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        eq("", stepIssues(main));
        check(!stepIssues(main.replaceAll("scrolling\\(false\\);(\\s*)root\\.removeAllViews\\(\\);(\\s*)final LinearLayout bar", "scrolling(true);$1root.removeAllViews();$2final LinearLayout bar")).isEmpty(),
                "a scrolling step page root fails");
        check(!stepIssues(main.replace("bar.addView(startButton, startParams);", "root.addView(startButton, startParams);")).isEmpty(), "J10 plant: Start in root");
        check(!stepIssues(main.replace("startParams.leftMargin = dp(ReadingsLook.CANCEL_GAP_DP);", "")).isEmpty(), "J8 plant: no gap before Start");
        check(!stepIssues(main.replace("finishView.setVisibility(resumed && !late ? View.VISIBLE : View.GONE);", "finishView.setVisibility(resumed ? View.VISIBLE : View.GONE);")).isEmpty(),
                "J8 plant: Finished while late");
        check(!stepIssues(main.replace("            startButton.setEnabled(false);\n            startButton.setAlpha(ReadingsLook.DISABLED_ALPHA);\n            live.setText(\"Tap Read car's list to prepare this step (a few seconds).\");\n        }\n        if (sweepNeedsChecks) {",
                "        }\n        if (sweepNeedsChecks) {")).isEmpty(), "J8 plant: Start never disabled without the checks");
        check(!stepIssues(main.replace("final boolean questionShown = !background || late;", "final boolean questionShown = true;")).isEmpty(), "J9 plant: the question shown while running");
        check(!stepIssues(main.replace("middle.addView(answers, below());", "left.addView(answers, below());")).isEmpty(), "J9 plant: answers in column A");
        check(!stepIssues(main.replace("        middle.addView(question);\n", "").replace("        middle.addView(answers, below());\n", "        middle.addView(answers, below());\n        middle.addView(question);\n")).isEmpty(),
                "J9 plant: the question after the answers");
        check(!stepIssues(main.replace("middle.addView(taps, fullBelow());", "left.addView(taps, fullBelow());")).isEmpty(), "J9 plant: the taps in column A");
        check(!stepIssues(main.replace("        stackColumns();\n    }", "    }")).isEmpty(), "stacked columns never joined fails");
        check(!stepIssues(main.replace("weights[1] > 0 ? stepColumn(row, weights[1]) : stackedUnder(left)", "stepColumn(row, weights[1])")).isEmpty(), "narrow: B always in a column of its own fails");
        check(!stepIssues(main.replace("new ScrollView(this);\n        LinearLayout content", "new FrameLayout(this);\n        LinearLayout content")).isEmpty(), "a column that does not scroll fails");
        check(!stepIssues(main.replace("if (finishView != null) {\n            bar.addView(finishView, rightOf());\n        }", "")).isEmpty(), "J8 plant: Finished not in the bar");
    }

    /** J13: the QR screen has no bar; the code is as high as the window, the panel holds the text, Done and Slower. */
    static String qrIssues(String code) {
        String flat = code.replaceAll("\\s+", "");
        String qr = between(flat, "privatevoidshowQr(", "privatevoiddrawQr(){");
        StringBuilder issues = new StringBuilder();
        if (qr.contains("topBar()") || qr.contains("barTitle(")) {
            issues.append("the QR screen has no bar; ");
        }
        if (!qr.contains("qrImage.setMaxWidth(dp(ReadingsLook.qrSide(widthDp(),heightDp())));") || !qr.contains("newLinearLayout.LayoutParams(ReadingsLook.WINDOW_WRAP,-1)")
                || !qr.contains("qrImage.setAdjustViewBounds(true);")) {
            issues.append("the code takes the window's height and the width the panel leaves; ");
        }
        if (!qr.contains("panel.setMinimumWidth(dp(ReadingsLook.QR_PANEL_MIN_DP));")) {
            issues.append("the panel keeps its least width; ");
        }
        if (!qr.contains("button(\"Done\",newView.OnClickListener(){@OverridepublicvoidonClick(Viewv){showHome();}})") || !qr.contains("topRow.addView(button(\"Done\"") || !qr.contains("panel.addView(topRow);")
                || qr.contains("controls.addView(") || qr.contains("panel.addView(controls,")) {
            issues.append("Done is at the top right of the panel and shows the home; ");
        }
        if (!rootChildren(qr).equals(Arrays.asList("row"))) {
            issues.append("only the row sits in root; ");
        }
        if (!qr.contains("qrCaption=text(\"\",ReadingsLook.TEXT_TITLE_SP,false);")) {
            issues.append("the frame counter is the larger line; ");
        }
        String draw = between(flat, "privatevoiddrawQr(){", "privatevoidstopQr(){");
        if (!draw.contains("intborder=ReadingsLook.QR_BORDER_MODULES;") || !draw.contains("\"Frame%dof%d·pass%d\"")) {
            issues.append("the quiet zone and the frame counter; ");
        }
        return issues.toString();
    }

    /** Q7: the pass count, the frames-shown limit and Clear capture's wiring (a step or Run all checks refuses it; everything tied to the capture goes). */
    static String qrWiringIssues(String mainCode, String sessionCode) {
        String main = mainCode.replaceAll("\\s+", "");
        String session = sessionCode.replaceAll("\\s+", "");
        StringBuilder issues = new StringBuilder();
        if (!main.contains("QrFrames.pass(qrShown,qrCodes.size())")) {
            issues.append("the caption shows the pass from the frames shown; ");
        }
        if (!main.contains("QrFrames.done(qrShown,qrCodes.size(),SystemClock.elapsedRealtime()-qrShownAt,QrFrames.MIN_MS,QrFrames.MAX_MS)")) {
            issues.append("the limit counts the frames shown within the 3 and 30 min bounds; ");
        }
        if (!main.contains("clearArm.tap(SystemClock.elapsedRealtime(),guided.running()||session.busy)")) {
            issues.append("Clear is refused while a step runs or Run all checks is busy; ");
        }
        if (!main.contains("session.clearCapture();")) {
            issues.append("Clear goes through the session; ");
        }
        if (!main.contains("session.qrMemo.prepare(") || main.contains("newQrFrames.Memo()")) {
            issues.append("the QR memo lives with the session; ");
        }
        String clear = session.contains("voidclearCapture(){") ? between(session, "voidclearCapture(){", "}") : "";
        for (String part : new String[] {"capture.clear(", "guided.resetReads();", "board.clear();", "qrMemo.clear();"}) {
            if (!clear.contains(part)) {
                issues.append("clearCapture calls " + part + "; ");
            }
        }
        return issues.toString();
    }

    static void qrWiringSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        String session = code(probeDir.resolve("src/com/zkerhub/link/readings/ReadingsSession.java"));
        eq("", qrWiringIssues(main, session));
        check(!qrWiringIssues(main.replace("QrFrames.pass(qrShown, qrCodes.size())", "1"), session).isEmpty(), "Q7 plant: caption pass fixed at 1");
        check(!qrWiringIssues(main.replace("QrFrames.MAX_MS", "3 * 60_000L"), session).isEmpty(), "Q7 plant: the cap 30 -> 3 min");
        check(!qrWiringIssues(main.replace("guided.running() || session.busy", "false"), session).isEmpty(), "Q7 plant: Clear passes false for a step running");
        check(!qrWiringIssues(main.replace("guided.running() || session.busy", "guided.running()"), session).isEmpty(), "Q7 plant: Run all checks not refused");
        check(!qrWiringIssues(main, session.replace("qrMemo.clear();", "")).isEmpty(), "Q7 plant: qrMemo.clear() removed");
        check(!qrWiringIssues(main, session.replace("guided.resetReads();", "")).isEmpty(), "Q7 plant: read cap not reset");
        check(!qrWiringIssues(main, session.replace("board.clear();", "")).isEmpty(), "Q7 plant: board not emptied");
    }

    static void qrSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        eq("", qrIssues(main));
        check(!qrIssues(main.replace("qrImage.setMaxWidth(dp(ReadingsLook.qrSide(widthDp(), heightDp())));", "")).isEmpty(), "J13 plant: the code's width not capped");
        check(!qrIssues(main.replace("qrImage.setMaxWidth(dp(ReadingsLook.qrSide(widthDp(), heightDp())));", "qrImage.setMaxWidth(dp(widthDp() - 2 * ReadingsLook.PAGE_PAD_DP - ReadingsLook.QR_PANEL_MIN_DP));")).isEmpty(),
                "J13 plant: side = W - 480 without the gap");
        check(!qrIssues(main.replace("        row.addView(panel, panelParams);\n", "        row.addView(panel, panelParams);\n        root.addView(topBar());\n")).isEmpty(),
                "U28b 1 plant: a bar on the QR screen");
        check(!qrIssues(main.replace("                showHome();\n            }\n        }), rightOf());\n        panel.addView(topRow);", "                finish();\n            }\n        }), rightOf());\n        panel.addView(topRow);")).isEmpty(), "J13 plant: Done leaves the screen");
        check(!qrIssues(main.replace("topRow.addView(button(\"Done\"", "navRow.addView(button(\"Done\"")).isEmpty(), "CP41 plant: Done among the frame buttons");
        check(!qrIssues(main.replace("int border = ReadingsLook.QR_BORDER_MODULES;", "int border = 0;")).isEmpty(), "J13 plant: no quiet zone");
    }

    /** J4: the readings board: results and the status line stay under root, in the shared-out columns. */
    static String boardIssues(String code) {
        String flat = code.replaceAll("\\s+", "");
        String board = between(flat, "privatevoidrenderBoard(){", "privatestaticbooleanisUnder(");
        StringBuilder issues = new StringBuilder();
        if (!board.contains("if(results==null||!isUnder(results,root)){return;}")) {
            issues.append("nothing is drawn while another screen is shown; ");
        }
        if (!board.contains("statusView.setText(board.status());")) {
            issues.append("the status line is drawn; ");
        }
        if (!board.contains("ReadingsLook.resultColumns(weights,count)") || !board.contains("ReadingsLook.groupWeight(groups.get(i).lines.size())")
                || !board.contains("LinearLayoutinto=columns[at[i]];")) {
            issues.append("whole groups go to the column the look picks; ");
        }
        if (!board.contains("into.addView(header);") || !board.contains("into.addView(body);")) {
            issues.append("a group's header and lines stay together; ");
        }
        return issues.toString();
    }

    static void boardSource(Path probeDir) throws IOException {
        String main = code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java"));
        eq("", boardIssues(main));
        check(!boardIssues(main.replace("into.addView(body);", "columns[0].addView(body);")).isEmpty(), "J5 plant: a group split between columns");
        check(!boardIssues(main.replace("LinearLayout into = columns[at[i]];", "LinearLayout into = columns[0];")).isEmpty(), "J5 plant: every group in the first column");
        check(!boardIssues(main.replace("|| !isUnder(results, root)", "")).isEmpty(), "J4 plant: drawn while another screen is shown");
        // the live path: the board is drawn from the home, from every run and from every section
        check(count(code(probeDir.resolve("src/com/zkerhub/link/readings/MainActivity.java")).replaceAll("\\s+", ""), "renderBoard();") >= 7, "the board is redrawn by the runs");
    }
}
