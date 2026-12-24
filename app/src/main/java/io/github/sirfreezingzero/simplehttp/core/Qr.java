package io.github.sirfreezingzero.simplehttp.core;

import java.nio.charset.StandardCharsets;

/** QR codes for short text: byte mode, error level L, versions 1 to 5 (up to 106 bytes). */
public final class Qr {
    private static final int[] DATA = {19, 34, 55, 80, 108}, EC = {7, 10, 15, 20, 26};

    private Qr() {}

    /** Returns [row][column], true for dark. */
    public static boolean[][] encode(String text) {
        byte[] in = text.getBytes(StandardCharsets.UTF_8);
        int v = 0;
        while (v < 5 && in.length + 2 > DATA[v]) v++;
        if (v == 5) throw new IllegalArgumentException("too long");
        int nd = DATA[v], ne = EC[v], n = 21 + 4 * v;

        int[] cw = new int[nd + ne];
        int bit = put(cw, 0, 4, 4);
        bit = put(cw, bit, in.length, 8);
        for (byte b : in) bit = put(cw, bit, b & 0xff, 8);
        bit = Math.min(nd * 8, bit + 4);
        for (int i = (bit + 7) / 8, p = 0xec; i < nd; i++, p ^= 0xec ^ 0x11) cw[i] = p;
        reedSolomon(cw, nd, ne);

        boolean[][] m = new boolean[n][n], fixed = new boolean[n][n];
        finder(m, fixed, 0, 0);
        finder(m, fixed, 0, n - 7);
        finder(m, fixed, n - 7, 0);
        for (int i = 8; i < n - 8; i++) {
            set(m, fixed, 6, i, i % 2 == 0);
            set(m, fixed, i, 6, i % 2 == 0);
        }
        if (v > 0) {
            for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
                set(m, fixed, n - 7 + y, n - 7 + x, Math.max(Math.abs(x), Math.abs(y)) != 1);
            }
        }
        format(m, fixed, 0);
        int k = 0;
        for (int right = n - 1; right > 0; right -= 2) {
            if (right == 6) right--;
            boolean up = ((right + 1) & 2) == 0;
            for (int i = 0; i < n; i++) {
                int y = up ? n - 1 - i : i;
                for (int x = right; x > right - 2; x--) {
                    if (fixed[y][x]) continue;
                    m[y][x] = k < cw.length * 8 && (cw[k >> 3] >> (7 - (k & 7)) & 1) == 1;
                    k++;
                }
            }
        }
        boolean[][] best = null;
        int low = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] c = new boolean[n][];
            for (int y = 0; y < n; y++) {
                c[y] = m[y].clone();
                for (int x = 0; x < n; x++) if (!fixed[y][x] && masked(mask, y, x)) c[y][x] = !c[y][x];
            }
            format(c, fixed, mask);
            int p = penalty(c);
            if (p < low) {
                low = p;
                best = c;
            }
        }
        return best;
    }

    private static int put(int[] cw, int at, int value, int bits) {
        for (int i = bits - 1; i >= 0; i--, at++) cw[at >> 3] |= (value >> i & 1) << (7 - (at & 7));
        return at;
    }

    private static int mul(int a, int b) {
        int r = 0;
        for (; b > 0; b >>= 1) {
            if ((b & 1) == 1) r ^= a;
            a <<= 1;
            if (a > 255) a ^= 0x11d;
        }
        return r;
    }

    private static void reedSolomon(int[] cw, int nd, int ne) {
        int[] g = new int[ne + 1];
        g[0] = 1;
        for (int i = 0, root = 1; i < ne; i++, root = mul(root, 2)) {
            for (int j = i + 1; j > 0; j--) g[j] ^= mul(g[j - 1], root);
        }
        int[] rem = new int[nd + ne];
        System.arraycopy(cw, 0, rem, 0, nd);
        for (int i = 0; i < nd; i++) {
            int f = rem[i];
            for (int j = 0; j <= ne; j++) rem[i + j] ^= mul(g[j], f);
        }
        System.arraycopy(rem, nd, cw, nd, ne);
    }

    private static void set(boolean[][] m, boolean[][] fixed, int y, int x, boolean v) {
        m[y][x] = v;
        fixed[y][x] = true;
    }

    private static void finder(boolean[][] m, boolean[][] fixed, int top, int left) {
        for (int y = -1; y <= 7; y++) for (int x = -1; x <= 7; x++) {
            int r = top + y, c = left + x;
            if (r < 0 || c < 0 || r >= m.length || c >= m.length) continue;
            int d = Math.max(Math.abs(y - 3), Math.abs(x - 3));
            set(m, fixed, r, c, d != 2 && d != 4);
        }
    }

    private static void format(boolean[][] m, boolean[][] fixed, int mask) {
        int d = 1 << 3 | mask, r = d << 10; // 01 = level L
        for (int i = 14; i >= 10; i--) if ((r >> i & 1) == 1) r ^= 0x537 << (i - 10);
        int f = (d << 10 | r) ^ 0x5412, n = m.length;
        for (int i = 0; i < 15; i++) {
            boolean b = (f >> i & 1) == 1;
            // bit 0 is the least significant
            if (i < 6) set(m, fixed, i, 8, b);
            else if (i < 8) set(m, fixed, i + 1, 8, b);
            else if (i == 8) set(m, fixed, 8, 7, b);
            else set(m, fixed, 8, 14 - i, b);
            if (i < 8) set(m, fixed, 8, n - 1 - i, b);
            else set(m, fixed, n - 15 + i, 8, b);
        }
        set(m, fixed, n - 8, 8, true);
    }

    private static boolean masked(int mask, int y, int x) {
        switch (mask) {
            case 0: return (y + x) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (y + x) % 3 == 0;
            case 4: return (y / 2 + x / 3) % 2 == 0;
            case 5: return y * x % 2 + y * x % 3 == 0;
            case 6: return (y * x % 2 + y * x % 3) % 2 == 0;
            default: return ((y + x) % 2 + y * x % 3) % 2 == 0;
        }
    }

    private static int penalty(boolean[][] m) {
        int n = m.length, p = 0, dark = 0;
        for (int a = 0; a < n; a++) {
            int rh = 0, rv = 0;
            for (int b = 0; b < n; b++) {
                rh = b > 0 && m[a][b] == m[a][b - 1] ? rh + 1 : 1;
                rv = b > 0 && m[b][a] == m[b - 1][a] ? rv + 1 : 1;
                p += (rh == 5 ? 3 : rh > 5 ? 1 : 0) + (rv == 5 ? 3 : rv > 5 ? 1 : 0);
                if (m[a][b]) dark++;
                if (a > 0 && b > 0 && m[a][b] == m[a - 1][b] && m[a][b] == m[a][b - 1] && m[a][b] == m[a - 1][b - 1]) p += 3;
            }
        }
        return p + Math.abs(dark * 100 / (n * n) - 50) / 5 * 10;
    }
}
