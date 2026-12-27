package com.dhruv.lyricmotion.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the titles and artists that players publish: which part is the song, which part is the singer,
 * which words are upload noise ("Official Video", "4K", "| Full Song") and which ones say that this is
 * another recording ("Live", "Slowed + Reverb"). Pure Java, so the JVM tests can pin its behaviour.
 */
public final class TextSanitizer {

    private TextSanitizer() {
    }

    // ---- recordings whose timing (or words) differ from the studio version
    public static final int LIVE = 1, REMIX = 2, ACOUSTIC = 4, NO_VOCALS = 8, SPEED = 16, COVER = 32, DEMO = 64, EXTENDED = 128, RERECORDED = 256;

    private static final int CI = Pattern.CASE_INSENSITIVE;
    private static final Object[][] VERSIONS = {
            // "(Live)", "Live at …", "Live 2019", but not the song "Live Forever"
            {LIVE, Pattern.compile("\\blive(?=\\s*($|\\||\\d|(at|in|from|on|version|session|performance|recording|video|acoustic)\\b))|\\b(unplugged|in concert|sessions?)\\b", CI)},
            {REMIX, Pattern.compile("\\b(remix|rmx|mash-?up|bootleg|flip|lo-?fi|(?<!original )mix)\\b", CI)},
            {ACOUSTIC, Pattern.compile("\\b(acoustic|unplugged|stripped|piano version|orchestral)\\b", CI)},
            {NO_VOCALS, Pattern.compile("\\b(instrumental|karaoke|backing track|minus one)\\b", CI)},
            {SPEED, Pattern.compile("\\b(sped[ -]?up|speed[ -]?up|slowed|reverb|nightcore|daycore)\\b", CI)},
            {COVER, Pattern.compile("\\bcover(ed)?\\b", CI)},
            {DEMO, Pattern.compile("\\bdemo\\b", CI)},
            {EXTENDED, Pattern.compile("\\b(extended|long version|12\"? ?(inch|mix))\\b", CI)},
            {RERECORDED, Pattern.compile("\\w's version\\b", CI)},
    };
    /** Version words that mean what they say even at the bare end of a title ("Song Slowed Reverb"). */
    private static final Pattern VERSION_TAIL = Pattern.compile(
            "[\\s+]+(remix|mash-?up|karaoke|nightcore|sped[ -]?up|slowed(?:\\s*(?:\\+|and|&|n)?\\s*reverb(?:ed)?)?|lo-?fi)\\s*$", CI);

