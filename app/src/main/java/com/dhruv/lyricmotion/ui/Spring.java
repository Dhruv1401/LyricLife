package com.dhruv.lyricmotion.ui;

import android.animation.ValueAnimator;
import android.view.Choreographer;

/**
 * One value on a damped spring. Unlike a timed animation it can be retargeted at any moment and
 * keeps its speed, which is what makes a control feel like it is being pushed rather than played.
 *
 * The presets are Material 3's published spatial and effects springs: spatial ones move things
 * and may overshoot a little, effects ones fade and recolour and never do.
 */
public final class Spring implements Choreographer.FrameCallback {
    public interface Sink {
        void at(float v);
    }

    public static final float[] FAST = {1400f, 0.90f}, NORMAL = {700f, 0.90f}, SLOW = {300f, 0.90f};
    /** For the moments that should be noticed: a tab landing, play turning into pause. */
    public static final float[] LIVELY = {520f, 0.62f};
    public static final float[] FADE = {1600f, 1f};

    private final Sink sink;
    private float x, v, target, k, damping;
    private boolean running;
    private long last;

    public Spring(float start, float[] preset, Sink sink) {
        x = start;
        target = start;
        k = preset[0];
        damping = preset[1];
        this.sink = sink;
    }

    public Spring preset(float[] p) {
        k = p[0];
        damping = p[1];
        return this;
    }

    public float value() {
        return x;
    }

    public float target() {
        return target;
    }

    /** Jump without moving. */
    public void snap(float to) {
        target = to;
        x = to;
        v = 0f;
        stop();
        sink.at(x);
    }

    public void to(float to) {
        target = to;
        if (!ValueAnimator.areAnimatorsEnabled()) {     // the user turned animations off
            snap(to);
            return;
        }
        if (running) return;
        running = true;
        last = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** Adds speed, in units per second: a nudge that swings and settles. */
    public void kick(float speed) {
        v += speed;
        to(target);
    }

    public void stop() {
        if (running) Choreographer.getInstance().removeFrameCallback(this);
        running = false;
    }

    @Override
    public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0L ? 1f / 60f : Math.min(0.064f, (now - last) / 1e9f);
        last = now;
        // small fixed steps keep a stiff spring stable at any refresh rate
        float c = 2f * damping * (float) Math.sqrt(k);
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            v += ((target - x) * k - v * c) * h;
            x += v * h;
        }
        float scale = Math.max(1f, Math.abs(target));
        if (Math.abs(target - x) < 0.0008f * scale && Math.abs(v) < 0.02f * scale) {
            x = target;
            v = 0f;
            running = false;
        }
        sink.at(x);
        if (running) Choreographer.getInstance().postFrameCallback(this);
    }
}
