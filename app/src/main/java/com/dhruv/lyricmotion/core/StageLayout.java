package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Lays out one lyric line in the "typography AMV" language and computes every letter's pose at a
 * given lyric time. Pure math: the Android Canvas renderer and the desktop preview both use it.
 *
 * Two families, both composed for the shape of the page:
 *  - block modes (poster, impact, slice, whip, echo, cinema): the line is broken into rows by
 *    phrase and each row is sized to fill the width, so the words are the picture. On a phone held
 *    upright a normal line fills about half to three quarters of the height.
 *  - free modes (drift, depth, angle, scatter, glitch): phrases or words placed one by one down
 *    the page in reading order, tilted, one of them dominant, joined by curves.
 * Solo shows one word at a time, Message is a chat thread, Graph lives in {@link GraphRun} and the
 * readable Sing mode in {@link SingRun}.
 *
 * How words arrive is separate from where they stand. {@link #entrance} names the arrival of a
 * block layout (rise, slam, slice, whip, glitch, echo): each mode has its own, Look.entrance can
 * replace it, and the view draws slice halves, glitch strips and echo copies whenever entrance
 * says so, whatever the mode. Free layouts keep the arrival of their mode and report "auto"
 * (glitch reports "glitch"). Letters of the anchor word carry {@link Box#hero}.
 *
 * What a word does after it has arrived is {@link #perform}.
 */
public final class StageLayout {

    public static final class Box {
        public String text;
        public int wordIndex;
        public int letterIndex = -1;     // position of this letter in its word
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
        public boolean typed;            // letters rise in, one after another
        public float rise;               // how far a typed letter rises, em
        public boolean unit;             // the word enters as one piece: zoom and spin about the word's centre
        public int fontRole;             // 0 = display face, 1 = text face, 2 = message face, 3 = serif, 4 = serif italic
        public float zScale = 1f;        // per-letter depth (Message style: first letter nearer the eye)
        public float zeta = 1f;          // entrance damping (< 1 = subtle overshoot)
        public float track;              // letter-spacing animation (em): + wide-to-tight, - tight-to-pop
        public float trackOffset;        // signed position of this letter in its word, for tracking
        public boolean hero;             // the line's anchor word
        public boolean masked;           // hero word: slides up out of a baseline mask
        public boolean outline;          // hollow (stroke only): Poster's alternating rows, or the hero
        public boolean onBar;            // sits on a filled bar in contrasting ink: draw it flat, without a shadow
        public boolean backing;          // backing vocal: softer, secondary styling
        public float inRotX, inRotY, inZ; // Depth style entry: 3D swing and push along Z
        public float zRest;              // Depth style resting depth (px, + = toward the eye)

        // the word's ink, measured from the baseline (px)
        /** distance from cy down to the baseline */
        public float base;
        /** height of the word's ink above the baseline */
        public float inkUp;
        /** depth of the word's ink below the baseline */
        public float inkDown;

        /** see WordActs */
        int act, letterCount;
        // filled in by Performance.prepare
        Box[] word;                      // all letters of this word
        float lx;                        // distance from the word's centre, along the word
        float order;                     // 0..1: place in the word
        float lift, maxSwell, growLeft, drift, phase;
    }

    /** A curve that draws itself: a link between two phrases, or a dotted decorative arc. */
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
        public float glow;               // 0..1: light around the letter while it is being sung
    }

    /** A chat bubble of the Message style (it holds the words typed inside it), or a highlight bar. */
    public static final class Bubble {
        public float cx, cy, w, h;       // resting centre and size, stage px
        public float rotDeg;
        public int color;                // fill (ARGB)
        public int wordIndex;
        public float start;
        public float inDx, inDy, inSx = 1f, inSy = 1f, inSkew, inRot, omega = 12f;
        public float zeta = 1f;
        public boolean tailRight;        // tail on the right: the blue, outgoing bubble
        public boolean tail;             // draw the tail (only the last bubble of a same-side group)
        public float radius;             // corner radius in px (0 = derive from the height)
        public boolean wipe;             // a highlight bar behind the hero word: wipes in from its left edge
    }

    public final String style;
    /** how the words arrive and which treatment the view draws: see the class comment */
    public final String entrance;
    public final Box[] boxes;
    public final Link[] links;
    public final float w, h, lineStart, lineEnd;
    /** font size of the line's anchor word */
    public final float anchorSize;
    public final int seed;
    public float soloMiniSize, soloMiniY;
    /** per-word text colours (for the solo karaoke row, where boxes are letters) */
    public int[] wordColors;
    /** chat bubbles (Message) or the highlight bar (Poster, Impact) */
    public Bubble[] bubbles;
    /** Poster style: the hero word, huge and faint, behind the foreground */
    public Watermark watermark;
    /** Message style chrome metrics (px), so the view draws header, typing dots and receipts to match */
    public float msgUnit, msgFont, msgLineH, msgPadH, msgPadV, msgRadius;
    public boolean msgDark;
    /** Message thread: total height of the accumulated bubbles (for the scroll animation) */
    public float msgThreadH;
    /** Whip entrance: the orientation (degrees, up to ±90) the page whips in from; 0 = it does not */
    public float whipDeg;
    /** Echo entrance: hollow copies of the hero above the solid word, and the step between them (em) */
    public int echoCount;
    public float echoStep;

    /** A giant, faint echo of the hero word drifting behind a Poster line. */
    public static final class Watermark {
        public String text;
        public float size;
        public float alpha;
        public float phase;
    }

    private StageLayout(String style, String entrance, Box[] boxes, Link[] links, float w, float h,
                        float lineStart, float lineEnd, float anchorSize, int seed) {
        this.style = style;
        this.entrance = entrance;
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
        return build(style, line, w, h, seed, pal, m, vibe, new Look());
    }

    /** Same, with the user's look: word spacing, spread, tilt, case, entrance and motion strength. */
    public static StageLayout build(String style, LyricLine line, float w, float h, int seed,
                                    Palette pal, TextMeasurer m, Vibe vibe, Look look) {
        if (vibe == null) vibe = Vibe.V2;
        if (look == null) look = new Look();
        if (style == null) style = Scene.DRIFT;
        if (line == null || line.words == null || line.words.length == 0) {
            // a line with no words has nothing to lay out; an empty layout keeps every caller safe
            return new StageLayout(style, "auto", new Box[0], new Link[0], w, h,
                    line == null ? 0f : line.start, line == null ? 0f : line.end, 0f, seed);
        }
        if (Scene.MESSAGE.equals(style)) {
            StageLayout lay = buildMessage(cased(line, look.textCase), w, h, seed, pal, m, vibe);
            lay.soften(look.motion);
            return lay;
        }
        String textCase = "auto".equals(look.textCase) && Scene.IMPACT.equals(style) ? "upper" : look.textCase;
        Page p = new Page(cased(line, textCase), w, h, seed, pal, m, vibe, look);
        StageLayout lay;
        if (blockStyle(style)) lay = buildBlock(style, p);
        else if (Scene.ANGLE.equals(style)) lay = buildAngle(p);
        else if (Scene.SCATTER.equals(style) || Scene.GLITCH.equals(style)) lay = buildScatter(style, p);
        else if (Scene.SOLO.equals(style)) lay = buildSolo(p);
        else if (Scene.STAIRS.equals(style) || Scene.WAVE.equals(style)) lay = buildSteps(style, p);
        else if (Scene.SPINE.equals(style)) lay = buildSpine(p);
        else lay = buildFlow(Scene.DEPTH.equals(style) ? Scene.DEPTH : Scene.DRIFT, p);
        lay.finish(p);
        return lay;
    }

    /** Modes whose words are set as one block of rows; Look.entrance applies to these. */
    public static boolean blockStyle(String style) {
        return Scene.POSTER.equals(style) || Scene.IMPACT.equals(style) || Scene.SLICE.equals(style)
                || Scene.ECHO.equals(style) || Scene.CINEMA.equals(style) || Scene.WHIP.equals(style)
                || Scene.SING.equals(style);
    }

    /** Everything a builder needs to know about the line and the page it is set on. */
    private static final class Page {
        final LyricLine line;
        final int n, seed, hero;
        final float w, h, U, energy, scale;
        final boolean tall;
        final Palette pal;
        final Vibe vibe;
        final Look look;
        final Typeset ty;
        final int[] rank, colors;
        /** the part of the page type may use: clear of the status bar, the player and the edges */
        final float left, right, top, bottom, midY;

        Page(LyricLine line, float w, float h, int seed, Palette pal, TextMeasurer m, Vibe vibe, Look look) {
            this.line = line;
            this.n = line.words.length;
            this.w = w;
            this.h = h;
            this.U = Math.min(w, h);
            this.seed = seed;
            this.pal = pal;
            this.vibe = vibe;
            this.look = look;
            this.energy = vibe.energy;
            this.scale = vibe.typeScale * (line.backing ? 0.72f : 1f);
            this.ty = new Typeset(m, look.spacing);
            this.rank = ranks(line);
            this.colors = colorsFor(line, seed, pal, vibe);
            int hw = 0;
            for (int i = 0; i < n; i++) if (rank[i] == 0) hw = i;
            this.hero = hw;
            this.tall = h > 1.2f * w;
            float side = (tall ? 0.055f : 0.05f) * w;
            this.left = side;
            this.right = w - side;
            this.top = (tall ? 0.10f : 0.07f) * h;
            this.bottom = (tall ? 0.835f : 0.88f) * h;
            this.midY = (tall ? 0.465f : 0.475f) * h;
        }

        /** 0 = the lightest word of the line, 1 = the hero. */
        float presence(int i) {
            return n == 1 ? 1f : 1f - rank[i] / (float) (n - 1);
        }

        /** Free modes: display face for the two heaviest words, text face for the rest. */
        int freeRole(int i) {
            return line.backing ? 1 : role(rank[i]);
        }

        int accent(int offset) {
            return pal.accents[(Math.floorMod(seed >>> 3, 3) + offset) % 3];
        }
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

    /**
     * Rank of each word by visual weight: 0 = the line's anchor word. Long and held words weigh
     * more, words that only carry grammar weigh less, so the anchor is a word worth looking at.
     */
    static int[] ranks(LyricLine line) {
        int n = line.words.length;
        Integer[] order = new Integer[n];
        final float[] imp = new float[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
            LyricWord w = line.words[i];
            imp[i] = LyricParser.visualLength(w.text) * (w.emphasis ? 1.3f : 1f) * (w.backing ? 0.4f : 1f)
                    * Typeset.meaning(w.text);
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

    /** The line in the case the look asks for: "upper", "lower", anything else leaves it alone. */
    static LyricLine cased(LyricLine line, String textCase) {
        boolean upper = "upper".equals(textCase);
        if (!upper && !"lower".equals(textCase)) return line;
        LyricWord[] ws = new LyricWord[line.words.length];
        for (int i = 0; i < ws.length; i++) {
            LyricWord w0 = line.words[i];
            LyricWord w1 = new LyricWord(caseOf(w0.text, upper), w0.start, w0.end);
            w1.emphasis = w0.emphasis;
            w1.backing = w0.backing;
            ws[i] = w1;
        }
        LyricLine l = new LyricLine(caseOf(line.text, upper), line.start, line.end, ws, line.lang, line.repeats, line.sub);
        l.backing = line.backing;
        l.duet = line.duet;
        l.wordTimed = line.wordTimed;
        l.trans = line.trans;
        return l;
    }

    private static String caseOf(String s, boolean upper) {
        return upper ? s.toUpperCase(Locale.US) : s.toLowerCase(Locale.US);
    }

    // ------------------------------------------------------------------ words into letters

    /** How one word arrives. Distances are px, `rise` and `track` are em. */
    private static final class Entry {
        float dx, dy, sx = 1f, sy = 1f, skew, rot;
        float omega = 12f, zeta = 1f, rise = 0.30f, track;
        /** 1 = letters follow each other, 0 = the whole word at once */
        float stagger = 1f;
        boolean unit, masked, outline;
        float rotX, rotY, inZ, zRest;
        /** how much the view enlarges the word because it stands nearer the eye */
        float zoom = 1f;
    }

    /**
     * Adds one word as letter boxes: every letter arrives on its own, a few hundredths of a second
     * after the one before it.
     *
     * @param cx,cy the word's resting centre
     * @param tw    the word's width as it will appear
     */
    private static void addWord(List<Box> out, Page p, int i, float cx, float cy, float size, float tw,
                                float rotDeg, int color, int fontRole, Entry in) {
        LyricWord word = p.line.words[i];
        String[] letters = LyricParser.splitLetters(word.text);
        float[] ink = p.ty.ink(word.text, fontRole);
        float up = Math.max(0.3f, ink[0]) * size, down = Math.max(0f, ink[1]) * size;
        float base = p.ty.baseline(fontRole) * size;
        float rad = (float) Math.toRadians(rotDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        // a visible but quiet gap between letters (~30-50 ms each), kept inside the word's time
        float dur = Math.max(0.16f, word.end - word.start);
        float stagger = Math.min(0.05f, Math.max(0.028f, dur * 0.55f / letters.length));
        if (letters.length > 1) stagger = Math.min(stagger, dur * 0.72f / (letters.length - 1));
        StringBuilder prefix = new StringBuilder();
        float before = 0f;
        for (int j = 0; j < letters.length; j++) {
            prefix.append(letters[j]);
            float after = p.ty.width(prefix.toString(), size, fontRole);
            float lx = (before + after) * 0.5f * in.zoom - tw * 0.5f;
            Box b = new Box();
            b.text = letters[j];
            b.wordIndex = i;
            b.letterIndex = j;
            b.cx = cx + lx * cos;
            b.cy = cy + lx * sin;
            b.tw = Math.max(1f, after - before);
            b.size = size;
            b.base = base;
            b.inkUp = up;
            b.inkDown = down;
            b.color = color;
            b.highlight = color != 0xFFFFFFFF && (color >>> 24) == 0xFF;
            b.rotDeg = rotDeg;
            b.start = word.start + j * stagger * in.stagger;
            b.wordStart = word.start;
            b.wordEnd = word.end;
            b.emphasis = word.emphasis;
            b.act = p.look.acts ? word.act : 0;
            b.z = p.presence(i);
            b.inDx = in.dx;
            b.inDy = in.dy;
            b.inSx = in.sx;
            b.inSy = in.sy;
            b.inSkew = in.skew;
            b.inRot = in.rot;
            b.omega = in.omega;
            b.zeta = in.zeta;
            b.typed = true;
            b.rise = in.rise;
            b.unit = in.unit;
            b.fontRole = fontRole;
            b.track = in.track;
            b.trackOffset = j - (letters.length - 1) * 0.5f;
            b.hero = i == p.hero;
            b.masked = in.masked;
            b.outline = in.outline;
            b.backing = p.line.backing;
            b.inRotX = in.rotX;
            b.inRotY = in.rotY;
            b.inZ = in.inZ;
            b.zRest = in.zRest;
            out.add(b);
            before = after;
        }
    }

    /** The page as seen in a mirror, words excepted: a right-to-left line reads from the right. */
    private void mirror() {
        for (Box x : boxes) {
            x.cx = w - x.cx;
            x.rotDeg = -x.rotDeg;
            x.inDx = -x.inDx;
            x.inRot = -x.inRot;
        }
        for (Link x : links) x.curve = x.curve.mirrored(w);
        if (bubbles != null) for (Bubble x : bubbles) x.cx = w - x.cx;
    }

    /**
     * The arrangements measure by row; at extreme settings (large, tilted, spread out) the corner of
     * a word can still reach past the glass. Then the whole page is moved in and, if it must be,
     * made smaller, so that everything on it keeps its place.
     */
    private void keepInside() {
        float l = 1e9f, t = 1e9f, r = -1e9f, b = -1e9f;
        for (Box x : boxes) {
            float k = zoomAt(x.zRest, w, h);
            double a = Math.toRadians(x.rotDeg);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            for (int n = 0; n < 4; n++) {
                float px = (n < 2 ? -0.5f : 0.5f) * x.tw * k, py = (n % 2 == 0 ? x.base - x.inkUp : x.base + x.inkDown) * k;
                float ax = x.cx + px * c - py * s, ay = x.cy + px * s + py * c;
                l = Math.min(l, ax);
                r = Math.max(r, ax);
                t = Math.min(t, ay);
                b = Math.max(b, ay);
            }
        }
        if (l >= 0f && t >= 0f && r <= w && b <= h) return;
        float mx = 0.008f * w, my = 0.008f * h;
        float k = Math.min(1f, Math.min((w - 2f * mx) / (r - l), (h - 2f * my) / (b - t)));
        float hw = (r - l) * 0.5f * k, hh = (b - t) * 0.5f * k;
        float dx = Math.max(mx + hw, Math.min(w - mx - hw, (l + r) * 0.5f)) - (l + r) * 0.5f * k;
        float dy = Math.max(my + hh, Math.min(h - my - hh, (t + b) * 0.5f)) - (t + b) * 0.5f * k;
        for (Box x : boxes) {
            x.cx = x.cx * k + dx;
            x.cy = x.cy * k + dy;
            x.size *= k;
            x.tw *= k;
            x.base *= k;
            x.inkUp *= k;
            x.inkDown *= k;
        }
        for (Link x : links) x.curve = x.curve.placed(k, dx, dy);
        if (bubbles != null) for (Bubble x : bubbles) {
            x.cx = x.cx * k + dx;
            x.cy = x.cy * k + dy;
            x.w *= k;
            x.h *= k;
            x.radius *= k;
        }
    }

    /** Shared last step: the look's motion strength, then what each word may do while it is sung. */
    private void finish(Page p) {
        soften(p.look.motion);
        keepInside();
        if (LyricParser.isRightToLeft(p.line.text)) mirror();
        Performance.prepare(boxes, 0.012f * w, 0.012f * h, 0.988f * w, 0.988f * h, p.U / 1080f);
        if (bubbles == null) return;
        for (Bubble bar : bubbles) {
            if (!bar.wipe) continue;
            for (Box b : boxes) {
                if (b.wordIndex != bar.wordIndex) continue;
                // type in dark ink has to stay on its bar while it performs
                float above = b.cy + b.base - b.inkUp - (bar.cy - bar.h * 0.5f);
                b.lift = Math.min(b.lift, 0.3f * above);
                b.maxSwell = Math.min(b.maxSwell, Math.min(0.5f * above / Math.max(1f, b.inkUp), 1.6f * above / bar.w));
            }
        }
    }

    /**
     * Scales every arrival by the look's motion: distances, zooms, overshoot and speed. At 0 the
     * words simply fade in, quickly and whole.
     */
    private void soften(float k) {
        if (k == 1f) return;
        float whole = Math.min(1f, k);
        for (Box b : boxes) {
            b.inDx *= k;
            b.inDy *= k;
            b.inSx = Math.max(0.05f, 1f + (b.inSx - 1f) * k);
            b.inSy = Math.max(0.05f, 1f + (b.inSy - 1f) * k);
            b.inSkew *= k;
            b.inRot *= k;
            b.track *= k;
            b.rise *= k;
            b.inRotX *= whole;
            b.inRotY *= whole;
            b.inZ *= k;
            b.zeta = overshoot(b.zeta, k);
            b.omega *= 0.8f + 0.2f * k;
            if (b.start > b.wordStart) b.start = b.wordStart + (b.start - b.wordStart) * Math.min(1f, 2f * k);
            if (k < 0.05f) b.masked = false;
        }
        if (bubbles != null) {
            for (Bubble b : bubbles) {
                b.inDx *= k;
                b.inDy *= k;
                b.inSx = Math.max(0.02f, 1f + (b.inSx - 1f) * whole);
                b.inSy = Math.max(0.02f, 1f + (b.inSy - 1f) * whole);
                b.inSkew *= k;
                b.inRot *= k;
                b.zeta = overshoot(b.zeta, k);
            }
        }
        whipDeg *= whole;
    }

    private static float overshoot(float zeta, float k) {
        return Math.max(0.45f, Math.min(1f, 1f - (1f - zeta) * k));
    }

    private static StageLayout make(String style, String entrance, Page p, List<Box> boxes, List<Link> links, float anchorSize) {
        StageLayout lay = new StageLayout(style, entrance, boxes.toArray(new Box[0]),
                p.look.links ? links.toArray(new Link[0]) : new Link[0], p.w, p.h, p.line.start, p.line.end, anchorSize, p.seed);
        lay.wordColors = p.colors;
        return lay;
    }

    // ------------------------------------------------------------------ block modes

    /** Poster, Impact, Slice, Whip, Echo, Cinema and the single-line form of Sing. */
    private static StageLayout buildBlock(String style, Page p) {
        boolean poster = Scene.POSTER.equals(style), impact = Scene.IMPACT.equals(style), cinema = Scene.CINEMA.equals(style);
        boolean slice = Scene.SLICE.equals(style), whip = Scene.WHIP.equals(style), echo = Scene.ECHO.equals(style);
        String own = impact ? "slam" : slice ? "slice" : whip ? "whip" : echo ? "echo" : "rise";
        boolean auto = "auto".equals(p.look.entrance);
        String entrance = auto ? own : p.look.entrance;
        boolean echoes = "echo".equals(entrance);
        float echoStep = p.tall ? 0.16f : 0.12f;
        int echoCount = 4;

        Typeset.Spec sp = new Typeset.Spec();
        sp.left = p.left;
        sp.right = p.right;
        sp.top = p.top;
        sp.bottom = p.bottom;
        sp.centerY = p.midY;
        sp.scale = p.scale;
        sp.maxCap = (p.tall ? 0.19f : 0.40f) * p.h;
        float want = 0.62f, small = 1f;
        if (poster) {
            sp.align = Typeset.LEFT;
            sp.gutter = 0.20f;
            sp.top = Math.max(sp.top, 0.115f * p.h);         // the running head stands above it
        } else if (impact) {
            sp.gutter = 0.14f;
            sp.over = 1.8f;
            sp.quiet = 0.8f;
        } else if (slice) {
            sp.align = Typeset.ALTERNATE;
            sp.fill = 0.88f;
            sp.soloHero = true;
            sp.over = 1.35f;
            small = 0.62f;
        } else if (whip) {
            sp.align = (p.seed & 1) == 0 ? Typeset.STAIR : Typeset.STAIR_BACK;    // the way the page swings in
            sp.fill = 0.86f;
            sp.over = 1.3f;
            small = 0.62f;
            if (!p.tall) want = 0.74f;                    // one more step makes it a staircase on a wide page
        } else if (echo) {
            sp.soloHero = true;
            sp.over = p.tall ? 0.95f : 0.48f;
            if (!p.tall) sp.maxCap *= 0.7f;               // the copies above the word need the height
            sp.quiet = 0.48f;
            small = 0.72f;
        } else if (cinema) {
            sp.gutter = 0.36f;
            sp.over = 1.25f;
            sp.fill = 0.94f;
            want = 0.56f;
            small = 0.70f;
        } else {
            sp.gutter = 0.45f;
            sp.fill = 0.9f;
            sp.maxCap *= 0.6f;
            want = 0.40f;
        }
        sp.wantH = Math.min(want * Math.max(1f, p.vibe.typeScale) * p.h, sp.bottom - sp.top);
        // the bar's padding is the same on every side; both modes that use it set the hero on one
        sp.barPad = poster || impact ? 0.13f : 0f;
        if (echoes) sp.headroom = echoCount * echoStep;

        int[] role = new int[p.n];
        float[] weight = new float[p.n];
        for (int i = 0; i < p.n; i++) {
            role[i] = cinema ? (i == p.hero ? 4 : 3) : (p.line.backing ? 1 : 0);
            weight[i] = i != p.hero && Typeset.quiet(p.line.words[i].text) ? small : 1f;
        }
        Typeset.Words s = new Typeset.Words(p.line, role, weight, p.hero, p.ty);
        Typeset.Block b = p.ty.stack(s, sp);

        int accent = Palette.vivid(p.accent(0), 0.66f, 0.95f);
        int ink = inkOn(accent);
        float deg = (p.seed & 1) == 0 ? 90f : -90f;
        List<Box> boxes = new ArrayList<>();
        for (int k = 0; k + 1 < b.rows.length; k++) {
            boolean heroRow = p.hero >= b.rows[k] && p.hero < b.rows[k + 1];
            for (int i = b.rows[k]; i < b.rows[k + 1]; i++) {
                boolean hero = i == p.hero;
                Entry in = arrival(entrance, p, i, k, hero, deg);
                if (auto && poster) {
                    in.dx = (k % 2 == 0 ? -1f : 1f) * 0.045f * p.w * (0.55f + 0.5f * p.energy);
                    in.track = p.vibe.track;
                } else if (auto && cinema) {
                    in.rise = 0.06f;
                    in.track = 0.20f;
                    in.omega = omegaFor(11f, p.energy);
                    in.zeta = 1f;
                }
                // hollow rows need the bar's row solid beside them, or the bar floats
                in.outline = poster && !heroRow && (k + (heroRowOf(b, p.hero) & 1)) % 2 == 1;
                boolean onBar = hero && sp.barPad > 0f;
                if (onBar) {
                    // dark type is only legible on its bar, so it arrives inside it: the bar does the travelling
                    in.dx = 0f;
                    in.rise = Math.min(in.rise, 0.14f);
                    in.sx = Math.min(in.sx, 1.32f);
                    in.sy = in.sx;
                }
                int before = boxes.size();
                addWord(boxes, p, i, b.cx[i], b.cy[i], b.size[i], b.tw[i], 0f, onBar ? ink : p.colors[i], role[i], in);
                if (onBar) {
                    for (int q = before; q < boxes.size(); q++) {
                        boxes.get(q).onBar = true;
                        boxes.get(q).highlight = false;
                    }
                }
            }
        }
        StageLayout lay = make(style, entrance, p, boxes, new ArrayList<Link>(), b.size[p.hero]);
        if (sp.barPad > 0f) lay.bubbles = new Bubble[]{bar(p, s, b, accent)};
        if (poster) {
            Watermark wm = new Watermark();
            wm.text = p.line.words[p.hero].text;
            wm.size = 0.46f * p.h;
            wm.alpha = 0.075f;
            wm.phase = (p.seed % 628) / 100f;
            lay.watermark = wm;
        }
        if ("whip".equals(entrance)) lay.whipDeg = deg;
        if (echoes) {
            lay.echoCount = echoCount;
            lay.echoStep = echoStep;
        }
        return lay;
    }

    private static int heroRowOf(Typeset.Block b, int hero) {
        int k = 0;
        while (hero >= b.rows[k + 1]) k++;
        return k;
    }

    /** The arrivals a block mode can use, by the names in Look.ENTRANCES. */
    private static Entry arrival(String entrance, Page p, int i, int row, boolean hero, float deg) {
        Entry in = new Entry();
        float e = p.energy, side = row % 2 == 0 ? -1f : 1f;
        if ("slam".equals(entrance)) {
            // the whole word drops onto the page at once, lands and gives a little
            in.unit = true;
            in.sx = hero ? 1.75f : 1.55f;
            in.sy = in.sx;
            in.stagger = 0f;
            in.rise = 0f;
            in.omega = omegaFor(25f, e);
            in.zeta = 0.76f;
        } else if ("slice".equals(entrance)) {
            in.stagger = hero ? 0f : 0.4f;
            in.rise = 0f;
            in.dx = hero ? 0f : side * 0.07f * p.w;
            in.omega = omegaFor(hero ? 26f : 18f, e);
            in.zeta = hero ? 1f : p.vibe.zeta;
        } else if ("whip".equals(entrance)) {
            in.unit = true;
            in.stagger = 0f;
            in.rise = 0f;
            in.rot = deg * 0.35f;
            in.dx = Math.signum(deg) * 0.05f * p.w;
            in.sx = 0.94f;
            in.sy = in.sx;
            in.omega = omegaFor(20f, e);
            in.zeta = 0.82f;
        } else if ("glitch".equals(entrance)) {
            // a hard cut: the view breaks the letters up for the first moments
            in.stagger = 0.5f;
            in.rise = 0f;
            in.omega = 46f;
        } else if ("echo".equals(entrance)) {
            in.rise = hero ? 0.10f : 0.45f;
            in.stagger = hero ? 0.3f : 1f;
            in.omega = omegaFor(hero ? 20f : 16f, e);
        } else {
            in.rise = 0.45f;
            in.omega = omegaFor(14f, e);
            in.zeta = p.vibe.zeta;
        }
        return in;
    }

    /** WCAG relative luminance (0..1) of an RGB colour. */
    static float relativeLuminance(int rgb) {
        return 0.2126f * linear((rgb >> 16) & 255) + 0.7152f * linear((rgb >> 8) & 255) + 0.0722f * linear(rgb & 255);
    }

    private static float linear(int c) {
        float v = c / 255f;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
    }

    /** Near-black or white type, whichever reads better on a fill: at least 4.4:1 on any colour. */
    static int inkOn(int fill) {
        float l = relativeLuminance(fill) + 0.05f;
        float onBlack = l / (relativeLuminance(0x0B0A09) + 0.05f), onWhite = 1.05f / l;
        return onWhite > onBlack ? 0xFFFFFFFF : 0xFF0B0A09;
    }

    /** The filled bar behind the hero: the same distance from the ink on all four sides. */
    private static Bubble bar(Page p, Typeset.Words s, Typeset.Block b, int color) {
        int i = p.hero;
        float size = b.size[i], pad = b.barPad;
        float base = b.base[heroRowOf(b, i)];
        float top = base - s.up[i] * size - pad, bottom = base + s.down[i] * size + pad;
        float left = b.cx[i] - b.tw[i] * 0.5f + s.bearL[i] * size - pad;
        float right = b.cx[i] + b.tw[i] * 0.5f - s.bearR[i] * size + pad;
        Bubble bar = new Bubble();
        bar.cx = (left + right) * 0.5f;
        bar.cy = (top + bottom) * 0.5f;
        bar.w = right - left;
        bar.h = bottom - top;
        bar.color = color;
        bar.wordIndex = i;
        bar.start = p.line.words[i].start - 0.09f;
        bar.inSx = 0.02f;
        bar.omega = omegaFor(26f, p.energy);
        bar.zeta = 1f;
        bar.wipe = true;
        return bar;
    }

    // ------------------------------------------------------------------ free modes

    /**
     * Drift and Depth: the line falls down the page phrase by phrase, swinging from side to side,
     * each phrase leaning a little, joined by curves. Depth adds real distance: the hero stands
     * nearest the eye and everything swings in from far away.
     */
    private static StageLayout buildFlow(String style, Page p) {
        boolean depth = Scene.DEPTH.equals(style);
        int n = p.n;
        float e = p.energy;
        Rng r = new Rng(p.seed + (depth ? 77 : 0));
        boolean hollow = r.next() < p.vibe.heroOutline;
        float spread = p.look.spread, lean = p.look.tilt;

        int[] role = new int[n];
        float[] weight = new float[n], zRest = new float[n], zoom = new float[n];
        for (int i = 0; i < n; i++) {
            role[i] = p.freeRole(i);
            weight[i] = i == p.hero ? 1f : Typeset.quiet(p.line.words[i].text) ? 0.46f : 0.54f + 0.20f * p.presence(i);
            zRest[i] = depth ? (p.presence(i) - 0.55f) * 0.24f * p.U : 0f;
            zoom[i] = zoomAt(zRest[i], p.w, p.h);
        }
        Typeset.Words s = new Typeset.Words(p.line, role, weight, p.hero, p.ty);
        int want = p.tall ? Math.max(Math.min(n, 3), Math.round(n / 1.9f)) : n <= 2 ? n : n <= 5 ? 2 : n <= 9 ? 3 : 4;
        int[] rows = p.ty.breakRows(s, Math.min(want, 7), true, null);
        int R = rows.length - 1;

        float W = p.right - p.left, H = p.bottom - p.top;
        float[] size = new float[R], ang = new float[R], up = new float[R], down = new float[R], wide = new float[R];
        float turn = r.next() < 0.5f ? -1f : 1f;
        int heroRow = 0;
        for (int k = 0; k < R; k++) if (p.hero >= rows[k]) heroRow = k;
        float maxCap = (p.tall ? 0.16f : 0.31f) * p.h, big = Math.max(1f, p.scale), small = Math.min(1f, p.scale);
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < R; k++) {
                if ((k == heroRow) != (pass == 0)) continue;           // the hero's row sets the scale
                ang[k] = clamp((2.5f + 5.5f * r.next()) * (k % 2 == 0 ? turn : -turn) * lean, 16f);
                float biggest = 0f;
                for (int i = rows[k]; i < rows[k + 1]; i++) biggest = Math.max(biggest, weight[i] * p.ty.cap(role[i]));
                float em = p.ty.rowEm(s, rows[k], rows[k + 1]);
                float share = k == heroRow ? Math.min(0.94f, big * (p.tall ? 0.90f : 0.64f)) : big * (p.tall ? 0.66f : 0.56f);
                size[k] = Math.min(share * W / em, maxCap * big / biggest);
                if (k != heroRow) {
                    float heaviest = 0f;
                    for (int i = rows[k]; i < rows[k + 1]; i++) heaviest = Math.max(heaviest, weight[i]);
                    size[k] = Math.min(size[k], (s.allQuiet(rows[k], rows[k + 1]) ? 0.44f : 0.82f) * size[heroRow] / heaviest);
                }
            }
        }
        float total = 0f, typeH = 0f;
        for (int k = 0; k < R; k++) {
            extents(p, s, rows, k, ang[k], size[k], up, down, wide);
            total += up[k] + down[k];
            typeH += size[k] * 0.5f;
        }
        float mean = typeH / R;
        float f = Math.min(1f, H / (total + 0.30f * mean * (R - 1))) * small;
        total = 0f;
        for (int k = 0; k < R; k++) {
            size[k] *= f;
            extents(p, s, rows, k, ang[k], size[k], up, down, wide);
            total += up[k] + down[k];
        }
        mean *= f;
        // the space between phrases: enough to use the height, never so much that the line falls apart
        float gap = 0f;
        if (R > 1) {
            gap = ((p.tall ? 0.66f : 0.86f) * H - total) / (R - 1);
            gap = Math.max(0.35f * mean, Math.min(3.2f * mean, gap)) * spread;
            gap = Math.max(0f, Math.min(gap, (H - total) / (R - 1)));
        }
        float all = total + gap * (R - 1);

        float[] cx = new float[n], cy = new float[n], tw = new float[n], rot = new float[n], drawn = new float[n];
        float y = Math.max(p.top, Math.min(p.bottom - all, p.midY - all * 0.5f));
        float swing = Math.min(1f, (depth ? 0.45f : 0.80f) * spread);
        float side = r.next() < 0.5f ? -1f : 1f;
        for (int k = 0; k < R; k++) {
            float slack = Math.max(0f, W - wide[k]);
            float mid = p.left + wide[k] * 0.5f + slack * (0.5f + 0.5f * (R == 1 ? 0f : side) * swing);
            side = -side;
            float baseY = y + up[k];
            y = baseY + down[k] + gap;
            float rad = (float) Math.toRadians(ang[k]);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            float x = -0.5f * p.ty.rowEm(s, rows[k], rows[k + 1]) * size[k];
            for (int i = rows[k]; i < rows[k + 1]; i++) {
                float sz = size[k] * weight[i];
                drawn[i] = sz / zoom[i];
                tw[i] = p.ty.width(p.line.words[i].text, drawn[i], role[i]) * zoom[i];
                float along = x + tw[i] * 0.5f, lift = p.ty.baseline(role[i]) * sz;
                cx[i] = mid + along * cos + lift * sin;
                cy[i] = baseY + along * sin - lift * cos;
                rot[i] = ang[k];
                x += tw[i] + (i + 1 < rows[k + 1] ? p.ty.gap(s, i) * size[k] : 0f);
            }
        }

        List<Box> boxes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Entry in = new Entry();
            float ux, uy;
            if (i == 0) {
                double a = Math.toRadians((r.next() * 44f - 22f) + (r.next() < 0.5f ? 180f : 0f));
                ux = (float) Math.cos(a);
                uy = (float) Math.sin(a);
            } else {
                float len = Math.max(1f, (float) Math.hypot(cx[i] - cx[i - 1], cy[i] - cy[i - 1]));
                ux = (cx[i] - cx[i - 1]) / len;
                uy = (cy[i] - cy[i - 1]) / len;
            }
            in.zeta = p.vibe.zeta;
            in.track = p.vibe.track;
            in.omega = omegaFor(15.5f - 3.5f * p.presence(i), e);
            if (i == p.hero) {
                // the hero does not fly: it rises out of its own baseline
                in.masked = true;
                in.outline = hollow;
                in.stagger = 1.2f;
            } else {
                float travel = p.U * (0.025f + 0.05f * p.presence(i)) * (0.55f + 0.60f * e);
                in.dx = -ux * travel;
                in.dy = -uy * travel;
                in.sx = 1f + (0.05f + 0.12f * e) * (0.5f + r.next());
                in.sy = in.sx;
                in.skew = (r.next() - 0.5f) * (5f + 10f * e);
                in.rot = (r.next() - 0.5f) * (5f + 11f * e);
            }
            if (depth) {
                in.zRest = zRest[i];
                in.zoom = zoom[i];
                in.inZ = -0.34f * p.U;
                in.rotX = -(40f + 22f * e) * (r.next() < 0.5f ? 1f : -1f);
                in.rotY = (r.next() < 0.5f ? -1f : 1f) * (18f + 16f * e);
            }
            addWord(boxes, p, i, cx[i], cy[i], drawn[i], tw[i], rot[i], p.colors[i], role[i], in);
        }
        List<Link> links = new ArrayList<>();
        float[] shown = new float[n];
        for (int i = 0; i < n; i++) shown[i] = drawn[i] * zoom[i];
        addCurves(links, p, r, rows, new Placed(p, cx, cy, tw, shown, rot));
        return make(style, "auto", p, boxes, links, drawn[p.hero]);
    }

    /** How much Depth's projection enlarges a word standing z px in front of the page. */
    static float zoomAt(float z, float w, float h) {
        return 1f + z / (0.95f * Math.min(w, h));
    }

    /** Page extents of row k when it leans: above and below the middle of its baseline, and its width. */
    private static void extents(Page p, Typeset.Words s, int[] rows, int k, float deg, float size,
                                float[] up, float[] down, float[] wide) {
        float a = 0f, d = 0f;
        for (int i = rows[k]; i < rows[k + 1]; i++) {
            a = Math.max(a, s.up[i] * s.weight[i] * size);
            d = Math.max(d, s.down[i] * s.weight[i] * size);
        }
        float rad = (float) Math.toRadians(Math.abs(deg));
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float half = 0.5f * p.ty.rowEm(s, rows[k], rows[k + 1]) * size;
        up[k] = half * sin + a * cos;
        down[k] = half * sin + d * cos;
        wide[k] = 2f * (half * cos + Math.max(a, d) * sin);
    }

    /**
     * Scatter: a collage. Every word has its own size and lean, small ones may stand upright, and
     * they are packed down the page in reading order so the picture is loose but still reads.
     * Glitch uses the same composition; the view breaks its letters up.
     */
    private static StageLayout buildScatter(String style, Page p) {
        boolean glitch = Scene.GLITCH.equals(style);
        int n = p.n;
        float e = p.energy, spread = p.look.spread, lean = p.look.tilt;
        Rng r = new Rng(glitch ? (p.seed ^ 0x51ed) + 23 : p.seed + 23);
        boolean hollow = r.next() < p.vibe.heroOutline;
        float W = p.right - p.left, H = p.bottom - p.top;

        int[] role = new int[n];
        float[] weight = new float[n], rot = new float[n];
        boolean stood = lean <= 0.25f;
        for (int i = 0; i < n; i++) {
            role[i] = p.freeRole(i);
            String word = p.line.words[i].text;
            boolean quiet = Typeset.quiet(word);
            // a short line has room for bigger supporting words
            float room = n <= 4 ? 1.2f : 1f;
            weight[i] = i == p.hero ? 1f : quiet ? 0.34f + 0.10f * r.next() : room * (0.46f + 0.24f * p.presence(i) + 0.10f * r.next());
            // one word of the collage may stand on its side: more than one is a puzzle
            boolean upright = r.next() < 0.45f && !stood && !quiet && i != p.hero && word.length() >= 3 && word.length() <= 6;
            stood |= upright;
            rot[i] = upright ? -90f + (r.next() * 6f - 3f) * lean : clamp((r.next() * 18f - 9f) * lean, 20f);
        }
        Typeset.Words s = new Typeset.Words(p.line, role, weight, p.hero, p.ty);
        int want = p.tall ? Math.max(Math.min(n, 3), Math.round(n / 1.7f)) : n <= 2 ? 1 : n <= 6 ? 2 : n <= 10 ? 3 : 4;
        int[] rows = p.ty.breakRows(s, Math.min(want, 8), true, null);
        int R = rows.length - 1;

        // half extents of every word on the page, at a size that lets the hero span most of it
        float heroRad = (float) Math.toRadians(rot[p.hero]);
        float big = Math.max(1f, p.scale), small = Math.min(1f, p.scale);
        float unit = Math.min((p.tall ? 0.94f : Math.min(0.94f, 0.56f * big)) * W
                        / (s.em[p.hero] * (float) Math.cos(heroRad) + s.up[p.hero] * Math.abs((float) Math.sin(heroRad))),
                (p.tall ? 0.17f : 0.30f) * p.h * big / p.ty.cap(role[p.hero]));
        float[] size = new float[n], hx = new float[n], hy = new float[n];
        float[] cx = new float[n], cy = new float[n], tw = new float[n];
        float f = 1f, total = 0f, gapY = 0f;
        float[] rowH = new float[R], rowW = new float[R];
        for (int pass = 0; pass < 2; pass++) {                 // measure, then set at the size that fits
            total = 0f;
            float widest = 0f;
            for (int k = 0; k < R; k++) {
                rowH[k] = 0f;
                rowW[k] = 0f;
                for (int i = rows[k]; i < rows[k + 1]; i++) {
                    size[i] = unit * weight[i] * f;
                    tw[i] = p.ty.width(p.line.words[i].text, size[i], role[i]);
                    float rad = (float) Math.toRadians(rot[i]);
                    float c = Math.abs((float) Math.cos(rad)), sn = Math.abs((float) Math.sin(rad));
                    float inkH = (s.up[i] + s.down[i]) * size[i];
                    hx[i] = (tw[i] * c + inkH * sn) * 0.5f;
                    hy[i] = (tw[i] * sn + inkH * c) * 0.5f;
                    rowH[k] = Math.max(rowH[k], 2f * hy[i]);
                    rowW[k] += 2f * hx[i] + (i > rows[k] ? collageGap(size[i - 1], size[i], spread, p) : 0f);
                }
                total += rowH[k];
                widest = Math.max(widest, rowW[k]);
            }
            gapY = 0.20f * unit * f * p.ty.cap(role[p.hero]) * spread;
            if (pass == 0) f = 0.995f * small * Math.min(1f, Math.min(W / widest, H / (total + gapY * (R - 1))));
        }
        if (R > 1) {
            float roomy = ((p.tall ? 0.62f : 0.80f) * H - total) / (R - 1);
            gapY = Math.min((H - total) / (R - 1), Math.max(gapY, Math.min(roomy, 3.6f * gapY)));
        }
        float all = total + gapY * (R - 1);
        float y = Math.max(p.top, Math.min(p.bottom - all, p.midY - all * 0.5f));
        float side = r.next() < 0.5f ? -1f : 1f;
        for (int k = 0; k < R; k++) {
            float slack = Math.max(0f, W - rowW[k]);
            float x = p.left + slack * (0.5f + 0.5f * side * Math.min(1f, (0.45f + 0.5f * r.next()) * spread));
            side = -side;
            for (int i = rows[k]; i < rows[k + 1]; i++) {
                if (i > rows[k]) x += collageGap(size[i - 1], size[i], spread, p);
                float loose = rowH[k] - 2f * hy[i];
                float midX = x + hx[i], midY = y + hy[i] + loose * (0.2f + 0.6f * r.next());
                x += 2f * hx[i];
                // hx, hy surround the ink; the box is centred a little higher or lower than that
                float rad = (float) Math.toRadians(rot[i]);
                float off = (p.ty.baseline(role[i]) - (s.up[i] - s.down[i]) * 0.5f) * size[i];
                cx[i] = midX + off * (float) Math.sin(rad);
                cy[i] = midY - off * (float) Math.cos(rad);
            }
            y += rowH[k] + gapY;
        }

        List<Box> boxes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Entry in = new Entry();
            double a = Math.toRadians(r.next() * 360.0);
            in.zeta = p.vibe.zeta;
            in.track = p.vibe.track;
            in.omega = omegaFor(15f - 3f * p.presence(i), e);
            if (i == p.hero) {
                in.masked = true;
                in.outline = hollow;
                in.stagger = 1.2f;
            } else {
                float travel = p.U * (0.025f + 0.05f * p.presence(i)) * (0.55f + 0.60f * e);
                in.dx = -(float) Math.cos(a) * travel;
                in.dy = -(float) Math.sin(a) * travel;
                in.sx = 1f + (0.05f + 0.11f * e) * (0.4f + r.next());
                in.sy = in.sx;
                in.skew = (r.next() - 0.5f) * (4.5f + 9f * e);
                in.rot = (r.next() - 0.5f) * (6f + 12f * e);
            }
            addWord(boxes, p, i, cx[i], cy[i], size[i], tw[i], rot[i], p.colors[i], role[i], in);
        }
        List<Link> links = new ArrayList<>();
        addCurves(links, p, r, rows, new Placed(p, cx, cy, tw, size, rot));
        return make(style, glitch ? "glitch" : "auto", p, boxes, links, size[p.hero]);
    }

    /** Space between two words of a collage: more than a word space, because they lean differently. */
    private static float collageGap(float a, float b, float spread, Page p) {
        return 0.5f * (a + b) * (0.12f * spread + 0.22f * p.look.spacing);
    }

    /**
     * Angle: one strong diagonal. The whole block leans the same way, its rows step along the slope
     * and slide in from opposite ends of it.
     */
    private static StageLayout buildAngle(Page p) {
        int n = p.n;
        float e = p.energy;
        Rng r = new Rng(p.seed + 11);
        // rising to the right most of the time: that is the direction that reads as energy
        float deg = clamp((5.5f + 3.5f * r.next()) * (r.next() < 0.72f ? -1f : 1f) * p.look.tilt, 18f);
        float rad = (float) Math.toRadians(deg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);

        int[] role = new int[n];
        float[] weight = new float[n];
        for (int i = 0; i < n; i++) {
            role[i] = p.freeRole(i);
            weight[i] = i == p.hero ? 1f : Typeset.quiet(p.line.words[i].text) ? 0.52f : 0.74f + 0.14f * p.presence(i);
        }
        Typeset.Words s = new Typeset.Words(p.line, role, weight, p.hero, p.ty);
        Typeset.Spec sp = new Typeset.Spec();
        float W = p.right - p.left, H = p.bottom - p.top;
        float want = 0.60f * p.h * Math.min(1.15f, Math.max(1f, p.vibe.typeScale));
        // a leaning block needs a narrower measure: its corners reach further than its rows
        float measure = Math.min(W, (W - want * Math.abs(sin)) / cos);
        float half = Math.max(0.55f * W, measure) * 0.5f;
        sp.left = p.w * 0.5f - half;
        sp.right = p.w * 0.5f + half;
        sp.top = p.midY - 0.5f * H;
        sp.bottom = p.midY + 0.5f * H;
        sp.centerY = p.midY;
        sp.wantH = want;
        sp.scale = p.scale;
        sp.maxCap = (p.tall ? 0.17f : 0.34f) * p.h;
        sp.align = Typeset.ALTERNATE;
        sp.fill = Math.max(0.80f, 1f - 0.10f * p.look.spread);
        sp.over = 1.3f;
        sp.quiet = 0.7f;
        sp.gutter = 0.24f + 0.12f * p.look.spread;
        Typeset.Block b = p.ty.stack(s, sp);

        float bw = b.right - b.left, bh = b.bottom - b.top;
        // the measure was a guess at the block's height; now that it is known, use the page
        float tallest = 0f;
        for (float size : b.rowSize) tallest = Math.max(tallest, size * p.ty.cap(role[p.hero]));
        float f = Math.min(Math.max(1f, 1.15f * sp.maxCap * p.scale / tallest),
                Math.min(W * Math.min(1f, p.scale) / (bw * cos + bh * Math.abs(sin)), H / (bw * Math.abs(sin) + bh * cos)));
        float ox = (b.left + b.right) * 0.5f, oy = (b.top + b.bottom) * 0.5f;
        float reach = 0.5f * f * (bw * Math.abs(sin) + bh * cos);
        float midY = Math.max(p.top + reach, Math.min(p.bottom - reach, p.midY));
        float[] cx = new float[n], cy = new float[n], tw = new float[n], size = new float[n];
        List<Box> boxes = new ArrayList<>();
        for (int k = 0; k + 1 < b.rows.length; k++) {
            boolean along = k % 2 == 1;
            for (int i = b.rows[k]; i < b.rows[k + 1]; i++) {
                float dx = (b.cx[i] - ox) * f, dy = (b.cy[i] - oy) * f;
                cx[i] = p.w * 0.5f + dx * cos - dy * sin;
                cy[i] = midY + dx * sin + dy * cos;
                size[i] = b.size[i] * f;
                tw[i] = p.ty.width(p.line.words[i].text, size[i], role[i]);
                Entry in = new Entry();
                in.omega = omegaFor(13.5f, e);
                if (along) {
                    // every other row runs in along the slope, the rest climb out of the row above
                    float travel = (0.14f * tw[i] + 0.06f * p.U) * (0.55f + 0.45f * p.presence(i)) * (0.6f + 0.5f * e);
                    in.dx = travel * cos;
                    in.dy = travel * sin;
                } else {
                    float travel = (0.18f * size[i] + 0.02f * p.U) * (0.6f + 0.5f * e);
                    in.dx = -sin * travel;
                    in.dy = cos * travel;
                }
                in.sx = along ? 1.10f + 0.13f * e : 1.04f + 0.08f * e;
                in.sy = 0.93f + 0.02f * e;
                in.skew = along ? 3.6f + 4.5f * e : -(2.2f + 3.6f * e);
                addWord(boxes, p, i, cx[i], cy[i], size[i], tw[i], deg, p.colors[i], role[i], in);
            }
        }
        List<Link> links = new ArrayList<>();
        float[] rot = new float[n];
        Arrays.fill(rot, deg);
        addArc(links, p, r, new Placed(p, cx, cy, tw, size, rot));
        return make(Scene.ANGLE, "auto", p, boxes, links, size[p.hero]);
    }

    /** Solo: one word at a time, as large as the page allows, with a karaoke row underneath. */
    private static StageLayout buildSolo(Page p) {
        float e = p.energy, W = p.right - p.left;
        float cyMid = p.midY;
        Rng r = new Rng(p.seed + 3);
        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        float biggest = 0f;
        for (int i = 0; i < p.n; i++) {
            LyricWord word = p.line.words[i];
            float tilt = (r.next() * 6f - 3f) * p.look.tilt;
            float rad = (float) Math.toRadians(Math.abs(tilt));
            float em = p.ty.em(word.text, 0), cap = p.ty.cap(0);
            float widest = W / (em * (float) Math.cos(rad) + cap * (float) Math.sin(rad));
            float size = Math.min(widest, Math.min(widest, (p.tall ? 0.21f : 0.36f) * p.h / cap) * p.scale);
            float tw = p.ty.width(word.text, size, 0);
            // centre the ink, not the em box
            float cy = cyMid + cap * size * 0.5f - p.ty.baseline(0) * size;
            Entry in = new Entry();
            in.dy = 0.03f * size;
            in.sx = 0.90f - 0.08f * e;
            in.sy = in.sx;
            in.skew = -(1.8f + 2.7f * e);
            in.rot = (r.next() - 0.5f) * (3f + 5f * e);
            in.omega = omegaFor(19f, e);
            in.zeta = p.vibe.zeta;
            addWord(boxes, p, i, p.w * 0.5f, cy, size, tw, tilt, p.colors[i], 0, in);
            biggest = Math.max(biggest, size);
            // each word gets a short curve that points at it from a new direction
            double a = Math.toRadians(r.next() * 360f);
            float far = 0.20f * p.U;
            float sx0 = p.w * 0.5f + (float) Math.cos(a) * (tw * 0.5f + far * 0.4f);
            float sy0 = cyMid + (float) Math.sin(a) * (cap * size * 0.5f + far);
            float[] edge = edgePoint(p.w * 0.5f, cyMid, tw, cap * size, tilt, sx0, sy0);
            links.add(thread(p, bentLink(sx0, sy0, edge[0], edge[1], 0.14f, r), i, 0.22f, 0.30f, 0.8f));
        }
        float side = r.next() < 0.5f ? -1f : 1f;
        // a wide arc above or below the words: they change, it stays
        links.add(dots(p, Curve.arc(p.w * 0.5f, cyMid, 0.40f * p.U, (side < 0f ? 200f : 20f) + 30f * r.next(),
                95f + 30f * r.next()), p.line.start, 1.1f));
        StageLayout lay = make(Scene.SOLO, "auto", p, boxes, links, biggest);
        // the karaoke row must hold the whole line, and stay clear of the player
        float all = 0f, gaps = 0.018f * p.w * (p.n - 1);
        for (int i = 0; i < p.n; i++) all += p.ty.em(p.line.words[i].text, 1);
        lay.soloMiniSize = Math.min((p.tall ? 0.024f : 0.036f) * p.h, Math.max(4f, (W - gaps) / all));
        lay.soloMiniY = (p.tall ? 0.80f : 0.84f) * p.h;
        return lay;
    }

    /**
     * Stairs: each phrase one step lower and further right. Wave: the same rows riding one long
     * swell. Both take the largest size at which every row still fits.
     */
    private static StageLayout buildSteps(String style, Page p) {
        boolean stairs = Scene.STAIRS.equals(style);
        float W = p.right - p.left, H = (p.bottom - p.top) * (stairs ? 0.92f : 0.80f), cap = p.ty.cap(0), e = p.energy;
        float amp = stairs ? 0f : (p.tall ? 0.022f : 0.035f) * p.h * Math.min(1.3f, p.look.tilt);
        float full = stairs ? 0.90f : 0.96f;
        int most = Math.min(p.n, p.tall ? 7 : 4);
        int[] best = null;
        float size = 0f, score = -1f;
        float[] reach = reach(p);
        float tallEm = reach[0] + reach[1], rowEm = tallEm * (stairs ? 1.16f : 1.24f) + 0.08f;
        for (int rows = Math.min(stairs ? 2 : 1, most); rows <= most; rows++) {
            int[] cut = even(p, rows);
            float widest = 0f;
            for (int k = 0; k < rows; k++) widest = Math.max(widest, rowEm(p, cut[k], cut[k + 1]));
            float sz = Math.min(full * W / widest, Math.min((H - 2f * amp) / (tallEm + rowEm * (rows - 1 + (stairs ? 0.34f : 0f))), (p.tall ? 0.15f : 0.30f) * p.h / cap));
            // a staircase needs steps: between two equal sizes, the one with more rows
            float sc = sz * (1f + (stairs ? 0.05f : 0.01f) * rows);
            if (sc > score) {
                score = sc;
                size = sz;
                best = cut;
            }
        }
        size *= Math.min(1f, p.scale);
        amp = Math.min(amp, 0.24f * cap * size);
        int rows = best.length - 1;
        float block = (tallEm + rowEm * (rows - 1 + (stairs ? 0.34f : 0f))) * size;
        float line = Math.max(p.top + amp, Math.min(p.midY - 0.5f * block, p.bottom - amp - block)) + reach[0] * size;     // a baseline
        float phase = 6.2831853f * new Rng(p.seed + 5).next();
        boolean down = stairs && (p.seed & 4) == 0;
        List<Box> boxes = new ArrayList<>();
        List<Link> links = new ArrayList<>();
        float base = size;
        for (int k = 0; k < rows; k++) {
            float em = rowEm(p, best[k], best[k + 1]);
            // the row with the anchor word is set larger, as far as its neighbours allow
            boolean strong = stairs && p.hero >= best[k] && p.hero < best[k + 1];
            size = strong ? Math.min(1.34f * base, Math.max(base, full * W * Math.min(1f, p.scale) / em)) : stairs ? 0.94f * base : base;
            float rw = em * size;
            if (strong) line += reach[0] * (size - base);
            float along = rows == 1 ? 0.5f : k / (float) (rows - 1);
            float x = p.left + (stairs ? (down || rows == 1 ? along : 1f - along) : 0.5f) * (W - rw);
            for (int i = best[k]; i < best[k + 1]; i++) {
                float tw = p.ty.width(p.line.words[i].text, size, 0), cx = x + tw * 0.5f;
                float a = 6.2831853f * 0.9f * cx / p.w + phase;
                float y = line + amp * (float) Math.sin(a) - p.ty.baseline(0) * size;
                float deg = stairs ? 0f : clamp((float) Math.toDegrees(Math.atan(amp * 6.2831853f * 0.9f / p.w * Math.cos(a))), 7f);
                Entry in = new Entry();
                in.omega = omegaFor(13f, e);
                if (stairs) {
                    in.dy = -(0.35f + 0.25f * e) * size;
                    in.zeta = Math.min(1f, p.vibe.zeta + 0.05f);
                } else {
                    in.dy = (0.30f + 0.2f * e) * size;
                    in.rot = 7f;
                }
                in.sx = 1.05f;
                in.sy = 0.94f;
                addWord(boxes, p, i, cx, y, size, tw, deg, p.colors[i], 0, in);
                x += tw + 1.02f * p.ty.gapEm(0, false) * size;
            }
            line += rowEm * base + (strong ? reach[1] * (size - base) : 0f);
        }
        return make(style, "auto", p, boxes, links, base);
    }

    /** How far the line's ink reaches above and below its baseline, em: Hindi signs stand taller than capitals. */
    private static float[] reach(Page p) {
        float up = p.ty.cap(0), down = 0.05f;
        for (int i = 0; i < p.n; i++) {
            float[] ink = p.ty.ink(p.line.words[i].text, 0);
            up = Math.max(up, ink[0]);
            down = Math.max(down, ink[1]);
        }
        return new float[]{up, down};
    }

    /** Words divided into rows of about equal width, in order. */
    private static int[] even(Page p, int rows) {
        int[] cut = new int[rows + 1];
        cut[rows] = p.n;
        float all = rowEm(p, 0, p.n);
        for (int k = 1, i = 1; k < rows; k++) {
            i = Math.max(i, cut[k - 1] + 1);
            while (i < p.n - (rows - k) && rowEm(p, 0, i) + 0.5f * p.ty.em(p.line.words[i].text, 0) < all * k / rows) i++;
            cut[k] = i;
        }
        return cut;
    }

    private static float rowEm(Page p, int from, int to) {
        float em = 0f;
        for (int i = from; i < to; i++) em += p.ty.em(p.line.words[i].text, 0) + (i > from ? 1.02f * p.ty.gapEm(0, false) : 0f);
        return em;
    }

    /** Spine: the strongest word stands upright along one edge, as on a book; the rest reads beside it. */
    private static StageLayout buildSpine(Page p) {
        if (p.n < 3 || LyricParser.isRightToLeft(p.line.text)) return buildSteps(Scene.STAIRS, p);
        float W = p.right - p.left, H = p.bottom - p.top, cap = p.ty.cap(0), e = p.energy;
        String hero = p.line.words[p.hero].text;
        float tall = Math.min(0.88f * H / p.ty.em(hero, 0), (p.tall ? 0.27f : 0.20f) * W / cap) * Math.min(1f, p.scale);
        float len = p.ty.width(hero, tall, 0);
        float[] ink = p.ty.ink(hero, 0).clone(), reach = reach(p);
        float edge = 0.07f * tall;                              // it leans out while it is sung
        float foot = p.left + edge + Math.max(cap, ink[0]) * tall;
        float x0 = foot + Math.max(0.02f, ink[1]) * tall + edge + 0.03f * W, room = p.right - x0;
        // the other words, one row each unless two short ones fit together
        List<int[]> rows = new ArrayList<>();
        float widest = 0f;
        for (int i = 0; i < p.n; i++) {
            if (i == p.hero) continue;
            int[] last = rows.isEmpty() ? null : rows.get(rows.size() - 1);
            if (last != null && last[1] == i && last[1] - last[0] < 2 && rowEm(p, last[0], i + 1) < 4.2f) last[1] = i + 1;
            else rows.add(new int[]{i, i + 1});
        }
        for (int[] r : rows) widest = Math.max(widest, rowEm(p, r[0], r[1]));
        int n = rows.size();
        float tallEm = reach[0] + reach[1], rowEm = tallEm * 1.20f + 0.08f;
        float size = Math.min(room / widest, Math.min(0.94f * H, Math.max(len, 0.5f * H)) / (tallEm + rowEm * (n - 1))) * Math.min(1f, p.scale);
        size = Math.min(size, 0.75f * tall);
        List<Box> boxes = new ArrayList<>();
        float mid = Math.max(p.top + 0.5f * len, Math.min(p.bottom - 0.5f * len, p.midY));
        Entry up = new Entry();
        up.dy = 0.12f * len;
        up.omega = omegaFor(11f, e);
        List<Box> spine = new ArrayList<>();
        addWord(spine, p, p.hero, foot - p.ty.baseline(0) * tall, mid, tall, len, -90f, p.colors[p.hero], 0, up);
        float block = (tallEm + rowEm * (n - 1)) * size;
        float top = mid + 0.5f * len - block;                   // the rows end where the upright word begins
        if (block > len) top = mid - 0.5f * block;
        top = Math.max(p.top, Math.min(top, p.bottom - block));
        int k = 0;
        for (int[] r : rows) {
            float x = x0, y = top + (reach[0] + rowEm * k++) * size - p.ty.baseline(0) * size;
            for (int i = r[0]; i < r[1]; i++) {
                if (i > p.hero && !spine.isEmpty()) {           // boxes stay in singing order
                    boxes.addAll(spine);
                    spine.clear();
                }
                float tw = p.ty.width(p.line.words[i].text, size, 0);
                Entry in = new Entry();
                in.dx = 0.22f * size;
                in.sx = 1.06f;
                in.omega = omegaFor(13f, e);
                addWord(boxes, p, i, x + tw * 0.5f, y, size, tw, 0f, p.colors[i], 0, in);
                x += tw + 1.02f * p.ty.gapEm(0, false) * size;
            }
        }
        boxes.addAll(spine);
        return make(Scene.SPINE, "auto", p, boxes, new ArrayList<Link>(), tall);
    }

    // ------------------------------------------------------------------ curves

    /** Where the words of a free layout ended up, so that curves can keep out of their way. */
    private static final class Placed {
        final Page p;
        final float[] cx, cy, tw, size, rot, cap;

        Placed(Page p, float[] cx, float[] cy, float[] tw, float[] size, float[] rot) {
            this.p = p;
            this.cx = cx;
            this.cy = cy;
            this.tw = tw;
            this.size = size;
            this.rot = rot;
            this.cap = new float[p.n];
            for (int i = 0; i < p.n; i++) cap[i] = p.ty.cap(p.freeRole(i)) * size[i];
        }

        /** How many points of a curve lie on a word or outside the page. */
        int hits(Curve c) {
            int hits = 0;
            float edge = 0.012f * p.U;
            for (int k = 0; k < c.xs.length; k++) {
                float x = c.xs[k], y = c.ys[k];
                boolean hit = x < edge || y < edge || x > p.w - edge || y > p.h - edge;
                for (int i = 0; i < p.n && !hit; i++) {
                    float rad = (float) Math.toRadians(rot[i]);
                    float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
                    float dx = x - cx[i], dy = y - cy[i];
                    float base = p.ty.baseline(p.freeRole(i)) * size[i], air = 0.10f * cap[i];
                    float lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
                    hit = Math.abs(lx) < tw[i] * 0.5f + air && ly < base + air && ly > base - cap[i] - air;
                }
                if (hit) hits++;
            }
            return hits;
        }

        /**
         * Point just off the lower (side = 1) or upper (-1) edge of word i, as near to page x `tx`
         * as the word reaches.
         */
        float[] beside(int i, float tx, float side) {
            float rad = (float) Math.toRadians(rot[i]);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            // an upright word: its end is the edge that faces the next phrase
            if (Math.abs(sin) > 0.7f) return new float[]{cx[i], cy[i] + side * (tw[i] * 0.5f + cap[i] * 0.16f)};
            float lx = clamp((tx - cx[i]) / cos, tw[i] * 0.36f), ly = side * cap[i] * 0.68f;
            return new float[]{cx[i] + lx * cos - ly * sin, cy[i] + lx * sin + ly * cos};
        }
    }

    /** One curve leads into the line, others join its phrases, and one dotted arc marks the hero. */
    private static void addCurves(List<Link> links, Page p, Rng r, int[] rows, Placed at) {
        Curve lead = null;
        int fewest = Integer.MAX_VALUE;
        float near = at.cx[0] < p.w * 0.5f ? 1f : -1f;
        for (int k = 0; k < 4; k++) {
            float dir = k % 2 == 0 ? near : -near, over = k < 2 ? -1f : 1f;
            float x0 = at.cx[0] + dir * (at.tw[0] * 0.5f + 0.10f * p.U), y0 = at.cy[0] + over * (at.cap[0] * 0.5f + 0.10f * p.U);
            x0 = Math.max(0.03f * p.w, Math.min(0.97f * p.w, x0));
            float[] b = edgePoint(at.cx[0], at.cy[0], at.tw[0], at.cap[0], at.rot[0], x0, y0);
            Curve c = bentLink(x0, y0, b[0], b[1], 0.16f + r.next() * 0.10f, r);
            int hits = at.hits(c);
            if (hits < fewest) {
                fewest = hits;
                lead = c;
            }
        }
        links.add(thread(p, lead, 0, 0.28f, 0.32f, 0.8f));
        for (int k = 1; k + 1 < rows.length; k++) {
            // leaves the lower edge of one phrase and falls onto the upper edge of the next
            int to = rows[k], from = to - 1;
            float[] a = at.beside(from, at.cx[to], 1f), b = at.beside(to, at.cx[from], -1f);
            float fall = b[1] - a[1];
            float early = 0.45f + 0.2f * r.next(), late = 0.45f + 0.2f * r.next();
            // phrases that nearly touch need no thread, and a long flat one reads as an underline
            if (fall < 0.045f * p.U || Math.abs(b[0] - a[0]) > 4f * fall) continue;
            Curve c = Curve.cubic(a[0], a[1], a[0], a[1] + fall * early, b[0], b[1] - fall * late, b[0], b[1]);
            if (at.hits(c) == 0) links.add(thread(p, c, to, 0.14f, 0.40f, 0.9f));
        }
        addArc(links, p, r, at);
    }

    /** A solid curve that is drawn just before word `to` is sung. */
    private static Link thread(Page p, Curve c, int to, float ahead, float dur, float alpha) {
        Link lk = new Link();
        lk.curve = c;
        lk.start = p.line.words[to].start - ahead;
        lk.dur = dur;
        lk.alpha = alpha;
        lk.color = Palette.vivid(p.accent(0), 0.72f, 0.90f);
        lk.width = Math.max(1.5f, 0.0026f * p.U);
        lk.wordIndex = to;
        return lk;
    }

    /** One dotted arc that turns around a corner of the hero, on the outside: the corner with most room. */
    private static void addArc(List<Link> links, Page p, Rng r, Placed at) {
        int i = p.hero, first = (int) (r.next() * 4f), fewest = Integer.MAX_VALUE;
        float size = 0.10f + 0.06f * r.next(), sweep = (110f + 70f * r.next()) * (r.next() < 0.5f ? -1f : 1f);
        float rad = (float) Math.toRadians(at.rot[i]), cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        Curve best = null;
        for (int k = 0; k < 12 && fewest > 0; k++) {
            float sx = (first + k) % 2 == 0 ? 1f : -1f, sy = (first + k) % 4 < 2 ? 1f : -1f;
            float lx = sx * at.tw[i] * 0.47f, ly = sy * at.cap[i] * 0.46f;
            float out = at.rot[i] + (float) Math.toDegrees(Math.atan2(sy, sx));
            // no free corner: try again tighter and shorter
            float shrink = 1f - 0.3f * (k / 4);
            Curve c = Curve.arc(at.cx[i] + lx * cos - ly * sin, at.cy[i] + lx * sin + ly * cos,
                    Math.max(0.24f * at.cap[i], p.U * size * shrink), out - sweep * shrink * 0.5f, sweep * shrink);
            int hits = at.hits(c);
            if (hits < fewest) {
                fewest = hits;
                best = c;
            }
        }
        links.add(dots(p, best, p.line.words[i].start - 0.10f, 0.7f + 0.3f * r.next()));
    }

    /** Point on the edge of a word's ink in the direction of (tx, ty), with a little air. */
    private static float[] edgePoint(float cx, float cy, float tw, float inkH, float rotDeg, float tx, float ty) {
        float dx = tx - cx, dy = ty - cy;
        if (Math.hypot(dx, dy) < 1e-3) return new float[]{cx, cy};
        float rad = (float) Math.toRadians(rotDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
        float hw = tw * 0.5f + inkH * 0.12f, hh = inkH * 0.62f;
        float k = 1f;
        if (Math.abs(lx) > 1e-4f) k = Math.min(k, hw / Math.abs(lx));
        if (Math.abs(ly) > 1e-4f) k = Math.min(k, hh / Math.abs(ly));
        lx *= k;
        ly *= k;
        return new float[]{cx + lx * cos - ly * sin, cy + lx * sin + ly * cos};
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

    private static Link dots(Page p, Curve c, float start, float dur) {
        Link lk = new Link();
        lk.curve = c;
        lk.dotted = true;
        lk.dotGap = Math.max(6f, 0.017f * p.U);
        lk.dotRadius = Math.max(1.2f, 0.0034f * p.U);
        lk.color = Palette.vivid(p.accent(1), 0.78f, 0.85f);
        lk.alpha = 0.62f;
        lk.start = start;
        lk.dur = dur;
        lk.wordIndex = -1;
        return lk;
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
        StageLayout lay = new StageLayout(Scene.MESSAGE, "auto", allBoxes.toArray(new Box[0]), new Link[0], w, h,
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

    // ---- message: the lyric as a chat thread. Words are grouped into short bubbles,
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
        StageLayout lay = new StageLayout(Scene.MESSAGE, "auto", boxes.toArray(new Box[0]), links.toArray(new Link[0]), w, h,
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

    /** Critically damped spring step response: 0 at t=0, settles at 1. */
    public static float spring(float t, float omega) {
        if (t <= 0f) return 0f;
        return 1f - (float) (Math.exp(-omega * t) * (1f + omega * t));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float clamp(float v, float limit) {
        return Math.max(-limit, Math.min(limit, v));
    }

    /** 0..1: how much of a link/arc has been drawn at lyric time t. */
    public static float linkProgress(Link l, float t) {
        if (l.dur <= 0f) return t >= l.start ? 1f : 0f;
        return clamp01((t - l.start) / l.dur);
    }

    /** How a word arrives and rests: pose of one box at lyric time t. Reuse the Pose between calls. */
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
        out.glow = 0f;

        float s = ease(t - b.start, b.omega, b.zeta);
        float left = 1f - s;
        if (Scene.SOLO.equals(style)) {
            float dur = Math.max(0.25f, b.wordEnd - b.wordStart);
            float age = t - b.wordStart;
            if (age < 0f || age > dur + 0.16f) {
                out.alpha = 0f;
                return;
            }
            float sc = 1f + (b.inSx - 1f) * left;
            out.dx = b.inDx * left;
            out.dy = (b.inDy + b.rise * b.size) * left;
            out.sx = sc;
            out.sy = sc;
            out.rotDeg = b.rotDeg + b.inRot * left;
            out.skewDeg = b.inSkew * left;
            out.alpha = clamp01(s * 2f);
            if (age > dur) {
                float k = (age - dur) / 0.16f;
                out.sx *= 1f + 0.14f * k;
                out.sy = out.sx;
                out.alpha *= Math.max(0f, 1f - k);
                out.dy -= 0.12f * b.size * k;
            }
            return;
        }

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
            out.dy += b.rise * b.size * left;
            out.alpha = clamp01(s * 2.2f);
        }
        if (b.unit) {
            // one piece: the letters keep their places inside the zooming, turning word
            float rest = (float) Math.toRadians(b.rotDeg), now = (float) Math.toRadians(out.rotDeg);
            out.dx += b.lx * (out.sx * (float) Math.cos(now) - (float) Math.cos(rest));
            out.dy += b.lx * (out.sx * (float) Math.sin(now) - (float) Math.sin(rest));
        }
        if (b.track != 0f) {
            // tracking animation: letters start spread (or tight) and settle into the word
            float tr = b.track * b.trackOffset * b.size * left;
            float rad = (float) Math.toRadians(b.rotDeg);
            out.dx += tr * (float) Math.cos(rad);
            out.dy += tr * (float) Math.sin(rad);
        }
    }

    /**
     * What a letter does while its word is being sung, added on top of {@link #pose}: a lift, a
     * swell and glow on held notes, and a barely visible drift afterwards. amount is Look.sing
     * (0 = off). Message bubbles stay put, like real ones.
     */
    public void perform(Box b, float t, Pose p, float amount) {
        Performance.apply(b, t, p, amount);
    }

    /** Styles that get faint trailing copies (motion blur) while a word is still flying in. */
    public static boolean hasTrail(String style) {
        return !Scene.SOLO.equals(style);
    }
}
