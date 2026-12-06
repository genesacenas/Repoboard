package com.bainamigo.repoboard;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Arrays;

/** GitHub's sealed box, built by hand: a secret reaches the
 *  Actions API only as ciphertext under the repo's public key
 *  (libsodium crypto_box_seal — an ephemeral X25519 keypair,
 *  a BLAKE2b-derived nonce, XSalsa20-Poly1305). No library
 *  rides in this app, so the primitives stand here in plain
 *  Java, each one proven against its published test vectors
 *  and the whole against libsodium itself before this door
 *  was allowed to ship. Plaintext exists only in the caller's
 *  hands; what crosses the wire is the sealed box. */
public class SealedBox {

    // ---------- public face ----------

    /** Seals msg for the recipient public key (32 bytes).
     *  Returns ephemeral public key (32) || box, the exact
     *  bytes GitHub's public-key endpoint expects back,
     *  base64'd, as encrypted_value. */
    public static byte[] seal(byte[] msg, byte[] recipientPk) {
        byte[] esk = new byte[32];
        new SecureRandom().nextBytes(esk);
        byte[] epk = x25519(esk, BASE);
        byte[] shared = x25519(esk, recipientPk);
        if (allZero(shared)) {
            throw new IllegalStateException(
                    "recipient key produced no shared secret");
        }
        byte[] nonce = blake2b(24, epk, recipientPk);
        byte[] boxed = secretBox(msg, nonce, shared);
        byte[] out = new byte[32 + boxed.length];
        System.arraycopy(epk, 0, out, 0, 32);
        System.arraycopy(boxed, 0, out, 32, boxed.length);
        return out;
    }

    private static boolean allZero(byte[] b) {
        int acc = 0;
        for (byte v : b) acc |= v;
        return acc == 0;
    }

    private static final byte[] BASE = basePoint();

    private static byte[] basePoint() {
        byte[] b = new byte[32];
        b[0] = 9;
        return b;
    }

    // ---------- X25519 (RFC 7748) ----------

    private static final BigInteger P =
            BigInteger.ONE.shiftLeft(255).subtract(
                    BigInteger.valueOf(19));
    private static final BigInteger A24 =
            BigInteger.valueOf(121665);

    static byte[] x25519(byte[] scalar, byte[] uBytes) {
        byte[] k = scalar.clone();
        k[0] &= (byte) 248;
        k[31] &= (byte) 127;
        k[31] |= (byte) 64;
        BigInteger x1 = decodeU(uBytes);
        BigInteger x2 = BigInteger.ONE, z2 = BigInteger.ZERO;
        BigInteger x3 = x1, z3 = BigInteger.ONE;
        int swap = 0;
        BigInteger kInt = decodeLE(k);
        for (int t = 254; t >= 0; t--) {
            int kt = kInt.testBit(t) ? 1 : 0;
            swap ^= kt;
            if (swap == 1) {
                BigInteger tmp;
                tmp = x2; x2 = x3; x3 = tmp;
                tmp = z2; z2 = z3; z3 = tmp;
            }
            swap = kt;
            BigInteger a = x2.add(z2).mod(P);
            BigInteger aa = a.multiply(a).mod(P);
            BigInteger b = x2.subtract(z2).mod(P);
            BigInteger bb = b.multiply(b).mod(P);
            BigInteger e = aa.subtract(bb).mod(P);
            BigInteger c = x3.add(z3).mod(P);
            BigInteger d = x3.subtract(z3).mod(P);
            BigInteger da = d.multiply(a).mod(P);
            BigInteger cb = c.multiply(b).mod(P);
            BigInteger s1 = da.add(cb).mod(P);
            BigInteger s2 = da.subtract(cb).mod(P);
            x3 = s1.multiply(s1).mod(P);
            z3 = x1.multiply(s2.multiply(s2).mod(P)).mod(P);
            x2 = aa.multiply(bb).mod(P);
            z2 = e.multiply(aa.add(A24.multiply(e).mod(P))
                    .mod(P)).mod(P);
        }
        if (swap == 1) {
            BigInteger tmp;
            tmp = x2; x2 = x3; x3 = tmp;
            tmp = z2; z2 = z3; z3 = tmp;
        }
        BigInteger res = x2.multiply(
                z2.modPow(P.subtract(BigInteger.TWO), P)).mod(P);
        return encodeU(res);
    }

    private static BigInteger decodeLE(byte[] b) {
        byte[] be = new byte[b.length];
        for (int i = 0; i < b.length; i++) {
            be[i] = b[b.length - 1 - i];
        }
        return new BigInteger(1, be);
    }

