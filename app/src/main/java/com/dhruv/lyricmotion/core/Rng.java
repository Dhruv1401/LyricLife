package com.dhruv.lyricmotion.core;

/** Small deterministic PRNG (mulberry32) so layouts look random but stay stable for the same seed. */
public final class Rng {
    private int a;

    public Rng(int seed) {
        a = seed == 0 ? 1 : seed;
    }

    /** Uniform in [0, 1). */
    public float next() {
        a += 0x6D2B79F5;
        int t = a;
        t = (t ^ (t >>> 15)) * (t | 1);
        t ^= t + (t ^ (t >>> 7)) * (t | 61);
        long u = (t ^ (t >>> 14)) & 0xFFFFFFFFL; // unsigned 32-bit
        float v = (float) (u / 4294967296.0);
        return v >= 1f ? 0.99999994f : v; // float rounding must never yield exactly 1

    }

    /** Uniform in [lo, hi). */
    public float range(float lo, float hi) {
        return lo + (hi - lo) * next();
    }
}
