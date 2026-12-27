package com.dhruv.lyricmotion.core;

import java.util.HashMap;

/**
 * Latin-letter readings for the scripts people sing in, not only Devanagari: Japanese kana, Korean
 * Hangul, Cyrillic, Greek and the Arabic script (Arabic, Persian, Urdu). Rule based and offline.
 * Han characters need a dictionary, so they are left as they are.
 */
public final class Romanize {
    private Romanize() {
    }

    private static final HashMap<Character, String> KANA = new HashMap<>();

    // Hangul syllable blocks: 19 initials, 21 vowels, 28 finals (0 = none)
    private static final String[] CHO = {"g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"};
    private static final String[] JUNG = {"a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"};
    private static final String[] JONG = {"", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "p", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t"};

    static {
        // hiragana
        String[] h = {
                "あa", "いi", "うu", "えe", "おo", "かka", "きki", "くku", "けke", "こko",
                "さsa", "しshi", "すsu", "せse", "そso", "たta", "ちchi", "つtsu", "てte", "とto",
                "なna", "にni", "ぬnu", "ねne", "のno", "はha", "ひhi", "ふfu", "へhe", "ほho",
                "まma", "みmi", "むmu", "めme", "もmo", "やya", "ゆyu", "よyo",
                "らra", "りri", "るru", "れre", "ろro", "わwa", "をo", "んn",
                "がga", "ぎgi", "ぐgu", "げge", "ごgo", "ざza", "じji", "ずzu", "ぜze", "ぞzo",
                "だda", "ぢji", "づzu", "でde", "どdo", "ばba", "びbi", "ぶbu", "べbe", "ぼbo",
                "ぱpa", "ぴpi", "ぷpu", "ぺpe", "ぽpo", "ぁa", "ぃi", "ぅu", "ぇe", "ぉo",
                "ゃya", "ゅyu", "ょyo"
        };
        for (String r : h) if (r.length() >= 2) KANA.put(r.charAt(0), r.substring(1));
        // katakana: the same sounds, block by block
        for (java.util.Map.Entry<Character, String> e : new java.util.ArrayList<>(KANA.entrySet())) {
            char k = e.getKey();
            if (k >= 0x3041 && k <= 0x3096) KANA.put((char) (k + 0x60), e.getValue());
        }
        // Cyrillic
        String[] cyr = {
                "аa", "бb", "вv", "гg", "дd", "еe", "ёyo", "жzh", "зz", "иi", "йy", "кk", "лl", "мm", "нn",
                "оo", "пp", "рr", "сs", "тt", "уu", "фf", "хkh", "цts", "чch", "шsh", "щshch", "ъ", "ыy",
                "ь", "эe", "юyu", "яya", "іi", "їyi", "єye", "ґg"
        };
        String[] grk = {
                "αa", "βv", "γg", "δd", "εe", "ζz", "ηi", "θth", "ιi", "κk", "λl", "μm", "νn", "ξx", "οo",
                "πp", "ρr", "σs", "ςs", "τt", "υy", "φf", "χch", "ψps", "ωo"
        };
        // Greek is written with accents; the accent changes nothing about the letter
        String[] grkAcc = {"άa", "έe", "ήi", "ίi", "όo", "ύy", "ώo", "ϊi", "ϋy", "ΐi", "ΰy"};
        String[] arb = {
                "اa", "أa", "إi", "آaa", "بb", "پp", "تt", "ثth", "جj", "چch", "حh", "خkh", "دd", "ذdh",
                "رr", "زz", "ژzh", "سs", "شsh", "صs", "ضd", "طt", "ظz", "ع", "غgh", "فf", "قq", "كk",
                "کk", "گg", "لl", "مm", "نn", "ںn", "وw", "ؤo", "هh", "ھh", "ةh", "ء", "یy", "يy",
                "ىa", "ےe", "ئy", "ٹt", "ڈd", "ڑr", "ۂh"
        };
        String[] heb = {
                "אa", "בb", "גg", "דd", "הh", "וv", "זz", "חkh", "טt", "יy", "כk", "לl", "מm", "נn",
                "סs", "עa", "פp", "צts", "קk", "רr", "שsh", "תt",
                "ךk", "םm", "ןn", "ףf", "ץts"
        };
        for (String[] tbl : new String[][]{cyr, grk, grkAcc, arb, heb}) {
            for (String r : tbl) {
                if (r.isEmpty()) continue;
                char k = r.charAt(0);
                String v = r.length() > 1 ? r.substring(1) : "";
                KANA.put(k, v);
                // the capital of the same letter, wherever the alphabet has one
                char up = Character.toUpperCase(k);
                if (up != k && ((k >= 0x0400 && k <= 0x04FF) || (k >= 0x0370 && k <= 0x03FF))) KANA.put(up, v);
            }
        }
        // Arabic vowel marks and the stretching line: nothing to read, so they are dropped
        for (char c = 0x064B; c <= 0x065F; c++) KANA.put(c, "");
        KANA.put('\u0670', "");
        KANA.put('\u0640', "");
    }

    /** True when the text has a script this class can turn into Latin letters. */
    public static boolean has(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            if (romanizable(s.charAt(i))) return true;
        }
        return false;
    }

