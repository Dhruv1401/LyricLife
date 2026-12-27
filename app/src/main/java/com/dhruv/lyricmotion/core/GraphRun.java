package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Graph mode: one continuous lyric vine. Each line is a small tree - the meaningful words
 * ("heart", "belongs", "you") form the trunk, joined by curves in reading order, and the small
 * words ("my", "to", "the") are leaves hanging off the word they belong to. Each new line grows
 * out of the previous line's last trunk word, so the whole song is one drawing; the camera
 * follows the current line and earlier lines linger above, dimmed.
 *
 * Every width is measured in the face the word is drawn in, so words sit a real word space apart.
 * Look.links = false leaves the words standing where the vine put them, without curves or dots.
 *
 * Ported from LyricalStudio's Graph / GraphStream (MIT).
 */
public final class GraphRun {

    private static final String[] SMALL = {
            "a", "an", "the", "to", "of", "in", "on", "at", "by", "for", "from", "with", "into", "onto",
            "my", "your", "his", "her", "our", "their", "its", "and", "or", "but", "so", "as", "if",
            "is", "am", "are", "was", "be", "been", "i", "i'm", "it", "it's", "me", "we", "you're", "that",
            "this", "just", "all", "up", "out",
            "ka", "ki", "ke", "ko", "se", "hai", "hain", "ne", "na", "bhi", "toh"
    };

    /** One line of the vine, in world coordinates. */
    public static final class Placed {
        public int wordCount;          // words in the line (boxes are the letters of those words)
        public float[] wordStart;      // per-word start time (the node dot appears with the word)
        public StageLayout.Box[] boxes;
        public StageLayout.Link[] links;
        public float[] nodeX, nodeY, nodeR;
        public float l, t, r, b;
        public float cx, cy;
    }

    public final Placed[] lines;
    public final float w, h;

    private GraphRun(Placed[] lines, float w, float h) {
        this.lines = lines;
        this.w = w;
        this.h = h;
    }

    /**
     * Screen position (top-left of the view) for line i: the line is kept fully on screen,
     * and when it can, the camera also shares the width with the line above it.
     */
    public float camX(int i) {
        Placed p = lines[i];
        float lo = p.r - w * 0.97f;
        float hi = p.l - w * 0.03f;
        if (lo > hi) return p.cx - w * 0.5f; // wider than the screen: just centre it
        float want = p.cx - w * 0.5f;
        if (i > 0) want = (p.cx + lines[i - 1].cx) * 0.5f - w * 0.5f;
        return Math.max(lo, Math.min(hi, want));
    }

    public float camY(int i) {
        return lines[i].cy - h * 0.54f;
    }

    // ------------------------------------------------------------------ build

    public static GraphRun build(LyricLine[] src, float w, float h, int songSeed, Palette pal, TextMeasurer m, Vibe vibe) {
        return build(src, w, h, songSeed, pal, m, vibe, new Look());
    }

