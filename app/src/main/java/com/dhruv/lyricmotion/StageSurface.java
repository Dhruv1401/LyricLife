package com.dhruv.lyricmotion;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

import com.dhruv.lyricmotion.core.Backdrop;
import com.dhruv.lyricmotion.core.Liquid;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Rng;

/**
 * Everything behind the words: the background field, the strings, the dimming, the vignette and
 * the grain. The stage decides when and how strongly things move; this class only draws the
 * picture it is told about, and allocates nothing while the size and the colours stay the same.
 */
final class StageSurface {
    /** A field reaches past the screen by this much, so parallax and the breath never show an edge. */
    private static final float OVERSCAN = 1.05f;

    private final Liquid liquid = new Liquid();
    private final Backdrop backdrop = new Backdrop();
    private boolean hasArt;

    private Bitmap field;
    private int[] px;
    private int gw, gh;
    private float fieldAspect;
    private final RectF dst = new RectF();
    private final Paint fieldPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    /** the last picture of the previous background, fading out over the new one */
    private static final int FADE_MS = 450;
    private Bitmap before;
    private long changedAt;
    private int shown = -1;

    private static final int KNOTS = 25;
    private final float[] ys = new float[KNOTS];
    private final int[] stringColor = new int[Backdrop.STRINGS];
    private int colorKey;
    private final Path path = new Path();
    private final Paint stringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint flat = new Paint();
    private final Paint vignettePaint = new Paint(Paint.DITHER_FLAG);
    private int vigW, vigH;
    private Paint grainPaint;
    private final Matrix grainMatrix = new Matrix();
    private final float grainScale;
    private long grainStep = -1;

    // what the stage wants this frame
    int style;
    Palette palette;
    /** seconds of surface time; stands still when the song is paused */
    double time;
    float intensity = 1f, dim, vignette, grain, depth = 1f;
    /** 0..1 swell, and the audio bands */
    float lift, bass, high;
    /** 0..1 anticipation: the picture leans in a little */
    float breath;
    /** 0..1 between the two tones of a flat ground */
    float tone;
    /** camera parallax, as a fraction of the screen */
    float shiftX, shiftY;
    Liquid.Ripple[] hits;
    int hitCount;

