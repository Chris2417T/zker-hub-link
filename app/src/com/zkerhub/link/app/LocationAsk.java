package com.zkerhub.link.app;

/**
 * The rule behind the hub's Allow location button (U16, U17). The system tells a refusal for good from a dismissed prompt only by the
 * rationale flag: after one real denial it shows the rationale and asks again; after the second it shows no prompt and answers "denied"
 * at once, with no rationale. So a denial with no rationale afterwards is a refusal for good when the app has ever seen the rationale for
 * location (stored), or when it is the second denial in a row with no rationale (a stored count), which also covers an owner who refused
 * twice before this build. Both stored values survive a recreate and a restart, and a grant clears them.
 */
final class LocationAsk {
    private LocationAsk() {
    }

    /** What is stored after an answer: whether the rationale was ever seen, the denials in a row with none, and whether the refusal is for good. */
    static final class History {
        final boolean seen;
        final int denials;
        final boolean refused;

        History(boolean seen, int denials, boolean refused) {
            this.seen = seen;
            this.denials = denials;
            this.refused = refused;
        }
    }

    /** The stored values after the answer to an ask, from the ones before it. A grant clears everything. */
    static History after(boolean granted, boolean rationaleNow, boolean seenBefore, int denialsBefore) {
        if (granted) {
            return new History(false, 0, false);
        }
        if (rationaleNow) {
            return new History(true, 0, false);
        }
        int denials = denialsBefore + 1;
        return new History(seenBefore, denials, seenBefore || denials >= 2);
    }

    /** The denials in a row when an ask is made; {@code stored} is -1 when none is stored, and an app that asked before the count existed (an earlier build) counts that ask as one denial. */
    static int denialsAtAsk(boolean askedBefore, int stored) {
        return stored >= 0 ? stored : askedBefore ? 1 : 0;
    }

    /** What a tap does: a refusal for good opens the app's page in the system settings, anything else asks. */
    static boolean opensAppInfo(boolean refusedForGood) {
        return refusedForGood;
    }
}
