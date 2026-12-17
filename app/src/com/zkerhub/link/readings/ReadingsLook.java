package com.zkerhub.link.readings;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

/**
 * The look of the Car readings screens (DECISIONS S137, S152 D1). The readings part may not use the speed-limit part's
 * classes (the probe/app wall), so it holds its own copy of the colours, sizes and type those screens share with the app's
 * theme. A test reads this file and the app's theme file and fails when a shared value differs. Every readings screen draws
 * from here and from nowhere else: a test bans colour literals, sizes written as numbers and type faces in the other files.
 * Sizes are dp, text is sp (so the car's own text size applies once, never twice), colours are ARGB.
 */
final class ReadingsLook {
    /* shared with the app's theme: kept equal by a test */
    static final int SPACE_XS_DP = 4;
    static final int SPACE_S_DP = 8;
    static final int SPACE_L_DP = 16;
    static final int PAGE_PAD_DP = 24;
    static final int TEXT_PRIMARY_SP = 22;
    static final int TEXT_SECONDARY_SP = 16;
    static final int TEXT_TITLE_SP = 26;
    static final int BUTTON_HEIGHT_DP = 76;
    static final int APP_TOUCH_DP = 48;
    static final int APP_VISUAL_DP = 44;
    static final int APP_CHIP_TEXT_SP = 20;
    static final int BUTTON_PAD_DP = 16;
    static final int CHOICE_MIN_WIDTH_DP = 96;
    static final int CONTROL_EDGE_DP = 1;
    static final int TARGET_GAP_DP = 12;
    static final int RADIUS_M_DP = 16;
    /** Layout wrap-content (ViewGroup.LayoutParams.WRAP_CONTENT), named here because a drawing file may not hold a number below -1. */
    static final int WINDOW_WRAP;
    /** View.MeasureSpec.EXACTLY, set in the static block below so javac does not copy it into a drawing class as a number with a top byte. */
    static final int MEASURE_EXACTLY;
    static final int BARS_LIGHT_FLAGS = 0x2000 | 0x10;
    static final int BARS_LIGHT_APPEARANCE = 8 | 16;
    static final int BARS_CONTROLLER_SDK = 30;
    static final int THEME_FOLLOW = 0;
    static final int THEME_DARK = 1;
    static final int THEME_LIGHT = 2;
    static final int NIGHT_MASK = 0x30;
    static final int NIGHT_YES = 0x20;
    static final float DISABLED_ALPHA = 0.4f;

    /* only the readings screens: the changes list keeps its columns aligned (L7), the error red, the QR's own two colours */
    static final int MONO_SP = 15;
    /** The readings area on the home screen keeps this much room before anything is read, so the page does not jump. */
    static final int RESULTS_MIN_HEIGHT_DP = 160;
    /** Car readings layout (U28): from this window width (dp) the screens use their columns, below it one column (steps grid, step page stacked). */
    static final int HOME_WIDE_MIN_DP = 1200;
    /** Home: the fixed left column (Checks, Before you start, metrics log); the right side takes the rest. */
    static final int HOME_RUN_COLUMN_DP = 440;
    /** Home: the Watches card's height (title row, two rows of tiles, padding), an estimate the pure layout works from. */
    static final int HOME_WATCHES_DP = 242;
    static final int WATCH_TILE_COLUMNS = 4;
    static final int RESULT_COLUMNS = 2;
    /** Where homeLayout puts its numbers. */
    static final int HOME_COLUMNS_AT = 0;
    static final int HOME_RUN_AT = 1;
    static final int STEPS_GRID_COLUMNS = 2;
    static final int STEPS_GRID_COLUMNS_NARROW = 1;
    static final int STEP_TILE_HEIGHT_DP = 88;
    static final int TAP_GRID_COLUMNS = 2;
    static final int PICKER_GRID_COLUMNS = 2;
    /** Step page: the gap between Cancel and Start watching in the top bar. */
    static final int CANCEL_GAP_DP = 24;
    /** Home bar: how long an expanded Send to phone row stays open untouched before collapsing back to one button (R3). */
    static final long SEND_COLLAPSE_MS = 10000L;
    /** QR screen: the side panel's least width. */
    static final int QR_PANEL_MIN_DP = 480;
    /** Car readings step page: column weights in percent, and the font scale from which the results go under the readings. */
    static final int STEP_LEFT_PCT = 30;
    static final int STEP_MIDDLE_PCT = 36;
    static final int STEP_RIGHT_PCT = 34;
    static final int STEP_MIDDLE_STACKED_PCT = 70;
    static final int STEP_ALL_STACKED_PCT = 100;
    static final float STEP_STACK_FONT_SCALE = 1.25f;
    /** A results group weighs its lines plus this many for its header, when the groups are shared out between columns. */
    static final int GROUP_HEADER_LINES = 2;
    static final int ERROR_NIGHT = 0xFFFF8A80;
    static final int ERROR_DAY = 0xFFB3261E;
    /** The code is black on white in day and night: a scanner needs the contrast, not the theme (L9). */
    static final int QR_INK;
    static final int QR_PAPER;
    /** The quiet zone round the code, in modules. */
    static final int QR_BORDER_MODULES = 4;