    private static BigInteger decodeU(byte[] b) {
        byte[] c = b.clone();
        c[31] &= (byte) 127;
        return decodeLE(c).mod(P);
    }

    private static byte[] encodeU(BigInteger v) {
        BigInteger x = v.mod(P);
        byte[] be = x.toByteArray();
        byte[] out = new byte[32];
        for (int i = 0; i < be.length && i < 32; i++) {
            out[i] = be[be.length - 1 - i];
        }
        return out;
    }

    // ---------- BLAKE2b (RFC 7693), unkeyed, any out length ----------

    private static final long[] B2_IV = {
            0x6a09e667f3bcc908L, 0xbb67ae8584caa73bL,
            0x3c6ef372fe94f82bL, 0xa54ff53a5f1d36f1L,
            0x510e527fade682d1L, 0x9b05688c2b3e6c1fL,
            0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L};

    private static final byte[][] B2_SIGMA = {
            {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15},
            {14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3},
            {11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4},
            {7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8},
            {9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13},
            {2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9},
            {12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11},
            {13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10},
            {6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5},
            {10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0}};

    static byte[] blake2b(int outLen, byte[]... parts) {
        int total = 0;
        for (byte[] p : parts) total += p.length;
        byte[] data = new byte[total];
        int pos = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, data, pos, p.length);
            pos += p.length;
        }
        long[] h = B2_IV.clone();
        h[0] ^= 0x01010000L ^ outLen; // unkeyed, fanout 1, depth 1
        byte[] block = new byte[128];
        int off = 0;
        long counter = 0;
        while (true) {
            int take = Math.min(128, data.length - off);
            Arrays.fill(block, (byte) 0);
            if (take > 0) {
                System.arraycopy(data, off, block, 0, take);
            }
            counter += (data.length - off <= 128)
                    ? Math.max(take, 0) : 128;
            boolean last = data.length - off <= 128;
            b2Compress(h, block, counter, last);
            off += 128;
            if (last) break;
        }
        byte[] full = new byte[64];
        for (int i = 0; i < 8; i++) {
            writeLE64(full, i * 8, h[i]);
        }
        return Arrays.copyOf(full, outLen);
    }

    private static void b2Compress(long[] h, byte[] block,
            long counter, boolean last) {
        long[] m = new long[16];
        long[] v = new long[16];
        for (int i = 0; i < 16; i++) {
            m[i] = readLE64(block, i * 8);
        }
        System.arraycopy(h, 0, v, 0, 8);
        System.arraycopy(B2_IV, 0, v, 8, 8);
        v[12] ^= counter;
        if (last) v[14] ^= -1L;
        for (int r = 0; r < 12; r++) {
            byte[] s = B2_SIGMA[r % 10];
            b2G(v, m, 0, 4, 8, 12, s[0], s[1]);
            b2G(v, m, 1, 5, 9, 13, s[2], s[3]);
            b2G(v, m, 2, 6, 10, 14, s[4], s[5]);
            b2G(v, m, 3, 7, 11, 15, s[6], s[7]);
            b2G(v, m, 0, 5, 10, 15, s[8], s[9]);
            b2G(v, m, 1, 6, 11, 12, s[10], s[11]);
            b2G(v, m, 2, 7, 8, 13, s[12], s[13]);
            b2G(v, m, 3, 4, 9, 14, s[14], s[15]);
        }
        for (int i = 0; i < 8; i++) h[i] ^= v[i] ^ v[i + 8];
    }

    private static void b2G(long[] v, long[] m, int a, int b,
            int c, int d, int x, int y) {
        v[a] = v[a] + v[b] + m[x];
        v[d] = Long.rotateRight(v[d] ^ v[a], 32);
        v[c] = v[c] + v[d];
        v[b] = Long.rotateRight(v[b] ^ v[c], 24);
        v[a] = v[a] + v[b] + m[y];
        v[d] = Long.rotateRight(v[d] ^ v[a], 16);
        v[c] = v[c] + v[d];
        v[b] = Long.rotateRight(v[b] ^ v[c], 63);
    }

    // ---------- HSalsa20 / Salsa20 ----------

    private static final int[] SIGMA = {
            0x61707865, 0x3320646e, 0x79622d32, 0x6b206574};

    /** HSalsa20: 32-byte key, 16-byte input -> 32-byte subkey. */
    static byte[] hsalsa20(byte[] key, byte[] in16) {
        int[] x = new int[16];
        x[0] = SIGMA[0];
        x[5] = SIGMA[1];
        x[10] = SIGMA[2];
        x[15] = SIGMA[3];
        int[] kw = readLE32(key);
        x[1] = kw[0]; x[2] = kw[1]; x[3] = kw[2]; x[4] = kw[3];
        x[11] = kw[4]; x[12] = kw[5]; x[13] = kw[6]; x[14] = kw[7];
        int[] nw = readLE32(in16);
        x[6] = nw[0]; x[7] = nw[1]; x[8] = nw[2]; x[9] = nw[3];
        int[] y = x.clone();
        for (int i = 0; i < 10; i++) {
            salsaRounds(y);
        }
        // The HSalsa20 selection, exactly as libsodium's core
        // computes it (verified word for word against
        // crypto_core_hsalsa20): the post-round state words
        // 0, 5, 10, 15, then 6, 7, 8, 9 — raw, with no
        // feed-forward subtraction.
        byte[] out = new byte[32];
        int[] sel = {0, 5, 10, 15, 6, 7, 8, 9};
        for (int i = 0; i < 8; i++) {
            writeLE32(out, i * 4, y[sel[i]]);
        }
        return out;
    }

    private static void salsaRounds(int[] x) {
        // column round then row round (one double round)
        x[4] ^= Integer.rotateLeft(x[0] + x[12], 7);
        x[8] ^= Integer.rotateLeft(x[4] + x[0], 9);
        x[12] ^= Integer.rotateLeft(x[8] + x[4], 13);
        x[0] ^= Integer.rotateLeft(x[12] + x[8], 18);
        x[9] ^= Integer.rotateLeft(x[5] + x[1], 7);
        x[13] ^= Integer.rotateLeft(x[9] + x[5], 9);
        x[1] ^= Integer.rotateLeft(x[13] + x[9], 13);
        x[5] ^= Integer.rotateLeft(x[1] + x[13], 18);
        x[14] ^= Integer.rotateLeft(x[10] + x[6], 7);
        x[2] ^= Integer.rotateLeft(x[14] + x[10], 9);
        x[6] ^= Integer.rotateLeft(x[2] + x[14], 13);
        x[10] ^= Integer.rotateLeft(x[6] + x[2], 18);
        x[3] ^= Integer.rotateLeft(x[15] + x[11], 7);
        x[7] ^= Integer.rotateLeft(x[3] + x[15], 9);
        x[11] ^= Integer.rotateLeft(x[7] + x[3], 13);
        x[15] ^= Integer.rotateLeft(x[11] + x[7], 18);
        x[1] ^= Integer.rotateLeft(x[0] + x[3], 7);
        x[2] ^= Integer.rotateLeft(x[1] + x[0], 9);
        x[3] ^= Integer.rotateLeft(x[2] + x[1], 13);
        x[0] ^= Integer.rotateLeft(x[3] + x[2], 18);
        x[6] ^= Integer.rotateLeft(x[5] + x[4], 7);
        x[7] ^= Integer.rotateLeft(x[6] + x[5], 9);
        x[4] ^= Integer.rotateLeft(x[7] + x[6], 13);
        x[5] ^= Integer.rotateLeft(x[4] + x[7], 18);
        x[11] ^= Integer.rotateLeft(x[10] + x[9], 7);
        x[8] ^= Integer.rotateLeft(x[11] + x[10], 9);
        x[9] ^= Integer.rotateLeft(x[8] + x[11], 13);
        x[10] ^= Integer.rotateLeft(x[9] + x[8], 18);
        x[12] ^= Integer.rotateLeft(x[15] + x[14], 7);
        x[13] ^= Integer.rotateLeft(x[12] + x[15], 9);
        x[14] ^= Integer.rotateLeft(x[13] + x[12], 13);
        x[15] ^= Integer.rotateLeft(x[14] + x[13], 18);
    }

    /** Salsa20 keystream block: 32-byte key, 16-byte input
     *  (8-byte nonce || 8-byte block counter), 64 bytes out. */
    private static byte[] salsaBlock(byte[] key, byte[] in16,
            long counter) {
        int[] x = new int[16];
        x[0] = SIGMA[0];
        x[5] = SIGMA[1];
        x[10] = SIGMA[2];
        x[15] = SIGMA[3];
        int[] kw = readLE32(key);
        x[1] = kw[0]; x[2] = kw[1]; x[3] = kw[2]; x[4] = kw[3];
        x[11] = kw[4]; x[12] = kw[5]; x[13] = kw[6]; x[14] = kw[7];
        int[] nw = readLE32(in16);
        x[6] = nw[0]; x[7] = nw[1];
        x[8] = (int) counter;
        x[9] = (int) (counter >>> 32);
        int[] y = x.clone();
        for (int i = 0; i < 10; i++) {
            salsaRounds(y);
        }
        byte[] out = new byte[64];
        for (int i = 0; i < 16; i++) {
            writeLE32(out, i * 4, y[i] + x[i]);
        }
        return out;
    }

    private static byte[] xsalsaStream(byte[] subkey,
            byte[] nonce8, int len) {
        byte[] in16 = new byte[16];
        System.arraycopy(nonce8, 0, in16, 0, 8);
        byte[] out = new byte[len];
        long counter = 0;
        int off = 0;
        while (off < len) {
            byte[] block = salsaBlock(subkey, in16, counter++);
            int take = Math.min(64, len - off);
            System.arraycopy(block, 0, out, off, take);
            off += take;
        }
        return out;
    }

    // ---------- Poly1305 (RFC 8439) ----------

    static byte[] poly1305(byte[] msg, byte[] key32) {
        BigInteger r = decodeLE(
                Arrays.copyOfRange(key32, 0, 16));
        r = r.and(new BigInteger("0ffffffc0ffffffc0ffffffc0fffffff",
                16));
        BigInteger s = decodeLE(
                Arrays.copyOfRange(key32, 16, 32));
        BigInteger p = BigInteger.ONE.shiftLeft(130)
                .subtract(BigInteger.valueOf(5));
        BigInteger acc = BigInteger.ZERO;
        int off = 0;
        while (off < msg.length) {
            int take = Math.min(16, msg.length - off);
            byte[] chunk = new byte[take + 1];
            System.arraycopy(msg, off, chunk, 0, take);
            chunk[take] = 1;
            BigInteger n = decodeLE(chunk);
            acc = acc.add(n).multiply(r).mod(p);
            off += take;
        }
        BigInteger tag = acc.add(s).mod(
                BigInteger.ONE.shiftLeft(128));
        byte[] be = tag.toByteArray();
        byte[] out = new byte[16];
        for (int i = 0; i < be.length && i < 16; i++) {
            out[i] = be[be.length - 1 - i];
        }
        return out;
    }

    // ---------- NaCl secretbox (XSalsa20-Poly1305) ----------

    /** crypto_box_afternm with the beforenm key derived from
     *  the raw shared secret: k = HSalsa20(shared, 0^16), then
     *  secretbox under k with the 24-byte nonce. Output is
     *  MAC (16) || ciphertext — the crypto_box_easy shape. */
    static byte[] secretBox(byte[] msg, byte[] nonce24,
            byte[] shared) {
        byte[] beforenm = hsalsa20(shared, new byte[16]);
        byte[] nonceFirst = Arrays.copyOfRange(nonce24, 0, 16);
        byte[] subkey = hsalsa20(beforenm, nonceFirst);
        byte[] nonceLast = new byte[8];
        System.arraycopy(nonce24, 16, nonceLast, 0, 8);
        byte[] stream = xsalsaStream(subkey, nonceLast,
                32 + msg.length);
        byte[] polyKey = Arrays.copyOfRange(stream, 0, 32);
        byte[] ct = new byte[msg.length];
        for (int i = 0; i < msg.length; i++) {
            ct[i] = (byte) (msg[i] ^ stream[32 + i]);
        }
        byte[] mac = poly1305(ct, polyKey);
        byte[] out = new byte[16 + ct.length];
        System.arraycopy(mac, 0, out, 0, 16);
        System.arraycopy(ct, 0, out, 16, ct.length);
        return out;
    }

    // ---------- little-endian helpers ----------

    private static int[] readLE32(byte[] b) {
        int[] out = new int[b.length / 4];
        for (int i = 0; i < out.length; i++) {
            out[i] = (b[i * 4] & 0xff)
                    | ((b[i * 4 + 1] & 0xff) << 8)
                    | ((b[i * 4 + 2] & 0xff) << 16)
                    | ((b[i * 4 + 3] & 0xff) << 24);
        }
        return out;
    }

    private static void writeLE32(byte[] out, int off, int v) {
        out[off] = (byte) v;
        out[off + 1] = (byte) (v >>> 8);
        out[off + 2] = (byte) (v >>> 16);
        out[off + 3] = (byte) (v >>> 24);
    }

    private static long readLE64(byte[] b, int off) {
        long v = 0;
        for (int i = 7; i >= 0; i--) {
            v = (v << 8) | (b[off + i] & 0xffL);
        }
        return v;
    }

    private static void writeLE64(byte[] out, int off, long v) {
        for (int i = 0; i < 8; i++) {
            out[off + i] = (byte) (v >>> (8 * i));
        }
    }
}