    StageSurface(float density) {
        grainScale = Math.max(1f, density * 0.5f);
        stringPaint.setStyle(Paint.Style.STROKE);
        stringPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** The cover, for the Art background; null when there is none. */
    void art(Bitmap cover) {
        int[] small = cover == null ? null : pixels(cover, 32);
        hasArt = small != null;
        backdrop.art(small, 32, 32);
    }

    /** An n x n ARGB copy of a bitmap, halved step by step so no detail turns into noise; null when it cannot be read. */
    static int[] pixels(Bitmap b, int n) {
        try {
            Bitmap cur = b;
            if (Build.VERSION.SDK_INT >= 26 && b.getConfig() == Bitmap.Config.HARDWARE) cur = b.copy(Bitmap.Config.ARGB_8888, false);
            while (cur.getWidth() >= n * 4 && cur.getHeight() >= n * 4) {
                cur = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
            }
            cur = Bitmap.createScaledBitmap(cur, n, n, true);
            int[] out = new int[n * n];
            cur.getPixels(out, 0, n, 0, 0, n, n);
            return out;
        } catch (Throwable e) {
            return null;
        }
    }

    /** For pictures: a new background is there at once. */
    boolean still;

    void draw(Canvas c, int w, int h, long uptimeMs) {
        int st = style == Backdrop.ART && !hasArt ? Backdrop.LIQUID : style;
        int[] a = palette.accents;
        backdrop.colours(a[0], a[1], a[2], palette.base, intensity);
        if (st != shown) {
            before = shown < 0 || still ? null : shown == Backdrop.FLAT ? Bitmap.createBitmap(new int[]{backdrop.flat(tone)}, 1, 1, Bitmap.Config.ARGB_8888) : field;
            changedAt = uptimeMs;
            field = null;
            shown = st;
        }
        if (st == Backdrop.FLAT) {
            c.drawColor(backdrop.flat(tone));
        } else {
            drawField(c, w, h, st);
            if (st == Backdrop.LINES) drawStrings(c, w, h);
        }
        if (changing(uptimeMs)) {
            fieldPaint.setAlpha(Math.round(255f * (1f - (uptimeMs - changedAt) / (float) FADE_MS)));
            dst.set(-0.02f * w, -0.02f * h, 1.02f * w, 1.02f * h);
            c.drawBitmap(before, null, dst, fieldPaint);
            fieldPaint.setAlpha(255);
        } else {
            before = null;
        }
        if (dim > 0.004f) {
            flat.setColor(Math.round(255f * Math.min(1f, dim)) << 24);
            c.drawRect(0f, 0f, w, h, flat);
        }
        if (vignette > 0.01f && st != Backdrop.FLAT) drawVignette(c, w, h);
        if (grain > 0.01f) drawGrain(c, w, h, uptimeMs);
    }

    /** True while one background is still turning into another. */
    boolean changing(long uptimeMs) {
        return before != null && uptimeMs - changedAt < FADE_MS;
    }

    private void drawField(Canvas c, int w, int h, int st) {
        float aspect = h / (float) w;
        if (field == null || fieldAspect != aspect) {
            fieldAspect = aspect;
            int[] s = Backdrop.size(st, aspect);
            gw = s[0];
            gh = s[1];
            field = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
            px = new int[gw * gh];
        }
        if (st == Backdrop.LIQUID) {
            liquid.colours(palette.accents[0], palette.accents[1], palette.accents[2], palette.base, depth, intensity);
            liquid.paint(px, gw, gh, time, lift, hits, hitCount);
        } else {
            backdrop.paint(px, gw, gh, st, time, aspect, lift, hits, hitCount);
        }
        field.setPixels(px, 0, gw, 0, 0, gw, gh);
        float over = 0.5f * (OVERSCAN + 0.030f * breath);
        float cx = w * (0.5f + shiftX), cy = h * (0.5f + shiftY);
        dst.set(cx - w * over, cy - h * over, cx + w * over, cy + h * over);
        if (Build.VERSION.SDK_INT >= 33 && LiquidShader33.draw(c, field, dst)) return;
        c.drawBitmap(field, null, dst, fieldPaint);
    }

    private void drawStrings(Canvas c, int w, int h) {
        int key = 31 * (31 * (31 * palette.accents[0] + palette.accents[1]) + palette.accents[2]) + 1;
        if (key != colorKey) {
            colorKey = key;
            for (int i = 0; i < stringColor.length; i++) stringColor[i] = backdrop.line(i) & 0xFFFFFF;
        }
        float unit = Math.min(w, h);
        float step = w * 1.04f / (KNOTS - 1), x0 = -0.02f * w;
        for (int i = 0; i < Backdrop.STRINGS; i++) {
            Backdrop.string(ys, KNOTS, i, time, bass, high, hits, hitCount);
            path.rewind();
            path.moveTo(x0, ys[0] * h);
            // knots are control points and the curve runs through the midpoints: smooth with half the samples
            for (int k = 1; k < KNOTS - 1; k++) {
                path.quadTo(x0 + k * step, ys[k] * h, x0 + (k + 0.5f) * step, 0.5f * (ys[k] + ys[k + 1]) * h);
            }
            path.lineTo(x0 + (KNOTS - 1) * step, ys[KNOTS - 1] * h);
            boolean lead = i % 3 == 0;
            stringPaint.setStrokeWidth(unit * (lead ? 0.0042f : 0.0024f));
            float a = (lead ? 0.62f : 0.44f) * Math.min(1.2f, 0.4f + 0.6f * intensity) * (0.85f + 0.35f * lift);
            stringPaint.setColor((Math.round(255f * Math.min(0.85f, a)) << 24) | stringColor[i]);
            c.drawPath(path, stringPaint);
        }
    }

    private void drawVignette(Canvas c, int w, int h) {
        if (vigW != w || vigH != h) {
            vigW = w;
            vigH = h;
            // an ellipse that follows the screen's shape, eased so no ring is visible
            RadialGradient g = new RadialGradient(0f, 0f, 1f, new int[]{0x00000000, 0x00000000, 0x2E000000, 0x73000000, 0xB3000000},
                    new float[]{0f, 0.42f, 0.70f, 0.90f, 1f}, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(w * 0.74f, h * 0.70f);
            m.postTranslate(w * 0.5f, h * 0.5f);
            g.setLocalMatrix(m);
            vignettePaint.setShader(g);
        }
        vignettePaint.setAlpha(Math.round(255f * Math.min(1f, vignette)));
        c.drawRect(0f, 0f, w, h, vignettePaint);
    }

    /** Film grain: a new pattern about 18 times a second, whatever the display's rate. */
    private void drawGrain(Canvas c, int w, int h, long uptimeMs) {
        if (grainPaint == null) grainPaint = grainPaint();
        long step = uptimeMs / 56;
        if (step != grainStep) {
            grainStep = step;
            int k = (int) (step * 2654435761L >>> 12);
            grainMatrix.setScale(grainScale, grainScale);
            grainMatrix.postTranslate(-(k & 127) * grainScale, -((k >> 8) & 127) * grainScale);
            grainPaint.getShader().setLocalMatrix(grainMatrix);
        }
        grainPaint.setAlpha(Math.round(255f * Math.min(1f, grain * (0.72f + 0.28f * high))));
        c.drawRect(0f, 0f, w, h, grainPaint);
    }

    /**
     * A 128 px tile of noise. Dark specks are stronger than light ones by the amount that keeps
     * the average brightness of a dark picture where it was, so grain never turns into haze.
     */
    private static Paint grainPaint() {
        int n = 128;
        int[] tile = new int[n * n];
        Rng rng = new Rng(0x6A1D);
        for (int i = 0; i < tile.length; i++) {
            float g = rng.next() + rng.next() + rng.next() - 1.5f;       // close enough to a bell curve
            int alpha = Math.round(Math.min(1f, Math.abs(g)) * (g > 0f ? 24f : 66f));
            tile[i] = g > 0f ? (alpha << 24) | 0xFFFFFF : alpha << 24;
        }
        Bitmap b = Bitmap.createBitmap(tile, n, n, Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setShader(new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        return p;
    }
}
