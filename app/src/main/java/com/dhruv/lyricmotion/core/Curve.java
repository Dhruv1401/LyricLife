package com.dhruv.lyricmotion.core;

/**
 * A sampled curve (cubic Bezier or circular arc) with cumulative arc length, so a renderer
 * can draw it part-way ("growing" lines) or place evenly spaced dots along it.
 * Pure math: shared by the Android Canvas renderer and the desktop preview.
 */
public final class Curve {
    public final float[] xs;
    public final float[] ys;
    public final float[] cum;
    public final float length;

    private Curve(float[] xs, float[] ys, float[] cum, float length) {
        this.xs = xs;
        this.ys = ys;
        this.cum = cum;
        this.length = length;
    }

    public static Curve cubic(float x1, float y1, float cx1, float cy1, float cx2, float cy2, float x2, float y2) {
        int steps = 28;
        float[] xs = new float[steps + 1];
        float[] ys = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float u = 1f - t;
            float b0 = u * u * u, b1 = 3f * u * u * t, b2 = 3f * u * t * t, b3 = t * t * t;
            xs[i] = b0 * x1 + b1 * cx1 + b2 * cx2 + b3 * x2;
            ys[i] = b0 * y1 + b1 * cy1 + b2 * cy2 + b3 * y2;
        }
        return build(xs, ys);
    }

    /** A straight segment (two points). */
    public static Curve line(float x1, float y1, float x2, float y2) {
        return build(new float[]{x1, x2}, new float[]{y1, y2});
    }

    /** Circular arc: angles in degrees, y grows downward like the canvas. */
    public static Curve arc(float cx, float cy, float r, float a0Deg, float sweepDeg) {
        int steps = Math.max(14, (int) (Math.abs(sweepDeg) / 4f));
        float[] xs = new float[steps + 1];
        float[] ys = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(a0Deg + sweepDeg * i / (float) steps);
            xs[i] = cx + (float) (Math.cos(a) * r);
            ys[i] = cy + (float) (Math.sin(a) * r);
        }
        return build(xs, ys);
    }

    /** The same curve, made k times as large and moved. */
    Curve placed(float k, float dx, float dy) {
        float[] x = new float[xs.length], y = new float[ys.length];
        for (int i = 0; i < x.length; i++) {
            x[i] = xs[i] * k + dx;
            y[i] = ys[i] * k + dy;
        }
        return build(x, y);
    }

    /** The same curve with left and right exchanged on a page w wide. */
    Curve mirrored(float w) {
        float[] x = new float[xs.length];
        for (int i = 0; i < x.length; i++) x[i] = w - xs[i];
        return build(x, ys.clone());
    }

    private static Curve build(float[] xs, float[] ys) {
        float[] cum = new float[xs.length];
        for (int i = 1; i < xs.length; i++) {
            float dx = xs[i] - xs[i - 1], dy = ys[i] - ys[i - 1];
            cum[i] = cum[i - 1] + (float) Math.hypot(dx, dy);
        }
        return new Curve(xs, ys, cum, cum[cum.length - 1]);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** Index of the last vertex that lies within fraction `frac` of the curve's length. */
    public int indexAt(float frac) {
        float target = clamp01(frac) * length;
        int lo = 0, hi = cum.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (cum[mid] <= target) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** Point at fraction `frac` of the length, written into out[0], out[1]. */
    public void pointAt(float frac, float[] out) {
        float target = clamp01(frac) * length;
        int i = indexAt(frac);
        if (i >= cum.length - 1) {
            out[0] = xs[xs.length - 1];
            out[1] = ys[ys.length - 1];
            return;
        }
        float seg = cum[i + 1] - cum[i];
        float k = seg <= 1e-5f ? 0f : (target - cum[i]) / seg;
        out[0] = xs[i] + (xs[i + 1] - xs[i]) * k;
        out[1] = ys[i] + (ys[i + 1] - ys[i]) * k;
    }

    /** Number of dots of spacing `gap` (px) that fit in the first `frac` of the curve. */
    public int dotCount(float frac, float gap) {
        if (gap <= 0f) return 0;
        return (int) (clamp01(frac) * length / gap);
    }
}
