package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

/**
 * The slider. It sticks lightly to its default, ticks when it crosses it, waits to see that a
 * drag is horizontal before taking the touch from the list, and can be moved by TalkBack and the
 * arrow keys.
 */
public final class Dial extends View {
    public interface OnMove {
        /** done is true once, when the finger lifts */
        void at(float value, boolean done);
    }

    private final Skin s;
    private final float min, max, def;
    private final OnMove listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Spring grip;
    private float value, grab;
    private boolean dragging, atDefault;
    private float downX, downY;
    private final int slop;

    public Dial(Skin skin, Context c, float min, float max, float def, float value, OnMove l) {
        super(c);
        s = skin;
        this.min = min;
        this.max = max;
        this.def = def;
        this.value = clamp(value);
        listener = l;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        atDefault = Math.abs(this.value - def) < 1e-4f;
        grip = new Spring(0f, Spring.FAST, new Spring.Sink() {
            @Override
            public void at(float v) {
                grab = v;
                invalidate();
            }
        });
        setFocusable(true);
    }

    public float value() {
        return value;
    }

    public void set(float v) {
        value = clamp(v);
        atDefault = Math.abs(value - def) < 1e-4f;
        invalidate();
    }

    private float clamp(float v) {
        return Math.max(min, Math.min(max, v));
    }

    private float inset() {
        return s.px(s.expressive ? 2f : 8f);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), s.dp(48));
    }

    private void move(float x, boolean done) {
        float in = inset(), f = (x - in) / Math.max(1f, getWidth() - 2f * in);
        float v = clamp(min + (max - min) * f);
        boolean near = Math.abs(v - def) < 0.022f * (max - min);
        if (near) v = def;
        if (near && !atDefault) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        atDefault = near;
        value = v;
        invalidate();
        listener.at(value, done);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                grip.to(1f);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getX() - downX) > slop && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY)) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) move(e.getX(), false);
                return true;
            case MotionEvent.ACTION_UP:
                // a plain tap also sets the value, but a scroll that ended here must not
                if (dragging || Math.abs(e.getY() - downY) < slop) move(e.getX(), true);
                release();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) listener.at(value, true);
                release();
                return true;
            default:
                return true;
        }
    }

    private void release() {
        dragging = false;
        grip.to(0f);
        getParent().requestDisallowInterceptTouchEvent(false);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), mid = getHeight() / 2f, in = inset(), span = w - 2f * in;
        float x = in + span * (value - min) / (max - min), dx = in + span * (def - min) / (max - min);
        float k = Math.max(0f, Math.min(1.2f, grab));
        p.setStyle(Paint.Style.FILL);
        if (s.expressive) {
            float th = s.px(8f), gap = s.px(5f), hw = s.px(2f) - s.px(0.6f) * k, hh = s.px(17f) + s.px(3f) * k, small = s.px(2f);
            segment(c, 0f, x - gap - hw, mid, th, th, small, s.accent);
            segment(c, x + gap + hw, w, mid, th, small, th, s.track);
            if (Math.abs(dx - x) > gap + s.px(5f)) {
                p.setColor(dx < x ? s.onAccent : s.accent);
                c.drawCircle(dx, mid, s.px(2f), p);
            }
            r.set(x - hw, mid - hh, x + hw, mid + hh);
            p.setColor(s.accent);
            c.drawRoundRect(r, hw, hw, p);
        } else {
            float th = s.px(1.5f);
            r.set(in, mid - th, w - in, mid + th);
            p.setColor(s.track);
            c.drawRoundRect(r, th, th, p);
            p.setColor(s.faint);
            c.drawRect(dx - s.px(0.75f), mid - s.px(5f), dx + s.px(0.75f), mid + s.px(5f), p);
            r.set(Math.min(dx, x), mid - th, Math.max(dx, x), mid + th);
            p.setColor(s.accent);
            c.drawRoundRect(r, th, th, p);
            float rad = s.px(7f) + s.px(2f) * k;
            p.setColor(s.bg);
            c.drawCircle(x, mid, rad + s.px(2f), p);
            p.setColor(s.accent);
            c.drawCircle(x, mid, rad, p);
        }
    }

    private void segment(Canvas c, float l, float rr, float mid, float th, float rl, float rrr, int color) {
        if (rr - l < 1f) return;
        p.setColor(color);
        r.set(l, mid - th, rr, mid + th);
        float big = Math.min(Math.max(rl, rrr), (rr - l));
        c.save();
        c.clipRect(r);
        // two overlapping round rects give one side big corners and the other small ones
        c.drawRoundRect(rl > rrr ? l : l - big * 2f, mid - th, rl > rrr ? rr + big * 2f : rr, mid + th, big, big, p);
        c.restore();
    }

    // ---- accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, min, max, value));
        if (value < max) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (value > min) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        float step = (max - min) / 20f;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return nudge(step);
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return nudge(-step);
        if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && args != null) {
            set(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value));
            listener.at(value, true);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    private boolean nudge(float d) {
        set(value + d);
        listener.at(value, true);
        return true;
    }

    @Override
    public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return nudge((max - min) / 20f);
        if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return nudge(-(max - min) / 20f);
        return super.onKeyDown(code, e);
    }
}
