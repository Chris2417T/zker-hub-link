package com.zkerhub.link.app;

/** The text of one About "Screen" line (S119): numbers in, string out, so it is checked without a screen. */
final class ScreenInfo {
    private ScreenInfo() {
    }

    /** {@code fontScale} below zero leaves the font part out: it is only known for the display the activity is on. */
    static String line(int id, String name, int widthPx, int heightPx, int dpi, float fontScale) {
        float scale = (float) dpi / Theme.SCREEN_BASE_DPI;
        StringBuilder s = new StringBuilder("Display ").append(id);
        if (name != null && !name.isEmpty()) {
            s.append(" (").append(name).append(")");
        }
        s.append(" · ").append(widthPx).append("×").append(heightPx).append(" px · ").append(dpi).append(" dpi · ")
                .append(two(scale)).append(" px/dp · ")
                .append(Math.round(widthPx / scale)).append("×").append(Math.round(heightPx / scale)).append(" dp");
        if (fontScale >= 0) {
            s.append(" · font ×").append(two(fontScale));
        }
        return s.toString();
    }

    /** The app's own window (F2): content size and system-bar insets, px in, whole dp out, so the car's real numbers can be read. */
    static String windowLine(int widthPx, int heightPx, int top, int bottom, int left, int right, int dpi, float fontScale) {
        float scale = (float) dpi / Theme.SCREEN_BASE_DPI;
        return "App window " + Math.round(widthPx / scale) + "×" + Math.round(heightPx / scale) + " dp · bars top " + Math.round(top / scale)
                + ", bottom " + Math.round(bottom / scale) + ", left " + Math.round(left / scale) + ", right " + Math.round(right / scale)
                + " dp · font ×" + two(fontScale);
    }

    /** Two decimals: the hundredths are the last two digits of 100 + part. */
    private static String two(float value) {
        int hundredths = Math.round(value * Theme.PERCENT);
        return (hundredths / Theme.PERCENT) + "." + String.valueOf(Theme.PERCENT + hundredths % Theme.PERCENT).substring(1);
    }
}
