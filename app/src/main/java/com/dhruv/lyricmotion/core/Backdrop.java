package com.dhruv.lyricmotion.core;

/**
 * Procedural backgrounds in the spirit of Plasmanica's engines — mesh, glass, lines, light,
 * plasma, ink and satin — plus the liquid surface that lives in StageView. Every engine fills a
 * small int[] buffer from three accent colours, so the same code runs on the phone and in the
 * JVM checks.
 */
public final class Backdrop {
    public static final int LIQUID = 0, MESH = 1, GLASS = 2, LINES = 3, LIGHT = 4, PLASMA = 5, INK = 6, SATIN = 7;
    public static final int AUTO = -1;
    public static final String[] NAMES = {"Liquid", "Mesh", "Glass", "Lines", "Light", "Plasma", "Ink", "Satin"};

    /** The gradient customizer: eight ready looks (three colours each). */
    public static final String[] PRESET_NAMES = {"Peach", "Opal", "Sorbet", "Lagoon", "Dusk", "Aurora", "Cosmos", "Ember"};
    public static final int[][] PRESETS = {
            {0xFFFFD9C2, 0xFFFFB38A, 0xFFFF8FA3},
            {0xFFB8E1FF, 0xFFD9C2FF, 0xFFA8FFE8},
            {0xFFFFC2D9, 0xFFFFE0A8, 0xFFC2F0FF},
            {0xFF0B5C6B, 0xFF12A5A0, 0xFF7FE0C8},
            {0xFF2B1B4A, 0xFF7B3FA0, 0xFFFF7E5F},
            {0xFF0E2A3A, 0xFF1FB59A, 0xFF8A7BFF},
            {0xFF0A0A1E, 0xFF3A2B8C, 0xFFFF6BD5},
            {0xFF2A0A0A, 0xFFB22A1E, 0xFFFFA53A},
    };

    private Backdrop() {
    }

    /** Auto picks a background that fits the song's vibe. */
    public static int autoFor(int vibeKind) {
        switch (vibeKind) {
            case Vibe.HYPE:
                return PLASMA;
            case Vibe.BOLD:
                return LINES;
            case Vibe.WARM:
                return MESH;
            case Vibe.CALM:
                return SATIN;
            default:
                return INK;
        }
    }

    /** Mean luminance (0..1) of a filled buffer — the view uses it to add a contrast veil. */
    public static float luminance(int[] px) {
        if (px == null || px.length == 0) return 0f;
        float sum = 0f;
        int n = 0;
        for (int i = 0; i < px.length; i += 7) {
            int c = px[i];
            sum += (0.2126f * ((c >> 16) & 255) + 0.7152f * ((c >> 8) & 255) + 0.0722f * (c & 255)) / 255f;
            n++;
        }
        return n == 0 ? 0f : sum / n;
    }

