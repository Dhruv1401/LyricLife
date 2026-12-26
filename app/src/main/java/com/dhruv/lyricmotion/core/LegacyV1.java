package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The first version's typography engine, kept intact for the "Auto v1" mode: seven layouts
 * (stack, slide, zoom, letters, scatter, flow, solo) picked automatically per line, with the
 * original spring entrances, the random accent words and the per-line tilt. The v1 backdrop
 * (full-bleed blurred artwork, palette blooms, ripple rings) lives in the renderer.
 */
public final class LegacyV1 {

    public static final String STACK = "stack", SLIDE = "slide", ZOOM = "zoom", LETTERS = "letters",
            SCATTER = "scatter", FLOW = "flow", SOLO = "solo";

    public static final class Box {
        public String text;
        public int wordIndex;
        public int letterIndex = -1;
        public float start;
        public float cx, cy, tw, size;
        public int color;
        public boolean highlight;
        public float rotDeg;
        public int rowIndex, rowCount;
        public float r1, r2;
        public float wordStart, wordEnd;
        public boolean emphasis;
    }

    public static final class Pose {
        public float dx, dy;
        public float sx = 1f, sy = 1f;
        public float rotDeg, skewDeg;
        public float alpha = 1f;
        public int color;
    }

    public static final class Layout {
        public String style;
        public float tiltDeg;
        public Box[] boxes;
        public float lineStart, lineEnd, w, h, fontSize;
        public int seed;
        public boolean flip, fromTop;
        public float soloMiniSize, soloMiniY;
    }

    // ------------------------------------------------------------------ v1 scene picker

    private static String pick(Rng r, Object... pairs) {
        float total = 0f;
        for (int i = 1; i < pairs.length; i += 2) total += ((Number) pairs[i]).floatValue();
        float x = r.next() * total;
        for (int i = 0; i < pairs.length; i += 2) {
            x -= ((Number) pairs[i + 1]).floatValue();
            if (x <= 0) return (String) pairs[i];
        }
        return (String) pairs[0];
    }

    /** v1's auto picker: returns the layout name; the tilt is chosen by {@link #tiltFor}. */
    public static String chooseStyle(LyricLine line, int songSeed) {
        Rng r = new Rng(songSeed ^ LyricParser.hash(line.text));
        int n = line.words.length;
        float wps = n / Math.max(0.5f, line.end - line.start);
        boolean chorus = line.repeats >= 3;
        boolean energetic = wps > 2.5f;
        boolean calm = wps < 1.4f;
        if (n <= 2) return pick(r, ZOOM, 3f, LETTERS, 2f, SOLO, 1f, STACK, 1f);
        if (n > 11 || wps > 3.8f) return pick(r, FLOW, 3f, SLIDE, 2f);
        if (chorus && n <= 7) {
            if (energetic) return pick(r, ZOOM, 2f, SLIDE, 2f, LETTERS, 1f);
            return pick(r, STACK, 2f, LETTERS, 1f, ZOOM, 1f);
        }
        return pick(r, STACK, calm ? 3f : 2f, SLIDE, energetic ? 3f : 2f, SCATTER, energetic ? 2f : 1f,
                ZOOM, energetic ? 2f : 1f, LETTERS, 1.5f, FLOW, calm ? 2f : 0.5f, SOLO, 0.5f);
    }

    public static float tiltFor(LyricLine line, int songSeed) {
        Rng r = new Rng((songSeed ^ LyricParser.hash(line.text)) ^ 0x51ED27);
        return r.next() > 0.32f ? 0f : (r.next() - 0.5f) * 7f;
    }

    // ------------------------------------------------------------------ build

    public static Layout build(String style, LyricLine line, float w, float h, int seed, Palette pal,
                               TextMeasurer m, float tiltDeg) {
        return build(style, line, w, h, seed, pal, m, tiltDeg, 1f);
    }

