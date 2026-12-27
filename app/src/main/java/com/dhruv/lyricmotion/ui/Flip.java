package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;

import com.dhruv.lyricmotion.core.Palette;

/** The switch drawing itself. The whole row is the control, so this view only shows the state. */
public final class Flip extends View {
    private final Skin s;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path tick = new Path(), part = new Path();
    private final PathMeasure pm = new PathMeasure();
    private final Spring spring;
    private float pos;
    private boolean on;

    public Flip(Skin skin, Context c, boolean on) {
        super(c);
        s = skin;
        this.on = on;
        pos = on ? 1f : 0f;
        spring = new Spring(pos, s.expressive ? new float[]{900f, 0.72f} : Spring.FAST, new Spring.Sink() {
            @Override
            public void at(float v) {
                pos = v;
                invalidate();
            }
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public boolean isOn() {
        return on;
    }

    public void set(boolean v, boolean animate) {
        on = v;
        if (animate) spring.to(v ? 1f : 0f);
        else spring.snap(v ? 1f : 0f);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(s.dp(s.expressive ? 52 : 42), s.dp(s.expressive ? 32 : 24));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), k = Math.max(0f, Math.min(1f, pos));
        r.set(0f, 0f, w, h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Palette.mix(s.expressive ? s.highest : s.track, s.accent, k));
        c.drawRoundRect(r, h / 2f, h / 2f, p);
        if (s.expressive && k < 1f) {
            float sw = s.px(2f);
            r.inset(sw / 2f, sw / 2f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(Skin.alpha(s.faint, 1f - k));
            c.drawRoundRect(r, h / 2f, h / 2f, p);
            p.setStyle(Paint.Style.FILL);
        }
        float small = s.expressive ? s.px(8f) : h / 2f - s.px(3f), big = s.expressive ? s.px(12f) : small;
        float cx = h / 2f + (w - h) * pos;
        p.setColor(s.expressive ? Palette.mix(s.faint, s.onAccent, k) : Palette.mix(0xFFD8D8DE, s.onAccent, k));
        c.drawCircle(cx, h / 2f, small + (big - small) * k, p);
        if (s.expressive && k > 0.35f) {
            float u = s.px(1f);
            tick.rewind();
            tick.moveTo(cx - 5f * u, h / 2f + 0.3f * u);
            tick.lineTo(cx - 1.5f * u, h / 2f + 3.8f * u);
            tick.lineTo(cx + 5f * u, h / 2f - 3.4f * u);
            pm.setPath(tick, false);
            part.rewind();
            pm.getSegment(0f, pm.getLength() * Math.min(1f, (k - 0.35f) / 0.6f), part, true);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(2f * u);
            p.setColor(s.accent);
            c.drawPath(part, p);
            p.setStyle(Paint.Style.FILL);
        }
    }
}
