package com.zkerhub.link.app;

/**
 * The live "Now:" line at the top of the Sources, Over-limit, Sign and Chime pages (ui-audit U3 O1, U11): what the stored settings come to, in
 * one line, so a page's rows need not be read one by one. Pure text over plain values, so each line is tested without a screen.
 */
final class NowLines {
    private static final String NOW = "Now: ";
    private static final String JOIN = ", ";
    private static final String[] COLOUR = {"No colour change", "Red ring", "Inverted", "Amber then red"};
    private static final String[] MOTION = {"no motion", "pulse", "shake"};
    private static final String[] SIZE = {"", "larger number", "larger sign", "both larger"};

    private NowLines() {
    }

    /** The sign's look: colour, motion, size, glow, border and blink, in the words of the rows. */
    static String sign(WarningLook look) {
        StringBuilder out = new StringBuilder(COLOUR[look.colour.ordinal()]);
        out.append(JOIN).append(MOTION[look.motion.ordinal()]);
        if (look.size != WarningLook.Size.NONE) {
            out.append(JOIN).append(SIZE[look.size.ordinal()]);
        }
        out.append(look.glow ? JOIN + "glow" : "");
        out.append(look.border ? JOIN + "border" : "");
        out.append(look.blink ? JOIN + "blink" : "");
        return NOW + out;
    }

    /** The chime: its sound, how often, how long, how loud and where it plays; "off" when the switch is off. */
    static String chime(boolean on, int sound, boolean repeat, long lengthMs, int volume, boolean navigation) {
        if (!on) {
            return NOW + "chime off";
        }
        return NOW + ChimeCatalogue.name(sound) + JOIN + (repeat ? "repeating" : "once") + JOIN + Widgets.secondsText(lengthMs) + JOIN + volume + " %" + JOIN
                + (navigation ? "navigation" : "warning");
    }

    /** Sprint (settings-tidy S2): the measure and the meter on the HUD, "Now: 0-100 km/h · HUD on, Medium". */
    static String sprint(String measure, boolean hudOn, int width) {
        String size = width + " px";
        for (int i = 0; i < Theme.SPRINT_HUD_CHIPS.length; i++) {
            if (Theme.SPRINT_HUD_CHIPS[i] == width) {
                size = Theme.SPRINT_HUD_CHIP_NAMES[i];
            }
        }
        return NOW + measure + " · " + (hudOn ? "HUD on, " + size : "HUD off");
    }

    /** Display > HUD: what each thing on the HUD is doing now, and the view the car's HUD is in. */
    static String hud(boolean sign, boolean signals, boolean power, String mode) {
        return "On the HUD now: speed sign " + onOff(sign) + " · turn signals " + onOff(signals) + " · power bar " + onOff(power) + " · " + mode + " view";
    }

    private static String onOff(boolean on) {
        return on ? "on" : "off";
    }

    /** Over-limit: where a limit of {@code limit} starts to warn, from the margin and its unit; "no warning" while the switch is off. */
    static String over(boolean masterOn, boolean percent, int margin, int limit) {
        if (!masterOn) {
            return NOW + "no over-limit warning";
        }
        return NOW + "warns above " + WarningEngine.threshold(limit, percent, margin) + " km/h at a " + limit + " limit";
    }

    /**
     * Sources: where the speed comes from now, why the car gave none, and, with "Show how old a value is" on, how old the limit is (U11). Nothing
     * runs until a drive does; the age is left out while the switch is off, whatever the drive passes.
     */
    static String sources(String[] drive, boolean showAge) {
        if (drive == null) {
            return NOW + "no drive running";
        }
        StringBuilder out = new StringBuilder("speed from ").append(drive[0]);
        if (drive[1] != null) {
            out.append(" · car: ").append(drive[1]);
        }
        if (showAge && drive[2] != null && !drive[2].isEmpty()) {
            out.append(" · limit ").append(drive[2]).append(" old");
        }
        return NOW + out;
    }
}
