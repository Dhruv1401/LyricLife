package com.dhruv.lyricmotion.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The typesetter behind every layout: how wide a space is, where a phrase may break, and how rows
 * of different sizes stack into one block with common baselines and an even gutter.
 *
 * Everything is measured, not guessed. Gaps come from the face's own space, a row is as wide as
 * its ink (so rows of different sizes line up at the edges), and rows are spaced from the bottom
 * of one row's ink to the top of the next, which is what the eye reads as even leading.
 */
final class Typeset {

    /** Rows centred on the page. */
    static final int CENTER = 0;
    /** Rows flush with the left margin. */
    static final int LEFT = 1;
    /** Rows alternately flush left and flush right. */
    static final int ALTERNATE = 2;
    /** Each row steps further right than the one above. */
    static final int STAIR = 3;
    /** The same staircase the other way. */
    static final int STAIR_BACK = 4;

    /** A capped row this close to the full width is set to the full width: almost flush reads as a mistake. */
    private static final float SNAP = 0.84f;
    static final float OVERFULL = 1000f;

    /** Capitals are wider and carry no side whitespace of their own, so they need less between them. */
    private static final float CAPS_SPACE = 0.8f;

    private final TextMeasurer m;
    private final float[] spaceEm = {-1f, -1f, -1f, -1f, -1f};
    private final float[] capEm = {-1f, -1f, -1f, -1f, -1f};
    private final float[] ink = new float[4];
    /** word gap as a multiple of the face's own space (Look.spacing) */
    final float spacing;

    Typeset(TextMeasurer m, float spacing) {
        this.m = m;
        this.spacing = spacing;
    }

    // ------------------------------------------------------------------ measuring

    /** The face's own space, in em. A measurer that reports nonsense gets a typical 0.22. */
    float space(int role) {
        if (spaceEm[role] < 0f) {
            float s = (m.width("n n", 100f, role) - 2f * m.width("n", 100f, role)) / 100f;
            spaceEm[role] = s >= 0.10f && s <= 0.45f ? s : 0.22f;
        }
        return spaceEm[role];
    }

    /** Word gap in em, after the look's spacing. */
    float gapEm(int role, boolean caps) {
        return space(role) * spacing * (caps ? CAPS_SPACE : 1f);
    }

    float em(String text, int role) {
        return Math.max(0.12f, m.width(text, 100f, role) / 100f);
    }

    float width(String text, float size, int role) {
        return m.width(text, size, role);
    }

    float baseline(int role) {
        return m.baseline(role);
    }

    /** Height of the face's capitals, in em. */
    float cap(int role) {
        if (capEm[role] < 0f) {
            m.ink("H", role, ink);
            capEm[role] = ink[0] >= 0.4f && ink[0] <= 1.1f ? ink[0] : 0.72f;
        }
        return capEm[role];
    }

    /** See {@link TextMeasurer#ink}; the array is reused by the next call. */
    float[] ink(String text, int role) {
        m.ink(text, role, ink);
        return ink;
    }

    /** True when the text is set in capitals (scripts without case never are). */
    static boolean isCaps(LyricLine line) {
        boolean cased = false;
        for (LyricWord w : line.words) {
            for (int i = 0; i < w.text.length(); i++) {
                char c = w.text.charAt(i);
                if (Character.isLowerCase(c)) return false;
                if (Character.isUpperCase(c)) cased = true;
            }
        }
        return cased;
    }

