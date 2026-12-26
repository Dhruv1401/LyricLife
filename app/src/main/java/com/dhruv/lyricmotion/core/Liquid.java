package com.dhruv.lyricmotion.core;

/**
 * The "liquid" surface: an animated mesh gradient built from the song's palette, with ripples
 * that refract it. A few colour nodes wander on slow Lissajous paths; each pixel is an
 * inverse-distance blend of them. Ripples (a touch on the screen, a word landing) displace the
 * sampling point, so the colour bends around them like ink in water.
 *
 * One field is a few thousand pixels: cheap enough to rebuild every frame.
 */
public final class Liquid {

    /** A ripple on the surface. x, y are in field coordinates 0..1; age in seconds. */
    public static final class Ripple {
        public float x, y, age, amp;

        public Ripple(float x, float y, float age, float amp) {
            this.x = x;
            this.y = y;
            this.age = age;
            this.amp = amp;
        }
    }

    private Liquid() {
    }

    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy) {
        fill(px, gw, gh, pal, t, energy, 1f, null, 0);
    }

    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy, float depth) {
        fill(px, gw, gh, pal, t, energy, depth, null, 0);
    }

    /**
     * @param depth   0..1.3 how far the colours are pushed from the dark base
     * @param ripples up to `rippleCount` ripples, or null
     */
    public static void fill(int[] px, int gw, int gh, Palette pal, float t, float energy, float depth,
                            Ripple[] ripples, int rippleCount) {
        final int base = pal.base, a0 = pal.accents[0], a1 = pal.accents[1], a2 = pal.accents[2];
        final float e = clamp01(energy);
        final float d = Math.max(0.4f, Math.min(1.3f, depth));

        // five mesh nodes: the dark base and four colour pools
        final int[] cols = {base, a0, a1, a2, Palette.mix(a0, a2, 0.5f)};
        final float[] nodeX = new float[5], nodeY = new float[5];
        for (int i = 0; i < 5; i++) {
            float ph = i * 1.7f;
            // nodes roam wide, so the colour reaches every edge of the screen (no "picture in a frame" look)
            nodeX[i] = 0.5f + 0.46f * (float) Math.sin(t * 0.11f + ph + 0.6f * (float) Math.sin(t * 0.047f + i * 0.9f));
            nodeY[i] = 0.5f + 0.44f * (float) Math.cos(t * 0.087f + i * 2.3f + 0.5f * (float) Math.sin(t * 0.053f + i));
        }
        final float invGw = 1f / gw, invGh = 1f / gh;
        // the field is generated at the screen's aspect (gh = gw * h / w), so its cells are square
        // in pixels and plain cell distances are already round on screen
        final int rn = ripples == null ? 0 : Math.min(rippleCount, ripples.length);

        for (int y = 0; y < gh; y++) {
            float fy = (y + 0.5f) * invGh;
            int row = y * gw;
            for (int x = 0; x < gw; x++) {
                float fx = (x + 0.5f) * invGw;
                float sx = fx, sy = fy;
                float glow = 0f;
                // ripples refract the sample point and add a faint highlight
                for (int r = 0; r < rn; r++) {
                    Ripple rp = ripples[r];
                    if (rp.age < 0f || rp.age > 2.2f) continue;
                    float dx = fx - rp.x;
                    float dy = (fy - rp.y);
                    float dist = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f;
                    float fade = (float) Math.exp(-rp.age * 1.9f) * rp.amp;
                    float ring = (float) Math.sin(dist * 42f - rp.age * 13f) * (float) Math.exp(-dist * 6.5f) * fade;
                    sx += (dx / dist) * ring * 0.085f;
                    sy += (dy / dist) * ring * 0.085f;
                    glow += ring * 0.5f;
                }
                float cr = 0f, cg = 0f, cb = 0f, wsum = 0f;
                for (int i = 0; i < 5; i++) {
                    float dx = sx - nodeX[i];
                    float dy = (sy - nodeY[i]);
                    float w = 1f / (0.012f + (dx * dx + dy * dy) * 7.5f);
                    w *= i == 0 ? 1.15f : 1f;
                    int c = cols[i];
                    cr += ((c >> 16) & 255) * w;
                    cg += ((c >> 8) & 255) * w;
                    cb += (c & 255) * w;
                    wsum += w;
                }
                float inv = 1f / wsum;
                int r8 = clamp255(cr * inv);
                int g8 = clamp255(cg * inv);
                int b8 = clamp255(cb * inv);
                // deep ink: pull everything toward black, a little less as depth and energy rise
                float dark = 0.46f + 0.16f * d + 0.06f * e;
                float lift = 1f + glow * 0.22f + 0.05f * e;
                int col = (clamp255(r8 * dark * lift) << 16) | (clamp255(g8 * dark * lift) << 8) | clamp255(b8 * dark * lift);
                px[row + x] = 0xFF000000 | col;
            }
        }
    }

    private static int clamp255(float v) {
        return v < 0f ? 0 : (v > 255f ? 255 : (int) v);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
