import com.dhruv.lyricmotion.core.WordActs;
import com.dhruv.lyricmotion.core.GraphRun;
import com.dhruv.lyricmotion.core.InfiniteRun;
import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Scene;
import com.dhruv.lyricmotion.core.SingRun;
import com.dhruv.lyricmotion.core.StageLayout;
import com.dhruv.lyricmotion.core.TextMeasurer;
import com.dhruv.lyricmotion.core.Vibe;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Typesetting rules, checked with the app's real faces: every mode, the four sample songs, four
 * screens and a set of looks. Words stay on the screen, stand a real word space apart and share a
 * baseline; blocks use the height of an upright phone; a sung line never freezes.
 *
 * Usage: java -Djava.awt.headless=true -cp out LayoutTest [project root]
 */
public class LayoutTest {
    static int fails, checks;
    static final Map<String, Integer> failed = new HashMap<>();
    static String root = ".";
    static Vibe vibe;

    static void check(boolean ok, String rule, String where) {
        checks++;
        if (ok) return;
        fails++;
        Integer seen = failed.get(rule);
        failed.put(rule, seen == null ? 1 : seen + 1);
        if (seen == null || seen < 3) System.out.println("FAIL: " + rule + ": " + where);
    }

    // ------------------------------------------------------------------ the app's faces, measured

    static final Map<String, Font> FACES = new HashMap<>();
    static final Map<String, float[]> SEEN = new HashMap<>();
    static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    static Font face(int role) {
        String path = role == 2 ? "fonts/Inter.ttf" : role == 3 ? "fonts/InstrumentSerif-Regular.ttf"
                : role == 4 ? "fonts/InstrumentSerif-Italic.ttf" : role == 0 ? vibe.displayFont : vibe.textFont;
        Font f = FACES.get(path);
        if (f == null) {
            try {
                f = Font.createFont(Font.TRUETYPE_FONT, new File(root, "app/src/main/assets/" + path)).deriveFont(100f);
            } catch (Exception e) {
                throw new RuntimeException(path, e);
            }
            FACES.put(path, f);
        }
        return f;
    }

    /** advance, ink up, ink down, left bearing, right bearing, in em. */
    static float[] metrics(String text, int role) {
        String key = (role < 2 ? (role == 0 ? vibe.displayFont : vibe.textFont) : "" + role) + '|' + text;
        float[] v = SEEN.get(key);
        if (v == null) {
            Font f = face(role);
            if (f.canDisplayUpTo(text) >= 0) f = new Font("SansSerif", Font.PLAIN, 100);
            TextLayout l = new TextLayout(text.isEmpty() ? " " : text, f, FRC);
            Rectangle2D b = l.getBounds();
            float adv = text.isEmpty() ? 0f : l.getAdvance();
            v = new float[]{adv / 100f, (float) -b.getMinY() / 100f, (float) b.getMaxY() / 100f,
                    (float) b.getMinX() / 100f, (adv - (float) b.getMaxX()) / 100f};
            SEEN.put(key, v);
        }
        return v;
    }

    static final TextMeasurer M = new TextMeasurer() {
        @Override
        public float width(String text, float px) {
            return width(text, px, 0);
        }

        @Override
        public float width(String text, float px, int role) {
            return metrics(text, role)[0] * px;
        }

        @Override
        public float baseline(int role) {
            LineMetrics m = face(role).getLineMetrics("H", FRC);
            return (m.getAscent() - m.getDescent()) / 200f;
        }

        @Override
        public void ink(String text, int role, float[] out) {
            System.arraycopy(metrics(text, role), 1, out, 0, 4);
        }
    };

    static float space(int role) {
        return metrics("n n", role)[0] - 2f * metrics("n", role)[0];
    }

    // ------------------------------------------------------------------ helpers

    static LyricLine[] song(String name) throws Exception {
        byte[] raw = Files.readAllBytes(new File(root, "tools/preview/" + name + ".lrc").toPath());
        return LyricParser.buildLines(LyricParser.parseLrc(new String(raw, StandardCharsets.UTF_8)), 0f);
    }

