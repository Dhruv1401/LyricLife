package com.dhruv.lyricmotion.core;

/**
 * Colours taken from the album art, as a small system rather than a lottery: accents[0] is the
 * cover's dominant hue, accents[1] a neighbour of it that lives in the cover too, accents[2] the
 * one contrasting accent. base is the dominant hue as near-black ink. Any of the three reads as
 * coloured type on a dark surface.
 */
public final class Palette {
    public final int[] accents; // 3 opaque RGB colors
    public final int base;      // opaque RGB dark tint

    public Palette(int[] accents, int base) {
        this.accents = accents;
        this.base = base;
    }

    /** Hues (OKLCH degrees) and chromas a song without artwork can be set in; each leads to a full palette. */
    private static final float[][] HOUSE = {
            {18f, 0.19f, 52f, 262f}, {268f, 0.17f, 305f, 74f}, {52f, 0.16f, 22f, 235f}, {155f, 0.15f, 190f, 62f},
            {302f, 0.17f, 345f, 82f}, {232f, 0.14f, 200f, 38f}, {350f, 0.18f, 305f, 90f}, {185f, 0.12f, 232f, 48f}
    };

    public static Palette fallback(int seed) {
        float[] p = HOUSE[(seed & 0x7FFFFFFF) % HOUSE.length];
        return new Palette(new int[]{accent(p[0], p[1], 0.70f), accent(p[2], p[1] * 0.9f, 0.74f), accent(p[3], 0.14f, 0.80f)},
                Oklab.fromLch(0.17f, 0.035f, p[0]));
    }

    /** Yellows are only yellow when they are light, so their accents sit higher than the rest. */
    private static int accent(float hue, float chroma, float L) {
        float yellow = Math.max(0f, 1f - hueGap(hue, 96f) / 42f);
        return Oklab.fromLch(L + 0.11f * yellow, Math.max(0f, Math.min(0.19f, chroma)), hue);
    }

    // ---------------------------------------------------------------- color math

    public static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    /** RGB (0..255 each) to HSL (h in 0..1, s, l). */
    public static float[] toHsl(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f;
        float g = ((rgb >> 8) & 255) / 255f;
        float b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        if (max == min) return new float[]{0f, 0f, l};
        float d = max - min;
        float s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
        float h;
        if (max == r) h = (g - b) / d + (g < b ? 6f : 0f);
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        h /= 6f;
        return new float[]{h, s, l};
    }

    public static int fromHsl(float h, float s, float l) {
        h = h - (float) Math.floor(h);
        s = clamp01(s);
        l = clamp01(l);
        float q = l < 0.5f ? l * (1f + s) : l + s - l * s;
        float p = 2f * l - q;
        float r = hueToRgb(p, q, h + 1f / 3f);
        float g = hueToRgb(p, q, h);
        float b = hueToRgb(p, q, h - 1f / 3f);
        // opaque: callers draw these colors directly, so the alpha channel must be set
        return 0xFF000000 | (Math.round(r * 255f) << 16) | (Math.round(g * 255f) << 8) | Math.round(b * 255f);
    }

    private static float hueToRgb(float p, float q, float t) {
        if (t < 0) t += 1f;
        if (t > 1) t -= 1f;
        if (t < 1f / 6f) return p + (q - p) * 6f * t;
        if (t < 1f / 2f) return q;
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f;
        return p;
    }

    /**
     * A vivid version of a colour: same hue, evenly bright whatever the hue (a blue and a yellow
     * at the same `lightness` are equally easy to read). A grey stays grey: it has no hue to boost.
     */
    public static int vivid(int rgb, float lightness, float saturation) {
        float[] c = Oklab.lch(rgb);
        float L = clamp01(0.34f + 0.64f * lightness);
        float hasHue = clamp01((c[1] - 0.008f) / 0.06f);
        float chroma = Math.min(0.19f, 0.94f * Oklab.maxChroma(L, c[2])) * clamp01(saturation) * hasHue;
        return Oklab.fromLch(L, chroma, c[2]);
    }

    /** Perceived brightness 0..1 of an RGB colour. */
    public static float luminance(int rgb) {
        return (0.2126f * ((rgb >> 16) & 255) + 0.7152f * ((rgb >> 8) & 255) + 0.0722f * (rgb & 255)) / 255f;
    }

    public static int withAlpha(int rgb, float a) {
        int al = Math.round(clamp01(a) * 255f);
        return (al << 24) | (rgb & 0xFFFFFF);
    }

    public static int mix(int a, int b, float t) {
        return Oklab.mix(a, b, t);
    }

