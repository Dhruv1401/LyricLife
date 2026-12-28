package com.dhruv.lyriclife.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Editorial: the lyric as a printed page. The line being sung is set large in the serif face across
 * the full measure; the line before and the line after sit small in the text face above and below
 * it, so the eye can never confuse one of them for the line that is being sung. A hairline rule
 * above the active block fills from left to right for as long as the line lasts — it is the progress
 * of the song, not a decoration.
 *
 * Vertical order, top to bottom: previous line, datum rule, active line (one to three rows), the
 * translation when the source carries one, next line, footer. The whole block hangs on the golden
 * section of the page (46% of its height).
 *
 * Pure math: the view draws it and the desktop tests check it.
 */
public final class EditorialRun {
    /** One word of the active line: where it stands and when it is sung. */
    public static final class Word {
        public String text;
        public float x, y, w;
        public float start, end;
    }

    public final float w, h, u;
    /** outer margin, the reading measure, and where the measure starts */
    public final float padX, measure, left;
    public final float activeSize, ctxSize, transSize, footSize, lineHeight;
    /** the active line's rows, top to bottom, and the baseline of each row */
    public final List<String> rows = new ArrayList<>();
    public final float[] rowBaseline;
    public final Word[] words;
    public final int index;
    /** the lines around the active one, "" when there is none */
    public final String prev, next, trans;
    public final float prevY, nextY, transY, footY;
    /** the datum rule: its baseline, its two ends and its thickness */
    public final float ruleY, ruleX1, ruleX2, ruleH;
    public final float blockTop, blockBottom;
    /** the active line's own span, for the rule's fill */
    public final float start, end;

    private EditorialRun(float w, float h, float u, float padX, float measure, float left,
                         float activeSize, float ctxSize, float transSize, float footSize, float lineHeight,
                         List<String> rows, float[] rowBaseline, Word[] words, int index,
                         String prev, String next, String trans,
                         float prevY, float nextY, float transY, float footY,
                         float ruleY, float ruleX1, float ruleX2, float ruleH,
                         float blockTop, float blockBottom, float start, float end) {
        this.w = w; this.h = h; this.u = u;
        this.padX = padX; this.measure = measure; this.left = left;
        this.activeSize = activeSize; this.ctxSize = ctxSize; this.transSize = transSize;
        this.footSize = footSize; this.lineHeight = lineHeight;
        this.rows.addAll(rows);
        this.rowBaseline = rowBaseline;
        this.words = words;
        this.index = index;
        this.prev = prev; this.next = next; this.trans = trans;
        this.prevY = prevY; this.nextY = nextY; this.transY = transY; this.footY = footY;
        this.ruleY = ruleY; this.ruleX1 = ruleX1; this.ruleX2 = ruleX2; this.ruleH = ruleH;
        this.blockTop = blockTop; this.blockBottom = blockBottom;
        this.start = start; this.end = end;
    }

    /** The page for one line. lines must hold at least one line and li must be in range. */
    public static EditorialRun build(LyricLine[] lines, int li, float w, float h, TextMeasurer m) {
        boolean none = lines == null || lines.length == 0;
        if (none) {
            lines = new LyricLine[0];
            li = 0;
        }
        if (li < 0) li = 0;
        if (li >= lines.length) li = lines.length - 1;
        LyricLine line = none ? null : lines[li];

        float u = Math.min(w, h);
        float padX = clamp(w * 0.066f, 0.055f * u, 0.122f * u);
        float measure = Math.min(w - 2f * padX, 1.44f * u);
        float left = w > 1.66f * u ? (w - measure) * 0.5f : padX;

        String text = line == null || line.text == null ? "" : line.text.trim();
        int wordCount = text.isEmpty() ? 0 : text.split("\\s+").length;
        int chars = text.length();
        float size = chars > 44 ? 0.068f * u : (wordCount <= 2 && chars <= 14 ? 0.095f * u : 0.080f * u);
        float lh = chars > 44 ? 1.18f : (wordCount <= 2 && chars <= 14 ? 1.08f : 1.16f);

        List<Word> all = wordsOf(line);
        List<List<Word>> wrapped = wrap(all, size, measure, m);
        // a line that will not sit in three rows is set a little smaller until it does
        int guard = 0;
        while (wrapped.size() > 3 && size > 0.045f * u && guard++ < 10) {
            size *= 0.94f;
            wrapped = wrap(all, size, measure, m);
        }

        List<String> rows = new ArrayList<>();
        float[] rowBase = new float[wrapped.size()];
        List<Word> placed = new ArrayList<>();

        float blockH = wrapped.size() * size * lh;
        float blockTop = 0.46f * h - blockH * 0.5f;
        for (int r = 0; r < wrapped.size(); r++) {
            rowBase[r] = blockTop + r * size * lh + size * 0.78f;
            StringBuilder sb = new StringBuilder();
            for (Word wd : wrapped.get(r)) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(wd.text);
                wd.x += left;
                wd.y = rowBase[r];
                placed.add(wd);
            }
            rows.add(sb.toString());
        }
        float blockBottom = blockTop + blockH;

