package com.dhruv.lyricmotion.core;

/**
 * Ranking for lyric candidates that arrive from several providers at once. A match we are sure of beats
 * any doubtful one, however well timed: precise timing of the wrong song is the worst answer. Among
 * equals, word-synced (TTML, yrc, enhanced LRC) beats line-synced, which beats plain text; ties go to
 * the provider the user ranked higher (lower priority number).
 */
public final class LyricsRank {
    public static final int WORD_SYNCED = 3;
    public static final int SYNCED = 2;
    public static final int PLAIN = 1;
    /** added to the tier of a confident match */
    private static final int CONFIDENT = 10;

    private LyricsRank() {
    }

    public static int tier(boolean synced, boolean wordTimed) {
        if (synced && wordTimed) return WORD_SYNCED;
        if (synced) return SYNCED;
        return PLAIN;
    }

    /** One number to compare candidates by; higher is better, 0 means no lyrics. */
    public static int rank(int tier, boolean confident) {
        return tier <= 0 ? 0 : tier + (confident ? CONFIDENT : 0);
    }

    /** Nothing a provider could still send would be worth replacing this with. */
    public static boolean isBest(int rank) {
        return rank >= CONFIDENT + WORD_SYNCED;
    }

    /** Good enough to show without waiting for the others. */
    public static boolean isGood(int rank) {
        return rank >= CONFIDENT + SYNCED;
    }

    /**
     * @param ranks    one per candidate ({@link #tier} or {@link #rank}); 0 = no result
     * @param priority provider order, lower = preferred
     * @return the index of the winning candidate, or -1 when none has a result
     */
    public static int pick(int[] ranks, int[] priority) {
        int best = -1;
        for (int i = 0; i < ranks.length; i++) {
            if (ranks[i] > 0 && (best < 0 || ranks[i] > ranks[best] || (ranks[i] == ranks[best] && priority[i] < priority[best]))) best = i;
        }
        return best;
    }
}
