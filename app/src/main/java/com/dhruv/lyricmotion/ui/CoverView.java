package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/** Rounded artwork; a quiet lyric mark on the skin's surface when a song has none. */
public final class CoverView extends View {
    private final Skin s;
    private final float radius;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix m = new Matrix();
    private Bitmap art;

    public CoverView(Skin skin, Context c, float radiusDp) {
        super(c);
        s = skin;
        radius = s.px(radiusDp);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void set(Bitmap b) {
        if (b == art) return;
        art = b;
        p.setShader(b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (art != null && !art.isRecycled()) {
            float k = Math.max(w / art.getWidth(), h / art.getHeight());
            m.setScale(k, k);
            m.postTranslate((w - art.getWidth() * k) / 2f, (h - art.getHeight() * k) / 2f);
            p.getShader().setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(0, 0, w, h, radius, radius, p);
            return;
        }
        p.setShader(null);
        p.setColor(s.soft);
        c.drawRoundRect(0, 0, w, h, radius, radius, p);
        p.setColor(s.onSoft);
        float u = w / 24f, r = u * 1.1f;
        c.drawRoundRect(u * 5.5f, u * 7.4f, u * 18.5f, u * 7.4f + 2 * r, r, r, p);
        c.drawRoundRect(u * 5.5f, u * 11f, u * 15f, u * 11f + 2 * r, r, r, p);
        c.drawRoundRect(u * 5.5f, u * 14.6f, u * 11.5f, u * 14.6f + 2 * r, r, r, p);
    }
}
