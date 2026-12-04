package com.bainamigo.repoboard;

import java.io.UnsupportedEncodingException;

/** A small QR Code encoder: byte mode, versions 1-10, error
 *  correction M (falling back to L for longer text), the eight
 *  masks scored by the standard four penalty rules. Pure Java, no
 *  library: the share dialog draws the module grid itself.
 *
 *  A QR code is only a picture of bytes. The bytes here are a
 *  link; the other phone's camera reads the picture and opens the
 *  link, so nothing has to be typed or attached. */
public final class QrCode {

    public final int version;
    public final int size;
    private final boolean[][] modules;
    private final boolean[][] isFunction;

    // Per version 1..10 (index 0 unused): ECC codewords per block
    // and number of blocks, for levels L (0) and M (1).
    private static final int[][] ECC_PER_BLOCK = {
            {-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18},
            {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26}};
    private static final int[][] NUM_BLOCKS = {
            {-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4},
            {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5}};
    private static final int[] FORMAT_BITS = {1, 0}; // L=01, M=00

    /** Encodes text (UTF-8). Throws if it is too long for version 10. */
    public static QrCode encode(String text) {
        byte[] data;
        try {
            data = text.getBytes("UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        for (int level = 1; level >= 0; level--) {
            for (int ver = 1; ver <= 10; ver++) {
                int cap = dataCodewords(ver, level) * 8;
                int used = 4 + (ver <= 9 ? 8 : 16) + 8 * data.length;
                if (used <= cap) return new QrCode(ver, level, data);
            }
        }
        throw new IllegalArgumentException("Text too long for a QR code");
    }

    public boolean get(int x, int y) {
        return x >= 0 && x < size && y >= 0 && y < size && modules[y][x];
    }

    // ---------- construction ----------

    private QrCode(int ver, int level, byte[] text) {
        version = ver;
        size = ver * 4 + 17;
        modules = new boolean[size][size];
        isFunction = new boolean[size][size];

        // Bit stream: mode (byte = 0100), count, bytes, terminator, pad.
        int cap = dataCodewords(ver, level) * 8;
        boolean[] bits = new boolean[cap];
        int n = 0;
        n = put(bits, n, 4, 4);
        int ccBits = ver <= 9 ? 8 : 16;
        n = put(bits, n, text.length, ccBits);
        for (byte b : text) n = put(bits, n, b & 0xFF, 8);
        n += Math.min(4, cap - n);                 // terminator (zeros)
        n = (n + 7) / 8 * 8;                       // to a byte edge
        byte[] dataCw = new byte[cap / 8];
        for (int i = 0; i < n; i++) {
            if (bits[i]) dataCw[i >>> 3] |= 1 << (7 - (i & 7));
        }
        int filled = n / 8;
        for (int pad = 0xEC; filled < dataCw.length; pad ^= 0xEC ^ 0x11) {
            dataCw[filled++] = (byte) pad;
        }

        byte[] all = addEccAndInterleave(dataCw, ver, level);
        drawFunctionPatterns(level);
        drawCodewords(all);

        int bestMask = 0;
        long bestScore = Long.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            applyMask(m);
            drawFormatBits(level, m);
            long s = penalty();
            if (s < bestScore) {
                bestScore = s;
                bestMask = m;
            }
            applyMask(m);                          // XOR again: undo
        }
        applyMask(bestMask);
        drawFormatBits(level, bestMask);
    }

    private static int put(boolean[] bits, int at, int value, int len) {
        for (int i = len - 1; i >= 0; i--) {
            bits[at++] = ((value >>> i) & 1) != 0;
        }
        return at;
    }

