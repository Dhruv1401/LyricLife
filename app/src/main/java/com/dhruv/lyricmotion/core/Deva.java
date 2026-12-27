package com.dhruv.lyricmotion.core;

/**
 * Devanagari -> Latin ("Hinglish") transliteration, so a Hindi song can be read in English
 * letters at the same timing: "तेरी यादों में खोया दिल" -> "teri yaadon mein khoya dil".
 *
 * Rule based and offline (no service, no key). It follows how Hindi film lyrics are usually
 * written in Roman script: inherent schwa dropped at the end of a word, a long "aa" at the end
 * of a word written as "a", anusvara as "n".
 */
public final class Deva {

    private Deva() {
    }

    private static final String CONS = "कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ";
    private static final String[] CONS_R = {
            "k", "kh", "g", "gh", "ng", "ch", "chh", "j", "jh", "n", "t", "th", "d", "dh", "n", "t", "th", "d", "dh", "n",
            "p", "ph", "b", "bh", "m", "y", "r", "l", "v", "sh", "sh", "s", "h", "l"
    };
    /** base consonants that take a nukta: क ख ग ज ड ढ फ य (written as escapes so the source stays ASCII) */
    private static final String CONS_NUKTA_BASE = "\u0915\u0916\u0917\u091C\u0921\u0922\u092B\u092F";
    private static final String[] CONS_NUKTA_R = {"q", "kh", "g", "z", "r", "rh", "f", "y"};
    private static final String VOWELS = "अआइईउऊऋएऐओऔऑ";
    private static final String[] VOWELS_R = {"a", "aa", "i", "ee", "u", "oo", "ri", "e", "ai", "o", "au", "o"};
    private static final String MATRAS = "ािीुूृेैोौॉ";
    private static final String[] MATRAS_R = {"aa", "i", "i", "u", "oo", "ri", "e", "ai", "o", "au", "o"};

    private static final char VIRAMA = '\u094D';
    private static final char NUKTA = '\u093C';
    private static final char ANUSVARA = '\u0902';
    private static final char CHANDRABINDU = '\u0901';
    private static final char VISARGA = '\u0903';

