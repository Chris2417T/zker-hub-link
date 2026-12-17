package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Pure-Java ISO 18004 QR Code encoder (byte mode, ECC Medium, Versions 1..20) for generating single-frame shareable QR codes
 * inside the app without adding any external allowlist entries. Cross-verified against {@code io.nayuki.qrcodegen.QrCode} in tests.
 */
final class QrMatrix {
    final int size;
    private final boolean[][] modules;

    private QrMatrix(int size, boolean[][] modules) {
        this.size = size;
        this.modules = modules;
    }

    boolean get(int x, int y) {
        return x >= 0 && x < size && y >= 0 && y < size && modules[y][x];
    }

    // ECC Medium tables for Versions 1..20 (index 0 unused)
    private static final int[] ECC_PER_BLOCK = {
        -1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26
    };
    private static final int[] NUM_BLOCKS = {
        -1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16
    };

    /** Encodes a UTF-8 string into an ISO 18004 QR code at ECC Medium (auto-selecting the smallest version in 1..20). */
    static QrMatrix encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = -1;
        for (int v = 1; v <= 20; v++) {
            int ccBits = v <= 9 ? 8 : 16;
            int neededBits = 4 + ccBits + data.length * 8;
            if (neededBits <= dataCodewords(v) * 8) {
                version = v;
                break;
            }
        }
        if (version < 0) {
            throw new IllegalArgumentException("QR payload too long: " + data.length + " bytes");
        }
        int capBytes = dataCodewords(version);
        byte[] bb = new byte[capBytes];
        int bitLen = 0;
        bitLen = appendBits(bb, bitLen, 0x4, 4); // Byte mode
        bitLen = appendBits(bb, bitLen, data.length, version <= 9 ? 8 : 16);
        for (byte b : data) {
            bitLen = appendBits(bb, bitLen, b & 0xFF, 8);
        }
        int term = Math.min(4, capBytes * 8 - bitLen);
        bitLen = appendBits(bb, bitLen, 0, term);
        int padZero = (8 - (bitLen % 8)) % 8;
        bitLen = appendBits(bb, bitLen, 0, padZero);
        for (int pad = 0xEC; bitLen < capBytes * 8; pad ^= 0xEC ^ 0x11) {
            bitLen = appendBits(bb, bitLen, pad, 8);
        }

        byte[] allCodewords = addEccAndInterleave(bb, version);
        int sz = version * 4 + 17;
        boolean[][] mods = new boolean[sz][sz];
        boolean[][] isFunc = new boolean[sz][sz];
        drawFunctionPatterns(mods, isFunc, version);
        drawCodewords(mods, isFunc, allCodewords);