    /**
     * Fills the buffer. t is seconds, flow 0.5..2, intensity 0.5..1.5.
     */
    public static void fill(int[] px, int gw, int gh, int style, int c0, int c1, int c2, int base, float t, float flow, float intensity) {
        if (px == null || gw < 2 || gh < 2) return;
        if (flow <= 0f) flow = 1f;
        if (intensity <= 0f) intensity = 1f;
        switch (style) {
            case MESH:
                mesh(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            case GLASS:
                glass(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            case LINES:
                lines(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            case LIGHT:
                light(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            case PLASMA:
                plasma(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            case INK:
                ink(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
            default:
                satin(px, gw, gh, c0, c1, c2, base, t, flow, intensity);
                break;
        }
        for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (px[i] & 0x00FFFFFF);
    }

    // ------------------------------------------------------------------ engines

    private static void mesh(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        // soft colour on a grid of points: four nodes drifting, inverse-distance blend
        float[] nx = new float[4];
        float[] ny = new float[4];
        int[] nc = {c0, c1, c2, mix(c0, c2, 0.5f)};
        for (int i = 0; i < 4; i++) {
            float ph = i * 1.7f + 0.4f;
            nx[i] = 0.5f + 0.34f * (float) Math.sin(t * 0.11f * flow + ph);
            ny[i] = 0.5f + 0.34f * (float) Math.cos(t * 0.09f * flow + ph * 1.3f);
        }
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                float sr = 0f, sg = 0f, sb = 0f, sw = 0f;
                for (int i = 0; i < 4; i++) {
                    float dx = u - nx[i], dy = v - ny[i];
                    float w = 1f / (dx * dx + dy * dy + 0.015f);
                    w *= w;
                    sr += w * ((nc[i] >> 16) & 255);
                    sg += w * ((nc[i] >> 8) & 255);
                    sb += w * (nc[i] & 255);
                    sw += w;
                }
                int c = rgb(sr / sw, sg / sw, sb / sw);
                c = mix(c, base, 0.30f);
                px[y * gw + x] = mix(base, c, Math.min(1f, 0.55f + 0.5f * inten));
            }
        }
    }

    private static void glass(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        int[] cs = {c0, c1, c2, mix(c0, c1, 0.5f), mix(c1, c2, 0.5f)};
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                int c = mix(base, mix(c0, c2, u * 0.5f + v * 0.5f), 0.22f);
                for (int i = 0; i < 5; i++) {
                    float ph = i * 1.9f;
                    float bx = 0.5f + 0.36f * (float) Math.sin(t * 0.10f * flow + ph);
                    float by = 0.5f + 0.36f * (float) Math.cos(t * 0.08f * flow + ph * 1.4f);
                    float r = 0.26f + 0.10f * (float) Math.sin(t * 0.07f * flow + ph * 0.7f);
                    float d = (float) Math.hypot(u - bx, v - by) / r;
                    float body = sstep(1.08f, 0.55f, d) * 0.42f * inten;
                    c = mix(c, cs[i], Math.min(1f, body));
                    float rim = (float) Math.exp(-((d - 0.96f) * (d - 0.96f)) / 0.004f);
                    c = mix(c, 0xFFFFFFFF, Math.min(0.4f, rim * 0.10f * inten));
                }
                px[y * gw + x] = c;
            }
        }
    }

    private static void lines(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        int[] cs = {c0, c1, c2};
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                px[y * gw + x] = mix(base, mix(c0, c2, v * 0.6f), 0.16f);
                if (u < 0f) continue;
            }
        }
        int count = 9;
        for (int i = 0; i < count; i++) {
            int col = cs[i % 3];
            float band = 0.10f + 0.80f * (i + 0.5f) / count;
            float amp = 0.06f + 0.05f * (i % 3);
            float fq = 2.6f + (i % 4) * 0.9f;
            float sp = (0.35f + 0.18f * (i % 3)) * flow * ((i % 2 == 0) ? 1f : -1f);
            float thick = 1.3f + 0.5f * (i % 3);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                float vc = band + amp * (float) Math.sin(u * fq * 3.1f + t * sp + i * 1.3f)
                        + 0.035f * (float) Math.sin(u * fq * 6.3f - t * sp * 0.6f + i * 2.1f);
                int y0 = Math.max(0, (int) ((vc - 0.16f) * (gh - 1)));
                int y1 = Math.min(gh - 1, (int) ((vc + 0.16f) * (gh - 1)) + 1);
                for (int y = y0; y <= y1; y++) {
                    float v = y / (float) (gh - 1);
                    float d = (v - vc) * gh / Math.max(1f, thick * 2.2f);
                    float w = (float) Math.exp(-d * d) * 0.55f * Math.min(1f, inten);
                    if (w > 0.01f) {
                        int idx = y * gw + x;
                        px[idx] = mix(px[idx], col, w);
                    }
                }
            }
        }
    }

    private static void light(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        int[] cs = {c0, c1, c2};
        float[] gx = new float[3];
        float[] gy = new float[3];
        for (int i = 0; i < 3; i++) {
            gx[i] = 0.5f + 0.30f * (float) Math.sin(t * 0.12f * flow + i * 2.1f);
            gy[i] = 0.5f + 0.30f * (float) Math.cos(t * 0.10f * flow + i * 1.7f);
        }
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                int c = mix(base, c0, 0.10f);
                for (int i = 0; i < 3; i++) {
                    float dx = u - gx[i], dy = v - gy[i];
                    float g = (float) Math.exp(-(dx * dx + dy * dy) * 7.5f) * 0.85f * inten;
                    c = mix(c, cs[i], Math.min(1f, g));
                }
                float ang = (float) Math.atan2(v - 0.5f, u - 0.5f);
                float dist = (float) Math.hypot(u - 0.5f, v - 0.5f);
                float sweep = (float) Math.pow(Math.max(0f, (float) Math.cos(ang - t * 0.25f * flow)), 10f);
                float ray = sweep * (float) Math.exp(-dist * 2.2f) * 0.30f * inten;
                c = mix(c, 0xFFFFFFFF, Math.min(0.4f, ray));
                px[y * gw + x] = c;
            }
        }
    }

    private static void plasma(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                float s = (float) (Math.sin(u * 3.2f + t * 0.70f * flow)
                        + Math.sin(v * 4.1f - t * 0.90f * flow)
                        + Math.sin((u + v) * 2.6f + t * 0.40f * flow)
                        + Math.sin(Math.hypot(u - 0.5f, v - 0.5f) * 9.0f - t * 1.20f * flow));
                float p = clamp01((s + 4f) / 8f);
                int c = p < 0.5f ? mix(c0, c1, p * 2f) : mix(c1, c2, (p - 0.5f) * 2f);
                c = mix(c, base, 0.38f);
                px[y * gw + x] = mix(base, c, Math.min(1f, 0.6f + 0.5f * inten));
            }
        }
    }

    private static void ink(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        int[] cs = {c0, c1, c2, mix(c0, c1, 0.5f)};
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                int c = mix(base, c2, 0.08f);
                for (int i = 0; i < 4; i++) {
                    float ph = i * 2.3f;
                    float bx = 0.5f + 0.33f * (float) Math.sin(ph + i * 0.9f);
                    float by = 0.5f + 0.33f * (float) Math.cos(ph * 1.3f + i);
                    float grow = frac(t * 0.045f * flow + i * 0.25f);
                    float r = 0.08f + 0.34f * grow;
                    float ang = (float) Math.atan2(v - by, u - bx);
                    float d = (float) Math.hypot(u - bx, v - by) + 0.012f * (float) Math.sin(ang * 3f + t * 0.6f + i);
                    float edge = sstep(r + 0.045f, r - 0.045f, d);
                    float fade = 1f - grow * 0.55f;
                    c = mix(c, cs[i], Math.min(1f, edge * 0.75f * fade * inten));
                }
                px[y * gw + x] = c;
            }
        }
    }

    private static void satin(int[] px, int gw, int gh, int c0, int c1, int c2, int base, float t, float flow, float inten) {
        float ca = 0.72f, sa = 0.69f;
        for (int y = 0; y < gh; y++) {
            float v = y / (float) (gh - 1);
            for (int x = 0; x < gw; x++) {
                float u = x / (float) (gw - 1);
                float band = (float) Math.sin((u * ca + v * sa) * 5.2f + t * 0.28f * flow);
                float p = clamp01(0.5f + 0.5f * band);
                p = p * p * (3f - 2f * p);
                int c = p < 0.5f ? mix(c0, c1, p * 2f) : mix(c1, c2, (p - 0.5f) * 2f);
                c = mix(c, base, 0.40f);
                float hl = (float) Math.exp(-((p - 0.82f) * (p - 0.82f)) / 0.012f) * 0.16f * inten;
                c = mix(c, 0xFFFFFFFF, Math.min(0.3f, hl));
                px[y * gw + x] = mix(base, c, Math.min(1f, 0.6f + 0.5f * inten));
            }
        }
    }

    // ------------------------------------------------------------------ colour helpers

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float sstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    private static int rgb(float r, float g, float b) {
        int ri = Math.max(0, Math.min(255, Math.round(r)));
        int gi = Math.max(0, Math.min(255, Math.round(g)));
        int bi = Math.max(0, Math.min(255, Math.round(b)));
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }

    public static int mix(int a, int b, float t) {
        t = clamp01(t);
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
