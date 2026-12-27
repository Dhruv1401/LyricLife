package com.dhruv.lyricmotion.core;

/**
 * A flat thing turned in space and seen from a distance, as the nine values of a perspective
 * matrix. The distance is given in the caller's own pixels, so a tilt looks the same on every
 * screen (the framework's Camera stands at a fixed number of pixels and does not).
 */
public final class Turn {
    private Turn() {
    }

    /**
     * @param xDeg     nods: the top goes away
     * @param yDeg     shakes: the right side goes away
     * @param cx,cy    the point it turns about
     * @param scale    size on top of the turn
     * @param distance how far the eye is; about the width of the screen gives a natural look
     * @param out      nine values, row by row
     */
    public static void matrix(float xDeg, float yDeg, float cx, float cy, float scale, float distance, float[] out) {
        double a = Math.toRadians(xDeg), b = Math.toRadians(yDeg);
        double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(b), cb = Math.cos(b);
        // turn about x, then about y; the third row is depth over distance
        double m00 = cb * scale, m01 = -sa * sb * scale, m10 = 0, m11 = ca * scale;
        double p0 = sb / distance, p1 = -sa * cb / distance;
        // move the centre to the origin, turn, and move it back
        double w = 1 - p0 * cx - p1 * cy;
        out[0] = (float) (m00 + cx * p0);
        out[1] = (float) (m01 + cx * p1);
        out[2] = (float) (-(m00 * cx + m01 * cy) + cx * w);
        out[3] = (float) (m10 + cy * p0);
        out[4] = (float) (m11 + cy * p1);
        out[5] = (float) (-(m10 * cx + m11 * cy) + cy * w);
        out[6] = (float) p0;
        out[7] = (float) p1;
        out[8] = (float) w;
    }
}