    public static boolean hasDevanagari(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0900 && c <= 0x097F) return true;
        }
        return false;
    }

    /** Romanise one Devanagari word or line; anything already in Latin script is left alone. */
    public static String romanize(String src) {
        if (src == null || src.isEmpty()) return src;
        StringBuilder out = new StringBuilder(src.length() + 8);
        int n = src.length();
        int i = 0;
        while (i < n) {
            char c = src.charAt(i);
            if (c >= 0x0966 && c <= 0x096F) { // Devanagari digits
                out.append((char) ('0' + (c - 0x0966)));
                i++;
                continue;
            }
            // independent vowel
            int vi = VOWELS.indexOf(c);
            if (vi >= 0) {
                out.append(VOWELS_R[vi]);
                i++;
                continue;
            }
            // a consonant that already carries its nukta as one code point (U+0958..U+095F)
            String pre = precomposedNukta(c);
            if (pre != null) {
                out.append(pre);
                i++;
                i = appendVowel(src, i, out);
                continue;
            }
            // consonant (+ optional combining nukta)
            int ci = CONS.indexOf(c);
            if (ci >= 0 && i + 1 < n && src.charAt(i + 1) == NUKTA) {
                int ni = CONS_NUKTA_BASE.indexOf(c);
                out.append(ni >= 0 ? CONS_NUKTA_R[ni] : CONS_R[ci]);
                i += 2;
                i = appendVowel(src, i, out);
                continue;
            }
            if (ci >= 0) {
                out.append(CONS_R[ci]);
                i++;
                i = appendVowel(src, i, out);
                continue;
            }
            if (c == ANUSVARA || c == CHANDRABINDU) {
                out.append('n');
                i++;
                continue;
            }
            if (c == VISARGA) {
                out.append('h');
                i++;
                continue;
            }
            if (c == VIRAMA || c == NUKTA || c == '\u200C' || c == '\u200D') {
                i++;
                continue;
            }
            if (c == '\u093E') { // stray matra without a consonant
                out.append('a');
                i++;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़ written as single code points. */
    private static String precomposedNukta(char c) {
        switch (c) {
            case '\u0958': return "q";
            case '\u0959': return "kh";
            case '\u095A': return "g";
            case '\u095B': return "z";
            case '\u095C': return "r";
            case '\u095D': return "rh";
            case '\u095E': return "f";
            case '\u095F': return "y";
            default: return null;
        }
    }

    /** After a consonant: apply the matra or virama that follows, else the inherent "a". */
    private static int appendVowel(String src, int i, StringBuilder out) {
        int n = src.length();
        if (i < n) {
            char m = src.charAt(i);
            int mi = MATRAS.indexOf(m);
            if (mi >= 0) {
                String v = MATRAS_R[mi];
                // a long "aa" at the very end of a word reads better as a short "a"
                if (mi == 0 && isWordEnd(src, i + 1)) v = "a";
                // "oo" before a nasal mark: hoon, naoon...
                if (mi == 4 && i + 1 < n && (src.charAt(i + 1) == CHANDRABINDU || src.charAt(i + 1) == ANUSVARA)) v = "oo";
                // "mein", not "men": a final e + anusvara reads as "ei"
                if (mi == 6 && i + 2 < n && src.charAt(i + 1) == ANUSVARA && isWordEnd(src, i + 2)) v = "ei";
                out.append(v);
                return i + 1;
            }
            if (m == VIRAMA) return i + 1; // no vowel
        }
        // inherent schwa: silent at the end of a word ("ghar", "dil") and often inside one ("karte")
        if (!isWordEnd(src, i) && !silent(src, i)) out.append('a');
        return i;
    }

    /**
     * Hindi leaves out the inherent vowel between a vowel and a consonant that has its own vowel,
     * worked out from the end of the word: karte, samajhna, dharkan, matlab.
     *
     * @param i the place just after a consonant that carries no vowel sign
     */
    private static boolean silent(String s, int i) {
        int at = i - 1;
        while (at > 0 && s.charAt(at) == NUKTA) at--;
        if (at <= 0 || i >= s.length() || !isConsonant(s.charAt(i))) return false;
        char before = s.charAt(at - 1);
        boolean vowel = isConsonant(before) || before == NUKTA || MATRAS.indexOf(before) >= 0 || before >= 0x0905 && before <= 0x0914;
        if (!vowel) return false;
        int j = i + 1;
        while (j < s.length() && s.charAt(j) == NUKTA) j++;
        if (isWordEnd(s, j) || s.charAt(j) == VIRAMA) return false;
        return MATRAS.indexOf(s.charAt(j)) >= 0 || !silent(s, j);
    }

    private static boolean isConsonant(char c) {
        return c >= 0x0915 && c <= 0x0939 || c >= 0x0958 && c <= 0x095F;
    }

    private static int skipVowelMark(String src, int i) {
        if (i < src.length()) {
            char m = src.charAt(i);
            if (MATRAS.indexOf(m) >= 0 || m == VIRAMA) return i + 1;
        }
        return i;
    }

    private static boolean isWordEnd(String s, int i) {
        if (i >= s.length()) return true;
        char c = s.charAt(i);
        if (c == ' ' || c == '\n' || c == '\t') return true;
        if (c >= 0x0900 && c <= 0x097F) return false; // more Devanagari follows
        // punctuation, digits, Latin: the word ended
        return !Character.isLetter(c);
    }

    /** Romanised copies of the lines (text and words), timings untouched. Null-safe. */
    public static LyricLine[] romanizeLines(LyricLine[] lines) {
        if (lines == null) return new LyricLine[0];
        LyricLine[] out = new LyricLine[lines.length];
        for (int li = 0; li < lines.length; li++) {
            LyricLine l = lines[li];
            if (!hasDevanagari(l.text)) {
                out[li] = l;
                continue;
            }
            LyricWord[] words = new LyricWord[l.words.length];
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < l.words.length; i++) {
                LyricWord w = l.words[i];
                String r = romanize(w.text);
                LyricWord nw = new LyricWord(r, w.start, w.end);
                nw.backing = w.backing;
                nw.emphasis = w.emphasis;
                words[i] = nw;
                if (i > 0) text.append(' ');
                text.append(r);
            }
            out[li] = new LyricLine(text.toString(), l.start, l.end, words, "en", l.repeats, l.sub);
            out[li].backing = l.backing;
            out[li].duet = l.duet;
            out[li].wordTimed = l.wordTimed;
            out[li].trans = l.trans;
        }
        return out;
    }
}
