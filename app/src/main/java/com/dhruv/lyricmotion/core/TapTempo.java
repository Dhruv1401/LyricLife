package com.dhruv.lyricmotion.core;

import java.util.Arrays;

/**
 * Turns taps along with the music into a beat: the straight line through all of them, so one early
 * or late finger hardly matters. A missed tap is noticed and counted; a long pause starts again.
 */
public final class TapTempo {
    private static final int MAX = 64, NEEDED = 4;
    private static final double PAUSE = 2.5, SHORTEST = 0.24;       // 250 BPM
    private final double[] at = new double[MAX];
    private int n;

    public void reset() {
        n = 0;
    }

    public int count() {
        return n;
    }

    /** @param songSec position in the song when the finger landed */
    public void tap(double songSec) {
        if (n > 0) {
            double gap = songSec - at[n - 1];
            if (gap > PAUSE || gap < 0) n = 0;
            else if (gap < SHORTEST) return;            // a bounce, not a beat
        }
        if (n == MAX) System.arraycopy(at, 1, at, 0, --n);
        at[n++] = songSec;
    }

    /** The beat so far, or NONE before the fourth tap. */
    public BeatGrid grid() {
        if (n < NEEDED) return BeatGrid.NONE;
        double[] gaps = new double[n - 1];
        for (int i = 1; i < n; i++) gaps[i - 1] = at[i] - at[i - 1];
        Arrays.sort(gaps);
        double beat = gaps[gaps.length / 2];
        // number every tap by the beat it belongs to, then fit time = a + b * number
        double sx = 0, sy = 0, sxx = 0, sxy = 0, k = 0;
        for (int i = 0; i < n; i++) {
            if (i > 0) k += Math.max(1, Math.round((at[i] - at[i - 1]) / beat));
            double y = at[i] - at[0];
            sx += k;
            sy += y;
            sxx += k * k;
            sxy += k * y;
        }
        double b = (n * sxy - sx * sy) / (n * sxx - sx * sx), a = (sy - b * sx) / n;
        return b <= 0 ? BeatGrid.NONE : new BeatGrid((float) (60.0 / b), (float) (at[0] + a), 1f, BeatGrid.SRC_TAP);
    }
}