    /** @param scale overall type size multiplier (the settings slider); 1 = as designed */
    public static Layout build(String style, LyricLine line, float w, float h, int seed, Palette pal,
                               TextMeasurer m, float tiltDeg, float scale) {
        Layout lay = buildInner(style, line, w, h, seed, pal, m, tiltDeg);
        if (scale != 1f && lay != null) {
            float s = Math.max(0.5f, Math.min(1.4f, scale));
            for (Box b : lay.boxes) {
                b.size *= s;
                b.tw *= s;
                b.cx = w * 0.5f + (b.cx - w * 0.5f) * s;
                b.cy = h * 0.5f + (b.cy - h * 0.5f) * s;
            }
            lay.soloMiniSize *= s;
            lay.fontSize *= s;
        }
        return lay;
    }

    private static Layout buildInner(String style, LyricLine line, float w, float h, int seed, Palette pal,
                               TextMeasurer m, float tiltDeg) {
        if (SLIDE.equals(style)) return buildSlide(line, w, h, seed, pal, m, tiltDeg);
        if (ZOOM.equals(style)) return buildZoom(line, w, h, seed, pal, m, tiltDeg);
        if (LETTERS.equals(style)) return buildLetters(line, w, h, seed, pal, m, tiltDeg);
        if (SCATTER.equals(style)) return buildScatter(line, w, h, seed, pal, m, tiltDeg);
        if (FLOW.equals(style)) return buildFlow(line, w, h, seed, pal, m, tiltDeg);
        if (SOLO.equals(style)) return buildSolo(line, w, h, seed, pal, m, tiltDeg);
        return buildStack(line, w, h, seed, pal, m, tiltDeg);
    }

    private static int[] colorsFor(LyricLine line, int seed, Palette pal) {
        boolean[] hl = LyricParser.highlightSet(line, seed);
        int accent = Palette.vivid(pal.accents[Math.floorMod(seed >>> 3, 3)], 0.70f, 0.95f);
        int[] out = new int[line.words.length];
        for (int i = 0; i < out.length; i++) {
            LyricWord w = line.words[i];
            out[i] = w.backing ? Palette.withAlpha(0xFFFFFF, 0.55f) : (hl[i] ? accent : 0xFFFFFFFF);
        }
        return out;
    }

    private static float emWidth(String text, TextMeasurer m) {
        return Math.max(0.5f, m.width(text, 100f) / 100f);
    }