    public static GraphRun build(LyricLine[] src, float w, float h, int songSeed, Palette pal, TextMeasurer m, Vibe vibe, Look look) {
        if (vibe == null) vibe = Vibe.V2;
        if (look == null) look = new Look();
        boolean tall = h > 1.2f * w;
        float W = w * 0.90f;
        float H = h * (tall ? 0.56f : 0.58f);
        Typeset ty = new Typeset(m, look.spacing);
        float omega = 15f * (0.72f + 0.50f * vibe.energy);
        Placed[] out = new Placed[src.length];
        for (int k = 0; k < src.length; k++) {
            LyricLine line = StageLayout.cased(src[k], look.textCase);
            int seed = songSeed ^ LyricParser.hash(src[k].text);
            Tree tr = fitTree(line, W, H, seed, ty, look, tall, vibe.typeScale);
            float s = tr.s;
            int n = line.words.length;

            float ox = 0f, oy = 0f;
            if (k > 0) {
                Placed prev = out[k - 1];
                Rng r = new Rng(seed ^ 0x9e3779b9);
                float bw = (tr.r - tr.l) * s;
                float prevMid = (prev.l + prev.r) * 0.5f;
                // the vine drifts sideways but each line stays inside the screen's width,
                // so on a phone nothing is ever cut off at the sides
                float shift = (r.next() < 0.5f ? -1f : 1f) * W * (0.04f + r.next() * 0.16f);
                float lx = Math.min(w * 0.97f - bw, Math.max(w * 0.03f, prevMid + shift - bw * 0.5f));
                lx = Math.max(w * 0.03f, Math.min(w * 0.97f - bw, lx));
                float gap = H * 0.05f * (0.6f + r.next());
                float top = prev.b + gap;
                ox = lx - tr.l * s;
                oy = top - tr.t * s;
            }

            Placed p = new Placed();
            p.wordCount = n;
            p.wordStart = new float[n];
            for (int wi = 0; wi < n; wi++) p.wordStart[wi] = line.words[wi].start;
            p.nodeX = new float[n];
            p.nodeY = new float[n];
            p.nodeR = new float[n];
            int[] colors = StageLayout.colorsFor(line, seed, pal, vibe);
            int accentIdx = ((seed >>> 3) % 3 + 3) % 3;
            int edge = Palette.vivid(pal.accents[accentIdx], 0.72f, 0.88f);
            float u = Math.min(w, h);
            List<StageLayout.Box> boxes = new ArrayList<>();

            for (int i = 0; i < n; i++) {
                float nx = ox + tr.x[i] * s;
                float ny = oy + tr.y[i] * s;
                float size = tr.font[i] * s;
                int fontRole = tr.leaf[i] ? 1 : 0;
                float tw = ty.width(line.words[i].text, size, fontRole);
                float[] ink = ty.ink(line.words[i].text, fontRole);
                float up = ink[0] * size, down = ink[1] * size, base = ty.baseline(fontRole) * size;
                p.nodeX[i] = nx;
                p.nodeY[i] = ny;
                p.nodeR[i] = look.links ? (tr.leaf[i] ? 0.0036f : 0.0062f) * u * s : 0f;

                float wordCx, wordCy;
                int color;
                if (tr.leaf[i]) {
                    wordCx = nx + 0.008f * W * s + tw * 0.5f;
                    wordCy = ny + 0.004f * W * s + (0.14f + ty.cap(1)) * size - base;
                    color = Palette.withAlpha(colors[i] & 0xFFFFFF, 0.82f);
                } else {
                    wordCx = nx + 0.010f * W * s + tw * 0.5f;
                    wordCy = ny - 0.010f * W * s - 0.16f * size - base;
                    color = colors[i];
                }
                boolean hl = !tr.leaf[i] && colors[i] != 0xFFFFFFFF && (colors[i] >>> 24) == 0xFF;

                // one box per letter: the word is typed out along its baseline
                LyricWord word = line.words[i];
                String[] letters = LyricParser.splitLetters(word.text);
                StringBuilder prefix = new StringBuilder();
                float dur = Math.max(0.16f, word.end - word.start);
                float stagger = Math.min(0.05f, Math.max(0.028f, dur * 0.55f / Math.max(1, letters.length)));
                if (letters.length > 1) stagger = Math.min(stagger, dur * 0.72f / (letters.length - 1));
                float left = wordCx - tw * 0.5f;
                for (int j = 0; j < letters.length; j++) {
                    String before = prefix.toString();
                    prefix.append(letters[j]);
                    float a = before.isEmpty() ? 0f : m.width(before, size, fontRole);
                    float b2 = m.width(prefix.toString(), size, fontRole);
                    StageLayout.Box b = new StageLayout.Box();
                    b.text = letters[j];
                    b.wordIndex = i;
                    b.letterIndex = j;
                    b.size = size;
                    b.tw = Math.max(1f, b2 - a);
                    b.cx = left + (a + b2) * 0.5f;
                    b.cy = wordCy;
                    b.color = color;
                    b.highlight = hl;
                    b.start = word.start + j * stagger;
                    b.wordStart = word.start;
                    b.wordEnd = word.end;
                    b.emphasis = word.emphasis;
                    b.z = tr.leaf[i] ? 0.3f : 1f;
                    b.fontRole = fontRole;
                    b.typed = true;
                    b.base = base;
                    b.inkUp = up;
                    b.inkDown = down;
                    b.rise = 0.30f * look.motion;
                    b.inSx = 1f - 0.12f * Math.min(1f, look.motion);
                    b.omega = omega * (0.8f + 0.2f * look.motion);
                    boxes.add(b);
                }
            }
            p.boxes = boxes.toArray(new StageLayout.Box[0]);

            // links: trunk chain, bridge from the previous line, leaves to their parent
            List<StageLayout.Link> links = new ArrayList<>();
            float lineW = Math.max(1.6f, 0.0022f * u * s);
            float leafW = Math.max(1.1f, 0.0013f * u * s);
            for (int i = 0; i < n; i++) {
                if (tr.leaf[i]) {
                    int par = tr.parent[i];
                    StageLayout.Link lk = new StageLayout.Link();
                    float ax = p.nodeX[i], ay = p.nodeY[i], bx = p.nodeX[par], by = p.nodeY[par];
                    lk.curve = Curve.cubic(ax, ay, ax + (bx - ax) * 0.35f, ay + (by - ay) * 0.35f,
                            ax + (bx - ax) * 0.7f, ay + (by - ay) * 0.7f, bx, by);
                    lk.start = line.words[i].start - 0.05f;
                    lk.dur = 0.42f;
                    lk.color = 0xFFFFFFFF;
                    lk.width = leafW;
                    lk.alpha = 0.5f;
                    lk.wordIndex = i;
                    links.add(lk);
                    continue;
                }
                int prev = -1;
                for (int j = i - 1; j >= 0; j--) if (!tr.leaf[j]) { prev = j; break; }
                float ax, ay, bx = p.nodeX[i], by = p.nodeY[i];
                float startT;
                if (prev >= 0) {
                    ax = p.nodeX[prev];
                    ay = p.nodeY[prev];
                    startT = line.words[i].start - 0.06f;
                } else if (k > 0 && out[k - 1] != null) {
                    // bridge: grow out of the previous line's last trunk word
                    Placed pp = out[k - 1];
                    int lastTrunkWord = -1;
                    for (int j = pp.boxes.length - 1; j >= 0; j--) {
                        if (pp.boxes[j].z >= 0.9f) { lastTrunkWord = pp.boxes[j].wordIndex; break; }
                    }
                    if (lastTrunkWord < 0) lastTrunkWord = pp.wordCount - 1;
                    ax = pp.nodeX[lastTrunkWord];
                    ay = pp.nodeY[lastTrunkWord];
                    startT = line.start - 0.12f;
                } else {
                    ax = bx - W * 0.10f;
                    ay = by;
                    startT = line.words[i].start - 0.10f;
                }
                StageLayout.Link lk = new StageLayout.Link();
                lk.curve = trunkPath(ax, ay, bx, by, W);
                lk.start = startT;
                lk.dur = prev >= 0 ? 0.52f : 0.62f;
                lk.color = edge;
                lk.width = lineW;
                lk.alpha = 0.95f;
                lk.wordIndex = i;
                links.add(lk);
            }
            p.links = look.links ? links.toArray(new StageLayout.Link[0]) : new StageLayout.Link[0];

            p.l = ox + tr.l * s;
            p.t = oy + tr.t * s;
            p.r = ox + tr.r * s;
            p.b = oy + tr.b * s;
            p.cx = (p.l + p.r) * 0.5f;
            p.cy = (p.t + p.b) * 0.5f;
            Performance.prepare(p.boxes, p.l - 0.02f * w, p.t - 0.04f * h, p.r + 0.02f * w, p.b + 0.04f * h, u / 1080f);
            out[k] = p;
        }
        return new GraphRun(out, w, h);
    }

