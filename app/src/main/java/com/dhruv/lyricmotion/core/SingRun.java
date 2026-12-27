package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Sing mode: the lyrics as a page you can sing from. The current line is large and wrapped to the
 * width; the next lines wait below it, dimmed; the line just sung fades away above. The page
 * scrolls from line to line on a soft spring, and a word fills with light from left to right for as
 * long as it is sung.
 *
 * All text has one size for the whole song (a line with a very long word is set smaller), so the
 * eye never has to look for the next line. Upright pages are set flush left, wide ones centred; the
 * second voice of a duet is set flush right.
 *
 * World coordinates: x is the stage's own x, y runs down the page. Everything is a pure function of
 * song time. A view asks once per frame for {@link #index} and {@link #scroll}, draws the lines from
 * {@link #first} to {@link #last}, and for each letter takes its place and opacity from {@link #pose}
 * and the reach of the light from {@link #edge}.
 */
public final class SingRun {
    /** Width of the soft edge of the light, em. */
    public static final float SOFT = 0.55f;
    /** Seconds before a line is sung at which the page starts to move to it. */
    private static final float AHEAD = 0.35f;
    /** Seconds after which a scroll has come to rest. */
    private static final float SETTLED = 1.6f;

    public static final class Placed {
        public StageLayout.Box[] boxes;
        /** the ink of the line on the page, and the point the page brings to the middle of the stage */
        public float top, bottom, cy;
        /** x the line shrinks towards when it is not the current one */
        public float anchorX;
        /** when the page starts to move to this line, and how fast */
        float from, omega;
    }

    public final Placed[] lines;
    public final float w, h;
    /** stage y the current line is centred on */
    public final float focusY;
    private final float fadeTop, fadeBottom;
    /** where the page rests before the first line */
    private final float startY;
    private final float shrink;

    private SingRun(Placed[] lines, float w, float h, float focusY, float fadeTop, float fadeBottom, float startY, float shrink) {
        this.lines = lines;
        this.w = w;
        this.h = h;
        this.focusY = focusY;
        this.fadeTop = fadeTop;
        this.fadeBottom = fadeBottom;
        this.startY = startY;
        this.shrink = shrink;
    }

    // ------------------------------------------------------------------ build

    public static SingRun build(LyricLine[] src, float w, float h, int songSeed, Palette pal, TextMeasurer m, Vibe vibe, Look look) {
        if (vibe == null) vibe = Vibe.V2;
        if (look == null) look = new Look();
        boolean tall = h > 1.2f * w;
        Typeset ty = new Typeset(m, look.spacing);
        float margin = (tall ? 0.065f : 0.10f) * w;
        float left = margin, right = w - margin;
        float size = songSize(src, ty, right - left, tall ? 0.165f * w : 0.165f * h, tall ? 3f : 5.5f) * vibe.typeScale;

        Placed[] out = new Placed[src.length];
        float y = 0f;
        for (int k = 0; k < src.length; k++) {
            LyricLine line = StageLayout.cased(src[k], look.textCase);
            Placed p = new Placed();
            if (line.words == null || line.words.length == 0) {
                p.boxes = new StageLayout.Box[0];
                p.top = p.bottom = p.cy = y;
                p.anchorX = left;
            } else {
                int[] colors = StageLayout.colorsFor(line, songSeed ^ LyricParser.hash(src[k].text), pal, vibe);
                setLine(p, line, colors, ty, y, left, right, (tall ? 0.52f : 0.62f) * h, size, tall);
                y = p.bottom + 0.62f * ty.cap(0) * size;
                if (LyricParser.isRightToLeft(src[k].text)) {       // read from the right, along the other edge
                    p.anchorX = w - p.anchorX;
                    for (StageLayout.Box b : p.boxes) b.cx = w - b.cx;
                }
                Performance.prepare(p.boxes, 0.012f * w, p.top - 0.2f * h, 0.988f * w, p.bottom + 0.2f * h, Math.min(w, h) / 1080f);
            }
            out[k] = p;
        }
        for (int k = 0; k < src.length; k++) {
            float at = src[k].start - AHEAD;
            if (k > 0) {
                LyricWord[] before = src[k - 1].words;
                // the last word of the line before is sung to its end, unless the lines overlap
                if (before != null && before.length > 0) at = Math.max(at, before[before.length - 1].end - 0.05f);
                at = Math.max(at, out[k - 1].from);
            }
            out[k].from = Math.min(at, src[k].start);
            if (k > 0) out[k].from = Math.max(out[k].from, out[k - 1].from);
        }
        for (int k = 0; k < src.length; k++) {
            float stay = k + 1 < src.length ? out[k + 1].from - out[k].from : 4f;
            // short lines need a quicker page, long ones a calmer one
            out[k].omega = Math.max(7.5f, Math.min(15f, 9f / Math.max(0.3f, stay))) * (0.75f + 0.25f * look.motion);
        }
        float start = src.length == 0 ? 0f : out[0].cy - 0.22f * h;
        return new SingRun(out, w, h, (tall ? 0.42f : 0.44f) * h, (tall ? 0.09f : 0.05f) * h, (tall ? 0.84f : 0.90f) * h,
                start, 0.06f * Math.min(1.3f, look.motion));
    }

    /** One size for the song: about `perRow` average words to a row, never above `most`. */
    private static float songSize(LyricLine[] src, Typeset ty, float width, float most, float perRow) {
        float em = 0f;
        int n = 0;
        for (LyricLine line : src) {
            if (line.words == null) continue;
            for (LyricWord word : line.words) em += ty.em(word.text, 0) + ty.gapEm(0, false);
            n += line.words.length;
        }
        return n == 0 ? most : Math.min(most, width / (perRow * em / n));
    }

    private static void setLine(Placed p, LyricLine line, int[] colors, Typeset ty, float y, float left, float right,
                                float maxH, float size, boolean tall) {
        int n = line.words.length;
        int[] role = new int[n];
        float[] weight = new float[n];
        java.util.Arrays.fill(role, line.backing ? 1 : 0);
        java.util.Arrays.fill(weight, 1f);
        int[] rank = StageLayout.ranks(line);
        int hero = 0;
        for (int i = 0; i < n; i++) if (rank[i] == 0) hero = i;
        Typeset.Words s = new Typeset.Words(line, role, weight, hero, ty);
        if (line.backing) size *= 0.72f;
        float width = right - left;
        for (int i = 0; i < n; i++) size = Math.min(size, width / s.em[i]);

        float up = ty.cap(role[0]), down = 0.2f;
        for (int i = 0; i < n; i++) {
            up = Math.max(up, s.up[i]);
            down = Math.max(down, s.down[i]);
        }
        float pitch = up + down + 0.07f;
        int[] rows = turn(s, ty, width / size);
        while ((rows.length - 1) * pitch * size > maxH) {
            size *= 0.94f;
            rows = turn(s, ty, width / size);
        }

        boolean end = line.duet;
        List<StageLayout.Box> boxes = new ArrayList<>();
        for (int k = 0; k + 1 < rows.length; k++) {
            int from = rows[k], to = rows[k + 1];
            float rowW = ty.rowEm(s, from, to) * size;
            float x = end ? right - rowW : tall ? left : (left + right - rowW) * 0.5f;
            // letters of different shape start at the same line: the ink is aligned, not the side bearing
            if (!end && tall) x -= s.bearL[from] * size;
            float base = y + (up + k * pitch) * size;
            for (int i = from; i < to; i++) {
                float cy = base - ty.baseline(role[i]) * size;
                addWord(boxes, line.words[i], i, i == hero, line.backing, x, cy, size, colors[i], role[i], ty, s.up[i], s.down[i]);
                x += (s.em[i] + (i + 1 < to ? ty.gap(s, i) : 0f)) * size;
            }
        }
        p.boxes = boxes.toArray(new StageLayout.Box[0]);
        p.top = y;
        p.bottom = y + ((rows.length - 2) * pitch + up + down) * size;
        p.cy = (p.top + p.bottom) * 0.5f;
        p.anchorX = end ? right : tall ? left : (left + right) * 0.5f;
    }

    /** The fewest rows that fit the width, as even as the phrases allow. */
    private static int[] turn(Typeset.Words s, Typeset ty, float widthEm) {
        float[] cost = new float[1];
        for (int R = 1; R < s.n; R++) {
            int[] rows = ty.breakRows(s, R, false, widthEm * 1.0005f, cost);
            if (cost[0] < Typeset.OVERFULL) return rows;
        }
        return ty.breakRows(s, s.n, false, null);
    }

    private static void addWord(List<StageLayout.Box> out, LyricWord word, int index, boolean hero, boolean backing, float x,
                                float cy, float size, int color, int role, Typeset ty, float up, float down) {
        String[] letters = LyricParser.splitLetters(word.text);
        StringBuilder prefix = new StringBuilder();
        float before = 0f;
        for (int j = 0; j < letters.length; j++) {
            prefix.append(letters[j]);
            float after = ty.width(prefix.toString(), size, role);
            StageLayout.Box b = new StageLayout.Box();
            b.text = letters[j];
            b.wordIndex = index;
            b.letterIndex = j;
            b.cx = x + (before + after) * 0.5f;
            b.cy = cy;
            b.tw = Math.max(1f, after - before);
            b.size = size;
            b.base = ty.baseline(role) * size;
            b.inkUp = up * size;
            b.inkDown = down * size;
            b.color = color;
            b.start = word.start;
            b.wordStart = word.start;
            b.wordEnd = word.end;
            b.emphasis = word.emphasis;
            b.fontRole = role;
            b.hero = hero;
            b.backing = backing;
            out.add(b);
            before = after;
        }
    }

    // ------------------------------------------------------------------ the page

    /** The line the page has turned to at song time t; -1 before the first. */
    private int current(float t) {
        int lo = 0, hi = lines.length - 1, at = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines[mid].from <= t) {
                at = mid;
                lo = mid + 1;
            } else hi = mid - 1;
        }
        return at;
    }

    /** The current line as a number that moves smoothly from one line to the next; -1 before the first. */
    public float index(float t) {
        int at = current(t);
        float v = at;
        for (int k = at; k >= 0 && t - lines[k].from < SETTLED; k--) v -= 1f - StageLayout.spring(t - lines[k].from, lines[k].omega);
        return v;
    }

    /** The point of the page that stands at {@link #focusY} at song time t. */
    public float scroll(float t) {
        int at = current(t);
        float v = at < 0 ? startY : lines[at].cy;
        for (int k = at; k >= 0 && t - lines[k].from < SETTLED; k--) {
            float step = lines[k].cy - (k > 0 ? lines[k - 1].cy : startY);
            v -= step * (1f - StageLayout.spring(t - lines[k].from, lines[k].omega));
        }
        return v;
    }

    /** First and last line that can be seen when the page stands at `index`. */
    public int first(float index) {
        return Math.max(0, (int) Math.floor(index) - 1);
    }

    public int last(float index) {
        return Math.min(lines.length - 1, (int) Math.ceil(index) + 2);
    }

    /** Opacity of the sung words of a line `d` lines below the current one. */
    private static float sung(float d) {
        if (d >= 0f) return 1f - 0.55f * Math.min(1f, d);
        return d > -1f ? 1f + 0.84f * d : Math.max(0f, 0.16f * (2f + d));
    }

    /** Opacity of the words of line i that are still to be sung, as a share of what {@link #pose} gives. */
    public float unsung(int i, float index) {
        float d = i - index;
        if (d <= 0f) return 0.42f;
        return (d < 1f ? 0.42f - 0.12f * d : d < 2f ? 0.30f - 0.13f * (d - 1f) : Math.max(0f, 0.17f * (3f - d))) / sung(d);
    }

    /**
     * Where letter b of line i stands on the stage: add out.dx, out.dy to (b.cx, b.cy). out.alpha is
     * the opacity of the part that has been sung; see {@link #unsung} for the rest.
     *
     * @param index  {@link #index} at time t
     * @param scroll {@link #scroll} at time t
     * @param amount Look.sing: how much the word performs
     */
    public void pose(int i, StageLayout.Box b, float t, float index, float scroll, StageLayout.Pose out, float amount) {
        out.dx = 0f;
        out.dy = 0f;
        out.sx = 1f;
        out.sy = 1f;
        out.rotDeg = 0f;
        out.skewDeg = 0f;
        out.rotX = 0f;
        out.rotY = 0f;
        out.z = 0f;
        out.color = 0;
        Performance.apply(b, t, out, amount);

        Placed p = lines[i];
        float d = Math.min(1f, Math.abs(i - index));
        float s = 1f - shrink * d;
        float x = p.anchorX + (b.cx + out.dx - p.anchorX) * s;
        float y = focusY + (p.cy - scroll) + (b.cy + out.dy - p.cy) * s;
        out.dx = x - b.cx;
        out.dy = y - b.cy;
        out.sx *= s;
        out.sy *= s;
        // lines come and go before they reach the status bar and the player; the current one never fades
        float edge = Math.min(Performance.smooth((y - fadeTop) / (0.07f * h)), Performance.smooth((fadeBottom - y) / (0.09f * h)));
        out.alpha = sung(i - index) * (1f - d + d * edge) * (b.backing ? 0.8f : 1f);
    }

    // ------------------------------------------------------------------ the light

    /**
     * How far the light has got, as a distance from the letter's centre in px at the letter's own
     * size: everything left of it is sung. The light has a soft edge {@link #SOFT} em wide; it starts
     * just before the word and ends just past it, so a word is fully dark before and fully lit after.
     */
    public static float edge(StageLayout.Box b, float t) {
        StageLayout.Box a = b.word[0], z = b.word[b.word.length - 1];
        float soft = SOFT * b.size * 0.5f;
        float left = a.lx - a.tw * 0.5f - soft, right = z.lx + z.tw * 0.5f + soft;
        float done = (t - b.wordStart) / Math.max(0.05f, b.wordEnd - b.wordStart);
        return left + (right - left) * Math.max(0f, Math.min(1f, done)) - b.lx;
    }

    /** 0..1: how much of this letter has been sung. */
    public static float progress(StageLayout.Box b, float t) {
        float soft = SOFT * b.size * 0.5f, half = b.tw * 0.5f;
        return Math.max(0f, Math.min(1f, (edge(b, t) + half + soft) / (b.tw + 2f * soft)));
    }
}
