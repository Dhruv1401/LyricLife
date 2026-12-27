package com.dhruv.lyricmotion.core;

/**
 * The backgrounds. Each engine fills a small int[] field from three colours; the view stretches
 * it over the screen. Lines is the exception: the field is only its ground, and the strings on it
 * are curves the view draws as crisp paths (see {@link #string}).
 *
 * Three rules hold for all of them:
 *  - colours are re-mixed for the job first ({@link Oklab#shade}): deep enough for white type,
 *    with their pigment kept, and blended in OKLab, so two accents never average to mud;
 *  - every pixel is held under {@link #CEILING}, so white type reads on any cover;
 *  - the picture is a pure function of time and of the words that landed, never of a frame count.
 *
 * An instance keeps its colours and scratch tables, so painting a frame allocates nothing.
 */
public final class Backdrop {
    public static final int LIQUID = 0, MESH = 1, GLASS = 2, LINES = 3, LIGHT = 4, PLASMA = 5, INK = 6, SATIN = 7, ART = 8, FLAT = 9;
    public static final int AUTO = -1;
    public static final String[] NAMES = {"Liquid", "Mesh", "Glass", "Lines", "Light", "Plasma", "Ink", "Satin", "Art", "Flat"};

    /** The brightest a background pixel may be (relative luminance): white on it is 4.8 : 1. */
    public static final float CEILING = 0.168f;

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

    /** Mean luminance (0..1) of a filled buffer. */
    public static float luminance(int[] px) {
        if (px == null || px.length == 0) return 0f;
        float sum = 0f;
        int n = 0;
        for (int i = 0; i < px.length; i += 7) {
            sum += Palette.luminance(px[i]);
            n++;
        }
        return sum / n;
    }

    /** One still of a background, e.g. for a settings thumbnail; the stage keeps an instance instead. */
    public static void fill(int[] px, int gw, int gh, int style, int c0, int c1, int c2, int base, float t, float flow, float intensity) {
        if (px == null || gw < 2 || gh < 2) return;
        Backdrop b = new Backdrop();
        b.colours(c0, c1, c2, base, intensity <= 0f ? 1f : intensity);
        b.paint(px, gw, gh, style, t * (flow <= 0f ? 1f : flow), gh / (float) gw, 0f, null, 0);
        if (style == LINES) b.strings(px, gw, gh, t * (flow <= 0f ? 1f : flow));
    }

    // ------------------------------------------------------------------ colours

    /** Lab + chroma of the five tones every engine mixes. */
    private static final int INK_ = 0, MAIN = 4, SUPPORT = 8, ACCENT = 12, LIGHT_ = 16;
    private final float[] tone = new float[20];
    private final int[] ramp = new int[RAMP + 1];
    private static final int RAMP = 511;
    private int k0, k1, k2, kb;
    private float kInt = -1f;
    private int rampStyle = -1;
    private int flatA, flatB;

    /** The three colours of the song (or the user's own), the ink behind them and the Colour knob. */
    public void colours(int c0, int c1, int c2, int base, float intensity) {
        if (kInt == intensity && k0 == c0 && k1 == c1 && k2 == c2 && kb == base) return;
        k0 = c0;
        k1 = c1;
        k2 = c2;
        kb = base;
        kInt = intensity;
        rampStyle = -1;
        float sat = Math.min(1.25f, 0.25f + 0.75f * intensity);
        float reach = Math.min(1.12f, 0.62f + 0.38f * intensity);     // how far tones rise out of the ink
        set(INK_, Oklab.shade(c0, 0.185f, 0.55f * sat));
        set(MAIN, Oklab.shade(c0, 0.185f + 0.300f * reach, sat));
        set(SUPPORT, Oklab.shade(c1, 0.185f + 0.235f * reach, sat));
        set(ACCENT, Oklab.shade(c2, 0.185f + 0.330f * reach, 1.12f * sat));
        set(LIGHT_, Oklab.shade(c1, 0.185f + 0.440f * reach, 0.85f * sat));
        flatA = deepest(c0, sat);
        flatB = deepest(Oklab.mix(c0, c1, 0.28f), sat);
    }

