package com.zkerhub.link.app;

/**
 * The text the user has typed on the This charge page and not saved yet (attacks 40, 41): the charger's kWh and the provider. It lives in the activity, not in a
 * view, so a rebuild for a new theme, the two-second refresh and a change of pane never lose it; a box shows what was typed once it was touched, and the stored
 * figure until then. Pure Java.
 */
final class ChargeTyped {
    private long session;
    private boolean chargerTouched;
    private String charger = "";
    private boolean providerTouched;
    private String provider = "";

    /** The session on show; a different one forgets what was typed for the last. */
    void forSession(long start) {
        if (start != session) {
            session = start;
            chargerTouched = false;
            charger = "";
            providerTouched = false;
            provider = "";
        }
    }

    void chargerTyped(String text) {
        chargerTouched = true;
        charger = text;
    }

    void providerTyped(String text) {
        providerTouched = true;
        provider = text;
    }

    /** What the kWh box should hold: the typed text once touched (even when cleared), else the stored figure. */
    String chargerBox(String stored) {
        return chargerTouched ? charger : stored;
    }

    /** What the provider pane's box should hold: the typed text once touched, else the provider in use. */
    String providerBox(String inUse) {
        return providerTouched ? provider : inUse;
    }

    /** The figure was saved: the box follows the stored value again. */
    void chargerSaved() {
        chargerTouched = false;
        charger = "";
    }

    void providerSaved() {
        providerTouched = false;
        provider = "";
    }

    boolean chargerEdited() {
        return chargerTouched;
    }
}
