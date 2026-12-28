import com.dhruv.lyriclife.core.LyricFormats;
import com.dhruv.lyriclife.core.LyricLine;
import com.dhruv.lyriclife.core.LyricLookup;
import com.dhruv.lyriclife.core.LyricMatch;
import com.dhruv.lyriclife.core.LyricParser;
import com.dhruv.lyriclife.core.LyricSources;
import com.dhruv.lyriclife.core.LyricStore;
import com.dhruv.lyriclife.core.LyricWord;
import com.dhruv.lyriclife.core.LyricsRank;
import com.dhruv.lyriclife.core.PlayClock;
import com.dhruv.lyriclife.core.TextSanitizer;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Plain-JVM checks for finding, reading, storing and timing lyrics. All lyric text here is made up; the
 * provider answers are written by hand in the documented shapes, no live service is called.
 * Run: java -cp build/core:build/test LyricsTest
 */
public class LyricsTest {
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

    static void near(double a, double b, double eps, String what) {
        check(Math.abs(a - b) <= eps, what + " (got " + a + ", want " + b + ")");
    }

    static LyricFormats.Parsed parse(String raw) {
        return LyricFormats.parse(raw, 0f);
    }

    /** "beau|ti|ful day" for a line: syllables split by |, words by spaces, backing words after ~. */
    static String shape(LyricLine l) {
        StringBuilder sb = new StringBuilder();
        for (LyricWord w : l.words) {
            if (sb.length() > 0) sb.append(' ');
            if (w.backing) sb.append('~');
            sb.append(w.sylText == null ? w.text : String.join("|", w.sylText));
        }
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        lrc();
        ttml();
        yrc();
        lyricsfile();
        otherFormats();
        fuzz();
        titles();
        matching();
        ranking();
        store();
        keeping();
        clock();
        lookup();
        System.out.println(fails == 0 ? "ALL LYRICS CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- LRC

    static void lrc() {
        LyricFormats.Parsed p = parse("[00:12.00]Hello <00:12.50>big <00:13.00>world");
        same(shape(p.lines[0]), "Hello big world", "lrc: text before the first word tag is kept");
        near(p.lines[0].words[0].start, 12.0, 0.001, "lrc: and starts with the line");
        check(p.wordTimed && p.lines[0].wordTimed, "lrc: word tags make it word timed");

        p = parse("[00:12.00]Hello [00:12.50]big [00:13.00]world");
        same(p.lines.length, 1, "lrc: inline [mm:ss] tags are word tags, not repeats");
        near(p.lines[0].words[2].start, 13.0, 0.001, "lrc: inline [mm:ss] word time");

        p = parse("[00:10.00]<00:10.00>beau<00:10.40>ti<00:10.70>ful <00:11.20>day<00:12.10>\n[00:20.00]next one");
        same(shape(p.lines[0]), "beau|ti|ful day", "lrc: tags without a space between them are syllables");
        LyricWord w = p.lines[0].words[0];
        near(w.start, 10.0, 0.001, "lrc: the word starts with its first syllable");
        near(w.end, 11.2, 0.001, "lrc: the word ends with its last syllable");
        near(w.sylStart[2], 10.7, 0.001, "lrc: syllable time");
        near(p.lines[0].words[1].end, 12.1, 0.001, "lrc: a closing tag ends the last word");
        check(!p.lines[1].wordTimed, "lrc: a line without tags is an estimate");

        p = parse("[00:10.00]<00:10.00>one<00:10.50> <00:12.00>two<00:12.50>");
        near(p.lines[0].words[0].end, 10.5, 0.001, "lrc: a rest between words is kept");

        p = parse("[00:10.00][01:10.00]<00:10.00>round <00:10.60>again");
        near(p.lines[1].start, 70.0, 0.001, "lrc: second stamp repeats the line");
        near(p.lines[1].words[1].start, 70.6, 0.001, "lrc: and its word times move with it");
        same(p.lines[0].repeats, 2, "lrc: repeats are counted");

        near(parse("[offset:+500]\n[00:10.00]a b").lines[0].start, 9.5, 0.001, "offset: positive is sooner");
        near(parse("[offset:-500]\n[00:10.00]a b").lines[0].start, 10.5, 0.001, "offset: negative is later");
        near(parse("[00:10.00]a b\n[offset: 250]").lines[0].start, 9.75, 0.001, "offset: counts wherever it stands");
        near(parse("[offset:99999999999]\n[00:10.00]a b").lines[0].start, 10, 0.001, "offset: an absurd value is ignored");
        near(parse("[offset:900000]\n[00:10.00]a b").lines[0].start, 10, 0.001, "offset: beyond a minute is ignored");
        near(parse("[offset:+500]\n[00:10.00]<00:10.00>a <00:11.00>b").lines[0].words[1].start, 10.5, 0.001, "offset: moves word times too");

        near(parse("[00:12.345]x y").lines[0].start, 12.345, 0.0005, "time: three-digit fraction");
        near(parse("[00:12.5]x y").lines[0].start, 12.5, 0.0005, "time: one-digit fraction");
        near(parse("[00:12,50]x y").lines[0].start, 12.5, 0.0005, "time: comma before the fraction");
        near(parse("[00:12:50]x y").lines[0].start, 12.5, 0.0005, "time: colon before the fraction");
        near(parse("[1:02:03.50]x y").lines[0].start, 3723.5, 0.001, "time: hours");
        near(parse("[75:00.00]x y").lines[0].start, 4500, 0.001, "time: more than an hour in minutes");
        p = parse("[00:00:12]a b\n[00:00:20]c d\n[00:01:05]e f\n[00:02:10]g h");
        near(p.lines[3].start, 130, 0.001, "time: hh:mm:ss without a fraction, seen from the whole file");
        same(parse("\uFEFF[ti:x]\r\n[00:01.00]a b\r[00:02.00]c d\n").lines.length, 2, "lrc: BOM and mixed line ends");

        p = parse("[00:12.00]Mi corazon\n[00:12.00]My heart\n[00:15.00]Vuelve\n[00:15.00]Come back");
        same(p.lines.length, 2, "lrc: a translation does not become a line of its own");
        same(p.lines[0].text, "Mi corazon", "lrc: nor part of the sung text");
        same(p.lines[0].sub, "My heart", "lrc: it is kept as sub");
        p = parse("[00:12.00]Walk with me\n[00:12.00](walk with me)");
        same(shape(parse("[00:12.00]Walk home\n[00:12.00](oh yeah)").lines[0]), "Walk home ~(oh ~yeah)", "lrc: a bracketed row at the same time is a backing voice");
        same(p.lines[0].words.length, 3, "lrc: an echo of the same words is not sung twice");

        p = parse("[00:10.00]v1:<00:10.00>lead <00:10.50>line<00:11.00>\n[bg:<00:10.80>(ooh<00:11.20>)]\n[00:12.00]v2:<00:12.00>other <00:12.50>voice");
        check(!p.lines[0].duet && p.lines[1].duet, "lrc: v1/v2 singer marks");
        same(shape(p.lines[0]), "lead line ~(ooh|)", "lrc: [bg:] row joins the line above");
        near(p.lines[0].words[2].start, 10.8, 0.001, "lrc: at its own time");

        p = parse("[00:10.00]Only the line has a time<00:13.00>\n[00:20.00]next");
        check(!p.lines[0].wordTimed, "lrc: a closing tag alone does not time the words");
        near(p.lines[0].words[5].end, 13.0, 0.01, "lrc: but it ends the line");
        p = parse("[01:30.00]<00:01.00>wrong <00:02.00>times\n[01:35.00]next");
        check(!p.lines[0].wordTimed && p.lines[0].words[0].start >= 90, "lrc: word times that contradict their line are dropped");
        same(parse("[00:00.00]one\n[00:00.00]two\n[00:00.00]three\n[00:00.00]four\n[00:00.00]five").synced, false, "lrc: all lines at zero is plain text");
        StringBuilder paragraph = new StringBuilder("[00:10.00]");
        for (int i = 0; i < 60; i++) paragraph.append("word").append(i).append(' ');
        p = parse(paragraph + "\n[00:40.00]next line");
        int longest = 0;
        for (LyricLine l : p.lines) longest = Math.max(longest, l.words.length);
        check(p.lines.length >= 5 && longest <= 15, "lrc: a paragraph on one row is shown in parts (" + p.lines.length + " lines, longest " + longest + ")");

        LyricLine[] plain = parse("[Chorus]\nLa la down the road\n\nVerse 2:\nAnd back again\n").lines;
        same(plain.length, 2, "plain: section labels are not sung");
        check(!parse("just words\nand more words").synced, "plain: no times, not synced");
    }

    // ---------------------------------------------------------------- TTML

    static final String TT = "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" xmlns:itunes=\"i\"><head><metadata>"
            + "<ttm:agent type=\"person\" xml:id=\"v1\"/><ttm:agent type=\"other\" xml:id=\"v2\"/><ttm:agent type=\"group\" xml:id=\"v1000\"/>"
            + "<amll:meta key=\"ttmlAuthorGithubLogin\" value=\"someone\"/></metadata></head><body dur=\"01:00.000\"><div>";

    static void ttml() {
        String line = "<p begin=\"00:10.000\" end=\"00:14.000\" ttm:agent=\"v1\" itunes:key=\"L1\">"
                + "<span begin=\"00:10.000\" end=\"00:10.300\">un</span><span begin=\"00:10.300\" end=\"00:10.800\">til</span> <span begin=\"00:11.000\" end=\"00:12.000\">Sunday</span>"
                + "<span ttm:role=\"x-bg\" begin=\"00:11.500\" end=\"00:12.900\"><span begin=\"00:11.500\" end=\"00:12.000\">(oh</span> <span begin=\"00:12.000\" end=\"00:12.900\">yeah)</span>"
                + "<span ttm:role=\"x-translation\" xml:lang=\"zh-CN\">\u54E6</span></span>"
                + "<span ttm:role=\"x-roman\">roman row</span></p>";
        LyricFormats.Parsed p = parse(TT + line + "<p begin=\"15.5\" end=\"17s\" ttm:agent=\"v2\"><span begin=\"15.5\" end=\"16\">you</span> <span begin=\"16\" end=\"17\">&amp; me</span></p>"
                + "<p begin=\"20\" end=\"22\" ttm:agent=\"v1000\">all of us now</p></div></body></tt>");
        same(p.lines.length, 3, "ttml: lines");
        same(shape(p.lines[0]), "un|til Sunday ~(oh ~yeah)", "ttml: syllables join, nested x-bg words are backing");
        near(p.lines[0].words[2].start, 11.5, 0.001, "ttml: a backing word has its own time");
        near(p.lines[0].words[1].end, 12.0, 0.001, "ttml: a span's own end is used");
        same(p.lines[0].sub, "roman row", "ttml: romanisation goes to sub, not into the line");
        same(p.lines[0].text, "until Sunday (oh yeah)", "ttml: line text");
        check(!p.lines[0].backing && !p.lines[0].duet, "ttml: a lead line with backing words is still a lead line");
        check(p.lines[1].duet && !p.lines[2].duet, "ttml: the second singer is a duet voice, a group is not");
        same(shape(p.lines[1]), "you & me", "ttml: entities, two words in one span");
        near(p.lines[1].start, 15.5, 0.001, "ttml: times written in seconds");
        check(!p.lines[2].wordTimed && p.lines[2].words.length == 4, "ttml: a line without spans is estimated");
        near(p.lines[2].words[3].end, 22, 0.01, "ttml: inside its own begin and end");

        String pretty = TT + "<p begin=\"1\" end=\"3\">\n   <span begin=\"1\" end=\"1.4\">beau</span>\n   <span begin=\"1.4\" end=\"2\">ty </span>\n   <span begin=\"2\" end=\"3\">sleeps</span>\n</p></div></body></tt>";
        same(shape(parse(pretty).lines[0]), "beau|ty sleeps", "ttml: line breaks between spans are layout when spans carry their own spaces");
        same(shape(parse(pretty.replace("ty ", "ty")).lines[0]), "beau ty sleeps", "ttml: and separate words when they do not");
        p = parse(TT + "<p begin=\"5\" end=\"8\"><span begin=\"5\" end=\"6\">one</span></p><p begin=\"5\" end=\"8\" ttm:agent=\"v2\"><span begin=\"5\" end=\"6\">two</span></p></div></body></tt>");
        same(shape(p.lines[0]), "one ~two", "ttml: two singers at the same moment share the line");
        same(LyricParser.ttmlTime("1:02:03.5", -1), 3723.5f, "ttml time with hours");
        same(LyricParser.ttmlTime("250ms", -1), 0.25f, "ttml time in ms");
        same(LyricParser.ttmlTime("NaN", -1), -1f, "ttml time: not a number");
        same(LyricParser.ttmlTime("1e30", -1), -1f, "ttml time: no exponents");
    }

    // ---------------------------------------------------------------- yrc

    static final String YRC = "{\"t\":0,\"c\":[{\"tx\":\"\u4F5C\u8BCD: \"},{\"tx\":\"Nobody\"}]}\n"
            + "[12340,3400](12340,200,0)Hel(12540,260,0)lo (12800,900,0)river (14000,1500,0)stone\n"
            + "[16000,2000](16000,500,0)\u591C(16500,500,0)\u7A7A(17000,500,0)\u4E0B(17500,500,0)\u96E8\n";

    static void yrc() {
        LyricFormats.Parsed p = parse(YRC);
        same(p.lines.length, 2, "yrc: JSON credit rows are not lyrics");
        same(shape(p.lines[0]), "Hel|lo river stone", "yrc: only the source's spaces separate words");
        near(p.lines[0].words[1].end, 13.7, 0.001, "yrc: a word's own length is used");
        check(p.lines[1].words.length == 2, "yrc: Chinese gathers into short phrases, got " + shape(p.lines[1]));
        check(p.wordTimed, "yrc: word timed");
        String stored = LyricFormats.normalise(YRC);
        check(!stored.contains("(12340") && !stored.contains("tx"), "yrc: is stored as word-level LRC");
        LyricFormats.Parsed q = parse(stored);
        same(shape(q.lines[0]), shape(p.lines[0]), "yrc: reads back to the same syllables");
        same(shape(q.lines[1]), shape(p.lines[1]), "yrc: also without spaces");
        near(q.lines[0].words[0].sylStart[1], 12.54, 0.0011, "yrc: and the same times");
        near(q.lines[0].words[1].end, 13.7, 0.0011, "yrc: rests survive too");
        near(q.lines[0].words[2].end, 15.5, 0.0011, "yrc: the last word's end survives");
        same(LyricFormats.normalise(stored), stored, "normalise: leaves its own output alone");
        same(LyricFormats.normalise("[00:01.00]a"), "[00:01.00]a", "normalise: leaves LRC alone");
        p = parse("[00:00.00] \u4F5C\u8BCD : Nobody\n[00:01.00] \u4F5C\u66F2 : Nobody\n[00:02.00]Lyrics by: Nobody\n[00:10.00]First sung line");
        same(p.lines.length, 1, "credits: rows are dropped");
        check(parse("[00:00.00]\u7EAF\u97F3\u4E50\uFF0C\u8BF7\u6B23\u8D4F").instrumental, "instrumental: NetEase's placeholder row");
        check(parse("[au: instrumental]").instrumental, "instrumental: LRCLIB's tag");
    }

    // ---------------------------------------------------------------- LRCLIB Lyricsfile

    static final String LYRICSFILE = "version: '1.0'\nmetadata:\n  title: Paper Boats\n  artist: The Sample\n  duration_ms: 200000\n  instrumental: false\nlines:\n"
            + "- text: Paper boats don't sink\n  start_ms: 12492\n  end_ms: 15000\n  words:\n"
            + "  - text: 'Pa'\n    start_ms: 12492\n    end_ms: 12700\n  - text: 'per '\n    start_ms: 12700\n    end_ms: 13000\n"
            + "  - text: 'boats '\n    start_ms: 13000\n    end_ms: 13400\n  - text: \"don't \"\n    start_ms: 13500\n  - text: sink\n    start_ms: 14000\n    end_ms: 15000\n"
            + "- text: 'yes: they do'\n  start_ms: 16000\nplain: |-\n  Paper boats don't sink\n\n  - text: not a line\n  yes: they do\n";

    static void lyricsfile() {
        LyricFormats.Parsed p = parse(LYRICSFILE);
        same(p.lines.length, 2, "lyricsfile: the plain block is not read as lines");
        same(shape(p.lines[0]), "Pa|per boats don't sink", "lyricsfile: words, trailing spaces separate them");
        near(p.lines[0].words[0].start, 12.492, 0.0005, "lyricsfile: start_ms");
        near(p.lines[0].words[1].end, 13.4, 0.0005, "lyricsfile: end_ms");
        near(p.lines[0].words[2].end, 14.0, 0.0005, "lyricsfile: a missing end_ms runs to the next word");
        same(p.lines[1].text, "yes: they do", "lyricsfile: quoted text with a colon");
        String stored = LyricFormats.normalise(LYRICSFILE);
        same(shape(parse(stored).lines[0]), shape(p.lines[0]), "lyricsfile: survives being stored");

        String flow = "---\n# made by hand\nlines:\n  - text: \"one \\u0074wo\"\n    start_ms: 1000\n    words: [{text: 'one ', start_ms: 1000}, {text: two,\n      start_ms: 1500}]\n  -\n    start_ms: 3000\n    text: a long line that\n      goes on below\n";
        p = parse(flow);
        same(p.lines.length, 2, "lyricsfile: flow style, comments, nested indentation");
        same(shape(p.lines[0]), "one two", "lyricsfile: flow style words");
        same(p.lines[1].text, "a long line that goes on below", "lyricsfile: folded text");
        same(shape(parse("lines:\n- text: no spaces here\n  start_ms: 1000\n  words:\n  - text: no\n    start_ms: 1000\n  - text: spaces\n    start_ms: 1500\n  - text: here\n    start_ms: 2000\n").lines[0]),
                "no spaces here", "lyricsfile: words written without spaces take them from the line");
    }

    // ---------------------------------------------------------------- SubRip, plain, encodings

    static void otherFormats() throws Exception {
        LyricFormats.Parsed p = parse("1\n00:00:05,500 --> 00:00:07,000\n<i>Cold tea</i>\nwarm hands\n\n2\n00:00:08,000 --> 00:00:09,000\nslow rain\n");
        same(p.lines.length, 2, "srt: cues");
        same(p.lines[0].text, "Cold tea warm hands", "srt: rows of a cue join, markup goes");
        near(p.lines[0].start, 5.5, 0.001, "srt: time");
        near(p.lines[0].words[3].end, 7.0, 0.01, "srt: a cue's end is used");
        same(parse("WEBVTT\n\n00:05.000 --> 00:07.000 align:start\nCold tea\n").lines.length, 1, "vtt: short times and cue settings");
        String s = "[00:01.00]\u0924\u0947\u0930\u0940 \u092F\u093E\u0926\n[00:02.00]caf\u00E9";
        same(LyricFormats.decode(s.getBytes("UTF-8")), s, "decode: UTF-8");
        same(LyricFormats.decode(("\uFEFF" + s).getBytes("UTF-8")), s, "decode: UTF-8 with a mark");
        same(LyricFormats.decode(("\uFEFF" + s).getBytes("UTF-16LE")), s, "decode: UTF-16LE with a mark");
        same(LyricFormats.decode(("\uFEFF" + s).getBytes("UTF-16BE")), s, "decode: UTF-16BE with a mark");
        same(LyricFormats.decode(s.getBytes("UTF-16LE")), s, "decode: UTF-16LE without a mark");
        same(LyricFormats.decode(s.getBytes("UTF-16BE")), s, "decode: UTF-16BE without a mark");
        same(LyricFormats.decode("[00:01.00]caf\u00E9".getBytes("windows-1252")), "[00:01.00]caf\u00E9", "decode: Windows Latin");
        same(LyricFormats.decode(new byte[0]), "", "decode: empty");
    }

    // ---------------------------------------------------------------- nothing may throw or hang

    static void fuzz() {
        String[] seeds = {
                "[offset:+20]\n[00:10.00][00:40.00]First line\n[00:13.50]<00:13.50>Sec<00:14.20>ond <00:15.00>with\n[bg:<00:15.10>(ooh)]\n[00:24.00]\u0905\u0902\u0924\u093F\u092E \u6700\u5F8C\n",
                YRC, LYRICSFILE, TT + "<p begin=\"1\" end=\"3\"><span begin=\"1\" end=\"2\">a</span> <span ttm:role=\"x-bg\"><span begin=\"2\" end=\"3\">(b)</span></span></p></div></body></tt>",
                "1\n00:00:05,500 --> 00:00:07,000\nCold tea\n\n"};
        String alphabet = "[]<>(){}:.,-0123456789 \n\r\t'\"&;#=/|abv\u0924\u3042\uFEFF\0\uD83D";
        Random r = new Random(20261226);
        long until = System.currentTimeMillis() + 3500;
        int runs = 0;
        String at = "";
        try {
            while (System.currentTimeMillis() < until) {
                StringBuilder sb = new StringBuilder(seeds[r.nextInt(seeds.length)]);
                int edits = 1 + r.nextInt(12);
                for (int i = 0; i < edits; i++) {
                    int pos = r.nextInt(sb.length() + 1);
                    int kind = r.nextInt(4);
                    if (kind == 0 && pos < sb.length()) sb.deleteCharAt(pos);
                    else if (kind == 1) sb.insert(pos, alphabet.charAt(r.nextInt(alphabet.length())));
                    else if (kind == 2 && pos < sb.length()) sb.setLength(Math.max(1, pos));
                    else sb.insert(pos, sb.substring(Math.min(pos, sb.length()), Math.min(sb.length(), pos + r.nextInt(60))));
                    if (sb.length() == 0) sb.append('[');
                }
                at = sb.toString();
                LyricFormats.Parsed p = LyricFormats.parse(at, r.nextInt(3) * 100f);
                sane(p, at);
                sane(LyricFormats.parse(LyricFormats.normalise(at), 0f), at);
                LyricFormats.plainText(at);
                runs++;
            }
        } catch (Throwable e) {
            check(false, "fuzz: " + e + " at " + e.getStackTrace()[0] + " on: " + at.replace("\n", "\\n"));
        }
        check(runs > 500, "fuzz: ran " + runs + " mutated files");

        // hostile sizes: each must finish quickly
        String[] big = {rep("[00:00.00]", 60000), rep("<p begin=\"1\">", 60000) + "<tt", rep("<span begin=\"1\" x='", 40000) + "<tt<p", rep("- ", 60000) + "\nlines:\nstart_ms: 1",
                rep("- [{", 30000) + "\nlines: start_ms:", "lines:\nstart_ms: 1\n" + rep("a: [\n", 30000), rep("(", 200000), rep("[1,2](3,4,5)", 50000), rep("a ", 200000), rep("&", 200000) + "<tt<p>", rep("[00:01.00]<00:01.00>a", 20000),
                rep("[00:01.00]x\n", 60000), rep("\u4F5C", 200000), rep(" ", 500000) + ":", rep("00:00:01,000 --> \n", 40000)};
        for (int i = 0; i < big.length; i++) {
            long t0 = System.nanoTime();
            try {
                sane(LyricFormats.parse(big[i], 200f), "big " + i);
                LyricFormats.normalise(big[i]);
            } catch (Throwable e) {
                check(false, "big input " + i + ": " + e);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            check(ms < 2500, "big input " + i + " takes " + ms + " ms");
        }
        same(parse(null).lines.length, 0, "null text");
        same(parse(rep("x", LyricFormats.MAX_CHARS + 1)).lines.length, 0, "a file beyond the limit is refused");
    }

    static String rep(String s, int n) {
        StringBuilder sb = new StringBuilder(s.length() * n);
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    static void sane(LyricFormats.Parsed p, String at) {
        float prev = -1f;
        for (LyricLine l : p.lines) {
            boolean ok = l.start >= prev && l.end >= l.start && l.words.length > 0 && !Float.isNaN(l.end) && !Float.isInfinite(l.end);
            for (LyricWord w : l.words) {
                ok &= w.end > w.start && w.start >= 0f && !w.text.isEmpty() && !Float.isInfinite(w.end);
                if (w.sylText != null) ok &= String.join("", w.sylText).equals(w.text) && w.sylStart[0] == w.start;
            }
            if (!ok) {
                check(false, "fuzz: broken line \"" + shape(l) + "\" from: " + at.substring(0, Math.min(200, at.length())).replace("\n", "\\n"));
                return;
            }
            prev = l.start;
        }
    }

    // ---------------------------------------------------------------- titles

    static String reading(String title, String artist) {
        StringBuilder sb = new StringBuilder();
        for (TextSanitizer.Reading r : TextSanitizer.readings(title, artist)) sb.append(sb.length() > 0 ? " | " : "").append(r.title).append(" / ").append(r.artist);
        return sb.toString();
    }

    static void titles() {
        same(reading("Arijit Singh - Kesariya (Official Video)", "Arijit Singh"), "Kesariya / Arijit Singh", "title: singer first, and he is the artist");
        same(reading("Kesariya - Arijit Singh", "Arijit Singh"), "Kesariya / Arijit Singh", "title: singer last");
        same(reading("The Sample - Paper Boats", "Some Uploader"), "The Sample / Some Uploader | Paper Boats / The Sample", "title: an uploader's name leaves both readings open");
        same(reading("Paper Boats - Remastered 2011", "The Sample"), "Paper Boats / The Sample", "title: a release note is not a title");
        same(reading("Paper Boats - Live at the Hall", "The Sample"), "Paper Boats / The Sample", "title: nor is a venue");
        same(reading("The Sample - Live Forever", "Uploader"), "The Sample / Uploader | Live Forever / The Sample", "title: a song that starts with Live");
        same(reading("Video Games", "A"), "Video Games / A", "title: real words are not noise");
        same(reading("Video Killed The Star", "A"), "Video Killed The Star / A", "title: nor at the start");
        same(reading("Lyrical Video | Paper Boats | Some Film", "Zee Music Company"), "Paper Boats / ", "title: noise before a pipe, a label is not the artist");
        same(reading("Lyrical: Paper Boats", "T-Series"), "Paper Boats / ", "title: noise before a colon");
        same(reading("Paper Boats (From \"Some Film\")", "Pritam, Arijit Singh & X"), "Paper Boats / Pritam, Arijit Singh & X", "title: film credit");
        same(reading("(I Can't Get No) Sleep", "A"), "I Can't Get No Sleep / A", "title: brackets that belong to it stay");
        same(TextSanitizer.version("Paper Boats (Live)"), TextSanitizer.LIVE, "version: live");
        same(TextSanitizer.version("Live Forever"), 0, "version: a title is not a tag");
        same(TextSanitizer.version("Paper Boats Slowed + Reverb"), TextSanitizer.SPEED, "version: slowed + reverb");
        same(TextSanitizer.version("Paper Boats (DJ Someone Remix)"), TextSanitizer.REMIX, "version: remix");
        same(TextSanitizer.version("Paper Boats (Original Mix)"), 0, "version: the original mix is the original");
        same(TextSanitizer.artists("X").size(), 1, "artist: a one-letter name");
        same(TextSanitizer.artists("Lil Test X feat. A & B").toString(), "[Lil Test X, A, B]", "artist: feat. and &, but not a trailing X");
        check(TextSanitizer.isLabel("T-Series") && TextSanitizer.isLabel("<unknown>") && !TextSanitizer.isLabel("Roxy Music"), "artist: labels");
    }

    // ---------------------------------------------------------------- is it the same song?

    static LyricMatch.Score score(String t, String a, double d, String ct, String ca, double cd) {
        return LyricMatch.score(new LyricMatch.Song(t, a, "", d), ct, ca, cd);
    }

    static void matches(int use, boolean sure, String t, String a, double d, String ct, String ca, double cd) {
        LyricMatch.Score s = score(t, a, d, ct, ca, cd);
        String[] names = {"reject", "words only", "full"};
        check(s.use == use && s.confident() == sure, "match: " + t + " / " + a + " / " + (int) d + " with " + ct + " / " + ca + " / " + (int) cd
                + " (got " + names[s.use] + " " + s.value + ", want " + names[use] + (sure ? " and sure" : "") + ")");
    }

    static void matching() {
        int no = LyricMatch.REJECT, words = LyricMatch.WORDS_ONLY, full = LyricMatch.FULL;
        matches(full, true, "Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh & Amitabh Bhattacharya", 268, "Kesariya", "Pritam", 267);
        matches(full, true, "Song (feat. B)", "A", 200, "Song", "A feat. B", 201);
        matches(full, true, "Song", "The Weeknd", 0, "Song", "Weeknd", 200);
        matches(full, true, "Beyonc\u00E9 Song", "Beyonc\u00E9", 200, "beyonce song", "Beyonce", 200);
        matches(full, true, "Rock & Roll Train", "A", 200, "Rock and Roll Train", "A", 200);
        matches(full, true, "Song - Remastered 2011", "A", 200, "Song", "A", 201);
        // Hindi titles in both scripts, and in two Latin spellings
        matches(full, true, "\u0915\u0947\u0938\u0930\u093F\u092F\u093E", "\u0905\u0930\u093F\u091C\u0940\u0924 \u0938\u093F\u0902\u0939", 268, "Kesariya", "Arijit Singh", 268);
        matches(full, true, "Tum Hi Ho", "Arijit Singh", 262, "\u0924\u0941\u092E \u0939\u0940 \u0939\u094B", "\u0905\u0930\u093F\u091C\u0940\u0924 \u0938\u093F\u0902\u0939", 262);
        matches(full, true, "Channa Mereya", "Arijit Singh", 289, "Chana Mereyaa", "Arijit Singh", 289);
        matches(no, false, "\u0926\u093F\u0932", "X", 200, "Dol", "X", 0);
        // other recordings: the words may serve, the times may not
        matches(words, false, "Kesariya", "Arijit Singh", 268, "Kesariya (Live)", "Arijit Singh", 330);
        matches(words, false, "Kesariya", "Arijit Singh", 0, "Kesariya (Live)", "Arijit Singh", 330);
        matches(words, false, "Song (Remix)", "A", 200, "Song", "A", 240);
        matches(words, false, "Song", "A", 200, "Song", "A", 212);
        matches(full, true, "Song - Live at the Hall", "A", 300, "Song (Live)", "A", 301);
        matches(no, false, "Song", "A", 200, "Song (Instrumental)", "A", 200);
        // other songs
        matches(no, false, "Hello", "Adele", 295, "Hello", "Lionel Richie", 251);
        matches(no, false, "Hello", "Adele", 295, "Hello", "Lionel Richie", 295);
        matches(no, false, "Hello", "Adele", 295, "Hello Again", "Adele", 240);
        matches(no, false, "Totally Mine", "Someone", 240, "Totally Other", "Nobody", 95);
        matches(no, false, "Song Part 1", "A", 200, "Song Part 2", "A", 200);
        matches(no, false, "Song (Cover)", "Cover Person", 200, "Song", "Original Band", 230);
        matches(no, false, "", "", 0, "", "", 0);
        // no artist to compare: only the same length settles it
        matches(full, true, "Kesariya - Film | Pritam | Arijit Singh", "Sony Music India", 172, "Kesariya", "Arijit Singh", 172);
        matches(no, false, "Kesariya - Film | Ranbir", "Sony Music India", 172, "Kesariya", "Arijit Singh", 268);
        matches(no, false, "Song", "", 0, "Song", "A", 200);
        matches(full, true, "\u591C\u306B\u99C6\u3051\u308B", "YOASOBI", 258, "\u591C\u306B\u99C6\u3051\u308B", "\u30E8\u30A2\u30BD\u30D3", 258);
    }

    static void ranking() {
        int sureLine = LyricsRank.rank(LyricsRank.SYNCED, true), doubtfulWords = LyricsRank.rank(LyricsRank.WORD_SYNCED, false);
        check(LyricsRank.pick(new int[]{doubtfulWords, sureLine}, new int[]{0, 1}) == 1, "rank: a sure line-synced match beats a doubtful word-synced one");
        check(LyricsRank.rank(LyricsRank.WORD_SYNCED, true) > sureLine, "rank: among sure matches, word timing wins");
        check(LyricsRank.rank(0, true) == 0, "rank: no lyrics is no rank");
    }

    // ---------------------------------------------------------------- files

    static LyricStore.Entry entry(String body) {
        LyricStore.Entry e = new LyricStore.Entry();
        e.body = body;
        e.source = "lrclib";
        e.savedAt = 1234567890123L;
        return e;
    }

    static File tempDir() throws IOException {
        File d = Files.createTempDirectory("lyricstest").toFile();
        d.deleteOnExit();
        return d;
    }

    static void store() throws Exception {
        File dir = new File(tempDir(), "lyrics");
        LyricStore st = new LyricStore(dir, 20000);
        LyricStore.Entry e = entry("[00:01.00]a=b\n\n[00:02.00]\u0924\u0947\u0930\u0940\n");
        e.note = "Timed by x\ny";
        e.sure = true;
        e.durationSec = 201.5;
        e.asked.add("amll");
        e.asked.add("lrclib");
        check(st.write("a|song", false, e), "store: writes");
        LyricStore.Entry r = st.read("a|song", false);
        same(r.body, e.body, "store: the lyrics come back exactly");
        same(r.note, "Timed by x y", "store: a note stays on one row");
        same(r.savedAt, e.savedAt, "store: time");
        check(r.sure && !r.instrumental, "store: flags");
        same(r.asked.toString(), "[amll, lrclib]", "store: who was asked");
        check(st.read("a|song", true) == null, "store: the user's own lyrics are kept apart");
        LyricStore.Entry miss = new LyricStore.Entry();
        miss.asked.add("lrclib");
        st.write("b|none", false, miss);
        check(st.read("b|none", false).body == null, "store: a miss has no body");
        // "Aa" and "BB" share a 32-bit hash, which the old key was made of
        st.write("Aa", false, entry("one"));
        st.write("BB", false, entry("two"));
        same(st.read("Aa", false).body, "one", "store: keys that share a hashCode stay apart");

        st.write("mine", true, entry(rep("m", 30000)));
        for (int i = 0; i < 12; i++) {
            st.write("song" + i, false, entry(rep("x", 3000)));
            for (File f : dir.listFiles()) f.setLastModified(f.lastModified() - 5000);
        }
        long size = 0;
        for (File f : dir.listFiles()) if (f.getName().endsWith(".lyrics")) size += f.length();
        check(size <= 20000, "store: keeps to its size (" + size + ")");
        check(st.read("song11", false) != null && st.read("song0", false) == null, "store: the oldest go first");
        check(st.read("mine", true) != null, "store: never the user's own");
        File[] files = dir.listFiles();
        for (File f : files) check(!f.getName().endsWith(".tmp"), "store: no temporary files left");
        // damage one of the fetched files, never the user's own: listFiles() comes back in no
        // particular order and the own file can be first
        File victim = null;
        for (File f : files) if (f.getName().endsWith(".lyrics")) { victim = f; break; }
        check(victim != null, "store: there is a fetched entry to damage");
        Files.write(victim.toPath(), "garbage".getBytes("UTF-8"));
        for (int i = 0; i < 12; i++) st.read("song" + i, false);
        st.clearFetched();
        check(st.read("song11", false) == null && st.read("mine", true) != null, "store: clearing keeps the user's own");
    }

    static String toAsk(LyricStore.Entry e, String raw, double dur, long now, String... enabled) {
        return String.join(",", LyricLookup.toAsk(e, LyricLookup.rankOf(e, raw == null ? null : parse(raw), dur), enabled, dur, now));
    }

    static void keeping() {
        long hour = 3600_000L, now = 1000 * hour;
        String[] all = ALL;
        same(toAsk(null, null, 200, now, "lrclib", "amll"), "lrclib,amll", "keep: nothing stored, ask everyone");
        LyricStore.Entry e = new LyricStore.Entry();
        e.savedAt = now - hour;
        e.durationSec = 200;
        e.asked.add("lrclib");
        same(toAsk(e, null, 200, now, "lrclib", "amll"), "amll", "keep: a miss counts per provider, a new one is asked");
        same(toAsk(e, null, 200, now, "lrclib"), "", "keep: a fresh miss is not asked again");
        same(toAsk(e, null, 200, now + 12 * hour, "lrclib"), "lrclib", "keep: a miss does not last forever");
        same(toAsk(e, null, 200, now - 2 * hour, "lrclib"), "lrclib", "keep: nor when the clock was set back");
        e.sure = true;
        e.body = LINES;
        same(toAsk(e, LINES, 200, now, all), "amll,netease", "keep: good line times are only checked for word times");
        e.asked.add("amll");
        e.asked.add("netease");
        same(toAsk(e, LINES, 200, now + 100 * hour, all), "", "keep: good lyrics are left alone for days");
        same(toAsk(e, LINES, 200, now + 500 * hour, "lrclib"), "lrclib", "keep: but looked up again some day");
        same(toAsk(e, YRC, 200, now + 5000 * hour, all), "", "keep: sure word times never need another look");
        e.durationSec = 0;
        same(toAsk(e, YRC, 200, now, "lrclib"), "lrclib", "keep: unless the length was unknown then and is known now");
        e.durationSec = 200;
        e.sure = false;
        same(toAsk(e, YRC, 200, now + 72 * hour, "lrclib"), "lrclib", "keep: doubtful lyrics are looked up again soon");
        e.body = null;
        e.instrumental = true;
        same(toAsk(e, null, 200, now + 72 * hour, "lrclib", "lyricsovh"), "", "keep: an instrumental stays one");
    }

    // ---------------------------------------------------------------- clock

    static void clock() {
        PlayClock c = new PlayClock();
        near(c.position(1000), 0, 0, "clock: zero before the first report");
        c.report(10000, 1000, 1f, 1000, true);
        near(c.position(121000), 130000, 0.5, "clock: keeps counting after a minute without reports");
        c.report(130120, 121000, 1f, 121000, false);
        near(c.position(121000), 130000, 0.5, "clock: a small correction does not show at once");
        near(c.position(124000), 133120, 0.5, "clock: and is gone after a while");
        // jittery reports, as some players send: never backwards, never far off
        Random r = new Random(5);
        double prev = c.position(124000);
        boolean mono = true;
        double worst = 0;
        long truth = 133120;
        for (long t = 124000; t < 184000; t += 16) {
            truth += 16;
            if (r.nextInt(60) == 0) c.report(truth + r.nextInt(300) - 150, t, 1f, t, false);
            double p = c.position(t);
            mono &= p >= prev;
            worst = Math.max(worst, Math.abs(p - truth));
            prev = p;
        }
        check(mono, "clock: jitter never moves the lyrics back");
        check(worst < 260, "clock: and stays near the truth (" + worst + " ms)");
        c.report(20000, 184000, 1f, 184000, false);
        near(c.position(184000), 20000, 0.5, "clock: a seek is followed at once");
        c.report(20900, 185000, 0f, 185000, false);
        near(c.position(185000), 21000, 0.5, "clock: pausing does not step back 100 ms");
        near(c.position(195000), 21000, 0.5, "clock: paused stands still");
        c.report(20900, 195000, 1f, 195000, false);
        near(c.position(195000), 21000, 0.5, "clock: resuming goes on from there");
        c.report(20000, 0, 2f, 200000, true);
        near(c.position(201000), 22000, 0.5, "clock: double speed, and a report without a time counts from now");
        c.setDuration(22500);
        near(c.position(300000), 22500, 0.5, "clock: stops at the end of the song");
        c.report(5000, 999999999, Float.NaN, 300000, true);
        near(c.position(301000), 6000, 0.5, "clock: a time in the future and a broken speed are ignored");
        c.reset();
        near(c.position(400000), 0, 0, "clock: reset");
    }

    // ---------------------------------------------------------------- looking a song up

    /** Plays the servers: a list of URL pieces with an answer and a delay each. */
    static class FakeNet implements LyricLookup.Network {
        static class Rule {
            String url, body;
            int code, delayMs, retryAfter, times = Integer.MAX_VALUE;
        }

        final List<Rule> rules = new ArrayList<>();
        final List<String> log = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean online = true;
        volatile int closed;

        FakeNet on(String url, int code, int delayMs, String body) {
            Rule r = new Rule();
            r.url = url;
            r.code = code;
            r.delayMs = delayMs;
            r.body = body;
            rules.add(r);
            return this;
        }

        FakeNet once(int retryAfter) {
            rules.get(rules.size() - 1).times = 1;
            rules.get(rules.size() - 1).retryAfter = retryAfter;
            return this;
        }

        int asked(String url) {
            int n = 0;
            synchronized (log) {
                for (String s : log) if (s.contains(url)) n++;
            }
            return n;
        }

        @Override
        public boolean online() {
            return online;
        }

        @Override
        public LyricLookup.Http open() {
            return new LyricLookup.Http() {
                private final CountDownLatch shut = new CountDownLatch(1);

                @Override
                public LyricLookup.Reply get(String url, String referer, String etag) throws IOException {
                    log.add(url);
                    Rule hit = null;
                    synchronized (rules) {
                        for (Rule r : rules) if (hit == null && url.contains(r.url) && r.times > 0) hit = r;
                        if (hit != null) hit.times--;
                    }
                    if (hit == null) return new LyricLookup.Reply(404, "{\"message\":\"no\"}", null, 0);
                    try {
                        if (shut.await(hit.delayMs, TimeUnit.MILLISECONDS)) throw new IOException("closed");
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                    if (hit.code == 0) throw new IOException("unreachable");
                    return new LyricLookup.Reply(hit.code, hit.body, "\"tag\"", hit.retryAfter);
                }

                @Override
                public void close() {
                    closed++;
                    shut.countDown();
                }
            };
        }
    }

    /** Collects what a lookup reports, with the time it took. */
    static class Seen implements LyricLookup.Listener {
        final long t0 = System.nanoTime();
        final List<LyricLookup.Answer> answers = new ArrayList<>();
        final List<Long> at = new ArrayList<>();
        int status = -1;
        Set<String> asked;
        final CountDownLatch done = new CountDownLatch(1);

        @Override
        public synchronized void onLyrics(LyricLookup.Answer a) {
            answers.add(a);
            at.add((System.nanoTime() - t0) / 1_000_000);
        }

        @Override
        public synchronized void onNothing(int s) {
            status = s;
        }

        @Override
        public void onDone(Set<String> answered) {
            asked = answered;
            done.countDown();
        }

        Seen await() throws InterruptedException {
            check(done.await(20, TimeUnit.SECONDS), "lookup: finishes");
            return this;
        }

        String sources() {
            StringBuilder sb = new StringBuilder();
            for (LyricLookup.Answer a : answers) sb.append(sb.length() > 0 ? "," : "").append(a.source).append(a.lyrics.wordTimed ? "*" : "");
            return sb.toString();
        }
    }

    static final String[] ALL = {"lrclib", "amll", "netease", "lyricsovh"};
    static final LyricMatch.Song SONG = new LyricMatch.Song("Paper Boats", "The Sample", "", 200);

    static String esc(String s) {
        return s == null ? "null" : "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    static String record(String title, String artist, double dur, String synced, String plain, String file, boolean instrumental) {
        return "{\"id\":1,\"name\":" + esc(title) + ",\"trackName\":" + esc(title) + ",\"artistName\":" + esc(artist) + ",\"albumName\":null,\"duration\":" + dur
                + ",\"instrumental\":" + instrumental + ",\"hasWordSync\":" + (file != null) + ",\"plainLyrics\":" + esc(plain) + ",\"syncedLyrics\":" + esc(synced)
                + ",\"lyricsfile\":" + esc(file) + "}";
    }

    static final String LINES = "[00:10.00]Paper boats on the river\n[00:15.00]Paper boats in the rain\n";

    static String netSongs(String name, String artist, int ms) {
        return "{\"result\":{\"songs\":[{\"id\":77,\"name\":" + esc(name) + ",\"artists\":[{\"id\":1,\"name\":" + esc(artist) + "}],\"album\":{\"name\":\"Al\"},\"duration\":" + ms + "}]},\"code\":200}";
    }

    static final String INDEX = "{\"metadata\":[[\"musicName\",[\"Other Song\"]],[\"artists\",[\"The Sample\"]]],\"rawLyricFile\":\"1-1-a.ttml\"}\n"
            + "{\"metadata\":[[\"musicName\",[\"Paper Boats\",\"\u7EB8\u8239\"]],[\"artists\",[\"The Sample\"]],[\"ttmlAuthorGithubLogin\",[\"timer\"]]],\"rawLyricFile\":\"2-1-b.ttml\"}\n"
            + "{\"metadata\":[[\"musicName\",[\"Paper Boats\"]],[\"artists\",[\"The Sample\"]],[\"ttmlAuthorGithubLogin\",[\"timer2\"]]],\"rawLyricFile\":\"3-1-c.ttml\"}\n"
            + "not json\n{\"metadata\":[[\"musicName\",[\"Paper Boats\"]]],\"rawLyricFile\":\"../../etc/passwd\"}\n";

    static String amllFile(double until) {
        return TT + "<p begin=\"10\" end=\"12\"><span begin=\"10\" end=\"11\">Pa</span><span begin=\"11\" end=\"12\">per</span></p><p begin=\"13\" end=\"" + until + "\"><span begin=\"13\" end=\"" + until + "\">boats</span></p></div></body></tt>";
    }

    static Seen look(FakeNet net, LyricMatch.Song song, String... providers) throws Exception {
        Seen s = new Seen();
        new LyricLookup(net, tempDir()).start(song, providers, 0, s);
        return s.await();
    }

    static void lookup() throws Exception {
        // ---- word sync from LRCLIB, and JSON null is not the word "null"
        FakeNet net = new FakeNet().on("lrclib.net/api/get", 200, 0, record("Paper Boats", "The Sample", 200, LINES, null, LYRICSFILE, false));
        Seen s = look(net, SONG, "lrclib");
        same(s.sources(), "lrclib*", "lrclib: a record with word sync is word timed");
        check(net.asked("api/search") == 0, "lrclib: and nothing more is asked");
        check(net.log.get(0).contains("track_name=Paper+Boats&artist_name=The+Sample&duration=200"), "lrclib: exact request " + net.log.get(0));
        net = new FakeNet().on("lrclib.net/api/get", 200, 0, record("Paper Boats", "The Sample", 200, null, "Paper boats on the river\nin the rain", null, false));
        s = look(net, SONG, "lrclib");
        check(s.answers.size() == 1 && !s.answers.get(0).lyrics.synced && !s.answers.get(0).raw.contains("null"), "lrclib: syncedLyrics null is not a lyric");

        // ---- the search skips other songs, versions and instrumentals
        net = new FakeNet().on("lrclib.net/api/search", 200, 0, "[" + record("Paper Boats", "Somebody Else", 200, LINES, null, null, false) + ","
                + record("Paper Boats (Instrumental)", "The Sample", 200, null, null, null, true) + ","
                + record("Paper Boats (Extended Live)", "The Sample", 420, "[00:30.00]Wrong times here\n[00:40.00]Wrong again\n", null, null, false) + ","
                + record("Paper Boats", "The Sample", 201, LINES, null, null, false) + "]");
        s = look(net, SONG, "lrclib");
        check(s.answers.size() == 1 && s.answers.get(0).raw.equals(LINES), "lrclib: the right record of a search is used");
        net = new FakeNet().on("lrclib.net/api/search", 200, 0, "[" + record("Paper Boats", "Somebody Else", 200, LINES, null, null, false) + "]");
        s = look(net, SONG, "lrclib");
        same(s.status, LyricLookup.NOT_FOUND, "lrclib: another band's song is not found, not shown");
        net = new FakeNet().on("lrclib.net/api/search", 200, 0, "[" + record("Paper Boats (Live)", "The Sample", 230, LINES, null, null, false) + "]");
        s = look(net, SONG, "lrclib");
        check(s.answers.size() == 1 && !s.answers.get(0).lyrics.synced && s.answers.get(0).lyrics.lines.length == 2, "lrclib: a live version lends its words, not its times");
        check(s.answers.get(0).note.contains("another version"), "lrclib: and the note says so");

        // ---- NetEase in the shape the service sends, and in the older one
        for (String yrc : new String[]{"\"yrc\":{\"version\":3,\"lyric\":" + esc(YRC) + "}", "\"yrc\":{\"yrc\":[{\"lyric\":" + esc(YRC) + "}]}"}) {
            net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                    .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"version\":1,\"lyric\":" + esc(LINES) + "}," + yrc
                            + ",\"yromalrc\":{\"lyric\":\"[00:16.00]ye kong xia yu\"}}");
            s = look(net, SONG, "netease");
            same(s.sources(), "netease*", "netease: yrc is word timed");
            same(shape(s.answers.get(0).lyrics.lines[0]), "Hel|lo river stone", "netease: with its spaces as they were");
            same(s.answers.get(0).lyrics.lines[1].sub, "ye kong xia yu", "netease: romanised row attached by time");
            same(shape(parse(s.answers.get(0).raw).lines[0]), "Hel|lo river stone", "netease: what is cached reads back word timed");
        }
        // ---- NetEase translations: tlyric becomes the second line, by time, never the lyric itself
        String TL = "[00:10.00]\u6CB3\u4E0A\u7684\u7EB8\u8239\n[00:15.00]\u96E8\u91CC\u7684\u7EB8\u8239\n";
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "}"
                        + ",\"tlyric\":{\"lyric\":" + esc(TL) + "}}");
        s = look(net, SONG, "netease");
        same(s.answers.get(0).lyrics.lines[0].trans, "\u6CB3\u4E0A\u7684\u7EB8\u8239", "netease: translation attached by time");
        same(s.answers.get(0).lyrics.lines[1].trans, "\u96E8\u91CC\u7684\u7EB8\u8239", "netease: the second line is translated too");
        check(s.answers.get(0).lyrics.lines[0].text.startsWith("Paper"), "netease: the translation is not the lyric");
        same(parse(s.answers.get(0).raw).lines[0].trans, "\u6CB3\u4E0A\u7684\u7EB8\u8239", "netease: translation survives being cached");
        for (LyricLine l : parse(s.answers.get(0).raw).lines) {
            check(l.text.indexOf('\u2063') < 0 && !l.text.contains("\u6CB3"), "netease: no translation marker leaks into the lyric text");
        }
        // romanisation and translation on the same line: both kept, neither replaces the other
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "}"
                        + ",\"romalrc\":{\"lyric\":\"[00:10.00]paper bot on river\"}"
                        + ",\"tlyric\":{\"lyric\":" + esc(TL) + "}}");
        s = look(net, SONG, "netease");
        same(s.answers.get(0).lyrics.lines[0].sub, "paper bot on river", "netease: romanised row still attached");
        same(s.answers.get(0).lyrics.lines[0].trans, "\u6CB3\u4E0A\u7684\u7EB8\u8239", "netease: and the translation with it");
        // a translation that is the lyric repeated, far away in time, or without times: none of it is shown
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "}"
                        + ",\"tlyric\":{\"lyric\":\"[00:10.00]Paper boats on the river\"}}");
        s = look(net, SONG, "netease");
        check(s.answers.get(0).lyrics.lines[0].trans == null, "netease: a translation equal to the lyric is dropped");
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "}"
                        + ",\"tlyric\":{\"lyric\":\"[00:11.40]far away in time\"}}");
        s = look(net, SONG, "netease");
        check(s.answers.get(0).lyrics.lines[0].trans == null && s.answers.get(0).lyrics.lines[1].trans == null,
                "netease: a translation 1.4 s away belongs to no line");
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "}"
                        + ",\"tlyric\":{\"lyric\":\"no times at all\"}}");
        s = look(net, SONG, "netease");
        check(s.answers.get(0).lyrics.lines[0].trans == null, "netease: a translation without times attaches nothing");
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200500))
                .on("song/lyric/v1?id=77", 200, 0, "{\"code\":200,\"lrc\":{\"lyric\":" + esc(LINES) + "},\"tlyric\":{\"lyric\":\"\"}}");
        s = look(net, SONG, "netease");
        check(s.answers.get(0).lyrics.lines[0].trans == null && s.answers.get(0).lyrics.lines[0].text.equals("Paper boats on the river"),
                "netease: an empty translation changes nothing");

        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Totally Other", "Nobody", 95000)).on("song/lyric", 200, 0, "{\"lrc\":{\"lyric\":" + esc(LINES) + "}}");
        s = look(net, SONG, "netease");
        check(s.answers.isEmpty() && net.asked("song/lyric") == 0, "netease: its only hit is another song: nothing");
        net = new FakeNet().on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200000)).on("song/lyric/v1", 200, 0, "{\"nolyric\":true,\"code\":200}");
        same(look(net, SONG, "netease").status, LyricLookup.INSTRUMENTAL, "netease: nolyric means instrumental");
        net = new FakeNet().on("api/search/get?", 200, 0, "{\"code\":-460,\"message\":\"Cheating\"}");
        s = look(net, SONG, "netease");
        check(s.status == LyricLookup.UNAVAILABLE && s.asked.isEmpty(), "netease: a refusal is not a miss");
        net = new FakeNet().on("api/search/get?", 200, 0, "{\"result\":\"35b1748964af8a7c\",\"code\":200}");
        s = look(net, SONG, "netease");
        check(s.status == LyricLookup.UNAVAILABLE && s.asked.isEmpty(), "netease: a scrambled answer is not a miss");

        // ---- a sure line-synced match beats a doubtful word-synced one
        net = new FakeNet().on("lrclib.net/api/get", 200, 30, record("Paper Boats", "The Sample", 200, LINES, null, null, false))
                .on("api/search/get?", 200, 0, netSongs("Paper Boats Again", "The Sample", 200000)).on("song/lyric/v1", 200, 0, "{\"yrc\":{\"lyric\":" + esc(YRC) + "}}");
        s = look(net, SONG, "netease", "lrclib");
        same(s.answers.get(s.answers.size() - 1).source, "lrclib", "rank: the exact match has the last word");

        // ---- AMLL
        net = new FakeNet().on("raw-lyrics-index.jsonl", 200, 0, INDEX).on("raw-lyrics/3-1-c.ttml", 200, 0, amllFile(180)).on("raw-lyrics/2-1-b.ttml", 200, 0, amllFile(180));
        File cache = tempDir();
        LyricLookup lookup = new LyricLookup(net, cache);
        s = new Seen();
        lookup.start(SONG, new String[]{"amll"}, 0, s);
        s.await();
        same(s.sources(), "amll*", "amll: found through its catalogue");
        check(s.answers.get(0).note.contains("timer2") && s.answers.get(0).note.contains("AMLL TTML DB"), "amll: newest file, author credited: " + s.answers.get(0).note);
        same(shape(s.answers.get(0).lyrics.lines[0]), "Pa|per", "amll: syllables");
        same(net.asked("passwd"), 0, "amll: a file name that is a path is ignored");
        List<LyricSources.Hit> hits = lookup.search("paper boats the sample", net.open()).hits;
        check(hits.size() == 2 && hits.get(0).source.equals("amll") && hits.get(0).wordTimed, "amll: found by hand too");
        s = new Seen();
        new LyricLookup(net, cache).start(SONG, new String[]{"amll"}, 0, s);
        s.await();
        check(s.answers.size() == 1 && net.asked("index.jsonl") == 1, "amll: the catalogue is kept on disk");
        net = new FakeNet().on("raw-lyrics-index.jsonl", 200, 0, INDEX).on(".ttml", 200, 0, amllFile(320));
        s = look(net, SONG, "amll");
        check(s.answers.size() == 1 && !s.answers.get(0).lyrics.synced, "amll: words past the end of the track mean another version");
        net = new FakeNet().on("raw-lyrics-index.jsonl", 0, 0, null);
        same(look(net, SONG, "amll").status, LyricLookup.OFFLINE, "amll: no catalogue is not a miss");

        // ---- searching by hand
        net = new FakeNet().on("lrclib.net/api/search?q=paper", 200, 0, "[" + record("Paper Boats", "The Sample", 200, LINES, null, null, false) + ","
                + record("Paper Boats", "The Sample", 200, null, "Paper boats", null, false) + "," + record("Paper Boats", "X", 200, null, null, null, true) + "]")
                .on("raw.githubusercontent.com", 0, 0, null).on("api/search/get?", 200, 0, netSongs("Paper Boats", "The Sample", 200000)).on("song/lyric/v1", 200, 0, "{\"yrc\":{\"lyric\":" + esc(YRC) + "}}");
        LyricLookup.Found f = new LyricLookup(net, tempDir()).search("paper boats", net.open());
        check(f.hits.size() == 3 && !f.unreachable, "search: hits of every provider that answers, without the instrumental (" + f.hits.size() + ")");
        check(f.hits.get(0).source.equals("netease") && f.hits.get(1).synced && !f.hits.get(2).synced, "search: best timed first");
        net = new FakeNet().on("/", 0, 0, null);
        check(new LyricLookup(net, tempDir()).search("paper boats", net.open()).unreachable, "search: says when nobody answers");

        // ---- the reserve
        net = new FakeNet().on("lyrics.ovh/v1/The%20Sample/Paper%20Boats", 200, 0, "{\"lyrics\":\"Paroles de la chanson Paper Boats par The Sample\\nPaper boats\\nin the rain\"}");
        s = look(net, SONG, ALL);
        same(s.sources(), "lyricsovh", "reserve: asked when the others have nothing");
        s = look(net, SONG, "lyricsovh");
        check(s.answers.size() == 1 && s.answers.get(0).lyrics.lines.length == 2, "lyrics.ovh: path escaped, header dropped");

        // ---- speed: a good answer does not wait for a slow provider, a better one still arrives
        net = new FakeNet().on("lrclib.net/api/get", 200, 100, record("Paper Boats", "The Sample", 200, LINES, null, null, false)).on("lrclib.net/api/search", 404, 100, null)
                .on("raw-lyrics-index.jsonl", 200, 1500, INDEX).on(".ttml", 200, 0, amllFile(180)).on("api/search/get?", 200, 4000, "{\"code\":200}");
        s = look(net, SONG, ALL);
        same(s.sources(), "lrclib,amll*", "lookup: line-synced first, word-synced when it comes");
        check(s.at.get(0) < 1000, "lookup: the first after " + s.at.get(0) + " ms although others are slow");
        check(s.at.get(1) >= 1400 && s.at.get(1) < 2600, "lookup: the better one after " + s.at.get(1) + " ms");
        check(net.asked("lyrics.ovh") == 0, "lookup: the reserve is left alone when the answer is good");
        s = new Seen();
        new LyricLookup(net, tempDir()).start(SONG, new String[]{"lrclib"}, LyricsRank.rank(LyricsRank.SYNCED, true), s);
        s.await();
        check(s.answers.isEmpty() && s.status == -1, "lookup: nothing is reported when what is on stage is as good");

        // ---- failures are not misses
        net = new FakeNet().on("lrclib.net", 0, 0, null).on("raw.githubusercontent.com", 0, 0, null).on("music.163.com", 0, 0, null).on("lyrics.ovh", 0, 0, null);
        s = look(net, SONG, ALL);
        check(s.status == LyricLookup.OFFLINE && s.asked.isEmpty(), "offline: says so and remembers nothing");
        net = new FakeNet();
        net.online = false;
        s = look(net, SONG, ALL);
        check(s.status == LyricLookup.OFFLINE && net.log.isEmpty(), "offline: known offline asks nobody");
        net = new FakeNet().on("lrclib.net", 404, 0, "{}").on("raw-lyrics-index.jsonl", 200, 0, INDEX.replace("Paper Boats", "Else")).on("api/search/get?", 0, 0, null).on("lyrics.ovh", 404, 0, "{}");
        s = look(net, SONG, ALL);
        same(s.status, LyricLookup.NOT_FOUND, "miss: some said not found, some failed");
        same(s.asked.toString(), "[amll, lrclib, lyricsovh]", "miss: only definite answers count");
        net = new FakeNet().on("lrclib.net", 500, 0, "oops");
        same(look(net, SONG, "lrclib").status, LyricLookup.UNAVAILABLE, "a broken server is not a miss");
        net = new FakeNet().on("lrclib.net/api/get", 200, 0, record("Paper Boats", "The Sample", 200, null, null, null, true));
        same(look(net, SONG, "lrclib").status, LyricLookup.INSTRUMENTAL, "instrumental: said as such");

        // ---- a busy server is left alone
        net = new FakeNet().on("lrclib.net/api/get", 503, 0, "busy").once(1).on("lrclib.net/api/get", 200, 0, record("Paper Boats", "The Sample", 200, LINES, null, LYRICSFILE, false));
        s = look(net, SONG, "lrclib");
        check(s.answers.size() == 1 && s.at.get(0) >= 950, "503: waits as long as Retry-After says, then asks again");
        net = new FakeNet().on("lrclib.net/api/get", 429, 0, "slow down").once(60);
        lookup = new LyricLookup(net, tempDir());
        s = new Seen();
        lookup.start(SONG, new String[]{"lrclib"}, 0, s);
        same(s.await().status, LyricLookup.UNAVAILABLE, "429: is not a miss");
        s = new Seen();
        lookup.start(SONG, new String[]{"lrclib"}, 0, s);
        s.await();
        same(net.log.size(), 1, "429: the server is not asked again within its minute");

        // ---- skipping through a playlist
        net = new FakeNet().on("lrclib.net/api/get?track_name=Last", 200, 50, record("Last", "The Sample", 200, LINES, null, LYRICSFILE, false)).on("lrclib.net", 200, 8000, "[]")
                .on("raw-lyrics-index.jsonl", 200, 8000, INDEX);
        lookup = new LyricLookup(net, tempDir());
        List<Seen> skipped = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Seen k = new Seen();
            skipped.add(k);
            lookup.start(new LyricMatch.Song("Song " + i, "The Sample", "", 200), new String[]{"lrclib"}, 0, k);
            Thread.sleep(120);
        }
        s = new Seen();
        lookup.start(new LyricMatch.Song("Last", "The Sample", "", 200), new String[]{"lrclib"}, 0, s);
        s.await();
        check(s.answers.size() == 1 && s.at.get(0) < 1500, "skipping: the last song's lyrics after " + s.at.get(0) + " ms");
        check(net.log.size() <= 3, "skipping: songs passed over are hardly asked for (" + net.log.size() + " requests)");
        for (Seen k : skipped) check(k.answers.isEmpty() && k.status == -1 && k.asked == null, "skipping: a dropped lookup stays silent");
        check(net.closed >= 5, "skipping: and its connections are closed");
    }
}