    private void set(int at, int rgb) {
        Oklab.toLab(rgb, tone, at);
        tone[at + 3] = (float) Math.sqrt(tone[at + 1] * tone[at + 1] + tone[at + 2] * tone[at + 2]);
    }

    /** The most confident version of a colour that still carries white type and a bright accent word. */
    private static int deepest(int c, float sat) {
        float L = 0.62f, hue = Oklab.lch(c)[2];
        // a warm colour needs more light than a cold one before it stops being brown
        float most = hue > 24f && hue < 120f ? 0.150f : 0.112f;
        int out = Oklab.shade(c, L, 1.15f * sat);
        while (L > 0.2f && Oklab.luminance(out) > most) {
            L -= 0.01f;
            out = Oklab.shade(c, L, 1.15f * sat);
        }
        return out;
    }

    /** Flat: one colour, moving between two related tones (k = 0..1) as the song moves on. */
    public int flat(float k) {
        return k <= 0f ? flatA : (k >= 1f ? flatB : Oklab.mix(flatA, flatB, k));
    }

    /** A colour for a string or another crisp shape: brighter than the ground, still behind the type. */
    public int line(int i) {
        int c = i % 3 == 0 ? k0 : (i % 3 == 1 ? k1 : k2);
        return Oklab.shade(c, 0.66f, 1f);
    }

    // ------------------------------------------------------------------ painting

    /**
     * The field each engine needs for a screen of this aspect (height / width). These are all
     * smooth pictures, so 64 cells across carry them; ribbed glass needs its detail across the
     * ribs and almost none along them; a flat colour and the ground of Lines need next to nothing.
     */
    public static int[] size(int style, float aspect) {
        if (style == FLAT) return new int[]{2, 2};
        if (style == LINES) return new int[]{2, 48};
        if (style == GLASS) return new int[]{216, Math.max(12, Math.round(20f * aspect))};
        int gw = style == PLASMA || style == SATIN ? 96 : 64;      // table lookups: twice the cells for a tenth of the time
        return new int[]{gw, Math.max(8, Math.round(gw * aspect))};
    }

    // per-row and per-column terms, so the inner loops stay free of trigonometry
    private float[] col = new float[0], col2 = new float[0], row = new float[0], row2 = new float[0];

    /**
     * @param t      seconds of surface time (already scaled by the flow knob)
     * @param aspect height / width of the screen the field is stretched over
     * @param lift   0..1 a swell from the beat or a landing word
     * @param hits   words that landed: where, how long ago, how hard
     */
    public void paint(int[] px, int gw, int gh, int style, double t, float aspect, float lift, Liquid.Ripple[] hits, int hitCount) {
        if (col.length < gw) {
            col = new float[gw];
            col2 = new float[gw];
        }
        if (row.length < gh) {
            row = new float[gh];
            row2 = new float[gh];
        }
        switch (style) {
            case GLASS:
                glass(px, gw, gh, t, aspect, lift);
                break;
            case LINES:
                ground(px, gw, gh, lift);
                break;
            case LIGHT:
                light(px, gw, gh, t, aspect, lift);
                break;
            case PLASMA:
                plasma(px, gw, gh, t, aspect, lift);
                break;
            case INK:
                ink(px, gw, gh, t, aspect, hits, hitCount);
                break;
            case SATIN:
                satin(px, gw, gh, t, aspect, lift);
                break;
            case ART:
                if (artLab != null) art(px, gw, gh, t, aspect, lift);
                else mesh(px, gw, gh, t, aspect, lift);
                break;
            case FLAT:
                java.util.Arrays.fill(px, 0, gw * gh, flat(0.5f + 0.5f * (float) Math.sin(t * 0.05)));
                break;
            default:
                mesh(px, gw, gh, t, aspect, lift);
                break;
        }
    }

    // ---- mesh: five soft pools of colour; the sheet they lie on is gently folded

