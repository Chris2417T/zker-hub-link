package com.zkerhub.link.app;

import android.view.View;

/**
 * The seven Settings rows of the sign's rest, the same on Speed limit > Sign (the centre screen) and Speed limit > HUD (DECISIONS sign-fade SF1,
 * SF3, SF4; sign-no-limit NL1, NL3; sign-roll designer-01 section 5): hide when no limit is known, fade when not over the limit with its level and wait,
 * fade when the limit stays the same with its level and wait. Each fade switch's two sliders show only while it is on and keep their values when it is
 * off (SS4). Everything is stored at once, through the page's own Undo, Reset section and Reset all (the keys are in {@link SectionKeys} and
 * {@link SettingsCodec}); nothing here touches the drive, which reads the keys at its next tick.
 */
final class SignRestRows {
    /** Where a row goes: {@code joined} when it depends on the row before it, so a split into columns never comes between them. */
    interface Sink {
        void row(View row, boolean joined);
    }

    /** A "fade to" slider moved: the page's tile shows that level for a moment (O19). */
    interface Sample {
        void moved(int pct);
    }

    private SignRestRows() {
    }

    /** Adds the rows for the screen or the HUD to {@code sink}; {@code sample} is null where the page has no tile (P6). */
    static void add(final Widgets widgets, final AppPrefs prefs, final boolean hud, final Sample sample, Sink sink) {
        final String[] keys = hud ? SettingsCodec.SIGN_REST_HUD : SettingsCodec.SIGN_REST_SCREEN;
        sink.row(widgets.toggle("Hide when no limit is known", "The sign goes " + Theme.SIGN_NO_LIMIT_MS / Theme.MS_PER_S + " s after the limit is lost and comes back at once. "
                + (hud ? "Other HUD items stay." : "The buttons stay."), keys[0], new Widgets.Value() {
                    @Override
                    public long get() {
                        return prefs.signRest(hud).hideNoLimit ? 1 : 0;
                    }
                }), false);
        sink.row(widgets.toggle("Fade when not over the limit", "Dims the sign while you are at or under the limit. Full again at once when you go over.",
                keys[1], new Widgets.Value() {
                    @Override
                    public long get() {
                        return prefs.signRest(hud).fadeNot ? 1 : 0;
                    }
                }), false);
        sink.row(widgets.dependent(level("Not over: fade to", keys[2], Theme.SIGN_NOT_OVER_FADE_DEFAULT, widgets, prefs, sample, new Widgets.Value() {
            @Override
            public long get() {
                return prefs.signRest(hud).notPct;
            }
        }), notRule(prefs, hud)), true);
        sink.row(widgets.dependent(wait("Not over: after", "How long you have been at or under the limit", keys[3], Theme.SIGN_NOT_OVER_S_MIN,
                Theme.SIGN_NOT_OVER_S_MAX, Theme.SIGN_NOT_OVER_S_STEP, Theme.SIGN_NOT_OVER_S_DEFAULT, widgets, new Widgets.Value() {
                    @Override
                    public long get() {
                        return prefs.signRest(hud).notSec;
                    }
                }), notRule(prefs, hud)), true);
        sink.row(widgets.toggle("Fade when the limit stays the same", "Dims the sign once one limit has shown for a while. Full again when it changes or you go over.",
                keys[4], new Widgets.Value() {
                    @Override
                    public long get() {
                        return prefs.signRest(hud).fadeSame ? 1 : 0;
                    }
                }), false);
        sink.row(widgets.dependent(level("Same limit: fade to", keys[5], Theme.SIGN_SAME_FADE_DEFAULT, widgets, prefs, sample, new Widgets.Value() {
            @Override
            public long get() {
                return prefs.signRest(hud).samePct;
            }
        }), sameRule(prefs, hud)), true);
        sink.row(widgets.dependent(wait("Same limit: after", "How long the same limit has shown", keys[6], Theme.SIGN_SAME_S_MIN, Theme.SIGN_SAME_S_MAX,
                Theme.SIGN_SAME_S_STEP, Theme.SIGN_SAME_S_DEFAULT, widgets, new Widgets.Value() {
                    @Override
                    public long get() {
                        return prefs.signRest(hud).sameSec;
                    }
                }), sameRule(prefs, hud)), true);
    }

    private static Dependents.Rule notRule(AppPrefs prefs, boolean hud) {
        return new Dependents.Rule() {
            @Override
            public boolean applies() {
                return Applies.restRows(prefs.signRest(hud).fadeNot);
            }
        };
    }

    private static Dependents.Rule sameRule(AppPrefs prefs, boolean hud) {
        return new Dependents.Rule() {
            @Override
            public boolean applies() {
                return Applies.restRows(prefs.signRest(hud).fadeSame);
            }
        };
    }

    /** A "fade to" slider: the share of the sign's Opacity left, never under 10 % in all; it tells {@code sample} on each move. */
    private static android.widget.LinearLayout level(String label, final String key, int dflt, final Widgets widgets, final AppPrefs prefs, final Sample sample, Widgets.Value current) {
        return widgets.sliderOf(label, "Share of the sign's Opacity. Never under 10 % in all.", Theme.SIGN_FADE_TO_MIN, Theme.SIGN_FADE_TO_MAX,
                Theme.SIGN_FADE_TO_STEP, current, new String[] {key}, new Widgets.Apply() {
                    @Override
                    public void to(long value) {
                        prefs.putNumber(key, value);
                        if (sample != null) {
                            sample.moved((int) value);
                        }
                    }
                }, Widgets.fixed(dflt), Widgets.withUnit(" %"));
    }

    /** A "wait" slider, in seconds. */
    private static android.widget.LinearLayout wait(String label, String sub, String key, int min, int max, int step, int dflt, Widgets widgets,
            Widgets.Value current) {
        return widgets.slider(label, sub, key, min, max, step, current, Widgets.fixed(dflt), Widgets.withUnit(" s"));
    }
}