    // ------------------------------------------------------------------ words and phrases

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** Words that lean on the next word: a row should not end with one. */
    private static final Set<String> LEANS_ON_NEXT = set("a an the to of in on at by for from with without into onto over "
            + "under my your his her our their its and or but so as if is am are was were be been will would can could i "
            + "i'm i'll i've we we're we'll you're you'll he she they that this just all not no every more than like when "
            + "where who what how until till let don't won't can't ek ye yeh wo woh mera meri mere tera teri tere aur jab jo "
            + "एक ये यह वो वह मेरा मेरी मेरे तेरा तेरी तेरे और जब जो");
    /** Words that cannot stand at the end of a row at all: "a / wound" is not a phrase. */
    private static final Set<String> HOLDS_NEXT = set("a an the my your his her our their i'm i've mera meri mere tera teri "
            + "tere ek एक मेरा मेरी मेरे तेरा तेरी तेरे");
    /** Words that lean on the previous word: a row should not start with one. */
    private static final Set<String> LEANS_ON_PREVIOUS = set("me it us him them ka ki ke ko se hai hain ne na bhi toh mein "
            + "par tha thi ho hoon hun gaya gayi raha rahi rahe tak hi का की के को से है हैं हूँ हूं ने न भी तो में पर था थी "
            + "थे हो गया गई गईं रहा रही रहे तक ही");
    /** Words that open a new phrase: a good place to turn the line. */
    private static final Set<String> OPENS_PHRASE = set("and but or so in on at with without for from to that when where "
            + "while like than because until till if through under over into aur jab jo और जब जो");
    /** Words that carry grammar rather than meaning: they may be set smaller than their neighbours. */
    private static final Set<String> QUIET = set("a an the to of in on at by for from with into onto my your his her our "
            + "their its and or but so as if is am are was be been i i'm it it's me we you're that this just than will ka ki "
            + "ke ko se hai hain ne na bhi toh mein ho का की के को से है हैं हूँ हूं ने न भी तो में पर हो और");

