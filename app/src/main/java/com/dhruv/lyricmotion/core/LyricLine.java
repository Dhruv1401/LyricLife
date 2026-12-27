package com.dhruv.lyricmotion.core;

/** One lyric line with its words and timing. */
public final class LyricLine {
    public final String text;
    public final float start;
    /** when the line leaves the stage: the next line's start, or sooner before a long instrumental gap */
    public final float end;
    /**
     * Lead words in singing order. Backing words that overlap the lead come after it, so their
     * {@link LyricWord#start} can be earlier than that of the word before them.
     */
    public final LyricWord[] words;
    /** "en", "ja", "hi", "ko" or "other" */
    public final String lang;
    /** how many times this exact line appears in the song (chorus detection) */
    public final int repeats;
    /** romanisation or translation of this line, if the source carries one; not part of {@link #text} */
    public final String sub;
    /** backing vocals: the whole line is wrapped in (…) or marked ttm:role="x-bg" in a TTML file */
    public boolean backing;
    /** second voice of a duet (a TTML file's second singer) */
    public boolean duet;
    /** the word times come from the source; false when they are estimated from the line's length */
    public boolean wordTimed;
    /** translation of this line from the lyric source, drawn as the second line under the lyric */
    public String trans;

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
