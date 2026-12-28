package com.dhruv.lyriclife.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Editorial: the lyric as a printed page. The line being sung is set large in the serif face across
 * the full measure; the lines before and after it sit small in the text face above and below, so the
 * eye can never confuse one of them for the line that is being sung. A hairline rule above the
 * active block fills from left to right for as long as the line lasts — it is the progress of the
 * song, not a decoration.
 *
 * The page hangs on the golden section of the screen (46% of its height). Everything is a pure
 * function of the line and the size of the page, so the view can draw two pages at once and blend
 * them, and the desktop tests can check every number.
 *
 * Six editions share the engine; an edition is only a set of colours, faces and rules.
 */
public final class EditorialRun {
    /** One editorial edition: what makes a page look like itself. */
    public static final class Edition {
        public final String id, name;
        public final int bg, ink, ink2, accent, rule;
        /** a pale page: the view paints its own ground instead of the backdrop */
        public final boolean light;
        /** the datum rule above the active line */
        public final boolean ruleOn;
        /** a line number in the margin */
        public final boolean numbers;
        /** the active line in Instrument Serif, else Inter */
        public final boolean serif;
        /** centred measure */
        public final boolean centre;
        /** the active line in capitals */
        public final boolean upper;
        /** size multiplier on the whole page */
        public final float scale;

        Edition(String id, String name, int bg, int ink, int ink2, int accent, int rule,
                boolean light, boolean ruleOn, boolean numbers, boolean serif, boolean centre, boolean upper, float scale) {
            this.id = id; this.name = name;
            this.bg = bg; this.ink = ink; this.ink2 = ink2; this.accent = accent; this.rule = rule;
            this.light = light; this.ruleOn = ruleOn; this.numbers = numbers;
            this.serif = serif; this.centre = centre; this.upper = upper; this.scale = scale;
        }
    }

    public static final Edition MARGIN = new Edition("margin", "Margin Notes",
            0xFF121110, 0xFFEFEAE0, 0xFFA49D94, 0xFFB88B58, 0xFF2D2A26, false, true, false, true, false, false, 1.00f);
    public static final Edition INDEX = new Edition("index", "Index",
            0xFF0E0F12, 0xFFF2F2F2, 0xFF8E8E93, 0xFFFF375F, 0xFF2A2C31, false, false, true, false, false, false, 0.92f);
    public static final Edition PAPERBACK = new Edition("paperback", "Paperback",
            0xFFF4EFE6, 0xFF161412, 0xFF5C564E, 0xFF8C5E2A, 0xFFD6CEC0, true, false, false, true, true, false, 0.95f);
    public static final Edition OVERSIZED = new Edition("oversized", "Oversized",
            0xFF0A0A0A, 0xFFFFFFFF, 0xFF8A8A8A, 0xFFFFD60A, 0xFF242424, false, false, false, false, false, true, 1.42f);
    public static final Edition MONOGRAPH = new Edition("monograph", "Monograph",
            0xFF14120F, 0xFFEDE7DC, 0xFF8C857A, 0xFFC9A227, 0xFF2B2822, false, true, false, true, true, false, 0.95f);
    public static final Edition PROOF = new Edition("proof", "Proof",
            0xFFF7F5F0, 0xFF1A1A1A, 0xFF6B6B6B, 0xFFC0392B, 0xFFD8D2C6, true, true, true, false, false, false, 0.96f);

    public static final Edition[] EDITIONS = {MARGIN, INDEX, PAPERBACK, OVERSIZED, MONOGRAPH, PROOF};

    public static Edition edition(String id) {
        for (Edition e : EDITIONS) if (e.id.equals(id)) return e;
        return MARGIN;
    }

    /** One word of the active line: where it stands and when it is sung. */
    public static final class Word {
        public String text;
        public float x, y, w;
        public float start, end;
    }

    /** A line above or below the active one: its text, where it sits, how far back it is. */
    public static final class Ctx {
        public String text;
        public float y, size, alpha, depth;
    }

    public final Edition ed;
    public final float w, h, u;
    public final float padX, measure, left;
    public final float activeSize, ctxSize, transSize, footSize, lineHeight;
    public final List<String> rows = new ArrayList<>();
    public final float[] rowBaseline;
    public final Word[] words;
    public final int index;
    /** context lines above and below, nearest first */
    public final Ctx[] above, below;
    public final String trans;
    public final float transY, footY;
    public final float ruleY, ruleX1, ruleX2, ruleH;
    public final float blockTop, blockBottom, blockCentre;
    public final float start, end;
    /** "04" when the edition numbers its lines, else "" */
    public final String number;

    private EditorialRun(Edition ed, float w, float h, float u, float padX, float measure, float left,
                         float activeSize, float ctxSize, float transSize, float footSize, float lineHeight,
                         List<String> rows, float[] rowBaseline, Word[] words, int index,
                         Ctx[] above, Ctx[] below, String trans,
                         float transY, float footY,
                         float ruleY, float ruleX1, float ruleX2, float ruleH,
                         float blockTop, float blockBottom, float blockCentre,
                         float start, float end, String number) {
        this.ed = ed; this.w = w; this.h = h; this.u = u;
        this.padX = padX; this.measure = measure; this.left = left;
        this.activeSize = activeSize; this.ctxSize = ctxSize; this.transSize = transSize;
        this.footSize = footSize; this.lineHeight = lineHeight;
        this.rows.addAll(rows);
        this.rowBaseline = rowBaseline;
        this.words = words;
        this.index = index;
        this.above = above; this.below = below;
        this.trans = trans; this.transY = transY; this.footY = footY;
        this.ruleY = ruleY; this.ruleX1 = ruleX1; this.ruleX2 = ruleX2; this.ruleH = ruleH;
        this.blockTop = blockTop; this.blockBottom = blockBottom; this.blockCentre = blockCentre;
        this.start = start; this.end = end;
        this.number = number;
    }

