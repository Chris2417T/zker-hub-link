package com.zkerhub.link.app;

/**
 * What {@link SignRenderer} draws: the limit text, the warning opacity (0 to 1), the pulse phase (0 to 1), two marks, whether
 * the speed is above the limit (amber then red, S65 G3) and the {@link WarningLook} to draw it in.
 */
final class SignState {
    /** {@link #pair} outside a double blink (HUD only). */
    static final float NO_PAIR = -1;
    final String text;
    final float warn;
    final float pulse;
    final boolean mismatch;
    final boolean isDefault;
    /** How strongly the speed is above the limit, 0 to 1, with its own fade; whether or not the warning is ON yet. */
    final float caution;
    final WarningLook look;
    /** The limit is the owner's own correction, marked "edited" on the sign (A7). */
    final boolean edited;
    /** How far the sign and number have grown, 0 to 1: its own eased motion, not the opacity (S141). Equal to {@code warn} when not given. */
    final float grow;
    /** The place's Opacity for the whole sign, in percent (power-bar D28a): it multiplies every part, the border and the edge too. 100 when not given. */
    final int opacity;
    /** How much of the sign the rest leaves, 0 to 1 (SF1, NL1): it multiplies every part but the border and the edge, and the renderer ignores it while a warning or caution shows. 1 when not given. */
    final float fade;
    /** The number rolling from the old limit to {@link #text} at this moment (sign-roll SR1), or null at rest: a finished roll is never kept. It is the place's own. */
    final SignRoll roll;
    /** The level of the HUD double blink at this moment (overlimit-blink D7): 0 to 1 inside a pair, {@link #NO_PAIR} outside one. The renderer multiplies the HUD sign by it; only the HUD's own state carries one. */
    final float pair;

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault) {
        this(text, warn, pulse, mismatch, isDefault, 0, WarningLook.DEFAULT);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, false);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, edited, warn);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited, float grow) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, edited, grow, Theme.ITEM_OPACITY_DEFAULT);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited, float grow, int opacity) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, edited, grow, opacity, 1);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited, float grow, int opacity, float fade) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, edited, grow, opacity, fade, null);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited, float grow, int opacity, float fade, SignRoll roll) {
        this(text, warn, pulse, mismatch, isDefault, caution, look, edited, grow, opacity, fade, roll, NO_PAIR);
    }

    SignState(String text, float warn, float pulse, boolean mismatch, boolean isDefault, float caution, WarningLook look,
            boolean edited, float grow, int opacity, float fade, SignRoll roll, float pair) {
        this.pair = pair;
        this.roll = roll;
        this.fade = fade;
        this.opacity = opacity;
        this.grow = grow;
        this.edited = edited;
        this.text = text;
        this.warn = warn;
        this.pulse = pulse;
        this.mismatch = mismatch;
        this.isDefault = isDefault;
        this.caution = caution;
        this.look = look;
    }

    /**
     * True when {@code other} would be drawn exactly like this one. The pulse phase is drawn only while a warning is
     * showing, so it is ignored when both have no warning; this is what keeps an idle HUD from redrawing (S53 H15).
     */
    boolean sameLook(SignState other) {
        if (!text.equals(other.text) || mismatch != other.mismatch || isDefault != other.isDefault || edited != other.edited || caution != other.caution || grow != other.grow || opacity != other.opacity || fade != other.fade || pair != other.pair || !SignRoll.same(roll, other.roll)
                || !look.equals(other.look)) {
            return false;
        }
        if (warn <= 0 && other.warn <= 0) {
            return true;
        }
        return warn == other.warn && pulse == other.pulse;
    }
}
