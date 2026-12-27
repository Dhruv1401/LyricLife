package com.dhruv.lyricmotion.core;

/**
 * The "liquid" surface: colour pools from the song's palette drifting on slow Lissajous paths,
 * with ripples that refract them. A ripple (a touch, a word landing) moves the point each pixel
 * looks at, so the colour bends around it like light through water.
 *
 * The pools are blended in OKLab and held under the same ceiling as every other background, so
 * the surface stays saturated between two hues and white type stays readable on it. An instance
 * keeps its scratch tables: painting a frame allocates nothing.
 */
public final class Liquid {

    /** A disturbance of the surface. x, y are 0..1 of the screen; age in seconds; amp is its strength. */
    public static final class Ripple {
        public float x, y, age, amp;

        public Ripple(float x, float y, float age, float amp) {
            this.x = x;
            this.y = y;
            this.age = age;
            this.amp = amp;
        }
    }

    /** Seconds until a ripple is invisible. */
    public static final float RIPPLE_LIFE = 2.2f;

    private static final int POOLS = 5;
    /** Displacement by distance, one row per ripple: the ring is worked out once, then looked up. */
    private static final int REACH = 96;
    private static final float REACH_AT = 0.72f;    // beyond this distance a ring has died away

    private final float[] tone = new float[POOLS * 4];
    private final float[] nodeX = new float[POOLS], nodeY = new float[POOLS], weight = new float[POOLS];
    private float[] ring = new float[0];
    private float[] ringX = new float[0], ringY = new float[0];
    private float[] swayX = new float[0];
    private int k0, k1, k2, kb;
    private float kDepth = -1f, kSat = -1f;

    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy) {
        fill(px, gw, gh, pal, t, energy, 1f, null, 0);
    }

    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy, float depth) {
        fill(px, gw, gh, pal, t, energy, depth, null, 0);
    }

    /** One still, e.g. for a preview; the stage keeps an instance instead. */
    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy, float depth,
                            Ripple[] ripples, int rippleCount) {
        Liquid l = new Liquid();
        l.colours(pal.accents[0], pal.accents[1], pal.accents[2], pal.base, depth, 1f);
        l.paint(px, gw, gh, t, energy, ripples, rippleCount);
    }

    /**
     * @param depth     0.4..1.3 how far the colours rise out of the ink (the mood sets it)
     * @param intensity the Colour knob
     */
    public void colours(int c0, int c1, int c2, int base, float depth, float intensity) {
        if (kDepth == depth && kSat == intensity && k0 == c0 && k1 == c1 && k2 == c2 && kb == base) return;
        k0 = c0;
        k1 = c1;
        k2 = c2;
        kb = base;
        kDepth = depth;
        kSat = intensity;
        float d = Math.max(0.4f, Math.min(1.3f, depth)) * Math.min(1.12f, 0.62f + 0.38f * intensity);
        float sat = Math.min(1.25f, 0.25f + 0.75f * intensity);
        set(0, Oklab.shade(c0, 0.19f, 0.6f * sat));
        set(1, Oklab.shade(c0, 0.19f + 0.31f * d, sat));
        set(2, Oklab.shade(c1, 0.19f + 0.25f * d, sat));
        set(3, Oklab.shade(c2, 0.19f + 0.36f * d, 1.12f * sat));
        set(4, Oklab.shade(c1, 0.17f + 0.08f * d, 0.8f * sat));
    }

    private void set(int i, int rgb) {
        int at = i * 4;
        Oklab.toLab(rgb, tone, at);
        tone[at + 3] = (float) Math.sqrt(tone[at + 1] * tone[at + 1] + tone[at + 2] * tone[at + 2]);
    }

    /**
     * The field is painted at the screen's aspect (gh = gw * h / w), so its cells are square and
     * a ring in cell space is round on screen.
     *
     * @param t      seconds of surface time
     * @param energy 0..1 a swell from the beat or a landing word
     */
    public void paint(int[] px, int gw, int gh, double t, float energy, Ripple[] ripples, int rippleCount) {
        final float e = energy < 0f ? 0f : (energy > 1f ? 1f : energy);
        for (int i = 0; i < POOLS; i++) {
            double ph = i * 1.7;
            // the paths are wide on purpose: colour reaches every edge, never a picture in a frame
            nodeX[i] = 0.5f + 0.48f * (float) Math.sin(t * 0.11 + ph + 0.6 * Math.sin(t * 0.047 + i * 0.9));
            nodeY[i] = 0.5f + 0.46f * (float) Math.cos(t * 0.087 + i * 2.3 + 0.5 * Math.sin(t * 0.053 + i));
        }
        weight[0] = 0.85f;
        weight[1] = 1.20f + 0.35f * e;
        weight[2] = 1.05f;
        weight[3] = 0.38f + 0.22f * e;
        weight[4] = 0.70f;

        int rn = ripples == null ? 0 : Math.min(rippleCount, ripples.length);
        int live = 0;
        if (ring.length < rn * REACH) {
            ring = new float[rn * REACH];
            ringX = new float[rn];
            ringY = new float[rn];
        }
        for (int r = 0; r < rn; r++) {
            Ripple rp = ripples[r];
            if (rp.age < 0f || rp.age > RIPPLE_LIFE) continue;
            float tail = 1f - rp.age / RIPPLE_LIFE;                  // reaches zero, so a ripple never pops out
            float fade = (float) Math.exp(-rp.age * 1.6f) * tail * rp.amp;
            if (fade < 0.004f) continue;
            for (int k = 0; k < REACH; k++) {
                float dist = k * REACH_AT / (REACH - 1);
                float end = 1f - dist / REACH_AT;
                ring[live * REACH + k] = (float) (Math.sin(dist * 42f - rp.age * 13f) * Math.exp(-dist * 5.5f)) * end * fade;
            }
            ringX[live] = rp.x;
            ringY[live] = rp.y;
            live++;
        }
        if (swayX.length < gw) swayX = new float[gw];
        for (int x = 0; x < gw; x++) swayX[x] = 0.06f * (float) Math.sin((x + 0.5f) / gw * 4.7 + t * 0.17);

        final float invGw = 1f / gw, invGh = 1f / gh, aspect = gh / (float) gw;
        for (int y = 0; y < gh; y++) {
            float fy = (y + 0.5f) * invGh;
            float fold = 0.08f * (float) Math.sin(fy * 5.2 - t * 0.14);
            int row = y * gw;
            for (int x = 0; x < gw; x++) {
                float fx = (x + 0.5f) * invGw;
                float sx = fx + fold, sy = fy + swayX[x];
                float glint = 0f;
                for (int r = 0; r < live; r++) {
                    float dx = fx - ringX[r], dy = (fy - ringY[r]) * aspect;
                    float d2 = dx * dx + dy * dy;
                    if (d2 >= REACH_AT * REACH_AT) continue;
                    float dist = (float) Math.sqrt(d2) + 1e-4f;
                    float w = ring[r * REACH + (int) (dist * ((REACH - 1) / REACH_AT))];
                    sx += dx / dist * w * 0.11f;
                    sy += dy / dist * w * 0.11f;
                    glint += w;
                }
                float L = 0f, a = 0f, b = 0f, c = 0f, sum = 0f;
                for (int i = 0; i < POOLS; i++) {
                    float dx = sx - nodeX[i], dy = sy - nodeY[i];
                    float w = 1f / (0.032f + dx * dx + dy * dy);
                    w *= w * weight[i];
                    int k = i * 4;
                    L += w * tone[k];
                    a += w * tone[k + 1];
                    b += w * tone[k + 2];
                    c += w * tone[k + 3];
                    sum += w;
                }
                float s = 1f / sum;
                a *= s;
                b *= s;
                float k = Oklab.keep(a, b, c * s);
                px[row + x] = Oklab.rgb(L * s * (1f + 0.04f * e) + glint * 0.05f, a * k, b * k, Backdrop.CEILING);
            }
        }
    }
}
