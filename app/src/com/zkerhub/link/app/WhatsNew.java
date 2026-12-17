package com.zkerhub.link.app;

/**
 * What the first open of a build does about the What's new page (S139, S150 P9, S152 O4, O5). Pure Java. The version is
 * judged by its numbers, never by text, and only the version name counts (a rebuild of the same name shows nothing).
 */
final class WhatsNew {
    /** {@code show}: open the page; {@code store}: the version to store now, or null (Done stores it for a shown page). */
    static final class Plan {
        final boolean show;
        final String store;

        Plan(boolean show, String store) {
            this.show = show;
            this.store = store;
        }
    }

    private WhatsNew() {
    }

    /**
     * @param lastSeen the stored last seen version, or null; a stored value that is not a version counts as none
     * @param anyStored true when any setting is stored, which marks an update from a build that stored no last seen version
     * @param installed the running build's version name
     */
    static Plan plan(String lastSeen, boolean anyStored, String installed) {
        if (Changelog.valid(lastSeen)) {
            int c = Changelog.compare(lastSeen, installed);
            if (c < 0) {
                return new Plan(true, null);
            }
            // The same version shows nothing and stores nothing; an older build installed over a newer one stores its own
            return new Plan(false, c > 0 ? installed : null);
        }
        return anyStored ? new Plan(true, null) : new Plan(false, installed);
    }
}
