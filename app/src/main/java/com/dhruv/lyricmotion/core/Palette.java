package com.dhruv.lyricmotion.core;

/** Colors taken from the album art: three vivid accents plus a dark base tint. */
public final class Palette {
    public final int[] accents; // 3 opaque RGB colors
    public final int base;      // opaque RGB dark tint

    public Palette(int[] accents, int base) {
        this.accents = accents;
        this.base = base;
    }

    private static final int[] APPLE = {
            0xFFFF375F, 0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF64D2FF, 0xFF0A84FF, 0xFF5E5CE6, 0xFFBF5AF2
    };

    public static Palette fallback(int seed) {
        int n = APPLE.length;
        int s = seed & 0x7FFFFFFF;
        return new Palette(new int[]{APPLE[s % n], APPLE[(s + 3) % n], APPLE[(s + 5) % n]}, 0x0B0B12);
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

    /** A vivid, luminous version of a color: same hue, rich saturation, bright enough to read on dark. */
    public static int vivid(int rgb, float lightness, float saturation) {
        float[] hsl = toHsl(rgb);
        return fromHsl(hsl[0], saturation, lightness);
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
        t = clamp01(t);
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static float hueDistance(float a, float b) {
        float d = Math.abs(a - b);
        return Math.min(d, 1f - d);
    }

    /**
     * Extract a palette from ARGB pixels (e.g. a 40x40 downscale of the album art).
     * Ported from LyricalStudio's palette extractor.
     */
    public static Palette fromPixels(int[] argb, int w, int h, int seed) {
        if (argb == null || argb.length == 0) return fallback(seed);
        float[] score = new float[24], hAcc = new float[24], sAcc = new float[24], lAcc = new float[24];
        int[] n = new int[24];
        float darkH = 0, darkS = 0;
        int darkN = 0;
        int count = Math.min(argb.length, w * h);
        for (int i = 0; i < count; i++) {
            int p = argb[i];
            if (((p >>> 24) & 255) < 128) continue;
            float[] hsl = toHsl(p & 0xFFFFFF);
            float hh = hsl[0], s = hsl[1], l = hsl[2];
            if (l < 0.35f) {
                darkH += hh;
                darkS += s;
                darkN++;
            }
            if (s < 0.2f || l < 0.12f || l > 0.92f) continue;
            int bin = ((int) (hh * 24f)) % 24;
            if (bin < 0) bin += 24;
            float sc = s * (1f - Math.abs(l - 0.55f));
            score[bin] += sc;
            hAcc[bin] += hh * sc;
            sAcc[bin] += s * sc;
            lAcc[bin] += l * sc;
            n[bin]++;
        }
        // rank bins by score
        Integer[] order = new Integer[24];
        for (int i = 0; i < 24; i++) order[i] = i;
        final float[] fScore = score;
        java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Float.compare(fScore[b], fScore[a]);
            }
        });
        float[][] chosen = new float[3][];
        int chosenN = 0;
        for (Integer bi : order) {
            if (n[bi] <= 3 || score[bi] <= 0f) continue;
            float hh = hAcc[bi] / score[bi];
            boolean distinct = true;
            for (int k = 0; k < chosenN; k++) if (hueDistance(chosen[k][0], hh) <= 0.07f) distinct = false;
            if (!distinct) continue;
            chosen[chosenN++] = new float[]{hh, sAcc[bi] / score[bi], lAcc[bi] / score[bi]};
            if (chosenN == 3) break;
        }
        if (chosenN == 0) return fallback(seed);
        Palette fb = fallback(seed);
        int[] accents = new int[3];
        for (int i = 0; i < 3; i++) {
            if (i < chosenN) {
                float[] c = chosen[i];
                float s = Math.min(1f, Math.max(0.65f, c[1] * 1.25f));
                float l = Math.min(0.68f, Math.max(0.55f, c[2]));
                accents[i] = fromHsl(c[0], s, l);
            } else accents[i] = fb.accents[i];
        }
        int base;
        if (darkN > 0) base = fromHsl(darkH / darkN, Math.min(0.5f, darkS / darkN), 0.07f);
        else base = fromHsl(chosen[0][0], 0.4f, 0.07f);
        return new Palette(accents, base);
    }
}
