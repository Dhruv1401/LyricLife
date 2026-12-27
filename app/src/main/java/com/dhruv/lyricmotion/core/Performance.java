package com.dhruv.lyricmotion.core;

/**
 * What a letter does after it has arrived. A word that is being sung lifts off its baseline; a
 * held word swells letter by letter for as long as the note lasts, and gives light; when the note
 * ends it settles back. Between and after, letters keep a drift too small to notice as movement,
 * so the page never turns into a still image.
 *
 * Every value is a pure function of song time: scrubbing, slow motion and export show exactly what
 * playback shows. {@link #prepare} does the measuring once, when a line is laid out, so that a
 * swelling word uses the space it has and never runs into its neighbours; {@link #apply} is called
 * per letter per frame and allocates nothing.
 */
final class Performance {
    /** Lift of a sung word, em. */
    static final float LIFT = 0.05f;
    /** Largest swell of a held letter. */
    static final float SWELL = 0.12f;
    /** A word held about this long (seconds) counts as a held note. */
    static final float HELD = 0.9f;
    /** Seconds a word takes to settle back once it has been sung. */
    static final float RELEASE = 0.25f;
    /** Resting drift, px at a 1080 px wide page. */
    private static final float DRIFT = 0.95f;

    private Performance() {
    }

    // ------------------------------------------------------------------ once per layout

    /**
     * Fills in what the letters need to perform: their place in the word, a phase of their own, and
     * how far the word may grow before it would touch a neighbour or leave the page.
     *
     * @param left the page, in the coordinates of the boxes
     */
    static void prepare(StageLayout.Box[] boxes, float left, float top, float right, float bottom, float unit) {
        int words = 0;
        for (int i = 0; i < boxes.length; i++) if (i == 0 || !sameWord(boxes[i - 1], boxes[i])) words++;
        int[] from = new int[words + 1];
        int k = 0;
        for (int i = 0; i < boxes.length; i++) if (i == 0 || !sameWord(boxes[i - 1], boxes[i])) from[k++] = i;
        from[words] = boxes.length;

        float[] cx = new float[words], cy = new float[words], hw = new float[words];
        for (int w = 0; w < words; w++) {
            StageLayout.Box a = boxes[from[w]], z = boxes[from[w + 1] - 1];
            float rad = (float) Math.toRadians(a.rotDeg);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            float ax = a.cx - cos * a.tw * 0.5f, ay = a.cy - sin * a.tw * 0.5f;
            float zx = z.cx + cos * z.tw * 0.5f, zy = z.cy + sin * z.tw * 0.5f;
            cx[w] = (ax + zx) * 0.5f;
            cy[w] = (ay + zy) * 0.5f;
            hw[w] = (float) Math.hypot(zx - ax, zy - ay) * 0.5f;
        }

        for (int w = 0; w < words; w++) {
            StageLayout.Box[] letters = java.util.Arrays.copyOfRange(boxes, from[w], from[w + 1]);
            StageLayout.Box b0 = letters[0];
            float rad = (float) Math.toRadians(b0.rotDeg);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            // room to grow along the word (l, r) and upwards (u), in the word's own frame
            float r = room(cx[w] + cos * hw[w], cy[w] + sin * hw[w], cos, sin, left, top, right, bottom);
            float l = room(cx[w] - cos * hw[w], cy[w] - sin * hw[w], -cos, -sin, left, top, right, bottom);
            float u = 1e6f;
            float inkTop = b0.base - b0.inkUp;                   // relative to the word's centre line
            float inkBottom = b0.base + b0.inkDown;
            for (int o = 0; o < words; o++) {
                if (o == w) continue;
                StageLayout.Box c0 = boxes[from[o]];
                // a word that is not sung yet leaves its place free until it arrives
                float usable = c0.wordStart >= b0.wordEnd - 0.05f ? 0.95f : 0.6f;
                float dx = cx[o] - cx[w], dy = cy[o] - cy[w];
                float lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
                float dr = (float) Math.toRadians(c0.rotDeg - b0.rotDeg);
                float cd = Math.abs((float) Math.cos(dr)), sd = Math.abs((float) Math.sin(dr));
                float up = c0.inkUp - c0.base, down = c0.inkDown + c0.base;
                float ox = hw[o] * cd + Math.max(up, down) * sd;
                float top2 = ly - up * cd - hw[o] * sd, bottom2 = ly + down * cd + hw[o] * sd;
                boolean beside = top2 < inkBottom && bottom2 > inkTop;
                boolean over = Math.abs(lx) < hw[w] + ox;
                if (beside) {
                    float gap = Math.abs(lx) - hw[w] - ox;
                    if (lx > 0f) r = Math.min(r, usable * gap);
                    else l = Math.min(l, usable * gap);
                } else if (over && ly < 0f) {
                    u = Math.min(u, 0.85f * (inkTop - bottom2));
                }
            }
            r = Math.max(0f, r);
            l = Math.max(0f, l);
            u = Math.max(0f, u);
            float lift = Math.min(LIFT * b0.size, u * 0.45f);
            float byWidth = hw[w] < 1f ? 1f : (l + r) / (2f * hw[w]);
            float byHeight = b0.inkUp < 1f ? 1f : (u - lift) / b0.inkUp;
            float maxSwell = Math.min(byWidth, byHeight);
            float share = l + r < 1e-3f ? 0.5f : l / (l + r);
            for (int j = 0; j < letters.length; j++) {
                StageLayout.Box b = letters[j];
                b.word = letters;
                b.letterCount = letters.length;
                b.lx = (b.cx - cx[w]) * cos + (b.cy - cy[w]) * sin;
                b.order = letters.length < 2 ? 0f : j / (float) (letters.length - 1);
                b.lift = lift;
                b.maxSwell = maxSwell;
                b.growLeft = share;
                b.drift = DRIFT * unit;
                b.phase = ((b.wordIndex * 2.399963f) % 6.2831853f);
            }
        }
    }

