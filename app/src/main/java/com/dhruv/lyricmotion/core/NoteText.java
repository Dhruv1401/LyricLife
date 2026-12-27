package com.dhruv.lyricmotion.core;

/** The wording of the notification line. Pure strings, so the edge cases are checked on the JVM. */
public final class NoteText {
    /** How long a dismissed notification stays quiet. */
    public static final long SNOOZE_MS = 2L * 3600L * 1000L;

    private NoteText() {
    }

    /** When a snooze that starts now ends. */
    public static long snoozeUntil(long nowMs) {
        return nowMs + SNOOZE_MS;
    }

    /** True while a snooze is still running. */
    public static boolean snoozed(long untilMs, long nowMs) {
        return untilMs > nowMs;
    }

    /** "Title — Artist", or whichever part there is; never null. */
    public static String title(String title, String artist) {
        String t = title == null ? "" : title.trim();
        String a = artist == null ? "" : artist.trim();
        if (t.isEmpty()) return a;
        if (a.isEmpty()) return t;
        return t + " \u2014 " + a;
    }

    /**
     * The body: the line, and its translation on a second row when there is one. Null and blank
     * become "", so an empty line never puts the word "null" in the shade.
     */
    public static String body(String line, String trans) {
        String l = line == null ? "" : line.trim();
        String t = trans == null ? "" : trans.trim();
        if (t.isEmpty() || t.equalsIgnoreCase(l)) return l;
        if (l.isEmpty()) return t;
        return l + "\n" + t;
    }
}
