package com.zkerhub.link.app;

/**
 * The state of the quick panel (DECISIONS S14, S67, S73 G7): open or closed, the last tap's message, and the one Undo.
 * The panel closes {@code QUICK_CLOSE} after the last tap, and every tap, Undo included, starts that time again; a tap
 * outside closes it at once. Undo reverts only the last changing tap, and stays available after the panel has closed until
 * the toast ends. It puts back only the keys that tap changed, so a rail drag or a Settings change made meanwhile stays.
 * A tap on an item that is not available yet only says so, and leaves that Undo alone. The panel has three tabs ({@link QuickTabs}): it opens on the
 * tab last used, or on Sign when the rail's Quick tile opened it, and every tab tap starts the close time again like any other tap. A row that
 * opens a Settings page closes the panel and goes there, and leaves any Undo alone. Waiting goes through a {@link Timer}, which the service backs with {@link Anim}. Call it from the main thread.
 */
final class QuickModel {
    /** The waits the model needs; the real one is {@link Anim}, a test passes its own. */
    interface Timer {
        void after(Theme.Timing delay, Runnable r);

        void cancel(Runnable r);
    }

    /** Opens a Settings page by its {@link SettingsPages} constant; the real one starts Settings. */
    interface Opener {
        void open(int page);
    }

    private final QuickItems.Store store;
    private final QuickSession session;
    private final Timer timer;
    private final Runnable changed;
    private boolean open;
    private int tab = QuickTabs.SIGN;
    private Opener opener;
    private QuickItems.Tap pending;
    private String message = "";
    private boolean noted;
    private final Runnable noteExpirer = new Runnable() {
        @Override
        public void run() {
            noted = false;
            changed.run();
        }
    };
    private final Runnable closer = new Runnable() {
        @Override
        public void run() {
            open = false;
            changed.run();
        }
    };
    private final Runnable expirer = new Runnable() {
        @Override
        public void run() {
            pending = null;
            changed.run();
        }
    };

    /** {@code changed} runs after every change the views should show. */
    QuickModel(QuickItems.Store store, QuickSession session, Timer timer, Runnable changed) {
        this.store = store;
        this.session = session;
        this.timer = timer;
        this.changed = changed;
    }

    boolean isOpen() {
        return open;
    }

    /** The tab showing now. */
    int tab() {
        return tab;
    }

    /** Where a row that opens a Settings page goes; null in a test that checks nothing of it. */
    void setOpener(Opener o) {
        opener = o;
    }

    boolean canUndo() {
        return pending != null;
    }

    /** True while the message line shows: a tap's Undo is there, or a note (a limit, no drive) is on its toast time and has no Undo (Q13b). */
    boolean showsMessage() {
        return messageShown(Theme.UNDO_QUICK, pending != null, noted);
    }

    /** True while the panel offers an Undo: one is held and the Theme has Undo on (SS17). */
    boolean undoShown() {
        return undoShown(Theme.UNDO_QUICK, pending != null);
    }

    static boolean undoShown(boolean on, boolean held) {
        return on && held;
    }

    /** The message line: a note always, a tap's own words only with its Undo on (SS17). */
    static boolean messageShown(boolean on, boolean held, boolean noted) {
        return noted || undoShown(on, held);
    }

    /** The text of the last tap, or of the last Undo. */
    String message() {
        return message;
    }

    /** The floating button's open: on the tab last used. A stored value that is no tab is Sign. */
    void open() {
        tab = QuickTabs.clamp(store.quickTab());
        show();
    }

    /** The rail's Quick tile opens on Sign, whatever tab was used last, and stores nothing (Q2). */
    void openOnSign() {
        tab = QuickTabs.SIGN;
        show();
    }

    private void show() {
        open = true;
        restart();
        changed.run();
    }

    /** A tap on a tab: that tab shows, it is remembered, and the close time starts again. */
    void selectTab(int next) {
        tab = QuickTabs.clamp(next);
        store.setQuickTab(tab);
        if (open) {
            restart();
        }
        changed.run();
    }

    void close() {
        timer.cancel(closer);
        open = false;
        changed.run();
    }

    /** A touch landed outside the panel (G7): it closes; the touch itself went on to the app below. */
    void outside() {
        if (open) {
            close();
        }
    }

    /** Ends the model for good: no timer is left running. */
    void stop() {
        timer.cancel(closer);
        timer.cancel(expirer);
        timer.cancel(noteExpirer);
        open = false;
        pending = null;
        noted = false;
    }

    private void restart() {
        timer.cancel(closer);
        timer.after(Theme.Timing.QUICK_CLOSE, closer);
    }

    QuickItems.Tap tap(QuickItems.Item item, int dir) {
        return tap(item, dir, true);
    }

    /** The same; with {@code pill} false (a rail button, S161d) the change is made but no Undo is offered, as for any rail tap (S126l). */
    QuickItems.Tap tap(QuickItems.Item item, int dir, boolean pill) {
        QuickItems.Tap t = QuickItems.tap(item, dir, store, session);
        message = t.message;
        timer.cancel(noteExpirer);
        noted = false;
        if (t.page >= 0 && opener != null) {
            // A row that opens a Settings page changes nothing: the panel closes, and an older Undo stays as it was
            close();
            opener.open(t.page);
            return t;
        }
        if (!QuickItems.available(item)) {
            // An item that is not there yet only says so: the Undo of the tap before stays
            note();
            if (open) {
                restart();
            }
            changed.run();
            return t;
        }
        timer.cancel(expirer);
        // A tap that changed nothing leaves no Undo: the bar then says why, and an older Undo would be a surprise
        pending = pill && t.changed ? t : null;
        if (pending != null) {
            timer.after(Theme.Timing.TOAST, expirer);
        } else if (!t.changed) {
            note();
        }
        if (open) {
            restart();
        }
        changed.run();
        return t;
    }

    /** Shows the message as a note for the toast time, with no Undo (Q13b). */
    private void note() {
        noted = true;
        timer.after(Theme.Timing.TOAST, noteExpirer);
    }

    void undo() {
        if (pending == null) {
            return;
        }
        QuickItems.Tap t = pending;
        pending = null;
        timer.cancel(expirer);
        if (!t.before.isEmpty()) {
            store.restore(t.before);
        }
        if (t.sessionUndo != null) {
            t.sessionUndo.run();
        }
        message = "Undone";
        if (open) {
            restart();
        }
        changed.run();
    }
}