    private static boolean sameWord(StageLayout.Box a, StageLayout.Box b) {
        return a.wordIndex == b.wordIndex;
    }

    /** Distance from a point to the edge of the page in the direction (dx, dy). */
    private static float room(float x, float y, float dx, float dy, float left, float top, float right, float bottom) {
        float d = 1e6f;
        if (dx > 1e-3f) d = Math.min(d, (right - x) / dx);
        if (dx < -1e-3f) d = Math.min(d, (left - x) / dx);
        if (dy > 0.2f) d = Math.min(d, (bottom - y) / dy);
        if (dy < -0.2f) d = Math.min(d, (top - y) / dy);
        return d;
    }

    // ------------------------------------------------------------------ per letter, per frame

    /** 0..1: how strongly a word held for `dur` seconds performs. Nothing for ordinary words. */
    static float held(float dur) {
        return smooth((dur - 0.72f) / 0.18f) * (0.40f + 0.60f * clamp01((dur - HELD) / 1.6f));
    }

    /** How far letter b has swollen at time t, before the limits of the page: 0..1. */
    private static float swell(StageLayout.Box b, float t, float dur) {
        // the swell travels through the word in the first part of the note, then keeps opening
        // slowly until the note ends, so a long note never stands still
        float on = 0.16f + b.order * Math.min(0.9f, 0.4f * dur);
        float x = t - b.wordStart - on;
        if (x <= 0f) return 0f;
        float rest = Math.max(0.2f, dur - on);
        return 0.66f * StageLayout.spring(x, 5f) + 0.34f * clamp01(x / rest);
    }

    /** Adds the performance of letter b at song time t to its pose. amount is Look.sing. */
    static void apply(StageLayout.Box b, float t, StageLayout.Pose p, float amount) {
        p.glow = 0f;
        if (amount <= 0f || b.word == null) return;
        float lx = 0f, ly = 0f;
        float dur = Math.max(0.05f, b.wordEnd - b.wordStart);
        float since = t - b.wordStart;
        if (since > 0f && t < b.wordEnd + RELEASE) {
            float rel = 1f - smooth((t - b.wordEnd) / RELEASE);
            // slow and nearly critical; a short word answers faster or it would be over before it moved
            float up = StageLayout.ease(since, Math.max(6f, 2.8f / dur), 0.93f) * rel;
            ly -= b.lift * Math.min(1.4f, amount) * up;
            // dark type on a filled bar gives no light, it would only look dirty
            if (!b.onBar) p.glow = clamp01(amount) * smooth((dur - 0.35f) / 2.2f) * up;
            float h = held(dur);
            if (h > 0f) {
                float full = Math.min(b.maxSwell, SWELL * amount) * h * rel;
                float mine = full * swell(b, t, dur);
                // the letters keep their spacing: each one is moved by the growth of the others
                float before = 0f, total = 0f;
                for (int i = 0; i < b.word.length; i++) {
                    StageLayout.Box q = b.word[i];
                    float g = q.tw * (q == b ? mine : full * swell(q, t, dur));
                    total += g;
                    if (q.letterIndex < b.letterIndex) before += g;
                }
                lx += before + b.tw * mine * 0.5f - total * b.growLeft;
                ly -= b.base * mine * p.sy;                     // grow from the baseline, not the middle
                p.sx *= 1f + mine;
                p.sy *= 1f + mine;
            }
        }
        if (b.act != 0) WordActs.apply(b, t, p, amount);
        if (lx != 0f || ly != 0f) {
            float rad = (float) Math.toRadians(b.rotDeg);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            p.dx += lx * cos - ly * sin;
            p.dy += lx * sin + ly * cos;
        }
        float a = b.drift * Math.min(1.3f, amount);
        p.dx += a * (0.80f * (float) Math.sin(1.9f * t + b.phase) + 0.45f * (float) Math.sin(3.1f * t + 2.3f * b.phase));
        p.dy += a * (1.00f * (float) Math.sin(2.3f * t + 1.7f * b.phase) + 0.40f * (float) Math.sin(3.7f * t + 0.7f * b.phase));
    }

    static float smooth(float x) {
        float c = clamp01(x);
        return c * c * (3f - 2f * c);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
