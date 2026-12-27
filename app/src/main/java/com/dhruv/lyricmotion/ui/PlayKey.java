package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.CornerPathEffect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;

/**
 * Play and pause as one shape: the triangle splits into the two bars. In Expressive the button
 * itself is a circle while paused and a soft square while playing, so the state reads from
 * across the room.
 */
public final class PlayKey extends View {
    private final Skin s;
    private final int size;
    private final boolean filled;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Shape bg = new Shape(0, 0f);
    private final Spring morph, press;
    private boolean playing;

    public PlayKey(Skin skin, Context c, float sizeDp, boolean filled) {
        super(c);
        s = skin;
        size = s.dp(sizeDp);
        this.filled = filled;
        Spring.Sink redraw = new Spring.Sink() {
            @Override
            public void at(float v) {
                invalidate();
            }
        };
        morph = new Spring(0f, Spring.LIVELY, redraw);
        press = new Spring(0f, Spring.FAST, redraw);
        glyph.setPathEffect(new CornerPathEffect(s.px(sizeDp * 0.035f)));
        setClickable(true);
        setFocusable(true);
        name();
    }

    public void setPlaying(boolean on, boolean animate) {
        if (on == playing && animate) return;
        playing = on;
        name();
        if (animate) morph.to(on ? 1f : 0f);
        else morph.snap(on ? 1f : 0f);
    }

    private void name() {
        setContentDescription(Tr.t(playing ? "Pause" : "Play"));
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(size, size);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) press.to(1f);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) press.to(0f);
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        return super.performClick();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), k = morph.value(), kk = Math.max(0f, Math.min(1f, k));
        float g = 1f - 0.06f * press.value();
        c.save();
        c.scale(g, g, w / 2f, h / 2f);
        if (filled) {
            float r = s.expressive ? w * (0.5f - 0.18f * kk - 0.08f * press.value()) : w * 0.5f;
            bg.setBounds(0, 0, getWidth(), getHeight());
            bg.fill(s.accent).radius(Math.max(0f, r)).draw(c);
        }
        int ink = filled ? s.onAccent : s.text;
        glyph.setColor(ink);
        // left and right halves of a triangle (k = 0) become two bars (k = 1)
        float u = w * (filled ? 0.17f : 0.23f), cx = w / 2f, cy = h / 2f;
        float shift = u * 0.16f * (1f - k);
        float barW = u * 0.62f, gap = u * 0.30f * k;
        float l0 = cx - u * 0.92f + shift, r0 = cx + u * 0.92f + shift;
        float leftR = lerp(cx + shift, cx - gap, k), rightL = lerp(cx + shift - 0.6f, cx + gap, k);
        float leftL = lerp(l0, cx - gap - barW, k), rightR = lerp(r0, cx + gap + barW, k);
        half(c, leftL, leftR, cy, u * lerp(1.06f, 0.98f, k), u * lerp(0.53f, 0.98f, k));
        half(c, rightL, rightR, cy, u * lerp(0.55f, 0.98f, k), u * lerp(0f, 0.98f, k));
        c.restore();
    }

    private void half(Canvas c, float l, float r, float cy, float hl, float hr) {
        path.rewind();
        path.moveTo(l, cy - hl);
        path.lineTo(r, cy - hr);
        path.lineTo(r, cy + hr);
        path.lineTo(l, cy + hl);
        path.close();
        c.drawPath(path, glyph);
    }

    private static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }
}
