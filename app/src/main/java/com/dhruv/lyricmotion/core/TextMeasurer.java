package com.dhruv.lyricmotion.core;

/**
 * Measures type for the layouts. `role` picks the typeface of the song's vibe: 0 = display face
 * (big words), 1 = text face (small words), 2 = message face, 3 = serif, 4 = serif italic.
 *
 * Width alone cannot set two sizes on one baseline or centre a bar on capitals, so a renderer
 * should also report where its baseline sits and how much ink a word has. The defaults are the
 * averages of the bundled faces; they keep a layout usable, not optically exact.
 */
public interface TextMeasurer {
    float width(String text, float sizePx);

    default float width(String text, float sizePx, int role) {
        return width(text, sizePx);
    }

    /** How far below the centre of a box the renderer puts the baseline, in em. */
    default float baseline(int role) {
        return 0.35f;
    }

    /**
     * The ink of a text in em: out[0] = height above the baseline, out[1] = depth below it,
     * out[2] = empty space before the first glyph's ink, out[3] = empty space after the last.
     */
    default void ink(String text, int role, float[] out) {
        out[0] = 0.72f;
        out[1] = 0f;
        for (int i = 0; i < text.length(); i++) if ("gjpqy,;".indexOf(text.charAt(i)) >= 0) out[1] = 0.21f;
        out[2] = 0f;
        out[3] = 0f;
    }
}