        int bestMask = 0;
        long minPenalty = Long.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            applyMask(mods, isFunc, mask);
            drawFormatBits(mods, isFunc, mask);
            long pen = penaltyScore(mods);
            if (pen < minPenalty) {
                minPenalty = pen;
                bestMask = mask;
            }
            applyMask(mods, isFunc, mask);
        }
        applyMask(mods, isFunc, bestMask);
        drawFormatBits(mods, isFunc, bestMask);
        return new QrMatrix(sz, mods);
    }

    private static int appendBits(byte[] buf, int bitLen, int val, int len) {
        for (int i = len - 1; i >= 0; i--) {
            if (((val >>> i) & 1) != 0) {
                buf[bitLen >>> 3] |= (byte) (1 << (7 - (bitLen & 7)));
            }
            bitLen++;
        }
        return bitLen;
    }

    private static int rawDataModules(int ver) {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int numAlign = ver / 7 + 2;
            result -= (25 * numAlign - 10) * numAlign - 55;
            if (ver >= 7) {
                int verBits = 36;
                result = result - verBits;
            }
        }
        return result;
    }

    private static int dataCodewords(int ver) {
        return rawDataModules(ver) / 8 - ECC_PER_BLOCK[ver] * NUM_BLOCKS[ver];
    }

    private static byte[] addEccAndInterleave(byte[] data, int ver) {
        int numBlocks = NUM_BLOCKS[ver];
        int blockEccLen = ECC_PER_BLOCK[ver];
        int rawCodewords = rawDataModules(ver) / 8;
        int numShortBlocks = numBlocks - rawCodewords % numBlocks;
        int shortBlockLen = rawCodewords / numBlocks;
        byte[][] blocks = new byte[numBlocks][];
        byte[] rsDiv = rsDivisor(blockEccLen);
        int k = 0;
        for (int i = 0; i < numBlocks; i++) {
            int datLen = shortBlockLen - blockEccLen + (i < numShortBlocks ? 0 : 1);
            byte[] dat = Arrays.copyOfRange(data, k, k + datLen);
            k += datLen;
            byte[] ecc = rsRemainder(dat, rsDiv);
            byte[] blk = Arrays.copyOf(dat, shortBlockLen + 1);
            for (int e = 0; e < blockEccLen; e++) {
                blk[shortBlockLen - blockEccLen + 1 + e] = ecc[e];
            }
            if (i < numShortBlocks) {
                blk[datLen] = 0;
            }
            blocks[i] = blk;
        }
        byte[] out = new byte[rawCodewords];
        int p = 0;
        for (int i = 0; i < blocks[0].length; i++) {
            for (int j = 0; j < blocks.length; j++) {
                if (i != shortBlockLen - blockEccLen || j >= numShortBlocks) {
                    out[p++] = blocks[j][i];
                }
            }
        }
        return out;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) rsMultiply(result[j] & 0xFF, root);
                if (j + 1 < result.length) {
                    result[j] ^= result[j + 1];
                }
            }
            root = rsMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            for (int i = 0; i < result.length - 1; i++) {
                result[i] = result[i + 1];
            }
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) rsMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int rsMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static void setFunc(boolean[][] mods, boolean[][] isFunc, int x, int y, boolean dark) {
        mods[y][x] = dark;
        isFunc[y][x] = true;
    }

    private static void drawFunctionPatterns(boolean[][] mods, boolean[][] isFunc, int ver) {
        int sz = mods.length;
        for (int i = 0; i < sz; i++) {
            setFunc(mods, isFunc, 6, i, i % 2 == 0);
            setFunc(mods, isFunc, i, 6, i % 2 == 0);
        }
        drawFinder(mods, isFunc, 3, 3);
        drawFinder(mods, isFunc, sz - 4, 3);
        drawFinder(mods, isFunc, 3, sz - 4);
        int[] align = alignmentPositions(ver);
        int n = align.length;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (!(i == 0 && j == 0 || i == 0 && j == n - 1 || i == n - 1 && j == 0)) {
                    drawAlignment(mods, isFunc, align[i], align[j]);
                }
            }
        }
        drawFormatBits(mods, isFunc, 0);
        if (ver >= 7) {
            drawVersion(mods, isFunc, ver);
        }
    }

    private static void drawFinder(boolean[][] mods, boolean[][] isFunc, int x, int y) {
        int sz = mods.length;
        for (int iy = 0; iy <= 8; iy++) {
            int dy = iy - 4;
            for (int ix = 0; ix <= 8; ix++) {
                int dx = ix - 4;
                int xx = x + dx;
                int yy = y + dy;
                if (0 <= xx && xx < sz && 0 <= yy && yy < sz) {
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    setFunc(mods, isFunc, xx, yy, dist != 2 && dist != 4);
                }
            }
        }
    }

    private static void drawAlignment(boolean[][] mods, boolean[][] isFunc, int x, int y) {
        for (int iy = 0; iy <= 4; iy++) {
            int dy = iy - 2;
            for (int ix = 0; ix <= 4; ix++) {
                int dx = ix - 2;
                setFunc(mods, isFunc, x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
    }

    private static int[] alignmentPositions(int ver) {
        if (ver == 1) {
            return new int[0];
        }
        int numAlign = ver / 7 + 2;
        int sz = ver * 4 + 17;
        int step = (ver == 32) ? 26 : (ver * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2) * 2;
        int[] res = new int[numAlign];
        res[0] = 6;
        for (int i = numAlign - 1, pos = sz - 7; i >= 1; i--, pos -= step) {
            res[i] = pos;
        }
        return res;
    }

    private static void drawFormatBits(boolean[][] mods, boolean[][] isFunc, int mask) {
        int sz = mods.length;
        int data = (0 << 3) | mask; // ECC Medium format bits = 0
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) {
            setFunc(mods, isFunc, 8, i, ((bits >>> i) & 1) != 0);
        }
        setFunc(mods, isFunc, 8, 7, ((bits >>> 6) & 1) != 0);
        setFunc(mods, isFunc, 8, 8, ((bits >>> 7) & 1) != 0);
        setFunc(mods, isFunc, 7, 8, ((bits >>> 8) & 1) != 0);
        for (int i = 9; i < 15; i++) {
            setFunc(mods, isFunc, 14 - i, 8, ((bits >>> i) & 1) != 0);
        }
        for (int i = 0; i < 8; i++) {
            setFunc(mods, isFunc, sz - 1 - i, 8, ((bits >>> i) & 1) != 0);
        }
        for (int i = 8; i < 15; i++) {
            setFunc(mods, isFunc, 8, sz - 15 + i, ((bits >>> i) & 1) != 0);
        }
        setFunc(mods, isFunc, 8, sz - 8, true);
    }

    private static void drawVersion(boolean[][] mods, boolean[][] isFunc, int ver) {
        int sz = mods.length;
        int rem = ver;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        }
        int bits = (ver << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean bit = ((bits >>> i) & 1) != 0;
            int a = sz - 11 + i % 3;
            int b = i / 3;
            setFunc(mods, isFunc, a, b, bit);
            setFunc(mods, isFunc, b, a, bit);
        }
    }

    private static void drawCodewords(boolean[][] mods, boolean[][] isFunc, byte[] data) {
        int sz = mods.length;
        int i = 0;
        int step = 2;
        for (int right = sz - 1; right >= 1; right = right - step) {
            if (right == 6) {
                right = 5;
            }
            for (int vert = 0; vert < sz; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? sz - 1 - vert : vert;
                    if (!isFunc[y][x] && i < data.length * 8) {
                        mods[y][x] = ((data[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
    }

    private static void applyMask(boolean[][] mods, boolean[][] isFunc, int mask) {
        int sz = mods.length;
        for (int y = 0; y < sz; y++) {
            for (int x = 0; x < sz; x++) {
                if (isFunc[y][x]) {
                    continue;
                }
                boolean inv;
                switch (mask) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                mods[y][x] ^= inv;
            }
        }
    }

    private static long penaltyScore(boolean[][] mods) {
        int sz = mods.length;
        long score = 0;
        int dark = 0;
        for (int y = 0; y < sz; y++) {
            boolean runColor = false;
            int runX = 0;
            for (int x = 0; x < sz; x++) {
                if (mods[y][x]) {
                    dark++;
                }
                if (mods[y][x] == runColor) {
                    runX++;
                    if (runX == 5) {
                        score += 3;
                    } else if (runX > 5) {
                        score++;
                    }
                } else {
                    runColor = mods[y][x];
                    runX = 1;
                }
            }
        }
        for (int x = 0; x < sz; x++) {
            boolean runColor = false;
            int runY = 0;
            for (int y = 0; y < sz; y++) {
                if (mods[y][x] == runColor) {
                    runY++;
                    if (runY == 5) {
                        score += 3;
                    } else if (runY > 5) {
                        score++;
                    }
                } else {
                    runColor = mods[y][x];
                    runY = 1;
                }
            }
        }
        for (int y = 0; y < sz - 1; y++) {
            for (int x = 0; x < sz - 1; x++) {
                boolean c = mods[y][x];
                if (c == mods[y][x + 1] && c == mods[y + 1][x] && c == mods[y + 1][x + 1]) {
                    score += 3;
                }
            }
        }
        int total = sz * sz;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        score += Math.max(0, k) * 10L;
        return score;
    }
}
