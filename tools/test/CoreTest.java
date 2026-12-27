import com.dhruv.lyricmotion.core.LyricFormats;
import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.TapTempo;
import com.dhruv.lyricmotion.core.Turn;
import com.dhruv.lyricmotion.core.Curve;
import com.dhruv.lyricmotion.core.Deva;
import com.dhruv.lyricmotion.core.GraphRun;
import com.dhruv.lyricmotion.core.Backdrop;
import com.dhruv.lyricmotion.core.InfiniteRun;
import com.dhruv.lyricmotion.core.LyricsRank;
import com.dhruv.lyricmotion.core.TextSanitizer;
import com.dhruv.lyricmotion.core.LegacyV1;
import com.dhruv.lyricmotion.core.Liquid;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.LyricWord;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Scene;
import com.dhruv.lyricmotion.core.StageLayout;
import com.dhruv.lyricmotion.core.TextMeasurer;
import com.dhruv.lyricmotion.core.Vibe;

import java.util.List;

/** Plain-JVM checks for the core engine. Run: java -cp build/core:build/test CoreTest */
public class CoreTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }

    static void near(float a, float b, float eps, String what) {
        check(Math.abs(a - b) <= eps, what + " (got " + a + ", want " + b + ")");
    }

    /** Do the inks of two resting letters touch by more than `slack` px? Separating axes of the two leaning boxes. */
    static boolean inkOverlap(StageLayout.Box a, StageLayout.Box b, float slack) {
        return !apart(a, b, slack) && !apart(b, a, slack);
    }

    private static boolean apart(StageLayout.Box a, StageLayout.Box b, float slack) {
        double r = Math.toRadians(a.rotDeg), d = Math.toRadians(b.rotDeg - a.rotDeg);
        double c = Math.cos(r), s = Math.sin(r), cd = Math.cos(d), sd = Math.sin(d);
        double dx = b.cx - a.cx, dy = b.cy - a.cy, x = dx * c + dy * s, y = -dx * s + dy * c;
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
        for (int i = 0; i < 4; i++) {
            double px = (i % 2 == 0 ? -0.5 : 0.5) * b.tw, py = i < 2 ? b.base - b.inkUp : b.base + b.inkDown;
            double qx = x + px * cd - py * sd, qy = y + px * sd + py * cd;
            minX = Math.min(minX, qx);
            maxX = Math.max(maxX, qx);
            minY = Math.min(minY, qy);
            maxY = Math.max(maxY, qy);
        }
        return minX > a.tw * 0.5f - slack || maxX < -a.tw * 0.5f + slack
                || minY > a.base + a.inkDown - slack || maxY < a.base - a.inkUp + slack;
    }

    // rough AWT-free measurer: 0.62em per char (ignores the font role)
    static final TextMeasurer M = new TextMeasurer() {
        @Override
        public float width(String text, float sizePx) {
            return Math.max(1, text.length()) * 0.62f * sizePx;
        }
    };

    static final String LRC = "[offset:+250]\n"
            + "[00:10.00][00:40.00]First line of the song\n"
            + "[00:13.50]<00:13.50>Second <00:14.20>line <00:15.00>with <00:16.00>words\n"
            + "[00:17.00]\n"
            + "[00:20.00]First line of the song\n"
            + "[00:24.00]अंतिम पंक्ति है\n"
            + "[00:28.00]最後の行\n"
            + "[00:32.00]Hold the moment steady and let the colours run\n";

    static final Vibe V3 = Vibe.of(Vibe.BOLD);   // a v3 look: anchor accent, display/text fonts

    static int colourDiff(int a, int b) {
        return Math.max(Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)),
                Math.max(Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)), Math.abs((a & 255) - (b & 255))));
    }

    static float maxSize(StageLayout lay) {
        float m = 0f;
        for (StageLayout.Box b : lay.boxes) m = Math.max(m, b.size);
        return m;
    }


    /** Build a LyricLine from raw text, words spread across [start, end]. */
    static LyricLine makeLine(String text, float start, float end) {
        String[] parts = text.trim().isEmpty() ? new String[0] : text.trim().split("\\s+");
        LyricWord[] w = new LyricWord[parts.length];
        float span = Math.max(0.01f, end - start);
        for (int i = 0; i < parts.length; i++) {
            float a = start + span * i / Math.max(1, parts.length);
            float b = start + span * (i + 1) / Math.max(1, parts.length);
            w[i] = new LyricWord(parts[i], a, b);
        }
        return new LyricLine(text, start, end, w, "en", 1, null);
    }

    public static void main(String[] args) {
        List<LyricParser.RawLine> raw = LyricParser.parseLrc(LRC);
        check(raw.size() == 8, "parseLrc raw lines = " + raw.size());
        near(raw.get(0).start, 9.75f, 0.001f, "offset applied");

        LyricLine[] lines = LyricParser.buildLines(raw, 60f);
        check(lines.length == 7, "buildLines skips the empty break marker, got " + lines.length);
        check(lines[0].repeats == 3, "repeats counted, got " + lines[0].repeats);
        check(lines[1].words.length == 4, "enhanced word tokens = " + lines[1].words.length);
        near(lines[1].words[1].start, 13.95f, 0.001f, "enhanced word start (offset)");
        check("hi".equals(lines[3].lang), "devanagari detected, got " + lines[3].lang);
        check("ja".equals(lines[4].lang), "japanese detected, got " + lines[4].lang);
        check(LyricParser.lineAt(lines, 0f) == -1, "lineAt before first = -1");
        check(LyricParser.lineAt(lines, 10f) == 0, "lineAt 10s = 0");
        check(LyricParser.lineAt(lines, 13.6f) == 1, "lineAt 13.6s = 1");
        check(LyricParser.lineAt(lines, 999f) == lines.length - 1, "lineAt after last = last");

        LyricLine[] plain = LyricParser.buildUnsyncedLines("line one here\nline two here\n\nline three", 180f);
        check(plain.length == 3, "unsynced lines = " + plain.length);

        String[] letters = LyricParser.splitLetters("नमस्ते");
        check(letters.length == 3, "devanagari clusters = " + letters.length);
        check(LyricParser.splitLetters("Hello").length == 5, "latin letters");

        // ---- palette
        int[] px = new int[40 * 40];
        for (int y = 0; y < 40; y++) for (int x = 0; x < 40; x++) px[y * 40 + x] = (x < 20) ? 0xFF2040C0 : 0xFFC03020;
        Palette p = Palette.fromPixels(px, 40, 40, 5);
        for (int i = 0; i < 3; i++) {
            check((p.accents[i] >>> 24) == 0xFF, "accent " + i + " is opaque");
            check((Palette.vivid(p.accents[i], 0.7f, 0.95f) >>> 24) == 0xFF, "vivid accent " + i + " is opaque");
        }
        check((p.base >>> 24) == 0xFF, "base colour is opaque");

        // ---- curves
        Curve c = Curve.cubic(0, 0, 100, -80, 200, 120, 300, 0);
        near(c.xs[0], 0f, 0.01f, "cubic starts at a");
        near(c.xs[c.xs.length - 1], 300f, 0.01f, "cubic end x");
        check(c.length > 300f, "cubic length exceeds the chord");
        float[] pt = new float[2];
        c.pointAt(0f, pt);
        near(pt[0], 0f, 0.01f, "pointAt(0) x");
        c.pointAt(1f, pt);
        near(pt[0], 300f, 0.01f, "pointAt(1) x");
        Curve arc = Curve.arc(0, 0, 100, 0, 90);
        near(arc.length, (float) (Math.PI / 2 * 100), 2f, "quarter arc length");

        // ---- liquid field
        int gw = 64, gh = 36;
        int[] f1 = new int[gw * gh], f2 = new int[gw * gh];
        Liquid.fill(f1, gw, gh, p, 0f, 0f, 1f);
        Liquid.fill(f2, gw, gh, p, 3f, 0f, 1f);
        int diff = 0, opaque = 0;
        for (int i = 0; i < f1.length; i++) {
            if ((f1[i] >>> 24) == 255) opaque++;
            if (f1[i] != f2[i]) diff++;
        }
        check(opaque == f1.length, "liquid pixels are opaque");
        check(diff > f1.length / 2, "liquid field moves over time, changed " + diff + "/" + f1.length);

        // ---- every v3 style, with a v3 vibe: rest geometry, entry, links, colours
        int seed = 12345;
        for (String style : Scene.ALL) {
            for (LyricLine line : lines) {
                int lineSeed = seed ^ LyricParser.hash(line.text);
                StageLayout lay = StageLayout.build(style, line, 1920f, 1080f, lineSeed, p, M, V3);
                check(lay.boxes.length > 0, style + " boxes for '" + line.text + "'");
                StageLayout.Pose pose = new StageLayout.Pose();
                for (StageLayout.Box b : lay.boxes) {
                    check(b.tw > 0 && b.size > 0, style + " measured box " + b.text);
                    check(b.cx > 0 && b.cx < 1920f && b.cy > 0 && b.cy < 1080f, style + " box centre inside: " + b.text);
                    float rad = (float) Math.toRadians(b.rotDeg);
                    float hx = (b.tw * Math.abs((float) Math.cos(rad)) + b.size * Math.abs((float) Math.sin(rad))) * 0.5f;
                    float hy = (b.tw * Math.abs((float) Math.sin(rad)) + b.size * Math.abs((float) Math.cos(rad))) * 0.5f;
                    check(b.cx - hx > -40f && b.cx + hx < 1960f && b.cy - hy > -40f && b.cy + hy < 1120f,
                            style + " box stays on the stage: " + b.text);
                    lay.pose(b, b.start - 0.02f, pose);
                    check(pose.alpha < 0.05f, style + " hidden before start: " + b.text);
                    if (!Scene.SOLO.equals(style)) {
                        lay.pose(b, b.start + 4f, pose);
                        check(pose.alpha > 0.95f, style + " visible after settle: " + b.text + " alpha=" + pose.alpha);
                        near(pose.dx, 0f, 0.5f, style + " dx at rest");
                        near(pose.dy, 0f, 0.5f, style + " dy at rest");
                        near(pose.sx, b.zScale, 0.01f, style + " sx at rest");
                        near(pose.sy, b.zScale, 0.01f, style + " sy at rest");
                        near(pose.rotDeg, b.rotDeg, 0.01f, style + " rot at rest");
                    }
                }
                if (Scene.SOLO.equals(style)) continue;

                // no two words overlap at rest: rows are set as tight as their ink allows, so the ink is compared
                for (int i = 0; i < lay.boxes.length; i++) {
                    for (int j = i + 1; j < lay.boxes.length; j++) {
                        StageLayout.Box a = lay.boxes[i], b = lay.boxes[j];
                        if (a.wordIndex == b.wordIndex) continue;
                        check(!inkOverlap(a, b, 4f), style + " words overlap: '" + a.text + "' and '" + b.text + "' in '" + line.text + "'");
                    }
                }

                // anchor-only accent: exactly one word is in colour, the rest white
                int colouredWords = 0;
                int anchorColour = 0;
                for (int i = 0; i < line.words.length; i++) {
                    int col = 0;
                    boolean found = false;
                    for (StageLayout.Box b : lay.boxes) {
                        if (b.wordIndex == i) {
                            col = b.color;
                            found = true;
                            break;
                        }
                    }
                    if (!found) continue;
                    boolean isWhite = (col & 0xFFFFFF) == 0xFFFFFF;
                    if (!isWhite && (col >>> 24) == 0xFF) {
                        colouredWords++;
                        anchorColour = col;
                    }
                }
                if (!Scene.MESSAGE.equals(style)) {
                    check(colouredWords == 1, style + " v3 colours exactly the anchor word (" + colouredWords + ") in '" + line.text + "'");
                    check((anchorColour >>> 24) == 0xFF, style + " anchor colour opaque");
                }

                // links exist for the collage styles and draw progressively
                if (!Scene.GRAPH.equals(style)) {
                    // a curve leads into the line, others join its phrases where there is room; never one per word
                    if (!Scene.linkless(style)) check(lay.links.length >= (Scene.ANGLE.equals(style) ? 1 : 2), style + " has its curves, got " + lay.links.length);
                    boolean anyDotted = false;
                    for (StageLayout.Link lk : lay.links) {
                        near(StageLayout.linkProgress(lk, lk.start - 0.01f), 0f, 0.001f, "link not drawn before it starts");
                        near(StageLayout.linkProgress(lk, lk.start + lk.dur + 0.01f), 1f, 0.001f, "link fully drawn after dur");
                        check(lk.curve.length > 10f, "link has length");
                        if (lk.dotted) anyDotted = true;
                    }
                    if (!Scene.linkless(style)) check(anyDotted, style + " has a dotted arc");
                    float max = 0, min = 1e9f;
                    for (StageLayout.Box b : lay.boxes) {
                        max = Math.max(max, b.size);
                        min = Math.min(min, b.size);
                    }
                    // block modes get their hierarchy from full-width rows, so small words stay readable; Sing is one size
                    float want = StageLayout.blockStyle(style) ? 1.35f : 1.7f;
                    if (line.words.length >= 4 && !Scene.MESSAGE.equals(style) && !Scene.POSTER.equals(style) && !Scene.IMPACT.equals(style) && !Scene.SING.equals(style) && !Scene.STAIRS.equals(style) && !Scene.WAVE.equals(style) && !Scene.SPINE.equals(style)) check(max > min * want, style + " has a size hierarchy in '" + line.text + "'");
                }
            }
        }

        // ---- v2 look is unchanged: random highlight words, system font
        {
            LyricLine line = lines[0];
            StageLayout lay = StageLayout.build(Scene.DRIFT, line, 1920f, 1080f, seed ^ LyricParser.hash(line.text), p, M, Vibe.V2);
            int coloured = 0;
            for (int i = 0; i < line.words.length; i++) {
                for (StageLayout.Box b : lay.boxes) {
                    if (b.wordIndex == i) {
                        if ((b.color & 0xFFFFFF) != 0xFFFFFF && (b.color >>> 24) == 0xFF) coloured++;
                        break;
                    }
                }
            }
            check(coloured >= 1 && coloured <= 4, "v2 look keeps 1-4 random accent words, got " + coloured);
            check(Vibe.V2.randomHighlights && Vibe.V2.displayFont == null, "Vibe.V2 is the v2 look");
        }

        // ---- every word is typed: letters sit next to each other, each starting a beat later
        for (String style : new String[]{Scene.DRIFT, Scene.ANGLE, Scene.SCATTER, Scene.MESSAGE}) {
            boolean sawTyped = false;
            for (LyricLine line : lines) {
                StageLayout lay = StageLayout.build(style, line, 1920f, 1080f, 99 ^ LyricParser.hash(line.text), p, M, V3);
                for (int i = 1; i < lay.boxes.length; i++) {
                    StageLayout.Box a = lay.boxes[i - 1], b = lay.boxes[i];
                    if (a.letterIndex >= 0 && b.letterIndex >= 0 && a.wordIndex == b.wordIndex) {
                        sawTyped = true;
                        float d = (float) Math.hypot(b.cx - a.cx, b.cy - a.cy);
                        near(d, (a.tw + b.tw) * 0.5f, 1.5f, style + " typed letters adjacent");
                        float dt = b.start - a.start;
                        if (!Scene.MESSAGE.equals(style)) check(dt >= 0.015f && dt <= 0.08f, style + " letters start one by one, dt=" + dt + " (" + a.text + "->" + b.text + ")");
                    }
                }
                // every word is spelled out in letters: no whole-word boxes remain
                for (StageLayout.Box b : lay.boxes) {
                    check(b.letterIndex >= 0, style + " has no whole-word boxes left: " + b.text);
                }
            }
            check(sawTyped, style + ": at least one word is typed on");
        }

        // ---- scatter keeps its words apart (a gap around every word)
        {
            LyricLine line = lines[5];
            StageLayout lay = StageLayout.build(Scene.SCATTER, line, 1920f, 1080f, 7 ^ LyricParser.hash(line.text), p, M, V3);
            int words = line.words.length;
            float[] hx = new float[words], hy = new float[words], cx = new float[words], cy = new float[words];
            for (int w = 0; w < words; w++) {
                float minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f;
                float rot = 0;
                for (StageLayout.Box b : lay.boxes) {
                    if (b.wordIndex != w) continue;
                    rot = b.rotDeg;
                    float r = (float) Math.toRadians(b.rotDeg);
                    float ax = (b.tw * Math.abs((float) Math.cos(r)) + b.size * Math.abs((float) Math.sin(r))) * 0.5f;
                    float ay = (b.tw * Math.abs((float) Math.sin(r)) + b.size * Math.abs((float) Math.cos(r))) * 0.5f;
                    minX = Math.min(minX, b.cx - ax);
                    maxX = Math.max(maxX, b.cx + ax);
                    minY = Math.min(minY, b.cy - ay);
                    maxY = Math.max(maxY, b.cy + ay);
                }
                cx[w] = (minX + maxX) * 0.5f;
                cy[w] = (minY + maxY) * 0.5f;
                hx[w] = (maxX - minX) * 0.5f;
                hy[w] = (maxY - minY) * 0.5f;
            }
            for (int a = 0; a < words; a++) {
                for (int b = a + 1; b < words; b++) {
                    float gapX = Math.abs(cx[a] - cx[b]) - (hx[a] + hx[b]);
                    float gapY = Math.abs(cy[a] - cy[b]) - (hy[a] + hy[b]);
                    check(gapX > 0f || gapY > 0f, "scatter words " + a + "," + b + " do not touch (gapX " + gapX + ", gapY " + gapY + ")");
                }
            }
        }

        // ---- message style: phrases in iMessage bubbles, back and forth, letters typed inside
        {
            LyricLine line = lines[1];
            StageLayout lay = StageLayout.build(Scene.MESSAGE, line, 1080f, 2220f, 31, p, M, V3);
            check(lay.bubbles != null && lay.bubbles.length >= 1, "message: has bubbles");
            check(lay.bubbles.length <= line.words.length, "message: at most one bubble per word");
            StageLayout.Pose bp = new StageLayout.Pose();
            boolean blue = false, incoming = false;
            for (int g = 0; g < lay.bubbles.length; g++) {
                StageLayout.Bubble b = lay.bubbles[g];
                if (b.color == StageLayout.IMESSAGE_BLUE) blue = true;
                if (b.color == StageLayout.IMESSAGE_LIGHT || b.color == StageLayout.IMESSAGE_DARK) incoming = true;
                check(b.tailRight == (b.color == StageLayout.IMESSAGE_BLUE), "message: the blue bubble is the right-hand one");
                // every letter that belongs to this bubble sits inside it
                int nextWord = g + 1 < lay.bubbles.length ? lay.bubbles[g + 1].wordIndex : line.words.length;
                int letterCount = 0;
                float zFirst = 0f, zLast = 0f;
                for (StageLayout.Box box : lay.boxes) {
                    if (box.wordIndex < b.wordIndex || box.wordIndex >= nextWord) continue;
                    letterCount++;
                    float rot = (float) Math.toRadians(b.rotDeg);
                    float dx = box.cx - b.cx, dy = box.cy - b.cy;
                    float lx = dx * (float) Math.cos(rot) + dy * (float) Math.sin(rot);
                    float ly = -dx * (float) Math.sin(rot) + dy * (float) Math.cos(rot);
                    check(Math.abs(lx) + box.tw * 0.5f <= b.w * 0.5f + 2f && Math.abs(ly) + box.size * 0.55f <= b.h * 0.5f + 2f,
                            "message: letter '" + box.text + "' inside its bubble");
                    check(box.fontRole == 2, "message: set in the message face");
                    if (letterCount == 1) zFirst = box.zScale;
                    zLast = box.zScale;
                }
                check(letterCount > 0, "message: bubble " + g + " has letters");
                check(Math.abs(zFirst - 1f) < 0.001f && Math.abs(zLast - 1f) < 0.001f, "message: no per-letter depth scale (optically flat)");
                check(b.radius > 0f, "message: bubble carries its corner radius");
                check(b.w <= StageLayout.IOS_MAX_W * 1080f + 1f, "message: bubble capped at 74% of the stage width (" + b.w + ")");
                check(b.rotDeg == 0f, "message: bubbles sit level");
                // every letter in the bubble is the same size and shares the bubble's lines
                float ls = 0f;
                for (StageLayout.Box box : lay.boxes) {
                    if (box.wordIndex < b.wordIndex || box.wordIndex >= nextWord) continue;
                    if (ls == 0f) ls = box.size;
                    check(Math.abs(box.size - ls) < 0.001f, "message: uniform font size inside a bubble");
                    check(Math.abs(box.cy - b.cy) <= b.h * 0.5f, "message: letter inside the bubble's height");
                }
                // the bubble lands whole: its letters share the bubble's start time
                for (StageLayout.Box box : lay.boxes) {
                    if (box.wordIndex < b.wordIndex || box.wordIndex >= nextWord) continue;
                    check(Math.abs(box.start - b.start) < 0.001f, "message: the bubble lands whole, no typewriter");
                    break;
                }
                StageLayout.poseBubble(b, b.start - 0.02f, bp);
                check(bp.alpha < 0.05f, "message: bubble hidden before it starts");
                StageLayout.poseBubble(b, b.start + 3f, bp);
                check(bp.alpha > 0.95f, "message: bubble visible after settle");
            }
            // both sides show up over a few seeds (same-side runs are allowed now, like a real thread)
            boolean bothSides = blue && incoming;
            for (int sd = 0; sd < 6 && !bothSides; sd++) {
                StageLayout l3 = StageLayout.build(Scene.MESSAGE, lines[5], 1080f, 2220f, sd, p, M, V3);
                boolean bb = false, ii = false;
                for (StageLayout.Bubble b3 : l3.bubbles) {
                    if (b3.tailRight) bb = true; else ii = true;
                }
                bothSides = bb && ii;
            }
            check(bothSides, "message: both sides (blue right, incoming left) appear in a thread");
            check(lay.bubbles.length < line.words.length || line.words.length <= 2, "message: a bubble carries a phrase, not always one word");

            // light vs dark thread
            check(!StageLayout.isDarkMessage(Vibe.of(Vibe.WARM)), "message: warm songs read on white");
            check(StageLayout.isDarkMessage(Vibe.of(Vibe.HYPE)), "message: hype songs read on black");

            // exact iOS palette, light thread
            {
                StageLayout light = StageLayout.build(Scene.MESSAGE, lines[5], 1080f, 2220f, 31, p, M, Vibe.of(Vibe.WARM));
                boolean sawBlue = false, sawGrey = false;
                for (StageLayout.Bubble b : light.bubbles) {
                    if (b.tailRight) { check(b.color == StageLayout.IOS_BLUE_LIGHT, "light thread: outgoing is #007AFF"); sawBlue = true; }
                    else { check(b.color == StageLayout.IOS_IN_LIGHT, "light thread: incoming is #E9E9EB"); sawGrey = true; }
                }
                check(sawBlue || sawGrey, "light thread: bubbles use the light palette");
                for (StageLayout.Box b : light.boxes) {
                    if (b.color == 0xFFFFFFFF) continue;
                    check(b.color == 0xFF000000, "light thread: incoming text is black, got " + Integer.toHexString(b.color));
                    break;
                }
            }
            // dark thread palette
            {
                StageLayout dk = StageLayout.build(Scene.MESSAGE, lines[5], 1080f, 2220f, 31, p, M, Vibe.of(Vibe.HYPE));
                for (StageLayout.Bubble b : dk.bubbles) {
                    if (b.tailRight) check(b.color == StageLayout.IOS_BLUE_DARK, "dark thread: outgoing is #0A84FF");
                    else check(b.color == StageLayout.IOS_IN_DARK, "dark thread: incoming is #262629");
                }
                for (StageLayout.Box b : dk.boxes) check(b.color == 0xFFFFFFFF, "dark thread: all bubble text is white");
            }
            // grouping geometry: same-side gap 2.5dp, switch gap 10dp; tail only on the last of a run
            {
                StageLayout lay2 = StageLayout.build(Scene.MESSAGE, lines[5], 1080f, 2220f, 77, p, M, V3);
                float du = StageLayout.dpUnit(1080f);
                for (int g = 1; g < lay2.bubbles.length; g++) {
                    StageLayout.Bubble a = lay2.bubbles[g - 1], b = lay2.bubbles[g];
                    float gap = (b.cy - b.h * 0.5f) - (a.cy + a.h * 0.5f);
                    boolean same = a.tailRight == b.tailRight;
                    float want = (same ? StageLayout.IOS_GAP_SAME_DP : StageLayout.IOS_GAP_SWITCH_DP) * du;
                    check(Math.abs(gap - want) < 1.5f, "message: gap " + gap + " vs " + want + " (same side=" + same + ")");
                }
                for (int g = 0; g < lay2.bubbles.length; g++) {
                    boolean lastOfRun = g == lay2.bubbles.length - 1 || lay2.bubbles[g + 1].tailRight != lay2.bubbles[g].tailRight;
                    check(lay2.bubbles[g].tail == lastOfRun, "message: tail only on the last bubble of a group");
                }
                // padding: bubble height = lines * lineH + 2 * padV
                for (StageLayout.Bubble b : lay2.bubbles) {
                    float inner = b.h - 2f * lay2.msgPadV;
                    float nLines = inner / lay2.msgLineH;
                    check(Math.abs(nLines - Math.round(nLines)) < 0.02f && Math.round(nLines) >= 1, "message: bubble height = lines x line height + padding");
                    check(lay2.msgRadius == 18f * du, "message: 18 dp corner radius");
                }
            }
        }

        // ---- devanagari -> latin (Hinglish)
        {
            check("teri yaadon mein khoya dil".equals(Deva.romanize("तेरी यादों में खोया दिल")),
                    "romanize a full line: " + Deva.romanize("तेरी यादों में खोया दिल"));
            check("hai".equals(Deva.romanize("है")), "romanize hai: " + Deva.romanize("है"));
            check("hoon".equals(Deva.romanize("हूँ")), "romanize hoon: " + Deva.romanize("हूँ"));
            check("main".equals(Deva.romanize("मैं")), "romanize main: " + Deva.romanize("मैं"));
            check("dil".equals(Deva.romanize("दिल")), "romanize dil: " + Deva.romanize("दिल"));
            check("pyaar".equals(Deva.romanize("प्यार")), "romanize pyaar: " + Deva.romanize("प्यार"));
            check("zindagi".equals(Deva.romanize("\u095B\u093F\u0902\u0926\u0917\u0940")), "romanize zindagi: " + Deva.romanize("\u095B\u093F\u0902\u0926\u0917\u0940"));
            check("Hello world".equals(Deva.romanize("Hello world")), "latin text is untouched");
            LyricLine[] rl = Deva.romanizeLines(new LyricLine[]{lines[3]});
            check(rl[0].words.length == lines[3].words.length, "romanized lines keep their word timings");
            near(rl[0].words[0].start, lines[3].words[0].start, 0.001f, "romanized word start unchanged");
            check(!Deva.hasDevanagari(rl[0].text), "romanized line has no Devanagari left: " + rl[0].text);
        }

        // ---- bpm: the tempo feeds the motion energy
        {
            Vibe slow = Vibe.of(Vibe.WARM).withBpm(70f);
            Vibe fast = Vibe.of(Vibe.WARM).withBpm(160f);
            check(fast.energy > slow.energy + 0.2f, "a 160 BPM song moves more than a 70 BPM one (" + fast.energy + " vs " + slow.energy + ")");
            near(fast.bpm, 160f, 0.01f, "bpm kept on the vibe");
        }

        // ---- ripples disturb the liquid field
        {
            int gw2 = 64, gh2 = 36;
            int[] flatPx = new int[gw2 * gh2], rippedPx = new int[gw2 * gh2];
            Liquid.fill(flatPx, gw2, gh2, p, 4f, 0f, 1f, null, 0);
            Liquid.Ripple[] rp = {new Liquid.Ripple(0.5f, 0.5f, 0.25f, 1f)};
            Liquid.fill(rippedPx, gw2, gh2, p, 4f, 0f, 1f, rp, 1);
            int changed = 0;
            for (int i = 0; i < flatPx.length; i++) if (flatPx[i] != rippedPx[i]) changed++;
            check(changed > flatPx.length / 4, "a ripple changes the surface around it, changed " + changed + "/" + flatPx.length);
            check(changed < flatPx.length, "a ripple is local, not a global flash");
        }

        // ---- solo shows one word at a time
        LyricLine soloLine = lines[1];
        StageLayout solo = StageLayout.build(Scene.SOLO, soloLine, 1920f, 1080f, 99, p, M, V3);
        StageLayout.Pose pose = new StageLayout.Pose();
        java.util.Set<Integer> mids = new java.util.HashSet<>();
        for (StageLayout.Box b : solo.boxes) mids.add(Math.round((b.wordStart + b.wordEnd) / 2f * 100f));
        for (int midKey : mids) {
            float mid = midKey / 100f;
            java.util.Set<Integer> visibleWords = new java.util.HashSet<>();
            for (StageLayout.Box other : solo.boxes) {
                solo.pose(other, mid, pose);
                if (pose.alpha > 0.5f) visibleWords.add(other.wordIndex);
            }
            check(visibleWords.size() == 1, "solo shows one word at a time at t=" + mid + ", got " + visibleWords.size());
        }

        // ---- graph run
        GraphRun run = GraphRun.build(lines, 1920f, 1080f, 777, p, M, V3);
        check(run.lines.length == lines.length, "graph run has every line");
        for (int k = 0; k < run.lines.length; k++) {
            GraphRun.Placed pl = run.lines[k];
            check(pl.wordCount == lines[k].words.length, "graph words per line " + k);
            check(pl.boxes.length >= pl.wordCount, "graph boxes are the letters of the words, line " + k);
            check(pl.links.length >= 1, "graph line has links at " + k);
            if (k > 0) check(pl.t > run.lines[k - 1].b - 1f, "graph line " + k + " sits below line " + (k - 1));
            float cam = run.camX(k);
            if (pl.r - pl.l <= 1920f * 0.94f) {
                check(pl.l - cam >= 1920f * 0.03f - 1f && pl.r - cam <= 1920f * 0.97f + 1f, "camera x keeps line " + k + " on screen");
            }
            near(run.camY(k), pl.cy - 1080f * 0.54f, 0.01f, "camera y centres line " + k);
            for (StageLayout.Box b : pl.boxes) {
                check(b.size > 4f && b.tw > 1f, "graph box sized at line " + k);
                check(b.cx > pl.l - 2f && b.cx < pl.r + 2f && b.cy > pl.t - 2f && b.cy < pl.b + 2f, "graph word inside its line box");
            }
        }

        // ---- scenes
        for (LyricLine line : lines) {
            Scene a = Scene.choose(line, 777, null);
            Scene b = Scene.choose(line, 777, null);
            check(a.template.equals(b.template), "v2 scene deterministic");
            boolean known = false;
            for (String s : Scene.ALL) if (s.equals(a.template)) known = true;
            check(known, "v2 auto scene is one of the styles: " + a.template);
            check(!Scene.SCATTER.equals(a.template), "v2 auto never picks scatter (it stays as it was)");
            Scene c3 = Scene.chooseV3(line, 777, Vibe.of(Vibe.HYPE));
            boolean known3 = false;
            for (String s : Scene.ALL) if (s.equals(c3.template)) known3 = true;
            check(known3, "v3 auto scene is one of the styles: " + c3.template);
            check(!Scene.GRAPH.equals(c3.template), "v3 auto (infinite canvas) does not use graph");
        }
        check("graph".equals(Scene.choose(lines[0], 777, "graph").template), "forced template respected");
        // the v3 auto (and the v2 auto) never pick Message: it is a deliberate choice
        for (int k = 0; k < 5; k++) {
            Vibe vv = Vibe.of(k).withBpm(80f + 25f * k);
            for (LyricLine line : lines) {
                for (int s2 = 0; s2 < 25; s2++) {
                    check(!Scene.MESSAGE.equals(Scene.chooseV3(line, s2 * 7919, vv).template), "v3 auto never picks message (vibe " + k + ", seed " + s2 + ")");
                    check(!Scene.MESSAGE.equals(Scene.choose(line, s2 * 7919, null).template), "v2 auto never picks message (seed " + s2 + ")");
                }
            }
        }

        // ---- vibes
        {
            LyricLine[] sad = LyricParser.buildLines(LyricParser.parseLrc(
                    "[00:10.00]I cry alone in the rain tonight\n[00:16.00]Every tear is a memory of you\n"
                            + "[00:22.00]Missing you, so lonely, so cold\n[00:28.00]Goodbye my love, it hurts without you\n"), 60f);
            Vibe vs = Vibe.of(sad, Vibe.avgWps(sad), p, "", "Tears in the Rain", "Someone");
            check(vs.kind == Vibe.SAD, "sad lyrics read as SAD, got " + vs.name);
            check(vs.displayFont.contains("InstrumentSerif"), "SAD sets in a serif, got " + vs.displayFont);
            check(vs.energy < 0.35f, "SAD has low motion energy, got " + vs.energy);

            LyricLine[] hype = LyricParser.buildLines(LyricParser.parseLrc(
                    "[00:10.00]Run jump shout louder tonight\n[00:11.00]Party wild crazy dance now\n"
                            + "[00:12.00]Move fast go hey yeah\n[00:13.00]Jump shout louder, full blast\n"), 60f);
            Vibe vh = Vibe.of(hype, Vibe.avgWps(hype), p, "", "Tonight", "Someone");
            check(vh.kind == Vibe.HYPE, "hype lyrics read as HYPE, got " + vh.name);
            check(vh.displayFont.contains("Anton"), "HYPE sets in Anton, got " + vh.displayFont);
            check(vh.energy > 0.9f, "HYPE has high motion energy, got " + vh.energy);

            LyricLine[] hi = LyricParser.buildLines(LyricParser.parseLrc(
                    "[00:10.00]तेरी यादों में खोया दिल\n[00:15.00]तन्हा हूँ मैं आज\n"), 60f);
            Vibe vhi = Vibe.of(hi, Vibe.avgWps(hi), p, "", "Yaad", "Someone");
            check(vhi.displayFont.contains("Tiro") || vhi.displayFont.contains("Khand") || vhi.displayFont.contains("Rozha"),
                    "hindi lyrics get a Devanagari face, got " + vhi.displayFont);

            for (int k = 0; k < 5; k++) {
                Vibe v = Vibe.of(k);
                check(v.displayFont.startsWith("fonts/") && v.textFont.startsWith("fonts/"), "vibe " + k + " has bundled fonts");
                check(!v.randomHighlights, "v3 vibes do not use random highlight words");
            }
            // low energy songs move slower: the same word settles later
            Vibe slow = Vibe.of(Vibe.SAD), fast = Vibe.of(Vibe.HYPE);
            LyricLine l = lines[1];
            StageLayout ls = StageLayout.build(Scene.DRIFT, l, 1920f, 1080f, 42, p, M, slow);
            StageLayout lf = StageLayout.build(Scene.DRIFT, l, 1920f, 1080f, 42, p, M, fast);
            StageLayout.Pose ps = new StageLayout.Pose(), pf = new StageLayout.Pose();
            float ts = 0f, tf = 0f;
            for (float t = l.words[0].start; t < l.words[0].start + 1.5f; t += 0.01f) {
                ls.pose(ls.boxes[0], t, ps);
                if (ps.alpha > 0.9f && ts == 0f) ts = t;
                lf.pose(lf.boxes[0], t, pf);
                if (pf.alpha > 0.9f && tf == 0f) tf = t;
            }
            check(ts > tf, "a sad vibe enters slower than a hype vibe (" + ts + " vs " + tf + ")");
        }

        // ---- infinite canvas (v3 auto)
        {
            LyricLine[] many = new LyricLine[16];
            for (int i = 0; i < many.length; i++) {
                String txt = (i % 3 == 0) ? "Hold the moment steady and let it run" : (i % 3 == 1) ? "We are only getting started" : "Every little heartbeat finds the afterglow";
                LyricWord[] ws = new LyricWord[txt.split(" ").length];
                String[] parts = txt.split(" ");
                for (int k = 0; k < parts.length; k++) ws[k] = new LyricWord(parts[k], 2f + k * 0.4f, 2.3f + k * 0.4f);
                many[i] = new LyricLine(txt, 2f, 6f, ws, "en", 1, null);
            }
            InfiniteRun inf = InfiniteRun.build(many, 1080f, 2220f, 99, p, M, Vibe.of(Vibe.WARM));
            check(inf.lines.length == many.length, "infinite run has every line");
            near(inf.camX(0), 0f, 0.01f, "first frame at origin");
            int sideways = 0, upward = 0, downward = 0;
            for (int i = 1; i < inf.lines.length; i++) {
                InfiniteRun.Placed a = inf.lines[i - 1], b = inf.lines[i];
                float dx = b.ox - a.ox, dy = b.oy - a.oy;
                check(Math.abs(dx) > 1f || Math.abs(dy) > 1f, "line " + i + " moves the camera");
                if (Math.abs(dx) > Math.abs(dy)) sideways++;
                else if (dy > 0) downward++;
                else upward++;
                // no frame sits on an older frame
                for (int j = 0; j < i; j++) {
                    boolean overlap = Math.abs(inf.lines[j].ox - b.ox) < 0.64f * 1080f && Math.abs(inf.lines[j].oy - b.oy) < 0.64f * 2220f;
                    check(!overlap, "infinite frame " + i + " overlaps frame " + j);
                }
                check(b.layout != null && b.layout.boxes.length > 0, "infinite frame " + i + " has a layout");
            }
            check(sideways >= 2, "the canvas also travels sideways, got " + sideways);
            check(downward >= 2, "the canvas mostly travels down, got " + downward);
            check(upward >= 1, "the canvas sometimes travels up, got " + upward);
        }

        // ---- v1 auto engine (LegacyV1)
        {
            String[] v1styles = {LegacyV1.STACK, LegacyV1.SLIDE, LegacyV1.ZOOM, LegacyV1.LETTERS, LegacyV1.SCATTER, LegacyV1.FLOW, LegacyV1.SOLO};
            for (String st : v1styles) {
                for (LyricLine line : lines) {
                    LegacyV1.Layout lay = LegacyV1.build(st, line, 1920f, 1080f, 7 ^ LyricParser.hash(line.text), p, M, 0f);
                    check(lay.boxes.length > 0, "v1 " + st + " boxes for '" + line.text + "'");
                    LegacyV1.Pose vp = new LegacyV1.Pose();
                    for (LegacyV1.Box b : lay.boxes) {
                        check(b.size > 0 && b.tw > 0, "v1 " + st + " measured box");
                        if (!LegacyV1.SOLO.equals(st) && !LegacyV1.FLOW.equals(st)) {
                            LegacyV1.pose(lay, b, b.start - 0.02f, vp);
                            check(vp.alpha < 0.05f, "v1 " + st + " hidden before start");
                            LegacyV1.pose(lay, b, b.start + 4f, vp);
                            check(vp.alpha > 0.95f, "v1 " + st + " visible after settle: " + vp.alpha);
                        }
                    }
                }
            }
            boolean sawV1 = false;
            for (LyricLine line : lines) {
                String st = LegacyV1.chooseStyle(line, 777);
                boolean ok = false;
                for (String s : v1styles) if (s.equals(st)) ok = true;
                check(ok, "v1 auto picks a v1 style, got " + st);
                if (st.equals(LegacyV1.chooseStyle(line, 777))) sawV1 = true;
            }
            check(sawV1, "v1 auto is deterministic");
        }

        // ---- type scale slider: smaller type in every v3 style and in the graph and v1 engines
        {
            LyricLine line = lines[5];
            Vibe big = Vibe.of(Vibe.BOLD), small = big.withTypeScale(0.7f);
            near(small.typeScale, 0.7f, 0.001f, "typeScale kept");
            for (String st : new String[]{Scene.DRIFT, Scene.ANGLE, Scene.SCATTER, Scene.MESSAGE, Scene.SOLO}) {
                StageLayout lb = StageLayout.build(st, line, 1920f, 1080f, 5, p, M, big);
                StageLayout ls = StageLayout.build(st, line, 1920f, 1080f, 5, p, M, small);
                check(maxSize(ls) < maxSize(lb) * 0.80f, st + " type shrinks with the slider (" + maxSize(ls) + " vs " + maxSize(lb) + ")");
            }
            GraphRun gb = GraphRun.build(lines, 1920f, 1080f, 5, p, M, big);
            GraphRun gs = GraphRun.build(lines, 1920f, 1080f, 5, p, M, small);
            check(gb.lines[0].wordStart != null && Math.abs(gb.lines[0].wordStart[0] - lines[0].words[0].start) < 0.001f, "graph keeps per-word start times");
            check(gb.lines[0].boxes[0].size > gs.lines[0].boxes[0].size, "graph type shrinks with the slider");
            LegacyV1.Layout v1b = LegacyV1.build(LegacyV1.STACK, line, 1920f, 1080f, 5, p, M, 0f, 1f);
            LegacyV1.Layout v1s = LegacyV1.build(LegacyV1.STACK, line, 1920f, 1080f, 5, p, M, 0f, 0.7f);
            check(v1b.boxes[0].size > v1s.boxes[0].size, "v1 type shrinks with the slider");
        }

        // ---- ripple rings are round on screen, whatever the screen's aspect
        {
            int gw3 = 64, gh3 = 36;
            int[] flat = new int[gw3 * gh3], rip = new int[gw3 * gh3];
            Liquid.fill(flat, gw3, gh3, p, 4f, 0f, 1f, null, 0);
            Liquid.Ripple[] rp = {new Liquid.Ripple(0.5f, 0.5f, 0.25f, 1f)};
            Liquid.fill(rip, gw3, gh3, p, 4f, 0f, 1f, rp, 1);
            int minX = 999, maxX = -1, minY = 999, maxY = -1;
            for (int y = 0; y < gh3; y++) {
                for (int x = 0; x < gw3; x++) {
                    if (colourDiff(flat[y * gw3 + x], rip[y * gw3 + x]) > 10) {
                        minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                    }
                }
            }
            float bw = maxX - minX + 1, bh = maxY - minY + 1;
            float ratio = bh / bw;   // field cells are square in pixels, so a round ring has ratio 1
            check(Math.abs(ratio - 1f) < 0.25f, "ripple ring is round on screen: cell ratio " + ratio);
        }

        // ---- easing: fast attack, soft settle, subtle overshoot on Bold / Hype
        {
            near(StageLayout.ease(0f, 14f, 0.62f), 0f, 0.0001f, "ease(0)");
            near(StageLayout.ease(3f, 14f, 0.62f), 1f, 0.002f, "ease settles at 1");
            float maxOver = 0f, maxCrit = 0f;
            for (float t = 0f; t < 2f; t += 0.005f) {
                maxOver = Math.max(maxOver, StageLayout.ease(t, 14f, 0.62f));
                maxCrit = Math.max(maxCrit, StageLayout.ease(t, 14f, 1f));
            }
            check(maxOver > 1.04f && maxOver < 1.16f, "Bold/Hype ease overshoots by a few percent: " + maxOver);
            check(maxCrit <= 1.0001f, "Calm/Melancholy ease never overshoots: " + maxCrit);
            // the attack is fast: most of the way in within a fifth of a second
            check(StageLayout.ease(0.2f, 14f, 1f) > 0.7f, "ease attacks fast (" + StageLayout.ease(0.2f, 14f, 1f) + " at 200 ms)");
            check(StageLayout.ease(0.12f, 14f, 1f) > 0.45f, "ease is already half-way at 120 ms");
        }

        // ---- camera curves: whip gain, tilt, punch
        {
            float near = InfiniteRun.camK(0.016f, 0f, 1080f);
            float far = InfiniteRun.camK(0.016f, 1600f, 1080f);
            check(far > near * 1.5f, "whip: the camera moves faster when far (" + far + " vs " + near + ")");
            check(near > 0.05f && far < 0.5f, "whip gain stays in range");
            near(0f, InfiniteRun.camTiltDeg(0f, 1080f), 0.001f, "no tilt at rest");
            check(Math.abs(InfiniteRun.camTiltDeg(99999f, 1080f)) <= 3.001f, "tilt clamps at 3 degrees");
            check(InfiniteRun.camTiltDeg(-4000f, 1080f) < -0.5f, "tilt leans into a leftward move");
            near(InfiniteRun.punchScale(0f), 1f, 0.0001f, "no punch = no zoom");
            near(InfiniteRun.punchScale(1f), 1.035f, 0.0001f, "punch peaks at 1.035");
            check(InfiniteRun.punchDecay(0.05f) < 0.8f, "punch dies quickly");
        }

        // ---- hero hierarchy: bigger hero, mask reveal, tracking, outline on Bold/Hype only
        {
            Vibe hype = Vibe.of(Vibe.HYPE), sad = Vibe.of(Vibe.SAD);
            LyricLine line = lines[5];
            StageLayout lay = StageLayout.build(Scene.DRIFT, line, 1920f, 1080f, 5, p, M, hype);
            float maxSize = 0f, second = 0f;
            int heroWord = -1;
            for (StageLayout.Box b : lay.boxes) {
                if (b.size > maxSize + 0.01f) {
                    if (b.size > maxSize) second = Math.max(second, maxSize);
                    maxSize = b.size;
                    heroWord = b.wordIndex;
                } else if (b.size < maxSize - 0.01f) {
                    second = Math.max(second, b.size);
                }
            }
            check(heroWord >= 0, "a hero word exists");
            int masked = 0, tracked = 0;
            for (StageLayout.Box b : lay.boxes) {
                if (b.hero) {
                    check(b.wordIndex == heroWord, "only the hero word is flagged hero");
                    if (b.masked) masked++;
                }
                if (b.track != 0f) tracked++;
            }
            check(masked > 0, "hero letters are a masked baseline reveal");
            check(tracked == lay.boxes.length, "every letter carries the tracking animation");
            check(maxSize > second * 1.05f, "the hero is clearly bigger than the next word (" + maxSize + " vs " + second + ")");
            // a masked hero letter rises from below with no spin or zoom
            StageLayout.Pose hpose = new StageLayout.Pose();
            for (StageLayout.Box b : lay.boxes) {
                if (!b.masked) continue;
                lay.pose(b, b.start + 0.03f, hpose);
                check(hpose.dy > 0f, "masked hero starts below its baseline: " + pose.dy);
                near(hpose.sx, 1f, 0.0001f, "masked hero does not zoom");
                near(hpose.rotDeg, b.rotDeg, 0.0001f, "masked hero does not spin");
                lay.pose(b, b.start + 3f, hpose);
                near(hpose.dy, 0f, 0.01f, "masked hero lands on its baseline");
                break;
            }
            // tracking: the outermost letter of a word starts furthest from the word centre
            StageLayout.Box first = null, last = null;
            for (StageLayout.Box b : lay.boxes) {
                if (b.wordIndex != heroWord) continue;
                if (first == null || b.trackOffset < first.trackOffset) first = b;
                if (last == null || b.trackOffset > last.trackOffset) last = b;
            }
            if (first != null && last != null && first != last) {
                lay.pose(first, first.start + 0.02f, hpose);
                
                lay.pose(last, last.start + 0.02f, hpose);
                check(Math.abs(first.trackOffset + last.trackOffset) < 0.001f, "tracking offsets are symmetric");
                check(first.track < 0f, "Hype tracking starts tight and pops wide");
            }
            // outline only where the vibe allows it
            int outlineHype = 0, outlineSad = 0;
            for (int sd = 0; sd < 40; sd++) {
                StageLayout lh = StageLayout.build(Scene.DRIFT, line, 1920f, 1080f, sd, p, M, hype);
                for (StageLayout.Box b : lh.boxes) if (b.outline) { outlineHype++; break; }
                StageLayout ls2 = StageLayout.build(Scene.DRIFT, line, 1920f, 1080f, sd, p, M, sad);
                for (StageLayout.Box b : ls2.boxes) if (b.outline) { outlineSad++; break; }
            }
            check(outlineHype > 0, "Bold/Hype sometimes set the hero hollow");
            check(outlineSad == 0, "Melancholy never sets the hero hollow");
            check(sad.track > 0f && hype.track < 0f, "tracking direction follows the vibe (sad wide-to-tight, hype tight-to-pop)");
        }

        // ---- Poster: rows fill the frame, outline alternates, hero wipe + watermark
        {
            LyricLine line = lines[5];
            StageLayout lay = StageLayout.build(Scene.POSTER, line, 1920f, 1080f, 5, p, M, V3);
            float minX = 1e9f, maxX = -1e9f;
            boolean anyOutline = false, anyFilled = false;
            for (StageLayout.Box b : lay.boxes) {
                minX = Math.min(minX, b.cx - b.tw * 0.5f);
                maxX = Math.max(maxX, b.cx + b.tw * 0.5f);
                if (b.outline) anyOutline = true; else anyFilled = true;
            }
            check(anyOutline && anyFilled, "poster alternates hollow and solid rows");
            check(maxX - minX > 0.80f * 1920f, "poster rows fill the frame edge to edge (" + (maxX - minX) + ")");
            check(lay.bubbles != null && lay.bubbles.length == 1 && lay.bubbles[0].wipe, "poster has one highlight wipe");
            StageLayout.Bubble wipe = lay.bubbles[0];
            check(wipe.inSx < 0.1f, "the wipe grows in from its left edge");
            StageLayout.Pose wp = new StageLayout.Pose();
            StageLayout.poseBubble(wipe, wipe.start + 3f, wp);
            check(wp.alpha > 0.95f, "the wipe is fully in after settle");
            check(lay.watermark != null && lay.watermark.alpha > 0.05f && lay.watermark.alpha < 0.10f, "poster has a faint watermark (6-9 %)");
            check(lay.watermark.text.equals(line.words[wipe.wordIndex].text), "the watermark is the hero word");
            int heroBoxes = 0, inverted = 0;
            for (StageLayout.Box b : lay.boxes) {
                if (b.wordIndex != wipe.wordIndex) continue;
                heroBoxes++;
                if (b.color == 0xFF0B0A09 || b.color == 0xFFFFFFFF) inverted++;
            }
            check(heroBoxes > 0 && inverted == heroBoxes, "hero letters are inverted for contrast inside the wipe");
            // every row is level: the boxes sit on exactly as many baselines as there are rows
            java.util.TreeSet<Integer> rowsY = new java.util.TreeSet<>();
            for (StageLayout.Box b : lay.boxes) rowsY.add(Math.round(b.cy));
            int n5 = line.words.length;
            int perRow = n5 <= 3 ? n5 : (n5 <= 6 ? 2 : 3);
            int wantRows = (n5 + perRow - 1) / perRow;
            check(rowsY.size() == wantRows, "poster rows are level: " + rowsY.size() + " baselines for " + wantRows + " rows");
        }

        // ---- Depth: 3D entry fields and depth ordering
        {
            LyricLine line = lines[5];
            StageLayout lay = StageLayout.build(Scene.DEPTH, line, 1920f, 1080f, 5, p, M, V3);
            float zMin = 1e9f, zMax = -1e9f;
            int swung = 0;
            for (StageLayout.Box b : lay.boxes) {
                zMin = Math.min(zMin, b.zRest);
                zMax = Math.max(zMax, b.zRest);
                if (Math.abs(b.inRotX) >= 30f && b.inZ < 0f) swung++;
            }
            check(swung == lay.boxes.length, "every depth letter flies in on the X axis from behind");
            check(zMax > 0f && zMin < 0f, "the hero sits in front (+z), supporting words behind (-z)");
            StageLayout.Pose dpose = new StageLayout.Pose();
            StageLayout.Box b0 = lay.boxes[0];
            lay.pose(b0, b0.start + 0.02f, dpose);
            check(Math.abs(dpose.rotX) > 8f && dpose.z < b0.zRest, "a depth letter starts rotated and far");
            lay.pose(b0, b0.start + 3f, dpose);
            near(dpose.rotX, 0f, 0.01f, "depth settles flat");
            near(dpose.z, b0.zRest, 0.01f, "depth settles at its resting depth");
        }

        // ---- TTML, ELRC and backing vocals
        {
            String ttml = "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div>"
                    + "<p begin=\"00:10.000\" end=\"00:13.000\" ttm:agent=\"v1\"><span begin=\"00:10.000\" end=\"00:10.400\">Hello</span> <span begin=\"00:10.500\" end=\"00:11.000\">darkness</span> <span begin=\"00:11.200\" end=\"00:11.800\">my</span> <span begin=\"00:12.000\" end=\"00:12.600\">old</span> <span begin=\"00:12.600\" end=\"00:13.000\">friend</span></p>"
                    + "<p begin=\"00:13.500\" end=\"00:15.000\" ttm:role=\"x-bg\"><span begin=\"00:13.500\" end=\"00:14.200\">(ooh)</span></p>"
                    + "<p begin=\"00:16.000\" end=\"00:18.000\" ttm:agent=\"v2\"><span begin=\"00:16.000\" end=\"00:17.000\">And</span> <span begin=\"00:17.000\" end=\"00:18.000\">you</span></p>"
                    + "</div></body></tt>";
            LyricLine[] tl = LyricParser.parseTtml(ttml, 200f);
            check(tl.length == 3, "ttml: three lines, got " + tl.length);
            check("Hello darkness my old friend".equals(tl[0].text), "ttml: line text joins its spans: " + tl[0].text);
            check(tl[0].words.length == 5, "ttml: five word spans");
            near(tl[0].words[1].start, 10.5f, 0.001f, "ttml: span begin becomes the word start");
            near(tl[0].start, 10f, 0.001f, "ttml: line begin");
            check(!tl[0].backing && !tl[0].duet, "ttml: v1 line is a plain lead vocal");
            check(tl[1].backing, "ttml: ttm:role=x-bg is a backing vocal");
            check(tl[2].duet, "ttml: ttm:agent=v2 is the duet's second voice");
            near(LyricParser.ttmlTime("00:01:23.450", -1f), 83.45f, 0.01f, "ttml time hh:mm:ss.ms");
            near(LyricParser.ttmlTime("01:23.45", -1f), 83.45f, 0.01f, "ttml time mm:ss");
            near(LyricParser.ttmlTime("12.5s", -1f), 12.5f, 0.001f, "ttml time seconds");
            check(LyricParser.isBackingText("(ooh yeah)") && !LyricParser.isBackingText("ooh yeah"), "parenthesised lines are backing vocals");

            // LRC backing + ELRC word tags
            List<LyricParser.RawLine> raw2 = LyricParser.parseLrc("[00:01.00]<00:01.00>Hello <00:01.50>world\n[00:03.00](ooh)\n");
            LyricLine[] bl = LyricParser.buildLines(raw2, 100f);
            check(bl.length == 2, "lrc: two lines");
            check(bl[0].words.length == 2 && Math.abs(bl[0].words[1].start - 1.5f) < 0.01f, "elrc: inline word tags keep exact timing");
            check(bl[1].backing, "lrc: a parenthesised line is flagged as backing");

            // backing styling: smaller, text face, softer, opposite bubble side in Message
            LyricLine lead = bl[0];
            StageLayout leadLay = StageLayout.build(Scene.DRIFT, lead, 1920f, 1080f, 5, p, M, V3);
            StageLayout backLay = StageLayout.build(Scene.DRIFT, bl[1], 1920f, 1080f, 5, p, M, V3);
            check(backLay.boxes[0].backing && !leadLay.boxes[0].backing, "backing boxes carry the flag for softer styling");
            // same line, flagged as backing or not: the backing one is set smaller (same seed, same fit)
            LyricLine sameNotBacking = new LyricLine(bl[1].text, bl[1].start, bl[1].end, bl[1].words, bl[1].lang, bl[1].repeats, bl[1].sub);
            StageLayout notBackingLay = StageLayout.build(Scene.DRIFT, sameNotBacking, 1920f, 1080f, 5, p, M, V3);
            check(backLay.boxes[0].size < notBackingLay.boxes[0].size, "backing vocals are set smaller (" + backLay.boxes[0].size + " vs " + notBackingLay.boxes[0].size + ")");
            check(backLay.boxes[0].fontRole == 1, "backing vocals use the text face");
            StageLayout mLay = StageLayout.build(Scene.MESSAGE, bl[1], 1080f, 2220f, 5, p, M, V3);
            check(mLay.bubbles != null && mLay.bubbles.length >= 1, "backing line still gets bubbles in Message");
            check(mLay.boxes[0].backing, "message backing letters are flagged");
        }

        // ---- the six AMV styles
        {
            LyricLine line = lines[5];
            // Impact: caps, rows fill the width, hero in an accent box with inverted ink, slam entrance
            StageLayout im = StageLayout.build(Scene.IMPACT, line, 1920f, 1080f, 5, p, M, V3);
            float minX = 1e9f, maxX = -1e9f;
            boolean allCaps = true;
            for (StageLayout.Box b : im.boxes) {
                minX = Math.min(minX, b.cx - b.tw * 0.5f);
                maxX = Math.max(maxX, b.cx + b.tw * 0.5f);
                if (!b.text.equals(b.text.toUpperCase())) allCaps = false;
            }
            check(allCaps, "impact: every letter is upper case");
            check(maxX - minX > 0.70f * 1920f, "impact: rows fill the width (" + (maxX - minX) + ")");
            check(im.bubbles != null && im.bubbles.length == 1 && im.bubbles[0].wipe, "impact: hero highlight box");
            StageLayout.Pose ip = new StageLayout.Pose();
            StageLayout.Box ib = im.boxes[0];
            im.pose(ib, ib.start + 0.01f, ip);
            check(ip.sx > 1.15f, "impact: the word slams in from scale 1.45 (" + ip.sx + ")");
            im.pose(ib, ib.start + 2f, ip);
            near(ip.sx, 1f, 0.01f, "impact: settles at 1.0");

            // Slice: hero flagged, hero rest pose, others fly in from the sides
            StageLayout sl = StageLayout.build(Scene.SLICE, line, 1920f, 1080f, 5, p, M, V3);
            int heroBoxes = 0, moved = 0;
            for (StageLayout.Box b : sl.boxes) {
                if (b.hero) heroBoxes++;
                else if (Math.abs(b.inDx) > 1f) moved++;
            }
            check(heroBoxes > 0, "slice: the hero word is flagged for the two-half clip");
            check(moved > 0, "slice: supporting words fly in from the sides");

            // Echo: hero flagged and much bigger than the supporting words
            StageLayout ec = StageLayout.build(Scene.ECHO, line, 1920f, 1080f, 5, p, M, V3);
            float hMax = 0f, sMax = 0f;
            for (StageLayout.Box b : ec.boxes) {
                if (b.hero) hMax = Math.max(hMax, b.size);
                else sMax = Math.max(sMax, b.size);
            }
            check(hMax > 2f * sMax, "echo: the hero word towers over the supporting words (" + hMax + " vs " + sMax + ")");

            // Cinema: serif roles (3 regular, 4 italic hero) and a wide tracking entrance
            StageLayout ci = StageLayout.build(Scene.CINEMA, line, 1920f, 1080f, 5, p, M, V3);
            boolean serifRole = true, italicHero = false, tracked = true;
            for (StageLayout.Box b : ci.boxes) {
                if (b.fontRole != 3 && b.fontRole != 4) serifRole = false;
                if (b.fontRole == 4) italicHero = true;
                if (Math.abs(b.track - 0.20f) > 0.001f) tracked = false;
            }
            check(serifRole, "cinema: serif roles only");
            check(italicHero, "cinema: the hero is set in the serif italic");
            check(tracked, "cinema: tracking animates from +0.22em");
            StageLayout.Pose cp = new StageLayout.Pose();
            StageLayout.Box cb0 = ci.boxes[0], cb1 = ci.boxes[ci.boxes.length - 1];
            ci.pose(cb0, cb0.start + 0.01f, cp);
            float dx0 = cp.dx;
            ci.pose(cb1, cb1.start + 0.01f, cp);
            check(Math.abs(dx0) > 0.5f || Math.abs(cp.dx) > 0.5f, "cinema: letters start spread and tighten");

            // Whip: the page arrives rotated ±90 and the words carry the rotation
            StageLayout wh = StageLayout.build(Scene.WHIP, line, 1920f, 1080f, 5, p, M, V3);
            check(Math.abs(wh.whipDeg) == 90f, "whip: the page whips in from ±90 degrees (" + wh.whipDeg + ")");
            StageLayout.Pose wp = new StageLayout.Pose();
            wh.pose(wh.boxes[0], wh.boxes[0].start + 0.01f, wp);
            check(Math.abs(wp.rotDeg - wh.boxes[0].rotDeg) > 10f, "whip: words start rotated and settle square");
            check(StageLayout.hasTrail(Scene.WHIP), "whip: ghost trails enabled");

            // Glitch: scatter geometry under the glitch style, letters intact
            StageLayout gl = StageLayout.build(Scene.GLITCH, line, 1920f, 1080f, 5, p, M, V3);
            check(Scene.GLITCH.equals(gl.style) && gl.boxes.length > 0 && gl.links.length > 0, "glitch: has letters and links");
            for (StageLayout.Box b : gl.boxes) check(b.letterIndex >= 0 && !Float.isNaN(b.cx), "glitch: no NaN / whole-word boxes");

            // auto picks the AMV styles when the vibe calls for them
            int seen = 0;
            for (int sd = 0; sd < 200; sd++) {
                String tpl = Scene.chooseV3(lines[5], sd * 7919, Vibe.of(Vibe.HYPE).withBpm(150f)).template;
                if (Scene.IMPACT.equals(tpl) || Scene.SLICE.equals(tpl) || Scene.GLITCH.equals(tpl) || Scene.WHIP.equals(tpl)
                        || Scene.ECHO.equals(tpl) || Scene.CINEMA.equals(tpl)) seen++;
            }
            check(seen > 20, "auto: AMV styles show up in a hype song (" + seen + "/200)");
        }

        // ---- message entry variety: bubbles do not all enter the same way
        {
            int spread = 0, stretch = 0, drop = 0, pop = 0;
            for (int li = 0; li < lines.length; li++) {
                StageLayout l = StageLayout.build(Scene.MESSAGE, lines[li], 1080f, 2220f, 31 + li, p, M, V3);
                for (StageLayout.Bubble b : l.bubbles) {
                    if (b.inSx > 1.1f) stretch++;
                    else if (b.inSx < 0.8f) pop++;
                    else if (b.inDy < -0.05f) drop++;
                    else spread++;
                }
            }
            int kinds = (stretch > 0 ? 1 : 0) + (pop > 0 ? 1 : 0) + (drop > 0 ? 1 : 0) + (spread > 0 ? 1 : 0);
            check(kinds >= 3, "message: entries vary across the thread (" + kinds + " kinds: pop " + pop + ", stretch " + stretch + ", drop " + drop + ", spread " + spread + ")");
            boolean sawLetterSpread = false;
            for (int li = 0; li < lines.length && !sawLetterSpread; li++) {
                StageLayout l = StageLayout.build(Scene.MESSAGE, lines[li], 1080f, 2220f, 31 + li, p, M, V3);
                for (StageLayout.Box bx : l.boxes) if (bx.inDx != 0f) sawLetterSpread = true;
            }
            check(sawLetterSpread, "message: some bubbles morph in letter by letter");
        }

        // ---- Message thread: bubbles accumulate across lines and scroll, never clearing
        {
            StageLayout th = StageLayout.buildMessageThread(lines, 2, 1080f, 2220f, 5, p, M, V3);
            check(th.bubbles != null && th.bubbles.length >= 3, "thread: bubbles accumulate (" + (th.bubbles == null ? 0 : th.bubbles.length) + ")");
            float maxBottom = -1e9f;
            for (StageLayout.Bubble b : th.bubbles) maxBottom = Math.max(maxBottom, b.cy + b.h * 0.5f);
            near(maxBottom, 2220f - 0.115f * 2220f, 2f, "thread: the newest bubble sits at the safe bottom");
            boolean sorted = true;
            for (int g = 1; g < th.bubbles.length; g++) if (th.bubbles[g].wordIndex < th.bubbles[g - 1].wordIndex) sorted = false;
            check(sorted, "thread: bubbles are ordered oldest to newest");
            boolean older = false;
            for (StageLayout.Bubble b : th.bubbles) if (b.start < lines[1].start) older = true;
            check(older, "thread: bubbles from the previous lines are still there");
            check(th.msgThreadH > 0f && th.msgThreadH <= 2220f, "thread: thread height is tracked for the scroll (" + th.msgThreadH + ")");
            // the thread grows as more lines arrive
            StageLayout th1 = StageLayout.buildMessageThread(lines, 1, 1080f, 2220f, 5, p, M, V3);
            check(th.bubbles.length >= th1.bubbles.length, "thread: more lines never remove bubbles");
            // every bubble's letters are in the thread and stay inside the bubble's x range
            for (StageLayout.Bubble b : th.bubbles) {
                boolean any = false;
                for (StageLayout.Box bx : th.boxes) {
                    if (bx.wordIndex >= b.wordIndex && bx.wordIndex < b.wordIndex + 3) {
                        any = true;
                        break;
                    }
                }
                check(any, "thread: bubble " + b.wordIndex + " has its letters");
            }
        }

        // ---- backgrounds: every engine fills the buffer with colour, deterministically
        {
            int bgw = 48, bgh = 27;
            int[] a = new int[bgw * bgh];
            int[] b = new int[bgw * bgh];
            int c0 = 0xFFFFD9C2, c1 = 0xFFFFB38A, c2 = 0xFFFF8FA3, base = 0xFF0B0A10;
            for (int st = Backdrop.MESH; st <= Backdrop.SATIN; st++) {
                Backdrop.fill(a, bgw, bgh, st, c0, c1, c2, base, 3.2f, 1f, 1f);
                Backdrop.fill(b, bgw, bgh, st, c0, c1, c2, base, 3.2f, 1f, 1f);
                boolean same = true, varied = false;
                int first = a[0];
                for (int i = 0; i < a.length; i++) {
                    if (a[i] != b[i]) same = false;
                    if (a[i] != first) varied = true;
                    if ((a[i] >>> 24) != 255) check(false, "backdrop " + Backdrop.NAMES[st] + " is opaque");
                }
                check(same, "backdrop " + Backdrop.NAMES[st] + ": deterministic");
                check(varied, "backdrop " + Backdrop.NAMES[st] + ": has colour, not a flat fill");
                float lum = Backdrop.luminance(a);
                check(lum > 0f && lum < 1f, "backdrop " + Backdrop.NAMES[st] + ": luminance in range (" + lum + ")");
                // time moves it
                int[] t2 = new int[bgw * bgh];
                Backdrop.fill(t2, bgw, bgh, st, c0, c1, c2, base, 9.7f, 1f, 1f);
                boolean moves = false;
                for (int i = 0; i < a.length; i++) if (a[i] != t2[i]) moves = true;
                check(moves, "backdrop " + Backdrop.NAMES[st] + ": animates over time");
            }
            // different engines look different
            int[] m = new int[bgw * bgh], pl = new int[bgw * bgh];
            Backdrop.fill(m, bgw, bgh, Backdrop.MESH, c0, c1, c2, base, 3.2f, 1f, 1f);
            Backdrop.fill(pl, bgw, bgh, Backdrop.PLASMA, c0, c1, c2, base, 3.2f, 1f, 1f);
            boolean bdiff = false;
            for (int i = 0; i < m.length; i++) if (m[i] != pl[i]) bdiff = true;
            check(bdiff, "backdrop: mesh and plasma differ");
            check(Backdrop.PRESETS.length == Backdrop.PRESET_NAMES.length && Backdrop.PRESETS.length >= 6, "backdrop: gradient presets");
            for (int[] pr : Backdrop.PRESETS) check(pr.length == 3 && (pr[0] >>> 24) == 255, "backdrop: preset colours opaque");
            check(Backdrop.autoFor(Vibe.HYPE) != Backdrop.autoFor(Vibe.CALM), "backdrop: auto follows the vibe");
        }

        // ---- edge cases: odd lines, odd sizes, odd scales must never throw or produce NaN
        {
            String[] texts = {"Hello", "I", "Supercalifragilisticexpialidocious",
                    "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty",
                    "", "\u541b\u306e\u3053\u3068\u304c\u597d\u304d", "\ud83c\udfb5\ud83d\udd25 fire", "   ", "-", "a b"};
            float[][] sizes = {{320f, 240f}, {1920f, 1080f}, {1080f, 2400f}, {2220f, 1080f}};
            float[] scales = {0.6f, 1f, 1.3f};
            int[] vibes = {Vibe.SAD, Vibe.CALM, Vibe.WARM, Vibe.BOLD, Vibe.HYPE};
            int built = 0;
            for (String text : texts) {
                LyricLine line = makeLine(text, 0f, text.isEmpty() ? 0f : 4f);
                for (String style : Scene.ALL) {
                    for (float[] sz : sizes) {
                        Vibe v = Vibe.of(vibes[(built + style.length()) % 5]).withTypeScale(scales[built % 3]);
                        StageLayout lay = StageLayout.build(style, line, sz[0], sz[1], 17 + built, p, M, v);
                        built++;
                        if (lay == null) {
                            check(false, "edge: " + style + " returned null for '" + text + "'");
                            continue;
                        }
                        for (StageLayout.Box b : lay.boxes) {
                            if (Float.isNaN(b.cx) || Float.isNaN(b.cy) || Float.isNaN(b.size) || Float.isInfinite(b.cx)
                                    || Float.isInfinite(b.cy) || b.size <= 0f) {
                                check(false, "edge: " + style + " NaN/size on '" + text + "' " + sz[0] + "x" + sz[1]);
                                break;
                            }
                        }
                        if (lay.bubbles != null) {
                            for (StageLayout.Bubble bb : lay.bubbles) {
                                if (Float.isNaN(bb.cx) || Float.isNaN(bb.cy) || bb.w <= 0f || bb.h <= 0f) {
                                    check(false, "edge: " + style + " bubble NaN on '" + text + "'");
                                    break;
                                }
                            }
                        }
                    }
                }
            }
            check(built > 500, "edge: " + built + " layout builds survived");
            LyricLine[] mixed = {makeLine("", 0f, 1f), makeLine("one two", 1f, 2f), makeLine("three", 2f, 2f)};
            StageLayout th = StageLayout.buildMessageThread(mixed, 2, 1080f, 2220f, 7, p, M, V3);
            check(th != null && th.bubbles != null && th.bubbles.length >= 2, "edge: thread skips an empty line and keeps going");
            StageLayout th0 = StageLayout.buildMessageThread(new LyricLine[]{makeLine("", 0f, 1f)}, 0, 1080f, 2220f, 7, p, M, V3);
            check(th0 != null && th0.bubbles != null, "edge: thread of only an empty line does not throw");
            int[] tiny = new int[4];
            Backdrop.fill(tiny, 2, 2, Backdrop.PLASMA, 0xFFFFFFFF, 0xFF000000, 0xFFFF0000, 0xFF000000, 0f, 0f, 0f);
            check((tiny[0] >>> 24) == 255, "edge: 2x2 backdrop opaque");
            int[] none = new int[16];
            Backdrop.fill(none, 4, 4, 99, 0xFF112233, 0xFF445566, 0xFF778899, 0xFF000000, 1f, 1f, 1f);
            check((none[0] >>> 24) == 255, "edge: unknown backdrop style falls back");
            Backdrop.fill(null, 4, 4, Backdrop.MESH, 0, 0, 0, 0, 0f, 1f, 1f);
            check(Backdrop.luminance(null) == 0f && Backdrop.luminance(new int[0]) == 0f, "edge: empty backdrop buffers");
            check(LyricParser.parseLrc("").isEmpty(), "edge: empty LRC");
            check(LyricParser.parseLrc("just some text without timestamps").isEmpty(), "edge: LRC without timestamps");
            LyricLine[] tt = LyricParser.parseTtml("<tt xmlns=\"http://www.w3.org/ns/ttml\"></tt>", 60f);
            check(tt != null && tt.length == 0, "edge: empty TTML");
            LyricLine[] bad = LyricParser.parseTtml("<tt><body><p begin=\"oops\" end=\"x\"><span begin=\"?\">hi</span></p></body></tt>", 60f);
            check(bad != null, "edge: malformed TTML does not throw");
            check(TextSanitizer.sanitizeTitle(null).isEmpty() && TextSanitizer.sanitizeArtist(null).isEmpty(), "edge: null title/artist");
            check(TextSanitizer.sanitizeTitle("").isEmpty(), "edge: empty title");
            check(TextSanitizer.readings("", "").size() == 1 && TextSanitizer.readings(null, null).size() == 1, "edge: readings of an empty title");
            for (int sd = -5; sd < 40; sd++) {
                for (int vk = 0; vk < 5; vk++) {
                    Scene sc = Scene.chooseV3(makeLine("hold on to me", 0f, 3f), sd, Vibe.of(vk));
                    check(sc != null && sc.template != null, "edge: chooseV3 null");
                }
            }
        }

        // ---- metadata sanitizer
        {
            check("Kesariya".equals(TextSanitizer.sanitizeTitle("Kesariya (Official Video) | Full Song [4K]")), "sanitize: " + TextSanitizer.sanitizeTitle("Kesariya (Official Video) | Full Song [4K]"));
            check("Tum Hi Ho".equals(TextSanitizer.sanitizeTitle("Tum Hi Ho - Official Audio")), "sanitize dash: " + TextSanitizer.sanitizeTitle("Tum Hi Ho - Official Audio"));
            check("Song".equals(TextSanitizer.sanitizeTitle("Song feat. Someone")), "sanitize feat: " + TextSanitizer.sanitizeTitle("Song feat. Someone"));
            check("Stay With Me".equals(TextSanitizer.sanitizeTitle("Stay With Me")), "sanitize leaves real titles alone: " + TextSanitizer.sanitizeTitle("Stay With Me"));
            check("Arijit Singh".equals(TextSanitizer.sanitizeArtist("Arijit Singh - Topic")), "sanitize artist - Topic: " + TextSanitizer.sanitizeArtist("Arijit Singh - Topic"));
            check("Someone".equals(TextSanitizer.sanitizeArtist("SomeoneVEVO")), "sanitize artist VEVO: " + TextSanitizer.sanitizeArtist("SomeoneVEVO"));
            check("Alpha".equals(TextSanitizer.artists("Alpha, Beta").get(0)) && TextSanitizer.artists("Alpha, Beta").size() == 2, "artists are split, main one first");
            check("Arijit Singh".equals(TextSanitizer.artists("Arijit Singh - Topic").get(0)), "artists start with the cleaned name");
            check("abc123".equals(TextSanitizer.norm("Abc 123!")), "norm keeps letters and digits only");
        }

        // ---- lyric ranking across providers
        {
            check(LyricsRank.tier(true, true) == LyricsRank.WORD_SYNCED, "word-synced tier");
            check(LyricsRank.tier(true, false) == LyricsRank.SYNCED, "synced tier");
            check(LyricsRank.tier(false, false) == LyricsRank.PLAIN, "plain tier");
            int[] tiers = {LyricsRank.PLAIN, LyricsRank.SYNCED, 0, LyricsRank.WORD_SYNCED};
            int[] prio = {0, 1, 2, 3};
            check(LyricsRank.pick(tiers, prio) == 3, "word-synced wins even from the last provider");
            int[] tiers2 = {LyricsRank.SYNCED, LyricsRank.SYNCED};
            check(LyricsRank.pick(tiers2, new int[]{0, 1}) == 0, "tie goes to the higher-priority provider");
            check(LyricsRank.pick(new int[]{0, 0, 0}, new int[]{0, 1, 2}) == -1, "no results = no pick");
            int[] tiers3 = {0, LyricsRank.PLAIN, 0};
            check(LyricsRank.pick(tiers3, new int[]{0, 1, 2}) == 1, "a plain fallback still wins when it is the only one");
        }

        // ---- spring
        near(StageLayout.spring(0f, 12.25f), 0f, 0.0001f, "spring(0)");
        near(StageLayout.spring(0.05f, 12.25f), 0.126f, 0.01f, "spring(0.05)");
        check(StageLayout.spring(2f, 12.25f) > 0.999f, "spring settles");

        hinglish();
        oddFiles();
        rightToLeft();
        turns();
        taps();

        System.out.println(fails == 0 ? "ALL CORE CHECKS PASSED" : (fails + " CHECK(S) FAILED"));
        if (fails > 0) System.exit(1);
    }

    /** Files that once put the wrong thing on the stage, or closed the app. */
    static void oddFiles() {
        check(!LyricFormats.parse("[00:00.000] 作词 : Foo\n[00:01.000] 作曲 : Bar", 200f).usable(), "credits alone are not lyrics");
        LyricFormats.parse("lines:\n  - \t\n  - text: hi\n    start_ms: 10\n", 10f);
        LyricLine l = LyricParser.buildLines(LyricParser.parseLrc("[00:01.00](ओ रे पिया)\n[00:05.00]दिल"), 9f)[0];
        check(l.backing && Deva.romanizeLines(new LyricLine[]{l})[0].backing, "a backing line stays one in Latin letters");
        check(com.dhruv.lyricmotion.core.Look.fromJson("\uFEFF" + new com.dhruv.lyricmotion.core.Look().toJson()) != null, "a look saved with a byte order mark");
    }

    static void hinglish() {
        String[][] w = {{"करते", "karte"}, {"उसने", "usne"}, {"समझना", "samajhna"}, {"समझते", "samajhte"}, {"धड़कन", "dharkan"}, {"मतलब", "matlab"},
                {"अपना", "apna"}, {"आसमान", "aasmaan"}, {"सनम", "sanam"}, {"नज़र", "nazar"}, {"मोहब्बत", "mohabbat"}, {"ज़िंदगी", "zindagi"},
                {"बरसात", "barsaat"}, {"जगमग", "jagmag"}, {"कमर", "kamar"}, {"पागल", "paagal"}, {"सपने", "sapne"}};
        for (String[] p : w) check(p[1].equals(Deva.romanize(p[0])), p[0] + " is " + p[1] + ", not " + Deva.romanize(p[0]));
    }

    /** Arabic and Hebrew: words in one piece, and each row read from the right. */
    static void rightToLeft() {
        check(LyricParser.splitLetters("حبيبي").length == 1 && LyricParser.splitLetters("dil").length == 3, "joined scripts stay whole");
        LyricLine l = LyricParser.buildLines(LyricParser.parseLrc("[00:01.00]يا حبيبي تعال معي الليلة\n[00:05.00]x"), 9f)[0];
        for (String mode : new String[]{Scene.POSTER, Scene.IMPACT, Scene.CINEMA, Scene.DRIFT}) {
            StageLayout s = StageLayout.build(mode, l, 1080f, 2220f, 5, Palette.fallback(5), M, Vibe.of(Vibe.WARM), new com.dhruv.lyricmotion.core.Look());
            StageLayout.Box last = null;
            for (StageLayout.Box b : s.boxes) {
                if (last != null && Math.abs(b.cy - last.cy) < 0.3f * b.size) check(b.cx < last.cx, mode + ": the next word is to the left");
                last = b;
            }
        }
    }

    /** A turn keeps its centre, does nothing at zero, and looks the same whatever the pixel density. */
    static void turns() {
        float[] m = new float[9], n = new float[9];
        Turn.matrix(0f, 0f, 300f, 500f, 1f, 1000f, m);
        for (int i = 0; i < 9; i++) near(m[i], i % 4 == 0 ? 1f : 0f, 1e-4f, "no turn is the identity");
        for (int xd = -40; xd <= 40; xd += 20) for (int yd = -40; yd <= 40; yd += 20) {
            Turn.matrix(xd, yd, 300f, 500f, 1.2f, 1000f, m);
            Turn.matrix(xd, yd, 900f, 1500f, 1.2f, 3000f, n);
            double[] c = at(m, 300, 500), a = at(m, 420, 380), b = at(n, 1260, 1140);
            check(Math.abs(c[0] - 300) < 0.01 && Math.abs(c[1] - 500) < 0.01, "a turn keeps its centre");
            check(Math.abs(a[0] * 3 - b[0]) < 0.1 && Math.abs(a[1] * 3 - b[1]) < 0.1, "a turn does not depend on density");
        }
        Turn.matrix(0f, 30f, 0f, 0f, 1f, 1000f, m);
        check(at(m, 100, 100)[1] < 100 && at(m, -100, 100)[1] > 100, "what goes away gets smaller");
    }

    static double[] at(float[] m, double x, double y) {
        double w = m[6] * x + m[7] * y + m[8];
        return new double[]{(m[0] * x + m[1] * y + m[2]) / w, (m[3] * x + m[4] * y + m[5]) / w};
    }

    /** Taps by a human: uneven, one missed, one double. */
    static void taps() {
        java.util.Random r = new java.util.Random(4);
        for (float bpm : new float[]{62f, 96f, 128f, 174f}) {
            TapTempo t = new TapTempo();
            double beat = 60.0 / bpm;
            for (int i = 0; i < 16; i++) {
                if (i == 7) continue;
                t.tap(30 + i * beat + r.nextGaussian() * 0.02);
                if (i == 3) check(t.grid().confidence > 0f, "four taps are enough");
            }
            BeatGrid g = t.grid();
            near(g.bpm, bpm, bpm * 0.012f, "tapped tempo " + bpm);
            double off = (g.anchorSec - 30) / beat;
            near((float) (off - Math.round(off)) * (float) beat, 0f, 0.03f, "tapped beat " + bpm);
        }
        TapTempo t = new TapTempo();
        t.tap(1);
        t.tap(1.05);
        check(t.count() == 1, "a bounce is not a beat");
        t.tap(9);
        check(t.count() == 1 && t.grid().confidence == 0f, "a pause starts again");
    }
}
