package com.dhruv.lyricmotion.core;

/**
 * Measures text width in pixels for a given font size. `role` picks the typeface of the song's
 * vibe: 0 = display face (big words), 1 = text face (small words).
 */
public interface TextMeasurer {
    float width(String text, float sizePx);

    default float width(String text, float sizePx, int role) {
        return width(text, sizePx);
    }
}
