package com.dhruv.lyricmotion.core;

/**
 * The infinite canvas of the v3 Auto mode. Lines are not replaced when the next one starts:
 * each line gets its own place on a canvas that has no edges, and the camera travels to it —
 * down, right, left or (now and then) up — while the lines already sung stay where they are,
 * dimmed. The style of each line is picked per line (drift / angle / scatter / solo) by
 * {@link Scene#chooseV3}.
 */
public final class InfiniteRun {

    public static final class Placed {
        public StageLayout layout;
        public float ox, oy;   // world position of this line's frame = the camera target for it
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
        Placed[] out = new Placed[src.length];
        Rng r = new Rng(songSeed ^ 0x1b873593);
        for (int i = 0; i < src.length; i++) {
            Scene sc = Scene.chooseV3(src[i], songSeed, vibe);
            StageLayout lay = StageLayout.build(sc.template, src[i], w, h, songSeed ^ LyricParser.hash(src[i].text), pal, m, vibe);
            Placed p = new Placed();
            p.layout = lay;
            if (i == 0) {
                p.ox = 0f;
                p.oy = 0f;
            } else {
                Placed prev = out[i - 1];
                float bestX = prev.ox, bestY = prev.oy + 0.72f * h;
                boolean found = false;
                int[] order = directionOrder(r);
                for (int k = 0; k < 4 && !found; k++) {
                    int d = order[k];
                    float nx = prev.ox + DIRS[d][0] * 0.70f * w + (r.next() - 0.5f) * 0.04f * w;
                    float ny = prev.oy + DIRS[d][1] * 0.72f * h + (r.next() - 0.5f) * 0.04f * h;
                    if (!overlaps(out, i, nx, ny, w, h)) {
                        bestX = nx;
                        bestY = ny;
                        found = true;
                    }
                }
                p.ox = bestX;
                p.oy = bestY;
            }
            out[i] = p;
        }
        return new InfiniteRun(out, w, h);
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

    /** A new frame must not sit on top of a frame that was already used. */
    private static boolean overlaps(Placed[] out, int count, float ox, float oy, float w, float h) {
        for (int j = 0; j < count; j++) {
            if (Math.abs(out[j].ox - ox) < 0.66f * w && Math.abs(out[j].oy - oy) < 0.66f * h) return true;
        }
        return false;
    }
}
