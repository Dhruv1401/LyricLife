import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricWord;
import com.dhruv.lyricmotion.core.Romanize;

/** Plain-JVM checks for the Latin-letter readings of scripts other than Devanagari. */
public class RomanTest {
    static int fails = 0, passed = 0;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }

    static void same(Object got, Object want, String what) {
        check(want == null ? got == null : want.equals(got), what + " (got " + got + ", want " + want + ")");
    }

    public static void main(String[] args) {
        // ---- Japanese kana
        same(Romanize.romanize("さくら"), "sakura", "hiragana");
        same(Romanize.romanize("コーヒー"), "koohii", "katakana with a long vowel mark");
        same(Romanize.romanize("がっこう"), "gakkou", "a small tsu doubles the next consonant");
        same(Romanize.romanize("きょう"), "kyou", "a small yo joins the consonant");
        same(Romanize.romanize("こんにちは"), "konnichiha", "a whole word");
        same(Romanize.romanize("キャンプ"), "kyanpu", "katakana yōon");
        same(Romanize.romanize("っ"), "", "a small tsu alone is nothing");
        same(Romanize.romanize("ー"), "", "a long vowel mark alone is nothing");
        same(Romanize.romanize("ぁ"), "a", "a small vowel alone is still a vowel");
        // kanji needs a dictionary: it is kept as it is, the kana around it are read
        same(Romanize.romanize("きょうはいい天気"), "kyouhaii天気", "kanji is left alone, kana is read");
        same(Romanize.romanize("東京"), "東京", "kanji alone is unchanged");

        // ---- Korean Hangul
        same(Romanize.romanize("안녕하세요"), "annyeonghaseyo", "Hangul syllables");
        same(Romanize.romanize("사랑해"), "saranghae", "사랑해");
        same(Romanize.romanize("봄"), "bom", "a syllable with no final");
        same(Romanize.romanize("여름"), "yeoreum", "a syllable with a final");
        same(Romanize.romanize("한국"), "hanguk", "한국");

        // ---- Cyrillic and Greek
        same(Romanize.romanize("привет"), "privet", "Cyrillic");
        same(Romanize.romanize("Привет"), "privet", "upper Cyrillic reads the same");
        same(Romanize.romanize("мир"), "mir", "мир");
        same(Romanize.romanize("γεια"), "geia", "Greek");
        same(Romanize.romanize("σου"), "soy", "Greek with a final sigma");
        same(Romanize.romanize("ς"), "s", "a final sigma alone");
        same(Romanize.romanize("Αθήνα"), "athina", "a Greek capital and an accented vowel");
        same(Romanize.romanize("καλημέρα"), "kalimera", "Greek written the way it is written");
        same(Romanize.romanize("ΆΈΉΊΌΎΏ"), "aeiioyo", "accented Greek capitals");
        same(Romanize.romanize("Ёлка"), "yolka", "capital Ё, which is not in а–я");
        same(Romanize.romanize("Їжак"), "yizhak", "Ukrainian Ї");
        same(Romanize.romanize("Європа"), "yevropa", "Ukrainian Є");

        // ---- Arabic script and Hebrew (letters only: no vowels to read)
        same(Romanize.romanize("سلام"), "slam", "Arabic letters");
        same(Romanize.romanize("پنجاب"), "pnjab", "Urdu pe");
        same(Romanize.romanize("ٹ"), "t", "Urdu te");
        same(Romanize.romanize("שלום"), "shlvm", "Hebrew letters, final mem included");
        same(Romanize.romanize("سَلَام"), "slam", "vowel marks are not letters, so they are dropped");
        same(Romanize.romanize("ســـلام"), "slam", "the stretching line goes too");

        // ---- what must not change
        same(Romanize.romanize("Hello world"), "Hello world", "Latin text is left alone");
        same(Romanize.romanize("我喜欢你"), "我喜欢你", "Han characters are left alone");
        same(Romanize.romanize(""), "", "empty stays empty");
        same(Romanize.romanize(null), null, "null stays null");
        same(Romanize.romanize("dil, dil!"), "dil, dil!", "punctuation and Latin");
        check(!Romanize.has("Hello world"), "no foreign script in Latin text");
        check(!Romanize.has("我喜欢你"), "Han is not a script this reads");
        check(Romanize.has("さくら") && Romanize.has("안녕") && Romanize.has("привет") && Romanize.has("سلام"),
                "the supported scripts are recognised");
        check(Romanize.has("दिल"), "Devanagari still counts");
        same(Romanize.romanize("दिल"), "dil", "Devanagari still goes through the Hinglish reader");
        same(Romanize.romanize("teri yaad"), "teri yaad", "Hinglish already written in Latin stays");

        // ---- lines: text and words read, timing and translation kept
        LyricWord[] w = {new LyricWord("さくら", 1f, 1.5f), new LyricWord("さく", 1.5f, 2f)};
        LyricLine l = new LyricLine("さくら さく", 1f, 2f, w, "ja", 2, "cherry blossom");
        l.trans = "cherry blossom";
        LyricLine[] out = Romanize.lines(new LyricLine[]{l});
        same(out.length, 1, "one line in, one line out");
        same(out[0].text, "sakura saku", "the line text is read");
        same(out[0].words[0].text, "sakura", "each word is read");
        same(out[0].words[1].start, 1.5f, "the timing is kept");
        same(out[0].trans, "cherry blossom", "the translation is kept");
        same(out[0].repeats, 2, "the chorus count is kept");

        LyricLine latin = new LyricLine("paper boats", 0f, 1f, new LyricWord[]{new LyricWord("paper", 0f, 0.5f), new LyricWord("boats", 0.5f, 1f)}, "en", 1, null);
        LyricLine[] same1 = Romanize.lines(new LyricLine[]{latin});
        check(same1[0] == latin, "a line with nothing to read is kept as it was");
        check(Romanize.lines(null).length == 0, "null lines give an empty array");

        System.out.println((fails == 0 ? "ROMAN CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
