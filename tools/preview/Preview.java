import com.dhruv.lyricmotion.core.Curve;
import com.dhruv.lyricmotion.core.GraphRun;
import com.dhruv.lyricmotion.core.InfiniteRun;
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

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Desktop preview of the LyricMotion renderer (Java2D). Uses the same core layout, pose, link,
 * liquid-field, vibe and font code as the Android StageView, and the real bundled fonts.
 *
 *   Preview sheet <lrc> <time> <out.png> [art] [seed] [vibe]
 *   Preview one   <lrc> <style> <time> <w> <h> <out.png> [art] [seed] [vibe]
 *   Preview strip <lrc> <style> <t1,t2,t3> <w> <h> <out.png> [art] [seed] [vibe]
 *   Preview title <w> <h> <out.png> [art] [title] [artist] [vibe]
 *
 * style: auto | drift | angle | scatter | graph | solo | auto2 | auto1
 * vibe : auto (default) | sad | calm | warm | bold | hype
 */
public class Preview {

    static final String ASSETS = "app/src/main/assets/";
    static final Font FALLBACK = new Font("DejaVu Sans", Font.BOLD, 100);
    static final Map<String, Font> FONT_CACHE = new HashMap<>();
    static Vibe vibe = Vibe.of(Vibe.WARM);
    static Graphics2D probe;

    static Font baseFont(String path) {
        if (path == null) return FALLBACK;
        Font f = FONT_CACHE.get(path);
        if (f == null) {
            try {
                f = Font.createFont(Font.TRUETYPE_FONT, new File(ASSETS + path));
            } catch (Exception e) {
                System.out.println("font missing: " + path + " (" + e.getMessage() + ")");
                f = FALLBACK;
            }
            FONT_CACHE.put(path, f);
        }
        return f;
    }

    static Font fontFor(int role) {
        if (role == 2) return baseFont("fonts/Inter.ttf");
        if (role == 3) return baseFont("fonts/InstrumentSerif-Regular.ttf");
        if (role == 4) return baseFont("fonts/InstrumentSerif-Italic.ttf");
        return role == 0 ? baseFont(vibe.displayFont) : baseFont(vibe.textFont);
    }

