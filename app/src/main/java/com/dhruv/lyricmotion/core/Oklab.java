package com.dhruv.lyricmotion.core;

/**
 * Colour maths in OKLab, where equal steps look equal. Averaging two hues in plain RGB passes
 * through grey-brown; averaging them here, and then giving back the chroma the average lost,
 * keeps a gradient between two saturated colours saturated all the way.
 *
 * Everything runs on floats and two lookup tables, so it is cheap enough for a whole field of
 * pixels every frame, and nothing here allocates except {@link #lch(int)}.
 */
public final class Oklab {

    /** sRGB byte to linear light. */
    private static final float[] LIN = new float[256];
    /** Linear light (0..1 in 4096 steps) to an sRGB byte. */
    private static final int[] BYTE = new int[4097];

    static {
        for (int i = 0; i < 256; i++) {
            double v = i / 255.0;
            LIN[i] = (float) (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        for (int i = 0; i <= 4096; i++) {
            double v = i / 4096.0;
            BYTE[i] = (int) Math.round(255.0 * (v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055));
        }
    }

    private Oklab() {
    }

    // ------------------------------------------------------------------ conversion

    /** Writes L, a, b of an RGB colour into out[at..at+2]. */
    public static void toLab(int rgb, float[] out, int at) {
        float r = LIN[(rgb >> 16) & 255], g = LIN[(rgb >> 8) & 255], b = LIN[rgb & 255];
        float l = (float) Math.cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b);
        float m = (float) Math.cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b);
        float s = (float) Math.cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b);
        out[at] = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s;
        out[at + 1] = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s;
        out[at + 2] = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s;
    }

    /** L, chroma and hue (degrees 0..360) of an RGB colour. */
    public static float[] lch(int rgb) {
        float[] v = new float[3];
        toLab(rgb, v, 0);
        float c = (float) Math.hypot(v[1], v[2]);
        float h = (float) Math.toDegrees(Math.atan2(v[2], v[1]));
        v[1] = c;
        v[2] = h < 0f ? h + 360f : h;
        return v;
    }

    /** Opaque RGB of an OKLab colour, clipped to the screen's range. */
    public static int rgb(float L, float a, float b) {
        return rgb(L, a, b, 2f);
    }

    /**
     * Opaque RGB of an OKLab colour whose relative luminance is held under `ceiling`. The top of
     * the range is compressed rather than cut, so highlights keep their shape; the hue is kept.
     * This is what keeps white type readable on any artwork, pixel by pixel, without a black veil.
     */
    public static int rgb(float L, float a, float b, float ceiling) {
        float l = L + 0.3963377774f * a + 0.2158037573f * b;
        float m = L - 0.1055613458f * a - 0.0638541728f * b;
        float s = L - 0.0894841775f * a - 1.2914855480f * b;
        l = l * l * l;
        m = m * m * m;
        s = s * s * s;
        float r = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s;
        float g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s;
        float bl = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s;
        r = r < 0f ? 0f : (r > 1f ? 1f : r);
        g = g < 0f ? 0f : (g > 1f ? 1f : g);
        bl = bl < 0f ? 0f : (bl > 1f ? 1f : bl);
        float y = 0.2126f * r + 0.7152f * g + 0.0722f * bl;
        float knee = ceiling * 0.62f;
        if (y > knee) {
            float room = ceiling - knee, over = y - knee;
            float k = (knee + room * over / (over + room)) / y;
            r *= k;
            g *= k;
            bl *= k;
        }
        return 0xFF000000 | (BYTE[(int) (r * 4096f)] << 16) | (BYTE[(int) (g * 4096f)] << 8) | BYTE[(int) (bl * 4096f)];
    }

    /** Opaque RGB of lightness, chroma and hue (degrees); the chroma gives way if the screen cannot show it. */
    public static int fromLch(float L, float c, float hue) {
        float k = Math.min(c, maxChroma(L, hue));
        double r = Math.toRadians(hue);
        return rgb(L, k * (float) Math.cos(r), k * (float) Math.sin(r));
    }

    /** The largest chroma an sRGB screen can show at this lightness and hue. */
    public static float maxChroma(float L, float hue) {
        double r = Math.toRadians(hue);
        float ca = (float) Math.cos(r), sa = (float) Math.sin(r);
        float lo = 0f, hi = 0.40f;
        for (int i = 0; i < 12; i++) {
            float c = (lo + hi) * 0.5f;
            if (shown(L, c * ca, c * sa)) lo = c;
            else hi = c;
        }
        return lo;
    }

    private static boolean shown(float L, float a, float b) {
        float l = L + 0.3963377774f * a + 0.2158037573f * b;
        float m = L - 0.1055613458f * a - 0.0638541728f * b;
        float s = L - 0.0894841775f * a - 1.2914855480f * b;
        l = l * l * l;
        m = m * m * m;
        s = s * s * s;
        float r = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s;
        float g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s;
        float bl = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s;
        final float e = 0.0005f;
        return r >= -e && r <= 1f + e && g >= -e && g <= 1f + e && bl >= -e && bl <= 1f + e;
    }

    // ------------------------------------------------------------------ design moves

    /**
     * The same colour as a painter would mix it at another lightness. Three things change with it:
     * a pastel gets its pigment back (its share of the possible chroma is kept, not the chroma);
     * warm hues turn toward red as they darken, because a dark yellow is olive and a dark orange
     * is brown; and a neutral stays neutral.
     *
     * @param strength 1 = the colour's own saturation, less = quieter, more = richer
     */
    public static int shade(int rgb, float L, float strength) {
        float[] c = lch(rgb);
        float share = c[1] / Math.max(0.075f, maxChroma(c[0], c[2]));
        float hue = shadeHue(c[2], L);
        float room = maxChroma(L, hue);
        return fromLch(L, Math.min(0.97f * room, Math.min(1f, share) * strength * Math.min(room, 0.215f)), hue);
    }

    /** Where a hue goes as it darkens: yellows and oranges slide toward red, the rest stays put. */
    static float shadeHue(float hue, float L) {
        float k = Math.max(0f, Math.min(1f, (0.86f - L) / 0.36f));
        if (hue <= 28f || hue >= 136f || k == 0f) return hue;
        // yellow (110) and orange (60) land on 48 and 38; the way back up to green is steep on purpose,
        // so no hue is left sitting on olive
        float to = hue <= 116f ? 28f + (hue - 28f) * 0.24f : 49.1f + (hue - 116f) * 4.345f;
        return hue + (to - hue) * k;
    }

    /** a to b in t = 0..1, without the grey dip in the middle. */
    public static int mix(int a, int b, float t) {
        if (t <= 0f) return 0xFF000000 | a;
        if (t >= 1f) return 0xFF000000 | b;
        float[] v = new float[6];
        toLab(a, v, 0);
        toLab(b, v, 3);
        float L = v[0] + (v[3] - v[0]) * t, x = v[1] + (v[4] - v[1]) * t, y = v[2] + (v[5] - v[2]) * t;
        float want = (float) Math.sqrt(v[1] * v[1] + v[2] * v[2]) * (1f - t) + (float) Math.sqrt(v[4] * v[4] + v[5] * v[5]) * t;
        float k = keep(x, y, want);
        return rgb(L, x * k, y * k);
    }

    /**
     * How much to stretch an averaged (a, b) so its chroma comes back to `want`, the average of
     * the chromas that went in. Near the neutral point the hue is meaningless, so the stretch
     * fades out there instead of inventing a colour.
     */
    static float keep(float a, float b, float want) {
        float c2 = a * a + b * b;
        float k2 = want * want / (c2 + 0.0006f + 0.10f * want * want);
        return k2 > 1f ? (float) Math.sqrt(k2) : 1f;
    }

    // ------------------------------------------------------------------ contrast (WCAG)

    /** Relative luminance 0..1. */
    public static float luminance(int rgb) {
        return 0.2126f * LIN[(rgb >> 16) & 255] + 0.7152f * LIN[(rgb >> 8) & 255] + 0.0722f * LIN[rgb & 255];
    }

    /** Contrast ratio between two colours, 1..21. */
    public static float contrast(int a, int b) {
        float x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
    }
}
