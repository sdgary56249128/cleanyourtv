package com.gathin.tvhome;

import java.nio.charset.StandardCharsets;

/** One fixed size of QR code (version 4, error correction L, mask 0): room for 78 bytes, which a LAN address fits. */
final class QrCode {
    static final int SIZE = 33;
    private static final int DATA = 80, ECC = 20;

    private QrCode() {}

    /** True is a dark square, [row][column]. */
    static boolean[][] encode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > DATA - 2) throw new IllegalArgumentException("Too long for this QR code");
        int[] words = new int[DATA + ECC];
        int bit = put(words, 0, 4, 4);
        bit = put(words, bit, bytes.length, 8);
        for (byte value : bytes) bit = put(words, bit, value & 255, 8);
        bit += Math.min(4, DATA * 8 - bit);
        for (int i = (bit + 7) / 8, pad = 0xEC; i < DATA; i++, pad ^= 0xEC ^ 0x11) words[i] = pad;
        correct(words);

        boolean[][] dark = new boolean[SIZE][SIZE], fixed = new boolean[SIZE][SIZE];
        finder(dark, fixed, 0, 0);
        finder(dark, fixed, 0, SIZE - 7);
        finder(dark, fixed, SIZE - 7, 0);
        for (int i = 8; i < SIZE - 8; i++) {
            set(dark, fixed, 6, i, i % 2 == 0);
            set(dark, fixed, i, 6, i % 2 == 0);
        }
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
            set(dark, fixed, 26 + y, 26 + x, Math.max(Math.abs(x), Math.abs(y)) != 1);
        }
        format(dark, fixed);

        int index = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            boolean up = ((right + 1) & 2) == 0;
            for (int step = 0; step < SIZE; step++) {
                int y = up ? SIZE - 1 - step : step;
                for (int x = right; x > right - 2; x--) {
                    if (fixed[y][x]) continue;
                    boolean value = index < words.length * 8 && (words[index >> 3] >> (7 - (index & 7)) & 1) != 0;
                    index++;
                    dark[y][x] = value ^ (x + y) % 2 == 0;
                }
            }
        }
        return dark;
    }

    private static int put(int[] words, int bit, int value, int count) {
        for (int i = count - 1; i >= 0; i--, bit++) words[bit >> 3] |= (value >> i & 1) << (7 - (bit & 7));
        return bit;
    }

    private static void set(boolean[][] dark, boolean[][] fixed, int y, int x, boolean value) {
        dark[y][x] = value;
        fixed[y][x] = true;
    }

    /** The big corner square with its light border. */
    private static void finder(boolean[][] dark, boolean[][] fixed, int top, int left) {
        for (int y = -1; y <= 7; y++) for (int x = -1; x <= 7; x++) {
            if (top + y < 0 || left + x < 0 || top + y >= SIZE || left + x >= SIZE) continue;
            int ring = Math.max(Math.abs(x - 3), Math.abs(y - 3));
            set(dark, fixed, top + y, left + x, ring != 2 && ring != 4);
        }
    }

    private static void format(boolean[][] dark, boolean[][] fixed) {
        int data = 1 << 3, rest = data;   // level L, mask 0
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >> 9) * 0x537;
        int bits = (data << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >> i & 1) != 0;
            if (i < 6) set(dark, fixed, i, 8, on);
            else if (i < 8) set(dark, fixed, i + 1, 8, on);
            else if (i == 8) set(dark, fixed, 8, 7, on);
            else set(dark, fixed, 8, 14 - i, on);
            if (i < 8) set(dark, fixed, 8, SIZE - 1 - i, on);
            else set(dark, fixed, SIZE - 15 + i, 8, on);
        }
        set(dark, fixed, SIZE - 8, 8, true);
    }

    /** Reed-Solomon over GF(256): writes the correction words after the data. */
    private static void correct(int[] words) {
        int[] divisor = new int[ECC];
        divisor[ECC - 1] = 1;
        for (int i = 0, root = 1; i < ECC; i++, root = times(root, 2)) {
            for (int j = 0; j < ECC; j++) divisor[j] = times(divisor[j], root) ^ (j + 1 < ECC ? divisor[j + 1] : 0);
        }
        int[] rest = new int[ECC];
        for (int i = 0; i < DATA; i++) {
            int factor = words[i] ^ rest[0];
            System.arraycopy(rest, 1, rest, 0, ECC - 1);
            rest[ECC - 1] = 0;
            for (int j = 0; j < ECC; j++) rest[j] ^= times(divisor[j], factor);
        }
        System.arraycopy(rest, 0, words, DATA, ECC);
    }

    private static int times(int a, int b) {
        int result = 0;
        for (int i = 7; i >= 0; i--) result = (result << 1 ^ (result >> 7) * 0x11D) ^ (b >> i & 1) * a;
        return result;
    }
}