    /** The reference trunk path: a sideways branch when wrapping to a new row, else a flat S. */
    private static Curve trunkPath(float ax, float ay, float bx, float by, float W) {
        if (by - ay > Math.abs(bx - ax) * 0.2f && bx < ax) {
            float midY = (ay + by) * 0.5f;
            float swing = 0.07f * W;
            return Curve.cubic(ax, ay, ax + swing, midY, bx - swing, midY, bx, by);
        }
        float dx = (bx - ax) * 0.5f;
        return Curve.cubic(ax, ay, ax + dx, ay, bx - dx, by, bx, by);
    }

    // ------------------------------------------------------------------ tree layout

    private static final class Tree {
        float[] x, y, font;
        /** measured width of each word */
        float[] wide;
        boolean[] leaf;
        int[] parent;
        float l, t, r, b, s;
        int rows;
    }

    private static boolean isLeaf(LyricLine line, int i) {
        LyricWord[] words = line.words;
        if (words[i].emphasis || i == words.length - 1) return false;
        String t = clean(words[i].text);
        if (isSmallWord(t)) return true;
        if (t.length() <= 2 && t.matches("[a-z']+")) return true;
        return false;
    }

    private static boolean isSmallWord(String t) {
        for (String s : SMALL) if (s.equals(t)) return true;
        return false;
    }

