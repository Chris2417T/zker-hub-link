package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The History tab and the archive list under it (charging-page CP6-CP8, T19-T28): the totals, the months that open and close, one row per charge, and the
 * archive with Restore. The texts and the grouping are {@link ChargeHistory}'s; this class only draws them and starts the work. Archive, restore and delete
 * run as a {@link ChargeLog.Batch} on a thread of their own, and the page is made again when the batch has ended (the activity asks {@link #poll}). A
 * row's power chart is read when the row is on show and not before (T27).
 */
final class ChargeHistoryPage {
    /** What the activity does for the page. */
    interface Host {
        /** Opens This charge on the charge: a stored one, an archived one included (T29). */
        void open(long start);

        void share(ChargeLog.Summary s, List<ChargeMath.Pt> points);

        /** The page is made again where it stands. */
        void rebuild();

        /** The start of the charge that is running, or 0: it is never archived or deleted. */
        long liveStart();
    }

    private final Context ctx;
    private final ChargeLog log;
    private final ChargeSessions.Pending pending;
    private final Host host;
    private final boolean shareOn;
    private final ChargeHistory.Minis minis;
    private final Set<String> flipped = new HashSet<>();
    private final List<Slot> slots = new ArrayList<>();
    private boolean archiveOpen;
    private long confirmDelete;
    private ChargeLog.Batch running;
    private int runningOp;
    private String said = "";
    private ScrollView scroll;
    private int keepY;
    private long live;
    private double capacity = Double.NaN;
    /** Looks for rows that came on show while the page is in front: a scroll, a month opened, the first layout. */
    private final Anim.Every looker = new Anim.Every(Theme.Timing.HOLD_REPEAT, new Runnable() {
        @Override
        public void run() {
            loadVisible();
        }
    });

    /** One row's chart, waiting for its row to be on show. */
    private static final class Slot {
        final ChargeMiniChart chart;
        final ChargeLog.Summary summary;
        boolean loaded;

        Slot(ChargeMiniChart chart, ChargeLog.Summary summary) {
            this.chart = chart;
            this.summary = summary;
        }
    }

    ChargeHistoryPage(Context ctx, ChargeLog log, ChargeSessions.Pending pending, Host host, boolean shareOn) {
        this.ctx = ctx;
        this.log = log;
        this.pending = pending;
        this.host = host;
        this.shareOn = shareOn;
        this.minis = new ChargeHistory.Minis(log);
    }

    boolean archiveOpen() {
        return archiveOpen;
    }

    /** Back from the archive list to History; false when it was not open. */
    boolean closeArchive() {
        if (!archiveOpen) {
            return false;
        }
        archiveOpen = false;
        confirmDelete = 0;
        toTop();
        host.rebuild();
        return true;
    }

    /** The page left the front: nothing looks for charts until it is back. */
    void stop() {
        looker.stop();
    }

    void resume() {
        looker.start();
    }

    /** The other list opens at its top: the place of the one that goes is forgotten. */
    private void toTop() {
        scroll = null;
        keepY = 0;
    }

    void reset() {
        looker.stop();
        archiveOpen = false;
        confirmDelete = 0;
    }

    void confirmCleared() {
        confirmDelete = 0;
    }

    /** True once when a batch started here has ended: the page is made again with what it did. */
    boolean poll() {
        if (running == null || !running.finished()) {
            return false;
        }
        ChargeLog.Batch b = running;
        running = null;
        said = b.failed() == 0 ? "" : runningOp == ChargeLog.Batch.RESTORE
                ? "A charge's archive can't be read, so it was not restored. Nothing was deleted."
                : ChargeHistory.count(b.failed()) + " could not be moved. Nothing was deleted.";
        return true;
    }

    private boolean busy() {
        return running != null;
    }

    private void start(int op, List<Long> starts) {
        if (busy() || starts.isEmpty()) {
            return;
        }
        confirmDelete = 0;
        said = "";
        runningOp = op;
        running = log.batch(op, starts).start();
        host.rebuild();
    }

    /* ------------------------------------------------------------------ the page */

    /** The page for the tab on show: History, or the archive list when it is open. */
    View view(double todayCapacity) {
        if (scroll != null) {
            keepY = scroll.getScrollY();
        }
        capacity = todayCapacity;
        live = host.liveStart();
        slots.clear();
        scroll = new ScrollView(ctx);
        LinearLayout list = Ui.column(ctx);
        scroll.addView(list);
        List<ChargeLog.Summary> all = new ArrayList<>();
        for (ChargeLog.Summary s : log.summaries()) {
            all.add(ChargeSessions.withPending(s, pending));
        }
        if (archiveOpen) {
            fillArchive(list, all);
        } else {
            fillHistory(list, all);
        }
        final int y = keepY;
        final ScrollView mine = scroll;
        mine.post(new Runnable() {
            @Override
            public void run() {
                mine.setScrollY(y);
            }
        });
        looker.start();
        return scroll;
    }

    private void fillHistory(LinearLayout list, List<ChargeLog.Summary> all) {
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        list.addView(overview(ChargeHistory.overview(all, capacity)), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        status(list);
        if (log.indexDamaged()) {
            list.addView(Ui.text(ctx, "The history file was damaged; some charges may be missing.", false, true), Ui.below(ctx, -1));
        }
        List<ChargeLog.Summary> shown = ChargeSessions.history(all);
        if (all.isEmpty()) {
            list.addView(Ui.text(ctx, "No charges yet", true, true), Ui.below(ctx, -1));
        }
        List<ChargeText.Month> months = ChargeText.months(shown, zone, capacity);
        for (int i = 0; i < months.size(); i++) {
            ChargeText.Month m = months.get(i);
            boolean open = isOpen(m, i == 0);
            list.addView(monthBar(m, open, true), Ui.below(ctx, -1));
            if (open) {
                list.addView(columns(), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
                for (ChargeLog.Summary s : m.charges) {
                    list.addView(historyRow(s, zone), Ui.cardBelow(ctx, -1));
                }
            }
        }
        List<ChargeLog.Summary> archived = ChargeSessions.archived(all);
        LinearLayout foot = Ui.row(ctx);
        TextView note = Ui.text(ctx, ChargeHistory.footer(log.keptLimit(), log.diskBytes()), false, true);
        foot.addView(note, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        foot.addView(glyphButton(ChargeGlyph.ARCHIVE, "Archived (" + archived.size() + ")", new Runnable() {
            @Override
            public void run() {
                archiveOpen = true;
                confirmDelete = 0;
                toTop();
                host.rebuild();
            }
        }), Ui.wrap(ctx, true));
        list.addView(foot, Ui.below(ctx, -1));
    }

    private void fillArchive(LinearLayout list, List<ChargeLog.Summary> all) {
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        List<ChargeLog.Summary> archived = ChargeSessions.archived(all);
        long packed = 0;
        for (ChargeLog.Summary s : archived) {
            packed += log.traceBytes(s.start);
        }
        LinearLayout head = Ui.row(ctx);
        head.addView(Ui.button(ctx, "‹ History", false, new Runnable() {
            @Override
            public void run() {
                closeArchive();
            }
        }), Ui.wrap(ctx, false));
        TextView title = Ui.text(ctx, "Archive", true, false);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleAt = Ui.wrap(ctx, true);
        titleAt.leftMargin = Ui.dp(ctx, Theme.SPACE_L_DP);
        head.addView(title, titleAt);
        LinearLayout.LayoutParams lineAt = Ui.weighted(ctx, 1f, true);
        head.addView(Ui.text(ctx, ChargeHistory.archiveHead(archived, packed), false, true), lineAt);
        list.addView(head, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        status(list);
        List<ChargeText.Month> months = ChargeText.months(archived, zone, capacity);
        for (int i = 0; i < months.size(); i++) {
            ChargeText.Month m = months.get(i);
            boolean open = isOpen(m, i == 0);
            list.addView(monthBar(m, open, false), Ui.below(ctx, -1));
            if (open) {
                for (ChargeLog.Summary s : m.charges) {
                    list.addView(archiveRow(s, zone), Ui.cardBelow(ctx, -1));
                }
            }
        }
        list.addView(Ui.text(ctx, ChargeHistory.RESTORE_NOTE, false, true), Ui.below(ctx, -1));
    }

    /** A running batch, or what the last one could not do. */
    private void status(LinearLayout list) {
        if (busy()) {
            list.addView(Ui.text(ctx, "Working on " + ChargeHistory.count(running.total()) + "…", false, false), Ui.below(ctx, -1));
        } else if (!said.isEmpty()) {
            TextView t = Ui.text(ctx, said, false, false);
            t.setTextColor(Theme.amber);
            list.addView(t, Ui.below(ctx, -1));
        }
    }

    private boolean isOpen(ChargeText.Month m, boolean newest) {
        return newest != flipped.contains(key(m));
    }

    private String key(ChargeText.Month m) {
        return (archiveOpen ? "a" : "h") + m.year + "-" + m.month;
    }

    /* ------------------------------------------------------------------ pieces */

    private View overview(ChargeHistory.Overview o) {
        LinearLayout row = Ui.row(ctx);
        tile(row, "Charges", new String[] {String.valueOf(o.count)}, o.split(), Theme.pageInk, false);
        tile(row, "Total energy", new String[] {ChargeFace.fix1(o.kwh), "kWh"}, o.fromCar == 0 ? "from the chargers" : o.fromCar == o.count ? "measured by the car" : "from the chargers or the car", Theme.accent, true);
        tile(row, "Total time", ChargeFace.durationParts(o.durationMs), "spent charging", Theme.pageInk, true);
        boolean eff = !Double.isNaN(o.efficiencyPct);
        tile(row, "Average efficiency", eff ? new String[] {ChargeFace.fix1(o.efficiencyPct), "%"} : new String[] {"–"},
                eff ? "from " + o.efficiencyCount + " of " + o.count + " charges" : "no charge has the figures", Theme.osmGreen, true);
        return row;
    }

    private void tile(LinearLayout row, String label, String[] parts, String sub, int colour, boolean gap) {
        LinearLayout tile = Ui.column(ctx);
        GradientDrawable d = Ui.box(ctx, Theme.raised);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), Theme.line);
        tile.setBackground(d);
        int pad = Ui.dp(ctx, Theme.SPACE_M_DP);
        tile.setPadding(pad, Ui.dp(ctx, Theme.SPACE_S_DP), pad, Ui.dp(ctx, Theme.SPACE_S_DP));
        TextView l = Ui.text(ctx, label, false, true);
        l.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        l.setSingleLine(true);
        tile.addView(l, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        TextView v = Ui.text(ctx, "", true, false);
        v.setTextSize(Theme.TEXT_TITLE_SP);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextColor(colour);
        v.setSingleLine(true);
        v.setText(ChargeSide.figure(parts, Theme.CHARGE_UNIT_PCT));
        tile.addView(v, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        TextView s = Ui.text(ctx, sub, false, true);
        s.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        s.setSingleLine(true);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(s, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        at.leftMargin = gap ? Ui.dp(ctx, Theme.SPACE_S_DP) : 0;
        row.addView(tile, at);
    }

    /** A month's bar: the arrow, the name, its line and, at the right, the move of the whole month. */
    private View monthBar(final ChargeText.Month m, boolean open, boolean inHistory) {
        LinearLayout bar = Ui.row(ctx);
        GradientDrawable d = Ui.box(ctx, Theme.raised);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), Theme.line);
        bar.setBackground(d);
        bar.setMinimumHeight(Ui.dp(ctx, Theme.CHARGE_HIST_MONTH_H_DP));
        int pad = Ui.dp(ctx, Theme.SPACE_M_DP);
        bar.setPadding(pad, 0, Ui.dp(ctx, Theme.SPACE_S_DP), 0);
        TextView arrow = Ui.text(ctx, open ? "▼" : "▶\uFE0E", true, false);
        arrow.setTextColor(Theme.accent);
        bar.addView(arrow, new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.SPACE_XL_DP), Theme.WINDOW_WRAP));
        TextView name = Ui.text(ctx, ChargeHistory.monthName(m), true, false);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(name, Ui.wrap(ctx, true));
        TextView line = Ui.text(ctx, ChargeHistory.monthLine(m, open, inHistory), false, true);
        line.setSingleLine(true);
        line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lineAt = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        lineAt.leftMargin = Ui.dp(ctx, Theme.SPACE_M_DP);
        bar.addView(line, lineAt);
        bar.addView(inHistory ? glyphButton(ChargeGlyph.ARCHIVE, "Archive month", new Runnable() {
            @Override
            public void run() {
                start(ChargeLog.Batch.ARCHIVE, ChargeHistory.starts(m.charges, live));
            }
        }) : Ui.button(ctx, "Restore month", false, new Runnable() {
            @Override
            public void run() {
                start(ChargeLog.Batch.RESTORE, ChargeHistory.starts(m.charges, live));
            }
        }), Ui.wrap(ctx, true));
        final String k = key(m);
        bar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!flipped.remove(k)) {
                    flipped.add(k);
                }
                host.rebuild();
            }
        });
        return bar;
    }

    private static final String[] HEADS = {"When and where", "Energy", "Battery", "Peak", "Time", "Efficiency", "Trip 2 before"};

    /** The names over the columns of a month's rows. */
    private View columns() {
        LinearLayout row = Ui.row(ctx);
        int pad = Ui.dp(ctx, Theme.SPACE_L_DP) + Ui.dp(ctx, Theme.CARD_BORDER_DP);
        row.setPadding(pad, 0, pad, 0);
        for (int i = 0; i < HEADS.length; i++) {
            TextView t = Ui.text(ctx, HEADS[i], false, true);
            t.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
            t.setSingleLine(true);
            row.addView(t, columnAt(Theme.CHARGE_HIST_COLS[i], i));
        }
        TextView power = Ui.text(ctx, "Power", false, true);
        power.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        row.addView(power, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        return row;
    }

    /** A column's width and, after the first, the gap before it. */
    private LinearLayout.LayoutParams columnAt(int dp, int index) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(Ui.dp(ctx, dp), Theme.WINDOW_WRAP);
        at.leftMargin = index == 0 ? 0 : Ui.dp(ctx, Theme.CHARGE_HIST_GAP_DP);
        return at;
    }

    private LinearLayout rowCard() {
        LinearLayout row = Ui.row(ctx);
        GradientDrawable d = Ui.box(ctx, Theme.surface);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), Theme.line);
        row.setBackground(d);
        row.setMinimumHeight(Ui.dp(ctx, Theme.CHARGE_HIST_ROW_H_DP));
        row.setGravity(Theme.GRAVITY_CENTER_VERTICAL);
        int pad = Ui.dp(ctx, Theme.SPACE_L_DP);
        row.setPadding(pad, 0, pad, 0);
        return row;
    }

    private View cell(String[] parts, String note, int colour) {
        LinearLayout c = Ui.column(ctx);
        TextView f = Ui.text(ctx, "", true, false);
        f.setTypeface(Typeface.DEFAULT_BOLD);
        f.setTextColor(colour);
        f.setSingleLine(true);
        f.setText(ChargeSide.figure(parts, Theme.CHARGE_UNIT_PCT));
        c.addView(f, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        if (!note.isEmpty()) {
            TextView n = Ui.text(ctx, note, false, true);
            n.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
            n.setSingleLine(true);
            c.addView(n, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        }
        return c;
    }

    /** The first column: the date and plug, and the provider under it (or "Add provider", which opens the charge). */
    private View whenCell(final ChargeLog.Summary s, ChargeHistory.RowText t, boolean provider) {
        LinearLayout c = Ui.column(ctx);
        LinearLayout line = Ui.row(ctx);
        line.setGravity(Theme.GRAVITY_CENTER_VERTICAL);
        TextView when = Ui.text(ctx, t.when, true, false);
        when.setTypeface(Typeface.DEFAULT_BOLD);
        when.setSingleLine(true);
        line.addView(when, Ui.wrap(ctx, false));
        if (!t.plug.isEmpty()) {
            line.addView(plugBadge(t.plug), Ui.wrap(ctx, true));
        }
        c.addView(line, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        if (provider) {
            boolean none = t.provider.isEmpty();
            TextView p = Ui.text(ctx, none ? "Add provider" : t.provider, false, !none);
            if (none) {
                p.setTextColor(Theme.accent);
            }
            p.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
            p.setSingleLine(true);
            p.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(p, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        }
        return c;
    }

    private TextView plugBadge(String kind) {
        TextView badge = Ui.text(ctx, kind, false, false);
        badge.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        int colour = "DC".equals(kind) ? Theme.amber : Theme.osmGreen;
        badge.setTextColor(colour);
        GradientDrawable d = Ui.box(ctx, Theme.raised);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), colour);
        badge.setBackground(d);
        int h = Ui.dp(ctx, Theme.SPACE_S_DP);
        int v = Ui.dp(ctx, Theme.SPACE_XS_DP);
        badge.setPadding(h, v, h, v);
        return badge;
    }

    /** A square button with a drawn icon, or a button with the icon and a label. */
    private View glyphButton(int kind, String label, final Runnable action) {
        LinearLayout b = Ui.row(ctx);
        b.setGravity(Theme.GRAVITY_CENTER);
        b.setBackground(Ui.appEdged(ctx, Theme.raised));
        b.setMinimumHeight(Ui.dp(ctx, Theme.APP_TOUCH_DP));
        b.setMinimumWidth(Ui.dp(ctx, Theme.APP_TOUCH_DP));
        int p = label.isEmpty() ? 0 : Ui.dpk(ctx, Theme.BUTTON_PAD_DP);
        b.setPadding(p, 0, p, 0);
        b.addView(new ChargeGlyph(ctx, kind, Theme.pageInk), new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.SPACE_XL_DP), Ui.dp(ctx, Theme.SPACE_XL_DP)));
        if (!label.isEmpty()) {
            TextView t = Ui.text(ctx, label, false, false);
            t.setTextSize(Theme.APP_CHIP_TEXT_SP);
            LinearLayout.LayoutParams at = Ui.wrap(ctx, false);
            at.leftMargin = Ui.dp(ctx, Theme.SPACE_S_DP);
            b.addView(t, at);
        }
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return b;
    }

    private LinearLayout.LayoutParams squareAt() {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.APP_TOUCH_DP), Ui.dp(ctx, Theme.APP_TOUCH_DP));
        at.leftMargin = Ui.dp(ctx, Theme.CHARGE_HIST_GAP_DP);
        return at;
    }

    private void opens(LinearLayout row, final long start) {
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDelete = 0;
                host.open(start);
            }
        });
    }

    /** The question under a row that was asked to be deleted: the row stays as it is until Confirm delete. */
    private View deleteAsk(final ChargeLog.Summary s) {
        LinearLayout confirm = Ui.row(ctx);
        TextView prompt = Ui.text(ctx, "Delete this charging session permanently?", false, false);
        prompt.setTypeface(Typeface.DEFAULT_BOLD);
        prompt.setTextColor(Theme.signRed);
        confirm.addView(prompt, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        confirm.addView(Ui.button(ctx, "Cancel", false, new Runnable() {
            @Override
            public void run() {
                confirmDelete = 0;
                host.rebuild();
            }
        }), Ui.wrap(ctx, true));
        TextView sure = Ui.button(ctx, "Confirm delete", true, new Runnable() {
            @Override
            public void run() {
                List<Long> one = new ArrayList<>();
                one.add(s.start);
                start(ChargeLog.Batch.DELETE, one);
            }
        });
        sure.setBackground(Ui.appEdged(ctx, Theme.signRed));
        sure.setTextColor(Theme.onAccent);
        confirm.addView(sure, Ui.wrap(ctx, true));
        return confirm;
    }

    private View binButton(final ChargeLog.Summary s) {
        return glyphButton(ChargeGlyph.BIN, "", new Runnable() {
            @Override
            public void run() {
                if (!busy()) {
                    confirmDelete = confirmDelete == s.start ? 0 : s.start;
                    host.rebuild();
                }
            }
        });
    }

    private View historyRow(final ChargeLog.Summary s, java.util.TimeZone zone) {
        ChargeHistory.RowText t = ChargeHistory.row(s, capacity, zone);
        LinearLayout card = Ui.column(ctx);
        GradientDrawable d = Ui.box(ctx, Theme.surface);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), Theme.line);
        card.setBackground(d);
        LinearLayout row = rowCard();
        row.setBackground(null);
        card.addView(row, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        View[] cells = {whenCell(s, t, true), cell(t.energy, t.energyNote, Theme.accent), cell(t.battery, t.batteryNote, Theme.chargePct), cell(t.peak, "", Theme.pageInk),
            cell(t.time, "", Theme.pageInk), cell(t.efficiency, t.efficiencyNote, ChargeHistory.efficiencyInk(t)), cell(t.trip, t.tripNote, Theme.pageInk)};
        for (int i = 0; i < cells.length; i++) {
            row.addView(cells[i], columnAt(Theme.CHARGE_HIST_COLS[i], i));
        }
        ChargeMiniChart mini = new ChargeMiniChart(ctx);
        if (s.traceKept) {
            slots.add(new Slot(mini, s));
        }
        LinearLayout.LayoutParams miniAt = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        miniAt.leftMargin = Ui.dp(ctx, Theme.CHARGE_HIST_GAP_DP);
        FrameLayout slot = new FrameLayout(ctx);
        slot.setMinimumWidth(Ui.dp(ctx, Theme.CHARGE_HIST_MINI_MIN_DP));
        slot.addView(mini, new FrameLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        row.addView(slot, miniAt);
        boolean moves = s.start != live;
        if (shareOn) {
            row.addView(glyphButton(ChargeGlyph.QR, "", new Runnable() {
                @Override
                public void run() {
                    host.share(s, minis.of(s));
                }
            }), squareAt());
        }
        if (moves) {
            row.addView(glyphButton(ChargeGlyph.ARCHIVE, "", new Runnable() {
                @Override
                public void run() {
                    List<Long> one = new ArrayList<>();
                    one.add(s.start);
                    start(ChargeLog.Batch.ARCHIVE, one);
                }
            }), squareAt());
            row.addView(binButton(s), squareAt());
        }
        opens(row, s.start);
        if (confirmDelete == s.start && moves) {
            card.addView(deleteAsk(s), Ui.below(ctx, -1));
        }
        return card;
    }

    private View archiveRow(final ChargeLog.Summary s, java.util.TimeZone zone) {
        ChargeHistory.RowText t = ChargeHistory.row(s, capacity, zone);
        LinearLayout card = Ui.column(ctx);
        GradientDrawable d = Ui.box(ctx, Theme.surface);
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), Theme.line);
        card.setBackground(d);
        LinearLayout row = rowCard();
        row.setBackground(null);
        card.addView(row, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        View[] cells = {whenCell(s, t, !t.provider.isEmpty()), cell(t.energy, "", Theme.accent), cell(t.battery, "", Theme.chargePct), cell(t.peak, "", Theme.pageInk),
            cell(t.time, "", Theme.pageInk)};
        for (int i = 0; i < cells.length; i++) {
            row.addView(cells[i], columnAt(Theme.CHARGE_HIST_ARCH_COLS[i], i));
        }
        row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 0, 1f));
        row.addView(Ui.button(ctx, "Restore", false, new Runnable() {
            @Override
            public void run() {
                List<Long> one = new ArrayList<>();
                one.add(s.start);
                start(ChargeLog.Batch.RESTORE, one);
            }
        }), Ui.wrap(ctx, false));
        if (s.start != live) {
            row.addView(binButton(s), squareAt());
        }
        opens(row, s.start);
        if (confirmDelete == s.start) {
            card.addView(deleteAsk(s), Ui.below(ctx, -1));
        }
        return card;
    }

    /* ------------------------------------------------------------------ the charts, when their rows are on show */

    private void loadVisible() {
        if (scroll == null) {
            return;
        }
        int[] top = new int[2];
        int[] at = new int[2];
        ((View) scroll).getLocationOnScreen(top);
        for (Slot s : slots) {
            if (s.loaded) {
                continue;
            }
            s.chart.getLocationOnScreen(at);
            if (s.chart.getHeight() > 0 && at[1] + s.chart.getHeight() > top[1] && at[1] < top[1] + scroll.getHeight()) {
                s.loaded = true;
                List<ChargeMath.Pt> pts = minis.of(s.summary);
                if (pts == null || !s.chart.set(pts, s.summary.durationMs)) {
                    s.chart.setVisibility(View.INVISIBLE);
                }
            }
        }
    }
}
