package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

/**
 * Song position. In Expressive the played part is a wave that travels while the music runs and
 * lies flat when it stops. Seeking happens on release: sending a player a seek for every pixel
 * makes streaming players stutter.
 */
public final class SeekWave extends View {
    public interface Seek {
        void to(float fraction);

        /** finger is down and showing this position (fraction), or lifted (-1) */
        void preview(float fraction);
    }

    private final Skin s;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Spring calm, grip;
    private Seek listener;
    private float frac, held = -1f;
    private boolean playing, enabled = true;

    public SeekWave(Skin skin, Context c) {
        super(c);
        s = skin;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Spring.Sink r = new Spring.Sink() {
            @Override
            public void at(float v) {
                invalidate();
            }
        };
        calm = new Spring(0f, Spring.SLOW, r);
        grip = new Spring(0f, Spring.FAST, r);
        setFocusable(true);
        setContentDescription(Tr.t("Song position"));
    }

    public void listener(Seek l) {
        listener = l;
    }

    public void setSeekable(boolean on) {
        enabled = on;
        invalidate();
    }

    public void setPlaying(boolean on) {
        if (on == playing) return;
        playing = on;
        calm.to(on ? 1f : 0f);
        invalidate();
    }

    public void set(float f) {
        f = Math.max(0f, Math.min(1f, f));
        if (Math.abs(f - frac) < 0.0004f) return;
        frac = f;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), s.dp(32));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        int a = e.getActionMasked();
        float in = s.px(6), f = Math.max(0f, Math.min(1f, (e.getX() - in) / Math.max(1f, getWidth() - 2f * in)));
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            if (a == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                grip.to(1f);
                calm.to(0f);
            }
            held = f;
            if (listener != null) listener.preview(f);
        } else {
            if (a == MotionEvent.ACTION_UP) {
                frac = f;
                if (listener != null) listener.to(f);
            }
            held = -1f;
            grip.to(0f);
            calm.to(playing ? 1f : 0f);
            if (listener != null) listener.preview(-1f);
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), mid = getHeight() / 2f, in = s.px(6), span = w - 2f * in;
        float x = in + span * (held >= 0f ? held : frac), g = Math.max(0f, grip.value());
        float th = s.px(s.expressive ? 4f : 2.5f) + s.px(1.5f) * g;
        p.setStrokeWidth(th);
        float gap = s.expressive ? s.px(6f) : 0f;
        p.setColor(Skin.alpha(s.text, 0.20f));
        if (x + gap < w - in) c.drawLine(x + gap, mid, w - in, mid, p);
        p.setColor(s.accent);
        float amp = s.expressive ? s.px(2.6f) * Math.max(0f, calm.value()) : 0f;
        if (x > in + 1f) {
            if (amp < 0.2f) c.drawLine(in, mid, x, mid, p);
            else {
                float len = s.px(30f), ph = (SystemClock.uptimeMillis() % 1800L) / 1800f * 6.2831853f;
                path.rewind();
                float step = s.px(2.5f);
                for (float q = in; ; q += step) {
                    float xx = Math.min(q, x);
                    // the wave grows out of the ends so it never starts with a jump
                    float edge = Math.min(1f, Math.min((xx - in) / s.px(14f), (x - xx) / s.px(14f)));
                    float y = mid + amp * edge * (float) Math.sin(xx / len * 6.2831853f - ph);
                    if (q == in) path.moveTo(xx, y);
                    else path.lineTo(xx, y);
                    if (q >= x) break;
                }
                c.drawPath(path, p);
                if (playing && isShown()) postInvalidateOnAnimation();
            }
        }
        p.setStyle(Paint.Style.FILL);
        if (s.expressive) c.drawRoundRect(x - s.px(2), mid - s.px(8 + 3 * g), x + s.px(2), mid + s.px(8 + 3 * g), s.px(2), s.px(2), p);
        else c.drawCircle(x, mid, s.px(4.5f + 2.5f * g), p);
        p.setStyle(Paint.Style.STROKE);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, frac * 100f));
        if (!enabled) return;
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        float d = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.05f : action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -0.05f : 0f;
        if (d != 0f && enabled) {
            set(frac + d);
            if (listener != null) listener.to(frac);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