    private static final String NOISE = "official|video|videos|lyrics?|lyrical|audio|hd|hq|4k|8k|1080p|720p|mv|m/v|music video|visuali[sz]er"
            + "|full song|full video|full audio|song|full|new|latest|with lyrics|exclusive|title track";
    /** Text that is only about the upload or the release, wherever it stands after the title. */
    private static final Pattern ASIDE = Pattern.compile("^\\s*(?:(?:" + NOISE + "|version|and|&|,|\\+|(?:19|20)\\d\\d)\\s*)+$"
            + "|\\b(remaster(ed)?|deluxe|bonus track|explicit|clean version|mono|stereo|album version|single version|original (mix|version)|radio edit|edit"
            + "|original motion picture|soundtrack|ost)\\b"
            + "|^\\s*(official|feat|ft|featuring|with|prod|from|out now)\\b", CI);
    /** In a bracket these are noise next to anything; after a dash they can be the song ("Singer - Video Games"). */
    private static final Pattern BRACKET_NOISE = Pattern.compile("\\b(official|visuali[sz]er|lyrics?|lyrical|video|4k)\\b", CI);
    private static final Pattern NOISE_TAIL = Pattern.compile("(?:\\s+(?:official|lyrical|lyrics?|music|full|hd|hq|4k|8k|new))*\\s+(?:official (?:music )?(?:video|audio)|(?:music|lyrics?|lyrical|full) (?:video|audio|song)|video song"
            + "|full song|lyrics|lyrical|visuali[sz]er|hd|hq|4k|8k)(?:\\s+(?:hd|hq|4k|8k))*\\s*$", CI);
    private static final Pattern NOISE_ONLY = Pattern.compile("^\\s*(?:(?:" + NOISE + ")\\s*)+$", CI);
    private static final Pattern NOISE_HEAD = Pattern.compile("^\\s*(?:(?:" + NOISE + ")\\s*)+:\\s*", CI);
    private static final Pattern FEAT = Pattern.compile("\\s+(feat\\.?|ft\\.?|featuring|prod\\.?(?: by)?)\\s+.*$", CI);
    private static final Pattern BRACKET = Pattern.compile("[(\\[{\uFF08\u3010]([^()\\[\\]{}\uFF08\uFF09\u3010\u3011]*)[)\\]}\uFF09\u3011]");
    private static final Pattern DASH = Pattern.compile("\\s+[-\u2013\u2014~]\\s+");
    private static final Pattern NAMES = Pattern.compile("\\s*(?:[,;/&\u3001\u00D7]|\\bfeat\\.?(?=\\s)|\\bft\\.?(?=\\s)|\\bfeaturing\\b|\\svs\\.?\\s|\\sx\\s(?!\\s*(?:feat|ft|featuring|and|with|vs)\\b|\\s*&)|\\s(?:and|with)\\s)\\s*", CI);
    private static final Pattern LABEL = Pattern.compile("\\b(t-?series|records|music (company|india|south|group|channel)|(sony|zee|aditya|lahari|think|tips|saregama|eros|times|warner|universal) ?music"
            + "|tips official|saregama|yrf|films|entertainment|productions|lyrics?|songs|hits|various artists|bollywood)\\b|^<?unknown( artist)?>?$", CI);

    // ---------------------------------------------------------------- titles

    /** What the title says about the recording: a mix of {@link #LIVE}, {@link #REMIX}... or 0. */
    public static int version(String title) {
        if (title == null) return 0;
        StringBuilder asides = new StringBuilder();
        Matcher b = BRACKET.matcher(title);
        while (b.find()) asides.append(' ').append(b.group(1)).append(" |");
        String[] parts = DASH.split(BRACKET.matcher(title).replaceAll(" "));
        for (int i = 1; i < parts.length; i++) asides.append(' ').append(parts[i]).append(" |");
        Matcher tail = VERSION_TAIL.matcher(title);
        if (tail.find()) asides.append(' ').append(tail.group(1));
        int out = 0;
        // "Live Forever" is a song, "Forever (Live)" a recording: only the asides count
        for (Object[] v : VERSIONS) if (((Pattern) v[1]).matcher(asides).find()) out |= (Integer) v[0];
        return out;
    }

    private static boolean isAside(String s) {
        return ASIDE.matcher(s).find() || versionWords(s);
    }

    private static boolean versionWords(String s) {
        for (Object[] v : VERSIONS) if (((Pattern) v[1]).matcher(s).find()) return true;
        return false;
    }

    /** The part between pipes that names the song: "Lyrical Video | Kesariya | Film" -> "Kesariya". */
    private static String songPart(String title) {
        String[] parts = title.split("\\s*(?:\\||//)\\s*");
        for (String p : parts) if (!p.trim().isEmpty() && !NOISE_ONLY.matcher(p).matches()) return p;
        return title;
    }

    /** Drop asides, credits and upload noise; keep brackets that belong to the title, without the brackets. */
    private static String cleanPart(String s) {
        StringBuffer sb = new StringBuffer();
        Matcher b = BRACKET.matcher(s);
        while (b.find()) b.appendReplacement(sb, isAside(b.group(1)) || BRACKET_NOISE.matcher(b.group(1)).find() ? " " : Matcher.quoteReplacement(" " + b.group(1) + " "));
        b.appendTail(sb);
        String t = FEAT.matcher(sb.toString()).replaceAll("");
        t = VERSION_TAIL.matcher(t).replaceAll("");
        t = NOISE_HEAD.matcher(t).replaceAll("");
        t = NOISE_TAIL.matcher(" " + t).replaceAll("");
        t = t.replaceAll("\\s+", " ").trim();
        return t.isEmpty() ? s.trim() : t;
    }

