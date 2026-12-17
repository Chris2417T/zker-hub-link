package com.zkerhub.link.readings;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The raw form of one value (raw-capture spec §5, §6): a type tag, the bits beside every float, arrays in full up to a bound, and the
 * bytes rule. Numbers are never reduced to a length. Nothing here calls a method on a car object: values are told apart by their exact
 * class, and an object that is none of the known kinds is written as its class name. Pure Java.
 *
 * <p>Bytes: a hash with a per-capture salt that is never written (a change shows, a value cannot be tried out across captures), except
 * the ids of {@link #DECODE_IDS}, whose JSON is written after two redactions, and a short non-JSON array as hex.</p>
 */
final class RawForm {
    static final int MAX_STRING = 256;
    static final int MAX_ARRAY = 64;
    static final int MAX_JSON = 2048;
    static final int MAX_HEX_BYTES = 64;
    static final int SALT_BYTES = 16;

    /** Navigation state ids whose bytes are JSON about guidance, not position (ZeePlay). Pinned by ProbeTests. */
    static final int[] DECODE_IDS = {0x50012500, 0x50012600, 0x50010B00, 0x50010200, 0x50011F00, 0x50010600, 0x50012400, 0x50010800,
            0x50011700, 0x50011600, 0x50011100, 0x50010A00, 0x50010900, 0x50012000, 0x50010400, 0x50012300, 0x50010300};

    private static final Set<Integer> DECODE = new HashSet<>();

    static {
        for (int id : DECODE_IDS) {
            DECODE.add(id);
        }
    }

    /** A key that names a place, a person or a route: its value is removed from decoded JSON. */
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "(?i)lat|lon|lng|coord|posi|addr|name|phone|vin|plate|account|user|dest|poi|path|point|polyline|shape|track|geom");
    /** A number that could be a coordinate or a timestamp (OP-B: 3 or more fractional digits, 6 or more digits). */
    private static final Pattern NUMBER = Pattern.compile("\\d+\\.\\d{3,}|\\d{6,}");

    /** The first elements of an array of numbers and its real length: what a callback's array argument becomes. */
    static final class ArrayHead {
        final Object head;
        final int length;

        ArrayHead(Object head, int length) {
            this.head = head;
            this.length = length;
        }
    }

    /** An argument that is none of the known kinds: its class name and length only. */
    static final class Opaque {
        final String type;
        final int length;

        Opaque(String type, int length) {
            this.type = type;
            this.length = length;
        }
    }

    private final byte[] salt;

    RawForm(byte[] salt) {
        this.salt = salt.clone();
    }

    /** A new salt for one step: never written anywhere. */
    static byte[] newSalt() {
        byte[] b = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(b);
        return b;
    }

    static boolean decodes(int id) {
        return DECODE.contains(id);
    }

    /** The value in raw form. {@code unnamed}: the id has no name in the catalogue, so a string is written as its length only. */
    String of(Object v, boolean unnamed, int id) {
        if (v == null) {
            return "n";
        }
        Class<?> c = v.getClass();
        if (c == Integer.class || c == Short.class || c == Byte.class) {
            return "i:" + v;
        }
        if (c == Long.class) {
            return "l:" + v;
        }
        if (c == Float.class) {
            return floatText((Float) v);
        }
        if (c == Double.class) {
            return "d:" + v + "/0x" + String.format(Locale.US, "%016X", Double.doubleToRawLongBits((Double) v));
        }
        if (c == Boolean.class) {
            return "b:" + v;
        }
        if (c == Character.class) {
            return "i:" + (int) (Character) v;
        }
        if (c == String.class) {
            String s = (String) v;
            return unnamed ? "s#" + s.length() : "s:" + (s.length() > MAX_STRING ? s.substring(0, MAX_STRING) : s);
        }
        if (v instanceof Enum) {
            return "e:" + ((Enum<?>) v).getDeclaringClass().getSimpleName() + "." + ((Enum<?>) v).name();
        }
        if (c == ArrayHead.class) {
            ArrayHead h = (ArrayHead) v;
            if (h.head instanceof byte[]) {
                return bytes(id, (byte[]) h.head, h.length);
            }
            return array(h.head, h.length);
        }
        if (c == Opaque.class) {
            Opaque o = (Opaque) v;
            return "o:" + o.type + ":" + (o.length < 0 ? "-" : String.valueOf(o.length));
        }
        if (c == byte[].class) {
            return bytes(id, (byte[]) v);
        }
        if (c == int[].class || c == float[].class || c == long[].class || c == short[].class || c == double[].class) {
            return array(v, lengthOf(v));
        }
        if (v instanceof Object[]) {
            return "o:" + c.getSimpleName() + ":" + ((Object[]) v).length;
        }
        return "o:" + c.getSimpleName() + ":-";
    }

    static String floatText(float f) {
        return "f:" + f + "/0x" + String.format(Locale.US, "%08X", Float.floatToRawIntBits(f));
    }

    private static int lengthOf(Object a) {
        return a instanceof int[] ? ((int[]) a).length : a instanceof float[] ? ((float[]) a).length : a instanceof long[] ? ((long[]) a).length
                : a instanceof short[] ? ((short[]) a).length : ((double[]) a).length;
    }

    private static String array(Object a, int total) {
        StringBuilder sb = new StringBuilder("a[");
        int have = lengthOf(a);
        int shown = Math.min(have, MAX_ARRAY);
        char tag = a instanceof int[] ? 'I' : a instanceof float[] ? 'F' : a instanceof long[] ? 'J' : a instanceof short[] ? 'S' : 'D';
        sb.append(tag).append(']').append(total).append(":[");
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                sb.append(',');
            }
            if (a instanceof float[]) {
                float f = ((float[]) a)[i];
                sb.append(f).append("/0x").append(String.format(Locale.US, "%08X", Float.floatToRawIntBits(f)));
            } else if (a instanceof int[]) {
                sb.append(((int[]) a)[i]);
            } else if (a instanceof long[]) {
                sb.append(((long[]) a)[i]);
            } else if (a instanceof short[]) {
                sb.append(((short[]) a)[i]);
            } else {
                double d = ((double[]) a)[i];
                sb.append(d).append("/0x").append(String.format(Locale.US, "%016X", Double.doubleToRawLongBits(d)));
            }
        }
        if (total > shown) {
            sb.append(",…+").append(total - shown);
        }
        return sb.append(']').toString();
    }

    /* ------------------------------------------------------------------ bytes */

    String bytes(int id, byte[] b) {
        return bytes(id, b, b.length);
    }

    /** {@code total} is the array's real length when {@code b} is only its start (a callback's argument). */
    String bytes(int id, byte[] b, int total) {
        if (decodes(id) && b.length == total) {
            String json = decodeJson(b);
            if (json != null) {
                return json;
            }
            if (total <= MAX_HEX_BYTES) {
                return "x:" + hex(b);
            }
        }
        return "y:" + total + ":#" + hash(b);
    }

    private String hash(byte[] b) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            md.update(b);
            byte[] d = md.digest();
            return hex(Arrays.copyOf(d, 4));
        } catch (java.security.GeneralSecurityException e) {
            return "00000000";
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format(Locale.US, "%02x", x & 0xFF));
        }
        return sb.toString();
    }

    /** "j:" + the redacted, cut JSON + ";r=" + the redactions made; null when the bytes are not UTF-8 JSON starting with { or [. */
    static String decodeJson(byte[] b) {
        if (b.length == 0 || b[0] != '{' && b[0] != '[') {
            return null;
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        int[] count = new int[1];
        String out = redactNumbers(redactKeys(text, count), count);
        if (out.length() > MAX_JSON) {
            out = out.substring(0, MAX_JSON);
        }
        return "j:" + out + ";r=" + count[0];
    }

    /** Every {@code "key": value} whose key looks private has its value replaced (an object or array up to its matching bracket). */
    private static String redactKeys(String t, int[] count) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = t.length();
        while (i < n) {
            char ch = t.charAt(i);
            if (ch != '"') {
                out.append(ch);
                i++;
                continue;
            }
            int end = stringEnd(t, i);
            int after = end;
            while (after < n && Character.isWhitespace(t.charAt(after))) {
                after++;
            }
            boolean key = end <= n && end > i + 1 && t.charAt(end - 1) == '"' && after < n && t.charAt(after) == ':';
            if (!key || !PRIVATE_KEY.matcher(t.substring(i + 1, end - 1)).find()) {
                out.append(t, i, end);
                i = end;
                continue;
            }
            out.append(t, i, after + 1);
            i = after + 1;
            while (i < n && Character.isWhitespace(t.charAt(i))) {
                out.append(t.charAt(i++));
            }
            int vend = valueEnd(t, i);
            out.append("\"<removed>\"");
            count[0]++;
            i = vend;
        }
        return out.toString();
    }

    /** The index after the string that starts at {@code i} (an unterminated string runs to the end). */
    private static int stringEnd(String t, int i) {
        int j = i + 1;
        while (j < t.length()) {
            char c = t.charAt(j);
            if (c == '\\') {
                j += 2;
            } else if (c == '"') {
                return j + 1;
            } else {
                j++;
            }
        }
        return t.length();
    }

    private static int valueEnd(String t, int i) {
        int n = t.length();
        if (i >= n) {
            return n;
        }
        char c = t.charAt(i);
        if (c == '"') {
            return stringEnd(t, i);
        }
        if (c == '{' || c == '[') {
            int depth = 0;
            int j = i;
            while (j < n) {
                char d = t.charAt(j);
                if (d == '"') {
                    j = stringEnd(t, j);
                    continue;
                }
                if (d == '{' || d == '[') {
                    depth++;
                } else if (d == '}' || d == ']') {
                    depth--;
                    if (depth == 0) {
                        return j + 1;
                    }
                }
                j++;
            }
            return n;
        }
        int j = i;
        while (j < n && ",}]".indexOf(t.charAt(j)) < 0 && !Character.isWhitespace(t.charAt(j))) {
            j++;
        }
        return j;
    }

    private static String redactNumbers(String t, int[] count) {
        java.util.regex.Matcher m = NUMBER.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            count[0]++;
            m.appendReplacement(sb, "<num>");
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