    static final Palette PAL = new Palette(new int[]{0xFF4A7DF0, 0xFFE0457B, 0xFFFFB86B}, 0xFF0B0B12);

    /** A word as it stands on the stage: its ink, and where its baseline and its edges are. */
    static final class Word {
        StageLayout.Box first, last;
        int index;
        double cos, sin, x0, y0, x1, y1;     // the two ends of the baseline

        Word(StageLayout.Box a, StageLayout.Box z, float zoom) {
            first = a;
            last = z;
            index = a.wordIndex;
            double r = Math.toRadians(a.rotDeg);
            cos = Math.cos(r);
            sin = Math.sin(r);
            x0 = a.cx - cos * a.tw * 0.5 * zoom - sin * a.base * zoom;
            y0 = a.cy - sin * a.tw * 0.5 * zoom + cos * a.base * zoom;
            x1 = z.cx + cos * z.tw * 0.5 * zoom - sin * z.base * zoom;
            y1 = z.cy + sin * z.tw * 0.5 * zoom + cos * z.base * zoom;
        }
    }

    static List<Word> words(StageLayout.Box[] bs, float unit) {
        List<Word> out = new ArrayList<>();
        for (int i = 0, j; i < bs.length; i = j) {
            j = i + 1;
            while (j < bs.length && bs[j].wordIndex == bs[i].wordIndex) j++;
            out.add(new Word(bs[i], bs[j - 1], 1f + bs[i].zRest / (0.95f * unit)));
        }
        return out;
    }

    /** Corners of a letter's ink on the stage. */
    static double[] corners(StageLayout.Box b, StageLayout.Pose p, float unit) {
        double k = 1 + p.z / (0.95 * unit), r = Math.toRadians(p.rotDeg), c = Math.cos(r), s = Math.sin(r);
        double[] v = new double[8];
        for (int i = 0; i < 4; i++) {
            double x = (i == 0 || i == 3 ? -0.5 : 0.5) * b.tw * p.sx * k;
            double y = (i < 2 ? b.base - b.inkUp : b.base + b.inkDown) * p.sy * k;
            v[2 * i] = b.cx + p.dx + x * c - y * s;
            v[2 * i + 1] = b.cy + p.dy + x * s + y * c;
        }
        return v;
    }

    /** Do two convex quads overlap by more than `slack` px? */
    static boolean meet(double[] a, double[] b, double slack) {
        return gap(a, b) < -slack && gap(b, a) < -slack;
    }

