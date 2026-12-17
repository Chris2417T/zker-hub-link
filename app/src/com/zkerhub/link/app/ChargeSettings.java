package com.zkerhub.link.app;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The rows of the Settings "Charging" tab (charge-tracker E4, C3, C5; settings-tidy C1-C8): the Now line, the tracker on or off, and under it how long to wait for
 * the plug after parking (Off, or 1 to 30 minutes, default 5) and how long to wait while plugged with no current (Off, or 1 to 24 hours, default 12), shown
 * only while it is on; the optional typed battery capacity, a slider shown only while its switch is on. They
 * read and write the tracker's own store ({@link ChargeStore.Prefs}), not the settings codec, so Reset all and Undo never touch them. The limits and
 * the words are {@link ChargeText}'s; the steppers repeat while held, as the others do.
 */
final class ChargeSettings {
    /** What a stepper does: one step in a direction (false when the end of the range was reached) and the text it shows. */
    private interface Step {
        boolean by(int dir);

        String show();
    }

    /** The rows' labels and sub-lines, each sub under {@link Theme#LABEL_MAX_CHARS} characters so it wraps whole. */
    static final String WAIT_LABEL = "Wait for the plug after parking";
    static final String PLUG_LABEL = "Wait for a scheduled charge";
    static final String ON_SUB = "Records voltage, current and power while the car charges, and stops by itself. Off: nothing is recorded.";
    static final String WAIT_SUB = "After you park and the screen sleeps, keep watching this long for the plug. Off: don't watch.";
    static final String PLUG_SUB = "Plugged in with no current yet: keep waiting this long. Off: stop after 2 minutes.";
    static final String CAP_ON_SUB = "Replaces the car's size in all charges.";
    static final String CAP_SUB = "Used for the energy that went into the battery, in all charges, old and new.";

    static final String KEEP_LABEL = "Charges kept in History";
    static final String KEEP_SUB = "Older charges move to the archive by themselves, compressed. Nothing is lost, and you can restore any of them.";
    static final String UNLIMITED_NOTE = "Nothing is archived by itself, so History keeps growing and gets slower to look through. A fast charge takes about 3 KB, a whole night on AC about 200 KB.";
    /** {@link #choose} stored the choice at once. */
    static final int STORED = -1;

    private static final String JOIN = " \u00b7 ";

    private final Context context;
    private final Widgets widgets;
    private final ChargeStore.Prefs store;

    ChargeSettings(Context context, Widgets widgets, ChargeStore.Prefs store) {
        this.context = context;
        this.widgets = widgets;
        this.store = store;
    }