    /** The title a lyric provider most likely knows: "Kesariya (Official Video) | Full Song [4K]" -> "Kesariya". */
    public static String sanitizeTitle(String raw) {
        return readings(raw, "").get(0).title;
    }

    // ---------------------------------------------------------------- artists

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

    /** The people in an artist field, main artist first: "Pritam, Arijit Singh & X" -> three names. */
    public static List<String> artists(String artist) {
        List<String> out = new ArrayList<>();
        String clean = sanitizeArtist(artist);
        for (String s : NAMES.split(clean, -1)) {
            String t = s.replaceAll("^[\\s.(]+|[\\s)]+$", "");
            if (!t.isEmpty()) out.add(t);
        }
        if (out.isEmpty() && !clean.isEmpty()) out.add(clean);
        return out;
    }

    /** A record label or an upload channel rather than a singer, or nothing at all. */
    public static boolean isLabel(String artist) {
        return artist == null || artist.trim().isEmpty() || LABEL.matcher(artist).find();
    }

    // ---------------------------------------------------------------- the song behind a title

    /** One way to read a player's title and artist. An empty artist means "not known". */
    public static final class Reading {
        public final String title, artist;

        Reading(String title, String artist) {
            this.title = title;
            this.artist = artist;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Reading && norm(title).equals(norm(((Reading) o).title)) && norm(artist).equals(norm(((Reading) o).artist));
        }

        @Override
        public int hashCode() {
            return norm(title).hashCode() * 31 + norm(artist).hashCode();
        }
    }

    /**
     * The song and singer a title can stand for, most likely first; never empty. "Singer - Song" uploads
     * and "Song - Remastered 2011" releases look alike, so the artist field decides which side is which.
     */
    public static List<Reading> readings(String title, String artist) {
        String raw = title == null ? "" : title.trim();
        String who = isLabel(artist) ? "" : sanitizeArtist(artist);
        LinkedHashSet<Reading> out = new LinkedHashSet<>();
        String song = songPart(raw);
        Matcher dash = DASH.matcher(song);
        if (dash.find() && dash.start() > 0 && dash.end() < song.length()) {
            String left = song.substring(0, dash.start()), right = song.substring(dash.end());
            String l = cleanPart(left), r = cleanPart(right);
            String rest = BRACKET.matcher(right).replaceAll(" ");
            if (names(left, who)) out.add(new Reading(r, who));
            else if (rest.trim().isEmpty() || isAside(rest)) out.add(new Reading(l, who));
            else if (names(right, who)) out.add(new Reading(l, who));
            else {
                out.add(new Reading(l, who));
                out.add(new Reading(r, l));
            }
        } else out.add(new Reading(cleanPart(song), who));
        return new ArrayList<>(out);
    }

    /** Whether a piece of the title is just the artist's name again. */
    private static boolean names(String part, String artist) {
        String p = norm(FEAT.matcher(part).replaceAll(""));
        if (p.isEmpty() || artist.isEmpty()) return false;
        if (p.equals(norm(artist))) return true;
        for (String a : artists(artist)) if (p.equals(norm(a))) return true;
        List<String> in = artists(part);
        return in.size() > 1 && norm(in.get(0)).equals(norm(artists(artist).get(0)));
    }

    // ---------------------------------------------------------------- comparing

    /** Lower case, without Latin accents, in one Unicode form; every other script keeps its marks. */
    static String fold(String s) {
        if (s == null) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFKD);
        StringBuilder sb = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (c >= 0x0300 && c <= 0x036F) continue;
            sb.append(c);
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    /** Lower-case letters, vowel signs and digits only, for comparing two titles loosely. */
    public static String norm(String s) {
        String f = fold(s);
        StringBuilder sb = new StringBuilder(f.length());
        for (int i = 0; i < f.length(); i++) if (isWordChar(f.charAt(i))) sb.append(f.charAt(i));
        return sb.toString();
    }

    static boolean isWordChar(char c) {
        int type = Character.getType(c);
        return Character.isLetterOrDigit(c) || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK || Character.isSurrogate(c);
    }
}
