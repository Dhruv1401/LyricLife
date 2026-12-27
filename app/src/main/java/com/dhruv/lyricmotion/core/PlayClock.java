package com.dhruv.lyricmotion.core;

/**
 * Song position between the player's reports. A player says "at 63.2 s, speed 1" when it starts, pauses or
 * seeks and is silent in between, so the position is extrapolated from the last report. Players also
 * repeat themselves with slightly different numbers; such small corrections are eased in, so lyrics never
 * step back or stutter, while a real seek is followed at once.
 *
 * Times are elapsedRealtime milliseconds, passed in, which keeps this testable without a device. Not
 * thread-safe: call it from one thread.
 */
public final class PlayClock {
    /** A correction up to this is eased; a larger one is a seek. */
    private static final float EASE_MS = 250f;
    /** Corrections run at this share of playing speed, so the clock slows down or hurries but never turns. */
    private static final float EASE_RATE = 0.10f;

    private double basePos;          // position reported…
    private long baseAt;             // …for this moment
    private float speed;             // 0 while paused
    private double error;            // shown minus reported, still to be eased away
    private long errorAt;
    private long durationMs;
    private boolean known;

    /** Song length for clamping, 0 if unknown. */
    public void setDuration(long ms) {
        durationMs = Math.max(0, ms);
    }

    /** Nothing is playing: back to zero until the next report. */
    public void reset() {
        known = false;
        speed = 0f;
        basePos = 0;
        error = 0;
    }

    /**
     * A report from the player.
     *
     * @param posMs position it gave
     * @param atMs  moment that position belongs to; 0 when the player did not say (then: now)
     * @param speed playing speed, 0 when it is not advancing
     * @param now   the current moment
     * @param jump  follow at once whatever the difference (a seek, another song)
     */
    public void report(long posMs, long atMs, float speed, long now, boolean jump) {
        double shown = position(now);
        long at = atMs <= 0 || atMs > now ? now : atMs;
        boolean first = !known;
        known = true;
        basePos = Math.max(0, posMs);
        baseAt = at;
        this.speed = Float.isNaN(speed) || Math.abs(speed) > 16f ? 1f : speed;
        error = 0;
        errorAt = now;
        double off = shown - position(now);
        if (!first && !jump && Math.abs(off) <= EASE_MS) error = off;
    }

    /** The user dragged the progress bar: move now, the player's own report follows. */
    public void seek(long posMs, long now) {
        report(posMs, now, speed, now, true);
    }

    public boolean moving() {
        return speed != 0f;
    }

    /** Position in milliseconds. */
    public double position(long now) {
        if (!known) return 0;
        double p = basePos + (now - baseAt) * (double) speed;
        if (error != 0 && speed != 0f) {
            // while paused the error stays: creeping text on a still picture would be seen
            double left = Math.abs(error) - (now - errorAt) * EASE_RATE * Math.abs(speed);
            if (left > 0) p += Math.signum(error) * left;
        } else p += error;
        if (durationMs > 0) p = Math.min(p, durationMs);
        return Math.max(0, p);
    }
}
