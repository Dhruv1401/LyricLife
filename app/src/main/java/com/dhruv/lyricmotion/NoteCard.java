package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Draws the notification card: the song's colours as the background, the lyric in the face the look
 * uses on the stage, and Material 3 Expressive shapes — big rounded corners, a tonal gradient, a
 * pill progress line. Drawn once per change into a bitmap the notification shows.
 */
final class NoteCard {
    private NoteCard() {
    }

    /** Deep version of a colour: keeps the hue, drops the light, so white type always reads. */
    static int deep(int c, float amount) {
        int r = Math.round(((c >> 16) & 255) * (1f - amount));
        int g = Math.round(((c >> 8) & 255) * (1f - amount));
        int b = Math.round((c & 255) * (1f - amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /**
     * @param wPx width of the card, in pixels (the screen's width)
     * @param tall the expanded card: bigger cover, the translation under the line
     * @param permille 0..1000 or -1 for no progress line
     */
    static Bitmap render(Context ctx, int wPx, boolean tall, int[] accents, Bitmap art,
                         String title, String line, String trans, Typeface display, Typeface meta, int permille) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int hPx = Math.round((tall ? 132f : 64f) * d);
        Bitmap out = Bitmap.createBitmap(Math.max(1, wPx), hPx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float rad = 0f;        // square corners: the card fills the notification edge to edge

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // the card: a tonal gradient of the song's three colours, deep enough for white type
        Path card = new Path();
        RectF all = new RectF(0, 0, wPx, hPx);
        card.addRoundRect(all, rad, rad, Path.Direction.CW);
        c.save();
        c.clipPath(card);
        int a0 = deep(accents[0], 0.52f), a1 = deep(accents[1], 0.62f), a2 = deep(accents[2], 0.50f);
        p.setShader(new LinearGradient(0, 0, wPx, hPx, new int[]{a0, a1, a2}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(all, p);
        // a soft glow of the first colour in the corner, the way the stage lights a look
        p.setShader(new RadialGradient(wPx * 0.86f, -hPx * 0.2f, wPx * 0.55f,
                new int[]{0x66FFFFFF | (accents[0] & 0x00FFFFFF), 0x00000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(all, p);
        p.setShader(null);

        float pad = (tall ? 18f : 12f) * d;
        // the cover, in a rounded square
        float artSide = (tall ? 78f : 44f) * d;
        float artL = pad, artT = (hPx - artSide) * 0.5f;
        RectF artR = new RectF(artL, artT, artL + artSide, artT + artSide);
        if (art != null && !art.isRecycled()) {
            Path clip = new Path();
            clip.addRoundRect(artR, (tall ? 16f : 12f) * d, (tall ? 16f : 12f) * d, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawBitmap(art, null, artR, new Paint(Paint.FILTER_BITMAP_FLAG));
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f * d);
            p.setColor(0x33FFFFFF);
            c.drawRoundRect(artR, (tall ? 16f : 12f) * d, (tall ? 16f : 12f) * d, p);
            p.setStyle(Paint.Style.FILL);
        } else {
            p.setColor(0x22FFFFFF);
            c.drawRoundRect(artR, 12f * d, 12f * d, p);
        }

        float textL = artL + artSide + (tall ? 16f : 12f) * d;
        float room = wPx - textL - pad;
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setSubpixelText(true);

        // the song, small, on top
        tp.setTypeface(meta != null ? meta : Typeface.DEFAULT);
        tp.setTextSize(11f * d);
        tp.setColor(0xFFFFFFFF);
        tp.setAlpha(160);
        c.drawText(fit(tp, title == null ? "" : title, room), textL, (tall ? 30f : 22f) * d, tp);

        // the lyric, in the face the look uses on the stage, as big as it fits
        tp.setTypeface(display != null ? display : Typeface.DEFAULT);
        float size = (tall ? 30f : 21f) * d;
        String lyric = line == null ? "" : line.trim();
        if (lyric.isEmpty()) lyric = trans == null ? "" : trans.trim();
        tp.setTextSize(size);
        float minSize = (tall ? 16f : 13f) * d;
        while (size > minSize && tp.measureText(lyric) > room) {
            size -= d;
            tp.setTextSize(size);
        }
        tp.setColor(0xFFFFFFFF);
        tp.setAlpha(255);
        float lineY = tall ? 70f * d : 44f * d;
        c.drawText(fit(tp, lyric, room), textL, lineY, tp);

        // the translation under it
        String tr = trans == null ? "" : trans.trim();
        if (tall && !tr.isEmpty() && !tr.equalsIgnoreCase(lyric)) {
            tp.setTypeface(meta != null ? meta : Typeface.DEFAULT);
            tp.setTextSize(14f * d);
            tp.setColor(0xFFFFFFFF);
            tp.setAlpha(200);
            c.drawText(fit(tp, tr, room), textL, 96f * d, tp);
        }

        // the progress line: a pill along the bottom
        if (permille >= 0) {
            float ph = 3.5f * d;
            float pl = pad, pr = wPx - pad, py = hPx - 9f * d;
            RectF track = new RectF(pl, py, pr, py + ph);
            p.setColor(0x33FFFFFF);
            c.drawRoundRect(track, ph * 0.5f, ph * 0.5f, p);
            float fill = Math.max(ph, (pr - pl) * Math.min(1f, permille / 1000f));
            p.setColor(mix(accents[0], 0xFFFFFFFF, 0.35f));
            c.drawRoundRect(new RectF(pl, py, pl + fill, py + ph), ph * 0.5f, ph * 0.5f, p);
        }
        c.restore();
        return out;
    }

    /** Text cut to the room with an ellipsis. */
    private static String fit(Paint p, String s, float room) {
        if (p.measureText(s) <= room) return s;
        int n = p.breakText(s, true, Math.max(0f, room - p.measureText("\u2026")), null);
        if (n > 0 && Character.isHighSurrogate(s.charAt(n - 1))) n--;
        return s.substring(0, n).trim() + "\u2026";
    }
}