    /* colours for the mode now in use, set by apply(); the app sets the same names in its theme */
    static boolean night;
    static int pageBg;
    static int surface;
    static int raised;
    static int line;
    static int control;
    static int accent;
    static int onAccent;
    static int stateOk;
    static int pageInk;
    static int pageMuted;
    static int warnInk;
    static int buttonBg;
    static int buttonInk;
    static int errorInk;

    /** The app's stored settings file and the two keys the readings screens read (the app part writes them; a test pins the names). */
    static final String PREFS_FILE = "speed_limit";
    static final String KEY_THEME = "o_theme";
    static final String KEY_DEV = "dev_mode";

    static {
        // Set here, not written as constants, so javac cannot copy them into a drawing class as a bare number
        QR_INK = 0xFF000000;
        QR_PAPER = 0xFFFFFFFF;
        WINDOW_WRAP = -2;
        MEASURE_EXACTLY = 0x40000000;
        apply(false);
    }

    private ReadingsLook() {
    }

    /** Sets every colour for day or night. */
    static void apply(boolean isNight) {
        night = isNight;
        if (isNight) {
            pageBg = 0xFF0E1417;
            surface = 0xFF151D22;
            raised = 0xFF1F2A30;
            line = 0xFF27333A;
            control = 0xFF5F6F78;
            pageInk = 0xFFE8EEF0;
            pageMuted = 0xFFA3AFB5;
            accent = 0xFF53C7E4;
            onAccent = 0xFF0E1417;
            stateOk = 0xFF63CF92;
            warnInk = 0xFFE0A100;
            errorInk = ERROR_NIGHT;
        } else {
            pageBg = 0xFFF2F0EC;
            surface = 0xFFFCFBF9;
            raised = 0xFFE9E6E1;
            line = 0xFFD8D5CF;
            control = 0xFF7C858B;
            pageInk = 0xFF172329;
            pageMuted = 0xFF4A5155;
            accent = 0xFF076F97;
            onAccent = 0xFFFFFFFF;
            stateOk = 0xFF227555;
            warnInk = 0xFF8A5A00;
            errorInk = ERROR_DAY;
        }
        buttonBg = raised;
        buttonInk = pageInk;
    }

