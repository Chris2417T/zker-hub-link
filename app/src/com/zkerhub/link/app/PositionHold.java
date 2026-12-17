package com.zkerhub.link.app;

/**
 * The touch of the common position control's four arrows without a view (fine-position F2 O11, DECISIONS S53 H7, S111a): a press moves the item one
 * unit at once, a hold repeats it after {@code HOLD_DELAY} every {@code HOLD_REPEAT}, with {@code POS_ACCEL1_STEP} units from {@code POS_ACCEL1_MS}
 * down and {@code POS_ACCEL2_STEP} from {@code POS_ACCEL2_MS}. A step that would pass a stop lands flush on it (the most that fits, down to one), and
 * the repeat ends when nothing fits. One hold runs at a time: a press while another arrow is down is ignored (the pad's four arrows share this one
 * core). A touch that moves the item opens one Undo entry ({@link #entries()} counts them): {@code begin()} comes once, just before its first
 * change, and {@code lift()} once when the finger is up. Holds no view and no timer: the pad calls {@link #press}, {@link #tick} and
 * {@link #release} with the clock. The arrows are dimmed by {@link #can}, which asks the host the same question a step does.
 */
final class PositionHold {
    /** What the pad does for the arrows. */
    interface Host {
        /** Whether the item would stand exactly {@code k} units further in the direction, the other axis unchanged. Changes nothing. */
        boolean fits(int dx, int dy, int k);

        /** The touch is about to make its first change: keep the Undo snapshot. Once per touch. */
        void begin();

        /** Moves the item {@code k} units. */
        void step(int dx, int dy, int k);

        /** A touch that moved the item is over. */
        void lift();
    }

    /** The result of a press: another hold runs, the item cannot move that way, or it moved. */
    static final int IGNORED = 0;
    static final int STUCK = 1;
    static final int MOVED = 2;

    private final Host host;
    private boolean down;
    private boolean opened;
    private int entries;
    private long since;
    private int dx;
    private int dy;

    PositionHold(Host host) {
        this.host = host;
    }

    /** Units per repeat after the arrow has been down {@code heldMs}. */
    static int stage(long heldMs) {
        return heldMs >= Theme.POS_ACCEL2_MS ? Theme.POS_ACCEL2_STEP : heldMs >= Theme.POS_ACCEL1_MS ? Theme.POS_ACCEL1_STEP : 1;
    }

    /** Whether an arrow for the direction can move the item now; the dimming and the stepping ask the host the same thing. */
    boolean can(int dx, int dy) {
        return host.fits(dx, dy, 1);
    }

    /** Whether a finger is down on an arrow. */
    boolean held() {
        return down;
    }

    /** A finger lands at {@code now}: {@link #IGNORED} while another arrow is held, {@link #MOVED} when the item moved (the page starts its repeat timer). */
    int press(int dx, int dy, long now) {
        if (down) {
            return IGNORED;
        }
        down = true;
        since = now;
        this.dx = dx;
        this.dy = dy;
        return step(1) ? MOVED : STUCK;
    }

    /** The repeat timer fired at {@code now}. False when the item did not move (a stop): the page stops its timer. */
    boolean tick(long now) {
        return down && step(stage(now - since));
    }

    /** The finger is up, or the page took the touch. */
    void release() {
        if (!down) {
            return;
        }
        down = false;
        if (opened) {
            opened = false;
            host.lift();
        }
    }

    int entries() {
        return entries;
    }

    /** One step of up to {@code want} units: the most that fits, so a step that would pass a stop lands flush on it. */
    private boolean step(int want) {
        int k = want;
        while (k >= 1 && !host.fits(dx, dy, k)) {
            k--;
        }
        if (k < 1) {
            return false;
        }
        if (!opened) {
            opened = true;
            entries++;
            host.begin();
        }
        host.step(dx, dy, k);
        return true;
    }
}
