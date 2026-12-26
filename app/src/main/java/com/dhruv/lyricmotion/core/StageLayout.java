package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Lays out one lyric line in the "typography AMV" language and computes every word's pose at a
 * given lyric time. Pure math: the Android Canvas renderer and the desktop preview both use it.
 *
 * Styles here: drift (two-word constellations joined by curves, dotted arcs, depth), angle
 * (rows at different tilts sliding in), solo (one word at a time). Graph lives in GraphRun.
 *
 * Words are not one size: the heaviest word of a line is the anchor and the rest step down.
 * Every word carries its own tilt, depth (z), and entry vector (slide + zoom + skew + spin).
 */
public final class StageLayout {

    public static final class Box {
        public String text;
        public int wordIndex;
        public int letterIndex = -1;     // -1 = whole word, >= 0 = one letter of a typed word
        public float start;              // when this box's entrance begins (lyric seconds)
        public float cx, cy;             // resting centre, stage px
        public float tw;                 // measured text width at `size`
        public float size;               // font size px
        public int color;                // resting ARGB
        public boolean highlight;
        public float rotDeg;             // resting tilt
        public float wordStart, wordEnd;
        public boolean emphasis;
        public float z;                  // depth 0..1: near words travel further (parallax)
        public float inDx, inDy;         // entry offset from rest, px
        public float inSx = 1f, inSy = 1f; // entry scale (zoom)
        public float inSkew, inRot;      // entry skew (deg) and spin (deg)
        public float omega = 11f;        // spring speed
        public boolean typed;            // letter boxes: they rise in, one after another
        public int fontRole;             // 0 = display face (big words), 1 = text face (small words), 2 = message face
        public float zScale = 1f;        // per-letter depth (Message style: first letter nearer the eye)
        public float zeta = 1f;          // entrance damping (< 1 = subtle overshoot)
        public float track;              // letter-spacing animation (em): + wide-to-tight, - tight-to-pop
        public float trackOffset;        // signed position of this letter in its word, for tracking
        public boolean hero;             // the line's anchor word
        public boolean masked;           // hero word: slides up out of a baseline mask
        public boolean outline;          // hollow (stroke only): Poster's alternating rows, or the hero
        public boolean backing;          // backing vocal: softer, secondary styling
        public float inRotX, inRotY, inZ; // Depth style entry: 3D swing and push along Z
        public float zRest;              // Depth style resting depth (px, + = toward the eye)
    }

    /** A curve that draws itself: a link between two words, or a dotted decorative arc. */
    public static final class Link {
        public Curve curve;
        public float start, dur;         // seconds
        public boolean dotted;
        public float dotGap, dotRadius;
        public float width;
        public float alpha;
        public int color;
        public int wordIndex;            // the word this link introduces (-1 for decoration)
    }

    public static final class Pose {
        public float dx, dy;
        public float sx = 1f, sy = 1f;
        public float rotDeg, skewDeg;
        public float alpha = 1f;
        public int color;                // 0 = use box colour
        public float rotX, rotY, z;      // Depth style: 3D rotation (degrees) and depth (px, + = toward the eye)
    }

    /** A chat bubble of the Message style: holds one word, typed inside it. */
    public static final class Bubble {
        public float cx, cy, w, h;       // resting centre and size, stage px
        public float rotDeg;
        public int color;                // fill (ARGB)
        public int wordIndex;
        public float start;
        public float inDx, inDy, inSx = 1f, inSy = 1f, inSkew, inRot, omega = 12f;
        public float zeta = 1f;
        public boolean tailRight;        // tail on the right: the blue, outgoing bubble
        public boolean tail;             // draw the Apple tail (only the last bubble of a same-side group)
        public float radius;             // corner radius in px (0 = derive from the height)
        public boolean wipe;             // Poster style: a highlight rectangle that wipes in from the left
    }

    public final String style;
    public final Box[] boxes;
    public final Link[] links;
    public final float w, h, lineStart, lineEnd;
    /** anchor font size after fitting: the line's biggest word */
    public final float anchorSize;
    public final int seed;
    public float soloMiniSize, soloMiniY;
    /** per-word text colours (for the solo karaoke row, where boxes are letters) */
    public int[] wordColors;
    /** chat bubbles, Message style only */
    public Bubble[] bubbles;
    /** Poster style: the hero word, huge and faint, behind the foreground */
    public Watermark watermark;
    /** Message style chrome metrics (px), so the view draws header, typing dots and receipts to match */
    public float msgUnit, msgFont, msgLineH, msgPadH, msgPadV, msgRadius;
    public boolean msgDark;
    /** Message thread: total height of the accumulated bubbles (for the scroll animation) */
    public float msgThreadH;
    /** Whip: the orientation (degrees, ±90) the page whips in from */
    public float whipDeg;

    /** A giant, faint echo of the hero word drifting behind a Poster line. */
    public static final class Watermark {
        public String text;
        public float size;
        public float alpha;
        public float phase;
    }

    private StageLayout(String style, Box[] boxes, Link[] links, float w, float h,
                        float lineStart, float lineEnd, float anchorSize, int seed) {
        this.style = style;
        this.boxes = boxes;
        this.links = links;
        this.w = w;
        this.h = h;
        this.lineStart = lineStart;
        this.lineEnd = lineEnd;
        this.anchorSize = anchorSize;
        this.seed = seed;
    }

    // ------------------------------------------------------------------ build

    public static StageLayout build(String style, LyricLine line, float w, float h, int seed,
                                    Palette pal, TextMeasurer m, Vibe vibe) {
        if (vibe == null) vibe = Vibe.V2;
        if (line == null || line.words == null || line.words.length == 0) {
            // a line with no words has nothing to lay out; an empty layout keeps every caller safe
            return new StageLayout(style == null ? Scene.DRIFT : style, new Box[0], new Link[0], w, h,
                    line == null ? 0f : line.start, line == null ? 0f : line.end, 0f, seed);
        }
        if (Scene.ANGLE.equals(style)) return buildAngle(line, w, h, seed, pal, m, vibe);
        if (Scene.SCATTER.equals(style)) return buildScatter(line, w, h, seed, pal, m, vibe);
        if (Scene.POSTER.equals(style)) return buildPoster(line, w, h, seed, pal, m, vibe);
        if (Scene.DEPTH.equals(style)) return buildDepth(line, w, h, seed, pal, m, vibe);
        if (Scene.IMPACT.equals(style)) return buildImpact(line, w, h, seed, pal, m, vibe);
        if (Scene.SLICE.equals(style)) return buildSlice(line, w, h, seed, pal, m, vibe);
        if (Scene.GLITCH.equals(style)) return buildGlitch(line, w, h, seed, pal, m, vibe);
        if (Scene.ECHO.equals(style)) return buildEcho(line, w, h, seed, pal, m, vibe);
        if (Scene.CINEMA.equals(style)) return buildCinema(line, w, h, seed, pal, m, vibe);
        if (Scene.WHIP.equals(style)) return buildWhip(line, w, h, seed, pal, m, vibe);
        if (Scene.MESSAGE.equals(style)) return buildMessage(line, w, h, seed, pal, m, vibe);
        if (Scene.SOLO.equals(style)) return buildSolo(line, w, h, seed, pal, m, vibe);
        return buildDrift(line, w, h, seed, pal, m, vibe);
    }

    /**
     * Word colours. The v3 rule is a design rule, not a lottery: the line's anchor word (its
     * heaviest word) carries the album's accent, everything else is white. The v2 look
     * (randomHighlights) picks a few random words instead, and is kept only for "Auto v2".
     */
    static int[] colorsFor(LyricLine line, int seed, Palette pal, Vibe vibe) {
        int[] out = new int[line.words.length];
        if (vibe != null && vibe.randomHighlights) {
            boolean[] hl = LyricParser.highlightSet(line, seed);
            int accent = Palette.vivid(pal.accents[(seed >>> 3) % 3], 0.74f, 0.92f);
            for (int i = 0; i < out.length; i++) {
                LyricWord w = line.words[i];
                out[i] = w.backing ? Palette.withAlpha(0xFFFFFF, 0.55f) : (hl[i] ? accent : 0xFFFFFFFF);
            }
            return out;
        }
        int[] rank = ranks(line);
        float lum = vibe == null ? 0.76f : vibe.accentLum;
        float sat = vibe == null ? 0.90f : vibe.accentSat;
        int accent = Palette.vivid(pal.accents[Math.floorMod(seed >>> 3, 3)], lum, sat);
        for (int i = 0; i < out.length; i++) {
            if (line.words[i].backing) out[i] = Palette.withAlpha(0xFFFFFF, 0.55f);
            else out[i] = rank[i] == 0 ? accent : 0xFFFFFFFF;
        }
        return out;
    }

    /** Display face for the two heaviest words of a line, text face for the rest. */
    static int role(int rank) {
        return rank <= 1 ? 0 : 1;
    }

    static float omegaFor(float base, float energy) {
        return base * (0.72f + 0.50f * energy);
    }