    private static String join(List<LyricWord> row) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < row.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(row.get(i).text);
        }
        return sb.toString();
    }

    private static float maxEmWidth(List<List<LyricWord>> rows, TextMeasurer m) {
        float max = 0.5f;
        for (List<LyricWord> row : rows) max = Math.max(max, emWidth(join(row), m));
        return max;
    }

    private static float rowWidth(List<LyricWord> row, float size, float gap, TextMeasurer m) {
        float width = 0f;
        for (LyricWord w : row) width += m.width(w.text, size);
        return width + gap * Math.max(0, row.size() - 1);
    }

    private static int clampInt(int lo, int hi, int v) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static Box wordBox(LyricWord w, int wordIndex, float cx, float cy, float tw, float size, int color) {
        Box b = new Box();
        b.text = w.text;
        b.wordIndex = wordIndex;
        b.cx = cx;
        b.cy = cy;
        b.tw = tw;
        b.size = size;
        b.color = color;
        b.highlight = color != 0xFFFFFFFF && ((color >>> 24) == 0xFF);
        b.start = w.start;
        b.wordStart = w.start;
        b.wordEnd = w.end;
        b.emphasis = w.emphasis;
        return b;
    }

    private static Layout buildStack(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        List<List<LyricWord>> rows = LyricParser.groupRows(line.words, clampInt(2, 5, (int) Math.ceil(n / 2.0)));
        float maxEm = maxEmWidth(rows, m);
        float margin = 0.06f * w;
        float availW = w - 2f * margin;
        float size = Math.min(0.17f * h, Math.min(availW / maxEm, 0.62f * h / (rows.size() * 1.06f)));
        float rowH = size * 1.06f;
        float top = (h - rowH * rows.size()) / 2f + rowH / 2f;
        boolean left = new Rng(seed).next() < 0.5f;
        float gap = 0.25f * size;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        int wi = 0;
        for (int ri = 0; ri < rows.size(); ri++) {
            List<LyricWord> row = rows.get(ri);
            float rowW = rowWidth(row, size, gap, m);
            float x = left ? margin : w - margin - rowW;
            float cy = top + ri * rowH;
            for (LyricWord word : row) {
                float tw = m.width(word.text, size);
                Box b = wordBox(word, wi, x + tw / 2f, cy, tw, size, colors[wi]);
                b.rowIndex = ri;
                b.rowCount = rows.size();
                boxes.add(b);
                x += tw + gap;
                wi++;
            }
        }
        return layout(STACK, tilt, boxes, line, w, h, size, seed);
    }

    private static Layout buildSlide(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        List<List<LyricWord>> rows = LyricParser.groupRows(line.words, clampInt(1, 3, (int) Math.ceil(n / 2.0)));
        float maxEm = maxEmWidth(rows, m);
        float size = Math.min(0.185f * h, Math.min(0.88f * w / maxEm, 0.68f * h / (rows.size() * 1.02f)));
        Rng r = new Rng(seed + 5);
        float indentStep = (0.03f + r.next() * 0.04f) * w;
        boolean reverse = r.next() < 0.5f;
        float rowH = size * 1.02f;
        float top = (h - rowH * rows.size()) / 2f + rowH / 2f;
        float gap = 0.24f * size;
        float margin = 0.04f * w;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        int wi = 0;
        for (int ri = 0; ri < rows.size(); ri++) {
            List<LyricWord> row = rows.get(ri);
            float indent = (reverse ? rows.size() - 1 - ri : ri) * indentStep;
            float x = margin + indent;
            float cy = top + ri * rowH;
            for (LyricWord word : row) {
                float tw = m.width(word.text, size);
                Box b = wordBox(word, wi, x + tw / 2f, cy, tw, size, colors[wi]);
                b.rowIndex = ri;
                b.rowCount = rows.size();
                boxes.add(b);
                x += tw + gap;
                wi++;
            }
        }
        Layout lay = layout(SLIDE, tilt, boxes, line, w, h, size, seed);
        lay.flip = reverse;
        return lay;
    }

    private static Layout buildZoom(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        List<List<LyricWord>> rows = LyricParser.groupRows(line.words, clampInt(1, 4, (int) Math.ceil(n / 2.0)));
        float maxEm = maxEmWidth(rows, m);
        float size = Math.min(0.17f * h, Math.min(0.88f * w / maxEm, 0.62f * h / (rows.size() * 1.04f)));
        float rowH = size * 1.04f;
        float top = (h - rowH * rows.size()) / 2f + rowH / 2f;
        float gap = 0.25f * size;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        int wi = 0;
        for (int ri = 0; ri < rows.size(); ri++) {
            List<LyricWord> row = rows.get(ri);
            float rowW = rowWidth(row, size, gap, m);
            float x = (w - rowW) / 2f;
            float cy = top + ri * rowH;
            for (LyricWord word : row) {
                float tw = m.width(word.text, size);
                Box b = wordBox(word, wi, x + tw / 2f, cy, tw, size, colors[wi]);
                b.rowIndex = ri;
                b.rowCount = rows.size();
                boxes.add(b);
                x += tw + gap;
                wi++;
            }
        }
        return layout(ZOOM, tilt, boxes, line, w, h, size, seed);
    }

    private static Layout buildLetters(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        List<List<LyricWord>> rows = LyricParser.groupRows(line.words, clampInt(1, 4, (int) Math.ceil(n / 2.0)));
        float maxEm = maxEmWidth(rows, m);
        float size = Math.min(0.16f * h, Math.min(0.88f * w / maxEm, 0.62f * h / (rows.size() * 1.08f)));
        Rng r = new Rng(seed + 9);
        boolean fromTop = r.next() < 0.5f;
        float rowH = size * 1.08f;
        float top = (h - rowH * rows.size()) / 2f + rowH / 2f;
        float gap = 0.25f * size;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        int wi = 0;
        for (int ri = 0; ri < rows.size(); ri++) {
            List<LyricWord> row = rows.get(ri);
            float rowW = rowWidth(row, size, gap, m);
            float x = (w - rowW) / 2f;
            float cy = top + ri * rowH;
            for (LyricWord word : row) {
                String[] letters = LyricParser.splitLetters(word.text);
                float wordW = 0f;
                for (String ch : letters) wordW += m.width(ch, size);
                float lx = x;
                for (int j = 0; j < letters.length; j++) {
                    float lw = m.width(letters[j], size);
                    Box b = new Box();
                    b.text = letters[j];
                    b.wordIndex = wi;
                    b.letterIndex = j;
                    b.cx = lx + lw / 2f;
                    b.cy = cy;
                    b.tw = lw;
                    b.size = size;
                    b.color = colors[wi];
                    b.highlight = colors[wi] != 0xFFFFFFFF && ((colors[wi] >>> 24) == 0xFF);
                    b.start = word.start + j * 0.03f;
                    b.wordStart = word.start;
                    b.wordEnd = word.end;
                    b.rowIndex = ri;
                    b.rowCount = rows.size();
                    boxes.add(b);
                    lx += lw;
                }
                x += wordW + gap;
                wi++;
            }
        }
        Layout lay = layout(LETTERS, tilt, boxes, line, w, h, size, seed);
        lay.fromTop = fromTop;
        return lay;
    }

    private static Layout buildScatter(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        float total = 0f;
        for (LyricWord word : line.words) total += LyricParser.visualLength(word.text);
        float base = Math.min(0.12f * w, Math.min(0.76f * w / (total / 3f + 1.5f), 0.54f * h / 3f / 1.05f));
        Rng r = new Rng(seed);
        float[] sizes = new float[n];
        float[] widths = new float[n];
        float[] heights = new float[n];
        boolean[] vertical = new boolean[n];
        float[] offY = new float[n];
        float[] r1 = new float[n], r2 = new float[n];
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            sizes[i] = base * (0.65f + r.next() * 0.6f);
            float tw = m.width(word.text, sizes[i]);
            vertical[i] = word.text.length() <= 6 && r.next() < 0.22f;
            widths[i] = vertical[i] ? sizes[i] * 1.05f : tw;
            heights[i] = vertical[i] ? tw : sizes[i] * 1.05f;
            offY[i] = (r.next() - 0.5f) * 0.5f;
            r1[i] = r.next();
            r2[i] = r.next();
        }
        float maxRowW = 0.88f * w;
        List<List<Integer>> rows = new ArrayList<>();
        List<Float> rowWidths = new ArrayList<>();
        List<Float> rowHeights = new ArrayList<>();
        float gapX = 0.32f * base;
        List<Integer> cur = new ArrayList<>();
        float curW = 0f, curH = 0f;
        for (int i = 0; i < n; i++) {
            float add = (cur.isEmpty() ? 0f : gapX) + widths[i];
            if (!cur.isEmpty() && curW + add > maxRowW) {
                rows.add(cur);
                rowWidths.add(curW);
                rowHeights.add(curH);
                cur = new ArrayList<>();
                curW = 0f;
                curH = 0f;
                add = widths[i];
            }
            cur.add(i);
            curW += add;
            curH = Math.max(curH, heights[i]);
        }
        if (!cur.isEmpty()) {
            rows.add(cur);
            rowWidths.add(curW);
            rowHeights.add(curH);
        }
        float rowGap = 0.10f * base;
        float totalH = 0f;
        for (float rh : rowHeights) totalH += rh;
        totalH += rowGap * Math.max(0, rows.size() - 1);
        float y = (h - totalH) / 2f;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Integer> row = rows.get(ri);
            float rh = rowHeights.get(ri);
            float x = (w - rowWidths.get(ri)) / 2f;
            for (int idx : row) {
                LyricWord word = line.words[idx];
                Box b = wordBox(word, idx, x + widths[idx] / 2f, y + rh / 2f + offY[idx] * base, widths[idx], sizes[idx], colors[idx]);
                b.rotDeg = vertical[idx] ? -90f : 0f;
                b.rowIndex = ri;
                b.rowCount = rows.size();
                b.r1 = r1[idx];
                b.r2 = r2[idx];
                boxes.add(b);
                x += widths[idx] + gapX;
            }
            y += rh + rowGap;
        }
        return layout(SCATTER, tilt, boxes, line, w, h, base, seed);
    }

    private static Layout buildFlow(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        float total = LyricParser.visualLength(line.text);
        int rowTarget = clampInt(1, 4, (int) Math.ceil(total / 14f));
        float size = Math.min(0.11f * w, Math.min(0.84f * w / (total / rowTarget + 1.5f),
                Math.min(0.66f * h, 0.24f * h * rowTarget) / (rowTarget + 0.5f)));
        float gap = 0.26f * size;
        float maxRowW = 0.88f * w;
        List<List<Integer>> rows = new ArrayList<>();
        List<Float> rowWidths = new ArrayList<>();
        List<Integer> cur = new ArrayList<>();
        float curW = 0f;
        for (int i = 0; i < n; i++) {
            float tw = m.width(line.words[i].text, size);
            float add = (cur.isEmpty() ? 0f : gap) + tw;
            if (!cur.isEmpty() && curW + add > maxRowW) {
                rows.add(cur);
                rowWidths.add(curW);
                cur = new ArrayList<>();
                curW = 0f;
                add = tw;
            }
            cur.add(i);
            curW += add;
        }
        if (!cur.isEmpty()) {
            rows.add(cur);
            rowWidths.add(curW);
        }
        float rowH = size * 1.12f;
        float top = (h - rowH * rows.size()) / 2f + rowH / 2f;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Integer> row = rows.get(ri);
            float x = (w - rowWidths.get(ri)) / 2f;
            float cy = top + ri * rowH;
            for (int idx : row) {
                LyricWord word = line.words[idx];
                float tw = m.width(word.text, size);
                Box b = wordBox(word, idx, x + tw / 2f, cy, tw, size, colors[idx]);
                b.start = line.start;
                b.rowIndex = ri;
                b.rowCount = rows.size();
                boxes.add(b);
                x += tw + gap;
            }
        }
        return layout(FLOW, tilt, boxes, line, w, h, size, seed);
    }

    private static Layout buildSolo(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, float tilt) {
        int n = line.words.length;
        int[] colors = colorsFor(line, seed, pal);
        List<Box> boxes = new ArrayList<>();
        float maxSize = 0f;
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            float size = Math.min(0.30f * h, 0.84f * w / emWidth(word.text, m));
            maxSize = Math.max(maxSize, size);
            float tw = m.width(word.text, size);
            boxes.add(wordBox(word, i, w / 2f, h * 0.46f, tw, size, colors[i]));
        }
        Layout lay = layout(SOLO, tilt, boxes, line, w, h, maxSize, seed);
        lay.soloMiniSize = 0.030f * h;
        lay.soloMiniY = 0.905f * h;
        return lay;
    }

    private static Layout layout(String style, float tilt, List<Box> boxes, LyricLine line, float w, float h, float size, int seed) {
        Layout lay = new Layout();
        lay.style = style;
        lay.tiltDeg = tilt;
        lay.boxes = boxes.toArray(new Box[0]);
        lay.lineStart = line.start;
        lay.lineEnd = line.end;
        lay.w = w;
        lay.h = h;
        lay.fontSize = size;
        lay.seed = seed;
        return lay;
    }

    // ------------------------------------------------------------------ motion

    public static float spring(float t, float omega) {
        if (t <= 0f) return 0f;
        return 1f - (float) (Math.exp(-omega * t) * (1f + omega * t));
    }

    private static float pop(float age) {
        if (age <= 0f) return 0f;
        return (float) (Math.exp(-age * 6f) * Math.min(1f, age * 50f));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static void pose(Layout lay, Box b, float t, Pose out) {
        out.dx = 0f;
        out.dy = 0f;
        out.sx = 1f;
        out.sy = 1f;
        out.rotDeg = 0f;
        out.skewDeg = 0f;
        out.alpha = 1f;
        out.color = 0;
        String style = lay.style;

        if (STACK.equals(style)) {
            float s = spring(t - b.start, 12.25f);
            out.dy = 0.7f * b.size * (1f - s);
            out.sx = 0.9f + 0.1f * s;
            out.sy = 1.3f - 0.3f * s;
            out.alpha = clamp01(s * 1.6f);
        } else if (SLIDE.equals(style)) {
            boolean fromLeft = ((b.rowIndex % 2 == 0) != lay.flip);
            float s = spring(t - b.start, 10.95f);
            if (fromLeft) {
                out.dx = -1.1f * b.size * (1f - s);
                out.sx = 1.2f + (1f - 1.2f) * s;
                out.skewDeg = -10f * (1f - s);
            } else {
                float off = (lay.w - (b.cx - b.tw * 0.5f)) + 0.06f * lay.w;
                out.dx = off * (1f - s);
                out.sx = 1.45f + (1f - 1.45f) * s;
                out.skewDeg = 16f * (1f - s);
            }
            out.sy = 0.85f + 0.15f * s;
            out.alpha = clamp01(s * 1.8f);
        } else if (ZOOM.equals(style)) {
            float s = spring(t - b.start, 8.94f);
            float sc = 2.6f + (1f - 2.6f) * s;
            out.sx = sc;
            out.sy = sc * (0.75f + 0.25f * s);
            out.skewDeg = -10f * (1f - s);
            out.alpha = clamp01(s * 2.0f);
        } else if (LETTERS.equals(style)) {
            float s = spring(t - b.start, 12.25f);
            double ang = Math.toRadians(90f * (1f - s)) * (lay.fromTop ? 1 : -1);
            out.sy = (float) Math.cos(ang);
            out.dy = (lay.fromTop ? -0.4f : 0.4f) * b.size * (1f - s);
            out.alpha = clamp01(s * 1.8f);
        } else if (SCATTER.equals(style)) {
            float s = spring(t - b.start, 12.25f);
            float fx = (b.r1 - 0.5f) * 3f * b.size;
            float fy = (b.r2 - 0.5f) * 2f * b.size;
            out.dx = fx * (1f - s);
            out.dy = fy * (1f - s);
            out.sx = 0.7f + 0.3f * s;
            out.sy = out.sx;
            out.skewDeg = (b.r1 - 0.5f) * 18f * (1f - s);
            out.rotDeg = b.rotDeg + (b.r2 - 0.5f) * 16f * (1f - s);
            out.alpha = clamp01(s * 1.8f);
        } else if (FLOW.equals(style)) {
            float sl = spring(t - lay.lineStart, 10.95f);
            out.dy = 0.5f * b.size * (1f - sl);
            out.alpha = clamp01(sl * 1.5f);
            boolean sung = t >= b.wordStart;
            if (!sung) {
                out.alpha *= 0.32f;
                out.color = 0xFFFFFFFF;
            } else {
                out.color = b.color;
                float p = 1f + 0.05f * pop(t - b.wordStart);
                out.sx = p;
                out.sy = p;
                if (t < b.wordEnd) out.dy += 0.05f * b.size * (1f - spring(t - b.wordStart, 12.25f));
            }
        } else if (SOLO.equals(style)) {
            float dur = Math.max(0.25f, b.wordEnd - b.wordStart);
            float age = t - b.wordStart;
            if (age < 0f || age > dur + 0.18f) {
                out.alpha = 0f;
                return;
            }
            float s = spring(t - b.wordStart, 16f);
            float sc = (0.6f + 0.4f * s) * (b.emphasis ? 1.10f : 1f);
            out.sx = sc;
            out.sy = sc;
            out.skewDeg = -8f * (1f - s);
            out.alpha = clamp01(s * 2f);
            if (age > dur) {
                float k = (age - dur) / 0.18f;
                out.sx *= 1f + 0.3f * k;
                out.sy = out.sx;
                out.alpha *= Math.max(0f, 1f - k);
                out.dy = -0.22f * b.size * k;
            }
        }
    }

    public static boolean hasTrail(String style) {
        return SLIDE.equals(style) || ZOOM.equals(style) || SCATTER.equals(style) || SOLO.equals(style);
    }
}
