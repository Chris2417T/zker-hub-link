package com.zkerhub.link.app;

import java.util.List;

/** The text of the About "Notifications" line (N1): what the system holds for this app's notifications, so a missing one can be told apart. */
final class NotifyInfo {
    private NotifyInfo() {
    }

    /** One active notification of this app or another: id, package and channel. */
    static final class Active {
        final int id;
        final String pkg;
        final String channel;

        Active(int id, String pkg, String channel) {
            this.id = id;
            this.pkg = pkg;
            this.channel = channel;
        }
    }

    /** Android's importance names; a number it does not name is printed as it is. */
    static String importance(int value) {
        switch (value) {
            case 0:
                return "NONE";
            case 1:
                return "MIN";
            case 2:
                return "LOW";
            case 3:
                return "DEFAULT";
            case 4:
                return "HIGH";
            default:
                return String.valueOf(value);
        }
    }

    /** {@code importance} is null where the system does not know the channel (it is not made yet). */
    static String line(boolean enabled, String channel, Integer importance, List<Active> active) {
        StringBuilder s = new StringBuilder("Notifications: ").append(enabled ? "enabled" : "disabled");
        s.append(" · channel ").append(channel).append(": ");
        s.append(importance == null ? "not found" : "importance " + importance(importance));
        s.append(" · active: ");
        if (active.isEmpty()) {
            return s.append("none").toString();
        }
        for (int i = 0; i < active.size(); i++) {
            Active a = active.get(i);
            s.append(i == 0 ? "" : ", ").append("id ").append(a.id).append(" (").append(a.pkg).append(", ").append(a.channel).append(")");
        }
        return s.toString();
    }
}
