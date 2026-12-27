package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Decides whether a provider's record is the song that is playing. Confident karaoke of the wrong song
 * is worse than no lyrics, so title and artist must both agree, and the times are only trusted when the
 * recording is the same length.
 */
public final class LyricMatch {
    private LyricMatch() {
    }

    /** Not this song. */
    public static final int REJECT = 0;
    /** The same song in another recording: its words fit, its times do not. */
    public static final int WORDS_ONLY = 1;
    /** The same recording. */
    public static final int FULL = 2;

    /** From this score on, a match needs no second opinion. */
    public static final float CONFIDENT = 0.85f;

    /** Two recordings this close in length are the same one. LRCLIB itself matches within 2 s. */
    private static final double SAME_LENGTH = 2.5, NEAR_LENGTH = 3.5, OTHER_VERSION = 90;

    public static final class Score {
        public final int use;
        /** 0..1 */
        public final float value;

        Score(int use, float value) {
            this.use = use;
            this.value = value;
        }

        public boolean confident() {
            return use == FULL && value >= CONFIDENT;
        }
    }

    static final Score NO = new Score(REJECT, 0f);

    /** The track being looked up, with everything worth computing once. */
    public static final class Song {
        public final String title, artist, album;
        /** seconds, or 0 when the player has not said */
        public final double durationSec;
        public final List<TextSanitizer.Reading> readings;
        final int version;
        private final String rawNorm;
        private final List<Name[]> readingNames = new ArrayList<>();
        private final List<Name> readingTitles = new ArrayList<>();

        public Song(String title, String artist, String album, double durationSec) {
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.durationSec = durationSec > 0 ? durationSec : 0;
            readings = TextSanitizer.readings(this.title, this.artist);
            version = TextSanitizer.version(this.title);
            rawNorm = TextSanitizer.norm(this.title);
            for (TextSanitizer.Reading r : readings) {
                readingTitles.add(new Name(r.title));
                readingNames.add(names(r.artist));
            }
        }
    }

    /** A title or a person's name in the forms the comparison needs. */
    static final class Name {
        final String joined, spelling, skeleton;
        final Set<String> tokens = new HashSet<>();
        final boolean indic, latin;

        Name(String s) {
            String f = TextSanitizer.fold(s).replace("\u2019", "").replace("'", "");
            StringBuilder all = new StringBuilder(), tok = new StringBuilder(), roman = new StringBuilder();
            boolean lat = false;
            for (int i = 0; i <= f.length(); i++) {
                char c = i < f.length() ? f.charAt(i) : ' ';
                if (i < f.length() && TextSanitizer.isWordChar(c)) {
                    tok.append(c);
                    lat |= c >= 'a' && c <= 'z';
                } else if (tok.length() > 0) {
                    String t = tok.toString();
                    tok.setLength(0);
                    if (t.equals("and") || (t.equals("the") && all.length() == 0)) continue;      // "The Weeknd" is "Weeknd"
                    tokens.add(t);
                    all.append(t);
                    roman.append(Deva.romanize(t));      // word by word: the silent vowel at a word's end depends on it
                }
            }
            joined = all.toString();
            indic = Deva.hasDevanagari(joined);
            latin = lat;
            spelling = spelling(roman.toString());
            skeleton = skeleton(spelling);
        }
    }

    static Name[] names(String artist) {
        if (artist.isEmpty()) return new Name[0];
        List<String> a = TextSanitizer.artists(artist);
        List<Name> out = new ArrayList<>();
        for (String s : a) {
            Name n = new Name(s);
            if (!n.joined.isEmpty()) out.add(n);
        }
        if (a.size() > 1) out.add(new Name(artist));          // "Earth, Wind & Fire" is one name
        return out.toArray(new Name[0]);
    }