    static final TextMeasurer M = new TextMeasurer() {
        @Override
        public float width(String text, float sizePx) {
            return width(text, sizePx, 0);
        }

        @Override
        public float width(String text, float sizePx, int role) {
            if (probe == null) {
                probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
                probe.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            }
            probe.setFont(fontFor(role).deriveFont(sizePx));
            return (float) probe.getFontMetrics().getStringBounds(text, probe).getWidth();
        }
    };

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: Preview sheet|one|strip|title ...");
            return;
        }
        String mode = args[0];
        if ("sheet".equals(mode)) {
            List<LyricLine> lines = parse(args[1]);
            float t = Float.parseFloat(args[2]);
            BufferedImage art = args.length > 4 ? loadArt(args[4]) : null;
            int seed = args.length > 5 ? Integer.parseInt(args[5]) : 4242;
            vibe = pickVibe(lines, art, seed, args.length > 6 ? args[6] : "auto");
            ImageIO.write(sheet(lines, t, art, seed), "png", new File(args[3]));
        } else if ("one".equals(mode)) {
            List<LyricLine> lines = parse(args[1]);
            String style = args[2];
            float t = Float.parseFloat(args[3]);
            int w = Integer.parseInt(args[4]), h = Integer.parseInt(args[5]);
            BufferedImage art = args.length > 7 ? loadArt(args[7]) : null;
            int seed = args.length > 8 ? Integer.parseInt(args[8]) : 4242;
            vibe = pickVibe(lines, art, seed, args.length > 9 ? args[9] : "auto");
            ImageIO.write(frame(lines, style, t, w, h, art, seed), "png", new File(args[6]));
        } else if ("strip".equals(mode)) {
            List<LyricLine> lines = parse(args[1]);
            String style = args[2];
            String[] ts = args[3].split(",");
            int w = Integer.parseInt(args[4]), h = Integer.parseInt(args[5]);
            BufferedImage art = args.length > 7 ? loadArt(args[7]) : null;
            int seed = args.length > 8 ? Integer.parseInt(args[8]) : 4242;
            vibe = pickVibe(lines, art, seed, args.length > 9 ? args[9] : "auto");
            BufferedImage out = new BufferedImage(w * ts.length, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            for (int i = 0; i < ts.length; i++) {
                g.drawImage(frame(lines, style, Float.parseFloat(ts[i]), w, h, art, seed), i * w, 0, null);
            }
            g.dispose();
            ImageIO.write(out, "png", new File(args[6]));
        } else if ("title".equals(mode)) {
            int w = Integer.parseInt(args[1]), h = Integer.parseInt(args[2]);
            BufferedImage art = args.length > 4 ? loadArt(args[4]) : null;
            String title = args.length > 5 ? args[5] : "Midnight on the Metro";
            String artist = args.length > 6 ? args[6] : "The Sample Band";
            vibe = pickVibe(new ArrayList<LyricLine>(), art, 4242, args.length > 7 ? args[7] : "auto");
            ImageIO.write(titleCard(w, h, art, title, artist), "png", new File(args[3]));
        }
        System.out.println("vibe=" + vibe.name);
    }

    static Vibe pickVibe(List<LyricLine> lines, BufferedImage art, int seed, String name) {
        if (name != null && !"auto".equals(name)) {
            int k = Vibe.WARM;
            if ("sad".equals(name)) k = Vibe.SAD;
            else if ("calm".equals(name)) k = Vibe.CALM;
            else if ("bold".equals(name)) k = Vibe.BOLD;
            else if ("hype".equals(name)) k = Vibe.HYPE;
            return Vibe.of(k);
        }
        Palette pal = art != null ? paletteFromArt(art, seed) : null;
        LyricLine[] arr = lines.toArray(new LyricLine[0]);
        return Vibe.of(arr, Vibe.avgWps(arr), pal, "", "", "");
    }

    static List<LyricLine> parse(String path) throws Exception {
        String raw = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
        List<LyricLine> out = new ArrayList<>();
        for (LyricLine l : LyricParser.buildLines(LyricParser.parseLrc(raw), 200f)) out.add(l);
        return out;
    }

    static BufferedImage loadArt(String path) throws Exception {
        BufferedImage src = ImageIO.read(new File(path));
        if (src == null) return null;
        int s = Math.min(src.getWidth(), src.getHeight());
        return src.getSubimage((src.getWidth() - s) / 2, (src.getHeight() - s) / 2, s, s);
    }

    static BufferedImage sheet(List<LyricLine> lines, float t, BufferedImage art, int seed) {
        String[] styles = {"auto", "drift", "angle", "scatter", "poster", "depth", "impact", "slice", "glitch", "echo",
                "cinema", "whip", "message", "graph", "solo", "auto2", "auto1"};
        int cw = 640, ch = 360, cols = 4, rows = 5;
        BufferedImage out = new BufferedImage(cw * cols, ch * rows, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        for (int i = 0; i < styles.length; i++) {
            BufferedImage cell = frame(lines, styles[i], t, cw, ch, art, seed);
            int x = (i % cols) * cw, y = (i / cols) * ch;
            g.drawImage(cell, x, y, null);
            g.setColor(new Color(255, 255, 255, 110));
            g.setFont(new Font("DejaVu Sans", Font.PLAIN, 18));
            g.drawString(styles[i], x + 14, y + 26);
        }
        g.dispose();
        return out;
    }

    // ------------------------------------------------------------------ one frame

    static BufferedImage frame(List<LyricLine> lines, String styleArg, float t, int w, int h, BufferedImage art, int seed) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        Palette pal = art != null ? paletteFromArt(art, seed) : Palette.fallback(seed);
        boolean v1 = "auto1".equals(styleArg);
        boolean v2 = "auto2".equals(styleArg);
        Vibe saved = vibe;
        Vibe use = (v1 || v2) ? Vibe.V2 : vibe;
        LyricLine[] arr = lines.toArray(new LyricLine[0]);
        int li = LyricParser.lineAt(arr, t);
        boolean messageLook = li >= 0 && !v1 && Scene.MESSAGE.equals(styleArg);
        if (messageLook) {
            g.setColor(StageLayout.isDarkMessage(use) ? Color.BLACK : Color.WHITE);
            g.fillRect(0, 0, w, h);
        } else if (v1) drawV1Backdrop(g, w, h, art, pal, t);
        else {
            drawLiquid(g, w, h, pal, t * use.flowSpeed, 0.3f, use.flowDepth);
            drawScrims(g, w, h);
            drawArtCard(g, w, h, art, pal, seed, t, use.cardTilt);
        }
        if (li < 0) {
            g.dispose();
            return img;
        }
        if (!v1 && !messageLook) drawCaption(g, w, h, seed, t, arr[li]);
        vibe = use;

        if (v1) {
            LegacyV1.Layout lay = v1Layout(arr, li, w, h, seed, pal);
            if (li > 0 && t - arr[li].start < 0.26f) {
                drawV1Layout(g, v1Layout(arr, li - 1, w, h, seed, pal), arr[li - 1].end, 1f, (t - arr[li].start) / 0.26f, w, h);
            }
            drawV1Layout(g, lay, t, 1f, 0f, w, h);
            if (LegacyV1.SOLO.equals(lay.style)) drawV1SoloMini(g, arr[li], lay, t, w);
        } else if ("auto".equals(styleArg)) {
            InfiniteRun run = InfiniteRun.build(arr, w, h, seed, pal, M, use);
            float camX = run.camX(li), camY = run.camY(li);
            float[] ageAlpha = {1f, 0.46f, 0.24f, 0.11f};
            for (int k = Math.max(0, li - 3); k <= li; k++) {
                Graphics2D c = (Graphics2D) g.create();
                c.translate(run.lines[k].ox - camX, run.lines[k].oy - camY);
                drawLayout(c, run.lines[k].layout, t, ageAlpha[li - k], 0f, w, h);
                c.dispose();
            }
        } else {
            String style = v2 ? Scene.choose(arr[li], seed, null).template : styleArg;
            if (Scene.GRAPH.equals(style)) {
                GraphRun run = GraphRun.build(arr, w, h, seed, pal, M, use);
                drawGraph(g, run, arr, li, t, w, h);
            } else {
                if (li > 0 && t - arr[li].start < 0.26f) {
                    String pstyle = v2 ? Scene.choose(arr[li - 1], seed, null).template : styleArg;
                    if (!Scene.GRAPH.equals(pstyle)) {
                        StageLayout play = StageLayout.build(pstyle, arr[li - 1], w, h, seed ^ LyricParser.hash(arr[li - 1].text), pal, M, use);
                        drawLayout(g, play, arr[li - 1].end, 1f, (t - arr[li].start) / 0.26f, w, h);
                    }
                }
                StageLayout lay = StageLayout.build(style, arr[li], w, h, seed ^ LyricParser.hash(arr[li].text), pal, M, use);
                drawLayout(g, lay, t, 1f, 0f, w, h);
                if (Scene.SOLO.equals(style)) drawSoloMini(g, arr[li], lay, t, w);
            }
        }
        vibe = saved;
        g.dispose();
        return img;
    }

    static LegacyV1.Layout v1Layout(LyricLine[] arr, int i, int w, int h, int seed, Palette pal) {
        String st = LegacyV1.chooseStyle(arr[i], seed);
        float tilt = LegacyV1.tiltFor(arr[i], seed);
        return LegacyV1.build(st, arr[i], w, h, seed ^ LyricParser.hash(arr[i].text), pal, M, tilt);
    }

    // ------------------------------------------------------------------ surface

    static void drawLiquid(Graphics2D g, int w, int h, Palette pal, float t, float energy, float depth) {
        int gw = 64, gh = Math.max(8, Math.round(64f * h / w));
        int[] px = new int[gw * gh];
        Liquid.fill(px, gw, gh, pal, t, energy, depth);
        BufferedImage small = new BufferedImage(gw, gh, BufferedImage.TYPE_INT_ARGB);
        small.setRGB(0, 0, gw, gh, px, 0, gw);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(small, 0, 0, w, h, null);
    }

    static void drawScrims(Graphics2D g, int w, int h) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h * 0.26f, new float[]{0f, 1f},
                new Color[]{new Color(0, 0, 0, 170), new Color(0, 0, 0, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
        g.fillRect(0, 0, w, Math.round(h * 0.26f));
        g.setPaint(new LinearGradientPaint(0, h * 0.74f, 0, h, new float[]{0f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 165)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
        g.fillRect(0, Math.round(h * 0.74f), w, h - Math.round(h * 0.74f));
    }

    static void drawArtCard(Graphics2D g, int w, int h, BufferedImage art, Palette pal, int seed, float t, float tilt) {
        if (art == null) return;
        float U = Math.min(w, h);
        float size = 0.24f * U;
        int slot = ((seed % 4) + 4) % 4;
        float margin = 0.045f * U;
        float cx = (slot == 0 || slot == 2) ? w - margin - size * 0.5f : margin + size * 0.5f;
        float cy = (slot == 0 || slot == 1) ? margin + size * 0.5f : h - margin - size * 0.5f;
        cx += (float) Math.sin(t * 0.21f + seed) * 0.006f * U;
        cy += (float) Math.cos(t * 0.17f + seed) * 0.008f * U;
        float rot = (((seed % 9) - 4) * 1.1f + (float) Math.sin(t * 0.13f) * 1.4f) * tilt;
        float radius = size * 0.12f;

        // the cover
        Graphics2D c = (Graphics2D) g.create();
        c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        c.translate(cx, cy);
        c.rotate(Math.toRadians(rot));
        c.setColor(new Color(0, 0, 0, 120));
        c.fill(new RoundRectangle2D.Float(-size / 2f + U * 0.006f, -size / 2f + U * 0.010f, size, size, radius * 2, radius * 2));
        RoundRectangle2D rr = new RoundRectangle2D.Float(-size / 2f, -size / 2f, size, size, radius * 2, radius * 2);
        c.setClip(rr);
        c.drawImage(art, Math.round(-size / 2f), Math.round(-size / 2f), Math.round(size), Math.round(size), null);
        c.setColor(new Color(0, 0, 0, 34));
        c.fill(rr);
        c.setClip(null);
        c.setColor(new Color(255, 255, 255, 46));
        c.setStroke(new BasicStroke(Math.max(1f, U * 0.0011f)));
        c.draw(rr);
        c.dispose();

        // the record over the lower corner
        float dir = ((seed % 2) == 0) ? 1f : -1f;
        float r = size * 0.36f;
        float px = cx + dir * size * 0.40f;
        float py = cy + size * 0.30f;
        float angle = (t * 36f + seed) % 360f;
        Graphics2D v = (Graphics2D) g.create();
        v.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        v.translate(px, py);
        v.setColor(new Color(0, 0, 0, 112));
        v.fill(new Ellipse2D.Float(-r + U * 0.006f, -r + U * 0.010f, r * 2, r * 2));
        v.setColor(new Color(0xFF101014));
        v.fill(new Ellipse2D.Float(-r, -r, r * 2, r * 2));
        for (int i = 0; i < 5; i++) {
            float gr = r * (0.70f + 0.06f * i);
            v.setStroke(new BasicStroke(Math.max(1f, r * 0.016f)));
            v.setColor(new Color(255, 255, 255, i % 2 == 0 ? 26 : 13));
            v.draw(new Ellipse2D.Float(-gr, -gr, gr * 2, gr * 2));
        }
        Graphics2D lab = (Graphics2D) v.create();
        lab.rotate(Math.toRadians(angle));
        float lr = r * 0.40f;
        int acc = Palette.vivid(pal.accents[0], 0.62f, 0.85f);
        lab.setColor(new Color((acc >> 16) & 255, (acc >> 8) & 255, acc & 255));
        lab.fill(new Ellipse2D.Float(-lr, -lr, lr * 2, lr * 2));
        lab.setColor(new Color(255, 255, 255, 51));
        lab.fill(new Ellipse2D.Float(-lr * 0.54f, -lr * 0.54f, lr * 0.44f, lr * 0.44f));
        lab.setColor(new Color(0xFF101014));
        lab.fill(new Ellipse2D.Float(lr * 0.35f, lr * 0.20f, lr * 0.20f, lr * 0.20f));
        lab.dispose();
        v.setColor(new Color(0xFF060608));
        v.fill(new Ellipse2D.Float(-r * 0.05f, -r * 0.05f, r * 0.10f, r * 0.10f));
        v.setColor(new Color(255, 255, 255, 56));
        v.setStroke(new BasicStroke(Math.max(1f, U * 0.0011f)));
        v.draw(new Ellipse2D.Float(-r + 1, -r + 1, r * 2 - 2, r * 2 - 2));
        v.dispose();
    }

    /** The plain current line, one at a time, very small, under (or above) the artwork. */
    static void drawCaption(Graphics2D g, int w, int h, int seed, float t, LyricLine line) {
        if (line == null) return;
        float U = Math.min(w, h);
        float size = 0.24f * U;
        int slot = ((seed % 4) + 4) % 4;
        float margin = 0.045f * U;
        float cx = (slot == 0 || slot == 2) ? w - margin - size * 0.5f : margin + size * 0.5f;
        float cy = (slot == 0 || slot == 1) ? margin + size * 0.5f : h - margin - size * 0.5f;
        float half = size * 0.5f;
        float y = (slot == 0 || slot == 1) ? cy + half + 0.052f * U : cy - half - 0.030f * U;
        float ts = 0.019f * U;
        Graphics2D c = (Graphics2D) g.create();
        c.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        c.setFont(baseFont(vibe.textFont).deriveFont(ts));
        FontMetrics fm = c.getFontMetrics();
        String s = line.text;
        float maxW = Math.min(0.46f * w, 5.2f * size);
        while (s.length() > 4 && fm.getStringBounds(s, c).getWidth() > maxW) s = s.substring(0, s.length() - 1);
        if (!s.equals(line.text)) s = s.trim() + "…";
        float tw = (float) fm.getStringBounds(s, c).getWidth();
        c.setColor(new Color(0, 0, 0, 150));
        c.drawString(s, cx - tw / 2f, y + ts * 0.12f);
        c.setColor(new Color(255, 255, 255, 150));
        c.drawString(s, cx - tw / 2f, y);
        c.dispose();
    }

    /** The v1 backdrop: full-bleed blurred art, blooms, vignette. */
    static void drawV1Backdrop(Graphics2D g, int w, int h, BufferedImage art, Palette pal, float t) {
        g.setColor(new Color(pal.base));
        g.fillRect(0, 0, w, h);
        if (art != null) {
            BufferedImage blur = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB);
            Graphics2D bg = blur.createGraphics();
            bg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            bg.drawImage(art, 0, 0, 48, 48, null);
            bg.dispose();
            float zoom = 1.12f + 0.035f * (float) Math.sin(t * 0.07f);
            drawCover(g, blur, zoom, w, h, 1f);
            drawCover(g, art, zoom, w, h, 0.30f);
        }
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[]{0f, 0.28f, 0.60f, 1f},
                new Color[]{new Color(0, 0, 0, 0xC0), new Color(0, 0, 0, 0x70), new Color(0, 0, 0, 0x56), new Color(0, 0, 0, 0xD8)},
                MultipleGradientPaint.CycleMethod.NO_CYCLE));
        g.fillRect(0, 0, w, h);
        float R = 0.56f * Math.min(w, h);
        for (int i = 0; i < 3; i++) {
            int acc = pal.accents[i];
            float ph = i * 2.1f;
            float bx = w * (0.5f + 0.36f * (float) Math.sin(t * 0.13f + ph));
            float by = h * (0.5f + 0.32f * (float) Math.cos(t * 0.11f + ph * 1.7f));
            RadialGradientPaint rp = new RadialGradientPaint(new Point2D.Float(0, 0), R, new float[]{0f, 0.45f, 1f},
                    new Color[]{new Color((acc >> 16) & 255, (acc >> 8) & 255, acc & 255, 107), new Color((acc >> 16) & 255, (acc >> 8) & 255, acc & 255, 38), new Color((acc >> 16) & 255, (acc >> 8) & 255, acc & 255, 0)},
                    MultipleGradientPaint.CycleMethod.NO_CYCLE);
            Graphics2D c2 = (Graphics2D) g.create();
            c2.translate(bx, by);
            c2.setPaint(rp);
            c2.fill(new Ellipse2D.Float(-R, -R, 2 * R, 2 * R));
            c2.dispose();
        }
        RadialGradientPaint vig = new RadialGradientPaint(new Point2D.Float(w / 2f, h / 2f), 0.72f * Math.max(w, h),
                new float[]{0f, 0.55f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 0), new Color(0, 0, 0, 0x8C)},
                MultipleGradientPaint.CycleMethod.NO_CYCLE);
        g.setPaint(vig);
        g.fillRect(0, 0, w, h);
    }

    static void drawCover(Graphics2D g, BufferedImage bmp, float zoom, int w, int h, float alpha) {
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        float sc = Math.max(w / bw, h / bh) * zoom;
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        c.translate(w / 2f, h / 2f);
        c.scale(sc, sc);
        c.drawImage(bmp, Math.round(-bw / 2f), Math.round(-bh / 2f), null);
        c.dispose();
    }

    // ------------------------------------------------------------------ type (v3)

    static void drawLayout(Graphics2D g, StageLayout lay, float t, float alphaMul, float exit, int w, int h) {
        Graphics2D c = (Graphics2D) g.create();
        if (exit > 0f) {
            c.translate(0f, -exit * 0.08f * h);
            c.translate(w / 2f, h / 2f);
            c.scale(1 + 0.04f * exit, 1 + 0.04f * exit);
            c.translate(-w / 2f, -h / 2f);
            alphaMul *= Math.max(0f, 1f - exit);
        }
        if (lay.watermark != null) {
            StageLayout.Watermark wm = lay.watermark;
            Graphics2D wg = (Graphics2D) c.create();
            wg.setFont(fontFor(0).deriveFont(wm.size));
            wg.setColor(new Color(1f, 1f, 1f, wm.alpha * alphaMul));
            FontMetrics wfm = wg.getFontMetrics();
            float drift = (float) Math.sin(t * 0.09f + wm.phase) * 0.035f * w;
            wg.drawString(wm.text, w * 0.5f - wfm.stringWidth(wm.text) / 2f - drift, h * 0.5f + wm.size * 0.30f);
            wg.dispose();
        }
        drawLinks(c, lay.links, t, alphaMul);
        if (lay.bubbles != null) drawBubbles(c, lay, t, alphaMul);
        StageLayout.Pose pose = new StageLayout.Pose();
        StageLayout.Pose ghost = new StageLayout.Pose();
        boolean trail = StageLayout.hasTrail(lay.style) && vibe.trails;
        boolean depth = Scene.DEPTH.equals(lay.style);
        for (StageLayout.Box b : lay.boxes) {
            lay.pose(b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            if (depth && (pose.rotX != 0f || pose.rotY != 0f || pose.z != 0f)) {
                // approximate the 3D swing in 2D: squash by the X/Y rotation and scale by depth
                float k = 1f + pose.z / (0.95f * Math.min(w, h));
                float cx3 = Math.max(0.25f, (float) Math.cos(Math.toRadians(pose.rotX)));
                float cy3 = Math.max(0.4f, (float) Math.cos(Math.toRadians(pose.rotY)));
                Graphics2D d3 = (Graphics2D) c.create();
                d3.translate(b.cx + pose.dx, b.cy + pose.dy);
                d3.scale(k * cy3, k * cx3);
                d3.translate(-(b.cx + pose.dx), -(b.cy + pose.dy));
                drawBox(d3, b, pose, alphaMul);
                d3.dispose();
                continue;
            }
            // masked baseline reveal: only what has risen above the line is visible
            Graphics2D target = c;
            if (Scene.ECHO.equals(lay.style) && b.hero) {
                // the outline repeat stack: four hollow copies receding upward
                float hs = 1e9f;
                for (StageLayout.Box hb : lay.boxes) if (hb.hero) hs = Math.min(hs, hb.start);
                for (int k = 4; k >= 1; k--) {
                    float age = t - (hs + k * 0.035f);
                    if (age <= 0f) continue;
                    float s1 = StageLayout.ease(age, 12f, 1f);
                    StageLayout.Pose cp = new StageLayout.Pose();
                    cp.dx = pose.dx + k * 0.014f * b.size * s1;
                    cp.dy = pose.dy - k * 0.16f * b.size * s1;
                    cp.sx = pose.sx * (1f - 0.03f * k);
                    cp.sy = pose.sy * (1f - 0.03f * k);
                    cp.alpha = pose.alpha;
                    drawBoxOutline(target, b, cp, alphaMul * (0.45f - 0.09f * (k - 1)) * s1, Math.max(1.5f, b.size * 0.035f));
                }
            }
            if (b.masked) {
                Graphics2D m = (Graphics2D) c.create();
                if (b.rotDeg != 0f) m.rotate(Math.toRadians(b.rotDeg), b.cx, b.cy);
                m.clip(new java.awt.geom.Rectangle2D.Float(b.cx - b.tw * 0.5f - b.size * 0.3f, b.cy - b.size * 0.66f,
                        b.tw + b.size * 0.6f, b.size * 1.32f));
                if (b.rotDeg != 0f) m.rotate(Math.toRadians(-b.rotDeg), b.cx, b.cy);
                target = m;
            }
            if (trail) {
                float age = t - b.start;
                if (age > 0f && age < 0.45f && pose.alpha < 0.97f) {
                    for (int k = 1; k <= 2; k++) {
                        lay.pose(b, t - 0.028f * k, ghost);
                        if (ghost.alpha > 0.02f) drawBox(target, b, ghost, alphaMul * (k == 1 ? 0.24f : 0.12f));
                    }
                }
            }
            drawBox(target, b, pose, alphaMul);
            if (target != c) target.dispose();
        }
        c.dispose();
    }

    static void drawLinks(Graphics2D c, StageLayout.Link[] links, float t, float alphaMul) {
        float[] pt = new float[2];
        for (StageLayout.Link lk : links) {
            float frac = StageLayout.linkProgress(lk, t);
            if (frac <= 0.01f) continue;
            if (lk.dotted) {
                int count = (int) (frac * lk.curve.length / lk.dotGap);
                for (int k = 0; k <= count; k++) {
                    float f = (k * lk.dotGap) / lk.curve.length;
                    lk.curve.pointAt(f, pt);
                    float a = lk.alpha * alphaMul * (0.30f + 0.70f * (k + 1) / (float) (count + 1));
                    c.setColor(argb(lk.color, a));
                    float r = lk.dotRadius;
                    c.fill(new Ellipse2D.Float(pt[0] - r, pt[1] - r, r * 2, r * 2));
                }
            } else {
                int idx = lk.curve.indexAt(frac);
                Path2D.Float p = new Path2D.Float();
                p.moveTo(lk.curve.xs[0], lk.curve.ys[0]);
                for (int k = 1; k <= idx; k++) p.lineTo(lk.curve.xs[k], lk.curve.ys[k]);
                lk.curve.pointAt(frac, pt);
                p.lineTo(pt[0], pt[1]);
                c.setColor(argb(lk.color, lk.alpha * alphaMul));
                c.setStroke(new BasicStroke(Math.max(1f, lk.width), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                c.draw(p);
            }
        }
    }

    /** Chat bubbles of the Message style. */
    static void drawBubbles(Graphics2D c, StageLayout lay, float t, float alphaMul) {
        StageLayout.Pose pose = new StageLayout.Pose();
        for (StageLayout.Bubble b : lay.bubbles) {
            StageLayout.poseBubble(b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            Graphics2D g = (Graphics2D) c.create();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, pose.alpha * alphaMul)));
            g.translate(b.cx + pose.dx, b.cy + pose.dy);
            g.rotate(Math.toRadians(pose.rotDeg));
            g.scale(pose.sx, pose.sy);
            if (pose.skewDeg != 0f) g.shear(Math.tan(Math.toRadians(pose.skewDeg)), 0);
            float hw = b.w * 0.5f, hh = b.h * 0.5f;
            Color col = new Color((b.color >> 16) & 255, (b.color >> 8) & 255, b.color & 255);
            if (b.wipe) {
                g.setColor(col);
                g.fill(new java.awt.geom.Rectangle2D.Float(-hw, -hh, b.w, b.h));
                g.dispose();
                continue;
            }
            float rad = b.radius > 0f ? b.radius : Math.min(hh, hw * 0.5f) * 0.92f;
            g.setColor(col);
            g.fill(new RoundRectangle2D.Float(-hw, -hh, b.w, b.h, rad * 2, rad * 2));
            if (b.tail) {
                // the curved Apple tail at the bottom corner on the speaker's side
                Graphics2D tg = (Graphics2D) g.create();
                if (!b.tailRight) tg.scale(-1, 1);
                float tw = rad * 0.70f, th = rad * 0.74f;
                java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
                p.moveTo(hw - rad * 1.05f, hh - rad * 0.55f);
                p.curveTo(hw - rad * 0.55f, hh + th * 0.40f, hw + tw * 0.30f, hh + th * 0.80f, hw + tw, hh + th * 0.66f);
                p.curveTo(hw + tw * 0.55f, hh + th * 0.20f, hw + rad * 0.35f, hh - rad * 0.10f, hw + rad * 0.10f, hh - rad * 0.70f);
                p.closePath();
                tg.fill(p);
                tg.dispose();
            }
            g.dispose();
        }
    }

    static void drawBoxOutline(Graphics2D c, StageLayout.Box b, StageLayout.Pose p, float alphaMul, float strokePx) {
        float a = ((b.color >>> 24) / 255f) * p.alpha * alphaMul;
        if (a <= 0.004f) return;
        Graphics2D g = (Graphics2D) c.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, a)));
        g.setFont(fontFor(b.fontRole).deriveFont(b.size));
        g.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) g.rotate(Math.toRadians(p.rotDeg));
        if (p.sx != 1f || p.sy != 1f) g.scale(p.sx, p.sy);
        FontMetrics fm = g.getFontMetrics();
        float baseline = -(fm.getAscent() + fm.getDescent()) / 2f;
        TextLayout tl = new TextLayout(b.text, g.getFont(), g.getFontRenderContext());
        java.awt.Shape sh = tl.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(-b.tw / 2f, baseline));
        g.setColor(new Color((b.color >> 16) & 255, (b.color >> 8) & 255, b.color & 255));
        g.setStroke(new BasicStroke(strokePx, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(sh);
        g.dispose();
    }

    static void drawBox(Graphics2D c, StageLayout.Box b, StageLayout.Pose p, float alphaMul) {
        int col = p.color != 0 ? p.color : b.color;
        float a = ((col >>> 24) / 255f) * p.alpha * alphaMul;
        if (a <= 0.004f) return;
        Graphics2D g = (Graphics2D) c.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, a)));
        g.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) g.rotate(Math.toRadians(p.rotDeg));
        g.scale(p.sx, p.sy);
        if (p.skewDeg != 0f) g.shear(Math.tan(Math.toRadians(p.skewDeg)), 0);
        Font f = fontFor(b.fontRole).deriveFont(b.size);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        float tw = (float) fm.getStringBounds(b.text, g).getWidth();
        float baseline = (fm.getAscent() - fm.getDescent()) / 2f;
        if (b.outline) {
            // hollow hero word: stroke only
            TextLayout tl = new TextLayout(b.text, f, g.getFontRenderContext());
            java.awt.Shape sh = tl.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(-tw / 2f, baseline));
            g.setColor(new Color((col >> 16) & 255, (col >> 8) & 255, col & 255));
            g.setStroke(new BasicStroke(Math.max(1.5f, b.size * 0.045f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(sh);
            g.dispose();
            return;
        }
        g.setColor(new Color(0, 0, 0, 130));
        g.drawString(b.text, -tw / 2f, baseline + b.size * 0.045f);
        g.setColor(new Color((col >> 16) & 255, (col >> 8) & 255, col & 255));
        g.drawString(b.text, -tw / 2f, baseline);
        g.dispose();
    }

    static void drawGraph(Graphics2D g, GraphRun run, LyricLine[] arr, int li, float t, int w, int h) {
        float camX = run.camX(li), camY = run.camY(li);
        float[] ageAlpha = {1f, 0.50f, 0.30f};
        StageLayout.Pose pose = new StageLayout.Pose();
        for (int k = Math.max(0, li - 2); k <= li; k++) {
            float a = ageAlpha[li - k];
            GraphRun.Placed p = run.lines[k];
            Graphics2D c = (Graphics2D) g.create();
            c.translate(-camX, -camY);
            for (StageLayout.Link lk : p.links) {
                float frac = StageLayout.linkProgress(lk, t);
                if (frac <= 0.01f) continue;
                Path2D.Float path = new Path2D.Float();
                int idx = lk.curve.indexAt(frac);
                path.moveTo(lk.curve.xs[0], lk.curve.ys[0]);
                for (int j = 1; j <= idx; j++) path.lineTo(lk.curve.xs[j], lk.curve.ys[j]);
                float[] pt = new float[2];
                lk.curve.pointAt(frac, pt);
                path.lineTo(pt[0], pt[1]);
                c.setColor(argb(lk.color, lk.alpha * a));
                c.setStroke(new BasicStroke(Math.max(1f, lk.width), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                c.draw(path);
            }
            for (int i = 0; i < p.wordCount; i++) {
                float s = StageLayout.spring(t - t0Word(p, i), 16f * (0.72f + 0.50f * vibe.energy));
                if (s <= 0.01f) continue;
                c.setColor(new Color(255, 255, 255, Math.round(200 * a * Math.min(1f, s * 1.5f))));
                float r = p.nodeR[i] * (0.4f + 0.6f * s);
                c.fill(new Ellipse2D.Float(p.nodeX[i] - r, p.nodeY[i] - r, r * 2, r * 2));
            }
            for (StageLayout.Box b : p.boxes) {
                GraphRun.pose(b, t, pose, vibe.energy);
                if (pose.alpha <= 0.004f) continue;
                drawBox(c, b, pose, a);
            }
            c.dispose();
        }
    }

    static float t0Word(GraphRun.Placed p, int wordIndex) {
        for (StageLayout.Box b : p.boxes) if (b.wordIndex == wordIndex) return b.wordStart;
        return 0f;
    }

    static void drawSoloMini(Graphics2D g, LyricLine line, StageLayout lay, float t, int w) {
        float size = lay.soloMiniSize;
        Graphics2D c = (Graphics2D) g.create();
        c.setFont(baseFont(vibe.textFont).deriveFont(size));
        FontMetrics fm = c.getFontMetrics();
        float gap = 0.018f * w;
        float total = 0f;
        float[] widths = new float[line.words.length];
        for (int i = 0; i < line.words.length; i++) {
            widths[i] = (float) fm.getStringBounds(line.words[i].text, c).getWidth();
            total += widths[i] + (i > 0 ? gap : 0f);
        }
        float x = (w - total) / 2f;
        for (int i = 0; i < line.words.length; i++) {
            LyricWord word = line.words[i];
            boolean sung = t >= word.start;
            boolean active = sung && t < word.end;
            int col = lay.wordColors != null && i < lay.wordColors.length ? lay.wordColors[i] : lay.boxes[i].color;
            c.setColor(new Color((col >> 16) & 255, (col >> 8) & 255, col & 255, Math.round(255 * (sung ? (active ? 1f : 0.75f) : 0.28f))));
            c.drawString(word.text, x, lay.soloMiniY);
            x += widths[i] + gap;
        }
        c.dispose();
    }

    // ------------------------------------------------------------------ v1 type (LegacyV1)

    static void drawV1Layout(Graphics2D g, LegacyV1.Layout lay, float t, float alphaMul, float exit, int w, int h) {
        Graphics2D c = (Graphics2D) g.create();
        if (lay.tiltDeg != 0f) c.rotate(Math.toRadians(lay.tiltDeg), w / 2f, h / 2f);
        if (exit > 0f) {
            c.translate(0f, -exit * 0.10f * h);
            c.translate(w / 2f, h / 2f);
            c.scale(1 + 0.05f * exit, 1 + 0.05f * exit);
            c.translate(-w / 2f, -h / 2f);
            alphaMul *= Math.max(0f, 1f - exit);
        }
        LegacyV1.Pose pose = new LegacyV1.Pose();
        LegacyV1.Pose ghost = new LegacyV1.Pose();
        boolean trail = LegacyV1.hasTrail(lay.style);
        for (LegacyV1.Box b : lay.boxes) {
            LegacyV1.pose(lay, b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            if (trail) {
                float age = t - b.start;
                if (age > 0f && age < 0.45f && pose.alpha < 0.97f) {
                    for (int k = 1; k <= 2; k++) {
                        LegacyV1.pose(lay, b, t - 0.028f * k, ghost);
                        if (ghost.alpha > 0.02f) drawV1Box(c, b, ghost, alphaMul * (k == 1 ? 0.26f : 0.13f));
                    }
                }
            }
            drawV1Box(c, b, pose, alphaMul);
        }
        c.dispose();
    }

    static void drawV1Box(Graphics2D c, LegacyV1.Box b, LegacyV1.Pose p, float alphaMul) {
        int col = p.color != 0 ? p.color : b.color;
        float a = ((col >>> 24) / 255f) * p.alpha * alphaMul;
        if (a <= 0.004f) return;
        Graphics2D g = (Graphics2D) c.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, a)));
        g.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) g.rotate(Math.toRadians(p.rotDeg));
        g.scale(p.sx, p.sy);
        if (p.skewDeg != 0f) g.shear(Math.tan(Math.toRadians(p.skewDeg)), 0);
        g.setFont(FALLBACK.deriveFont(b.size));
        FontMetrics fm = g.getFontMetrics();
        float tw = (float) fm.getStringBounds(b.text, g).getWidth();
        float baseline = (fm.getAscent() - fm.getDescent()) / 2f;
        g.setColor(new Color(0, 0, 0, 130));
        g.drawString(b.text, -tw / 2f, baseline + b.size * 0.045f);
        g.setColor(new Color((col >> 16) & 255, (col >> 8) & 255, col & 255));
        g.drawString(b.text, -tw / 2f, baseline);
        g.dispose();
    }

    static void drawV1SoloMini(Graphics2D g, LyricLine line, LegacyV1.Layout lay, float t, int w) {
        float size = lay.soloMiniSize;
        Graphics2D c = (Graphics2D) g.create();
        c.setFont(FALLBACK.deriveFont(size));
        FontMetrics fm = c.getFontMetrics();
        float gap = 0.018f * w;
        float total = 0f;
        float[] widths = new float[line.words.length];
        for (int i = 0; i < line.words.length; i++) {
            widths[i] = (float) fm.getStringBounds(line.words[i].text, c).getWidth();
            total += widths[i] + (i > 0 ? gap : 0f);
        }
        float x = (w - total) / 2f;
        for (int i = 0; i < line.words.length; i++) {
            LyricWord word = line.words[i];
            boolean sung = t >= word.start;
            boolean active = sung && t < word.end;
            int col = lay.boxes[i].color;
            c.setColor(new Color((col >> 16) & 255, (col >> 8) & 255, col & 255, Math.round(255 * (sung ? (active ? 1f : 0.75f) : 0.28f))));
            c.drawString(word.text, x, lay.soloMiniY);
            x += widths[i] + gap;
        }
        c.dispose();
    }

    // ------------------------------------------------------------------ title card

    static BufferedImage titleCard(int w, int h, BufferedImage art, String title, String artist) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Palette pal = art != null ? paletteFromArt(art, 4242) : Palette.fallback(4242);
        drawLiquid(g, w, h, pal, 2.0f * vibe.flowSpeed, 0.25f, vibe.flowDepth);
        drawScrims(g, w, h);
        drawArtCard(g, w, h, art, pal, 4242, 2.0f, vibe.cardTilt);

        String[] words = title.split("\\s+");
        LyricWord[] lw = new LyricWord[words.length];
        for (int i = 0; i < words.length; i++) lw[i] = new LyricWord(words[i], 0.25f + i * 0.10f, 0.35f + i * 0.10f);
        LyricLine line = new LyricLine(title, 0f, 9999f, lw, "en", 1, null);
        StageLayout lay = StageLayout.build(Scene.DRIFT, line, w, Math.round(h * 0.72f), 4242 ^ LyricParser.hash(title), pal, M, vibe);
        drawLayout(g, lay, 2.0f, 1f, 0f, w, h);

        g.setFont(new Font("DejaVu Sans", Font.BOLD, Math.round(h * 0.028f)));
        FontMetrics fm = g.getFontMetrics();
        String up = artist.toUpperCase();
        float sp = 0.14f * h * 0.028f;
        float tw = (float) fm.getStringBounds(up, g).getWidth() + sp * (up.length() - 1);
        g.setColor(new Color(255, 255, 255, 190));
        float x = (w - tw) / 2f;
        for (char c : up.toCharArray()) {
            String s = String.valueOf(c);
            g.drawString(s, x, h * 0.855f);
            x += (float) fm.getStringBounds(s, g).getWidth() + sp;
        }
        g.setFont(new Font("DejaVu Sans", Font.PLAIN, Math.round(h * 0.024f)));
        g.setColor(new Color(255, 255, 255, 140));
        String cap = "Finding lyrics…";
        float cw = (float) g.getFontMetrics().getStringBounds(cap, g).getWidth();
        g.drawString(cap, (w - cw) / 2f, h * 0.895f);
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------------ helpers

    static Palette paletteFromArt(BufferedImage art, int seed) {
        BufferedImage small = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(art, 0, 0, 40, 40, null);
        g.dispose();
        int[] px = small.getRGB(0, 0, 40, 40, null, 0, 40);
        return Palette.fromPixels(px, 40, 40, seed);
    }

    static Color argb(int rgb, float alpha) {
        return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f));
    }
}