    private final float[] nx = new float[5], ny = new float[5], nw = new float[5];
    private static final int[] MESH_TONES = {MAIN, SUPPORT, INK_, ACCENT, INK_};

    private void meshNodes(double t, float lift) {
        for (int i = 0; i < 5; i++) {
            double ph = i * 1.26 * 2.0 + 0.7;
            nx[i] = 0.5f + 0.47f * (float) Math.sin(t * (0.110 + 0.013 * i) + ph);
            ny[i] = 0.5f + 0.47f * (float) Math.cos(t * (0.083 + 0.017 * i) + ph * 1.37);
        }
        nw[0] = 1.25f + 0.35f * lift;
        nw[1] = 1.10f;
        nw[2] = 0.95f;
        nw[3] = 0.42f + 0.25f * lift;       // the accent is a guest, not a third wall
        nw[4] = 0.80f;
    }

    private void mesh(int[] px, int gw, int gh, double t, float aspect, float lift) {
        meshNodes(t, lift);
        for (int x = 0; x < gw; x++) {
            float u = (x + 0.5f) / gw;
            col[x] = u;
            col2[x] = 0.075f * (float) Math.sin(u * 5.1 + t * 0.19);
        }
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh;
            float fold = 0.10f * (float) Math.sin(v * 5.6 - t * 0.16);
            for (int x = 0; x < gw; x++) {
                pools(col[x] + fold, v + col2[x]);
                px[y * gw + x] = Oklab.rgb(pL, pA, pB, CEILING);
            }
        }
    }

    private float pL, pA, pB;

    /** The blend of the five pools at one point of the sheet, left in pL, pA, pB. */
    private void pools(float u, float v) {
        float L = 0f, a = 0f, b = 0f, c = 0f, sum = 0f;
        for (int i = 0; i < 5; i++) {
            float dx = u - nx[i], dy = v - ny[i];
            float w = 1f / (0.035f + dx * dx + dy * dy);
            w *= w * nw[i];
            int k = MESH_TONES[i];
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
        pL = L * s;
        pA = a * k;
        pB = b * k;
    }

    // ---- glass: the same pools behind a sheet of ribbed glass

    private void glass(int[] px, int gw, int gh, double t, float aspect, float lift) {
        meshNodes(t * 1.15, lift);
        float ribs = Math.max(6f, Math.round(11f / Math.max(0.6f, aspect * 0.6f)));
        for (int x = 0; x < gw; x++) {
            float u = (x + 0.5f) / gw;
            float r = u * ribs;
            float f = r - (float) Math.floor(r) - 0.5f;               // -0.5..0.5 across one rib
            col[x] = u - f * 0.34f * (1f + 2.2f * f * f);             // each rib shows its slice back to front
            col2[x] = 0.040f * f - 0.055f * Math.max(0f, 1f - Math.abs(f + 0.47f) * 16f);  // lit side, dark seam
        }
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh;
            float fold = 0.10f * (float) Math.sin(v * 4.6 - t * 0.17);
            for (int x = 0; x < gw; x++) {
                pools(col[x] + fold, v);
                px[y * gw + x] = Oklab.rgb(pL + col2[x], pA, pB, CEILING);
            }
        }
    }

    // ---- lines: a quiet ground, and strings that bow and ring

    private void ground(int[] px, int gw, int gh, float lift) {
        float k0 = 0.16f + 0.08f * lift;
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh;
            float k = k0 + 0.40f * (1f - Math.abs(v - 0.5f) * 2f);
            float L = tone[INK_] * 0.92f + (tone[SUPPORT] - tone[INK_]) * k * 0.55f;
            float a = tone[INK_ + 1] + (tone[SUPPORT + 1] - tone[INK_ + 1]) * k;
            float b = tone[INK_ + 2] + (tone[SUPPORT + 2] - tone[INK_ + 2]) * k;
            java.util.Arrays.fill(px, y * gw, (y + 1) * gw, Oklab.rgb(L, a, b, CEILING));
        }
    }

    public static final int STRINGS = 13;

    /**
     * Shape of string i, sampled evenly from the left edge to the right: ys[k] is a height as a
     * fraction of the screen. Together the strings are one ribbon that twists slowly, so they fan
     * out and pass through each other. The bass opens the ribbon, the highs make it shiver, and a
     * word that lands plucks the strings nearest to it.
     */
    public static void string(float[] ys, int n, int i, double t, float bass, float high, Liquid.Ripple[] hits, int hitCount) {
        float s = i / (float) (STRINGS - 1) - 0.5f;
        double turn = 0.9 * Math.sin(t * 0.071) + 0.4, p1 = t * 0.19, p2 = -t * 0.13 + 1.7;
        float open = 0.92f + 0.30f * bass, rest = 0.5f + s * 0.9f;
        for (int k = 0; k < n; k++) {
            float u = k / (float) (n - 1);
            ys[k] = 0.5f + 0.11f * (float) Math.sin(u * 2.3 + p1) + 0.035f * (float) Math.sin(u * 5.3 + p2 + s * 2.0)
                    + s * open * (float) Math.cos(u * 2.5 - 1.2 + turn + s * 0.5)
                    + 0.0035f * high * (float) Math.sin(u * 61.0 + t * 19.0 + i);
        }
        for (int h = 0; h < hitCount; h++) {
            Liquid.Ripple r = hits[h];
            if (r.age < 0f || r.age > 2.6f) continue;
            // plucked: a tent at the word's x that rings down; nearer strings move more
            float near = (rest - r.y) * 3.2f;
            float amp = 0.050f * r.amp * (float) (Math.exp(-near * near) * Math.exp(-r.age * 2.1) * Math.cos(r.age * 21.0));
            if (Math.abs(amp) < 0.0004f) continue;
            float w = 0.10f + 0.34f * Math.min(1f, r.age * 2.2f);     // the kink spreads along the string
            for (int k = 0; k < n; k++) {
                float d = (k / (float) (n - 1) - r.x) / w;
                ys[k] += amp / (1f + d * d * 1.6f);
            }
        }
    }

    /** The strings drawn into the field itself, for thumbnails. */
    private void strings(int[] px, int gw, int gh, float t) {
        float[] ys = new float[gw];
        for (int i = 0; i < STRINGS; i++) {
            string(ys, gw, i, t, 0.2f, 0f, null, 0);
            int c = line(i);
            for (int x = 0; x < gw; x++) {
                float y = ys[x] * gh - 0.5f;
                int y0 = (int) Math.floor(y);
                for (int k = 0; k < 2; k++) {
                    int yy = y0 + k;
                    float cover = 0.8f * (k == 0 ? 1f - (y - y0) : y - y0);
                    if (yy >= 0 && yy < gh) px[yy * gw + x] = Oklab.mix(px[yy * gw + x], c, cover);
                }
            }
        }
    }

    // ---- light: one lamp outside the frame, its beams turning slowly through haze

    private void light(int[] px, int gw, int gh, double t, float aspect, float lift) {
        float sx = 0.5f + 0.42f * (float) Math.sin(t * 0.061), sy = -0.34f;
        float sway = 0.35f * (float) Math.sin(t * 0.083);
        for (int x = 0; x < gw; x++) col[x] = (x + 0.5f) / gw - sx;
        float glow = 0.92f + 0.30f * lift;
        for (int y = 0; y < gh; y++) {
            float dy = ((y + 0.5f) / gh - sy) * aspect;
            float dv = (y + 0.5f) / gh;
            float haze = 1.30f / (1f + 0.85f * dy * dy / Math.max(1f, aspect));
            for (int x = 0; x < gw; x++) {
                float slope = col[x] / dy;                             // direction from the lamp
                float s = slope * 3.0f + sway;
                float beam = 0.55f + 0.30f * sin(s * 2.1f + (float) (t * 0.11 % TAU)) + 0.24f * sin(s * 5.3f - (float) (t * 0.17 % TAU));
                float edge = 1f / (1f + slope * slope * 1.3f);
                float k = clamp01(beam * edge * haze * glow);
                float warm = clamp01(k * 1.5f - 0.55f);                // the core of a beam takes the support hue
                float floor = 0.30f * dv * dv;                         // light pooling low in the frame
                float wM = k * (1f - warm), wS = k * warm, wA = floor * (1f - k), wI = Math.max(0f, 1f - wM - wS - wA);
                blend4(px, y * gw + x, wI, wM, wS, wA);
            }
        }
    }

    private void blend4(int[] px, int at, float ink, float main, float light, float accent) {
        float L = ink * tone[INK_] + main * tone[MAIN] + light * tone[LIGHT_] + accent * tone[ACCENT];
        float a = ink * tone[INK_ + 1] + main * tone[MAIN + 1] + light * tone[LIGHT_ + 1] + accent * tone[ACCENT + 1];
        float b = ink * tone[INK_ + 2] + main * tone[MAIN + 2] + light * tone[LIGHT_ + 2] + accent * tone[ACCENT + 2];
        float c = ink * tone[INK_ + 3] + main * tone[MAIN + 3] + light * tone[LIGHT_ + 3] + accent * tone[ACCENT + 3];
        float k = Oklab.keep(a, b, c);
        px[at] = Oklab.rgb(L, a * k, b * k, CEILING);
    }

    // ---- plasma: slow charge with bright filaments where two waves cancel

    private void plasma(int[] px, int gw, int gh, double t, float aspect, float lift) {
        ramp(PLASMA);
        float pa = (float) (t * 0.31 % TAU), pb = (float) (t * 0.23 % TAU), pc = (float) (t * 0.17 % TAU);
        for (int x = 0; x < gw; x++) {
            float u = (x + 0.5f) / gw;
            col[x] = u;
            col2[x] = 0.9f * sin(u * 4.2f + pa);
        }
        float tight = 2.6f - 0.7f * lift;
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh * aspect;
            float bend = 0.9f * sin(v * 3.1f - pb);
            for (int x = 0; x < gw; x++) {
                float f = sin(col[x] * 3.6f + bend + pc) + sin(v * 2.7f + col2[x] - pa);
                float g = f * tight;
                float ridge = 1f / (1f + g * g);
                float body = 0.5f + 0.25f * f;
                px[y * gw + x] = ramp[(int) (RAMP * clamp01(0.40f * body + 0.66f * ridge * (0.45f + 0.55f * body)))];
            }
        }
    }

    // ---- satin: folds of cloth with a soft sheen

    private void satin(int[] px, int gw, int gh, double t, float aspect, float lift) {
        ramp(SATIN);
        float pa = (float) (t * 0.21 % TAU), pb = (float) (t * 0.13 % TAU), pc = (float) (t * 0.09 % TAU);
        for (int x = 0; x < gw; x++) {
            float u = (x + 0.5f) / gw;
            col[x] = u * 2.9f + 0.55f * sin(u * 3.3f + pb);
            col2[x] = u * 1.7f;
        }
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh * aspect;
            float a = v * 2.3f + 0.8f * sin(v * 1.9f - pb) + pa, b = v * 3.9f - pc;
            for (int x = 0; x < gw; x++) {
                float fold = sin(col[x] + a + 0.9f * sin(b - col2[x]));
                float f = 0.5f + 0.5f * fold;
                float sheen = f * f * f * f;
                px[y * gw + x] = ramp[(int) (RAMP * clamp01(0.66f * f * f * (3f - 2f * f) + (0.26f + 0.10f * lift) * sheen))];
            }
        }
    }

    /** ink to light through the song's colours, once per colour change; the engines above only index it. */
    private void ramp(int style) {
        if (rampStyle == style) return;
        rampStyle = style;
        // lightness only ever rises along a ramp and the hue turns once, or folds read as a contour map
        int[] stops = style == PLASMA ? new int[]{INK_, INK_, MAIN, LIGHT_, ACCENT} : new int[]{INK_, INK_, MAIN, LIGHT_};
        float[] at = style == PLASMA ? new float[]{0f, 0.08f, 0.60f, 0.90f, 1f} : new float[]{0f, 0.06f, 0.74f, 1f};
        int s = 0;
        for (int i = 0; i <= RAMP; i++) {
            float p = i / (float) RAMP;
            while (s < stops.length - 2 && p > at[s + 1]) s++;
            float k = clamp01((p - at[s]) / Math.max(1e-4f, at[s + 1] - at[s]));
            int x = stops[s], y = stops[s + 1];
            float a = lerp(tone[x + 1], tone[y + 1], k), b = lerp(tone[x + 2], tone[y + 2], k);
            float g = Oklab.keep(a, b, lerp(tone[x + 3], tone[y + 3], k));
            ramp[i] = Oklab.rgb(lerp(tone[x], tone[y], k), a * g, b * g, CEILING);
        }
    }

    // ---- ink: every word that lands lets a drop into the water

    private float[] wash = new float[0];
    /** How long a drop lives; it has fully dissolved by then. */
    public static final float INK_LIFE = 7f;

    private void ink(int[] px, int gw, int gh, double t, float aspect, Liquid.Ripple[] hits, int hitCount) {
        int n = gw * gh;
        if (wash.length < n * 3) wash = new float[n * 3];
        java.util.Arrays.fill(wash, 0, n * 3, 0f);
        // two drops of the water's own, so a break in the lyrics is not an empty screen
        for (int i = 0; i < 2; i++) {
            double cycle = t / 13.0 + i * 0.5;
            double k = Math.floor(cycle);
            float age = (float) (cycle - k);
            float x = 0.18f + 0.64f * hash(k * 2 + i), y = 0.14f + 0.72f * hash(k * 2 + i + 0.37);
            float life = (float) Math.sin(Math.PI * age);
            drop(gw, gh, t, aspect, x, y, 0.16f + 0.42f * age, 0.60f * life * life, i);
        }
        for (int h = 0; h < hitCount; h++) {
            Liquid.Ripple r = hits[h];
            if (r.age < 0f || r.age >= INK_LIFE) continue;
            float k = r.age / INK_LIFE;
            float rad = 0.035f + 0.40f * (float) Math.sqrt(k) * (0.75f + 0.5f * r.amp);
            float in = clamp01(r.age / 0.12f), out = (1f - k) * (1f - k) * (1f + 2f * k);   // smooth to exactly zero
            drop(gw, gh, t, aspect, r.x, r.y, rad, in * out * (0.65f + 0.5f * r.amp), h);
        }
        for (int i = 0; i < n; i++) {
            float m = wash[i * 3], s = wash[i * 3 + 1], c = wash[i * 3 + 2];
            float sum = m + s + c, over = sum > 0.92f ? 0.92f / sum : 1f;
            m *= over;
            s *= over;
            c *= over;
            blend4(px, i, 1f - m - s - c, m, s, c);
        }
    }

    /** One drop: three soft lobes that part as it spreads, so its outline is never a plain circle. */
    private void drop(int gw, int gh, double t, float aspect, float x, float y, float rad, float amount, int hue) {
        if (amount < 0.004f) return;
        float turn = hue * 2.4f + (float) (t * 0.05 % TAU);
        for (int j = 0; j < 3; j++) {
            float a = turn + j * 2.2f, off = rad * (0.30f + 0.14f * j);
            lobe(gw, gh, aspect, x + off * sin(a), y + off * sin(a + 1.571f) / aspect, rad * (1.05f - 0.17f * j), amount * (0.72f - 0.10f * j), hue % 3);
        }
    }

    private void lobe(int gw, int gh, float aspect, float x, float y, float rad, float amount, int ch) {
        int x0 = Math.max(0, (int) ((x - rad) * gw)), x1 = Math.min(gw - 1, (int) ((x + rad) * gw) + 1);
        int y0 = Math.max(0, (int) ((y - rad / aspect) * gh)), y1 = Math.min(gh - 1, (int) ((y + rad / aspect) * gh) + 1);
        float inv = 1f / (rad * rad);
        for (int yy = y0; yy <= y1; yy++) {
            float dy = ((yy + 0.5f) / gh - y) * aspect;
            for (int xx = x0; xx <= x1; xx++) {
                float dx = (xx + 0.5f) / gw - x;
                float edge = 1f - (dx * dx + dy * dy) * inv;
                if (edge > 0f) wash[(yy * gw + xx) * 3 + ch] += amount * edge * edge * (1.45f - 0.45f * edge);
            }
        }
    }

    // ---- art: the cover itself, out of focus, two sheets of it sliding over each other

    private static final int N = 32;
    private float[] artLab;

    /**
     * Gives the ART background a cover (any small ARGB copy of it), or takes it away with null.
     * The picture is blurred until only its light is left and re-graded once, here: its middle
     * grey moves to a depth white type can sit on, and faded areas keep their pigment.
     */
    public void art(int[] argb, int w, int h) {
        if (argb == null || w < 2 || h < 2) {
            artLab = null;
            return;
        }
        float[] a = new float[N * N * 4], b = new float[N * N * 4];
        float mean = 0f, tintA = 0f, tintB = 0f;
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int i = (y * N + x) * 4;
                Oklab.toLab(argb[Math.min(h - 1, y * h / N) * w + Math.min(w - 1, x * w / N)], a, i);
                a[i + 3] = (float) Math.hypot(a[i + 1], a[i + 2]);
                mean += a[i];
                tintA += a[i + 1];
                tintB += a[i + 2];
            }
        }
        mean /= N * N;
        // a cover with no colour of its own is lit with its faint average tint instead of dead grey
        float tint = (float) Math.hypot(tintA, tintB) / (N * N);
        float ta = tint > 0.004f ? tintA / (N * N) / tint : -0.26f, tb = tint > 0.004f ? tintB / (N * N) / tint : -0.97f;
        for (int pass = 0; pass < 3; pass++) {
            blur(a, b, 1, N);
            blur(b, a, N, 1);
        }
        float[] out = new float[N * N * 4];
        for (int i = 0; i < out.length; i += 4) {
            float k = Oklab.keep(a[i + 1], a[i + 2], a[i + 3]);
            float x = a[i + 1] * k, y = a[i + 2] * k;
            int graded = Oklab.shade(Oklab.rgb(a[i], x, y), Math.max(0.15f, Math.min(0.56f, 0.375f + (a[i] - mean) * 0.62f)), 1.05f);
            Oklab.toLab(graded, out, i);
            float c = (float) Math.hypot(out[i + 1], out[i + 2]);
            float dull = clamp01(1f - c / 0.04f) * 0.045f;
            out[i + 1] += ta * dull;
            out[i + 2] += tb * dull;
            out[i + 3] = (float) Math.hypot(out[i + 1], out[i + 2]);
        }
        artLab = out;
    }

    private static void blur(float[] from, float[] to, int step, int across) {
        final int R = 3;
        for (int line = 0; line < N; line++) {
            for (int k = 0; k < N; k++) {
                int at = (line * across + k * step) * 4;
                for (int c = 0; c < 4; c++) {
                    float sum = 0f;
                    for (int j = -R; j <= R; j++) sum += from[(line * across + Math.max(0, Math.min(N - 1, k + j)) * step) * 4 + c];
                    to[at + c] = sum / (2 * R + 1);
                }
            }
        }
    }

    private float sL, sA, sB, sC;

    private void art(int[] px, int gw, int gh, double t, float aspect, float lift) {
        float sat = Math.min(1.35f, 0.25f + 0.75f * kInt);
        float a1 = 0.30f * (float) Math.sin(t * 0.041), a2 = 1.9f - 0.45f * (float) Math.sin(t * 0.057 + 1.0);
        float z1 = 0.62f + 0.05f * (float) Math.sin(t * 0.07) - 0.03f * lift, z2 = 0.46f + 0.05f * (float) Math.cos(t * 0.05);
        float c1 = z1 * (float) Math.cos(a1), s1 = z1 * (float) Math.sin(a1), c2 = z2 * (float) Math.cos(a2), s2 = z2 * (float) Math.sin(a2);
        float ox1 = 0.5f + 0.10f * (float) Math.sin(t * 0.071), oy1 = 0.5f + 0.10f * (float) Math.cos(t * 0.053);
        float ox2 = 0.5f + 0.16f * (float) Math.cos(t * 0.047), oy2 = 0.5f + 0.16f * (float) Math.sin(t * 0.061);
        float fit = Math.max(1f, aspect), pa = (float) (t * 0.13 % TAU), pb = (float) (t * 0.10 % TAU);
        for (int x = 0; x < gw; x++) {
            float u = (x + 0.5f) / gw;
            col[x] = (u - 0.5f) * 1.7f;
            col2[x] = 0.09f * sin(u * 4.4f + pa);
        }
        for (int y = 0; y < gh; y++) {
            float v = (y + 0.5f) / gh;
            float yy = (v - 0.5f) * 1.7f * aspect / fit * 1.15f;
            float wx = 0.11f * sin(v * 5.2f - pb), veil = v * 3.4f + pb;
            for (int x = 0; x < gw; x++) {
                float p = col[x] + wx, q = yy + col2[x];
                sample(ox1 + p * c1 - q * s1, oy1 + p * s1 + q * c1);
                float L = sL, a = sA, b = sB, c = sC;
                sample(ox2 + p * c2 - q * s2, oy2 + p * s2 + q * c2);
                float m = 0.5f + 0.42f * sin(veil + col[x] * 1.9f);
                L += (sL - L) * m;
                a += (sA - a) * m;
                b += (sB - b) * m;
                c += (sC - c) * m;
                float k = Oklab.keep(a, b, c) * sat;
                px[y * gw + x] = Oklab.rgb(L + 0.02f * lift, a * k, b * k, CEILING);
            }
        }
    }

    /** Bilinear, mirrored at the edges so a drifting sheet never shows a border. */
    private void sample(float u, float v) {
        float x = mirror(u) * (N - 1), y = mirror(v) * (N - 1);
        int x0 = Math.min(N - 2, (int) x), y0 = Math.min(N - 2, (int) y);
        float fx = x - x0, fy = y - y0;
        int i = (y0 * N + x0) * 4, j = i + N * 4;
        float w00 = (1f - fx) * (1f - fy), w10 = fx * (1f - fy), w01 = (1f - fx) * fy, w11 = fx * fy;
        float[] s = artLab;
        sL = s[i] * w00 + s[i + 4] * w10 + s[j] * w01 + s[j + 4] * w11;
        sA = s[i + 1] * w00 + s[i + 5] * w10 + s[j + 1] * w01 + s[j + 5] * w11;
        sB = s[i + 2] * w00 + s[i + 6] * w10 + s[j + 2] * w01 + s[j + 6] * w11;
        sC = s[i + 3] * w00 + s[i + 7] * w10 + s[j + 3] * w01 + s[j + 7] * w11;
    }

    private static float mirror(float v) {
        float m = Math.abs(v) % 2f;
        return m > 1f ? 2f - m : m;
    }

    // ------------------------------------------------------------------ small maths

    static final double TAU = Math.PI * 2;
    private static final int SIN_N = 4096;
    private static final float[] SIN = new float[SIN_N];

    static {
        for (int i = 0; i < SIN_N; i++) SIN[i] = (float) Math.sin(i * TAU / SIN_N);
    }

    /** Table sine: a field needs thousands a frame, and none of them needs more than 12 bits. */
    static float sin(float x) {
        return SIN[(int) (x * (SIN_N / (float) TAU) + 1048576f) & (SIN_N - 1)];
    }

    private static float hash(double k) {
        double s = Math.sin(k * 127.1 + 11.7) * 43758.5453;
        return (float) (s - Math.floor(s));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
