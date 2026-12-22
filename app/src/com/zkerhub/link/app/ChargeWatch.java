package com.zkerhub.link.app;

/**
 * The drive's watch for a plug-in while the app is open (charge-tracker T1, C16). Called from the drive's own tick; it reads the car at most once
 * per {@link Theme#CHARGE_WATCH_MS}. On {@link Theme#CHARGE_START_READS} reads in a row that say charging it asks once for the charging service, and
 * asks again only after {@link Theme#CHARGE_ASK_AGAIN_MS} or a read that says not charging. While the stop hold is on it asks for nothing; its own
 * reads clear the hold (the plug unplugged or the gear out of P on {@link Theme#CHARGE_END_READS} reads in a row, or 24 h of wall time), so a held
 * tracker needs no service to be released. Pure Java: the source, the clocks and the store are the caller's.
 */
final class ChargeWatch {
    private final ChargeReader.Source source;
    private final Anim.Clock clock;
    private final Anim.Clock wall;
    private final ChargeStore store;
    private final Runnable ask;
    private long interval = Theme.CHARGE_WATCH_MS;
    private long last;
    private boolean read;
    private int reads;
    private int releaseReads;
    private long askedAt;
    private boolean asked;

    ChargeWatch(ChargeReader.Source source, Anim.Clock clock, Anim.Clock wall, ChargeStore store, Runnable ask) {
        this.source = source;
        this.clock = clock;
        this.wall = wall;
        this.store = store;
        this.ask = ask;
    }

    void tick() {
        long now = clock.now();
        if (read && now - last < interval - Theme.CHARGE_SLACK_MS) {
            return;
        }
        read = true;
        last = now;
        ChargeRules.Sample s = ChargeReader.read(source, now, wall.now(), false).sample;
        release(s);
        boolean charging = s.plug == ChargeRules.Plug.CONNECTED && s.battery == ChargeRules.Battery.CHARGING;
        reads = charging ? reads + 1 : 0;
        if (!charging) {
            asked = false;
        }
        if (reads >= Theme.CHARGE_START_READS && store.holdWall() == 0 && (!asked || now - askedAt >= Theme.CHARGE_ASK_AGAIN_MS)) {
            asked = true;
            askedAt = now;
            ask.run();
        }
        interval = s.plug == ChargeRules.Plug.CONNECTED && !asked ? Theme.CHARGE_WATCH_PLUGGED_MS
                : s.park == ChargeRules.Park.PARKED && !asked ? Theme.CHARGE_WATCH_PARKED_MS
                : Theme.CHARGE_WATCH_MS;
    }

    /** Clears the stored hold on an unplug or a gear out of P seen twice in a row, or on its age. */
    private void release(ChargeRules.Sample s) {
        long hold = store.holdWall();
        if (hold == 0) {
            releaseReads = 0;
            return;
        }
        boolean away = s.plug == ChargeRules.Plug.DISCONNECTED || s.park == ChargeRules.Park.MOVING;
        releaseReads = away ? releaseReads + 1 : 0;
        if (releaseReads >= Theme.CHARGE_END_READS || Math.max(0, s.wall - hold) >= Theme.CHARGE_HOLD_MS) {
            store.setHold(0, null);
            releaseReads = 0;
        }
    }
}
