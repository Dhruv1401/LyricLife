package com.dhruv.lyricmotion.core;

/**
 * The infinite canvas of the v3 Auto mode. Lines are not replaced when the next one starts:
 * each line gets its own place on a canvas that has no edges, and the camera travels to it —
 * down, right, left or (now and then) up — while the lines already sung stay where they are,
 * dimmed. The style of each line is picked per line (drift / angle / scatter / solo) by
 * {@link Scene#chooseV3}. A line is placed by what is on it, not by its frame, so a tall block
 * never lands on the words of an earlier one.
 */
public final class InfiniteRun {

    public static final class Placed {
        public StageLayout layout;
        public float ox, oy;   // world position of this line's frame = the camera target for it
        /** what the line covers, relative to its frame */
        float left, top, right, bottom;
    }

    public final Placed[] lines;
    public final float w, h;

    // ------------------------------------------------------------------ camera curves

    /** Frame gain for the travelling camera: a whip when far from the target, a soft settle when close. */
    public static float camK(float dt, float dist, float size) {
        float far = Math.min(1f, dist / Math.max(1f, size * 0.55f));
        float rate = 5.0f + 12.0f * far * far;      // ~5/s settling, ~17/s mid-whip
        return 1f - (float) Math.exp(-dt * rate);
    }

    /** Camera tilt while travelling (degrees): leans into a horizontal move, never past ±3°, zero at rest. */
    public static float camTiltDeg(float vxPerSec, float size) {
        return Math.max(-3f, Math.min(3f, vxPerSec / Math.max(1f, size * 2.4f)));
    }

    /** Zoom punch (1.00 → 1.035 → 1.00) on beat hits and hero words. */
    public static float punchScale(float punch) {
        return 1f + 0.035f * Math.max(0f, Math.min(1f, punch));
    }

    /** How fast a punch dies away (per second). */
    public static float punchDecay(float dt) {
        return (float) Math.exp(-dt * 6.5f);
    }

    private InfiniteRun(Placed[] lines, float w, float h) {
        this.lines = lines;
        this.w = w;
        this.h = h;
    }

    /** Top-left of the screen in world coordinates when line i is being sung. */
    public float camX(int i) {
        return lines[i].ox;
    }

    public float camY(int i) {
        return lines[i].oy;
    }

    // direction vectors: 0 down, 1 right, 2 left, 3 up
    private static final float[][] DIRS = {{0f, 1f}, {1f, 0f}, {-1f, 0f}, {0f, -1f}};

    public static InfiniteRun build(LyricLine[] src, float w, float h, int songSeed, Palette pal, TextMeasurer m, Vibe vibe) {
        return build(src, w, h, songSeed, pal, m, vibe, new Look());
    }

    public static InfiniteRun build(LyricLine[] src, float w, float h, int songSeed, Palette pal, TextMeasurer m, Vibe vibe, Look look) {
        Placed[] out = new Placed[src.length];
        Rng r = new Rng(songSeed ^ 0x1b873593);
        for (int i = 0; i < src.length; i++) {
            Scene sc = Scene.chooseV3(src[i], songSeed, vibe);
            Placed p = new Placed();
            p.layout = StageLayout.build(sc.template, src[i], w, h, songSeed ^ LyricParser.hash(src[i].text), pal, m, vibe, look);
            measure(p, w, h);
            if (i > 0) place(out, i, p, r, w, h);
            out[i] = p;
        }
        return new InfiniteRun(out, w, h);
    }

    /** Finds a free place next to the line before: the first direction with room, else below everything. */
    private static void place(Placed[] out, int i, Placed p, Rng r, float w, float h) {
        Placed prev = out[i - 1];
        float gapX = 0.06f * w, gapY = 0.05f * h;
        for (int d : directionOrder(r)) {
            // at least most of a screen, further when either line is large
            float dx = 0f, dy = 0f;
            if (d == 0) dy = Math.max(0.72f * h, prev.bottom - p.top + gapY);
            else if (d == 3) dy = -Math.max(0.72f * h, p.bottom - prev.top + gapY);
            else if (d == 1) dx = Math.max(0.70f * w, prev.right - p.left + gapX);
            else dx = -Math.max(0.70f * w, p.right - prev.left + gapX);
            // a little off the grid, always away from the line before
            float along = r.next() * 0.03f, across = (r.next() - 0.5f) * 0.04f;
            p.ox = prev.ox + dx + (dx != 0f ? Math.signum(dx) * along : across) * w;
            p.oy = prev.oy + dy + (dy != 0f ? Math.signum(dy) * along : across) * h;
            if (!overlaps(out, i, p, w, h)) return;
        }
        float below = -1e9f;
        for (int j = 0; j < i; j++) below = Math.max(below, Math.max(out[j].oy + out[j].bottom - p.top + gapY, out[j].oy + 0.72f * h));
        p.ox = prev.ox;
        p.oy = below;
    }

    private static void measure(Placed p, float w, float h) {
        p.left = p.top = 1e9f;
        p.right = p.bottom = -1e9f;
        for (StageLayout.Box b : p.layout.boxes) {
            float rad = (float) Math.toRadians(b.rotDeg);
            float cos = Math.abs((float) Math.cos(rad)), sin = Math.abs((float) Math.sin(rad));
            float half = Math.max(b.inkUp - b.base, b.inkDown + b.base);
            float hx = b.tw * 0.5f * cos + half * sin, hy = b.tw * 0.5f * sin + half * cos;
            p.left = Math.min(p.left, b.cx - hx);
            p.right = Math.max(p.right, b.cx + hx);
            p.top = Math.min(p.top, b.cy - hy);
            p.bottom = Math.max(p.bottom, b.cy + hy);
        }
        if (p.layout.boxes.length == 0) {
            p.left = p.right = w * 0.5f;
            p.top = p.bottom = h * 0.5f;
        }
        if (p.layout.soloMiniSize > 0f) p.bottom = Math.max(p.bottom, p.layout.soloMiniY + p.layout.soloMiniSize);
    }

    /** Down usually comes first, then a side, and "up" rarely. Seeded. */
    private static int[] directionOrder(Rng r) {
        float[] key = new float[4];
        key[0] = r.next() * 0.90f;  // down
        key[1] = r.next() * 0.95f;  // right
        key[2] = r.next() * 0.95f;  // left
        key[3] = r.next() * 0.45f;  // up
        Integer[] idx = {0, 1, 2, 3};
        java.util.Arrays.sort(idx, (a, b) -> Float.compare(key[a], key[b]));
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) out[i] = idx[i];
        return out;
    }

    /** Would this line land on one that is already there: on its words, or on most of its frame? */
    private static boolean overlaps(Placed[] out, int count, Placed p, float w, float h) {
        float airX = 0.03f * w, airY = 0.025f * h;
        for (int j = 0; j < count; j++) {
            Placed q = out[j];
            float dx = p.ox - q.ox, dy = p.oy - q.oy;
            if (Math.abs(dx) < 0.66f * w && Math.abs(dy) < 0.66f * h) return true;
            if (dx + p.left < q.right + airX && dx + p.right > q.left - airX
                    && dy + p.top < q.bottom + airY && dy + p.bottom > q.top - airY) return true;
        }
        return false;
    }
}
