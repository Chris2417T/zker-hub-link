package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stored warning looks and the saved ones (DECISIONS S64 Q13 to Q15, S73 G9, refuter-87 K45, K46, K53). Plain Java over
 * the map {@code SharedPreferences.getAll()} gives: a stored value of the wrong type, a corrupt text or a missing key gives
 * the default for that one thing and never an exception. Every change method returns the writes to store, as key and value
 * (a String or a Boolean), or null when the change is refused; nothing here stores anything, so the page, the quick button
 * and the tests all go through the same rules.
 *
 * <p>Look text: thirteen fields split by commas: colour, motion, edge (0 or 1), where, style, strength, edge colour, size,
 * glow, border, blink, sign percent, number percent (S188). A text of the first eleven alone is an older look: it reads with the default percents. A saved look is {@code name|screen look|HUD look}, and the saved looks are split by semicolons.
 * Standard, Calm and Loud are always there and cannot be deleted; the user's own are named Look 1 and up (no typing, Q15).
 */
final class Looks {
    private static final String FIELD = ",";
    private static final String PART = "|";
    private static final String ENTRY = ";";
    private static final String OWN_PREFIX = "Look ";
    private static final int FIELDS = 13;
    private static final int OLD_FIELDS = 11;

    /** One look the user can pick: the screen look and the HUD look it sets (the same, when saved in Same mode). */
    static final class Entry {
        final String name;
        final WarningLook screen;
        final WarningLook hud;
        final boolean seeded;

        Entry(String name, WarningLook screen, WarningLook hud, boolean seeded) {
            this.name = name;
            this.screen = screen;
            this.hud = hud;
            this.seeded = seeded;
        }
    }

    private Looks() {
    }

    /* ------------------------------------------------------------------ the text of one look */

    static String encode(WarningLook l) {
        return l.colour + FIELD + l.motion + FIELD + (l.edge ? 1 : 0) + FIELD + l.where + FIELD + l.style + FIELD + l.strength + FIELD
                + l.edgeColour + FIELD + l.size + FIELD + (l.glow ? 1 : 0) + FIELD + (l.border ? 1 : 0) + FIELD + (l.blink ? 1 : 0) + FIELD + l.signPct + FIELD + l.numberPct;
    }

    /** The look in the text, or null when it is not a look at all. A group that cannot be read falls back to its default. */
    static WarningLook decode(String text) {
        if (text == null) {
            return null;
        }
        String[] f = text.split(FIELD, -1);
        if (f.length != FIELDS && f.length != OLD_FIELDS) {
            return null;
        }
        WarningLook d = WarningLook.DEFAULT;
        return WarningLook.builder()
                .colour(name(WarningLook.Colour.class, f[0]))
                .motion(name(WarningLook.Motion.class, f[1]))
                .edge(flag(f[2], d.edge))
                .where(name(WarningLook.Where.class, f[3]))
                .style(name(WarningLook.Style.class, f[4]))
                .strength(number(f[5], d.strength))
                .edgeColour(name(WarningLook.EdgeColour.class, f[6]))
                .size(name(WarningLook.Size.class, f[7]))
                .glow(flag(f[8], d.glow))
                .border(flag(f[9], d.border))
                .blink(flag(f[10], d.blink))
                .signPct(f.length == FIELDS ? number(f[11], d.signPct) : d.signPct)
                .numberPct(f.length == FIELDS ? number(f[12], d.numberPct) : d.numberPct)
                .build();
    }

