package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The right column of the This charge page, as drawn (charging-page CP9): the header line, the battery card, four tiles, So far or Session summary, the
 * efficiency card, and Add details. It is built once per build of the page; {@link #apply} writes a {@link ChargeShow.Page} into it (every two seconds)
 * and {@link #frame} the parts that move (on each display frame, while the page asks for frames). It decides nothing about what is shown.
 */
final class ChargeSide {
    /** The charger box's hint: its unit, whole in a box of {@link Theme#CHARGE_INPUT_WIDE_DP}. */
    static final String HINT_CHARGER = "kWh";

    /** What a tap on the column asks of the page. */
    interface Actions {
        void info();

        void provider();

        void share();

        void save();

        void start();
    }

    private static final String SPACE = " ";
    private final Context ctx;
    private final Actions actions;
    private final boolean shareOn;
    private final LinearLayout column;
    private final TextView date;
    private final TextView badge;
    private final TextView provider;
    private final TextView pillText;
    private final View pillDot;
    private final LinearLayout pill;
    private final ChargeFigureView soc;
    private final TextView rightA;
    private final TextView rightB;
    private final TextView rightC;
    private final ChargeBarView bar;
    private final LinearLayout batteryCard;
    private final LinearLayout tilesRow;
    private final LinearLayout[] tiles = new LinearLayout[4];
    private final TextView[] tileLabels = new TextView[4];
    private final ChargeFigureView[] tileFigures = new ChargeFigureView[4];
    private final LinearLayout rowsCard;
    private final TextView rowsTitle;
    private final View shareButton;
    private final TextView lateLine;
    private final LinearLayout rowsBox;
    private final LinearLayout effCard;
    private final LinearLayout effBar;
    private final TextView effGreen;
    private final View effAmber;
    private final View effGrey;
    private final LinearLayout effRows;
    private final TextView effBlank;
    private final LinearLayout detailsCard;
    private final TextView detailsTitle;
    private final TextView providerLabel;
    private final TextView providerBox;
    private final TextView hint;
    private final LinearLayout chargerColumn;
    private final EditText chargerBox;
    private final TextView saveButton;
    private final LinearLayout emptyCard;
    private final TextView stateLine;
    private final TextView startButton;
    private final TextView note;
    private ChargeShow.Page page;
    private boolean quiet;

    ChargeSide(Context context, Actions actions, boolean shareOn, final ChargeTyped typed) {
        this.ctx = context;
        this.actions = actions;
        this.shareOn = shareOn;
        column = Ui.column(context);
        LinearLayout head = Ui.row(context);
        date = Ui.text(context, "", true, false);
        date.setTypeface(Typeface.DEFAULT_BOLD);
        date.setSingleLine(true);
        head.addView(date, Ui.wrap(context, false));
        badge = Ui.text(context, "", false, false);
        badge.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        int hp = Ui.dp(context, Theme.SPACE_S_DP);
        int vp = Ui.dp(context, Theme.SPACE_XS_DP) / 2;
        badge.setPadding(hp, vp, hp, vp);
        head.addView(badge, Ui.wrap(context, true));
        provider = Ui.text(context, "", false, true);
        provider.setSingleLine(true);
        provider.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams pAt = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        pAt.leftMargin = Ui.dpk(context, Theme.TARGET_GAP_DP);
        head.addView(provider, pAt);
        pill = Ui.row(context);
        int pillPad = Ui.dp(context, Theme.SPACE_M_DP);
        pill.setPadding(pillPad, 0, pillPad, 0);
        pillDot = new View(context);
        pillText = Ui.text(context, "", false, false);
        pillText.setSingleLine(true);
        LinearLayout.LayoutParams dotAt = new LinearLayout.LayoutParams(Ui.dp(context, Theme.SPACE_S_DP), Ui.dp(context, Theme.SPACE_S_DP));
        pill.addView(pillDot, dotAt);
        pillText.setPadding(Ui.dp(context, Theme.SPACE_S_DP), 0, 0, 0);
        pill.addView(pillText, Ui.wrap(context, false));
        LinearLayout.LayoutParams pillAt = new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Ui.dp(context, Theme.CHARGE_PILL_H_DP));
        pillAt.leftMargin = Ui.dpk(context, Theme.TARGET_GAP_DP);
        head.addView(pill, pillAt);
        column.addView(head, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));

        batteryCard = Ui.card(context);
        batteryCard.setPadding(0, 0, 0, 0);
        LinearLayout socRow = Ui.row(context);
        int pad = Ui.dp(context, Theme.SPACE_M_DP);
        socRow.setPadding(pad, pad, pad, 0);
        soc = new ChargeFigureView(context, Theme.CHARGE_SOC_SP, Theme.CHARGE_SOC_UNIT_SP);
        socRow.addView(soc, new LinearLayout.LayoutParams(Theme.WINDOW_WRAP, Theme.WINDOW_WRAP));
        socRow.addView(new View(context), new LinearLayout.LayoutParams(0, 0, 1f));
        rightA = Ui.text(context, "", false, false);
        rightB = Ui.text(context, "", false, false);
        rightC = Ui.text(context, "", false, false);
        for (TextView t : new TextView[] {rightA, rightB, rightC}) {
            t.setTextSize(Theme.CHARGE_HEAD_SP);
            socRow.addView(t, Ui.wrap(context, false));
        }
        rightB.setTypeface(Typeface.DEFAULT_BOLD);
        batteryCard.addView(socRow, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        bar = new ChargeBarView(context);
        batteryCard.addView(bar, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        column.addView(batteryCard, Ui.cardBelow(context, -1));

        tilesRow = Ui.row(context);
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout t = Ui.column(context);
            t.setBackground(Ui.box(context, Theme.raised));
            int tp = Ui.dp(context, Theme.SPACE_M_DP);
            t.setPadding(tp, Ui.dp(context, Theme.SPACE_S_DP), tp, Ui.dp(context, Theme.SPACE_S_DP));
            tileLabels[i] = Ui.text(context, "", false, true);
            tileLabels[i].setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
            tileLabels[i].setSingleLine(true);
            t.addView(tileLabels[i], new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
            tileFigures[i] = new ChargeFigureView(context, Theme.TEXT_TITLE_SP, Theme.TEXT_SECONDARY_SP);
            t.addView(tileFigures[i], new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
            tiles[i] = t;
            tilesRow.addView(t, Ui.weighted(context, 1, i > 0));
        }
        column.addView(tilesRow, Ui.cardBelow(context, -1));

        rowsCard = Ui.card(context);
        LinearLayout titleRow = Ui.row(context);
        rowsTitle = Ui.text(context, "", false, false);
        rowsTitle.setTextSize(Theme.CHARGE_HEAD_SP);
        rowsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(rowsTitle, Ui.wrap(context, false));
        titleRow.addView(info(), infoAt());
        titleRow.addView(new View(context), new LinearLayout.LayoutParams(0, 0, 1f));
        shareButton = shareButton();
        titleRow.addView(shareButton, Ui.wrap(context, true));
        rowsCard.addView(titleRow, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        lateLine = Ui.text(context, "", false, false);
        lateLine.setTextColor(Theme.amber);
        rowsCard.addView(lateLine, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        rowsBox = Ui.column(context);
        rowsCard.addView(rowsBox, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        column.addView(rowsCard, Ui.cardBelow(context, -1));

        effCard = Ui.card(context);
        LinearLayout effTitle = Ui.row(context);
        TextView et = Ui.text(context, "Efficiency", false, false);
        et.setTextSize(Theme.CHARGE_HEAD_SP);
        et.setTypeface(Typeface.DEFAULT_BOLD);
        effTitle.addView(et, Ui.wrap(context, false));
        effTitle.addView(info(), infoAt());
        effCard.addView(effTitle, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        effBar = Ui.row(context);
        effGreen = Ui.text(context, "", false, false);
        effGreen.setTextColor(Theme.onAccent);
        effGreen.setTypeface(Typeface.DEFAULT_BOLD);
        effGreen.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        effGreen.setSingleLine(true);
        effGreen.setBackground(Ui.box(context, Theme.osmGreen));
        effGreen.setPadding(Ui.dp(context, Theme.SPACE_S_DP), 0, 0, 0);
        effGreen.setGravity(Theme.GRAVITY_LEFT_CENTER);
        effAmber = new View(context);
        effAmber.setBackground(Ui.box(context, Theme.amber));
        effGrey = new View(context);
        effGrey.setBackground(Ui.box(context, Theme.pageMuted));
        effBar.setBackground(Ui.box(context, Theme.raised));
        int barH = Ui.dp(context, Theme.CHARGE_EFF_BAR_H_DP);
        effBar.addView(effGreen, new LinearLayout.LayoutParams(0, barH, 1f));
        effBar.addView(effAmber, new LinearLayout.LayoutParams(0, barH, 0f));
        effBar.addView(effGrey, new LinearLayout.LayoutParams(0, barH, 0f));
        effCard.addView(effBar, Ui.below(context, -1));
        effRows = Ui.column(context);
        effCard.addView(effRows, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        effBlank = Ui.text(context, "", false, true);
        effCard.addView(effBlank, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        column.addView(effCard, Ui.cardBelow(context, -1));

        detailsCard = Ui.card(context);
        detailsTitle = Ui.text(context, "Add details", false, false);
        detailsTitle.setTextSize(Theme.CHARGE_HEAD_SP);
        detailsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        detailsCard.addView(detailsTitle, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        LinearLayout fields = Ui.row(context);
        chargerColumn = Ui.column(context);
        TextView cl = label("Charger showed");
        chargerColumn.addView(cl, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        chargerBox = new EditText(context);
        chargerBox.setHint(HINT_CHARGER);
        chargerBox.setSingleLine(true);
        chargerBox.setTextSize(Theme.TEXT_PRIMARY_SP);
        chargerBox.setTextColor(Theme.pageInk);
        chargerBox.setHintTextColor(Theme.pageMuted);
        chargerBox.setMinHeight(Ui.dp(context, Theme.APP_TOUCH_DP));
        chargerBox.setBackground(Ui.edged(context, Theme.pageBg, Theme.control));
        ((View) chargerBox).setPadding(Ui.dp(context, Theme.SPACE_M_DP), 0, Ui.dp(context, Theme.SPACE_M_DP), 0);
        chargerBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (!quiet) {
                    typed.chargerTyped(e.toString());
                }
            }
        });
        LinearLayout.LayoutParams chargerAt = new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP);
        chargerAt.topMargin = Ui.dp(context, Theme.SPACE_S_DP);
        chargerColumn.addView(chargerBox, chargerAt);
        fields.addView(chargerColumn, new LinearLayout.LayoutParams(Ui.dp(context, Theme.CHARGE_INPUT_WIDE_DP), Theme.WINDOW_WRAP));
        LinearLayout providerColumn = Ui.column(context);
        providerLabel = label("Provider");
        providerColumn.addView(providerLabel, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        providerBox = Ui.text(context, "", true, false);
        providerBox.setTextSize(Theme.APP_CHIP_TEXT_SP);
        providerBox.setSingleLine(true);
        providerBox.setEllipsize(TextUtils.TruncateAt.END);
        providerBox.setMinHeight(Ui.dp(context, Theme.APP_TOUCH_DP));
        providerBox.setGravity(Theme.GRAVITY_LEFT_CENTER);
        providerBox.setPadding(Ui.dp(context, Theme.SPACE_M_DP), 0, Ui.dp(context, Theme.SPACE_M_DP), 0);
        providerBox.setBackground(Ui.edged(context, Theme.pageBg, Theme.control));
        providerBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChargeSide.this.actions.provider();
            }
        });
        LinearLayout.LayoutParams provBoxAt = new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP);
        provBoxAt.topMargin = Ui.dp(context, Theme.SPACE_S_DP);
        providerColumn.addView(providerBox, provBoxAt);
        LinearLayout.LayoutParams pcAt = new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f);
        pcAt.leftMargin = Ui.dpk(context, Theme.TARGET_GAP_DP);
        fields.addView(providerColumn, pcAt);
        saveButton = Ui.button(context, "Save", true, new Runnable() {
            @Override
            public void run() {
                ChargeSide.this.actions.save();
            }
        });
        LinearLayout.LayoutParams svAt = Ui.wrap(context, true);
        svAt.gravity = Theme.GRAVITY_BOTTOM;
        fields.addView(saveButton, svAt);
        detailsCard.addView(fields, Ui.below(context, -1));
        hint = Ui.text(context, "", false, true);
        detailsCard.addView(hint, Ui.below(context, -1));
        column.addView(detailsCard, Ui.cardBelow(context, -1));

        emptyCard = Ui.card(context);
        stateLine = Ui.text(context, "", true, false);
        stateLine.setTypeface(Typeface.DEFAULT_BOLD);
        emptyCard.addView(stateLine, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        column.addView(emptyCard, Ui.cardBelow(context, -1));
        startButton = Ui.button(context, "Start tracking", true, new Runnable() {
            @Override
            public void run() {
                ChargeSide.this.actions.start();
            }
        });
        column.addView(startButton, Ui.below(context, Theme.WINDOW_WRAP));
        note = Ui.text(context, "", false, true);
        column.addView(note, Ui.below(context, -1));
    }

    private TextView label(String s) {
        TextView t = Ui.text(ctx, s, false, true);
        t.setTextSize(Theme.CHARGE_PLOT_TEXT_SP);
        return t;
    }

    private View info() {
        LinearLayout g = Ui.row(ctx);
        g.setGravity(Theme.GRAVITY_CENTER);
        g.addView(new ChargeGlyph(ctx, ChargeGlyph.INFO, Theme.accent), new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.SPACE_XL_DP), Ui.dp(ctx, Theme.SPACE_XL_DP)));
        g.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.info();
            }
        });
        return g;
    }

    /** The "i" is a 48 dp target that takes only the height of a line in its card, as drawn: it reaches half the difference above and below. */
    private LinearLayout.LayoutParams infoAt() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.CHARGE_INFO_DP), Ui.dp(ctx, Theme.CHARGE_INFO_DP));
        int reach = Theme.CHARGE_INFO_DP - Theme.SPACE_XL_DP;
        p.topMargin = -Ui.dp(ctx, reach) / 2;
        p.bottomMargin = p.topMargin;
        return p;
    }

    private View shareButton() {
        LinearLayout b = Ui.row(ctx);
        b.setBackground(Ui.appEdged(ctx, Theme.raised));
        b.setMinimumHeight(Ui.dp(ctx, Theme.APP_TOUCH_DP));
        int p = Ui.dpk(ctx, Theme.BUTTON_PAD_DP);
        b.setPadding(p, 0, p, 0);
        b.addView(new ChargeGlyph(ctx, ChargeGlyph.QR, Theme.pageInk), new LinearLayout.LayoutParams(Ui.dp(ctx, Theme.SPACE_XL_DP), Ui.dp(ctx, Theme.SPACE_XL_DP)));
        TextView t = Ui.text(ctx, "Share", false, false);
        t.setTextSize(Theme.APP_CHIP_TEXT_SP);
        LinearLayout.LayoutParams at = Ui.wrap(ctx, false);
        at.leftMargin = Ui.dp(ctx, Theme.SPACE_S_DP);
        b.addView(t, at);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.share();
            }
        });
        return b;
    }

    View view() {
        return column;
    }

    EditText chargerBox() {
        return chargerBox;
    }

    /** The "Start tracking" button's note: why it did nothing. */
    void say(String text) {
        note.setText(text);
    }

    private static int tone(int kind) {
        return kind == ChargeFace.POWER ? Theme.accent : kind == ChargeFace.VOLTS ? Theme.amber : kind == ChargeFace.AMPS ? Theme.osmGreen : kind == ChargeFace.PCT ? Theme.chargePct : Theme.pageInk;
    }

    private void paintPill(ChargeFace.Pill p) {
        int colour = Theme.pillColour(p.tone);
        GradientDrawable d = Ui.box(ctx, Theme.pillFill(p.tone));
        d.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), colour);
        pill.setBackground(d);
        pillDot.setBackground(Ui.dot(ctx, colour));
        pillText.setText(p.text);
    }

    /** Writes a page's texts and shapes into the column; the moving parts are left to {@link #frame}. */
    void apply(ChargeShow.Page p, boolean canStart, String stateText) {
        page = p;
        boolean none = p.none;
        for (int i = 0; i < column.getChildCount(); i++) {
            column.getChildAt(i).setVisibility(none ? View.GONE : View.VISIBLE);
        }
        emptyCard.setVisibility(none ? View.VISIBLE : View.GONE);
        startButton.setVisibility(canStart ? View.VISIBLE : View.GONE);
        note.setVisibility(View.VISIBLE);
        if (none) {
            stateLine.setText(stateText);
            return;
        }
        date.setText(p.date);
        badge.setVisibility(p.kind.isEmpty() ? View.GONE : View.VISIBLE);
        badge.setText(p.kind);
        int kc = ChargeShow.ac(p.kind) ? Theme.osmGreen : Theme.amber;
        badge.setTextColor(kc);
        GradientDrawable bd = Ui.box(ctx, Theme.raised);
        bd.setStroke(Ui.dp(ctx, Theme.CARD_BORDER_DP), kc);
        badge.setBackground(bd);
        provider.setText(p.provider);
        paintPill(p.pill);
        rightA.setText(p.battery.right[0]);
        rightB.setText(p.battery.right[1]);
        rightC.setText(p.battery.right[2]);
        bar.setVisibility(p.battery.bar() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tiles.length; i++) {
            tileLabels[i].setText(p.tiles[i].label);
            tileFigures[i].set(p.tiles[i].parts, tone(p.tiles[i].kind));
            ((View) tiles[i]).setAlpha(p.dimReadings && i < 3 ? Theme.CHARGE_STALE_PCT / (float) Theme.PERCENT : 1);
        }
        rowsTitle.setText(p.rowsTitle);
        shareButton.setVisibility(p.shareable && shareOn ? View.VISIBLE : View.GONE);
        Ui.say(lateLine, p.lateLine);
        rowsBox.removeAllViews();
        for (ChargeFace.Row r : p.rows) {
            rowsBox.addView(row(r.name, r.value, 0, false), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        }
        effCard.setVisibility(p.live ? View.GONE : View.VISIBLE);
        if (!p.live) {
            applySplit(p.split);
        }
        detailsCard.setVisibility(View.VISIBLE);
        detailsTitle.setVisibility(p.charger ? View.GONE : View.VISIBLE);
        chargerColumn.setVisibility(p.charger ? View.VISIBLE : View.GONE);
        saveButton.setVisibility(p.charger ? View.VISIBLE : View.GONE);
        providerLabel.setVisibility(View.VISIBLE);
        providerBox.setText(p.provider.isEmpty() ? "Add provider" : p.provider);
        providerBox.setTextColor(p.provider.isEmpty() ? Theme.accent : Theme.pageInk);
        Ui.say(hint, p.charger ? "" : p.hint);
        frame(null);
    }

    /** The kWh box shows {@code text}, without counting that as typing. */
    void box(String text) {
        if (!chargerBox.getText().toString().equals(text)) {
            quiet = true;
            chargerBox.setText(text);
            quiet = false;
        }
    }

    private LinearLayout row(String name, String value, int swatch, boolean colourName) {
        LinearLayout r = Ui.row(ctx);
        if (swatch != 0) {
            TextView sq = Ui.text(ctx, "■ ", false, false);
            sq.setTextColor(swatch);
            r.addView(sq, Ui.wrap(ctx, false));
        }
        TextView n = Ui.text(ctx, name, false, true);
        r.addView(n, new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        TextView v = Ui.text(ctx, value, false, false);
        v.setTextSize(Theme.CHARGE_HEAD_SP);
        v.setSingleLine(true);
        r.addView(v, Ui.wrap(ctx, true));
        return r;
    }

    private void applySplit(ChargeFace.Split s) {
        effRows.removeAllViews();
        boolean has = !Double.isNaN(s.pct);
        effBar.setVisibility(has ? View.VISIBLE : View.GONE);
        Ui.say(effBlank, has ? "" : s.blank);
        if (!has) {
            return;
        }
        effGreen.setText(ChargeFace.fix1(s.into) + " kWh into the battery");
        setWeight(effGreen, (float) ChargeFace.share(s.into, s.total));
        setWeight(effAmber, (float) ChargeFace.share(s.inside, s.total));
        setWeight(effGrey, (float) ChargeFace.share(s.before, s.total));
        effRows.addView(row(s.lossTitle(), ChargeFace.fix1(s.inside) + " kWh", Theme.amber, false), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        if (!Double.isNaN(s.before)) {
            effRows.addView(row("Lost before the car", ChargeFace.fix1(s.before) + " kWh", Theme.pageMuted, false), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        }
    }

    private void setWeight(View v, float w) {
        v.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(ctx, Theme.CHARGE_EFF_BAR_H_DP), w));
    }

    /** The moving parts at this moment: the big figure and the tiles' digits, the bar, the pill's dot, the glow and the finished figures' fade. */
    void frame(ChargeMotion m) {
        if (page == null || page.none) {
            return;
        }
        boolean live = page.live;
        ChargeMotion.Frame to = m == null ? page.frame : m.target();
        ChargeMotion.Frame was = m == null ? null : m.before();
        ChargeMotion.Frame shown = m == null ? page.frame : m.shown();
        float roll = m == null ? 1 : m.roll();
        float glow = m == null ? 0 : m.glow();
        float figures = m == null || !m.ended() ? 1 : m.figures();
        double soc = to == null ? Double.NaN : to.soc;
        this.soc.set(new String[] {page.battery.big, page.battery.estimate ? "" : "%"}, Theme.chargePct);
        if (live && was != null && !Double.isNaN(soc) && !Double.isNaN(was.soc) && roll < 1) {
            this.soc.roll(ChargeFace.fix1(was.soc), roll, ChargeMotion.rollsUp(ChargeFace.fix1(was.soc), ChargeFace.fix1(soc)));
        }
        if (live && to != null && was != null && roll < 1) {
            double[] now = {to.kw, to.volts, to.amps, to.kwh};
            double[] old = {was.kw, was.volts, was.amps, was.kwh};
            for (int i = 0; i < now.length; i++) {
                if (!Double.isNaN(now[i]) && !Double.isNaN(old[i])) {
                    String a = ChargeFace.fix1(old[i]);
                    String b = ChargeFace.fix1(now[i]);
                    tileFigures[i].roll(a, roll, ChargeMotion.rollsUp(a, b));
                }
            }
        }
        double shownSoc = shown == null ? Double.NaN : shown.soc;
        float light = live && !page.stale && m != null && to != null ? m.light(to.kw) : -1;
        bar.set(shownSoc, page.battery.start, page.battery.limit, light, glow, page.battery.startLabel, page.battery.limitLabel);
        pillDot.setAlpha(page.pill.breathes && m != null ? m.breath() : 1);
        float fade = figures;
        ((View) rowsCard).setAlpha(fade);
        ((View) effCard).setAlpha(fade);
                if (!live && m != null && m.ended() && fade < 1) {
            float k = m.countUp();
            if (!Double.isNaN(page.energyKwh)) {
                tileFigures[0].set(new String[] {ChargeFace.fix1(page.energyKwh * k), "kWh"}, tone(ChargeFace.POWER));
            }
            if (!Double.isNaN(page.efficiencyPct)) {
                tileFigures[3].set(new String[] {ChargeFace.fix1(page.efficiencyPct * k), "%"}, tone(ChargeFace.AMPS));
            }
        }
    }

    /** The Trip 2 strip's figures as spanned text for a cell: figures large, units small. */
    static SpannableString figure(String[] parts, int unitPct) {
        StringBuilder b = new StringBuilder();
        List<int[]> units = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 1 && !parts[i].isEmpty()) {
                b.append(SPACE);
                units.add(new int[] {b.length(), b.length() + parts[i].length()});
            }
            b.append(parts[i]);
        }
        SpannableString s = new SpannableString(b.toString());
        for (int[] u : units) {
            s.setSpan(new android.text.style.RelativeSizeSpan(unitPct / (float) Theme.PERCENT), u[0], u[1], Theme.SPAN_EXCLUSIVE);
        }
        return s;
    }
}
