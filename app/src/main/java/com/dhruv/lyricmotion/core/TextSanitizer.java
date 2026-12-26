package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Cleans the noise that streaming titles carry before they are sent to a lyric provider:
 * "(Official Video)", "[4K]", "| Full Song", "feat. X", "- Topic", "VEVO", "Lyrics", "Audio"...
 * Pure Java, so the JVM tests can pin its behaviour.
 */
public final class TextSanitizer {

    private TextSanitizer() {
    }

    private static final String NOISE_WORDS =
            "(?i)\\b(official|video|lyrics|lyrical|audio|hd|hq|4k|8k|mv|m\\/v|visualizer|visualiser|remastered|remaster|slowed|reverb|sped\\s*up|nightcore|full\\s*song|full\\s*video)\\b";

    /** The title a lyric provider most likely knows: "Kesariya (Official Video) | Full Song [4K]" -> "Kesariya". */
    public static String sanitizeTitle(String raw) {
        if (raw == null) return "";
        String s = raw;
        int pipe = s.indexOf('|');
        if (pipe > 0) s = s.substring(0, pipe);
        s = s.replaceAll("\\([^)]*\\)", " ").replaceAll("\\[[^]]*\\]", " ").replaceAll("\\{[^}]*\\}", " ");
        s = s.replaceAll("(?i)\\s+(feat\\.?|ft\\.?|featuring|prod\\.?)\\s+.*$", " ");
        int dash = s.indexOf(" - ");
        if (dash > 0) s = s.substring(0, dash);
        s = s.replaceAll(NOISE_WORDS, " ");
        s = s.replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? raw.trim() : s;
    }

    /** The artist without channel noise: "Arijit Singh - Topic" -> "Arijit Singh", "X VEVO" -> "X". */
    public static String sanitizeArtist(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        s = s.replaceAll("(?i)\\s*-\\s*topic\\s*$", "");
        s = s.replaceAll("(?i)\\s*vevo\\s*$", "");
        s = s.replaceAll("(?i)\\s*-\\s*(official|channel|music)\\s*$", "");
        s = s.replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? raw.trim() : s;
    }

    /** Spellings of the title to try, most likely first (at most three). */
    public static String[] titleVariants(String title) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String base = title == null ? "" : title.trim();
        if (base.isEmpty()) return new String[]{""};
        String clean = sanitizeTitle(base);
        if (!clean.isEmpty()) out.add(clean);
        String noBrackets = base.replaceAll("\\([^)]*\\)", " ").replaceAll("\\[[^]]*\\]", " ").replaceAll("\\s+", " ").trim();
        if (noBrackets.length() >= 2) out.add(noBrackets);
        out.add(base);
        List<String> list = new ArrayList<>();
        for (String s : out) {
            if (s.length() >= 2) list.add(s);
            if (list.size() >= 3) break;
        }
        return list.toArray(new String[0]);
    }

    /** Spellings of the artist to try: full, cleaned, first of a list, and "" as a last resort. */
    public static String[] artistVariants(String artist) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String base = artist == null ? "" : artist.trim();
        String clean = sanitizeArtist(base);
        if (!clean.isEmpty()) out.add(clean);
        if (!base.isEmpty()) {
            out.add(base);
            String first = clean.split("(?i)\\s*(?:,|&|/|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bx\\b|\\band\\b)\\s*")[0].trim();
            if (first.length() >= 2) out.add(first);
        }
        out.add("");
        List<String> list = new ArrayList<>(out);
        if (list.size() > 3) list = list.subList(0, 3);
        return list.toArray(new String[0]);
    }

    /** Lower-case letters and digits only, for comparing two titles loosely. */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }
}
