package com.zkerhub.link.app;

/**
 * Which dependent Settings rows apply now (DECISIONS settings-structure SS4): a row is shown only while its parent switch is on and the choice that
 * uses it is selected, and hidden (not greyed) otherwise. One rule per row, as a pure function of the stored state, so every page asks the same
 * question through {@link Dependents} and a test can run each rule on its own. Hiding never changes a stored value.
 */
final class Applies {
    /** The rows of the Turn signals page that depend on its switch and the Look, in the order the page adds them. */
    enum Turn {
        LOOK, SHAPE, COLOUR, SWEEP_EDGE, STRENGTH, REACH, BAND, ARROW_W, ARROW_H, LENGTH, PAD, RESET_POSITION, MATCH_HEIGHT, MATCH_DISTANCE
    }

    /** The rows of the Power bar's HUD page that use an edge look, in the order the page adds them. */
    enum Edge {
        AT, THICK, LEN, POS, STRENGTH, REACH, RESET
    }

    private Applies() {
    }

    /** Edge's Where, Style, Strength and Colour: only while the screen edge is on. */
    static boolean edgeRows(WarningLook look) {
        return look.edge;
    }

    /** Sign grows to: only with Larger sign or Both larger. */
    static boolean signGrows(WarningLook look) {
        return look.size == WarningLook.Size.SIGN || look.size == WarningLook.Size.BOTH;
    }

    /** Number grows to: only with Larger number or Both larger. */
    static boolean numberGrows(WarningLook look) {
        return look.size == WarningLook.Size.NUMBER || look.size == WarningLook.Size.BOTH;
    }

    /** Glow strength: only while the sign's glow is on. */
    static boolean glowStrength(WarningLook look) {
        return look.glow;
    }

    /** The sign's rest: a fade switch's "fade to" and "after" sliders, only while that switch is on (sign-fade SS4). */
    static boolean restRows(boolean switchOn) {
        return switchOn;
    }

    /** The Sign page's group of screen-only rows under "Show on the centre screen": only while that switch is on (home-cards HC14). */
    static boolean screenGroup(boolean screenOn) {
        return screenOn;
    }

    /** Sources: Switch to GPS after, only while GPS fallback is on. */
    static boolean switchToGps(boolean gpsFallback) {
        return gpsFallback;
    }

    /** Over-limit: every row below the Over-limit warning switch, only while it is on. */
    static boolean overLimitRows(boolean masterOn) {
        return masterOn;
    }

    /** Over-limit: Double blink on the HUD, only while the Over-limit warning and the Visual warning are both on (overlimit-blink K32). */
    static boolean hudBlinkRow(boolean masterOn, boolean visualOn) {
        return masterOn && visualOn;
    }

    /** Over-limit: the Double blink speed slider, only while the Double blink row shows and its switch is on (7 Dec list b). */
    static boolean hudBlinkSpeedRow(boolean masterOn, boolean visualOn, boolean blinkOn) {
        return hudBlinkRow(masterOn, visualOn) && blinkOn;
    }

    /** Chime: Sound, Repeat, Each chime, Plays on and Rising volume, only while the Chime switch is on. */
    static boolean chimeRows(boolean chimeOn) {
        return chimeOn;
    }

    /** The rows of the Gear tones page below its switch, in the order the page adds them (G3). */
    enum Gear {
        MODE, ALL_PLAY, ALL_TONE, ALL_REPEAT, ALL_GAP, EACH_PICK, EACH_PLAY, EACH_TONE, EACH_GAP, VOLUME
    }

    /**
     * Gear tones: one rule for every row below the switch. Nothing shows while the switch is off. With one tone for all gears the all-gears rows
     * show (the gap only with Repeat); with each gear the picker and the open gear's rows show, its tone only while the gear plays and its gap
     * only while it repeats. {@code gearOn} and {@code repeat} are the open gear's in each-gear mode, the all-gears Repeat in the other.
     */
    static boolean gearRow(Gear row, boolean masterOn, boolean each, boolean gearOn, boolean repeat) {
        if (!masterOn) {
            return false;
        }
        if (row == Gear.VOLUME || row == Gear.MODE) {
            return true;
        }
        if (row == Gear.ALL_PLAY || row == Gear.ALL_TONE || row == Gear.ALL_REPEAT) {
            return !each;
        }
        if (row == Gear.ALL_GAP) {
            return !each && repeat;
        }
        if (row == Gear.EACH_PICK || row == Gear.EACH_PLAY) {
            return each;
        }
        if (row == Gear.EACH_TONE) {
            return each && gearOn;
        }
        return each && gearOn && repeat;
    }

