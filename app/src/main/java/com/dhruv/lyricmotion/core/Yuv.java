package com.dhruv.lyricmotion.core;

import java.nio.ByteBuffer;

/**
 * Turns ARGB pixels into the three planes a video encoder takes: BT.709, limited range, one colour
 * sample for every four pixels. The planes may be separate or interleaved; strides say which.
 */
public final class Yuv {
    private final byte[] row;

    public Yuv(int width) {
        row = new byte[width];
    }

    /** Width and height must be even. Buffers are written at absolute positions; their own position is left alone. */
    public void write(int[] argb, int w, int h, ByteBuffer y, int yRow, int yPix, ByteBuffer u, int uRow, int uPix,
                      ByteBuffer v, int vRow, int vPix) {
        int y0 = y.position(), u0 = u.position(), v0 = v.position();
        ByteBuffer yb = y.duplicate();
        for (int j = 0; j < h; j++) {
            int at = j * w;
            if (yPix == 1) {
                for (int i = 0; i < w; i++) row[i] = (byte) luma(argb[at + i]);
                yb.position(y0 + j * yRow);
                yb.put(row, 0, w);
            } else {
                for (int i = 0; i < w; i++) y.put(y0 + j * yRow + i * yPix, (byte) luma(argb[at + i]));
            }
        }
        for (int j = 0; j < h / 2; j++) {
            int a = j * 2 * w, ur = u0 + j * uRow, vr = v0 + j * vRow;
            for (int i = 0; i < w / 2; i++) {
                int p = argb[a + 2 * i], q = argb[a + 2 * i + 1], s = argb[a + w + 2 * i], t = argb[a + w + 2 * i + 1];
                int r = (p >> 16 & 255) + (q >> 16 & 255) + (s >> 16 & 255) + (t >> 16 & 255);
                int g = (p >> 8 & 255) + (q >> 8 & 255) + (s >> 8 & 255) + (t >> 8 & 255);
                int b = (p & 255) + (q & 255) + (s & 255) + (t & 255);
                // 16.16 fixed point; the sums are four times too large, hence the shift by 18
                u.put(ur + i * uPix, (byte) (128 + (-6596 * r - 22189 * g + 28784 * b + (1 << 17) >> 18)));
                v.put(vr + i * vPix, (byte) (128 + (28784 * r - 26145 * g - 2639 * b + (1 << 17) >> 18)));
            }
        }
    }

    private static int luma(int c) {
        return 16 + (11966 * (c >> 16 & 255) + 40254 * (c >> 8 & 255) + 4064 * (c & 255) + 32768 >> 16);
    }
}
