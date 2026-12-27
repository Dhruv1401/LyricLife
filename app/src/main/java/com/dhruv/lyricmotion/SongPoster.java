package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;

import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.Palette;

import java.util.ArrayList;
import java.util.List;

/**
 * The whole song on one page, like a printed poster: a huge title, every line small in even columns,
 * the lines that come back in colour. It takes the largest type at which all of it fits.
 */
final class SongPoster {
    private SongPoster() {
    }

    static Bitmap draw(Context ctx, ClipMaker.Moment m) {
        float k = 1080f / Math.min(m.w, m.h);
        int w = Math.round(m.w * k), h = Math.round(m.h * k);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.FILTER_BITMAP_FLAG);
        int accent = m.palette.accents[0];
        float[] hsl = Palette.toHsl(accent);
        int top = Palette.fromHsl(hsl[0], Math.min(0.55f, hsl[1]), 0.17f), low = Palette.fromHsl(hsl[0], Math.min(0.5f, hsl[1]), 0.055f);
        p.setShader(new LinearGradient(0, 0, w * 0.3f, h, top, low, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        float pad = 72f, right = w - pad;
        boolean land = w > h;
        // ---- the title: as large as three rows allow
        Typeface display = face(ctx, latin(m.title) ? "fonts/Anton-Regular.ttf" : "fonts/RozhaOne-Regular.ttf");
        float titleW = land ? w * 0.36f : w - 2 * pad, titleH = land ? h * 0.46f : h * 0.24f;
        p.setTypeface(display);
        String title = m.title.trim().isEmpty() ? "Untitled" : m.title.trim();
        List<String> rows = new ArrayList<>();
        float size = land ? 190f : 250f;
        for (; size > 36f; size *= 0.95f) {
            p.setTextSize(size);
            rows = wrap(title, p, titleW);
            boolean fits = rows.size() <= 3 && rows.size() * size * 1.12f <= titleH;
            for (String r : rows) fits &= p.measureText(r) <= titleW;
            if (fits) break;
        }
        p.setColor(0xFFFFFFFF);
        float y = pad + size * 0.98f;
        for (String r : rows) {
            c.drawText(r, pad, y, p);
            y += size * 1.12f;
        }
        y -= size * 1.12f;          // back on the last baseline
        y += size * 0.62f;
        p.setTypeface(inter(ctx, 560));
        p.setTextSize(31f);
        p.setColor(Palette.fromHsl(hsl[0], Math.max(0.25f, hsl[1]), 0.80f));
        float textLeft = pad;
        if (m.art != null) {
            float s = land ? 150f : 96f;
            RectF r = new RectF(pad, y - size * 0.28f, pad + s, y - size * 0.28f + s);
            Matrix mx = new Matrix();
            float f = s / Math.min(m.art.getWidth(), m.art.getHeight());
            mx.setScale(f, f);
            mx.postTranslate(r.left, r.top);
            Bitmap art = m.art.getConfig() == Bitmap.Config.HARDWARE ? m.art.copy(Bitmap.Config.ARGB_8888, false) : m.art;
            BitmapShader sh = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(mx);
            Paint a = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            a.setShader(sh);
            c.drawRoundRect(r, 14f, 14f, a);
            textLeft = r.right + 26f;
            y = r.centerY() + 11f;
        }
        c.drawText(android.text.TextUtils.ellipsize(m.artist, p, (land ? titleW : right) - textLeft, android.text.TextUtils.TruncateAt.END).toString(), textLeft, y, p);

        // ---- the words
        float left = land ? w * 0.43f : pad, first = land ? pad : y + 104f, bottom = h - pad - (m.credits ? 34f : 0f);
        float gap = 44f;
        Typeface plain = inter(ctx, 450), strong = inter(ctx, 700);
        int cols = 1;
        float best = 0f;
        for (int n = 1; n <= 3; n++) {
            float s = largest(m.lines, p, plain, strong, n, (right - left - gap * (n - 1)) / n, bottom - first);
            if (s > best + 1f) {
                best = s;
                cols = n;
            }
        }
        float colW = (right - left - gap * (cols - 1)) / cols, lead = best * 1.42f;
        int hot = Palette.fromHsl(hsl[0], Math.max(0.35f, hsl[1]), 0.76f);
        float x = left, yy = first + best;
        p.setTextSize(best);
        LyricLine before = null;
        for (LyricLine l : m.lines) {
            if (l.text.trim().isEmpty()) continue;
            p.setTypeface(l.repeats >= 2 ? strong : plain);
            p.setColor(l.repeats >= 2 ? hot : 0xDDFFFFFF);
            List<String> parts = wrap(l.text.trim(), p, colW);
            if (before != null && l.start - before.end > 2.5f && yy > first + best) yy += lead * 0.6f;       // a breath between verses
            if (yy + lead * (parts.size() - 1) > bottom && x + colW + gap < right) {
                x += colW + gap;
                yy = first + best;
            }
            for (String s : parts) {
                if (yy > bottom + best * 0.3f) break;
                c.drawText(s, x, yy, p);
                yy += lead;
            }
            before = l;
        }
        if (m.credits) {
            p.setTypeface(inter(ctx, 500));
            p.setTextSize(24f);
            p.setColor(0x99FFFFFF);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("LyricMotion", right, h - pad + 8f, p);
        }
        return out;
    }

    private static float largest(LyricLine[] lines, TextPaint p, Typeface plain, Typeface strong, int cols, float colW, float height) {
        for (float s = 64f; s >= 11f; s *= 0.96f) {
            p.setTextSize(s);
            float lead = s * 1.42f, y = s;
            int col = 1;
            LyricLine before = null;
            for (LyricLine l : lines) {
                if (l.text.trim().isEmpty()) continue;
                p.setTypeface(l.repeats >= 2 ? strong : plain);
                int n = wrap(l.text.trim(), p, colW).size();
                if (before != null && l.start - before.end > 2.5f && y > s) y += lead * 0.6f;
                if (y + lead * (n - 1) > height) {
                    col++;
                    y = s;
                }
                y += lead * n;
                before = l;
            }
            if (col <= cols) return s;
        }
        return 11f;
    }

    private static List<String> wrap(String text, TextPaint p, float width) {
        List<String> out = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (row.length() > 0 && p.measureText(row + " " + word) > width) {
                out.add(row.toString());
                row.setLength(0);
            }
            if (row.length() > 0) row.append(' ');
            row.append(word);
        }
        if (row.length() > 0) out.add(row.toString());
        return out;
    }

    private static boolean latin(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 0x024F && Character.isLetter(s.charAt(i))) return false;
        return true;
    }

    private static Typeface face(Context ctx, String path) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), path);
        } catch (RuntimeException e) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    private static Typeface inter(Context ctx, int weight) {
        try {
            return new Typeface.Builder(ctx.getAssets(), "fonts/Inter.ttf").setFontVariationSettings("'wght' " + weight).build();
        } catch (RuntimeException e) {
            return Typeface.DEFAULT;
        }
    }
}
