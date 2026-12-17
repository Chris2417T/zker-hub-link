package com.zkerhub.link.app;

/**
 * The Settings UI size trial (ui-audit U21, U21a): the five sizes and every Settings size as a pure function of the size's index, so the tests run them
 * without a screen. The size is held by the Settings window ({@link Sized}) and read by the shared views through {@link Ui#sizeIndex}; a context that
 * is not Sized (the other screens, the overlays, a display's own) is the size of {@link Theme#UI_SIZE_FRAME}: 100 percent, today's header. Nothing here
 * changes the density or the configuration, and {@link Ui#dp} stays density-only.
 */
final class UiSize {
    /** What a screen that scales its views says: the index into {@link Theme#UI_SIZE_NAMES} of the size its views are made at now. */
    interface Sized {
        int sizeIndex();
    }

    /** The header's states, in the order they are tried (designer-20 "Header and tabs type"): all shown, the title hidden, the tab padding narrowed too. */
    static final int HEADER_FULL = 0;
    static final int HEADER_NO_TITLE = 1;
    static final int HEADER_NARROW = 2;

    private UiSize() {
    }

    /** The index a stored name stands for; a missing or unknown name is the default (M+). */
    static int index(String stored) {
        for (int i = 0; i < Theme.UI_SIZE_NAMES.length; i++) {
            if (Theme.UI_SIZE_NAMES[i].equals(stored)) {
                return i;
            }
        }
        return Theme.UI_SIZE_DEFAULT;
    }

    static String name(int index) {
        return Theme.UI_SIZE_NAMES[index];
    }

    static int pct(int index) {
        return Theme.UI_SIZE_PCT[index];
    }

    static boolean big(int index) {
        return Theme.UI_SIZE_BIG[index];
    }

    /** The header's title text, sp: the larger header's at its sizes, today's title otherwise. Also the text the bare Z's height follows. */
    static int titleSp(int index) {
        return Theme.sz(big(index) ? Theme.SETTINGS_TITLE_SP : Theme.TEXT_TITLE_SP, pct(index));
    }

    /** A feature tab's text, sp. */
    static int tabSp(int index) {
        return Theme.sz(big(index) ? Theme.SETTINGS_TAB_SP : Theme.APP_CHIP_TEXT_SP, pct(index));
    }

    /** A feature tab's height, dp: never under the 48 dp touch target. */
    static int tabHeightDp(int index) {
        return Theme.szMin(big(index) ? Theme.SETTINGS_TAB_H_DP : Theme.APP_TOUCH_DP, pct(index), Theme.APP_TOUCH_DP);
    }

    /** A touch target's height, dp: the 48 dp floor. */
    static int touchDp(int index) {
        return Theme.szMin(Theme.APP_TOUCH_DP, pct(index), Theme.APP_TOUCH_DP);
    }

    /** A control's face height, dp: the 44 dp floor. */
    static int faceDp(int index) {
        return Theme.szMin(Theme.APP_VISUAL_DP, pct(index), Theme.APP_VISUAL_DP);
    }

    /** The space above and below a face inside its touch target, dp: half the difference. */
    static float faceInsetDp(int index) {
        return (touchDp(index) - faceDp(index)) / 2f;
    }

    static int padDp(int index) {
        return Theme.sz(Theme.PAGE_PAD_DP, pct(index));
    }

    static int gapDp(int index) {
        return Theme.sz(Theme.TARGET_GAP_DP, pct(index));
    }

    static int bodyGapDp(int index) {
        return Theme.sz(Theme.SETTINGS_BODY_GAP_DP, pct(index));
    }

    /** The gutter between the side menu and the page, dp. The gutters between the columns and before the preview stay COLUMN_GUTTER_DP. */
    static int navGutterDp(int index) {
        return Theme.sz(Theme.NAV_GUTTER_DP, pct(index));
    }

    static int navMinDp(int index) {
        return Theme.sz(Theme.NAV_MIN_DP, pct(index));
    }

    static int navMaxDp(int index) {
        return Theme.sz(Theme.NAV_MAX_DP, pct(index));
    }

