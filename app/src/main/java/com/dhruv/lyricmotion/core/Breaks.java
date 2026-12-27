package com.dhruv.lyricmotion.core;

/**
 * The parts of a song where nobody sings: the intro, the solos, the end. A line that has been
 * sung does not sit frozen until the next one; it is held a moment, lets go, and the stage goes
 * quiet until just before the voice returns.
 *
 * Everything here is a function of song time alone, so seeking into the middle of a solo, or
 * exporting it, shows the same picture as playing through it.
 */
public final class Breaks {
    /** Seconds without singing that count as a break. */
    public static final float MIN = 6f;
    /** How long the last line is still held after its last word. */
    public static final float HOLD = 1.1f;
    /** How long the line takes to loosen and leave. */
    public static final float LEAVE = 2.2f;
    /** The breath before the next line. */
    public static final float BREATH = 1.0f;
    /** The quiet clears the stage in this many seconds, ending as the next line starts. */
    public static final float CLEAR = 0.55f;

    /** What the stage should be doing at one moment. */
    public static final class State {
        /** in the quiet part of a break (the line may still be leaving) */
        public boolean on;
        /** 0..1: how far the last line has let go; 1 = gone. Always 0 outside a break. */
        public float leave;
        /** 0..1: presence of whatever fills the quiet */
        public float show;
        /** 0..1: how much of the break has passed, reaching 1 as the next line starts */
        public float fill;
        /** 0..1: the anticipation in the last second before the next line */
        public float breath;
        /** seconds since the last line let go */
        public float age;
        /** false at the end of the song, where there is no next line to count toward */
        public boolean next;
    }

    /** Per line: when its singing stops, and when singing resumes (infinity after the last line). */
    private final float[] sung, resume;
    private final float first;

    public Breaks(LyricLine[] lines) {
        int n = lines == null ? 0 : lines.length;
        sung = new float[n];
        resume = new float[n];
        first = n == 0 ? Float.POSITIVE_INFINITY : lines[0].start;
        for (int i = 0; i < n; i++) {
            float end = lines[i].start;
            for (LyricWord w : lines[i].words) end = Math.max(end, w.end);
            resume[i] = i + 1 < n ? lines[i + 1].start : Float.POSITIVE_INFINITY;
            sung[i] = Math.min(end, resume[i]);
        }
    }

    /** When the last word of line i has been sung. */
    public float sungEnd(int i) {
        return sung[i];
    }

    /** @param line the line that started last, or -1 before the first one */
    public void at(float t, int line, State out) {
        boolean intro = line < 0;
        float stop = intro ? 0f : line < sung.length ? sung[line] : Float.POSITIVE_INFINITY;
        float back = intro ? first : line < sung.length ? resume[line] : Float.POSITIVE_INFINITY;
        out.next = !Float.isInfinite(back);
        float from = intro ? 0f : stop + HOLD;
        out.on = back - stop >= MIN && t >= from && !Float.isInfinite(stop) && (out.next || !intro);
        out.age = out.on ? t - from : 0f;
        out.breath = out.on && out.next ? clamp01((t - (back - BREATH)) / BREATH) : 0f;
        out.fill = out.on && out.next ? clamp01((t - from) / Math.max(0.1f, back - from)) : 0f;
        out.leave = out.on && !intro ? clamp01(out.age / LEAVE) : 0f;
        if (!out.on) {
            out.show = 0f;
            return;
        }
        float in = smooth((out.age - (intro ? 0.3f : 0.9f)) / 1.3f);
        out.show = in * (1f - clearing(t, back));
    }

    /** 0..1: how far the stage has been cleared for a line that starts at `start`. */
    public static float clearing(float t, float start) {
        return smooth((t - (start - CLEAR)) / CLEAR);
    }

    /** Swell and drop of the last second: up to 1 while the quiet is still whole, back to 0 as the line lands. */
    public static float gather(float breath) {
        float top = 1f - CLEAR / BREATH;
        return breath <= top ? smooth(breath / top) : 1f - smooth((breath - top) / (1f - top));
    }

    public static float smooth(float v) {
        float x = clamp01(v);
        return x * x * (3f - 2f * x);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