    /** Chime: Start, Max and Full at, only while Chime and Rising volume are both on. */
    static boolean risingLevels(boolean chimeOn, boolean rising) {
        return chimeOn && rising;
    }

    /** Turn signals: every row below the switch, only while it is on, and each by the Look it affects. */
    static boolean turnRow(Turn row, boolean signalsOn, int look, boolean matchHeight) {
        if (!signalsOn) {
            return false;
        }
        if (row == Turn.SHAPE || row == Turn.ARROW_W || row == Turn.ARROW_H || row == Turn.MATCH_DISTANCE) {
            return SignalLook.arrowLook(look);
        }
        if (row == Turn.SWEEP_EDGE) {
            return look == SignalLook.SWEEP;
        }
        if (row == Turn.STRENGTH || row == Turn.REACH) {
            return SignalLook.glows(look);
        }
        if (row == Turn.BAND) {
            return SignalLook.hasBand(look);
        }
        if (row == Turn.LENGTH || row == Turn.RESET_POSITION) {
            return SignalLook.hasPlace(look);
        }
        if (row == Turn.PAD) {
            return look != SignalLook.CORNER;
        }
        return true;
    }

    /** The rows of the Power bar pages that depend on the look, for {@link #powerRow}. */
    enum Power {
        SCREEN_ROWS, HUD_ROWS, HUD_METER, SCREEN_METER, SCREEN_LOOK, METER_GROUP, SEGMENTS, BRAKE_FULL, REGEN_LEN, REGEN_TUNE, REGEN_POWER,
        RISE_GLOW, RISE_STRENGTH, RISE_NOTE, COLOUR_FULL_ROWS, COLOUR_ZONED_NOTE, COLOUR_MODE, SPLIT_CUT, VIS_SCREEN, VIS_HUD, TRACK, STAND_ADJUST, STAND_ROWS
    }

    /** One rule for every Power bar row that depends on the look: the page asks this and nothing else. */
    static boolean powerRow(Power row, PowerBar.Look look) {
        if (row == Power.SCREEN_ROWS) {
            return powerScreenRows(look);
        }
        if (row == Power.HUD_ROWS) {
            return powerHudRows(look);
        }
        if (row == Power.HUD_METER) {
            return hudMeterSize(look);
        }
        if (row == Power.SCREEN_METER) {
            return screenMeterSize(look);
        }
        if (row == Power.METER_GROUP) {
            return meterGroup(look);
        }
        if (row == Power.SEGMENTS) {
            return segmentRows(look);
        }
        if (row == Power.BRAKE_FULL) {
            return brakeFull(look.brake);
        }
        if (row == Power.REGEN_LEN) {
            return regenLength(look.brake);
        }
        if (row == Power.REGEN_TUNE) {
            return look.regenEst != RegenEstimate.OFF;
        }
        if (row == Power.REGEN_POWER) {
            return look.regenEst == RegenEstimate.D;
        }
        if (row == Power.RISE_GLOW) {
            return PowerBar.meterOptionsFree(look);
        }
        if (row == Power.RISE_STRENGTH) {
            return PowerBar.meterOptionsFree(look) && look.riseGlow;
        }
        if (row == Power.RISE_NOTE) {
            return !PowerBar.meterOptionsFree(look);
        }
        if (row == Power.COLOUR_MODE) {
            return PowerBar.colourFree(look);
        }
        if (row == Power.COLOUR_FULL_ROWS) {
            return PowerBar.colourFree(look) && look.levelColour;
        }
        if (row == Power.COLOUR_ZONED_NOTE) {
            return !PowerBar.colourFree(look);
        }
        if (row == Power.SPLIT_CUT) {
            return (look.hudOn && look.hudLook == Theme.POWER_LOOK_SPLIT) || (look.floatOn && look.screenLook == Theme.POWER_LOOK_SPLIT);
        }
        if (row == Power.VIS_SCREEN) {
            return look.floatOn && liftsMeter(look.screenLook);
        }
        if (row == Power.VIS_HUD) {
            return look.hudOn && liftsMeter(look.hudLook);
        }
        if (row == Power.TRACK) {
            return trackFree(look);
        }
        // Stand out's Adjust switch shows while Stand out is on, its two rows while Adjust is on too (power-bar D26c)
        if (row == Power.STAND_ADJUST) {
            return powerScreenRows(look) && look.stand;
        }
        if (row == Power.STAND_ROWS) {
            return powerScreenRows(look) && look.stand && look.standAdjust;
        }
        // The Look on the centre screen: while the bar shows there; it is its own, the bar or any meter (D30)
        return powerScreenRows(look);
    }

