package com.dhruv.lyricmotion.core;

/** One sung word (or phrase) with its own timing. Times are seconds from the start of the song. */
public final class LyricWord {
    public final String text;
    public final float start;
    public final float end;
    /**
     * The pieces the source timed inside this word ("beau", "ti", "ful"), or null when it was timed as
     * a whole. Joined in order they spell {@link #text} exactly.
     */
    public final String[] sylText;
    /** When each piece of {@link #sylText} is sung; same length, never decreasing. Null with it. */
    public final float[] sylStart;
    /** sung by the backing voice: inside parentheses, or marked x-bg in a TTML file */
    public boolean backing;
    /** what the word does while it is sung, see WordActs */
    int act;
    /** held noticeably longer than the line's average word */
    public boolean emphasis;

    public LyricWord(String text, float start, float end) {
        this(text, start, end, null, null);
    }

    public LyricWord(String text, float start, float end, String[] sylText, float[] sylStart) {
        this.text = text;
        this.start = start;
        this.end = end;
        boolean split = sylText != null && sylStart != null && sylText.length == sylStart.length && sylText.length > 1;
        this.sylText = split ? sylText : null;
        this.sylStart = split ? sylStart : null;
    }
}
