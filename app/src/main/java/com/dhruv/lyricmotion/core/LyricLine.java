package com.dhruv.lyricmotion.core;

/** One lyric line with its words and timing. */
public final class LyricLine {
    public final String text;
    public final float start;
    public final float end;
    public final LyricWord[] words;
    /** "en", "ja", "hi", "ko" or "other" */
    public final String lang;
    /** how many times this exact line appears in the song (chorus detection) */
    public final int repeats;
    /** translation / romanization sharing the same timestamp, if any */
    public final String sub;
    /** backing vocals: the line is wrapped in (…) or marked ttm:role="x-bg" in a TTML file */
    public boolean backing;
    /** second voice of a duet (TTML ttm:agent="v2") */
    public boolean duet;

    public LyricLine(String text, float start, float end, LyricWord[] words, String lang, int repeats, String sub) {
        this.text = text;
        this.start = start;
        this.end = end;
        this.words = words;
        this.lang = lang;
        this.repeats = repeats;
        this.sub = sub;
    }
}
