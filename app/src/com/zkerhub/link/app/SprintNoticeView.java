package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The Sprint safety notice (SP43, SP44), one full page of the screen that shows it: the words are Theme's. Asking, it ends in the accept button and Cancel; reading
 * again, in Close alone. The body scrolls and the buttons stay under it, so at the short window both are reachable and no text is covered.
 */
final class SprintNoticeView {
    private SprintNoticeView() {
    }

    /**
     * @param ask true before an Arm (accept and cancel), false to read again (Close only)
     * @param accept runs on accept; ignored when not asking
     * @param close runs on Cancel, or on Close when not asking
     */
    static View build(Context c, boolean ask, final Runnable accept, final Runnable close) {
        LinearLayout root = Ui.column(c);
        root.setBackgroundColor(Theme.pageBg);
        root.setFitsSystemWindows(true);
        int pad = Ui.dp(c, Theme.PAGE_PAD_DP);
        root.setPadding(pad, pad, pad, pad);
        root.addView(Ui.title(c, Theme.SPRINT_NOTICE_TITLE));
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalFadingEdgeEnabled(true);
        LinearLayout body = Ui.column(c);
        body.addView(Ui.text(c, Theme.SPRINT_NOTICE_INTRO, false, false));
        for (String[] point : Theme.SPRINT_NOTICE_POINTS) {
            body.addView(Ui.text(c, point[0], true, false), Ui.below(c, -1));
            body.addView(Ui.text(c, point[1], false, false));
        }
        body.addView(Ui.text(c, Theme.SPRINT_NOTICE_LIABILITY_HEAD, true, false), Ui.below(c, -1));
        body.addView(Ui.text(c, Theme.SPRINT_NOTICE_LIABILITY, false, false));
        if (ask) {
            body.addView(Ui.text(c, Theme.SPRINT_NOTICE_CONFIRM, false, false), Ui.below(c, -1));
        }
        scroll.addView(body);
        root.addView(scroll, Ui.bodyAt(c));
        ChoiceRow bar = new ChoiceRow(c);
        if (ask) {
            bar.addView(Ui.button(c, Theme.SPRINT_NOTICE_ACCEPT, true, accept));
            bar.addView(Ui.button(c, Theme.SPRINT_NOTICE_CANCEL, false, close));
        } else {
            bar.addView(Ui.button(c, Theme.SPRINT_NOTICE_CLOSE, true, close));
        }
        root.addView(bar, Ui.below(c, Theme.WINDOW_WRAP));
        return root;
    }
}