    private static boolean romanizable(char c) {
        return Deva.hasDevanagari(String.valueOf(c))
                || (c >= 0x3041 && c <= 0x30FF)                  // kana and the long vowel mark
                || (c >= 0xAC00 && c <= 0xD7A3)                  // Hangul syllables
                || (c >= 0x0400 && c <= 0x04FF)                  // Cyrillic
                || (c >= 0x0370 && c <= 0x03FF)                  // Greek
                || (c >= 0x0600 && c <= 0x06FF)                  // Arabic, Persian, Urdu
                || (c >= 0x0750 && c <= 0x077F)
                || (c >= 0x0590 && c <= 0x05FF);                 // Hebrew
    }

    /** The Latin reading of one word or line; text it cannot read is left as it was. */
    public static String romanize(String s) {
        if (s == null || s.isEmpty()) return s;
        if (Deva.hasDevanagari(s)) return Deva.romanize(s);
        if (!has(s)) return s;
        StringBuilder out = new StringBuilder(s.length() + 8);
        boolean doubleNext = false;
        char lastVowel = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u3063' || c == '\u30C3') {        // small tsu: double the next consonant
                doubleNext = true;
                continue;
            }
            if (c == '\u30FC') {                        // long vowel mark
                if (lastVowel != 0) out.append(lastVowel);
                continue;
            }
            // a small ya / yu / yo after a kana joins it: きゃ -> kya
            if (i + 1 < s.length() && isSmallY(c) == false && isSmallY(s.charAt(i + 1))) {
                String joined = yoon(c, s.charAt(i + 1));
                if (joined != null) {
                    out.append(joined);
                    lastVowel = joined.isEmpty() ? lastVowel : joined.charAt(joined.length() - 1);
                    i++;
                    continue;
                }
            }
            String r = letter(c);
            if (r == null) {
                out.append(c);
                continue;
            }
            if (doubleNext && !r.isEmpty()) {
                char f = r.charAt(0);
                if ("bcdfghjklmnpqrstvwxyz".indexOf(Character.toLowerCase(f)) >= 0) out.append(f);
                doubleNext = false;
            }
            out.append(r);
            if (!r.isEmpty()) lastVowel = r.charAt(r.length() - 1);
        }
        return out.toString();
    }

    private static boolean isSmallY(char c) {
        return c == '\u3083' || c == '\u3085' || c == '\u3087' || c == '\u30E3' || c == '\u30E5' || c == '\u30E7';
    }

    /** き + ゃ -> kya; null when the pair is not a yōon. */
    private static String yoon(char base, char small) {
        String b = KANA.get(base);
        if (b == null) return null;
        String y = small == '\u3083' || small == '\u30E3' ? "a" : small == '\u3085' || small == '\u30E5' ? "u" : "o";
        if (b.endsWith("i")) return b.substring(0, b.length() - 1) + "y" + y;
        return null;
    }

    private static String letter(char c) {
        if (c >= 0xAC00 && c <= 0xD7A3) {
            int n = c - 0xAC00;
            return CHO[n / 588] + JUNG[(n % 588) / 28] + JONG[n % 28];
        }
        return KANA.get(c);
    }

    /**
     * Romanised copies of the lines (text and words), timings untouched, for every script this
     * class knows. A line with nothing to change is kept as it was.
     */
    public static LyricLine[] lines(LyricLine[] lines) {
        if (lines == null) return new LyricLine[0];
        LyricLine[] out = new LyricLine[lines.length];
        for (int li = 0; li < lines.length; li++) {
            LyricLine l = lines[li];
            if (!has(l.text)) {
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
            LyricLine n = new LyricLine(text.toString(), l.start, l.end, words, "en", l.repeats, l.sub);
            n.backing = l.backing;
            n.duet = l.duet;
            n.wordTimed = l.wordTimed;
            n.trans = l.trans;
            out[li] = n;
        }
        return out;
    }
}