    /** One spelling for the many ways Hindi is written in Latin letters: "Channa Mereyaa" ~ "chana mereya". */
    private static String spelling(String s) {
        String t = s.replace("ee", "i").replace("oo", "u").replace("w", "v").replace("ph", "f").replace("q", "k").replace("z", "j");
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) if (i == 0 || t.charAt(i) != t.charAt(i - 1)) sb.append(t.charAt(i));
        return sb.toString();
    }

    /** Consonants only: transliteration disagrees most about vowels and breath. */
    private static String skeleton(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("aeiouyh ".indexOf(c) < 0 && (sb.length() == 0 || sb.charAt(sb.length() - 1) != c)) sb.append(c);
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- similarity

    /** 0..1; how surely two names are the same words. */
    static float similar(Name a, Name b) {
        if (a.joined.isEmpty() || b.joined.isEmpty()) return 0f;
        if (a.joined.equals(b.joined)) return 1f;
        if (a.indic || b.indic) {
            if (a.spelling.equals(b.spelling)) return 0.97f;
            float s = closeness(a.spelling, b.spelling) * 0.95f;
            // one or two consonants are shared by far too many words
            boolean telling = Math.min(a.skeleton.length(), b.skeleton.length()) >= 3;
            return Math.max(s, telling ? closeness(a.skeleton, b.skeleton) * 0.92f : 0f);
        }
        if (!numbers(a.tokens).equals(numbers(b.tokens))) return 0.4f;          // "Part 1" is not "Part 2"
        if (a.spelling.equals(b.spelling)) return 0.95f;
        int shared = 0;
        for (String t : a.tokens) if (b.tokens.contains(t)) shared++;
        float dice = 2f * shared / (a.tokens.size() + b.tokens.size());
        return Math.max(dice * 0.95f, closeness(a.joined, b.joined) * 0.95f);
    }

    private static Set<String> numbers(Set<String> tokens) {
        Set<String> out = new HashSet<>();
        for (String t : tokens) if (Character.isDigit(t.charAt(0)) || t.matches("i{2,3}|iv|vi{0,3}|ix")) out.add(t);
        return out;
    }

    /** 1 minus the edit distance as a share of the longer string. */
    static float closeness(String a, String b) {
        int n = Math.min(80, a.length()), m = Math.min(80, b.length());
        if (n == 0 || m == 0) return 0f;
        int[] prev = new int[m + 1], cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            for (int j = 1; j <= m; j++) {
                int swap = prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                cur[j] = Math.min(swap, Math.min(prev[j], cur[j - 1]) + 1);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return 1f - prev[m] / (float) Math.max(n, m);
    }

    /** -1 when the two cannot be compared: a name is missing, or they are in unrelated scripts. */
    private static float artist(Name[] want, Name[] have, String rawTitle) {
        if (have.length == 0) return -1f;
        float best = 0f;
        boolean comparable = false;
        for (Name h : have) {
            // uploads name the singer in the title: "Kesariya | Film | Pritam | Arijit Singh"
            if (h.joined.length() >= 5 && rawTitle.contains(h.joined)) best = Math.max(best, 0.9f);
            for (Name w : want) {
                if (!w.indic && !h.indic && w.latin != h.latin) continue;
                comparable = true;
                float s = similar(w, h);
                Name small = w.tokens.size() <= h.tokens.size() ? w : h, large = small == w ? h : w;
                if (small.joined.length() >= 5 && large.tokens.containsAll(small.tokens)) s = Math.max(s, 0.85f);
                best = Math.max(best, s);
            }
        }
        return best > 0f || comparable ? best : -1f;
    }

    // ---------------------------------------------------------------- the verdict

    /**
     * @param durationSec the record's length, or 0 when the provider does not say
     */
    public static Score score(Song want, String title, String artist, double durationSec) {
        return score(want, new Name(TextSanitizer.readings(title, artist).get(0).title), new Name(title), names(TextSanitizer.isLabel(artist) ? "" : artist),
                TextSanitizer.version(title), durationSec);
    }

    static Score score(Song want, Name clean, Name full, Name[] artists, int version, double durationSec) {
        if ((version & TextSanitizer.NO_VOCALS) != 0 && (want.version & TextSanitizer.NO_VOCALS) == 0) return NO;
        double off = want.durationSec > 0 && durationSec > 0 ? Math.abs(want.durationSec - durationSec) : -1;
        boolean same = off >= 0 && off <= SAME_LENGTH;
        Score best = NO;
        for (int i = 0; i < want.readings.size(); i++) {
            Name w = want.readingTitles.get(i);
            float t = Math.max(similar(w, clean), similar(w, full));
            float a = artist(want.readingNames.get(i), artists, want.rawNorm);
            boolean titleOk = t >= 0.85f || (t >= 0.6f && same && a >= 0.6f);
            boolean artistOk = a < 0f ? same : a >= 0.6f;
            if (!titleOk || !artistOk) continue;
            boolean otherVersion = ((version ^ want.version) & ~TextSanitizer.NO_VOCALS) != 0;
            boolean timesFit = off < 0 ? !otherVersion : off <= (otherVersion ? SAME_LENGTH : NEAR_LENGTH);
            float d = off < 0 ? 0.5f : same ? 1f : off <= NEAR_LENGTH ? 0.85f : 0f;
            float value = 0.5f * t + 0.3f * (a < 0f ? 0.6f : a) + 0.2f * d - (otherVersion ? 0.12f : 0f) - 0.04f * i;
            // "Hello Again" by the same band can be exactly as long as "Hello": possible, never certain
            if (t < 0.85f) value = Math.min(value, CONFIDENT - 0.05f);
            int use = timesFit ? FULL : t >= 0.85f && a >= 0.6f && off <= OTHER_VERSION ? WORDS_ONLY : REJECT;
            if (use > best.use || (use == best.use && value > best.value)) best = new Score(use, value);
        }
        return best;
    }

    /** Sort key for candidates of one provider: usable times first, then the surest match. */
    static <T extends Scored> void bestFirst(List<T> list) {
        Collections.sort(list, new java.util.Comparator<Scored>() {
            @Override
            public int compare(Scored a, Scored b) {
                if (a.score().use != b.score().use) return b.score().use - a.score().use;
                return Float.compare(b.score().value, a.score().value);
            }
        });
    }

    interface Scored {
        Score score();
    }
}