    public static EditorialRun build(LyricLine[] lines, int li, float w, float h, TextMeasurer m) {
        return build(lines, li, w, h, m, MARGIN);
    }

    /** The page for one line in one edition. A null or empty song gives a safe, empty page. */
    public static EditorialRun build(LyricLine[] lines, int li, float w, float h, TextMeasurer m, Edition ed) {
        if (ed == null) ed = MARGIN;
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
        if (ed.upper) text = text.toUpperCase(java.util.Locale.ROOT);
        int wordCount = text.isEmpty() ? 0 : text.split("\\s+").length;
        int chars = text.length();
        float size = chars > 44 ? 0.068f * u : (wordCount <= 2 && chars <= 14 ? 0.095f * u : 0.080f * u);
        float lh = chars > 44 ? 1.18f : (wordCount <= 2 && chars <= 14 ? 1.08f : 1.16f);
        size *= ed.scale;
        float ctxSize = 0.038f * u;
        float transSize = 0.036f * u;
        float footSize = 0.032f * u;

        List<Word> all = wordsOf(line, ed.upper);
        List<List<Word>> wrapped = wrap(all, size, measure, m);
        int guard = 0;
        while (wrapped.size() > 3 && size > 0.045f * u && guard++ < 10) {
            size *= 0.94f;
            wrapped = wrap(all, size, measure, m);
        }

        List<String> rows = new ArrayList<>();
        float[] rowBase = new float[wrapped.size()];
        List<Word> placed = new ArrayList<>();

        float blockH = wrapped.size() * size * lh;
        float blockCentre = 0.46f * h;
        float blockTop = blockCentre - blockH * 0.5f;
        for (int r = 0; r < wrapped.size(); r++) {
            rowBase[r] = blockTop + r * size * lh + size * 0.78f;
            StringBuilder sb = new StringBuilder();
            List<Word> row = wrapped.get(r);
            float rowW = row.isEmpty() ? 0f : row.get(row.size() - 1).x + row.get(row.size() - 1).w;
            float shift = ed.centre ? Math.max(0f, (measure - rowW) * 0.5f) : 0f;
            for (Word wd : row) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(wd.text);
                wd.x += left + shift;
                wd.y = rowBase[r];
                placed.add(wd);
            }
            rows.add(sb.toString());
        }
        float blockBottom = blockTop + blockH;

        float ascTop = rowBase.length == 0 ? blockTop : rowBase[0] - 0.72f * size;
        float ruleY = ascTop - 0.0389f * u;
        float prevY = ruleY - 0.0778f * u;
        String tr = line == null || line.trans == null ? "" : line.trans.trim();
        float transY = blockBottom + 0.0278f * u + transSize;
        float nextY = tr.isEmpty() ? blockBottom + 0.0778f * u + ctxSize : transY + 0.0611f * u + ctxSize;

        // the lines around the active one: three each way, smaller and quieter the further out
        Ctx[] above = new Ctx[3];
        Ctx[] below = new Ctx[3];
        float[] aAlpha = {0.42f, 0.24f, 0.13f};
        float[] bAlpha = {0.34f, 0.20f, 0.11f};
        for (int d = 1; d <= 3; d++) {
            float step = ctxSize * 1.42f * (d - 1);
            float sizeD = ctxSize * (1f - 0.06f * (d - 1));
            Ctx up = new Ctx();
            up.depth = d;
            up.size = sizeD;
            up.alpha = aAlpha[d - 1];
            up.y = prevY - step;
            up.text = !none && li - d >= 0 ? clean(lines[li - d].text) : "";
            above[d - 1] = up;

            Ctx dn = new Ctx();
            dn.depth = d;
            dn.size = sizeD;
            dn.alpha = bAlpha[d - 1];
            dn.y = nextY + step;
            dn.text = !none && li + d < lines.length ? clean(lines[li + d].text) : "";
            below[d - 1] = dn;
        }

        float footY = h - 0.05f * u;
        String number = ed.numbers ? String.format(java.util.Locale.US, "%02d", li + 1) : "";

        return new EditorialRun(ed, w, h, u, padX, measure, left,
                size, ctxSize, transSize, footSize, lh,
                rows, rowBase, placed.toArray(new Word[0]), li,
                above, below, tr,
                transY, footY,
                ruleY, left, left + measure, Math.max(1f, 0.0028f * u),
                blockTop, blockBottom, blockCentre,
                line == null ? 0f : line.start, line == null ? 0f : line.end, number);
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static List<Word> wordsOf(LyricLine line, boolean upper) {
        List<Word> out = new ArrayList<>();
        if (line == null) return out;
        if (line.words != null && line.words.length > 0) {
            for (LyricWord lw : line.words) {
                if (lw == null || lw.text == null || lw.text.isEmpty()) continue;
                Word w = new Word();
                w.text = upper ? lw.text.toUpperCase(java.util.Locale.ROOT) : lw.text;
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
            w.text = upper ? b.toUpperCase(java.util.Locale.ROOT) : b;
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
