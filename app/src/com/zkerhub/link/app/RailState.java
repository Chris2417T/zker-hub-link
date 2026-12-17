package com.zkerhub.link.app;

/** Everything the rail shows at one moment. Built by {@link DriveController#state()}. */
final class RailState {
    /** The HUD-source limit, or a dash. */
    String hudText = "—";
    boolean hudDefault;
    /** The HUD-source limit is the owner's own correction (A7). */
    boolean hudEdited;
    /** The sources shown disagree by more than 0 km/h. */
    boolean mismatch;
    /** Warning opacity and pulse phase, both 0 to 1. */
    float warn;
    /** True only while the warning state is ON, not PENDING or FADING. The hidden tab no longer reads it: it draws the sign's own warning (H1a). */
    boolean on;
    float pulse;
    String osmText = "—";
    boolean osmDefault;
    boolean osmEdited;
    /** Data age such as "5 s", or empty while the value is fresh. */
    String osmAge = "";
    String carText = "—";
    String carAge = "";
    /** Whether each source has a limit now; a source without one is drawn faded (S85). */
    boolean osmHas;
    boolean carHas;
    /** Whether the HUD has a limit to show. */
    boolean hudHas;
    /** The source the HUD takes: {@link Options#OSM}, {@link Options#CAR} or {@link Options#NONE}. */
    int hudSource = Options.NONE;
    /** True while the Quick settings Visual switch holds the visual warning off, for the rail's Visual button, its off icon and the off line (S161b: read from the session, not the engine, which is also false in a snooze). */
    boolean visualOff;
    /** True while a snooze runs: the rail's icons for the warnings it holds back carry the sleeping Z's (S161c). */
    boolean snoozing;
    /** Whether each source's tile is drawn: a source that is Off or Hidden has no tile (S64). */
    boolean showOsm = true;
    boolean showCar = true;
    String speedText = "…";
    /** True when {@link #speedText} is a speed in km/h rather than a word such as "No GPS". */
    boolean speedKnown;
    /** The speed's source word on the rail: "GPS" or "Car". */
    String speedLabel = "GPS";
    /** Why the car gave no speed ("gate", "absent", "error"), or null when it did or nothing is wrong; the rail does not show it. */
    String carWhy;

    /** The amber level, 0 to 1: the speed is above the limit (amber then red), faded in and out. */
    float caution;
    /** How far the sign and number have grown, 0 to 1 (S141). */
    float grow;
    /** The look to draw the warning in; the drive sets it, and nothing here reads the stored settings. */
    WarningLook look = WarningLook.DEFAULT;
    /** The look on the HUD: the screen look while the HUD follows it, otherwise its own (B-4). */
    WarningLook hudLook = WarningLook.DEFAULT;
    /** The sign's Opacity on the centre screen and on the HUD, in percent (power-bar D28a); the drive sets them from the stored settings. */
    int signOpacity = Theme.ITEM_OPACITY_DEFAULT;
    int hudSignOpacity = Theme.ITEM_OPACITY_DEFAULT;

    /** The stored HUD switch, for the rail's HUD button label (S74). */
    boolean hudOn = true;

    /** The stored chime switch, for the rail's chime button label (S84). */
    boolean chimeOn = true;

    /** True while a snooze or the visual switch holds the warning back: the rail shows a small crossed icon (S13, S67). */
    boolean paused;

    /** True while "Show the sign in P" is off and the car is parked: the rail head and the HUD draw no sign (S187b). */
    boolean signHidden;

    /** How much of the sign the rest leaves on the centre screen and on the HUD, 0 to 1 (SF1); the drive sets them. */
    float fade = 1;
    float hudFade = 1;

    /** True once "Hide when no limit is known" has taken the sign away on the centre screen, or on the HUD (NL1): only the drawing goes, each place its own flag, apart from {@link #signHidden}. */
    boolean restHidden;
    boolean hudRestHidden;

    /** The number rolling in each place, as of this refresh (sign-roll SR6): the rail's sign, the hidden tab and the HUD each have their own, null at rest. */
    SignRoll roll;
    SignRoll tabRoll;
    SignRoll hudRoll;

