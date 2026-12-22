package com.zkerhub.link.app;

import java.util.Map;

/**
 * What the common position control moves (fine-position F1, F2): the sign, a turn-signal arrow or band, the power bar or meter on the HUD, or the floating
 * bar on the centre screen. Each user gives the control its place, its stops, its Undo identity and how a place is written; the control (the pad and its
 * two sliders) is one class with one look. Positions are in the target's own whole units, counted from the left and top of its span (the readout of Up/down counts from the bottom instead, CP49) (HUD pixels in
 * the visible area, screen pixels in the free area, or the stored percent or thousandths of a band); {@link #text} says what the readout shows.
 * A target holds one reading of the stored settings: a new one is made after every write.
 */
interface PositionTarget {
    /** What the glyph in the pad's centre draws: the sign, a chevron to the left or right, a bar, an analog meter or an edge band. */
    int GLYPH_SIGN = 0;
    int GLYPH_LEFT = 1;
    int GLYPH_RIGHT = 2;
    int GLYPH_BAR = 3;
    int GLYPH_METER = 4;
    int GLYPH_BAND = 5;

    /** Who owns the Undo entry of a touch: never null, and different for items whose changes must not share one entry (F3c). */
    Object owner();

    /** The Undo bar's name for a touch that moved it. */
    String label();

    /** The item's name for the side panel. */
    String name();

    /** The stored keys one touch may change, read when the touch starts. */
    String[] keys();

    /** The drawn place now: {across, down}. */
    int[] at();

    /** The slider ranges: {least across, most across, least down, most down}. */
    int[] span();

    /** Whether the axis cannot move (a band that moves along its edge only, or no room). */
    boolean locked(boolean across);

    /** Whether the item would stand exactly at this place once the target's own clamp and fit have been applied: false for a place it would be moved from. */
    boolean takes(int across, int down);

    /** Moves the item to this place in one write, cut and fitted as the target's own drag does. */
    void put(int across, int down);

    /** Stages a move in memory during a continuous arrow hold or slider drag (F4); default delegates to {@link #put}. */
    default void stage(int across, int down) {
        put(across, down);
    }

    /** Commits any staged move in one edit when the touch ends (F4). */
    default void commit() {
    }

    /** The readout of an axis: its place in the target's unit. */
    String text(boolean across);

    /** The readout of an axis at the place {@link #home} gives: the default the pad shows under the value (U24b). */
    String homeText(boolean across);

    /** One of the GLYPH_ values. */
    int glyph();

    /** The writes that put the item back where it starts (a null value removes its key); empty when it is there. */
    Map<String, Object> resetWrites();

    /**
     * The place Reset position puts the item at, {across, down}: the drawn place once its {@link #resetWrites} are made, the same as {@link #at} when there
     * is nothing to reset. Read from the same writes, so a new default there is the pad's default mark (U23).
     */
    int[] home();

    /** Makes the writes of {@link #resetWrites}. */
    void write(Map<String, Object> writes);
}