    /** The word as the lists above spell it: lower case, letters and apostrophes only. */
    static String plain(String t) {
        StringBuilder sb = new StringBuilder();
        String low = t.toLowerCase(Locale.US);
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            int type = Character.getType(c);
            if (Character.isLetter(c) || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK) sb.append(c);
            else if (c == '\'' || c == '\u2019') sb.append('\'');
        }
        return sb.toString();
    }

    static boolean quiet(String word) {
        return QUIET.contains(plain(word));
    }

    /** 0..1: how much a word means on its own; the anchor of a line should not be a "the". */
    static float meaning(String word) {
        String p = plain(word);
        return QUIET.contains(p) ? 0.5f : LEANS_ON_NEXT.contains(p) ? 0.75f : 1f;
    }

    /** How bad it is to turn the line after `a`, before `b`; below zero is a natural pause. */
    static float breakCost(String a, String b) {
        float cost = 0f;
        char last = a.isEmpty() ? ' ' : a.charAt(a.length() - 1);
        if (",.;:!?)\u2026\u2014\u0964".indexOf(last) >= 0) cost -= 0.45f;
        else if (HOLDS_NEXT.contains(plain(a))) cost += 0.95f;
        else if (LEANS_ON_NEXT.contains(plain(a))) cost += 0.55f;
        String next = plain(b);
        if (LEANS_ON_PREVIOUS.contains(next)) cost += 0.45f;
        else if (OPENS_PHRASE.contains(next)) cost -= 0.15f;
        return cost;
    }

    /** A line prepared for setting: what each word says, in which face, at what relative size. */
    static final class Words {
        final LyricLine line;
        final int n;
        final int[] role;
        /** size relative to the row the word sits in */
        final float[] weight;
        final float[] em;
        final boolean caps;
        /** the line's anchor word */
        int hero;
        /** cost of turning the line after each word */
        final float[] turn;
        /** each word's ink, in em of its own size (see TextMeasurer.ink) */
        final float[] up, down, bearL, bearR;

        Words(LyricLine line, int[] role, float[] weight, int hero, Typeset ty) {
            this.line = line;
            this.n = line.words.length;
            this.role = role;
            this.weight = weight;
            this.hero = hero;
            this.em = new float[n];
            this.turn = new float[n];
            this.up = new float[n];
            this.down = new float[n];
            this.bearL = new float[n];
            this.bearR = new float[n];
            this.caps = isCaps(line);
            for (int i = 0; i < n; i++) {
                em[i] = ty.em(line.words[i].text, role[i]);
                float[] g = ty.ink(line.words[i].text, role[i]);
                up[i] = Math.max(0.3f, g[0]);
                down[i] = Math.max(0f, g[1]);
                bearL[i] = g[2];
                bearR[i] = g[3];
                if (i + 1 < n) turn[i] = breakCost(line.words[i].text, line.words[i + 1].text);
            }
        }

        boolean allQuiet(int from, int to) {
            for (int i = from; i < to; i++) if (i == hero || !quiet(line.words[i].text)) return false;
            return true;
        }
    }

    /** Gap between word i and word i + 1 for a row set at 1 px: the mean of the two words' own spaces. */
    float gap(Words s, int i) {
        return 0.5f * (gapEm(s.role[i], s.caps) * s.weight[i] + gapEm(s.role[i + 1], s.caps) * s.weight[i + 1]);
    }

    /** Advance width of words from..to on one row, for a row set at 1 px. */
    float rowEm(Words s, int from, int to) {
        float e = 0f;
        for (int i = from; i < to; i++) {
            e += s.em[i] * s.weight[i];
            if (i + 1 < to) e += gap(s, i);
        }
        return e;
    }

    /**
     * Turns the line into exactly `rows` rows: as even as the phrases allow. Never splits a word.
     * Returns the first word of every row plus n at the end; cost[0] receives how good it is.
     *
     * @param soloHero prefer the anchor word on a row of its own
     */
    int[] breakRows(Words s, int rows, boolean soloHero, float[] cost) {
        return breakRows(s, rows, soloHero, 1e9f, cost);
    }

    /** Same, for a page only `widthEm` wide: rows that do not fit are the last resort (cost above {@link #OVERFULL}). */
    int[] breakRows(Words s, int rows, boolean soloHero, float widthEm, float[] cost) {
        int n = s.n;
        int R = Math.max(1, Math.min(rows, n));
        float target = Math.max(0.1f, rowEm(s, 0, n) / R);
        float[][] best = new float[R + 1][n + 1];
        int[][] from = new int[R + 1][n + 1];
        for (float[] b : best) Arrays.fill(b, 1e9f);
        best[0][0] = 0f;
        for (int r = 1; r <= R; r++) {
            for (int to = r; to <= n - (R - r); to++) {
                for (int f = r - 1; f < to; f++) {
                    if (best[r - 1][f] >= 1e8f) continue;
                    float em = rowEm(s, f, to), off = em / target - 1f;
                    float c = best[r - 1][f] + (off > 0f ? 0.9f : 0.6f) * off * off;
                    if (em > widthEm) c += OVERFULL * em / widthEm;
                    if (f > 0) c += s.turn[f - 1];
                    if (s.allQuiet(f, to)) c += 0.8f;
                    boolean heroRow = s.hero >= f && s.hero < to;
                    if (heroRow && n > 1) {
                        if (to - f == 1) c -= soloHero ? 3f : 0.2f;
                    }
                    if (c < best[r][to]) {
                        best[r][to] = c;
                        from[r][to] = f;
                    }
                }
            }
        }
        int[] out = new int[R + 1];
        out[R] = n;
        for (int r = R; r > 0; r--) out[r - 1] = from[r][out[r]];
        if (cost != null) cost[0] = best[R][n];
        return out;
    }

    // ------------------------------------------------------------------ stacks

    /** How a stack should look; filled in per mode. All lengths in px unless they say em. */
    static final class Spec {
        float left, right, top, bottom;     // the block never leaves this rectangle
        float centerY;
        float wantH;                        // the height the block should come out at, if it can
        float scale = 1f;                   // the look's type size (and the smaller backing vocals)
        float maxCap;                       // tallest row, measured on its capitals
        float fill = 1f;                    // share of the width a full row takes
        float over = 1.6f;                  // a row without the hero may be this much bigger than the hero's
        float quiet = 0.62f;                // same for a row of only small words
        float gutter = 0.16f;               // space between rows, as a share of the mean cap height
        int align = CENTER;
        boolean soloHero;                   // the hero gets a row of its own
        /** Room for a bar around the hero, as a share of its cap height; the bar's edges line up with the other rows. */
        float barPad;
        float headroom;                     // extra room above the hero (repeats of the word), em
    }

    /** A set block: one entry per word, in stage px. */
    static final class Block {
        int[] rows;
        float[] size, tw, cx, cy;
        /** baseline of each row */
        float[] base;
        /** font size of a row's full-size words, and the row's width at 1 px */
        float[] rowSize, fillEm;
        float left, right, top, bottom;
        /** the bar's padding around the hero's ink, px */
        float barPad;
    }

    /**
     * Sets a line as a stack of rows, each sized to fill the width. The number of rows is chosen so
     * the block comes out near the wanted height with its turns at natural pauses; short rows are
     * capped so they neither explode nor outrank the hero.
     */
    Block stack(Words s, Spec sp) {
        float[] cost = new float[1];
        Block best = null;
        float bestScore = 1e9f;
        int most = Math.min(s.n, 9);
        for (int R = 1; R <= most; R++) {
            int[] rows = breakRows(s, R, sp.soloHero, cost);
            Block b = new Block();
            b.rows = rows;
            float natural = sizeRows(s, sp, b);
            float maxH = sp.bottom - sp.top;
            float ratio = (float) Math.log(Math.max(1f, natural) / Math.max(1f, sp.wantH));
            float score = cost[0] / R + (ratio < 0f ? 2.2f : 2.6f) * ratio * ratio;
            if (natural > maxH) score += 1.5f * (1f - maxH / natural);
            if (score < bestScore) {
                bestScore = score;
                best = b;
            }
        }
        // the size is applied to the finished composition: turning it down makes the same block smaller
        for (int k = 0; k < best.rowSize.length; k++) {
            best.rowSize[k] = Math.min(best.rowSize[k] * sp.scale, (sp.right - sp.left) / best.fillEm[k]);
        }
        place(s, sp, best);
        return best;
    }

    /** Row sizes for a given breaking, at scale 1; returns the height the block would take. */
    private float sizeRows(Words s, Spec sp, Block b) {
        int R = b.rows.length - 1;
        b.rowSize = new float[R];
        b.fillEm = new float[R];
        float width = (sp.right - sp.left) * sp.fill;
        int heroRow = 0;
        for (int k = 0; k < R; k++) {
            int from = b.rows[k], to = b.rows[k + 1];
            if (s.hero >= from && s.hero < to) heroRow = k;
            float e = b.fillEm[k] = rowEm(s, from, to) + barGaps(s, sp, from, to);
            float cap = 0f;
            for (int i = from; i < to; i++) cap = Math.max(cap, s.weight[i] * cap(s.role[i]));
            b.rowSize[k] = Math.min(width / e, sp.maxCap / Math.max(0.2f, cap));
        }
        float hero = b.rowSize[heroRow];
        for (int k = 0; k < R; k++) {
            if (k == heroRow) continue;
            float limit = s.allQuiet(b.rows[k], b.rows[k + 1]) ? sp.quiet : sp.over;
            float capped = hero * limit;
            if (capped < SNAP * b.rowSize[k]) b.rowSize[k] = capped;
        }
        return height(s, sp, b);
    }

    /** Extra em a bar needs between the hero and the words beside it. */
    private float barGaps(Words s, Spec sp, int from, int to) {
        if (sp.barPad <= 0f || s.hero < from || s.hero >= to) return 0f;
        float pad = sp.barPad * cap(s.role[s.hero]) * s.weight[s.hero];
        return 2f * pad;
    }

    /** Ink above ([0]) and below ([1]) the baseline of row k, for a row set at 1 px. */
    private void rowInk(Words s, Spec sp, int from, int to, float[] out) {
        out[0] = 0f;
        out[1] = 0f;
        for (int i = from; i < to; i++) {
            float up = s.up[i] * s.weight[i], down = s.down[i] * s.weight[i];
            if (i == s.hero && sp.barPad > 0f) {
                float pad = sp.barPad * cap(s.role[i]) * s.weight[i];
                up += pad;
                down += pad;
            }
            if (i == s.hero) up += sp.headroom * s.weight[i];
            out[0] = Math.max(out[0], up);
            out[1] = Math.max(out[1], down);
        }
    }

    private float gutter(Words s, Spec sp, Block b) {
        float cap = 0f;
        int R = b.rowSize.length;
        for (int k = 0; k < R; k++) cap += cap(s.role[b.rows[k]]) * b.rowSize[k];
        return sp.gutter * cap / R;
    }

    private float height(Words s, Spec sp, Block b) {
        int R = b.rowSize.length;
        float[] v = new float[2];
        float total = gutter(s, sp, b) * (R - 1);
        for (int k = 0; k < R; k++) {
            rowInk(s, sp, b.rows[k], b.rows[k + 1], v);
            total += (v[0] + v[1]) * b.rowSize[k];
        }
        return total;
    }

    private void place(Words s, Spec sp, Block b) {
        int R = b.rowSize.length;
        float H = height(s, sp, b);
        float maxH = sp.bottom - sp.top;
        if (H > maxH) {
            for (int k = 0; k < R; k++) b.rowSize[k] *= maxH / H;
            H = maxH;
        }
        b.size = new float[s.n];
        b.tw = new float[s.n];
        b.cx = new float[s.n];
        b.cy = new float[s.n];
        b.base = new float[R];
        b.left = 1e9f;
        b.right = -1e9f;
        float gutter = gutter(s, sp, b);
        float y = Math.max(sp.top, Math.min(sp.bottom - H, sp.centerY - H * 0.5f));
        b.top = y;
        float[] v = new float[2];
        for (int k = 0; k < R; k++) {
            int from = b.rows[k], to = b.rows[k + 1];
            float size = b.rowSize[k];
            rowInk(s, sp, from, to, v);
            b.base[k] = y + v[0] * size;
            y = b.base[k] + v[1] * size + gutter;

            float adv = 0f;
            float pad = sp.barPad * cap(s.role[s.hero]) * s.weight[s.hero] * size;
            if (s.hero >= from && s.hero < to) b.barPad = sp.barPad > 0f ? pad : 0f;
            for (int i = from; i < to; i++) {
                b.size[i] = size * s.weight[i];
                b.tw[i] = width(s.line.words[i].text, b.size[i], s.role[i]);
                adv += b.tw[i];
                if (i + 1 < to) adv += gap(s, i) * size + (sp.barPad > 0f && (i == s.hero || i + 1 == s.hero) ? pad : 0f);
            }
            float bearL = s.bearL[from] * b.size[from];
            float bearR = s.bearR[to - 1] * b.size[to - 1];
            float barL = s.hero == from ? pad : 0f, barR = s.hero == to - 1 ? pad : 0f;
            float inkW = adv - bearL - bearR + barL + barR;
            float slack = (sp.right - sp.left) - inkW;
            float x;
            if (sp.align == LEFT) x = sp.left;
            else if (sp.align == ALTERNATE) x = sp.left + (k % 2 == 0 ? 0f : slack);
            else if (sp.align == STAIR) x = sp.left + (R > 1 ? slack * k / (R - 1) : slack * 0.5f);
            else if (sp.align == STAIR_BACK) x = sp.left + (R > 1 ? slack * (R - 1 - k) / (R - 1) : slack * 0.5f);
            else x = sp.left + slack * 0.5f;
            b.left = Math.min(b.left, x);
            b.right = Math.max(b.right, x + inkW);
            x += barL - bearL;
            for (int i = from; i < to; i++) {
                b.cx[i] = x + b.tw[i] * 0.5f;
                b.cy[i] = b.base[k] - baseline(s.role[i]) * b.size[i];
                x += b.tw[i];
                if (i + 1 < to) x += gap(s, i) * size + (sp.barPad > 0f && (i == s.hero || i + 1 == s.hero) ? pad : 0f);
            }
        }
        b.bottom = y - gutter;
    }
}