    /** Whether the Visibility lift changes anything on the Look {@code id} of a place: not the three tapes (Rail, Ladder, Drum), whose parts it leaves alone (D23 fix 2, SS4); the Opacity rows serve every look (D28a). */
    static boolean liftsMeter(int id) {
        return id != Theme.POWER_LOOK_TAPE && id != Theme.POWER_LOOK_LADDER && id != Theme.POWER_LOOK_DRUM;
    }

    /** The power bar's centre-screen rows below its switch, only while it is on. */
    static boolean powerScreenRows(PowerBar.Look look) {
        return look.floatOn;
    }

    /** The power bar's HUD rows below its switch, only while it is on. */
    static boolean powerHudRows(PowerBar.Look look) {
        return look.hudOn;
    }

    /** One edge look's row: the band's rows only on an edge look, Strength and Reach only on a glow look. */
    static boolean powerEdgeRow(Edge row, PowerBar.Look look) {
        if (!look.hudOn || !look.hudEdge()) {
            return false;
        }
        boolean glow = look.hudLook == PowerBar.LOOK_EDGE_BRIGHT || look.hudLook == PowerBar.LOOK_EDGE_SPLIT || look.hudLook == PowerBar.LOOK_EDGE_TWO;
        return row == Edge.STRENGTH || row == Edge.REACH ? glow : true;
    }

    /** Track opacity: not for the three tape looks, which have no track (M10a, M10b); the bar still shown on the centre screen under one keeps the row. */
    static boolean trackFree(PowerBar.Look look) {
        return liftsMeter(look.hudLook) || (look.floatOn && liftsMeter(look.screenLook));
    }

    /** Meter size on the HUD: only on an analog meter look. */
    static boolean hudMeterSize(PowerBar.Look look) {
        return look.hudOn && look.hudMeter();
    }

    /** Meter size on the centre screen: only while the screen draws the meter. */
    static boolean screenMeterSize(PowerBar.Look look) {
        return look.floatOn && look.screenMeter();
    }

    /** Look > Meter: labels, scale marks and peak hold, only where a meter is drawn (the HUD's or the screen's). */
    static boolean meterGroup(PowerBar.Look look) {
        return (look.hudOn && look.hudMeter()) || (look.floatOn && look.screenMeter());
    }

    /** Look > Segment fill and Segments per side: only where cells are drawn (a segmented bar, or the HUD's LED strip). */
    static boolean segmentRows(PowerBar.Look look) {
        return look.style == PowerBar.SEGMENTED || (look.hudOn && look.hudLook == PowerBar.LOOK_EDGE_LED);
    }

    /** Look > Full regen at: only while the regeneration strength follows the brake pedal. */
    static boolean brakeFull(boolean brake) {
        return brake;
    }

    /** Look > Regen length: only while a band at the regen length is drawn, which the brake-strength switch turns off. */
    static boolean regenLength(boolean brake) {
        return !brake;
    }

    /** Rail > Hidden tab: only while the rail is hidden. */
    static boolean hiddenTab(boolean hidden) {
        return hidden;
    }

    /** Quick button > Items: only while the button is on. */
    static boolean quickItems(boolean quickOn) {
        return quickOn;
    }
}