    private static double gap(double[] a, double[] b) {
        double best = -1e9;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double nx = a[2 * j + 1] - a[2 * i + 1], ny = a[2 * i] - a[2 * j], len = Math.hypot(nx, ny);
            if (len < 1e-6) continue;
            double near = 1e9;
            for (int k = 0; k < 4; k++) near = Math.min(near, ((b[2 * k] - a[2 * i]) * nx + (b[2 * k + 1] - a[2 * i + 1]) * ny) / len);
            best = Math.max(best, near);
        }
        return best;
    }

    static final String[] MODES = {Scene.SING, Scene.POSTER, Scene.IMPACT, Scene.SLICE, Scene.WHIP, Scene.ECHO, Scene.CINEMA,
            Scene.DRIFT, Scene.DEPTH, Scene.ANGLE, Scene.SCATTER, Scene.GLITCH, Scene.SOLO, Scene.STAIRS, Scene.WAVE, Scene.SPINE, Scene.MESSAGE};
    static final String[] SONGS = {"sample", "sad", "hype", "hindi"};
    static final int[][] SCREENS = {{1080, 2220}, {2220, 1080}, {720, 1280}, {1600, 2560}};

    static Map<String, Look> looks() {
        Map<String, Look> m = new java.util.LinkedHashMap<>();
        m.put("default", new Look());
        Look wide = new Look().num("spacing", 2f).num("spread", 1.6f).num("tilt", 2f).num("typeScale", 1.6f);
        m.put("everything up", wide);
        Look small = new Look().num("spacing", 0.6f).num("spread", 0.5f).num("tilt", 0f).num("typeScale", 0.6f).num("motion", 0f);
        m.put("everything down", small);
        Look caps = new Look();
        caps.textCase = "upper";
        caps.font = "archivo";
        caps.links = false;
        m.put("caps, wide face, no links", caps);
        Look serif = new Look();
        serif.font = "instrument";
        serif.entrance = "whip";
        serif.num("motion", 1.6f);
        m.put("serif, whip", serif);
        Look echo = new Look();
        echo.font = "rozha";
        echo.entrance = "echo";
        m.put("rozha, echo", echo);
        return m;
    }

    // ------------------------------------------------------------------ at rest

    static void rest(String mode, String song, LyricLine line, int w, int h, String lookName, Look look) {
        String at = mode + ", " + song + ", " + w + "x" + h + ", " + lookName + ", '" + line.text + "'";
        StageLayout lay = StageLayout.build(mode, line, w, h, 4242 ^ LyricParser.hash(line.text), PAL, M, vibe, look);
        float unit = Math.min(w, h);
        StageLayout.Pose p = new StageLayout.Pose();
        double top = 1e9, bottom = -1e9, left = 1e9, right = -1e9;
        double[][] ink = new double[lay.boxes.length][];
        for (int i = 0; i < lay.boxes.length; i++) {
            StageLayout.Box b = lay.boxes[i];
            p.rotDeg = b.rotDeg;
            p.z = b.zRest;
            double[] c = ink[i] = corners(b, p, unit);
            boolean real = true, inside = true;
            for (int k = 0; k < 8; k++) {
                real &= !Double.isNaN(c[k]) && !Double.isInfinite(c[k]);
                inside &= c[k] >= -0.5 && c[k] <= (k % 2 == 0 ? w : h) + 0.5;
            }
            check(real && b.size > 1f, "real numbers", at);
            check(inside, "every letter inside the screen", at + ": " + b.text);
            for (int k = 1; k < 8; k += 2) {
                left = Math.min(left, c[k - 1]);
                right = Math.max(right, c[k - 1]);
                top = Math.min(top, c[k]);
                bottom = Math.max(bottom, c[k]);
            }
            if (b.hero && lay.echoCount > 0) top = Math.min(top, c[1] - lay.echoCount * lay.echoStep * b.size);
        }
        if (Scene.SOLO.equals(mode)) return;
        for (int i = 0; i < ink.length; i++) {
            for (int j = i + 1; j < ink.length; j++) {
                if (lay.boxes[i].wordIndex == lay.boxes[j].wordIndex) continue;
                check(!meet(ink[i], ink[j], 0.02 * unit / 10), "words do not touch", at + ": " + lay.boxes[i].text + " / " + lay.boxes[j].text);
            }
        }
        if (Scene.MESSAGE.equals(mode)) return;                   // its own rules are in CoreTest
        rows(at, lay, unit, look, !Scene.SCATTER.equals(mode) && !Scene.GLITCH.equals(mode));

        boolean block = StageLayout.blockStyle(mode) && !Scene.SING.equals(mode);
        if (block && h > 1.2f * w && line.words.length >= 3 && look.typeScale >= 1f && !line.backing) {
// a few long words can only grow until they touch both sides
            check((bottom - top) / h >= 0.35 || (right - left) / w >= 0.80, "a block fills an upright page",
                    at + ": " + Math.round(100 * (bottom - top) / h) + "% high, " + Math.round(100 * (right - left) / w) + "% wide");
        }
        if (!look.links) check(lay.links.length == 0, "no curves when they are switched off", at);
    }

    /** Neighbours in one row share a baseline and stand a word space apart. */
    static void rows(String at, StageLayout lay, float unit, Look look, boolean set) {
        if (!set) return;                                         // a collage has no rows; "words do not touch" covers it
        List<Word> ws = words(lay.boxes, unit);
        for (int i = 1; i < ws.size(); i++) {
            Word a = ws.get(i - 1), b = ws.get(i);
            if (Math.abs(a.first.rotDeg - b.first.rotDeg) > 0.01f || Scene.WAVE.equals(lay.style)) continue;
            double dx = b.x0 - a.x1, dy = b.y0 - a.y1;
            double along = dx * a.cos + dy * a.sin, across = -dx * a.sin + dy * a.cos;
            float small = Math.min(a.first.size, b.first.size);
            boolean sameRow = along > -0.5 * small && Math.abs(across) < 0.5 * small;
            if (!sameRow) continue;
            check(Math.abs(across) <= 1.0, "one baseline per row", at + ": '" + a.first.text + ".. " + b.first.text + "..' off by " + across);
            float space = Math.min(space(a.first.fontRole) * a.first.size, space(b.first.fontRole) * b.first.size);
            check(along >= 0.7 * space * look.spacing, "a word space between neighbours", at + ": " + along + " of " + space);
            // small words stay readable beside the big one
            float ratio = small / Math.max(a.first.size, b.first.size);
            check(ratio >= 0.44f, "no word is tiny beside its neighbour", at + ": " + ratio);
        }
    }

    // ------------------------------------------------------------------ while it is sung

    /** A letter's place that a viewer would notice: its centre, and its far corner so that growth counts. */
    static void spot(StageLayout.Box b, StageLayout.Pose p, float unit, double[] out) {
        double[] c = corners(b, p, unit);
        out[0] = b.cx + p.dx;
        out[1] = b.cy + p.dy;
        out[2] = c[2];
        out[3] = c[3];
    }

    /**
     * Share of 60 fps frames of a song in which nothing on the stage moves, while a line is active.
     * "Nothing moves" means that no visible letter has travelled 0.25 px or more in the last
     * `window` seconds, at 1080 x 2220.
     */
    static float still(String mode, LyricLine[] lines, float amount, float window) {
        int frames = 0, dead = 0;
        StageLayout.Pose p = new StageLayout.Pose();
        double[] now = new double[4], before = new double[4];
        for (LyricLine line : lines) {
            StageLayout lay = StageLayout.build(mode, line, 1080f, 2220f, 4242 ^ LyricParser.hash(line.text), PAL, M, vibe, new Look());
            for (float t = line.start + window; t < line.end; t += 1f / 60f) {
                boolean moved = false;
                for (StageLayout.Box b : lay.boxes) {
                    lay.pose(b, t, p);
                    if (p.alpha < 0.05f) continue;
                    lay.perform(b, t, p, amount);
                    spot(b, p, 1080f, now);
                    lay.pose(b, t - window, p);
                    lay.perform(b, t - window, p, amount);
                    spot(b, p, 1080f, before);
                    if (Math.max(Math.hypot(now[0] - before[0], now[1] - before[1]), Math.hypot(now[2] - before[2], now[3] - before[3])) >= 0.25) {
                        moved = true;
                        break;
                    }
                }
                frames++;
                if (!moved) dead++;
            }
        }
        return frames == 0 ? 0f : dead / (float) frames;
    }

    /** Swelling words use the room they have: they neither run into each other nor leave the screen. */
    static void singing(String mode, String song, LyricLine line, int w, int h, Look look) {
        String at = mode + ", " + song + ", " + w + "x" + h + ", '" + line.text + "'";
        StageLayout lay = StageLayout.build(mode, line, w, h, 4242 ^ LyricParser.hash(line.text), PAL, M, vibe, look);
        StageLayout.Pose p = new StageLayout.Pose();
        float unit = Math.min(w, h);
        double[][] ink = new double[lay.boxes.length][];
        for (float t = line.start + 0.05f; t < line.end + 0.3f; t += 0.11f) {
            for (int i = 0; i < ink.length; i++) {
                StageLayout.Box b = lay.boxes[i];
                ink[i] = null;
                if (t < b.start + 0.8f) continue;                 // still arriving
                lay.pose(b, t, p);
                lay.perform(b, t, p, look.sing);
                check(p.glow >= 0f && p.glow <= 1f && p.sx < 1.25f, "the performance stays in range", at);
                ink[i] = corners(b, p, unit);
                boolean inside = true;
                for (int k = 0; k < 8; k++) inside &= ink[i][k] >= 0 && ink[i][k] <= (k % 2 == 0 ? w : h);
                check(inside, "a singing word stays on the screen", at + ": " + b.text);
            }
            for (int i = 0; i < ink.length; i++) {
                for (int j = i + 1; j < ink.length; j++) {
                    if (ink[i] == null || ink[j] == null || lay.boxes[i].wordIndex == lay.boxes[j].wordIndex) continue;
                    check(!meet(ink[i], ink[j], 0.003 * unit), "singing words do not collide", at + ": " + lay.boxes[i].text + " / " + lay.boxes[j].text);
                }
            }
        }
    }

    /** Lift, swell and glow of a held word, and that the look's amount scales them. */
    static void heldNote() {
        com.dhruv.lyricmotion.core.LyricWord word = new com.dhruv.lyricmotion.core.LyricWord("hold", 1f, 4f);
        LyricLine line = new LyricLine("hold", 1f, 6f, new com.dhruv.lyricmotion.core.LyricWord[]{word}, "en", 1, null);
        StageLayout lay = StageLayout.build(Scene.CINEMA, line, 1080f, 2220f, 7, PAL, M, vibe, new Look().num("typeScale", 0.6f));
        StageLayout.Box a = lay.boxes[0], z = lay.boxes[3];
        StageLayout.Pose p = new StageLayout.Pose(), q = new StageLayout.Pose(), r = new StageLayout.Pose();
        lay.pose(a, 1.9f, p);
        lay.perform(a, 1.9f, p, 1f);
        lay.pose(z, 1.9f, q);
        lay.perform(z, 1.9f, q, 1f);
        check(p.sx > q.sx + 0.004f, "a held word swells from its first letter to its last", p.sx + " / " + q.sx);
        lay.pose(z, 3.9f, q);
        lay.perform(z, 3.9f, q, 1f);
        check(q.sx > 1.08f && q.sx <= 1.125f, "a three second note swells about 12 %", "" + q.sx);
        check(q.dy < -0.03f * z.size, "a sung letter stands above its baseline", "" + q.dy);
        // it grows from the baseline: the foot of the letter moves only by the lift
        float foot = q.dy + z.base * q.sy - z.base;
        check(Math.abs(foot + 0.05f * z.size) < 0.02f * z.size, "the swell starts at the baseline", foot + " of " + z.size);
        check(q.glow > 0.7f, "a long note glows", "" + q.glow);
        lay.pose(z, 3.9f, r);
        lay.perform(z, 3.9f, r, 0.5f);
        check(r.sx < q.sx - 0.03f && r.glow < q.glow, "Look.sing scales the performance", r.sx + " / " + q.sx);
        lay.pose(z, 3.9f, r);
        lay.perform(z, 3.9f, r, 0f);
        check(r.sx == 1f && r.dy == 0f && r.glow == 0f, "sing = 0 is a still page", "" + r.dy);
        lay.pose(z, 4.3f, q);
        lay.perform(z, 4.3f, q, 1f);
        check(q.sx < 1.001f && q.glow < 0.001f && Math.abs(q.dy) < 2f, "it is back within a quarter of a second", q.sx + ", " + q.dy);
    }

    // ------------------------------------------------------------------ the pages that hold a whole song

    static void sing(String song, LyricLine[] lines, int w, int h, String lookName, Look look) {
        String at = "sing page, " + song + ", " + w + "x" + h + ", " + lookName;
        SingRun run = SingRun.build(lines, w, h, 4242, PAL, M, vibe, look);
        StageLayout.Pose p = new StageLayout.Pose();
        float lastScroll = -1e9f, lastIndex = -2f;
        for (int i = 0; i < lines.length; i++) {
            SingRun.Placed line = run.lines[i];
            if (i > 0) check(line.top > run.lines[i - 1].bottom, "lines of the page do not overlap", at + ", line " + i);
            check(line.bottom - line.top < 0.75f * h, "a line fits the page", at + ", line " + i);
            List<Word> ws = words(line.boxes, Math.min(w, h));
            for (int k = 1; k < ws.size(); k++) {
                Word a = ws.get(k - 1), b = ws.get(k);
                if (b.x0 < a.x1) continue;
                check(Math.abs(a.y1 - b.y0) < 1.0, "one baseline per row", at + ", line " + i);
                check(b.x0 - a.x1 >= 0.7 * space(a.first.fontRole) * a.first.size * look.spacing, "a word space between neighbours", at + ", line " + i);
            }
            // while its last word is sung the line stands still at the focus, all of it readable
            float t = lines[i].words[lines[i].words.length - 1].end - 0.06f;
            float index = run.index(t), scroll = run.scroll(t);
            check(run.first(index) <= i && run.last(index) >= i, "the current line is drawn", at + ", line " + i);
            if (t - lines[i].start > 1.2f) check(Math.abs(index - i) < 0.02f, "the page has turned to the line being sung", at + ", line " + i + ": " + index);
            for (StageLayout.Box b : line.boxes) {
                run.pose(i, b, t, index, scroll, p, look.sing);
                double[] c = corners(b, p, Math.min(w, h));
                boolean inside = true;
                for (int k = 0; k < 8; k++) inside &= c[k] >= 0 && c[k] <= (k % 2 == 0 ? w : h);
                check(inside, "the sung line is on the screen", at + ", line " + i + ": " + b.text);
                check(SingRun.progress(b, b.wordStart) < 0.001f && SingRun.progress(b, b.wordEnd) > 0.999f, "a word is dark before and lit after", at);
                check(SingRun.progress(b, (b.wordStart + b.wordEnd) * 0.5f) >= SingRun.progress(b, b.wordStart + 0.3f * (b.wordEnd - b.wordStart)), "the light only moves on", at);
            }
        }
        for (float t = lines[0].start - 2f; t < lines[lines.length - 1].end; t += 1f / 30f) {
            float s = run.scroll(t), i = run.index(t);
            check(s >= lastScroll - 0.01f && i >= lastIndex - 0.0005f, "the page only turns forward", at + " at " + t);
            if (lastScroll > -1e8f) check(s - lastScroll < 0.12f * h, "the page never jumps", at + " at " + t + ": " + (s - lastScroll));
            lastScroll = s;
            lastIndex = i;
        }
    }

    static void runs(String song, LyricLine[] lines, int w, int h, String lookName, Look look) {
        String at = song + ", " + w + "x" + h + ", " + lookName;
        GraphRun vine = GraphRun.build(lines, w, h, 777, PAL, M, vibe, look);
        StageLayout.Pose p = new StageLayout.Pose();
        for (int i = 0; i < lines.length; i++) {
            float x = vine.camX(i), y = vine.camY(i);
            double[][] ink = new double[vine.lines[i].boxes.length][];
            for (int k = 0; k < ink.length; k++) {
                StageLayout.Box b = vine.lines[i].boxes[k];
                GraphRun.pose(b, b.start + 4f, p, vibe.energy);
                double[] c = ink[k] = corners(b, p, Math.min(w, h));
                boolean inside = true;
                for (int q = 0; q < 8; q++) inside &= c[q] - (q % 2 == 0 ? x : y) >= -0.5 && c[q] - (q % 2 == 0 ? x : y) <= (q % 2 == 0 ? w : h) + 0.5;
                check(inside, "the vine's current line is on the screen", "graph, " + at + ", line " + i + ": " + b.text);
            }
            for (int k = 0; k < ink.length; k++) {
                for (int j = k + 1; j < ink.length; j++) {
                    if (vine.lines[i].boxes[k].wordIndex == vine.lines[i].boxes[j].wordIndex) continue;
                    check(!meet(ink[k], ink[j], 0.002 * Math.min(w, h)), "words do not touch", "graph, " + at + ", line " + i);
                }
            }
        }
        InfiniteRun canvas = InfiniteRun.build(lines, w, h, 777, PAL, M, vibe, look);
        double[][] area = new double[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            double[] a = area[i] = new double[]{1e9, 1e9, -1e9, -1e9};
            for (StageLayout.Box b : canvas.lines[i].layout.boxes) {
                p.dx = p.dy = p.z = 0f;
                p.sx = p.sy = 1f;
                p.rotDeg = b.rotDeg;
                double[] c = corners(b, p, Math.min(w, h));
                for (int k = 0; k < 8; k += 2) {
                    a[0] = Math.min(a[0], c[k] + canvas.lines[i].ox);
                    a[1] = Math.min(a[1], c[k + 1] + canvas.lines[i].oy);
                    a[2] = Math.max(a[2], c[k] + canvas.lines[i].ox);
                    a[3] = Math.max(a[3], c[k + 1] + canvas.lines[i].oy);
                }
            }
            for (int j = 0; j < i; j++) {
                double[] b = area[j];
                check(a[0] > b[2] || a[2] < b[0] || a[1] > b[3] || a[3] < b[1], "lines on the canvas keep apart", "auto, " + at + ", lines " + j + " and " + i);
            }
        }
    }

    // ------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        if (args.length > 0) root = args[0];
        Map<String, Look> looks = looks();
        StringBuilder report = new StringBuilder();
        float worst = 0f;
        for (String song : SONGS) {
            LyricLine[] lines = song(song);
            WordActs.mark(lines);
            Vibe mood = Vibe.of(lines, Vibe.avgWps(lines), PAL, "", "", "");
            for (Map.Entry<String, Look> e : looks.entrySet()) {
                vibe = e.getValue().apply(mood);
                for (int[] s : SCREENS) {
                    for (String mode : MODES) for (LyricLine line : lines) rest(mode, song, line, s[0], s[1], e.getKey(), e.getValue());
                    sing(song, lines, s[0], s[1], e.getKey(), e.getValue());
                    runs(song, lines, s[0], s[1], e.getKey(), e.getValue());
                }
            }
            vibe = mood;
            for (String mode : MODES) {
                if (Scene.SOLO.equals(mode) || Scene.MESSAGE.equals(mode)) continue;
                for (int i = 0; i < lines.length; i += 2) {
                    singing(mode, song, lines[i], 1080, 2220, new Look().num("sing", 1.6f));
                    singing(mode, song, lines[i], 2220, 1080, new Look());
                }
            }
            for (String mode : new String[]{Scene.DRIFT, Scene.POSTER, Scene.CINEMA, Scene.SING}) {
                float live = still(mode, lines, 1f, 0.1f);
                worst = Math.max(worst, live);
                report.append(String.format("  %-7s %-7s still: %4.1f%%   (without the performance %4.1f%%; frame to frame %4.1f%% / %4.1f%%)%n", song, mode,
                        100 * live, 100 * still(mode, lines, 0f, 0.1f), 100 * still(mode, lines, 1f, 1 / 60f), 100 * still(mode, lines, 0f, 1 / 60f)));
                check(live < 0.05f, "a line that is sung never freezes", song + ", " + mode + ": " + Math.round(1000 * live) / 10f + "%");
            }
            heldNote();
        }
        System.out.print("frames in which no letter has moved 0.25 px within 100 ms, 1080x2220:\n" + report);
        System.out.println(fails == 0 ? "ALL LAYOUT CHECKS PASSED (" + checks + ")" : fails + " OF " + checks + " LAYOUT CHECKS FAILED: " + failed);
        if (fails > 0) System.exit(1);
    }
}
