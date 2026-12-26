package com.dhruv.lyricmotion.core;

/**
 * Ranking for lyric candidates that arrive from several providers at once: word-synced (yrc /
 * enhanced LRC) beats line-synced, which beats plain text; ties go to the provider the user
 * ranked higher (lower priority number).
 */
public final class LyricsRank {
    public static final int WORD_SYNCED = 3;
    public static final int SYNCED = 2;
    public static final int PLAIN = 1;

    private LyricsRank() {
    }

    public static int tier(boolean synced, boolean wordTimed) {
        if (synced && wordTimed) return WORD_SYNCED;
        if (synced) return SYNCED;
        return PLAIN;
    }

    /**
     * @param tiers    one per candidate ({@link #tier}); 0 = no result
     * @param priority provider order, lower = preferred
     * @return the index of the winning candidate, or -1 when none has a result
     */
    public static int pick(int[] tiers, int[] priority) {
        int best = -1;
        for (int i = 0; i < tiers.length; i++) {
            if (tiers[i] <= 0) continue;
            if (best < 0) {
                best = i;
                continue;
            }
            if (tiers[i] > tiers[best] || (tiers[i] == tiers[best] && priority[i] < priority[best])) best = i;
        }
        return best;
    }
}
