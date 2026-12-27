package com.dhruv.lyricmotion.core;

/**
 * A beat, expressed in song time: beat k lands at anchorSec + k * 60 / bpm.
 *
 * Every tempo source (tapped by the user, tracked from the audio, read from the lyric timing)
 * produces the same small object, so the stage never has to know where a beat came from.
 * confidence says how far to trust it: 0 means "no beat is known" and nothing may pulse on it.
 * A missing beat is always better than a wrong one.
 */
public final class BeatGrid {
    public static final BeatGrid NONE = new BeatGrid(0f, 0f, 0f, 0);

    /** Where the grid came from, best first when two are available. */
    public static final int SRC_NONE = 0, SRC_LYRICS = 1, SRC_AUDIO = 2, SRC_TAP = 3;

    public final float bpm;
    public final float anchorSec;
    /** 0..1; the stage scales every beat reaction by it */
    public final float confidence;
    public final int source;

    public BeatGrid(float bpm, float anchorSec, float confidence, int source) {
        this.bpm = bpm;
        this.anchorSec = anchorSec;
        this.confidence = confidence < 0f ? 0f : Math.min(1f, confidence);
        this.source = source;
    }

    public boolean known() {
        return bpm > 0f && confidence > 0.05f;
    }

    /** Beats since the anchor (fractional, can be negative before it). */
    public double beats(float songSec) {
        return bpm <= 0f ? 0.0 : (double) (songSec - anchorSec) * bpm / 60.0;
    }

    /** 0 on the beat, rising to 1 just before the next one. */
    public float phase(float songSec) {
        if (bpm <= 0f) return 0f;
        double b = beats(songSec);
        return (float) (b - Math.floor(b));
    }

    /** Index of the beat last passed; compare between frames to catch a beat landing. */
    public long index(float songSec) {
        return (long) Math.floor(beats(songSec));
    }
}