    /**
     * Where the open feature tab's label ends, as a percent of the tab's height: the label's line (TAB_LABEL_LINE_PCT of its text size) centred below
     * the label's top padding. It may reach into the fade (U30); its contrast there is pinned in UiSizeTests.
     */
    static int labelBottomPct(int index) {
        int tab = tabHeightDp(index);
        int line = Theme.sz(tabSp(index), Theme.TAB_LABEL_LINE_PCT);
        int bottom = (tab + Theme.sz(Theme.TAB_LABEL_PAD_TOP_DP, pct(index)) + line) / 2;
        return bottom * Theme.PERCENT / tab;
    }

    /** The widest a menu row may be, dp. */
    static int pitchMaxDp(int index) {
        return Theme.sz(Theme.NAV_ROW_MAX_DP, pct(index));
    }

    /** The open menu item's raised fill is at most this high, dp: the tab's height. */
    static int fillMaxDp(int index) {
        return tabHeightDp(index);
    }

    /** What the divider and the Guided setup button under the menu take, dp: two gaps, the line and one touch target. */
    static int navPinDp(int index) {
        return 2 * gapDp(index) + Theme.NAV_DIVIDER_DP + touchDp(index);
    }

    /** The longest menu of any feature: the pitch is worked out for it, so every section has the same pitch. */
    static int navRefRows() {
        int most = 1;
        for (SettingsPages.Feature f : SettingsPages.FEATURES) {
            most = Math.max(most, f.pages.length);
        }
        return most;
    }

    /**
     * The menu's row pitch, dp, from the measured height of the body (designer-20 "Menu pitch formula"): the room the longest menu has under the pinned
     * entries divided by its rows, rounded down, never under the touch target and never over the pitch limit. A function of the body's height and the size
     * only, so a page or feature change never changes it and a resize does.
     */
    static int pitchDp(int bodyDp, int index) {
        int fit = Math.floorDiv(bodyDp - navPinDp(index), navRefRows());
        return Math.max(touchDp(index), Math.min(pitchMaxDp(index), fit));
    }

    /** The height of the open item's raised fill, dp: the pitch, but never more than the tab's height. */
    static int fillDp(int pitchDp, int index) {
        return Math.min(pitchDp, fillMaxDp(index));
    }

    /**
     * The side menu's width, dp, in a window {@code windowDp} wide: the NAV_SHARE_PCT share between the size's least and most; above the wide text size
     * the most (the system's text size, unchanged by the UI size).
     */
    static int navWidthDp(int windowDp, int fontPct, int index) {
        if (fontPct > Theme.WIDE_FONT_PCT) {
            return navMaxDp(index);
        }
        return Math.max(navMinDp(index), Math.min(navMaxDp(index), windowDp * Theme.NAV_SHARE_PCT / Theme.PERCENT));
    }

    /** The column width under which a switch row stacks its switch under the label, dp at this size. */
    static int switchBesideMinDp(int index) {
        return Theme.sz(Theme.SWITCH_BESIDE_MIN_DP, pct(index));
    }

    /** The column width under which a setting row puts its control under its label, dp at this size: a switch stays beside it down to SWITCH_BESIDE_MIN_DP, every other control to ROW_STACK_BELOW_DP. */
    static int stackBelowDp(boolean switchControl, int index) {
        return switchControl ? switchBesideMinDp(index) : Theme.sz(Theme.ROW_STACK_BELOW_DP, pct(index));
    }

    /**
     * What the header row gives up so it fits the window, as pure widths in pixels (designer-20 "Header and tabs type"): {@code fixed} is everything that
     * stays (the page padding, Back, the Z, Reset section and the least spare), {@code title} the title with its gap, {@code tabs} all the tabs.
     * Everything shows when it fits; else the title is hidden; else the tabs' padding is narrowed (the caller does that). A tab's label is never wrapped,
     * clipped or hidden.
     */
    static int headerState(int room, int fixed, int title, int tabs) {
        if (fixed + title + tabs <= room) {
            return HEADER_FULL;
        }
        if (fixed + tabs <= room) {
            return HEADER_NO_TITLE;
        }
        return HEADER_NARROW;
    }
}
