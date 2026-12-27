package com.dhruv.lyricmotion.core;

/**
 * A sleep timer: a number of minutes from now, or the end of the song that is playing. Pure logic,
 * so the arithmetic and the wording are checked on a desktop JVM. Time is wall clock milliseconds.
 */
public final class SleepTimer {
    public static final int OFF = 0;
    /** the minute choices the sheet offers, in order */
    public static final int[] MINUTES = {15, 30, 45, 60};

    private long deadlineMs;      // 0 = no minute timer
    private boolean atSongEnd;

    public void off() {
        deadlineMs = 0;
        atSongEnd = false;
    }

    /** Sleep after this many minutes from now. Zero or less is the same as {@link #off()}. */
    public void minutes(int minutes, long nowMs) {
        if (minutes <= 0) {
            off();
            return;
        }
        deadlineMs = nowMs + minutes * 60000L;
        atSongEnd = false;
    }

    /** Sleep at the time already worked out, e.g. one restored from the settings. */
    public void until(long deadline) {
        deadlineMs = deadline;
        atSongEnd = false;
    }

    public void atSongEnd() {
        deadlineMs = 0;
        atSongEnd = true;
    }

    public boolean on() {
        return deadlineMs > 0 || atSongEnd;
    }

    public boolean isAtSongEnd() {
        return atSongEnd;
    }

    public long deadlineMs() {
        return deadlineMs;
    }

    /** Milliseconds left, 0 when it is due, -1 when there is no minute timer. */
    public long leftMs(long nowMs) {
        return deadlineMs > 0 ? Math.max(0, deadlineMs - nowMs) : -1;
    }

    public boolean due(long nowMs) {
        return deadlineMs > 0 && nowMs >= deadlineMs;
    }

    /** What the settings row says: "Off", "End of song", "30 min", "12 min" (rounded up). */
    public String label(long nowMs) {
        if (atSongEnd) return "End of song";
        if (deadlineMs <= 0) return "Off";
        long left = leftMs(nowMs);
        if (left <= 0) return "Now";
        return ((left + 59999) / 60000) + " min";
    }

    public static String optionLabel(int minutes) {
        return minutes <= 0 ? "Off" : minutes + " min";
    }
}
