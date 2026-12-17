package com.zkerhub.link.app;

/**
 * The quick panel's three tabs and what each holds (quick-hub Q2, Q5 O3, O4): Sign (today's slot items), Power bar and Turn signals. All
 * three are always present. Hide everything is not an item of any tab: the panel pins it at the bottom of every tab. Pure Java, so a plain
 * JVM test checks the lists.
 */
final class QuickTabs {
    static final int SIGN = 0;
    static final int POWER = 1;
    static final int TURN = 2;
    static final int COUNT = 3;
    static final String[] NAMES = {"Sign", "Power bar", "Turn signals"};

    private static final QuickItems.Item[] POWER_ITEMS = {QuickItems.Item.FLOAT_BAR, QuickItems.Item.HUD_BAR, QuickItems.Item.POWER_LOOK,
        QuickItems.Item.MINIMIZE, QuickItems.Item.POWER_PAGE};
    private static final QuickItems.Item[] TURN_ITEMS = {QuickItems.Item.HUD_SIGNALS, QuickItems.Item.SIGNAL_LOOK, QuickItems.Item.TURN_PAGE};

    private QuickTabs() {
    }

    /** The tab a stored or asked-for value means: a value that is no tab is Sign. */
    static int clamp(int tab) {
        return tab >= 0 && tab < COUNT ? tab : SIGN;
    }

    /** The items of a tab, in order; {@code sign} is the stored slot list of the Sign tab. */
    static QuickItems.Item[] items(int tab, QuickItems.Item[] sign) {
        switch (clamp(tab)) {
            case POWER:
                return POWER_ITEMS.clone();
            case TURN:
                return TURN_ITEMS.clone();
            default:
                return sign.clone();
        }
    }

    /** The most items any tab holds: the panel's item area is as tall as this many rows, so it never changes with the tab (O2). */
    static int tallest(int signCount) {
        return Math.max(signCount, Math.max(POWER_ITEMS.length, TURN_ITEMS.length));
    }
}