    /** Night or day for the app's Theme setting (follow the car, always dark, always light) and the car's own mode. */
    static boolean nightFor(Context c) {
        int mode = THEME_FOLLOW;
        try {
            mode = c.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE).getInt(KEY_THEME, THEME_FOLLOW);
        } catch (RuntimeException e) {
            // an unreadable value follows the car
        }
        if (mode == THEME_DARK) {
            return true;
        }
        if (mode == THEME_LIGHT) {
            return false;
        }
        return (c.getResources().getConfiguration().uiMode & NIGHT_MASK) == NIGHT_YES;
    }

    /**
     * The home layout for a window {@code widthDp} by {@code heightDp}: {columns, run column, right side, body, Readings card}, in dp.
     * Two columns from {@link #HOME_WIDE_MIN_DP}: a fixed run column and a right side holding the Watches card and, in what is
     * left of the body under the fixed bar, the Readings card. Below that, one column: both are the full width and the
     * Readings card keeps its least height (the page body scrolls).
     */
    static int[] homeLayout(int widthDp, int heightDp) {
        int inner = widthDp - 2 * PAGE_PAD_DP;
        if (widthDp < HOME_WIDE_MIN_DP) {
            return new int[] {1, inner, inner, heightDp - BUTTON_HEIGHT_DP - 2 * PAGE_PAD_DP - SPACE_L_DP, RESULTS_MIN_HEIGHT_DP};
        }
        int body = heightDp - BUTTON_HEIGHT_DP - 2 * PAGE_PAD_DP - SPACE_L_DP;
        return new int[] {2, HOME_RUN_COLUMN_DP, inner - HOME_RUN_COLUMN_DP - SPACE_L_DP, body, body - HOME_WATCHES_DP - SPACE_L_DP};
    }

    /** The steps grid's column count: two from the wide width, else one (scrolling). */
    static int stepsColumns(int widthDp) {
        return widthDp >= HOME_WIDE_MIN_DP ? STEPS_GRID_COLUMNS : STEPS_GRID_COLUMNS_NARROW;
    }

    /**
     * The order the children of a grid of {@code columns} are added in, so that equal cells fill it: row by row, or (column
     * major) down the first column and then the next. A cell with nothing in it is -1.
     */
    static int[] gridOrder(int count, int columns, boolean columnMajor) {
        int rows = (count + columns - 1) / columns;
        int[] order = new int[rows * columns];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                int i = columnMajor ? c * rows + r : r * columns + c;
                order[r * columns + c] = i < count ? i : -1;
            }
        }
        return order;
    }

    /** The weight of a results group when they are shared out between columns: its lines and its header. */
    static int groupWeight(int lines) {
        return lines + GROUP_HEADER_LINES;
    }

    /** The column (0 based) each results group goes in: whole groups, in order, each to the shortest column so far (the first on a tie). */
    static int[] resultColumns(int[] weights, int columns) {
        int[] height = new int[columns];
        int[] at = new int[weights.length];
        for (int g = 0; g < weights.length; g++) {
            int shortest = 0;
            for (int c = 1; c < columns; c++) {
                if (height[c] < height[shortest]) {
                    shortest = c;
                }
            }
            at[g] = shortest;
            height[shortest] += weights[g];
        }
        return at;
    }

    /**
     * The step page's column weights {instructions A, now B, changes C}; a 0 means that column sits under the one before it. A large
     * font puts C under B; a window below the wide width puts B under A (C kept) and, at a large font too, all three in one.
     */
    static int[] stepWeights(float fontScale, int widthDp) {
        boolean large = fontScale >= STEP_STACK_FONT_SCALE;
        if (widthDp < HOME_WIDE_MIN_DP) {
            return large ? new int[] {STEP_ALL_STACKED_PCT, 0, 0} : new int[] {STEP_LEFT_PCT + STEP_MIDDLE_PCT, 0, STEP_RIGHT_PCT};
        }
        if (large) {
            return new int[] {STEP_LEFT_PCT, STEP_MIDDLE_STACKED_PCT, 0};
        }
        return new int[] {STEP_LEFT_PCT, STEP_MIDDLE_PCT, STEP_RIGHT_PCT};
    }

    /** The QR code's side: the window body's height, but no wider than what the side panel leaves (page pad each side, the panel, a gap). */
    static int qrSide(int widthDp, int bodyDp) {
        return Math.min(bodyDp, widthDp - 2 * PAGE_PAD_DP - QR_PANEL_MIN_DP - PAGE_PAD_DP);
    }

    /** Developer mode, as the app part stored it. Off when nothing is stored or the value is unreadable. */
    static boolean devMode(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
            return p.getBoolean(KEY_DEV, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The face of the readings and changes lists (columns line up). */
    static Typeface mono() {
        return Typeface.MONOSPACE;
    }

    static Typeface bold() {
        return Typeface.DEFAULT_BOLD;
    }
}
