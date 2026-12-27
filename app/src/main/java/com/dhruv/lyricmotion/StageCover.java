package com.dhruv.lyricmotion;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/**
 * The album cover as an object on the stage, with its record half out of the sleeve. The record
 * and the soft shadow are painted once into textures; a frame only places them.
 */
final class StageCover {
    private static final int DISC = 420, SHADOW = 96;

    private Bitmap art, disc, shadow;
    private int side;
    private final RectF box = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);

    StageCover() {
        edge.setStyle(Paint.Style.STROKE);
        // light on grooves: two opposite glints that stay put while the record turns under them
        shine.setShader(new SweepGradient(0f, 0f,
                new int[]{0x00FFFFFF, 0x00FFFFFF, 0x3DFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.06f, 0.125f, 0.20f, 0.56f, 0.625f, 0.70f, 1f}));
    }

    void art(Bitmap cover) {
        if (cover == art) return;
        art = cover;
        disc = null;
        if (cover == null) return;
        side = Math.min(cover.getWidth(), cover.getHeight());
        BitmapShader s = new BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setTranslate(-(cover.getWidth() - side) / 2f, -(cover.getHeight() - side) / 2f);
        s.setLocalMatrix(m);
        artPaint.setShader(s);
    }

    boolean ready() {
        return art != null && !art.isRecycled() && side > 0;
    }

    /**
     * @param size  side of the cover in px
     * @param slide how far the record has left its sleeve, in sides of the cover; negative = to the left
     * @param angle turn of the record, degrees
     */
    void draw(Canvas c, float cx, float cy, float size, boolean record, float slide, float angle, float alpha) {
        int a = Math.round(255f * Math.max(0f, Math.min(1f, alpha)));
        if (!ready() || a == 0) return;
        c.save();
        c.translate(cx, cy);
        if (shadow == null) shadow = shadowTexture();
        paint.setAlpha(a);
        float spread = size * 0.80f, drop = size * 0.06f;
        box.set(-spread, -spread + drop, spread, spread + drop);
        c.drawBitmap(shadow, null, box, paint);
        if (record) {
            if (disc == null) disc = discTexture();
            float r = size * 0.465f;
            c.save();
            c.translate(size * slide, 0f);
            c.save();
            c.rotate(angle);
            box.set(-r, -r, r, r);
            c.drawBitmap(disc, null, box, paint);
            c.restore();
            c.scale(r, r);
            shine.setAlpha(a);
            c.drawCircle(0f, 0f, 0.985f, shine);
            c.restore();
        }
        float k = size / side;
        c.scale(k, k);
        c.translate(-side * 0.5f, -side * 0.5f);
        float round = side * 0.045f;
        artPaint.setAlpha(a);
        c.drawRoundRect(0f, 0f, side, side, round, round, artPaint);
        edge.setStrokeWidth(Math.max(1f, size * 0.004f) / k);
        edge.setColor(Math.round(a * 0.14f) << 24 | 0xFFFFFF);
        c.drawRoundRect(0f, 0f, side, side, round, round, edge);
        c.restore();
    }

    /** The cover cut to a circle: the picture of whoever is speaking. */
    void drawRound(Canvas c, float cx, float cy, float r) {
        float k = 2f * r / side;
        c.save();
        c.translate(cx - r, cy - r);
        c.scale(k, k);
        artPaint.setAlpha(255);
        c.drawCircle(side * 0.5f, side * 0.5f, side * 0.5f, artPaint);
        c.restore();
    }

    /** A black square out of focus: a contact shadow without a hard second edge. */
    private static Bitmap shadowTexture() {
        Bitmap b = Bitmap.createBitmap(SHADOW, SHADOW, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x8C000000);
        p.setMaskFilter(new BlurMaskFilter(SHADOW * 0.085f, BlurMaskFilter.Blur.NORMAL));
        float in = SHADOW * 0.19f;
        new Canvas(b).drawRoundRect(in, in, SHADOW - in, SHADOW - in, 5f, 5f, p);
        return b;
    }

    private Bitmap discTexture() {
        Bitmap b = Bitmap.createBitmap(DISC, DISC, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float r = DISC * 0.5f - 1f;
        c.translate(DISC * 0.5f, DISC * 0.5f);
        p.setColor(0xFF0D0D10);
        c.drawCircle(0f, 0f, r, p);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 26; i++) {
            float g = r * (0.42f + 0.55f * i / 25f);
            // every few grooves a wider gap, like the space between two tracks
            boolean gap = i % 7 == 5;
            p.setStrokeWidth(gap ? 2.2f : 1f);
            p.setColor(gap ? 0xFF050507 : 0x14FFFFFF);
            c.drawCircle(0f, 0f, g, p);
        }
        p.setStrokeWidth(1.5f);
        p.setColor(0x30FFFFFF);
        c.drawCircle(0f, 0f, r - 1f, p);
        p.setStyle(Paint.Style.FILL);
        float label = r * 0.36f, k = label * 2f / side;
        c.save();
        c.scale(k, k);
        c.translate(-side * 0.5f, -side * 0.5f);
        artPaint.setAlpha(255);
        c.drawCircle(side * 0.5f, side * 0.5f, side * 0.5f, artPaint);
        c.restore();
        p.setColor(0xFF060608);
        c.drawCircle(0f, 0f, r * 0.035f, p);
        return b;
    }
}