    /** The HUD double blink's level as of this refresh: 0 to 1 inside a pair, {@link SignState#NO_PAIR} otherwise. Only the HUD's sign carries it. */
    float hudPair = SignState.NO_PAIR;

    /** True while the HUD sign is switched on and no HUD display was found: the rail shows a small "No HUD" note. */
    boolean noHud;

    /** The nearest speed camera alert ahead (A6), or {@link CameraState#NONE}; {@link #hudCamera} carries the HUD view when S126m holds a muted camera on the rail. */
    CameraState camera = CameraState.NONE;
    CameraState hudCamera = CameraState.NONE;

    private SignState sign;
    private SignState hudSign;
    private SignState tabSign;
    private SignState osmSign;
    private SignState carSign;
    private String speedLine;
    private String offLine;

    /** The OSM sign when the HUD does not take it: no warning, no mismatch badge (S85). Made once. */
    SignState osmSign() {
        if (osmSign == null) {
            osmSign = new SignState(osmText, 0, 0, false, osmDefault, 0, look, osmEdited, 0, signOpacity);
        }
        return osmSign;
    }

    SignState carSign() {
        if (carSign == null) {
            carSign = new SignState(carText, 0, 0, false, false, 0, look, false, 0, signOpacity);
        }
        return carSign;
    }

    /** "N km/h" while there is a speed; the plain text ("No GPS", "…") otherwise. Made once, so drawing allocates nothing. */
    String speedLine() {
        if (speedLine == null) {
            speedLine = speedKnown ? speedText + " km/h" : speedText;
        }
        return speedLine;
    }

    /** The off switches in words, such as "Off: chime, HUD", or empty when nothing is off. Set the fields before calling it. */
    String offLine() {
        if (offLine == null) {
            StringBuilder b = new StringBuilder();
            if (!chimeOn) {
                b.append(" chime,");
            }
            if (visualOff) {
                b.append(" visual,");
            }
            if (!hudOn) {
                b.append(" HUD,");
            }
            // A snooze holds the warning back like the visual switch does, so it is named here too (S13, S85)
            if (snoozing && !visualOff) {
                b.append(" snoozed,");
            }
            offLine = b.length() == 0 ? "" : "Off:" + b.substring(0, b.length() - 1);
        }
        return offLine;
    }

    /** The caption under a source's sign: its name only (the data age is not shown on the rail, U5 Q23). */
    String osmCaption() {
        return "Map";
    }

    String carCaption() {
        return "Car";
    }

    /** The sign to draw. Made once, so the rail and the HUD draw the very same object; set the fields before calling it. */
    SignState sign() {
        if (sign == null) {
            sign = new SignState(hudText, warn, pulse, mismatch, hudDefault, caution, look, hudEdited, grow, signOpacity, fade, roll);
        }
        return sign;
    }

    /** The sign for the HUD: the very same object as {@link #sign} when the looks are equal, so the two cannot drift apart (S53 H11). */
    SignState hudSign() {
        if (hudLook.equals(look) && hudSignOpacity == signOpacity && hudFade == fade && hudRestHidden == restHidden && hudPair == SignState.NO_PAIR && SignRoll.same(hudRoll, roll)) {
            return sign();
        }
        if (hudSign == null) {
            SignState s = sign();
            hudSign = new SignState(s.text, s.warn, s.pulse, s.mismatch, s.isDefault, s.caution, hudLook, s.edited, s.grow, hudSignOpacity, hudFade, hudRoll, hudPair);
        }
        return hudSign;
    }

    /** The sign for the hidden tab: the screen's own object unless the tab's roll differs from the rail's (SR6 4). */
    SignState tabSign() {
        if (SignRoll.same(tabRoll, roll)) {
            return sign();
        }
        if (tabSign == null) {
            SignState s = sign();
            tabSign = new SignState(s.text, s.warn, s.pulse, s.mismatch, s.isDefault, s.caution, s.look, s.edited, s.grow, s.opacity, s.fade, tabRoll);
        }
        return tabSign;
    }
}
