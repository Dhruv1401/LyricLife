package com.dhruv.lyricmotion.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A filled, optionally outlined rounded shape whose four corners and colour can move. */
public final class Shape extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final float[] radii = new float[8];
    private int fill, stroke;
    private float strokeW;
    private float tl, tr, br, bl;

    public Shape(int fill, float radius) {
        this.fill = fill;
        corners(radius, radius, radius, radius);
    }

    public Shape stroke(int color, float width) {
        stroke = color;
        strokeW = width;
        invalidateSelf();
        return this;
    }

    public Shape corners(float tl, float tr, float br, float bl) {
        this.tl = tl;
        this.tr = tr;
        this.br = br;
        this.bl = bl;
        invalidateSelf();
        return this;
    }

    public Shape radius(float v) {
        return corners(v, v, v, v);
    }

    public Shape fill(int c) {
        if (c != fill) {
            fill = c;
            invalidateSelf();
        }
        return this;
    }

    public int fill() {
        return fill;
    }

    @Override
    public void draw(Canvas c) {
        float in = strokeW * 0.5f;
        r.set(getBounds());
        r.inset(in, in);
        float max = Math.min(r.width(), r.height()) * 0.5f;
        float a = Math.min(max, tl), b = Math.min(max, tr), d = Math.min(max, br), e = Math.min(max, bl);
        boolean even = a == b && b == d && d == e;
        if (!even) {
            radii[0] = radii[1] = a;
            radii[2] = radii[3] = b;
            radii[4] = radii[5] = d;
            radii[6] = radii[7] = e;
            path.rewind();
            path.addRoundRect(r, radii, Path.Direction.CW);
        }
        if ((fill >>> 24) != 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            if (even) c.drawRoundRect(r, a, a, p);
            else c.drawPath(path, p);
        }
        if (strokeW > 0f && (stroke >>> 24) != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(strokeW);
            p.setColor(stroke);
            if (even) c.drawRoundRect(r, a, a, p);
            else c.drawPath(path, p);
        }
    }

    @Override
    public void getOutline(Outline o) {
        float max = Math.min(getBounds().width(), getBounds().height()) * 0.5f;
        o.setRoundRect(getBounds(), Math.min(max, Math.min(Math.min(tl, tr), Math.min(br, bl))));
    }

    @Override
    public void setAlpha(int a) {
        p.setAlpha(a);
    }

    @Override
    public void setColorFilter(ColorFilter f) {
        p.setColorFilter(f);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
