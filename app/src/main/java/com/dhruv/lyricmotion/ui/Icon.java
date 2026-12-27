package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;

/** One tinted glyph at a fixed size, centred in whatever space it is given. */
public final class Icon extends View {
    private final int size;
    private Drawable d;
    private int tint;

    public Icon(Context c, int res, int sizePx, int tint) {
        super(c);
        size = sizePx;
        set(res, tint);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public Icon set(int res, int tint) {
        d = res == 0 ? null : getContext().getDrawable(res).mutate();
        return tint(tint);
    }

    public Icon tint(int color) {
        tint = color;
        if (d != null) d.setTint(tint);
        invalidate();
        return this;
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(size, w), resolveSize(size, h));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (d == null) return;
        int l = (getWidth() - size) / 2, t = (getHeight() - size) / 2;
        d.setBounds(l, t, l + size, t + size);
        d.draw(c);
    }
}
