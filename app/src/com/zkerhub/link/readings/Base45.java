package com.zkerhub.link.readings;

import java.io.ByteArrayOutputStream;

/**
 * Base45 (RFC 9285). Every output character is in the QR alphanumeric set, so a QR code carries the data in
 * alphanumeric mode (5.5 bits per character, about 97% as dense as raw bytes) and phone scanners return it as a
 * plain string with no charset guessing.
 */
public final class Base45 {
    static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    private Base45() {
    }

    public static String encode(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 3 + 1) / 2);
        int i = 0;
        for (; i + 1 < data.length; i += 2) {
            int n = ((data[i] & 0xff) << 8) | (data[i + 1] & 0xff);
            sb.append(ALPHABET.charAt(n % 45));
            n /= 45;
            sb.append(ALPHABET.charAt(n % 45));
            sb.append(ALPHABET.charAt(n / 45));
        }
        if (i < data.length) {
            int n = data[i] & 0xff;
            sb.append(ALPHABET.charAt(n % 45));
            sb.append(ALPHABET.charAt(n / 45));
        }
        return sb.toString();
    }

    public static byte[] decode(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(text.length() * 2 / 3 + 1);
        int i = 0;
        for (; i + 2 < text.length(); i += 3) {
            int n = value(text, i) + value(text, i + 1) * 45 + value(text, i + 2) * 45 * 45;
            if (n > 0xffff) {
                throw new IllegalArgumentException("Base45 triplet out of range at " + i);
            }
            out.write(n >> 8);
            out.write(n & 0xff);
        }
        int rest = text.length() - i;
        if (rest == 2) {
            int n = value(text, i) + value(text, i + 1) * 45;
            if (n > 0xff) {
                throw new IllegalArgumentException("Base45 pair out of range at " + i);
            }
            out.write(n);
        } else if (rest == 1) {
            throw new IllegalArgumentException("Base45 length leaves a single character");
        }
        return out.toByteArray();
    }

    private static int value(String text, int index) {
        int v = ALPHABET.indexOf(text.charAt(index));
        if (v < 0) {
            throw new IllegalArgumentException("Not a Base45 character at " + index);
        }
        return v;
    }
}