    private static String clean(String t) {
        StringBuilder sb = new StringBuilder();
        String low = t.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (Character.isLetter(c) || c == '\'') sb.append(c);
        }
        return sb.toString();
    }

    private static Tree layout(LyricLine line, float W, int seed, float rowWidth, Typeset ty, Look look, float trunkFont) {
        LyricWord[] words = line.words;
        int n = words.length;
        Rng wander = new Rng(seed ^ 0x2545f491);
        float ampScale = 0.55f + wander.next() * 0.45f;
        float walk = (wander.next() * 2f - 1f) * 0.8f;
        float leafFont = trunkFont * 0.46f;
        float amp = trunkFont * 0.55f * look.spread;
        float pad = 0.008f * W;
        float pad2 = 0.010f * W;
        // words of a row stand on their own nodes, so a little more than a word space apart
        float gap = trunkFont * (0.30f * look.spread + ty.space(0) * look.spacing);
        float leafGap = leafFont * (0.45f + ty.space(1) * look.spacing);

        Tree tr = new Tree();
        tr.x = new float[n];
        tr.y = new float[n];
        tr.font = new float[n];
        tr.wide = new float[n];
        tr.leaf = new boolean[n];
        tr.parent = new int[n];

        boolean anyTrunk = false, hanging = false;
        for (int i = 0; i < n; i++) {
            tr.leaf[i] = isLeaf(line, i);
            if (!tr.leaf[i]) anyTrunk = true;
        }
        if (!anyTrunk) for (int i = 0; i < n; i++) tr.leaf[i] = false;

        for (int i = 0; i < n; i++) {
            if (!tr.leaf[i]) {
                tr.parent[i] = i;
                continue;
            }
            tr.parent[i] = i;
            for (int j = i + 1; j < n; j++) if (!tr.leaf[j]) { tr.parent[i] = j; break; }
            if (tr.parent[i] == i) for (int j = i - 1; j >= 0; j--) if (!tr.leaf[j]) { tr.parent[i] = j; break; }
        }
        for (int i = 0; i < n; i++) {
            tr.font[i] = tr.leaf[i] ? leafFont : (words[i].emphasis ? trunkFont * 1.2f : trunkFont);
            tr.wide[i] = ty.em(words[i].text, tr.leaf[i] ? 1 : 0) * tr.font[i];
            hanging |= tr.leaf[i];
        }
        // a row takes its words, the leaves under it when there are any, and how far it wanders
        float leaves = hanging ? trunkFont * 0.55f + leafFont * 2.5f : trunkFont * 0.40f;
        float rowStep = 2f * amp * ampScale + leaves + trunkFont * 1.30f + 0.012f * W;

        float curX = 0f;
        int row = 0, k = 0, inRow = 0, prevTrunk = -1;
        for (int i = 0; i < n; i++) {
            if (tr.leaf[i]) continue;
            float lw = leavesWidthOf(tr, i, leafGap);
            if (prevTrunk < 0) curX = lw;
            else {
                float prevWidth = tr.wide[prevTrunk] + pad2;
                float g = gap * (0.8f + wander.next() * 0.9f);
                float next = curX + Math.max(prevWidth + g, lw + g);
                if (inRow > 0 && next + tr.wide[i] + pad2 > rowWidth) {
                    row++;
                    inRow = 0;
                    curX = lw;
                } else curX = next;
            }
            tr.x[i] = curX;
            if (k > 0) walk = Math.max(-1f, Math.min(1f, walk + (wander.next() * 2f - 1f) * 1.1f));
            tr.y[i] = row * rowStep + amp * ampScale * walk;
            prevTrunk = i;
            k++;
            inRow++;
        }

        for (int i = 0; i < n; i++) {
            if (!tr.leaf[i]) continue;
            int p = tr.parent[i];
            float dx = 0f;
            for (int q = n - 1; q >= i; q--) {
                if (tr.leaf[q] && tr.parent[q] == p) dx += tr.wide[q] + leafGap;
            }
            int order = 0;
            for (int q = 0; q < i; q++) if (tr.leaf[q] && tr.parent[q] == p) order++;
            tr.x[i] = tr.x[p] - dx;
            tr.y[i] = tr.y[p] + trunkFont * 0.55f + (order % 2) * leafFont * 1.3f;
        }

        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float lw = tr.wide[i];
            float nx = tr.x[i], ny = tr.y[i], f = tr.font[i];
            l = Math.min(l, nx - pad);
            t = Math.min(t, ny - pad);
            r = Math.max(r, nx + pad);
            b = Math.max(b, ny + pad);
            if (tr.leaf[i]) {
                l = Math.min(l, nx + pad);
                t = Math.min(t, ny + pad * 0.5f);
                r = Math.max(r, nx + pad + lw);
                b = Math.max(b, ny + pad * 0.5f + f * 1.12f);
            } else {
                l = Math.min(l, nx + pad2);
                t = Math.min(t, ny - pad2 - f * 1.10f);
                r = Math.max(r, nx + pad2 + lw);
                b = Math.max(b, ny - pad2);
            }
        }
        tr.l = l;
        tr.t = t;
        tr.r = r;
        tr.b = b;
        tr.rows = row + 1;
        return tr;
    }

    private static float leavesWidthOf(Tree tr, int i, float leafGap) {
        float sum = 0f;
        for (int j = 0; j < tr.leaf.length; j++) if (tr.leaf[j] && tr.parent[j] == i) sum += tr.wide[j] + leafGap;
        return sum;
    }

    /** Try one row, then progressively more wrapping; keep the scale that shows the biggest type. */
    private static Tree fitTree(LyricLine line, float W, float H, int seed, Typeset ty, Look look, boolean tall, float typeScale) {
        float[] factors = {Float.POSITIVE_INFINITY, 2.2f, 1.7f, 1.35f, 1.05f, 0.8f};
        float font = (tall ? 0.15f * W : 0.25f * H) * Math.max(1f, typeScale);
        Tree best = null;
        for (float f : factors) {
            float rowWidth = Float.isInfinite(f) ? W * 1000f : W * f;
            Tree tr = layout(line, W, seed, rowWidth, ty, look, font);
            float s = Math.min(1f, Math.min(W / Math.max(1f, tr.r - tr.l), H / Math.max(1f, tr.b - tr.t)));
            if (best == null || s > best.s + 0.02f || (Math.abs(s - best.s) <= 0.02f && tr.rows < best.rows)) {
                tr.s = s;
                best = tr;
            }
        }
        // a smaller type size makes the finished drawing smaller, instead of being fitted away
        best.s *= Math.min(1f, typeScale);
        return best;
    }

    // ------------------------------------------------------------------ motion

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** How a graph word arrives: it rises out of its node. (Its speed was set when it was built.) */
    public static void pose(StageLayout.Box b, float t, StageLayout.Pose out, float energy) {
        out.dx = 0f;
        out.dy = 0f;
        out.rotDeg = 0f;
        out.skewDeg = 0f;
        out.color = 0;
        out.glow = 0f;
        float s = StageLayout.spring(t - b.start, b.omega);
        float left = 1f - s;
        out.dy = b.rise * b.size * left;
        out.sx = 1f + (b.inSx - 1f) * left;
        out.sy = out.sx;
        out.alpha = clamp01(s * 1.9f);
    }

    /** What a word does while it is sung, on top of {@link #pose}; the same performance as every other mode. */
    public static void perform(StageLayout.Box b, float t, StageLayout.Pose out, float amount) {
        Performance.apply(b, t, out, amount);
    }
}