    private static int rawModules(int ver) {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int numAlign = ver / 7 + 2;
            result -= (25 * numAlign - 10) * numAlign - 55;
            if (ver >= 7) result -= 36;
        }
        return result;
    }

    private static int dataCodewords(int ver, int level) {
        return rawModules(ver) / 8
                - ECC_PER_BLOCK[level][ver] * NUM_BLOCKS[level][ver];
    }

    // ---------- error correction ----------

    private static byte[] addEccAndInterleave(byte[] data, int ver,
            int level) {
        int numBlocks = NUM_BLOCKS[level][ver];
        int blockEccLen = ECC_PER_BLOCK[level][ver];
        int rawCodewords = rawModules(ver) / 8;
        int numShortBlocks = numBlocks - rawCodewords % numBlocks;
        int shortBlockLen = rawCodewords / numBlocks;

        byte[][] blocks = new byte[numBlocks][];
        byte[] divisor = rsDivisor(blockEccLen);
        for (int i = 0, k = 0; i < numBlocks; i++) {
            int datLen = shortBlockLen - blockEccLen
                    + (i < numShortBlocks ? 0 : 1);
            byte[] dat = new byte[datLen];
            System.arraycopy(data, k, dat, 0, datLen);
            k += datLen;
            byte[] ecc = rsRemainder(dat, divisor);
            byte[] block = new byte[shortBlockLen + 1];
            System.arraycopy(dat, 0, block, 0, datLen);
            // Short blocks leave one unused slot before the ECC.
            System.arraycopy(ecc, 0, block,
                    shortBlockLen + 1 - blockEccLen, blockEccLen);
            blocks[i] = block;
        }
        byte[] result = new byte[rawCodewords];
        for (int i = 0, k = 0; i < blocks[0].length; i++) {
            for (int j = 0; j < blocks.length; j++) {
                if (i != shortBlockLen - blockEccLen
                        || j >= numShortBlocks) {
                    result[k++] = blocks[j][i];
                }
            }
        }
        return result;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = (byte) gfMul(result[j] & 0xFF, root);
                if (j + 1 < degree) result[j] ^= result[j + 1];
            }
            root = gfMul(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= gfMul(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int gfMul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    // ---------- drawing ----------

    private void setFunction(int x, int y, boolean dark) {
        modules[y][x] = dark;
        isFunction[y][x] = true;
    }

    private static boolean bit(int x, int i) {
        return ((x >>> i) & 1) != 0;
    }

    private void drawFunctionPatterns(int level) {
        for (int i = 0; i < size; i++) {
            setFunction(6, i, i % 2 == 0);
            setFunction(i, 6, i % 2 == 0);
        }
        drawFinder(3, 3);
        drawFinder(size - 4, 3);
        drawFinder(3, size - 4);

        int[] pos = alignmentPositions();
        int num = pos.length;
        for (int i = 0; i < num; i++) {
            for (int j = 0; j < num; j++) {
                if (!((i == 0 && j == 0) || (i == 0 && j == num - 1)
                        || (i == num - 1 && j == 0))) {
                    drawAlignment(pos[i], pos[j]);
                }
            }
        }
        drawFormatBits(level, 0);
        drawVersion();
    }

    private void drawFormatBits(int level, int mask) {
        int data = FORMAT_BITS[level] << 3 | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        }
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) setFunction(8, i, bit(bits, i));
        setFunction(8, 7, bit(bits, 6));
        setFunction(8, 8, bit(bits, 7));
        setFunction(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) {
            setFunction(14 - i, 8, bit(bits, i));
        }
        for (int i = 0; i < 8; i++) {
            setFunction(size - 1 - i, 8, bit(bits, i));
        }
        for (int i = 8; i < 15; i++) {
            setFunction(8, size - 15 + i, bit(bits, i));
        }
        setFunction(8, size - 8, true);
    }

    private void drawVersion() {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        }
        int bits = version << 12 | rem;
        for (int i = 0; i < 18; i++) {
            boolean b = bit(bits, i);
            int a = size - 11 + i % 3;
            int c = i / 3;
            setFunction(a, c, b);
            setFunction(c, a, b);
        }
    }

    private void drawFinder(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                int xx = cx + dx;
                int yy = cy + dy;
                if (xx >= 0 && xx < size && yy >= 0 && yy < size) {
                    setFunction(xx, yy, dist != 2 && dist != 4);
                }
            }
        }
    }

    private void drawAlignment(int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                setFunction(cx + dx, cy + dy,
                        Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
    }

    private int[] alignmentPositions() {
        if (version == 1) return new int[0];
        int num = version / 7 + 2;
        int step = (version * 4 + num * 2 + 1) / (num * 2 - 2) * 2;
        int[] result = new int[num];
        result[0] = 6;
        for (int i = num - 1, pos = size - 7; i >= 1; i--, pos -= step) {
            result[i] = pos;
        }
        return result;
    }

    private void drawCodewords(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!isFunction[y][x] && i < data.length * 8) {
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private void applyMask(int mask) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert;
                switch (mask) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = x * y % 2 + x * y % 3 == 0; break;
                    case 6: invert = (x * y % 2 + x * y % 3) % 2 == 0;
                        break;
                    default: invert = ((x + y) % 2 + x * y % 3) % 2 == 0;
                        break;
                }
                if (invert && !isFunction[y][x]) {
                    modules[y][x] = !modules[y][x];
                }
            }
        }
    }

    // ---------- mask scoring (the standard four rules) ----------

    private long penalty() {
        long score = 0;
        // Rule 1: runs of five or more of one color, rows and columns.
        for (int a = 0; a < size; a++) {
            for (int dir = 0; dir < 2; dir++) {
                int run = 1;
                for (int b = 1; b < size; b++) {
                    boolean cur = dir == 0 ? modules[a][b] : modules[b][a];
                    boolean prev = dir == 0 ? modules[a][b - 1]
                            : modules[b - 1][a];
                    if (cur == prev) {
                        run++;
                        if (run == 5) score += 3;
                        else if (run > 5) score++;
                    } else {
                        run = 1;
                    }
                }
            }
        }
        // Rule 2: 2x2 blocks of one color.
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x]
                        && c == modules[y + 1][x + 1]) {
                    score += 3;
                }
            }
        }
        // Rule 3: finder-like 1:1:3:1:1 with four light modules beside.
        boolean[] p1 = pattern(new int[]{1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0});
        boolean[] p2 = pattern(new int[]{0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1});
        for (int a = 0; a < size; a++) {
            for (int b = 0; b + 11 <= size; b++) {
                boolean r1 = true, r2 = true, c1 = true, c2 = true;
                for (int k = 0; k < 11; k++) {
                    boolean rv = modules[a][b + k];
                    boolean cv = modules[b + k][a];
                    if (rv != p1[k]) r1 = false;
                    if (rv != p2[k]) r2 = false;
                    if (cv != p1[k]) c1 = false;
                    if (cv != p2[k]) c2 = false;
                }
                if (r1) score += 40;
                if (r2) score += 40;
                if (c1) score += 40;
                if (c2) score += 40;
            }
        }
        // Rule 4: balance of dark and light.
        int dark = 0;
        for (boolean[] row : modules) {
            for (boolean m : row) if (m) dark++;
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        if (k > 0) score += k * 10L;
        return score;
    }

    private static boolean[] pattern(int[] v) {
        boolean[] r = new boolean[v.length];
        for (int i = 0; i < v.length; i++) r[i] = v[i] == 1;
        return r;
    }
}