    private static float hueGap(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    // ------------------------------------------------------------------ from artwork

    private static final int BINS = 36;

    /**
     * Reads a palette from ARGB pixels (e.g. a 40x40 downscale of the album art).
     *
     * Hues are counted by how much colour they carry (area times chroma), smoothed, and then
     * chosen by role. A cover with no second or third hue gets relatives of the one it has, never
     * a colour from nowhere; a black and white cover stays black and white, with at most the one
     * small colour it contains as its accent.
     */
    public static Palette fromPixels(int[] argb, int w, int h, int seed) {
        if (argb == null || argb.length == 0) return fallback(seed);
        float[] mass = new float[BINS], cx = new float[BINS], cy = new float[BINS], cSum = new float[BINS];
        float[] lab = new float[3];
        float tintA = 0f, tintB = 0f, colour = 0f;
        int seen = 0;
        int count = Math.min(argb.length, w * h);
        for (int i = 0; i < count; i++) {
            if ((argb[i] >>> 24) < 128) continue;
            seen++;
            Oklab.toLab(argb[i], lab, 0);
            tintA += lab[1];
            tintB += lab[2];
            float c = (float) Math.sqrt(lab[1] * lab[1] + lab[2] * lab[2]);
            if (c < 0.035f || lab[0] < 0.12f) continue;
            float hue = (float) Math.toDegrees(Math.atan2(lab[2], lab[1]));
            if (hue < 0f) hue += 360f;
            int bin = Math.min(BINS - 1, (int) (hue * BINS / 360f));
            // chroma counts more than area: a small saturated shape names a cover better than a dull wall
            float m = c * (float) Math.sqrt(c) * 8f;
            mass[bin] += m;
            cx[bin] += m * lab[1] / c;
            cy[bin] += m * lab[2] / c;
            cSum[bin] += m * c;
            colour += c;
        }
        if (seen == 0) return fallback(seed);
        float[] score = new float[BINS];
        for (int i = 0; i < BINS; i++) score[i] = mass[i] + 0.55f * (mass[(i + 1) % BINS] + mass[(i + BINS - 1) % BINS]);

        int top = best(score, -1f, 0f, 0f);
        colour /= seen;
        if (top < 0 || colour < 0.010f) return neutral(tintA / seen, tintB / seen, top < 0 ? -1f : hueOf(top, cx, cy), seed);

        float hue = hueOf(top, cx, cy);
        float chroma = around(top, cSum) / Math.max(1e-6f, around(top, mass));
        // quiet covers stay quiet, but never so quiet that the accent word stops being an accent
        chroma = Math.max(0.075f, Math.min(0.185f, chroma * 1.15f));

        int second = best(score, hue, 24f, 85f);
        float support;
        if (second >= 0 && score[second] > 0.05f * score[top]) support = hueOf(second, cx, cy);
        else support = hue + (warmSide(hue) ? -34f : 34f);

        int third = best(score, hue, 85f, 181f);
        int accent;
        if (third >= 0 && score[third] > 0.04f * score[top]) {
            float c3 = around(third, cSum) / Math.max(1e-6f, around(third, mass));
            accent = accent(hueOf(third, cx, cy), Math.max(0.09f, c3), 0.76f);
        } else {
            // one-hue covers: a pale light of the same family instead of an invented opposite
            accent = Oklab.fromLch(0.88f, 0.55f * chroma, hue < 130f || hue > 340f ? 82f : hue - 34f);
        }
        return new Palette(new int[]{accent(hue, chroma, 0.70f), accent(support, chroma * 0.92f, 0.75f), accent},
                Oklab.fromLch(0.17f, 0.2f * chroma, hue));
    }

    /** Black, white and grey covers: ink with the cover's own faint tint, and one light. */
    private static Palette neutral(float a, float b, float spot, int seed) {
        float c = (float) Math.hypot(a, b);
        float hue = c > 0.004f ? (float) Math.toDegrees(Math.atan2(b, a)) : 255f;
        float tint = Math.min(0.040f, 0.018f + 2f * c);
        float light = spot >= 0f ? spot : ((seed & 1) == 0 ? 74f : 44f);
        return new Palette(new int[]{Oklab.fromLch(0.80f, tint, hue), Oklab.fromLch(0.72f, tint, hue + 24f),
                Oklab.fromLch(0.80f, spot >= 0f ? 0.14f : 0.11f, light)}, Oklab.fromLch(0.16f, 0.35f * tint, hue));
    }

    /** Between orange-red and yellow the next hue over is redder; elsewhere it is the following one. */
    private static boolean warmSide(float hue) {
        return hue > 40f && hue < 130f;
    }

    /** The heaviest bin whose hue lies `from`..`to` degrees away from `hue` (any bin when hue < 0), or -1. */
    private static int best(float[] score, float hue, float from, float to) {
        int at = -1;
        for (int i = 0; i < BINS; i++) {
            if (score[i] <= 0f || (at >= 0 && score[i] <= score[at])) continue;
            if (hue >= 0f) {
                float d = hueGap(hue, (i + 0.5f) * 360f / BINS);
                if (d < from || d >= to) continue;
            }
            at = i;
        }
        return at;
    }

    private static float around(int bin, float[] v) {
        return v[bin] + 0.55f * (v[(bin + 1) % BINS] + v[(bin + BINS - 1) % BINS]);
    }

    private static float hueOf(int bin, float[] cx, float[] cy) {
        float h = (float) Math.toDegrees(Math.atan2(around(bin, cy), around(bin, cx)));
        return h < 0f ? h + 360f : h;
    }
}