    private static <E extends Enum<E>> E name(Class<E> type, String text) {
        try {
            return Enum.valueOf(type, text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean flag(String text, boolean fallback) {
        return "1".equals(text) ? true : "0".equals(text) ? false : fallback;
    }

    private static int number(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /* ------------------------------------------------------------------ what is stored now */

    static boolean same(Map<String, ?> m) {
        return SettingsCodec.bool(m, SettingsCodec.LOOK_SAME, true);
    }

    static WarningLook screen(Map<String, ?> m) {
        WarningLook l = decode(SettingsCodec.string(m, SettingsCodec.LOOK_SCREEN, null));
        return l == null ? WarningLook.DEFAULT : l;
    }

    /** The HUD look: the screen look while the HUD follows it, otherwise its own (the screen look if its own is unreadable). */
    static WarningLook hud(Map<String, ?> m) {
        if (same(m)) {
            return screen(m);
        }
        WarningLook l = decode(SettingsCodec.string(m, SettingsCodec.LOOK_HUD, null));
        return l == null ? screen(m) : l;
    }

    /* ------------------------------------------------------------------ the saved looks */

    private static List<Entry> seeded() {
        List<Entry> list = new ArrayList<>();
        WarningLook standard = WarningLook.DEFAULT;
        WarningLook calm = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).edge(true).where(WarningLook.Where.SIDES)
                .style(WarningLook.Style.GLOW).strength(30).edgeColour(WarningLook.EdgeColour.AMBER).build();
        WarningLook loud = WarningLook.builder().motion(WarningLook.Motion.SHAKE).edge(true).where(WarningLook.Where.ALL)
                .style(WarningLook.Style.GLOW).strength(80).size(WarningLook.Size.BOTH).border(true).blink(true).build();
        list.add(new Entry("Standard", standard, standard, true));
        list.add(new Entry("Calm", calm, calm, true));
        list.add(new Entry("Loud", loud, loud, true));
        return list;
    }

    private static int numberOf(String name) {
        return name.startsWith(OWN_PREFIX) ? number(name.substring(OWN_PREFIX.length()), 0) : 0;
    }

    private static boolean taken(String name, List<Entry> list) {
        for (Entry e : list) {
            if (e.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** The user's own looks: a corrupt one, a repeated name and a name that is not "Look N" are dropped; at most the Theme limit. */
    private static List<Entry> own(Map<String, ?> m) {
        List<Entry> list = new ArrayList<>();
        String text = SettingsCodec.string(m, SettingsCodec.LOOK_OWN, "");
        for (String part : text.split(ENTRY)) {
            String[] f = part.split("\\" + PART, -1);
            if (f.length != 3 || numberOf(f[0]) < 1 || !f[0].equals(OWN_PREFIX + numberOf(f[0])) || taken(f[0], list)) {
                continue;
            }
            WarningLook screen = decode(f[1]);
            WarningLook hud = decode(f[2]);
            if (screen != null && hud != null) {
                list.add(new Entry(f[0], screen, hud, false));
            }
        }
        Collections.sort(list, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return numberOf(a.name) - numberOf(b.name);
            }
        });
        return list.size() > Theme.LOOKS_MAX ? new ArrayList<>(list.subList(0, Theme.LOOKS_MAX)) : list;
    }

    /** Standard, Calm and Loud, then the user's own, in the order the cycle goes. */
    static List<Entry> all(Map<String, ?> m) {
        List<Entry> list = seeded();
        list.addAll(own(m));
        return list;
    }

    static List<String> names(Map<String, ?> m) {
        List<String> names = new ArrayList<>();
        for (Entry e : all(m)) {
            names.add(e.name);
        }
        return names;
    }

    /** True when the entry is what is stored now: the screen look, and the HUD look too while the HUD has its own. */
    private static boolean matches(Entry e, Map<String, ?> m) {
        return e.screen.equals(screen(m)) && (same(m) || e.hud.equals(hud(m)));
    }

    /** The name of the first saved look that equals the current one, or null for a look that was changed after picking. */
    static String activeName(Map<String, ?> m) {
        for (Entry e : all(m)) {
            if (matches(e, m)) {
                return e.name;
            }
        }
        return null;
    }

    private static String serialize(List<Entry> own) {
        StringBuilder b = new StringBuilder();
        for (Entry e : own) {
            b.append(b.length() > 0 ? ENTRY : "").append(e.name).append(PART).append(encode(e.screen)).append(PART).append(encode(e.hud));
        }
        return b.toString();
    }

    /* ------------------------------------------------------------------ changes: each returns the writes, or null if refused */

    private static Map<String, Object> writes() {
        return new HashMap<>();
    }

    /** Sets the screen look, or the HUD look; while the HUD follows the screen, either sets both. */
    static Map<String, Object> setLook(Map<String, ?> m, boolean hudTarget, WarningLook look) {
        Map<String, Object> w = writes();
        if (same(m)) {
            w.put(SettingsCodec.LOOK_SCREEN, encode(look));
            w.put(SettingsCodec.LOOK_HUD, encode(look));
        } else if (hudTarget) {
            w.put(SettingsCodec.LOOK_HUD, encode(look));
        } else {
            w.put(SettingsCodec.LOOK_SCREEN, encode(look));
        }
        return w;
    }

    /** The keys an Undo must cover for {@link #resetFields}: {@code keys} and the two look texts. */
    static String[] undoKeys(String[] keys) {
        String[] all = java.util.Arrays.copyOf(keys, keys.length + 2);
        all[keys.length] = SettingsCodec.LOOK_SCREEN;
        all[keys.length + 1] = SettingsCodec.LOOK_HUD;
        return all;
    }

    /** The look with the named fields put back to the default look's values; the other fields keep theirs. An unknown name is ignored. */
    static WarningLook withDefaults(WarningLook look, String[] fields) {
        WarningLook d = WarningLook.DEFAULT;
        WarningLook.Builder b = look.toBuilder();
        for (String f : fields) {
            switch (f) {
                case "colour": b.colour(d.colour); break;
                case "motion": b.motion(d.motion); break;
                case "edge": b.edge(d.edge); break;
                case "where": b.where(d.where); break;
                case "style": b.style(d.style); break;
                case "strength": b.strength(d.strength); break;
                case "edgeColour": b.edgeColour(d.edgeColour); break;
                case "size": b.size(d.size); break;
                case "signPct": b.signPct(d.signPct); break;
                case "numberPct": b.numberPct(d.numberPct); break;
                case "glow": b.glow(d.glow); break;
                case "border": b.border(d.border); break;
                case "blink": b.blink(d.blink); break;
                default: break;
            }
        }
        return b.build();
    }

    /**
     * Reset section on a look page (S124b 21): the named fields go back to the default in the screen look and, while the HUD has its
     * own look, in the HUD look too. Every other field, the Same or Separate choice and the saved looks stay.
     */
    static Map<String, Object> resetFields(Map<String, ?> m, String[] fields) {
        Map<String, Object> w = writes();
        w.put(SettingsCodec.LOOK_SCREEN, encode(withDefaults(screen(m), fields)));
        w.put(SettingsCodec.LOOK_HUD, encode(same(m) ? withDefaults(screen(m), fields) : withDefaults(hud(m), fields)));
        return w;
    }

    /** Same or Separate. Going back to Same copies the screen look to the HUD (Q13); going to Separate starts from the same look. */
    static Map<String, Object> setSame(Map<String, ?> m, boolean same) {
        Map<String, Object> w = writes();
        w.put(SettingsCodec.LOOK_SAME, same);
        w.put(SettingsCodec.LOOK_HUD, encode(same ? screen(m) : hud(m)));
        return w;
    }

    /** Saves the current look as the lowest free "Look N" (G9: both looks in Separate mode). Null when five are saved (Q14). */
    static Map<String, Object> save(Map<String, ?> m) {
        List<Entry> own = own(m);
        if (own.size() >= Theme.LOOKS_MAX) {
            return null;
        }
        int n = 1;
        while (taken(OWN_PREFIX + n, own)) {
            n++;
        }
        own.add(new Entry(OWN_PREFIX + n, screen(m), hud(m), false));
        Map<String, Object> w = writes();
        w.put(SettingsCodec.LOOK_OWN, serialize(own));
        return w;
    }

    /** Deletes one of the user's own looks; the look in use stays as it is. Null for Standard, Calm, Loud and an unknown name. */
    static Map<String, Object> delete(Map<String, ?> m, String name) {
        List<Entry> own = own(m);
        for (int i = 0; i < own.size(); i++) {
            if (own.get(i).name.equals(name)) {
                own.remove(i);
                Map<String, Object> w = writes();
                w.put(SettingsCodec.LOOK_OWN, serialize(own));
                return w;
            }
        }
        return null;
    }

    /** Makes a saved look the current one. Null for an unknown name. */
    static Map<String, Object> apply(Map<String, ?> m, String name) {
        for (Entry e : all(m)) {
            if (e.name.equals(name)) {
                return use(m, e);
            }
        }
        return null;
    }

    private static Map<String, Object> use(Map<String, ?> m, Entry e) {
        Map<String, Object> w = writes();
        w.put(SettingsCodec.LOOK_SCREEN, encode(e.screen));
        w.put(SettingsCodec.LOOK_HUD, encode(same(m) ? e.screen : e.hud));
        return w;
    }

    /** The hook for the quick button (A3c): the next look after the current one, wrapping round; the first when none matches. */
    static Map<String, Object> cycle(Map<String, ?> m) {
        List<Entry> list = all(m);
        int at = -1;
        for (int i = 0; i < list.size() && at < 0; i++) {
            if (matches(list.get(i), m)) {
                at = i;
            }
        }
        return use(m, list.get((at + 1) % list.size()));
    }
}