    /**
     * The Battery size card's rows (CP37), label and value: what the car gave, the size in use and where it is from, and what 1 % of battery is; the last
     * row is left out when no size is in use. Worked out with the same sums as the "i" pane ({@link ChargeFace#sizeText}).
     */
    static String[][] sizeRows(double raw, boolean typedOn, double typedKwh) {
        double car = ChargeTrip.carKwh(raw);
        boolean typed = typedOn && typedKwh > 0;
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"Read from the car", Double.isNaN(raw) ? "Not read yet" : ChargeTrip.rawText(raw) + " Ah"});
        if (typed) {
            rows.add(new String[] {"Size in use", halvesText(capacityHalves(typedKwh)) + JOIN + "yours"});
            rows.add(new String[] {"1 % of battery", ChargeFace.fix2(typedKwh / Theme.CHARGE_PERCENT) + " kWh"});
        } else if (!Double.isNaN(car)) {
            rows.add(new String[] {"Size in use", ChargeFace.fix1(car) + " kWh" + JOIN + "from the car"});
            rows.add(new String[] {"1 % of battery", ChargeFace.fix2(raw / Theme.CHARGE_PERCENT) + " Ah" + JOIN + ChargeFace.fix2(car / Theme.CHARGE_PERCENT) + " kWh"});
        } else {
            rows.add(new String[] {"Size in use", "Not set"});
        }
        return rows.toArray(new String[0][]);
    }

    /** The muted line under the Battery size card: the sum when the car's reading is usable, else when the app reads it. */
    static String sizeNote(double raw) {
        double car = ChargeTrip.carKwh(raw);
        if (Double.isNaN(car)) {
            return "The app reads it when a charge starts or the charge page is open. Until then you can set your own.";
        }
        return ChargeTrip.rawText(raw) + " Ah \u00d7 " + (long) Theme.CHARGE_PACK_VOLTS + " V (published) = " + ChargeFace.fix1(car)
                + " kWh. Every charge, old and new, is worked out with the size in use.";
    }

    /** The page's lead line: what the stored settings come to (C1); no capacity is named while none is stored. */
    static String nowLine(boolean on, long waitMinutes, long plugHours, boolean typed, double kwh) {
        return nowLine(on, waitMinutes, plugHours, typed, kwh, Double.NaN);
    }

    /** {@link #nowLine(boolean, long, long, boolean, double)} that also names the car's size when that is the one in use (CP32). */
    static String nowLine(boolean on, long waitMinutes, long plugHours, boolean typed, double kwh, double carKwh) {
        if (!on) {
            return "Now: off";
        }
        String line = "Now: on" + JOIN + "plug wait " + ChargeText.waitLabel(waitMinutes) + JOIN + "scheduled-charge wait " + ChargeText.plugLabel(plugHours);
        if (typed && !Double.isNaN(kwh)) {
            return line + JOIN + "capacity " + halvesText(capacityHalves(kwh)) + " (yours)";
        }
        return !typed && !Double.isNaN(carKwh) ? line + JOIN + "capacity " + ChargeText.number(carKwh) + " kWh (from the car)" : line;
    }

    /** The waits belong to the tracker: they show only while it is on (C3). */
    static boolean waitsShown(boolean enabled) {
        return enabled;
    }

    /** The capacity slider belongs to the own-capacity switch (C7). */
    static boolean capacityShown(boolean typed) {
        return typed;
    }

    /** The rules the dependants are added with: they only read the store (Z8). */
    static Dependents.Rule waitsRule(final ChargeStore.Prefs store) {
        return new Dependents.Rule() {
            @Override
            public boolean applies() {
                return waitsShown(store.enabled());
            }
        };
    }

    static Dependents.Rule capacityRule(final ChargeStore.Prefs store) {
        return new Dependents.Rule() {
            @Override
            public boolean applies() {
                return capacityShown(store.capacityTyped());
            }
        };
    }

    /** The slider's stored value as it shows: brought inside the range, never written back (Z14). */
    static Widgets.Value capacityValue(final ChargeStore.Prefs store) {
        return new Widgets.Value() {
            @Override
            public long get() {
                return capacityHalves(store.capacityKwh());
            }
        };
    }

    /** One tap of - or +: from the value as it shows; false at the end of the range, and then nothing is stored. */
    static boolean stepHalves(ChargeStore.Prefs store, int dir) {
        long now = capacityHalves(store.capacityKwh());
        long next = SliderGesture.nudge(now, dir, capacityHalves(Theme.CHARGE_CAP_MIN_KWH), capacityHalves(Theme.CHARGE_CAP_MAX_KWH), 1);
        if (next == now) {
            return false;
        }
        setHalves(store, next);
        return true;
    }

    /** A drag moved the slider: store the half, then the Now line says the new capacity (the drag does not refresh the page). */
    static void dragTo(ChargeStore.Prefs store, long halves, Runnable showNow) {
        setHalves(store, halves);
        showNow.run();
    }

    /** The tracker switch: it stores the flag and nothing else, so the waits come back as they were (Z8). */
    static void toggleTracker(ChargeStore.Prefs store) {
        store.setEnabled(!store.enabled());
    }

    /** The own-capacity switch: on with none stored gives the start value; off keeps the stored one (Z8). */
    static void toggleCapacity(ChargeStore.Prefs store) {
        boolean on = !store.capacityTyped();
        store.setCapacityTyped(on);
        if (on && Double.isNaN(store.capacityKwh())) {
            double car = ChargeTrip.carKwh(store.carCapacityRaw());
            // the half the slider shows, so the card, the Now line, the note and the sums all say the same size
            store.setCapacity(Double.isNaN(car) ? ChargeText.stepCapacity(Double.NaN, 1) : capacityHalves(car) * Theme.CHARGE_CAP_STEP_KWH);
        }
    }

    /** The slider counts halves of a kWh: the stored capacity as it shows, brought inside the range and the start value when none; reading never stores (Z14). */
    static long capacityHalves(double kwh) {
        double shown = Double.isNaN(kwh) ? Theme.CHARGE_CAP_START_KWH : Math.max(Theme.CHARGE_CAP_MIN_KWH, Math.min(Theme.CHARGE_CAP_MAX_KWH, kwh));
        return Math.round(shown / Theme.CHARGE_CAP_STEP_KWH);
    }

    /** The text of the slider's value bubble and of its row: the same words (ST7 a). */
    static Widgets.Format capacityFormat() {
        return new Widgets.Format() {
            @Override
            public String of(long halves) {
                return halvesText(halves);
            }
        };
    }

    static String halvesText(long halves) {
        return ChargeText.number(halves * Theme.CHARGE_CAP_STEP_KWH) + " kWh";
    }

    static void setHalves(ChargeStore.Prefs store, long halves) {
        store.setCapacity(halves * Theme.CHARGE_CAP_STEP_KWH);
    }

    /** The choice's name: the count, or Unlimited. */
    static String keepName(int option) {
        return option == Theme.CHARGE_KEEP_UNLIMITED ? "Unlimited" : String.valueOf(option);
    }

    /**
     * A tap on a choice of the kept limit (CP8): a limit that would archive charges stores nothing and returns how many, for the question; any other is stored
     * at once and gives {@link #STORED}.
     */
    static int choose(ChargeStore.Prefs store, ChargeLog log, int option) {
        if (option == store.keptLimit()) {
            return STORED;
        }
        int count = option == Theme.CHARGE_KEEP_UNLIMITED ? 0 : log.wouldArchive(option);
        if (count > 0) {
            return count;
        }
        store.setKeptLimit(option);
        return STORED;
    }

    /** The answer yes: the limit is stored and what is past it starts moving to the archive on a thread of its own; null when nothing moves. */
    static ChargeLog.Batch confirm(ChargeStore.Prefs store, ChargeLog log, int option) {
        store.setKeptLimit(option);
        ChargeLog.Batch b = log.archiveOverLimit();
        return b.total() == 0 ? null : b.start();
    }

    /**
     * Which of {@link #rows()} start no group of their own, a j (CP38): the two waits join the tracker, the slider its switch. Same order as the rows.
     */
    static final String JOINED = "..jj...j.";

    /** Whether row {@code i} of {@link #rows()} joins the one before it. */
    static boolean joined(int i) {
        return JOINED.substring(i, i + 1).equals("j");
    }

    /** The charging pages' button to this tab (CP38). */
    static final String BUTTON = "Charging settings";

    /** The row the right column starts at, with the Battery size card (CP38): from there on every row is on the right, shown or hidden. */
    static final int RIGHT_FROM = 5;

    /** The page's rows, in order: the Now line, tracker, waits, Charges kept (left); Battery size card, own-size switch, slider, note (right). */
    List<View> rows() {
        List<View> rows = new ArrayList<>();
        final TextView now = Ui.text(context, "", false, true);
        Runnable showNow = new Runnable() {
            @Override
            public void run() {
                if (sizeShow != null) {
                    sizeShow.run();
                }
                now.setText(nowLine(store.enabled(), store.waitMinutes(), store.plugHours(), store.capacityTyped(), store.capacityKwh(), ChargeTrip.carKwh(store.carCapacityRaw())));
            }
        };
        widgets.watch(showNow);
        rows.add(now);
        rows.add(switchRow("Charging tracker", ON_SUB, new Flag() {
            @Override
            public boolean on() {
                return store.enabled();
            }

            @Override
            public void flip() {
                toggleTracker(store);
            }
        }));
        Dependents.Rule waits = waitsRule(store);
        rows.add(widgets.dependent(stepRow(WAIT_LABEL, WAIT_SUB, new Step() {
            @Override
            public boolean by(int dir) {
                long next = ChargeText.stepWait(store.waitMinutes(), dir);
                boolean changed = next != store.waitMinutes();
                store.setWaitMinutes(next);
                return changed;
            }

            @Override
            public String show() {
                return ChargeText.waitLabel(store.waitMinutes());
            }
        }), waits));
        rows.add(widgets.dependent(stepRow(PLUG_LABEL, PLUG_SUB, new Step() {
            @Override
            public boolean by(int dir) {
                long next = ChargeText.stepPlug(store.plugHours(), dir);
                boolean changed = next != store.plugHours();
                store.setPlugHours(next);
                return changed;
            }

            @Override
            public String show() {
                return ChargeText.plugLabel(store.plugHours());
            }
        }), waits));
        rows.add(keptCard());
        rows.add(sizeCard());
        rows.add(switchRow("Use my own battery capacity", CAP_ON_SUB, new Flag() {
            @Override
            public boolean on() {
                return store.capacityTyped();
            }

            @Override
            public void flip() {
                toggleCapacity(store);
            }
        }));
        rows.add(widgets.dependent(capacitySlider(showNow), capacityRule(store)));
        rows.add(widgets.note("Read-only on the car."));
        return rows;
    }

    /** Redraws the Battery size card; set once the card is built, run by the Now line's refresher so a slider drag moves it too. */
    private Runnable sizeShow;

    /**
     * The Battery size card (CP37), above the own-size switch: the car's reading, the size in use and what 1 % is, from {@link #sizeRows}. It follows the
     * switch and the slider, and a reading that arrives while the tab is open: the tab asks the car once, off the drawing path, when none is stored.
     */
    private LinearLayout sizeCard() {
        final LinearLayout body = Ui.column(context);
        sizeShow = new Runnable() {
            @Override
            public void run() {
                body.removeAllViews();
                for (String[] row : sizeRows(store.carCapacityRaw(), store.capacityTyped(), store.capacityKwh())) {
                    LinearLayout line = Ui.row(context);
                    line.addView(Ui.text(context, row[0], false, false), new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
                    line.addView(Ui.text(context, row[1], false, false), Ui.wrap(context, false));
                    body.addView(line, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
                }
                body.addView(Ui.text(context, sizeNote(store.carCapacityRaw()), false, true), Ui.below(context, -1));
            }
        };
        widgets.watch(sizeShow);
        if (Double.isNaN(ChargeTrip.carKwh(store.carCapacityRaw()))) {
            readLate();
        }
        return widgets.wide("Battery size", "", body);
    }

    /** The tab's late reading: the first ask only wakes the car's link, so it asks again, at most {@link Theme#CHARGE_LATE_ASKS} times, until a size is stored. */
    static final class LateRead {
        private int asks;

        /** One ask; true when another is due (no size stored yet and asks left). */
        boolean step(ChargeReader.Source source, ChargeStore store) {
            ChargeTrip.takeCapacity(source, store);
            asks++;
            return Double.isNaN(ChargeTrip.carKwh(store.carCapacityRaw())) && asks < Theme.CHARGE_LATE_ASKS;
        }
    }

    /** Which tab's asking is the live one: a tab built again starts a new count and the older asking ends at its next turn. */
    private static int lateGeneration;

    /** Asks the car for its size on its own threads, one at a time, and redraws the card on the page's thread when the stored figure changed. */
    private void readLate() {
        lateAsk(++lateGeneration, new LateRead());
    }

    private void lateAsk(final int generation, final LateRead late) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final double before = store.carCapacityRaw();
                final boolean again = late.step(ChargeReader.real(), store);
                Anim.after(Theme.Timing.CHARGE_PAGE, new Runnable() {
                    @Override
                    public void run() {
                        if (generation != lateGeneration) {
                            return;
                        }
                        if (Double.compare(before, store.carCapacityRaw()) != 0) {
                            widgets.refreshAll();
                        }
                        if (again) {
                            lateAsk(generation, late);
                        }
                    }
                });
            }
        }, "charge-size-read").start();
    }

    private int asked = STORED;
    private int askedOption;
    private ChargeLog.Batch moving;

    /** The kept-limit card: the five choices, the warning under Unlimited, and the question that a lower limit asks first. */
    private LinearLayout keptCard() {
        final ChargeLog log = new ChargeLog(new ChargeStatus(context).dir(), store);
        final ChoiceRow chips = new ChoiceRow(context);
        final LinearLayout under = Ui.column(context);
        final List<TextView> buttons = new ArrayList<>();
        for (final int option : Theme.CHARGE_KEEP_OPTIONS) {
            TextView b = Ui.button(context, keepName(option), false, new Runnable() {
                @Override
                public void run() {
                    if (moving == null) {
                        asked = choose(store, log, option);
                        askedOption = option;
                        widgets.refreshAll();
                    }
                }
            });
            buttons.add(b);
            chips.addView(b);
        }
        LinearLayout control = Ui.column(context);
        control.addView(chips, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        control.addView(under, Ui.below(context, -1));
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < buttons.size(); i++) {
                    Ui.mark(context, buttons.get(i), Theme.CHARGE_KEEP_OPTIONS[i] == store.keptLimit());
                }
                under.removeAllViews();
                if (moving != null) {
                    under.addView(Ui.text(context, "Moving " + ChargeHistory.count(moving.total()) + " to the archive…", false, false));
                } else if (asked != STORED) {
                    under.addView(question(log));
                } else if (store.keptLimit() == Theme.CHARGE_KEEP_UNLIMITED) {
                    TextView warn = Ui.text(context, UNLIMITED_NOTE, false, false);
                    warn.setTextColor(Theme.amber);
                    under.addView(warn);
                }
            }
        });
        return widgets.wide(KEEP_LABEL, KEEP_SUB, control);
    }

    private View question(final ChargeLog log) {
        LinearLayout row = Ui.row(context);
        row.addView(Ui.text(context, ChargeHistory.keepQuestion(askedOption, asked), false, false), new LinearLayout.LayoutParams(0, Theme.WINDOW_WRAP, 1f));
        row.addView(Ui.button(context, "Keep " + keepName(store.keptLimit()), false, new Runnable() {
            @Override
            public void run() {
                asked = STORED;
                widgets.refreshAll();
            }
        }), Ui.wrap(context, true));
        row.addView(Ui.button(context, "Change to " + keepName(askedOption), true, new Runnable() {
            @Override
            public void run() {
                asked = STORED;
                moving = confirm(store, log, askedOption);
                widgets.refreshAll();
                if (moving != null) {
                    watchMoving();
                }
            }
        }), Ui.wrap(context, true));
        return row;
    }

    /** Looks at the batch until it has ended, then shows the card again. */
    private void watchMoving() {
        Anim.after(Theme.Timing.CHARGE_PAGE, new Runnable() {
            @Override
            public void run() {
                if (moving != null && !moving.finished()) {
                    watchMoving();
                    return;
                }
                moving = null;
                widgets.refreshAll();
            }
        });
    }

    /**
     * The capacity slider with its - and + : built from the slider's parts, not {@code Widgets.sliderOf}, as the tracker's settings are outside Undo and
     * that route would float a Saved pill with an Undo that restores nothing (ST6). A drag also redraws the Now line.
     */
    private LinearLayout capacitySlider(final Runnable showNow) {
        final long lo = capacityHalves(Theme.CHARGE_CAP_MIN_KWH);
        final long hi = capacityHalves(Theme.CHARGE_CAP_MAX_KWH);
        final Widgets.Value current = capacityValue(store);
        final Widgets.Spec spec = new Widgets.Spec("Battery capacity", lo, hi, 1, current, new String[0], null, Widgets.fixed(capacityHalves(Theme.CHARGE_CAP_START_KWH)), capacityFormat());
        final TextView value = widgets.sliderValue();
        final Slider track = widgets.newSlider(lo, hi, 1, spec.dflt, new Slider.Listener() {
            @Override
            public void begin() {
                widgets.dismissPill();
            }

            @Override
            public void set(long halves) {
                dragTo(store, halves, showNow);
                widgets.showValue(value, Widgets.line(spec, halves));
            }

            @Override
            public void lift() {
            }
        });
        track.marks(null, spec.format);
        Step step = new Step() {
            @Override
            public boolean by(int dir) {
                return stepHalves(store, dir);
            }

            @Override
            public String show() {
                return "";
            }
        };
        LinearLayout card = widgets.slideLayout(false, "Battery capacity", CAP_SUB, new HoldButton("−", -1, step).view, track, new HoldButton("+", 1, step).view, value);
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                long now = current.get();
                widgets.showSlider(track, value, now, Widgets.line(spec, now));
            }
        });
        return card;
    }

    private interface Flag {
        boolean on();

        void flip();
    }

    /** A card with a switch; a tap anywhere on it flips the stored flag. */
    private LinearLayout switchRow(String label, String sub, final Flag flag) {
        final SwitchView sw = new SwitchView(context);
        LinearLayout card = widgets.custom(label, sub, sw);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flag.flip();
                widgets.refreshAll();
            }
        });
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                sw.set(flag.on());
            }
        });
        return card;
    }

    /** A card with minus, the value and plus; holding a button repeats until the end of the range. */
    private LinearLayout stepRow(String label, String sub, final Step step) {
        LinearLayout r = Ui.row(context);
        final TextView value = Ui.text(context, "", true, false);
        value.setGravity(Theme.GRAVITY_CENTER);
        r.addView(new HoldButton("−", -1, step).view, Ui.wrap(context, false));
        r.addView(value, new LinearLayout.LayoutParams(Ui.dpk(context, Theme.VALUE_WIDTH_DP), Theme.WINDOW_WRAP));
        r.addView(new HoldButton("+", 1, step).view, Ui.wrap(context, false));
        LinearLayout card = widgets.custom(label, sub, r);
        widgets.watch(new Runnable() {
            @Override
            public void run() {
                value.setText(step.show());
            }
        });
        return card;
    }

    /** One of the two buttons of a stepper: a press steps, a hold repeats after the hold delay, a release or the page leaving stops it. */
    private final class HoldButton implements Hold, View.OnTouchListener {
        final TextView view;
        private final int direction;
        private final Step step;
        private final Anim.Every every;
        private final Runnable begin;

        HoldButton(String sign, int direction, Step step) {
            this.direction = direction;
            this.step = step;
            view = Ui.button(context, sign, false, null);
            view.setOnTouchListener(this);
            every = new Anim.Every(Theme.Timing.HOLD_REPEAT, new Runnable() {
                @Override
                public void run() {
                    if (!once()) {
                        release();
                    }
                }
            });
            begin = new Runnable() {
                @Override
                public void run() {
                    every.start();
                }
            };
            widgets.track(this, false);
        }

        private boolean once() {
            boolean changed = step.by(direction);
            widgets.refreshAll();
            return changed;
        }

        private void release() {
            Anim.cancel(begin);
            every.stop();
        }

        @Override
        public void done(boolean show) {
            release();
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.setBackground(Ui.appEdged(context, Theme.line));
                if (once()) {
                    Anim.after(Theme.Timing.HOLD_DELAY, begin);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                release();
                v.setBackground(Ui.appEdged(context, Theme.raised));
                return true;
            }
            return false;
        }
    }
}
