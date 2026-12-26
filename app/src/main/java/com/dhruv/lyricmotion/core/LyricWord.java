package com.dhruv.lyricmotion.core;

/** One sung word (or phrase) with its own timing. Times are seconds from the start of the song. */
public final class LyricWord {
    public final String text;
    public final float start;
    public final float end;
    /** inside parentheses, e.g. backing vocals */
    public boolean backing;
    /** held noticeably longer than the line's average word */
    public boolean emphasis;

    public LyricWord(String text, float start, float end) {
        this.text = text;
        this.start = start;
        this.end = end;
    }
}
