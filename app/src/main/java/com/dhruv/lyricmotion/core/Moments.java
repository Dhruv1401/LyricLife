package com.dhruv.lyricmotion.core;

/**
 * The things in a song the picture reacts to, worked out once from the lyrics: when each word
 * lands, which word carries its line, which landings are far enough apart to disturb the surface,
 * and where the song turns from one section to the next.
 *
 * The stage asks how long ago something happened instead of remembering that it did, so its
 * reactions are the same at 60 or 120 frames a second, after a seek, and in an exported picture.
 */
public final class Moments {
    /** Two flashes (colour splits, hits) are never closer than this: with at most one per bar from the beat, under 3 a second. */
    public static final float FLASH_GAP = 0.5f;
    /** Words closer together than this share one disturbance of the surface. */
    private static final float DROP_GAP = 0.55f;

    /** Every word of the song in reading order. */
    public final float[] at;
    public final int[] lineOf, wordOf;
    /** words that disturb the surface when they land */
    public final boolean[] drop;
    /** index in the arrays above of each line's first word */
    private final int[] first;
    /** per line: its hero word (-1 for a line without words), and whether that word may flash */
    private final int[] hero;
    private final boolean[] flash;
    /** per line: parity of its section, and when that section began */
    private final boolean[] odd;
    private final float[] sectionAt;

    public Moments(LyricLine[] lines) {
        int n = lines.length, words = 0;
        for (LyricLine l : lines) words += l.words.length;
        at = new float[words];
        lineOf = new int[words];
        wordOf = new int[words];
        drop = new boolean[words];
        first = new int[n + 1];
        hero = new int[n];
        flash = new boolean[n];
        odd = new boolean[n];
        sectionAt = new float[n];
        int k = 0;
        float lastDrop = -99f, lastFlash = -99f, sungTo = 0f;
        boolean side = false;
        for (int i = 0; i < n; i++) {
            LyricLine l = lines[i];
            first[i] = k;
            for (int j = 0; j < l.words.length; j++, k++) {
                at[k] = l.words[j].start;
                lineOf[k] = i;
                wordOf[k] = j;
                if (at[k] - lastDrop >= DROP_GAP) {
                    drop[k] = true;
                    lastDrop = at[k];
                }
            }
            hero[i] = -1;
            if (l.words.length > 0) {
                int[] rank = StageLayout.ranks(l);
                for (int j = 0; j < rank.length; j++) if (rank[j] == 0) hero[i] = j;
                float h = l.words[hero[i]].start;
                if (h - lastFlash >= FLASH_GAP) {
                    flash[i] = true;
                    lastFlash = h;
                }
            }
            boolean chorus = l.repeats >= 3;
            boolean turn = i > 0 && (l.start - sungTo >= 4f || chorus != lines[i - 1].repeats >= 3);
            if (turn) side = !side;
            odd[i] = side;
            sectionAt[i] = i == 0 || turn ? l.start : sectionAt[i - 1];
            for (LyricWord w : l.words) sungTo = Math.max(sungTo, w.end);
        }
        first[n] = k;
    }

    /** The word that landed last (an index into {@link #at}), or -1. `line` is the line that started last. */
    public int lastWord(float t, int line) {
        for (int i = Math.min(line, hero.length - 1); i >= Math.max(0, line - 1); i--) {
            for (int k = first[i + 1] - 1; k >= first[i]; k--) if (at[k] <= t) return k;
        }
        return -1;
    }

    /** The line's hero word, or -1. */
    public int hero(int line) {
        return line < 0 || line >= hero.length ? -1 : hero[line];
    }

    /** Seconds since the last hero word landed (large when none has). */
    public float sinceHero(float t, int line) {
        for (int i = Math.min(line, hero.length - 1); i >= Math.max(0, line - 1); i--) {
            if (hero[i] >= 0 && at[first[i] + hero[i]] <= t) return t - at[first[i] + hero[i]];
        }
        return 99f;
    }

    /** Like {@link #sinceHero}, but only for landings that may flash. */
    public float sinceFlash(float t, int line) {
        for (int i = Math.min(line, hero.length - 1); i >= Math.max(0, line - 1); i--) {
            if (flash[i] && at[first[i] + hero[i]] <= t) return t - at[first[i] + hero[i]];
        }
        return 99f;
    }

    /** 0..1: which of its two related tones a section is set in, turning over slowly as one begins. */
    public float tone(float t, int line) {
        if (line < 0 || line >= odd.length) return 0f;
        float k = Breaks.smooth((t - sectionAt[line]) / 2.4f);
        if (sectionAt[line] <= sectionAt[0]) k = 1f;
        return odd[line] ? k : 1f - k;
    }
}
