package com.zkerhub.link.app;

import android.content.Context;

/**
 * The window side of {@link HudRun} (DECISIONS S144, S144b): plays on the drive's HUD window, so there is never a second one; with no drive window
 * (a page's window is closed, as an opening drive window closes it) it makes one of its own, a {@link HudWindow} of the run kind that opens no
 * outline and runs no freed callback, and closes it at the end. The Dynamic mode is read only while that window is up (S129f).
 */
final class HudStage implements HudRun.Stage {
    private final Context context;
    private final AppPrefs prefs;
    private HudWindow own;
    private boolean fed;
    /** A page's window was open when the Preview made its own, so it is to come back at the end (S144c). */
    private boolean replaced;

    HudStage(Context context, AppPrefs prefs) {
        this.context = context;
        this.prefs = prefs;
    }

    @Override
    public boolean begin(boolean driving, SignState first) {
        // Only the drive's window is played on; a page's window is replaced by the Preview's own, as an opening drive window replaces it
        if (HudWindow.driveUp()) {
            HudWindow.play(first);
            return true;
        }
        if (driving || !android.provider.Settings.canDrawOverlays(context)) {
            return false;
        }
        replaced |= HudWindow.up();
        HudModeFeed.real().acquire();
        fed = true;
        own = new HudWindow(context, false, true);
        own.preset(first);
        int[] box = prefs.hudBox(HudModes.shared().shown());
        own.area(prefs.hudArea(), prefs.hudInsets());
        own.openAt(box[0], box[1], prefs.hudSize());
        HudWindow.play(first);
        return true;
    }

    @Override
    public boolean playing() {
        return HudWindow.playing();
    }

    @Override
    public void play(SignState sign) {
        HudWindow.play(sign);
    }

    @Override
    public void end() {
        HudWindow.rest();
        if (own != null) {
            own.close();
            own = null;
        }
        if (fed) {
            HudModeFeed.real().release();
            fed = false;
        }
    }

    @Override
    public void restore() {
        if (replaced) {
            replaced = false;
            HudWindow.freedNow();
        }
    }

    @Override
    public void forget() {
        replaced = false;
    }

    @Override
    public String restText() {
        return HudWindow.restText();
    }
}