        // the rule sits 14 dp above the ascenders of the first row
        float ascTop = rowBase.length == 0 ? blockTop : rowBase[0] - 0.72f * size;
        float ruleY = ascTop - 0.0389f * u;
        float prevY = ruleY - 0.0778f * u;
        float nextY;

        String tr = line == null || line.trans == null ? "" : line.trans.trim();
        float transY = blockBottom + 0.0278f * u + 0.036f * u;
        if (tr.isEmpty()) {
            nextY = blockBottom + 0.0778f * u + 0.038f * u;
        } else {
            nextY = transY + 0.0611f * u + 0.038f * u;
        }
        float footY = h - 0.05f * u;

        String pv = !none && li > 0 ? clean(lines[li - 1].text) : "";
        String nx = !none && li + 1 < lines.length ? clean(lines[li + 1].text) : "";

        return new EditorialRun(w, h, u, padX, measure, left,
                size, 0.038f * u, 0.036f * u, 0.032f * u, lh,
                rows, rowBase, placed.toArray(new Word[0]), li,
                pv, nx, tr,
                prevY, nextY, transY, footY,
                ruleY, left, left + measure, Math.max(1f, 0.0028f * u),
                blockTop, blockBottom,
                line == null ? 0f : line.start, line == null ? 0f : line.end);
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static List<Word> wordsOf(LyricLine line) {
        List<Word> out = new ArrayList<>();
        if (line == null) return out;
        if (line.words != null && line.words.length > 0) {
            for (LyricWord lw : line.words) {
                if (lw == null || lw.text == null || lw.text.isEmpty()) continue;
                Word w = new Word();
                w.text = lw.text;
                w.start = lw.start;
                w.end = lw.end;
                out.add(w);
            }
            return out;
        }
        String[] bits = clean(line.text).split("\\s+");
        for (String b : bits) {
            if (b.isEmpty()) continue;
            Word w = new Word();
            w.text = b;
            w.start = line.start;
            w.end = line.end;
            out.add(w);
        }
        return out;
    }

    /** Greedy word wrap at the given size, never wider than the measure unless one word alone is. */
    private static List<List<Word>> wrap(List<Word> words, float size, float measure, TextMeasurer m) {
        List<List<Word>> rows = new ArrayList<>();
        List<Word> row = new ArrayList<>();
        float x = 0f;
        float space = Math.max(0f, m.width("a a", size, 0) - m.width("aa", size, 0));
        for (Word wd : words) {
            float ww = m.width(wd.text, size, 0);
            float gap = row.isEmpty() ? 0f : space;
            if (!row.isEmpty() && x + gap + ww > measure) {
                rows.add(row);
                row = new ArrayList<>();
                x = 0f;
                gap = 0f;
            }
            wd.w = ww;
            wd.x = x + gap;
            x = wd.x + ww;
            row.add(wd);
        }
        if (!row.isEmpty()) rows.add(row);
        if (rows.isEmpty()) rows.add(new ArrayList<Word>());
        // the x of every word is relative to the measure's left edge until it is placed
        return rows;
    }

    /** 0 to 1 across the active line. */
    public float progress(float t) {
        float span = end - start;
        if (span <= 0.01f) return t >= end ? 1f : 0f;
        float p = (t - start) / span;
        return p < 0f ? 0f : Math.min(1f, p);
    }

    /** How lit a word is: quiet before it is sung, full once it has been, and a ramp across it. */
    public static float wordLit(Word wd, float t) {
        if (wd == null) return 0.42f;
        if (t >= wd.end) return 1f;
        if (t <= wd.start) return 0.42f;
        float span = wd.end - wd.start;
        float p = span <= 0.01f ? 1f : (t - wd.start) / span;
        return 0.42f + 0.58f * Math.max(0f, Math.min(1f, p));
    }

}