    /** Rank of each word by visual weight: 0 = the line's anchor word. */
    static int[] ranks(LyricLine line) {
        int n = line.words.length;
        Integer[] order = new Integer[n];
        final float[] imp = new float[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
            LyricWord w = line.words[i];
            imp[i] = LyricParser.visualLength(w.text) * (w.emphasis ? 1.3f : 1f) * (w.backing ? 0.4f : 1f);
        }
        Arrays.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Float.compare(imp[b], imp[a]);
            }
        });
        int[] rank = new int[n];
        for (int k = 0; k < n; k++) rank[order[k]] = k;
        return rank;
    }

    private static float emWidth(String text, TextMeasurer m, int fontRole) {
        return Math.max(0.5f, m.width(text, 100f, fontRole) / 100f);
    }

    /** Step the sizes down by rank: anchor -> about 40% of the anchor for the lightest word. */
    private static float[] sizesByRank(int n, int[] rank, float anchor, Vibe vibe) {
        float[] size = new float[n];
        for (int i = 0; i < n; i++) {
            float f = n <= 1 ? 0f : rank[i] / (float) (n - 1);
            // editorial contrast: one hero word, clearly bigger, against tighter supporting words
            size[i] = anchor * (rank[i] == 0 ? vibe.heroBoost : Math.max(0.32f, 1f - vibe.sizeDecay * f));
        }
        return size;
    }

    /**
     * Adds one word as letter boxes: every letter of every word arrives on its own, a few
     * hundredths of a second after the one before it, so words are typed rather than dropped.
     */
    private static void addWord(List<Box> out, LyricLine line, int i, float cx, float cy, float size, float tw,
                                float rotDeg, int color, boolean typed, float inDx, float inDy, float inSx, float inSy,
                                float inSkew, float inRot, float omega, float z, TextMeasurer m, int fontRole) {
        addWord(out, line, i, cx, cy, size, tw, rotDeg, color, typed, inDx, inDy, inSx, inSy, inSkew, inRot, omega, z, m,
                fontRole, false, false, 1f, 0f);
    }

    /**
     * @param hero    the line's anchor word: bigger, set as a mask reveal, maybe hollow
     * @param outline hero word drawn as an outline (stroke only)
     * @param zeta    entrance damping (below 1 the letters overshoot and settle back)
     * @param track   letter-spacing animation in em (see {@link Vibe#track})
     */
    private static void addWord(List<Box> out, LyricLine line, int i, float cx, float cy, float size, float tw,
                                float rotDeg, int color, boolean typed, float inDx, float inDy, float inSx, float inSy,
                                float inSkew, float inRot, float omega, float z, TextMeasurer m, int fontRole,
                                boolean hero, boolean outline, float zeta, float track) {
        LyricWord word = line.words[i];
        boolean hl = color != 0xFFFFFFFF && (color >>> 24) == 0xFF;
        String[] letters = LyricParser.splitLetters(word.text);
        float total = tw;
        float[] lw = new float[letters.length];
        float[] lc = new float[letters.length];
        StringBuilder prefix = new StringBuilder();
        for (int j = 0; j < letters.length; j++) {
            String before = prefix.toString();
            prefix.append(letters[j]);
            float a = before.isEmpty() ? 0f : m.width(before, size, fontRole);
            float b2 = m.width(prefix.toString(), size, fontRole);
            lw[j] = Math.max(1f, b2 - a);
            lc[j] = (a + b2) * 0.5f - total * 0.5f;   // centre of this letter inside the word
        }
        float rad = (float) Math.toRadians(rotDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        // a visible but quiet gap between letters (~30-50 ms each), kept inside the word's time
        float dur = Math.max(0.16f, word.end - word.start);
        float stagger = Math.min(0.05f, Math.max(0.028f, dur * 0.55f / Math.max(1, letters.length)));
        if (letters.length > 1) stagger = Math.min(stagger, dur * 0.72f / (letters.length - 1));
        for (int j = 0; j < letters.length; j++) {
            float lx = lc[j];
            Box b = new Box();
            b.text = letters[j];
            b.wordIndex = i;
            b.letterIndex = j;
            b.cx = cx + lx * cos;
            b.cy = cy + lx * sin;
            b.tw = lw[j];
            b.size = size;
            b.color = color;
            b.highlight = hl;
            b.rotDeg = rotDeg;
            b.start = word.start + j * stagger;
            b.wordStart = word.start;
            b.wordEnd = word.end;
            b.emphasis = word.emphasis;
            b.z = z;
            b.inDx = inDx * 0.32f;
            b.inDy = inDy * 0.32f;
            b.inSx = 1f + (inSx - 1f) * 0.5f;
            b.inSy = 1f + (inSy - 1f) * 0.5f;
            b.inSkew = inSkew * 0.45f;
            b.inRot = inRot * 0.45f;
            b.omega = omega * 1.25f;
            b.typed = true;
            b.fontRole = fontRole;
            b.zeta = zeta;
            b.hero = hero;
            b.outline = hero && outline;
            b.track = track;
            b.trackOffset = j - (letters.length - 1) * 0.5f;
            if (hero) {
                // masked baseline reveal: the word rises from behind an invisible line, no zoom, no spin
                b.masked = true;
                b.inDx = 0f;
                b.inDy = 0f;
                b.inSx = 1f;
                b.inSy = 1f;
                b.inSkew = 0f;
                b.inRot = 0f;
                b.start = word.start + j * Math.min(0.055f, stagger + 0.01f);
            }
            out.add(b);
        }
    }

    /** Point on the edge of a word's box in the direction of (tx, ty). */
    private static float[] edgePoint(float cx, float cy, float tw, float size, float rotDeg, float tx, float ty) {
        float dx = tx - cx, dy = ty - cy;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-3f) return new float[]{cx, cy};
        float rad = (float) Math.toRadians(-rotDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float lx = dx * cos - dy * sin;
        float ly = dx * sin + dy * cos;
        float hw = tw * 0.5f + size * 0.05f;
        float hh = size * 0.46f;
        float k = 1f;
        if (Math.abs(lx) > 1e-4f) k = Math.min(k, hw / Math.abs(lx));
        if (Math.abs(ly) > 1e-4f) k = Math.min(k, hh / Math.abs(ly));
        float ex = lx * k, ey = ly * k;
        float r2 = (float) Math.toRadians(rotDeg);
        float c2 = (float) Math.cos(r2), s2 = (float) Math.sin(r2);
        return new float[]{cx + ex * c2 - ey * s2, cy + ex * s2 + ey * c2};
    }

    /** A cubic from a to b that bows to a random side (seeded). */
    static Curve bentLink(float x1, float y1, float x2, float y2, float bend, Rng r) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-3f) len = 1e-3f;
        float nx = -dy / len, ny = dx / len;
        float side = r.next() < 0.5f ? -1f : 1f;
        float t1 = 0.20f + r.next() * 0.20f;
        float t2 = 0.60f + r.next() * 0.20f;
        float b1 = side * bend * len * (0.6f + r.next() * 0.5f);
        float b2 = side * bend * len * (0.6f + r.next() * 0.5f);
        return Curve.cubic(x1, y1, x1 + dx * t1 + nx * b1, y1 + dy * t1 + ny * b1,
                x1 + dx * t2 + nx * b2, y1 + dy * t2 + ny * b2, x2, y2);
    }

    private static void addDottedArc(List<Link> links, float cx, float cy, float U, float rnd, float rnd2, int color,
                                     float start, float dur) {
        Link lk = new Link();
        float rad = U * (0.16f + 0.18f * rnd2);
        float a0 = rnd * 360f;
        float sweep = (rnd2 < 0.5f ? -1f : 1f) * (55f + 105f * rnd);
        lk.curve = Curve.arc(cx, cy, rad, a0, sweep);
        lk.dotted = true;
        lk.dotGap = Math.max(6f, 0.019f * U);
        lk.dotRadius = Math.max(1.2f, 0.0036f * U);
        lk.color = color;
        lk.alpha = 0.62f;
        lk.start = start;
        lk.dur = dur;
        lk.wordIndex = -1;
        links.add(lk);
    }

    /** Fit a composition (centres + sizes + rotations) into the stage, keeping its shape. */
    private static float fitInto(float[] cx, float[] cy, float[] size, float[] tw, float[] rot,
                                 float w, float h, float availW, float availH, float targetY) {
        int n = cx.length;
        float l = 1e9f, t = 1e9f, rr = -1e9f, bb = -1e9f;
        for (int i = 0; i < n; i++) {
            float rad = (float) Math.toRadians(rot[i]);
            float c = Math.abs((float) Math.cos(rad)), s = Math.abs((float) Math.sin(rad));
            float hx = (tw[i] * c + size[i] * s) * 0.5f + 0.012f * Math.min(w, h);
            float hy = (tw[i] * s + size[i] * c) * 0.5f + 0.012f * Math.min(w, h);
            l = Math.min(l, cx[i] - hx);
            rr = Math.max(rr, cx[i] + hx);
            t = Math.min(t, cy[i] - hy);
            bb = Math.max(bb, cy[i] + hy);
        }
        float f = Math.min(1.18f, Math.min(availW / Math.max(1f, rr - l), availH / Math.max(1f, bb - t)));
        float midX = (l + rr) * 0.5f, midY = (t + bb) * 0.5f;
        for (int i = 0; i < n; i++) {
            cx[i] = w * 0.5f + (cx[i] - midX) * f;
            cy[i] = h * targetY + (cy[i] - midY) * f;
            size[i] *= f;
            tw[i] *= f;
        }
        return f;
    }


    /** Push word pairs apart until no two words overlap (deterministic relaxation). */
    private static void relaxDrift(float[] cx, float[] cy, float[] size, float[] tw, float[] rot, int n) {
        for (int pass = 0; pass < 60; pass++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    if (i / 2 == j / 2) continue; // the two words of a pair are placed adjacent already
                    float ra = (float) Math.toRadians(rot[i]);
                    float cos = (float) Math.cos(ra), sin = (float) Math.sin(ra);
                    float dx = cx[j] - cx[i], dy = cy[j] - cy[i];
                    float lx = dx * cos + dy * sin;
                    float ly = -dx * sin + dy * cos;
                    // j's half-extents measured in i's rotated frame (the two words can be tilted apart)
                    float dr = (float) Math.toRadians(rot[j] - rot[i]);
                    float cdr = Math.abs((float) Math.cos(dr)), sdr = Math.abs((float) Math.sin(dr));
                    float jx = (tw[j] * cdr + size[j] * sdr) * 0.5f;
                    float jy = (tw[j] * sdr + size[j] * cdr) * 0.46f;
                    float needX = tw[i] * 0.5f + jx + 0.03f * Math.max(tw[i], tw[j]) - Math.abs(lx);
                    float needY = size[i] * 0.46f + jy - Math.abs(ly);
                    if (needX > 0f && needY > 0f) {
                        float px, py;
                        if (needX < needY) {
                            float k = lx >= 0f ? needX : -needX;
                            px = k * cos;
                            py = k * sin;
                        } else {
                            float k = ly >= 0f ? needY : -needY;
                            px = -k * sin;
                            py = k * cos;
                        }
                        int j0 = (j / 2) * 2;
                        int j1 = Math.min(n - 1, j0 + 1);
                        cx[j0] += px;
                        cy[j0] += py;
                        cx[j1] += px;
                        cy[j1] += py;
                        moved = true;
                    }
                }
            }
            if (!moved) break;
        }
    }

    // ---- drift: pairs of tilted words joined by curves, dotted arcs, depth

    private static StageLayout buildDrift(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.132f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));

        Rng r = new Rng(seed);
        boolean heroOutline = r.next() < vibe.heroOutline;
        int pairs = (n + 1) / 2;
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        float gapU = 0.070f * U;
        for (int k = 0; k < pairs; k++) {
            int a = 2 * k, b = 2 * k + 1;
            float ang = (r.next() * 16f - 8f) + (k % 2 == 0 ? -3f : 3f);
            rot[a] = ang;
            float fx = (k % 2 == 0) ? 0.20f : 0.80f;
            float fy = pairs == 1 ? 0.50f : 0.17f + 0.66f * k / (float) (pairs - 1);
            cx[a] = w * fx + (r.next() - 0.5f) * 0.07f * w;
            cy[a] = h * fy + (r.next() - 0.5f) * 0.05f * h;
            if (b < n) {
                rot[b] = ang + (r.next() * 8f - 4f);
                float rad = (float) Math.toRadians(ang);
                float c = Math.abs((float) Math.cos(rad)), sn = Math.abs((float) Math.sin(rad));
                float hxA = (tw[a] * c + size[a] * sn) * 0.5f;
                float hxB = (tw[b] * c + size[b] * sn) * 0.5f;
                float dist = hxA + gapU + hxB;
                float dir = (k % 2 == 0) ? 1f : -1f;
                cx[b] = cx[a] + (float) Math.cos(rad) * dist * dir;
                cy[b] = cy[a] + (float) Math.sin(rad) * dist * dir;
            }
        }
        relaxDrift(cx, cy, size, tw, rot, n);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.95f * w, 0.68f * h, 0.49f);

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int linkCol = Palette.vivid(pal.accents[accentIdx], 0.72f, 0.90f);
        int arcCol = Palette.vivid(pal.accents[(accentIdx + 1) % 3], 0.78f, 0.85f);
        float lineW = Math.max(1.5f, 0.0021f * U);

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            float ux, uy;
            if (i == 0) {
                double a = Math.toRadians((r.next() * 44f - 22f) + (r.next() < 0.5f ? 180f : 0f));
                ux = (float) Math.cos(a);
                uy = (float) Math.sin(a);
            } else {
                float dx = cx[i] - cx[i - 1], dy = cy[i] - cy[i - 1];
                float len = (float) Math.hypot(dx, dy);
                if (len < 1f) len = 1f;
                ux = dx / len;
                uy = dy / len;
            }
            float travel = U * (0.07f + 0.16f * z) * f * (0.55f + 0.60f * e);
            boolean pairHead = (i % 2 == 0);
            boolean typed = !pairHead && rank[i] >= Math.max(2, n / 2) && LyricParser.splitLetters(word.text).length >= 4
                    && r.next() < 0.25f + 0.45f * e;
            float inSx, inSy, inSkew, inRot;
            if (pairHead) { // extrudes out from behind the curve that leads to it
                inSx = 0.10f;
                inSy = 1.04f;
                inSkew = (r.next() < 0.5f ? -1f : 1f) * (8f + 18f * e) * (0.6f + 0.4f * r.next());
                inRot = (r.next() - 0.5f) * (4f + 8f * e);
            } else {
                float zoomAmt = 0.08f + 0.24f * e;
                inSx = 1f + zoomAmt * (0.5f + r.next());
                inSy = 1f + zoomAmt * (0.5f + r.next());
                inSkew = (r.next() - 0.5f) * (10f + 22f * e);
                inRot = (r.next() - 0.5f) * (10f + 24f * e);
            }
            addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], rot[i], colors[i], typed,
                    -ux * travel, -uy * travel, inSx, inSy, inSkew, inRot, omegaFor(12.5f - 3.0f * z, e), z, m, line.backing ? 1 : role(rank[i]),
                    rank[i] == 0, heroOutline, vibe.zeta, vibe.track);
        }

        for (int i = 0; i < n; i++) {
            Link lk = new Link();
            if (i == 0) {
                double a = Math.toRadians((r.next() * 40f - 20f) + (r.next() < 0.5f ? 180f : 0f));
                float d = 0.15f * U * f;
                lk.curve = bentLink(cx[0] + (float) Math.cos(a) * d, cy[0] + (float) Math.sin(a) * d,
                        cx[0], cy[0], 0.16f + r.next() * 0.10f, r);
                lk.start = line.words[0].start - 0.28f;
                lk.dur = 0.32f;
                lk.alpha = 0.8f;
            } else {
                float[] pa = edgePoint(cx[i - 1], cy[i - 1], tw[i - 1], size[i - 1], rot[i - 1], cx[i], cy[i]);
                float[] pb = edgePoint(cx[i], cy[i], tw[i], size[i], rot[i], cx[i - 1], cy[i - 1]);
                boolean across = (i % 2 == 0);
                float bend = across ? 0.16f + r.next() * 0.14f : 0.09f + r.next() * 0.12f;
                lk.curve = bentLink(pa[0], pa[1], pb[0], pb[1], bend, r);
                lk.start = line.words[i].start - 0.14f;
                lk.dur = across ? 0.44f : 0.30f;
                lk.alpha = 0.9f;
            }
            lk.color = linkCol;
            lk.width = lineW;
            lk.wordIndex = i;
            links.add(lk);
        }
        int arcs = n >= 3 ? 2 : 1;
        for (int k = 0; k < arcs; k++) {
            int wi = Math.min(n - 1, (int) (r.next() * n));
            float acx = cx[wi] + (r.next() - 0.5f) * 0.36f * U * f;
            float acy = cy[wi] + (r.next() - 0.5f) * 0.32f * U * f;
            addDottedArc(links, acx, acy, U * f, r.next(), r.next(), arcCol,
                    line.start + 0.05f + 0.30f * k, 0.85f + 0.3f * r.next());
        }

        if (line.backing) for (Box b : boxes) b.backing = true;
        StageLayout lay = new StageLayout(Scene.DRIFT, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- scatter: a collage. Every word placed freely, mixed sizes and tilts, the odd vertical
    //      word, joined by curves, pushed apart until nothing collides.

    private static StageLayout buildScatter(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.130f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));

        Rng r = new Rng(seed + 23);
        boolean heroOutline = r.next() < vibe.heroOutline;
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        // first guess: a golden-angle spiral over the canvas, then push words apart
        for (int i = 0; i < n; i++) {
            double ang = i * 2.39996 + r.next() * 0.9;
            float rad = (0.10f + 0.46f * (float) Math.sqrt((i + 0.5f) / n)) * U;
            cx[i] = w * 0.5f + (float) Math.cos(ang) * rad * (w / U) * 0.55f;
            cy[i] = h * 0.5f + (float) Math.sin(ang) * rad * 0.72f;
            boolean vertical = line.words[i].text.length() <= 6 && rank[i] >= 2 && r.next() < 0.22f;
            rot[i] = vertical ? -90f + (r.next() * 6f - 3f) : (r.next() * 16f - 8f);
        }
        relaxAll(cx, cy, size, tw, rot, n);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.97f * w, 0.72f * h, 0.49f);

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int linkCol = Palette.vivid(pal.accents[accentIdx], 0.72f, 0.90f);
        int arcCol = Palette.vivid(pal.accents[(accentIdx + 1) % 3], 0.78f, 0.85f);
        float lineW = Math.max(1.5f, 0.0021f * U);

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            double a = Math.toRadians(r.next() * 360.0);
            float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
            float travel = U * (0.07f + 0.15f * z) * f * (0.55f + 0.60f * e);
            boolean typed = rank[i] >= Math.max(2, n / 2) && LyricParser.splitLetters(line.words[i].text).length >= 4
                    && r.next() < 0.25f + 0.45f * e;
            float zoom = 1f + (0.10f + 0.22f * e) * (0.4f + r.next());
            addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], rot[i], colors[i], typed,
                    -ux * travel, -uy * travel, zoom, zoom,
                    (r.next() - 0.5f) * (10f + 20f * e), (r.next() - 0.5f) * (14f + 26f * e),
                    omegaFor(12f - 2.5f * z, e), z, m, line.backing ? 1 : role(rank[i]), rank[i] == 0, heroOutline, vibe.zeta, vibe.track);
        }
        for (int i = 0; i < n; i++) {
            Link lk = new Link();
            if (i == 0) {
                double a = Math.toRadians(r.next() * 360.0);
                float d = 0.15f * U * f;
                lk.curve = bentLink(cx[0] + (float) Math.cos(a) * d, cy[0] + (float) Math.sin(a) * d,
                        cx[0], cy[0], 0.16f + r.next() * 0.10f, r);
                lk.start = line.words[0].start - 0.28f;
                lk.dur = 0.32f;
                lk.alpha = 0.8f;
            } else {
                float[] pa = edgePoint(cx[i - 1], cy[i - 1], tw[i - 1], size[i - 1], rot[i - 1], cx[i], cy[i]);
                float[] pb = edgePoint(cx[i], cy[i], tw[i], size[i], rot[i], cx[i - 1], cy[i - 1]);
                lk.curve = bentLink(pa[0], pa[1], pb[0], pb[1], 0.12f + r.next() * 0.16f, r);
                lk.start = line.words[i].start - 0.14f;
                lk.dur = 0.34f;
                lk.alpha = 0.9f;
            }
            lk.color = linkCol;
            lk.width = lineW;
            lk.wordIndex = i;
            links.add(lk);
        }
        int arcs = n >= 3 ? 2 : 1;
        for (int k = 0; k < arcs; k++) {
            int wi = Math.min(n - 1, (int) (r.next() * n));
            addDottedArc(links, cx[wi] + (r.next() - 0.5f) * 0.36f * U * f, cy[wi] + (r.next() - 0.5f) * 0.32f * U * f,
                    U * f, r.next(), r.next(), arcCol, line.start + 0.05f + 0.30f * k, 0.85f + 0.3f * r.next());
        }
        if (line.backing) for (Box b : boxes) b.backing = true;
        StageLayout lay = new StageLayout(Scene.SCATTER, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    /** Push every word away from every other (axis-aligned extents that include the tilt). */
    private static void relaxAll(float[] cx, float[] cy, float[] size, float[] tw, float[] rot, int n) {
        float[] hx = new float[n], hy = new float[n];
        for (int pass = 0; pass < 90; pass++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                float ra = (float) Math.toRadians(rot[i]);
                hx[i] = (tw[i] * Math.abs((float) Math.cos(ra)) + size[i] * Math.abs((float) Math.sin(ra))) * 0.5f;
                hy[i] = (tw[i] * Math.abs((float) Math.sin(ra)) + size[i] * Math.abs((float) Math.cos(ra))) * 0.5f;
            }
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    float dx = cx[j] - cx[i], dy = cy[j] - cy[i];
                    float needX = hx[i] + hx[j] + 0.11f * Math.max(hx[i], hx[j]) - Math.abs(dx);
                    float needY = hy[i] + hy[j] + 0.07f * Math.max(hy[i], hy[j]) - Math.abs(dy);
                    if (needX > 0f && needY > 0f) {
                        if (needX < needY) {
                            float k = dx >= 0f ? needX : -needX;
                            cx[i] -= k * 0.5f;
                            cx[j] += k * 0.5f;
                        } else {
                            float k = dy >= 0f ? needY : -needY;
                            cy[i] -= k * 0.5f;
                            cy[j] += k * 0.5f;
                        }
                        moved = true;
                    }
                }
            }
            if (!moved) break;
        }
    }

    // ---- angle: rows at different tilts, sliding in from opposite sides with a zoom

    private static StageLayout buildAngle(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.145f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));

        Rng r = new Rng(seed + 11);
        boolean heroOutline = r.next() < vibe.heroOutline;
        int rowsN = n <= 4 ? 2 : 3;
        List<List<Integer>> rows = new ArrayList<>();
        float total = 0f;
        for (int i = 0; i < n; i++) total += LyricParser.visualLength(line.words[i].text) + 0.3f;
        float target = total / rowsN;
        List<Integer> cur = new ArrayList<>();
        rows.add(cur);
        float width = 0f;
        for (int i = 0; i < n; i++) {
            float len = LyricParser.visualLength(line.words[i].text) + 0.3f;
            if (!cur.isEmpty() && width + len / 2f > target && rows.size() < rowsN) {
                cur = new ArrayList<>();
                rows.add(cur);
                width = 0f;
            }
            cur.add(i);
            width += len;
        }

        float gap = 0.045f * U;
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        float[] rowAngle = new float[rows.size()];
        float rowStep = 0.215f * h;
        float topY = h * 0.5f - rowStep * (rows.size() - 1) * 0.5f;
        for (int ri = 0; ri < rows.size(); ri++) {
            float a = (r.next() * 4.5f + 3f) * ((ri % 2 == 0) ? -1f : 1f);
            rowAngle[ri] = a;
            List<Integer> row = rows.get(ri);
            float rowW = 0f;
            for (int idx : row) rowW += tw[idx];
            rowW += gap * (row.size() - 1);
            float x = (w - rowW) * 0.5f + ((ri % 2 == 0) ? -0.025f * w : 0.025f * w);
            float y = topY + ri * rowStep;
            float rad = (float) Math.toRadians(a);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            for (int idx : row) {
                float dx = x + tw[idx] * 0.5f - w * 0.5f;
                cx[idx] = w * 0.5f + dx * cos;
                cy[idx] = y + dx * sin;
                rot[idx] = a;
                x += tw[idx] + gap;
            }
        }
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.95f * w, 0.66f * h, 0.50f);

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int arcCol = Palette.vivid(pal.accents[(accentIdx + 1) % 3], 0.78f, 0.85f);
        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Integer> row = rows.get(ri);
            boolean fromLeft = (ri % 2 == 0);
            float rad = (float) Math.toRadians(rowAngle[ri]);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            for (int k = 0; k < row.size(); k++) {
                int i = row.get(k);
                LyricWord word = line.words[i];
                float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
                // rows from the right fly in from off-screen along the row; the other rows rise
                // in along the row's normal, so a word never sweeps across the word before it
                float inDx, inDy;
                if (fromLeft) {
                    float travel = (0.55f * size[i] + 0.06f * U * (0.5f + 0.5f * z)) * (0.6f + 0.5f * e);
                    inDx = -sin * travel;
                    inDy = cos * travel;
                } else {
                    float travel = (0.42f * tw[i] + 0.18f * U) * (0.55f + 0.45f * z) * (0.6f + 0.5f * e);
                    inDx = travel * cos;
                    inDy = travel * sin;
                }
                boolean typed = k == row.size() - 1 && LyricParser.splitLetters(word.text).length >= 4;
                addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], rot[i], colors[i], typed,
                        inDx, inDy,
                        fromLeft ? 1.08f + 0.16f * e : 1.2f + 0.26f * e, 0.86f + 0.04f * e,
                        fromLeft ? -(5f + 8f * e) : 8f + 10f * e, fromLeft ? -3f : 3f, omegaFor(11f, e), z, m, line.backing ? 1 : role(rank[i]));
            }
        }
        int arcs = n >= 5 ? 2 : 1;
        for (int k = 0; k < arcs; k++) {
            int wi = Math.min(n - 1, (int) (r.next() * n));
            float acx = cx[wi] + (r.next() - 0.5f) * 0.34f * U * f;
            float acy = cy[wi] + (r.next() - 0.5f) * 0.30f * U * f;
            addDottedArc(links, acx, acy, U * f, r.next(), r.next(), arcCol,
                    line.start + 0.05f + 0.30f * k, 0.85f + 0.3f * r.next());
        }
        if (line.backing) for (Box b : boxes) b.backing = true;
        StageLayout lay = new StageLayout(Scene.ANGLE, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- solo: one word at a time, still a little tilted

    private static StageLayout buildSolo(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        Rng r = new Rng(seed + 3);
        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        float biggest = 0f;
        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int linkCol = Palette.vivid(pal.accents[accentIdx], 0.72f, 0.90f);
        int arcCol = Palette.vivid(pal.accents[(accentIdx + 1) % 3], 0.78f, 0.85f);
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            float size = Math.min(0.215f * h, 0.80f * w / emWidth(word.text, m, 0)) * vibe.typeScale;
            float tw = m.width(word.text, size, 0);
            float tilt = (r.next() * 6f - 3f);
            addWord(boxes, line, i, w * 0.5f, h * 0.465f, size, tw, tilt, colors[i], true,
                    0f, 0.10f * size, 0.80f - 0.16f * e, 0.80f - 0.16f * e,
                    -(4f + 6f * e), (r.next() - 0.5f) * (6f + 10f * e), omegaFor(15f, e), 1f, m, 0,
                    false, false, vibe.zeta, 0f);
            biggest = Math.max(biggest, size);
            Link lk = new Link();
            float d = 0.20f * U;
            double a = Math.toRadians(r.next() * 360f);
            float sx0 = w * 0.5f + (float) Math.cos(a) * d, sy0 = h * 0.465f + (float) Math.sin(a) * d;
            float[] edge = edgePoint(w * 0.5f, h * 0.465f, tw, size, tilt, sx0, sy0);
            lk.curve = bentLink(sx0, sy0, edge[0], edge[1], 0.14f, r);
            lk.start = word.start - 0.22f;
            lk.dur = 0.30f;
            lk.color = linkCol;
            lk.width = Math.max(1.5f, 0.0021f * U);
            lk.alpha = 0.8f;
            lk.wordIndex = i;
            links.add(lk);
        }
        float side = r.next() < 0.5f ? -1f : 1f;
        addDottedArc(links, w * 0.5f + side * 0.30f * w, h * 0.465f - 0.05f * h,
                U * 0.95f, r.next(), r.next(), arcCol, line.start, 1.1f);
        StageLayout lay = new StageLayout(Scene.SOLO, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, biggest, seed);
        lay.soloMiniSize = 0.027f * h;
        lay.soloMiniY = 0.905f * h;
        lay.wordColors = colors;
        return lay;
    }

    // ---- poster: an editorial cover. Rows of type fill the frame edge to edge with tight
    //      leading, solid and hollow rows alternating; the hero word gets an accent wipe behind
    //      it and a giant faint echo drifts in the background.

    private static StageLayout buildPoster(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        Rng r = new Rng(seed + 61);
        float backingMul = line.backing ? 0.72f : 1f;
        int role = line.backing ? 1 : 0;

        List<int[]> rows = new ArrayList<>();
        int perRow = n <= 3 ? n : (n <= 6 ? 2 : 3);
        for (int i = 0; i < n; i += perRow) rows.add(new int[]{i, Math.min(n, i + perRow)});
        int R = rows.size();
        float[] rowSize = new float[R];
        float maxRowW = 0.94f * w;
        for (int k = 0; k < R; k++) {
            int[] rg = rows.get(k);
            StringBuilder sb = new StringBuilder();
            for (int q = rg[0]; q < rg[1]; q++) {
                if (q > rg[0]) sb.append(' ');
                sb.append(line.words[q].text);
            }
            float em = Math.max(0.5f, m.width(sb.toString(), 100f, role) / 100f);
            rowSize[k] = maxRowW / em;                 // each row fills the width
        }
        float total = 0f;
        for (int k = 0; k < R; k++) total += rowSize[k] * 1.02f;
        float fit = Math.min(1f, (0.90f * h) / Math.max(1f, total)) * vibe.typeScale * backingMul;
        total = 0f;
        for (int k = 0; k < R; k++) {
            rowSize[k] *= fit;
            total += rowSize[k] * 1.02f;
        }
        float y = h * 0.5f - total * 0.5f;

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int accent = Palette.vivid(pal.accents[accentIdx], 0.66f, 0.95f);
        int heroInk = Palette.luminance(accent) > 0.5f ? 0xFF0B0A09 : 0xFFFFFFFF;
        int heroWord = -1;
        float bestRank = 1e9f;
        for (int q = 0; q < n; q++) if (rank[q] < bestRank) { bestRank = rank[q]; heroWord = q; }

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int k = 0; k < R; k++) {
            int[] rg = rows.get(k);
            float size = rowSize[k];
            float gap = 0.05f * size;
            float rowW = 0f;
            float[] tws = new float[rg[1] - rg[0]];
            for (int q = rg[0]; q < rg[1]; q++) {
                tws[q - rg[0]] = m.width(line.words[q].text, size, role);
                rowW += tws[q - rg[0]];
            }
            rowW += gap * (rg[1] - rg[0] - 1);
            float x = (w - rowW) * 0.5f;
            float cy = y + size * 0.50f;
            boolean outlineRow = (k % 2) == 1;
            float dir = (k % 2 == 0) ? -1f : 1f;
            float travel = 0.09f * w * (0.55f + 0.5f * e);
            for (int q = rg[0]; q < rg[1]; q++) {
                float tw = tws[q - rg[0]];
                float z = n == 1 ? 1f : 1f - rank[q] / (float) (n - 1);
                int before = boxes.size();
                addWord(boxes, line, q, x + tw * 0.5f, cy, size, tw, 0f, colors[q], true,
                        dir * travel, 0f, 1f, 1f, 0f, 0f, omegaFor(13f, e), z, m, role,
                        false, false, vibe.zeta, vibe.track);
                for (int q2 = before; q2 < boxes.size(); q2++) {
                    Box b = boxes.get(q2);
                    b.outline = outlineRow;
                    if (line.backing) b.backing = true;
                }
                x += tw + gap;
            }
            y += size * 1.02f;
        }

        StageLayout lay = new StageLayout(Scene.POSTER, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, rowSize[0], seed);
        lay.wordColors = colors;

        // the inverted highlight wipe behind the hero word; its letters flip to the contrasting ink
        if (heroWord >= 0) {
            float minX = 1e9f, maxX = -1e9f, cy = 0f, size = 0f;
            for (Box b : boxes) {
                if (b.wordIndex != heroWord) continue;
                minX = Math.min(minX, b.cx - b.tw * 0.5f);
                maxX = Math.max(maxX, b.cx + b.tw * 0.5f);
                cy = b.cy;
                size = b.size;
                b.color = heroInk;
                b.highlight = false;
            }
            if (maxX > minX) {
                Bubble wipe = new Bubble();
                wipe.cx = (minX + maxX) * 0.5f;
                wipe.cy = cy;
                wipe.w = (maxX - minX) + size * 0.24f;
                wipe.h = size * 1.04f;
                wipe.color = accent;
                wipe.wordIndex = heroWord;
                wipe.start = line.words[heroWord].start - 0.02f;
                wipe.inSx = 0.02f;
                wipe.inSy = 1f;
                wipe.omega = omegaFor(16f, e);
                wipe.zeta = vibe.zeta;
                wipe.wipe = true;
                lay.bubbles = new Bubble[]{wipe};
            }
            Watermark wm = new Watermark();
            wm.text = line.words[heroWord].text;
            wm.size = 0.46f * h;
            wm.alpha = 0.075f;
            wm.phase = (seed % 628) / 100f;
            lay.watermark = wm;
        }
        return lay;
    }

    private static StageLayout buildDepth(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.132f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));

        Rng r = new Rng(seed + 77);
        boolean heroOutline = r.next() < vibe.heroOutline;
        int pairs = (n + 1) / 2;
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        float gapU = 0.070f * U;
        for (int k = 0; k < pairs; k++) {
            int a = 2 * k, b = 2 * k + 1;
            float ang = (r.next() * 16f - 8f) + (k % 2 == 0 ? -3f : 3f);
            rot[a] = ang;
            float fx = (k % 2 == 0) ? 0.20f : 0.80f;
            float fy = pairs == 1 ? 0.50f : 0.17f + 0.66f * k / (float) (pairs - 1);
            cx[a] = w * fx + (r.next() - 0.5f) * 0.07f * w;
            cy[a] = h * fy + (r.next() - 0.5f) * 0.05f * h;
            if (b < n) {
                rot[b] = ang + (r.next() * 8f - 4f);
                float rad = (float) Math.toRadians(ang);
                float c = Math.abs((float) Math.cos(rad)), sn = Math.abs((float) Math.sin(rad));
                float hxA = (tw[a] * c + size[a] * sn) * 0.5f;
                float hxB = (tw[b] * c + size[b] * sn) * 0.5f;
                float dist = hxA + gapU + hxB;
                float dir = (k % 2 == 0) ? 1f : -1f;
                cx[b] = cx[a] + (float) Math.cos(rad) * dist * dir;
                cy[b] = cy[a] + (float) Math.sin(rad) * dist * dir;
            }
        }
        relaxDrift(cx, cy, size, tw, rot, n);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.95f * w, 0.68f * h, 0.49f);

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int linkCol = Palette.vivid(pal.accents[accentIdx], 0.72f, 0.90f);
        int arcCol = Palette.vivid(pal.accents[(accentIdx + 1) % 3], 0.78f, 0.85f);
        float lineW = Math.max(1.5f, 0.0021f * U);

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            float ux, uy;
            if (i == 0) {
                double a = Math.toRadians((r.next() * 44f - 22f) + (r.next() < 0.5f ? 180f : 0f));
                ux = (float) Math.cos(a);
                uy = (float) Math.sin(a);
            } else {
                float dx = cx[i] - cx[i - 1], dy = cy[i] - cy[i - 1];
                float len = (float) Math.hypot(dx, dy);
                if (len < 1f) len = 1f;
                ux = dx / len;
                uy = dy / len;
            }
            float travel = U * (0.07f + 0.16f * z) * f * (0.55f + 0.60f * e);
            boolean pairHead = (i % 2 == 0);
            boolean typed = !pairHead && rank[i] >= Math.max(2, n / 2) && LyricParser.splitLetters(word.text).length >= 4
                    && r.next() < 0.25f + 0.45f * e;
            float inSx, inSy, inSkew, inRot;
            if (pairHead) { // extrudes out from behind the curve that leads to it
                inSx = 0.10f;
                inSy = 1.04f;
                inSkew = (r.next() < 0.5f ? -1f : 1f) * (8f + 18f * e) * (0.6f + 0.4f * r.next());
                inRot = (r.next() - 0.5f) * (4f + 8f * e);
            } else {
                float zoomAmt = 0.08f + 0.24f * e;
                inSx = 1f + zoomAmt * (0.5f + r.next());
                inSy = 1f + zoomAmt * (0.5f + r.next());
                inSkew = (r.next() - 0.5f) * (10f + 22f * e);
                inRot = (r.next() - 0.5f) * (10f + 24f * e);
            }
            int before = boxes.size();
            addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], rot[i], colors[i], typed,
                    -ux * travel, -uy * travel, inSx, inSy, inSkew, inRot, omegaFor(12.5f - 3.0f * z, e), z, m,
                    line.backing ? 1 : role(rank[i]), rank[i] == 0, heroOutline, vibe.zeta, vibe.track);
            // 3D: fly in from far away with an X/Y swing, settle at a depth (hero nearest the eye)
            float zRest = (z - 0.55f) * 0.24f * U;
            float inZ = -0.34f * U;
            float inRotX = -(40f + 22f * e) * (r.next() < 0.5f ? 1f : -1f);
            float inRotY = (r.next() < 0.5f ? -1f : 1f) * (18f + 16f * e);
            for (int q = before; q < boxes.size(); q++) {
                Box b = boxes.get(q);
                b.inRotX = inRotX;
                b.inRotY = inRotY;
                b.inZ = inZ;
                b.zRest = zRest;
            }
        }

        for (int i = 0; i < n; i++) {
            Link lk = new Link();
            if (i == 0) {
                double a = Math.toRadians((r.next() * 40f - 20f) + (r.next() < 0.5f ? 180f : 0f));
                float d = 0.15f * U * f;
                lk.curve = bentLink(cx[0] + (float) Math.cos(a) * d, cy[0] + (float) Math.sin(a) * d,
                        cx[0], cy[0], 0.16f + r.next() * 0.10f, r);
                lk.start = line.words[0].start - 0.28f;
                lk.dur = 0.32f;
                lk.alpha = 0.8f;
            } else {
                float[] pa = edgePoint(cx[i - 1], cy[i - 1], tw[i - 1], size[i - 1], rot[i - 1], cx[i], cy[i]);
                float[] pb = edgePoint(cx[i], cy[i], tw[i], size[i], rot[i], cx[i - 1], cy[i - 1]);
                boolean across = (i % 2 == 0);
                float bend = across ? 0.16f + r.next() * 0.14f : 0.09f + r.next() * 0.12f;
                lk.curve = bentLink(pa[0], pa[1], pb[0], pb[1], bend, r);
                lk.start = line.words[i].start - 0.14f;
                lk.dur = across ? 0.44f : 0.30f;
                lk.alpha = 0.9f;
            }
            lk.color = linkCol;
            lk.width = lineW;
            lk.wordIndex = i;
            links.add(lk);
        }
        int arcs = n >= 3 ? 2 : 1;
        for (int k = 0; k < arcs; k++) {
            int wi = Math.min(n - 1, (int) (r.next() * n));
            float acx = cx[wi] + (r.next() - 0.5f) * 0.36f * U * f;
            float acy = cy[wi] + (r.next() - 0.5f) * 0.32f * U * f;
            addDottedArc(links, acx, acy, U * f, r.next(), r.next(), arcCol,
                    line.start + 0.05f + 0.30f * k, 0.85f + 0.3f * r.next());
        }

        if (line.backing) for (Box b : boxes) b.backing = true;
        StageLayout lay = new StageLayout(Scene.DEPTH, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- impact: bold all-caps block stack. Rows fill the width, each word slams in from
    //      1.45x, and the hero word gets an accent box behind it with inverted ink.

    private static StageLayout buildImpact(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float e = vibe.energy;
        LyricLine up = upperCaseLine(line);
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float padX = Math.min(24f * dpUnit(w), 0.08f * w);
        float maxRowW = w - 2f * padX;

        List<int[]> rows = new ArrayList<>();
        int perRow = n <= 3 ? n : (n <= 6 ? 2 : 3);
        for (int i = 0; i < n; i += perRow) rows.add(new int[]{i, Math.min(n, i + perRow)});
        int R = rows.size();
        float[] rowSize = new float[R];
        for (int k = 0; k < R; k++) {
            int[] rg = rows.get(k);
            float em = Math.max(0.5f, m.width(joinWords(up, rg[0], rg[1]), 100f, 0) / 100f);
            rowSize[k] = maxRowW / em;
        }
        float total = 0f;
        for (int k = 0; k < R; k++) total += rowSize[k] * 0.90f;
        float fit = Math.min(1f, (0.86f * h) / Math.max(1f, total)) * vibe.typeScale * (line.backing ? 0.72f : 1f);
        total = 0f;
        for (int k = 0; k < R; k++) {
            rowSize[k] *= fit;
            total += rowSize[k] * 0.90f;
        }
        float y = h * 0.5f - total * 0.5f;

        int accentIdx = Math.floorMod(seed >>> 3, 3);
        int accent = Palette.vivid(pal.accents[accentIdx], 0.66f, 0.95f);
        int heroInk = Palette.luminance(accent) > 0.5f ? 0xFF0B0A09 : 0xFFFFFFFF;
        int heroWord = 0;
        float bestRank = 1e9f;
        for (int q = 0; q < n; q++) if (rank[q] < bestRank) { bestRank = rank[q]; heroWord = q; }

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int k = 0; k < R; k++) {
            int[] rg = rows.get(k);
            float size = rowSize[k];
            float gap = 0.035f * size;
            float rowW = 0f;
            float[] tws = new float[rg[1] - rg[0]];
            for (int q = rg[0]; q < rg[1]; q++) {
                tws[q - rg[0]] = m.width(up.words[q].text, size, 0);
                rowW += tws[q - rg[0]];
            }
            rowW += gap * (rg[1] - rg[0] - 1);
            float x = (w - rowW) * 0.5f;
            float cy = y + size * 0.50f;
            for (int q = rg[0]; q < rg[1]; q++) {
                float tw = tws[q - rg[0]];
                float z = n == 1 ? 1f : 1f - rank[q] / (float) (n - 1);
                int before = boxes.size();
                // the slam: scale 1.45 -> 1.0 on a fast exponential-out ease
                addWord(boxes, up, q, x + tw * 0.5f, cy, size, tw, 0f, colors[q], true,
                        0f, 0f, 1.45f, 1.45f, 0f, 0f, omegaFor(26f, e), z, m, 0,
                        false, false, 0.86f, 0f);
                for (int q2 = before; q2 < boxes.size(); q2++) {
                    Box b = boxes.get(q2);
                    if (q == heroWord) b.hero = true;
                    if (line.backing) b.backing = true;
                }
                x += tw + gap;
            }
            y += size * 0.90f;
        }

        StageLayout lay = new StageLayout(Scene.IMPACT, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, rowSize[0], seed);
        lay.wordColors = colors;
        // hero highlight box with inverted ink (swept in from the left)
        float minX = 1e9f, maxX = -1e9f, hcy = 0f, hsize = 0f;
        for (Box b : boxes) {
            if (b.wordIndex != heroWord) continue;
            minX = Math.min(minX, b.cx - b.tw * 0.5f);
            maxX = Math.max(maxX, b.cx + b.tw * 0.5f);
            hcy = b.cy;
            hsize = b.size;
            b.color = heroInk;
            b.highlight = false;
        }
        if (maxX > minX) {
            Bubble wipe = new Bubble();
            wipe.cx = (minX + maxX) * 0.5f;
            wipe.cy = hcy;
            wipe.w = (maxX - minX) + hsize * 0.20f;
            wipe.h = hsize * 1.0f;
            wipe.color = accent;
            wipe.wordIndex = heroWord;
            wipe.start = line.words[heroWord].start - 0.02f;
            wipe.inSx = 0.02f;
            wipe.inSy = 1f;
            wipe.omega = omegaFor(22f, e);
            wipe.zeta = 0.8f;
            wipe.wipe = true;
            lay.bubbles = new Bubble[]{wipe};
        }
        return lay;
    }

    // ---- slice: the hero word is cut in two halves; the top half whips in from the left, the
    //      bottom half from the right, and a hairline along the cut fades as they lock.

    private static StageLayout buildSlice(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.128f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));
        Rng r = new Rng(seed + 97);

        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        flowRows(line, size, tw, w, 0.90f * w, 1.12f, h * 0.48f, cx, cy);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.90f * w, 0.72f * h, 0.48f);

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            boolean hero = rank[i] == 0;
            float dir = (i % 2 == 0) ? -1f : 1f;
            int before = boxes.size();
            if (hero) {
                addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], 0f, colors[i], true,
                        0f, 0f, 1f, 1f, 0f, 0f, omegaFor(22f, e), z, m, role(rank[i]),
                        false, false, 1f, 0f);
            } else {
                addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], 0f, colors[i], true,
                        dir * 0.07f * w * f, 0f, 0.92f, 0.92f, 0f, 0f, omegaFor(18f, e), z, m, role(rank[i]),
                        false, false, vibe.zeta, 0f);
            }
            for (int q = before; q < boxes.size(); q++) {
                Box b = boxes.get(q);
                if (hero) b.hero = true;
                if (line.backing) b.backing = true;
            }
        }
        StageLayout lay = new StageLayout(Scene.SLICE, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- glitch: cyber selector look. Geometry is the scatter collage; the view adds the
    //      strip slicing, RGB split and glyph scramble on entrance and on strong beats.

    private static StageLayout buildGlitch(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        StageLayout base = buildScatter(line, w, h, seed ^ 0x51ed, pal, m, vibe);
        StageLayout lay = new StageLayout(Scene.GLITCH, base.boxes, base.links, w, h, line.start, line.end, base.anchorSize, seed);
        lay.wordColors = base.wordColors;
        return lay;
    }

    // ---- echo: the hero word as an outline repeat stack (four hollow copies receding upward),
    //      the solid word in front, pulsing on the beat.

    private static StageLayout buildEcho(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float ts = vibe.typeScale * (line.backing ? 0.72f : 1f);
        int heroWord = 0;
        float bestRank = 1e9f;
        for (int q = 0; q < n; q++) if (rank[q] < bestRank) { bestRank = rank[q]; heroWord = q; }

        String htxt = line.words[heroWord].text;
        float heroSize = Math.min(0.27f * h, 0.84f * w / Math.max(0.5f, emWidth(htxt, m, 0))) * ts;
        float htw = m.width(htxt, heroSize, 0);
        float hcx = w * 0.5f;
        float hcy = h * 0.42f;

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        // supporting words: small, in rows under the hero
        int others = n - 1;
        if (others > 0) {
            float sSize = Math.min(0.070f * U, 0.052f * h) * ts;
            float[] scx = new float[n], scy = new float[n], stw = new float[n];
            for (int i = 0; i < n; i++) stw[i] = i == heroWord ? 0f : m.width(line.words[i].text, sSize, role(rank[i]));
            flowRows(line, fill(sSize, n), stw, w, 0.86f * w, 1.2f, hcy + heroSize * 0.78f + sSize * 0.9f, scx, scy, heroWord);
            for (int i = 0; i < n; i++) {
                if (i == heroWord) continue;
                float z = 1f - rank[i] / (float) Math.max(1, n - 1);
                addWord(boxes, line, i, scx[i], scy[i], sSize, stw[i], 0f, colors[i], true,
                        0f, 0.035f * h, 0.92f, 0.92f, 0f, 0f, omegaFor(16f, e), z, m, role(rank[i]),
                        false, false, vibe.zeta, 0f);
                if (line.backing) for (int k = boxes.size() - 1; k >= 0 && boxes.get(k).wordIndex == i; k--) boxes.get(k).backing = true;
            }
        }
        int before = boxes.size();
        addWord(boxes, line, heroWord, hcx, hcy, heroSize, htw, 0f, colors[heroWord], true,
                0f, 0f, 1f, 1f, 0f, 0f, omegaFor(20f, e), 1f, m, 0, false, false, 1f, 0f);
        for (int k = before; k < boxes.size(); k++) {
            Box b = boxes.get(k);
            b.hero = true;
            if (line.backing) b.backing = true;
        }
        StageLayout lay = new StageLayout(Scene.ECHO, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, heroSize, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- cinema: a serif pair (Instrument Serif regular, italic for the hero), slow tracking
    //      that tightens as the line enters, and a rack-focus pull drawn by the view.

    private static StageLayout buildCinema(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.112f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        int[] roleFor = new int[n];
        for (int i = 0; i < n; i++) {
            roleFor[i] = rank[i] == 0 ? 4 : 3;      // 3 = serif, 4 = serif italic (hero)
            tw[i] = m.width(line.words[i].text, size[i], roleFor[i]);
        }
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        flowRows(line, size, tw, w, 0.88f * w, 1.16f, h * 0.48f, cx, cy);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.88f * w, 0.74f * h, 0.48f);

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], 0f, colors[i], true,
                    0f, 0.045f * size[i], 1f, 1f, 0f, 0f, omegaFor(11f, e), z, m, roleFor[i],
                    false, false, 1f, 0.20f);
            for (int q = boxes.size() - 1; q >= 0 && boxes.get(q).wordIndex == i; q--) {
                if (line.backing) boxes.get(q).backing = true;
                if (rank[i] == 0) boxes.get(q).hero = true;
            }
        }
        StageLayout lay = new StageLayout(Scene.CINEMA, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        return lay;
    }

    // ---- whip: the whole page whips in rotated ±90° and snaps square on the first word, with
    //      trailing ghost passes while it travels (drawn by the view from the layout's whipDeg).

    private static StageLayout buildWhip(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float U = Math.min(w, h);
        float e = vibe.energy;
        int[] colors = colorsFor(line, seed, pal, vibe);
        int[] rank = ranks(line);
        float anchor = 0.125f * U * vibe.typeScale * (line.backing ? 0.72f : 1f);
        float[] size = sizesByRank(n, rank, anchor, vibe);
        float[] tw = new float[n];
        for (int i = 0; i < n; i++) tw[i] = m.width(line.words[i].text, size[i], line.backing ? 1 : role(rank[i]));
        float[] cx = new float[n], cy = new float[n], rot = new float[n];
        flowRows(line, size, tw, w, 0.86f * w, 1.0f, h * 0.47f, cx, cy);
        float f = fitInto(cx, cy, size, tw, rot, w, h, 0.86f * w, 0.70f * h, 0.47f);
        float deg = ((seed & 1) == 0) ? 90f : -90f;
        float dir = deg > 0 ? 1f : -1f;

        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float z = n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
            addWord(boxes, line, i, cx[i], cy[i], size[i], tw[i], 0f, colors[i], true,
                    dir * 0.05f * w * f, 0f, 0.94f, 0.94f, 0f, deg * 0.35f, omegaFor(20f, e), z, m,
                    line.backing ? 1 : role(rank[i]), rank[i] == 0 && false, false, 0.82f, 0f);
            for (int q = boxes.size() - 1; q >= 0 && boxes.get(q).wordIndex == i; q--) {
                if (line.backing) boxes.get(q).backing = true;
            }
        }
        StageLayout lay = new StageLayout(Scene.WHIP, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, anchor * f, seed);
        lay.wordColors = colors;
        lay.whipDeg = deg;
        return lay;
    }

    /** The same line with its words upper-cased (Impact sets everything in caps). */
    static LyricLine upperCaseLine(LyricLine line) {
        LyricWord[] ws = new LyricWord[line.words.length];
        for (int i = 0; i < ws.length; i++) {
            LyricWord w0 = line.words[i];
            LyricWord w1 = new LyricWord(w0.text.toUpperCase(Locale.US), w0.start, w0.end);
            w1.emphasis = w0.emphasis;
            w1.backing = w0.backing;
            ws[i] = w1;
        }
        LyricLine l = new LyricLine(line.text.toUpperCase(Locale.US), line.start, line.end, ws, line.lang, line.repeats, line.sub);
        l.backing = line.backing;
        l.duet = line.duet;
        return l;
    }

    private static float[] fill(float v, int n) {
        float[] a = new float[n];
        for (int i = 0; i < n; i++) a[i] = v;
        return a;
    }

    /**
     * Greedy centred rows: words flow left to right, wrap when a row would pass maxRowW, and the
     * whole block is centred on (w/2, cy). Writes centres into cx, cy; sizes are scaled in place
     * by the caller's fit pass.
     */
    private static void flowRows(LyricLine line, float[] size, float[] tw, float w, float maxRowW, float leading, float cyMid,
                                 float[] cx, float[] cy) {
        flowRows(line, size, tw, w, maxRowW, leading, cyMid, cx, cy, -1);
    }

    private static void flowRows(LyricLine line, float[] size, float[] tw, float w, float maxRowW, float leading, float cyMid,
                                 float[] cx, float[] cy, int skipWord) {
        int n = line.words.length;
        List<Integer> idx = new ArrayList<>();
        for (int k = 0; k < n; k++) if (k != skipWord) idx.add(k);
        List<int[]> rows = new ArrayList<>();
        List<float[]> rowsW = new ArrayList<>();
        int p = 0;
        while (p < idx.size()) {
            int from = p;
            float rowW = 0f, rowMax = 0f;
            while (p < idx.size()) {
                int k = idx.get(p);
                float gap = rowW > 0f ? 0.06f * Math.max(rowMax, size[k]) : 0f;
                if (rowW > 0f && rowW + gap + tw[k] > maxRowW) break;
                rowW += gap + tw[k];
                rowMax = Math.max(rowMax, size[k]);
                p++;
            }
            rows.add(new int[]{from, p});
            rowsW.add(new float[]{rowW, rowMax});
        }
        float total = 0f;
        for (float[] r : rowsW) total += r[1] * leading;
        float y = cyMid - total * 0.5f;
        for (int r = 0; r < rows.size(); r++) {
            int from = rows.get(r)[0], to = rows.get(r)[1];
            float rowW = rowsW.get(r)[0], rowMax = rowsW.get(r)[1];
            float x = w * 0.5f - rowW * 0.5f;
            float rcy = y + rowMax * leading * 0.5f;
            float prev = 0f;
            for (int q = from; q < to; q++) {
                int k = idx.get(q);
                if (q > from) x += 0.06f * Math.max(prev, size[k]);
                cx[k] = x + tw[k] * 0.5f;
                cy[k] = rcy;
                x += tw[k];
                prev = size[k];
            }
            y += rowMax * leading;
        }
    }

    // ---- message thread: every bubble from the previous lines stays on screen and the stack
    //      scrolls up as new ones arrive, like a real chat (never cleared while the song plays).

    public static StageLayout buildMessageThread(LyricLine[] lines, int upto, float w, float h, int seed, Palette pal,
                                                 TextMeasurer m, Vibe vibe) {
        int from = Math.max(0, upto - 7);
        List<Box> allBoxes = new ArrayList<>();
        List<Bubble> allBubbles = new ArrayList<>();
        float bottom = h - 0.115f * h;
        float cursorBottom = bottom;
        float du = dpUnit(w);
        float gapSwitch = IOS_GAP_SWITCH_DP * du;
        StageLayout newest = null;
        float topMost = bottom;
        for (int li = upto; li >= from; li--) {
            StageLayout l = buildMessage(lines[li], w, h, seed + li * 7919, pal, m, vibe);
            if (l == null || l.bubbles == null || l.bubbles.length == 0) continue;
            if (newest == null) newest = l;
            if (l.bubbles == null || l.bubbles.length == 0) continue;
            float lBottom = -1e9f, lTop = 1e9f;
            for (Bubble b : l.bubbles) {
                lBottom = Math.max(lBottom, b.cy + b.h * 0.5f);
                lTop = Math.min(lTop, b.cy - b.h * 0.5f);
            }
            float shift = cursorBottom - lBottom;
            for (int g = l.bubbles.length - 1; g >= 0; g--) {
                Bubble b = l.bubbles[g];
                b.cy += shift;
                b.wordIndex += li * 1000;
                allBubbles.add(0, b);
            }
            for (int g = l.boxes.length - 1; g >= 0; g--) {
                Box b = l.boxes[g];
                b.cy += shift;
                b.wordIndex += li * 1000;
                allBoxes.add(0, b);
            }
            topMost = Math.min(topMost, lTop + shift);
            cursorBottom = lTop + shift - gapSwitch;
        }
        StageLayout lay = new StageLayout(Scene.MESSAGE, allBoxes.toArray(new Box[0]), new Link[0], w, h,
                lines[upto].start, lines[upto].end, newest == null ? 0f : newest.anchorSize, seed);
        lay.bubbles = allBubbles.toArray(new Bubble[0]);
        lay.msgUnit = newest == null ? du : newest.msgUnit;
        lay.msgFont = newest == null ? IOS_FONT_DP * du : newest.msgFont;
        lay.msgLineH = newest == null ? lay.msgFont * IOS_LINE_HEIGHT : newest.msgLineH;
        lay.msgPadH = newest == null ? IOS_PAD_H_DP * du : newest.msgPadH;
        lay.msgPadV = newest == null ? IOS_PAD_V_DP * du : newest.msgPadV;
        lay.msgRadius = newest == null ? IOS_RADIUS_DP * du : newest.msgRadius;
        lay.msgDark = newest != null && newest.msgDark;
        lay.msgThreadH = bottom - topMost;
        return lay;
    }

    // ---- message: the lyric as an iMessage thread. Words are grouped into short bubbles,
    //      back and forth: blue outgoing on the right, light incoming on the left, each bubble
    //      typed letter by letter, its first letter a little nearer the eye than its last.

    // iOS Messages palette: light thread and dark thread
    public static final int IOS_BLUE_LIGHT = 0xFF007AFF;
    public static final int IOS_BLUE_DARK = 0xFF0A84FF;
    public static final int IOS_IN_LIGHT = 0xFFE9E9EB;
    public static final int IOS_IN_DARK = 0xFF262629;
    public static final int IOS_META = 0xFF8E8E93;
    public static final float IOS_LINE_HEIGHT = 1.22f;
    public static final float IOS_LETTER_SPACING = -0.02f;   // Inter, tracked like SF Pro
    public static final float IOS_FONT_DP = 17f;
    public static final float IOS_RADIUS_DP = 18f;
    public static final float IOS_PAD_H_DP = 12f;
    public static final float IOS_PAD_V_DP = 7.5f;
    public static final float IOS_GAP_SAME_DP =2.5f;
    public static final float IOS_GAP_SWITCH_DP = 10f;
    public static final float IOS_MAX_W = 0.74f;
    /** kept for older callers */
    public static final int IMESSAGE_BLUE = IOS_BLUE_LIGHT;
    public static final int IMESSAGE_LIGHT = IOS_IN_LIGHT;
    public static final int IMESSAGE_DARK = IOS_IN_DARK;

    /** The Message style treats the stage as a 411 dp wide phone screen; this is one dp in px. */
    public static float dpUnit(float w) {
        return w / 411f;
    }

    private static StageLayout buildMessage(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe) {
        int n = line.words.length;
        float du = dpUnit(w);                 // px per dp: the stage is a 411 dp phone screen
        float ts = vibe.typeScale;
        boolean dark = isDarkMessage(vibe);
        float edge = 0.045f * w;
        float maxBw = IOS_MAX_W * w;
        float ls = 1f + IOS_LETTER_SPACING;   // letter advance factor

        // group words into bubbles: 1-3 words, about 16 characters at most
        List<int[]> groups = new ArrayList<>();
        int i = 0;
        while (i < n) {
            int j = i, chars = 0;
            while (j < n && (j - i) < 3) {
                int len = line.words[j].text.length() + 1;
                if (j > i && chars + len > 16) break;
                chars += len;
                j++;
            }
            groups.add(new int[]{i, j});
            i = j;
        }
        int G = groups.size();
        Rng r = new Rng(seed + 41);
        boolean[] right = new boolean[G];
        int firstRight = r.next() < 0.5f ? 1 : 0;
        if (line.backing) firstRight = 1 - firstRight;      // backing vocals speak from the other side
        for (int g = 0; g < G; g++) {
            right[g] = ((g + firstRight) % 2) == 0;
            if (g > 0 && r.next() < 0.22f) right[g] = right[g - 1];   // now and then the same speaker twice
        }
        boolean[] tail = new boolean[G];
        for (int g = 0; g < G; g++) tail[g] = (g == G - 1) || right[g + 1] != right[g];

        // bubble geometry, with a fit pass if the stack is taller than the safe area
        float top = 0.17f * h, bottom = h - 0.115f * h;
        float avail = Math.max(80f, bottom - top);
        float font = IOS_FONT_DP * du * ts;
        float radius = 0f, padH = 0f, padV = 0f, lineH = 0f, gapSame = 0f, gapSwitch = 0f, totalH = 0f;
        List<List<int[]>> wrap = null;   // per bubble: per line: {wordFrom, wordTo}
        float[] bw = new float[G], bh = new float[G];
        for (int pass = 0; pass < 3; pass++) {
            radius = IOS_RADIUS_DP * du;
            padH = IOS_PAD_H_DP * du;
            padV = IOS_PAD_V_DP * du;
            lineH = font * IOS_LINE_HEIGHT;
            gapSame = IOS_GAP_SAME_DP * du;
            gapSwitch = IOS_GAP_SWITCH_DP * du;
            wrap = new ArrayList<>();
            totalH = 0f;
            float maxTextW = maxBw - 2f * padH;
            for (int g = 0; g < G; g++) {
                int[] gr = groups.get(g);
                List<int[]> linesIdx = new ArrayList<>();
                int from = gr[0];
                for (int k = gr[0]; k < gr[1]; k++) {
                    String cand = joinWords(line, from, k);
                    if (k > from && m.width(cand, font, 2) * ls > maxTextW) {
                        linesIdx.add(new int[]{from, k});
                        from = k;
                    }
                }
                linesIdx.add(new int[]{from, gr[1]});
                wrap.add(linesIdx);
                float twMax = 0f;
                for (int[] ln : linesIdx) twMax = Math.max(twMax, m.width(joinWords(line, ln[0], ln[1]), font, 2) * ls);
                bw[g] = Math.min(maxBw, twMax + 2f * padH);
                bh[g] = linesIdx.size() * lineH + 2f * padV;
                if (g > 0) totalH += right[g] == right[g - 1] ? gapSame : gapSwitch;
                totalH += bh[g];
            }
            if (totalH <= avail) break;
            font *= avail / totalH * 0.98f;
        }

        // place the stack: the newest bubble sits just above the composer, like a real thread
        float[] bx = new float[G], by = new float[G];
        float y = bottom - Math.min(totalH, avail);
        for (int g = 0; g < G; g++) {
            if (g > 0) y += right[g] == right[g - 1] ? gapSame : gapSwitch;
            by[g] = y + bh[g] * 0.5f;
            bx[g] = right[g] ? w - edge - bw[g] * 0.5f : edge + bw[g] * 0.5f;
            y += bh[g];
        }

        int outFill = dark ? IOS_BLUE_DARK : IOS_BLUE_LIGHT;
        int inFill = dark ? IOS_IN_DARK : IOS_IN_LIGHT;
        int outInk = 0xFFFFFFFF;
        int inInk = dark ? 0xFFFFFFFF : 0xFF000000;
        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        Bubble[] bubbles = new Bubble[G];
        int[] wordColors = new int[n];
        for (int g = 0; g < G; g++) {
            int[] gr = groups.get(g);
            int ink = right[g] ? outInk : inInk;
            float bubbleStart = line.words[gr[0]].start - 0.03f;
            float x0 = bx[g] - bw[g] * 0.5f + padH;
            List<int[]> linesIdx = wrap.get(g);
            for (int li = 0; li < linesIdx.size(); li++) {
                int[] ln = linesIdx.get(li);
                float cyLine = by[g] - bh[g] * 0.5f + padV + (li + 0.5f) * lineH;
                StringBuilder prefix = new StringBuilder();
                for (int k = ln[0]; k < ln[1]; k++) {
                    LyricWord word = line.words[k];
                    wordColors[k] = ink;
                    if (k > ln[0]) prefix.append(' ');
                    String[] letters = LyricParser.splitLetters(word.text);
                    for (int j = 0; j < letters.length; j++) {
                        String before = prefix.toString();
                        prefix.append(letters[j]);
                        float a = before.isEmpty() ? 0f : m.width(before, font, 2) * ls;
                        float b2 = m.width(prefix.toString(), font, 2) * ls;
                        Box b = new Box();
                        b.text = letters[j];
                        b.wordIndex = k;
                        b.letterIndex = j;
                        b.size = font;
                        b.tw = Math.max(1f, b2 - a);
                        b.cx = x0 + (a + b2) * 0.5f;
                        b.cy = cyLine;
                        b.color = ink;
                        b.highlight = false;
                        b.rotDeg = 0f;
                        b.start = bubbleStart;         // the whole bubble lands at once (no typewriter)
                        b.wordStart = word.start;
                        b.wordEnd = word.end;
                        b.emphasis = word.emphasis;
                        b.z = 1f;
                        b.zScale = 1f;                 // optically flat: every letter the same size, same baseline
                        b.fontRole = 2;
                        b.typed = false;
                        b.inDx = 0f;
                        b.inDy = 0f;
                        b.inSx = 1f;
                        b.inSy = 1f;
                        b.inSkew = 0f;
                        b.inRot = 0f;
                        b.omega = 15f;
                        b.zeta = 1f;
                        boxes.add(b);
                    }
                }
            }
            Bubble bub = new Bubble();
            bub.cx = bx[g];
            bub.cy = by[g];
            bub.w = bw[g];
            bub.h = bh[g];
            bub.radius = radius;
            bub.rotDeg = 0f;
            bub.color = right[g] ? outFill : inFill;
            bub.wordIndex = gr[0];
            bub.tailRight = right[g];
            bub.tail = tail[g];
            bub.start = bubbleStart;
            bub.inDx = 0f;
            bub.inDy = 0.10f * font;
            bub.inSx = 0.70f;
            bub.inSy = 0.70f;
            bub.inSkew = 0f;
            bub.inRot = 0f;
            bub.omega = 15f;
            // your own (outgoing) bubble springs more eagerly; the reply settles a little heavier
            bub.zeta = right[g] ? 0.70f : 0.80f;
            // entry variety, seeded per bubble: pop / stretch-morph / letter spread / drop-in
            int kind = (int) (r.next() * 4f);
            if (kind == 1) {
                // squash and stretch: the bubble widens from a narrow start and settles
                bub.inSx = 1.30f;
                bub.inSy = 0.72f;
                bub.inDy = 0.04f * font;
                bub.zeta = 0.62f;
            } else if (kind == 2) {
                // the letters fly in from both sides and converge into the bubble
                bub.inSx = 1f;
                bub.inSy = 1f;
                bub.inDy = 0f;
                bub.omega = 19f;
                bub.zeta = 0.78f;
                float spread = 0.20f * font;
                int ord2 = 0, total = 0;
                for (int k = gr[0]; k < gr[1]; k++) total += LyricParser.splitLetters(line.words[k].text).length;
                for (int q = boxes.size() - 1; q >= 0 && boxes.get(q).wordIndex >= gr[0]; q--) {
                    Box bx2 = boxes.get(q);
                    float centre = (total - 1) * 0.5f;
                    bx2.inDx = (ord2 - centre) * spread;
                    bx2.inDy = ((ord2 % 2) == 0 ? -1f : 1f) * 0.05f * font;
                    ord2++;
                }
            } else if (kind == 3) {
                // drops in from just above, with a small tilt that straightens out
                bub.inSx = 0.92f;
                bub.inSy = 0.92f;
                bub.inDy = -0.16f * font;
                bub.inRot = ((r.next() < 0.5f) ? -1f : 1f) * (2.5f + 2f * vibe.energy);
                bub.omega = 14f;
                bub.zeta = 0.74f;
            }
            bubbles[g] = bub;
        }
        if (line.backing) for (Box b : boxes) b.backing = true;
        StageLayout lay = new StageLayout(Scene.MESSAGE, boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
                line.start, line.end, font, seed);
        lay.bubbles = bubbles;
        lay.wordColors = wordColors;
        lay.msgUnit = du;
        lay.msgFont = font;
        lay.msgLineH = lineH;
        lay.msgPadH = padH;
        lay.msgPadV = padV;
        lay.msgRadius = radius;
        lay.msgDark = dark;
        return lay;
    }

    /** Words from..to joined with spaces (the text of one wrapped bubble line). */
    private static String joinWords(LyricLine line, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int k = from; k < to; k++) {
            if (k > from) sb.append(' ');
            sb.append(line.words[k].text);
        }
        return sb.toString();
    }

    /** Message style reads as a dark thread (black) for the heavy moods and a light one (white) for the soft ones. */
    public static boolean isDarkMessage(Vibe vibe) {
        if (vibe == null) return false;
        return vibe.kind == Vibe.SAD || vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE;
    }

    /** How a bubble arrives: the same spring as its letters, a touch larger. */
    public static void poseBubble(Bubble b, float t, Pose out) {
        out.dx = 0f;
        out.dy = 0f;
        out.sx = 1f;
        out.sy = 1f;
        out.rotDeg = b.rotDeg;
        out.skewDeg = 0f;
        out.alpha = 1f;
        out.color = 0;
        float s = ease(t - b.start, b.omega, b.zeta);
        float left = 1f - s;
        out.dx = b.inDx * left;
        out.dy = b.inDy * left;
        out.rotDeg = b.rotDeg + b.inRot * left;
        out.skewDeg = b.inSkew * left;
        out.sx = 1f + (b.inSx - 1f) * left;
        out.sy = 1f + (b.inSy - 1f) * left;
        out.alpha = clamp01(s * 1.7f);
        if (b.wipe) {
            // the highlight rectangle wipes in from its left edge
            out.dx += -(1f - out.sx) * b.w * 0.5f;
            out.alpha = clamp01(s * 3f);
        }
    }

    // ------------------------------------------------------------------ motion

    /** Critically damped spring step response: 0 at t=0, settles at 1. */
    /**
     * The entrance curve: a fast attack into a soft settle. With zeta >= 1 it is the
     * critically damped spring (no overshoot); below 1 it springs slightly past its mark and
     * settles back (zeta 0.62 overshoots by about 8 %), like an After Effects graph-editor ease.
     */
    public static float ease(float t, float omega, float zeta) {
        if (t <= 0f) return 0f;
        if (zeta >= 1f) return 1f - (float) (Math.exp(-omega * t) * (1f + omega * t));
        float wd = omega * (float) Math.sqrt(1f - zeta * zeta);
        float e = (float) Math.exp(-zeta * omega * t);
        return 1f - e * ((float) Math.cos(wd * t) + zeta * omega / wd * (float) Math.sin(wd * t));
    }

    public static float spring(float t, float omega) {
        if (t <= 0f) return 0f;
        return 1f - (float) (Math.exp(-omega * t) * (1f + omega * t));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** 0..1: how much of a link/arc has been drawn at lyric time t. */
    public static float linkProgress(Link l, float t) {
        if (l.dur <= 0f) return t >= l.start ? 1f : 0f;
        return clamp01((t - l.start) / l.dur);
    }

    /** Pose of one box at lyric time t. Reuse the Pose object between calls. */
    public void pose(Box b, float t, Pose out) {
        out.dx = 0f;
        out.dy = 0f;
        out.sx = 1f;
        out.sy = 1f;
        out.rotDeg = b.rotDeg;
        out.skewDeg = 0f;
        out.alpha = 1f;
        out.color = 0;
        out.rotX = 0f;
        out.rotY = 0f;
        out.z = 0f;

        if (Scene.SOLO.equals(style)) {
            float dur = Math.max(0.25f, b.wordEnd - b.wordStart);
            float age = t - b.wordStart;
            if (age < 0f || age > dur + 0.16f) {
                out.alpha = 0f;
                return;
            }
            float s = ease(t - b.start, b.omega, b.zeta);
            float sc = b.inSx + (1f - b.inSx) * s;
            if (b.emphasis) sc *= 1.08f;
            out.sx = sc;
            out.sy = sc;
            out.rotDeg = b.rotDeg + b.inRot * (1f - s);
            out.skewDeg = b.inSkew * (1f - s);
            out.alpha = clamp01(s * 2f);
            if (age > dur) {
                float k = (age - dur) / 0.16f;
                out.sx *= 1f + 0.14f * k;
                out.sy = out.sx;
                out.alpha *= Math.max(0f, 1f - k);
                out.dy = -0.12f * b.size * k;
            }
            return;
        }

        float s = ease(t - b.start, b.omega, b.zeta);
        float left = 1f - s;
        out.dx = b.inDx * left;
        out.dy = b.inDy * left;
        out.rotDeg = b.rotDeg + b.inRot * left;
        out.skewDeg = b.inSkew * left;
        out.sx = (1f + (b.inSx - 1f) * left) * b.zScale;
        out.sy = (1f + (b.inSy - 1f) * left) * b.zScale;
        out.rotX = b.inRotX * left;
        out.rotY = b.inRotY * left;
        out.z = b.zRest + b.inZ * left;
        out.alpha = clamp01(s * 1.6f);
        if (b.typed) {
            out.dy += 0.30f * b.size * left;
            out.alpha = clamp01(s * 2.2f);
        }
        if (b.track != 0f) {
            // tracking animation: letters start spread (or tight) and settle into the word
            float tr = b.track * b.trackOffset * b.size * left;
            float rad = (float) Math.toRadians(b.rotDeg);
            out.dx += tr * (float) Math.cos(rad);
            out.dy += tr * (float) Math.sin(rad);
        }
    }

    /** Styles that get faint trailing copies (motion blur) while a word is still flying in. */
    public static boolean hasTrail(String style) {
        return !Scene.SOLO.equals(style);
    }
}
