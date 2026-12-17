package com.zkerhub.link.app;

import android.content.Context;
import android.content.Intent;

/**
 * Opens Settings at a page from outside it: the floating power bar's strip and the quick panel's "open settings" rows (quick-hub QH10). The
 * page is named by its {@link SettingsPages} constant, and Settings finds it by its "feature/page" key, so a menu that moves its pages still opens the right one.
 */
final class SettingsLink {
    private SettingsLink() {
    }

    /** The intent that opens Settings as one instance on top of whatever app is in front, at page {@code page}. */
    static Intent to(Context context, int page) {
        return new Intent(context, SettingsActivity.class).putExtra(PowerControls.EXTRA_PAGE, SettingsPages.KEYS[page])
                .addFlags(Theme.INTENT_NEW_TASK | Theme.INTENT_SINGLE_TOP);
    }

    static void open(Context context, int page) {
        context.startActivity(to(context, page));
    }
}
