import com.dhruv.lyriclife.core.EditorialRun;
import com.dhruv.lyriclife.core.LyricLine;
import com.dhruv.lyriclife.core.LyricWord;
import com.dhruv.lyriclife.core.TextMeasurer;

/** Plain-JVM checks for the editorial page: where the lines, the rule and the words stand. */
public class EditorialTest {
    static int fails = 0, passed = 0;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }

    /** A stand-in for the real measurer: half an em per character, whatever the face. */
    static final TextMeasurer M = new TextMeasurer() {
        public float width(String text, float sizePx) {
            return text.length() * sizePx * 0.5f;
        }
    };

    static LyricLine line(String text, float start, float end, String trans) {
        String[] bits = text.split(" ");
        LyricWord[] words = new LyricWord[bits.length];
        float step = (end - start) / bits.length;
        for (int i = 0; i < bits.length; i++) words[i] = new LyricWord(bits[i], start + i * step, start + (i + 1) * step);
        LyricLine l = new LyricLine(text, start, end, words, "en", 1, null);
        l.trans = trans;
        return l;
    }

    public static void main(String[] a) {
        LyricLine[] lines = {
                line("And the noise began to fade", 10f, 14f, null),
                line("So every word that drifted upward could find a quieter place to rest", 14f, 20f, "\u0924\u093e\u0915\u093f \u0939\u0930 \u0932\u092b\u094d\u091c\u093c"),
                line("Breathe.", 20f, 22f, null),
                line("Until the streetlamps flickered out", 22f, 26f, null)
        };

        for (int[] screen : new int[][]{{1080, 2400}, {720, 1280}, {2220, 1080}, {1600, 2560}}) {
            int w = screen[0], h = screen[1];
            for (int li = 0; li < lines.length; li++) {
                EditorialRun r = EditorialRun.build(lines, li, w, h, M);
                float u = Math.min(w, h);
                check(r.rows.size() >= 1 && r.rows.size() <= 3, "one to three rows, " + w + "x" + h + " line " + li + ": " + r.rows.size());
                check(r.measure <= w - 2 * r.padX + 0.01f, "the measure fits inside the margins");
                check(r.left >= r.padX - 0.01f && r.left + r.measure <= w - r.padX + 0.01f, "the measure is on the page");
                check(r.activeSize > r.ctxSize * 1.6f, "the active line is much larger than its neighbours");
                check(r.prevY < r.ruleY && r.ruleY < r.rowBaseline[0], "previous line, rule, active line, in that order");
                check(r.nextY > r.blockBottom, "the next line sits below the active block");
                check(Math.abs((r.ruleX2 - r.ruleX1) - r.measure) < 0.01f, "the rule spans the measure");
                for (int i = 1; i < r.rowBaseline.length; i++) check(r.rowBaseline[i] > r.rowBaseline[i - 1], "rows run downwards");
                for (EditorialRun.Word wd : r.words) {
                    check(wd.x >= r.left - 0.01f, "a word starts inside the measure");
                    check(wd.x + wd.w <= r.left + r.measure + r.activeSize, "a word ends near the measure");
                    check(wd.y >= r.rowBaseline[0] - 0.01f && wd.y <= r.rowBaseline[r.rowBaseline.length - 1] + 0.01f, "a word sits on one of its rows");
                }
                check(r.footY > r.nextY, "the footer is at the bottom");
                check(r.footY < h, "the footer is on the page");
            }
        }

        // the three steps of the active size
        EditorialRun shortL = EditorialRun.build(lines, 2, 1080, 2400, M);
        EditorialRun std = EditorialRun.build(lines, 0, 1080, 2400, M);
        EditorialRun longL = EditorialRun.build(lines, 1, 1080, 2400, M);
        check(shortL.activeSize > std.activeSize, "a two-word line is set larger");
        check(longL.activeSize < std.activeSize, "a long line is set smaller");

        // a translation pushes the next line down
        EditorialRun withTr = EditorialRun.build(lines, 1, 1080, 2400, M);
        LyricLine noTr = line(lines[1].text, 14f, 20f, null);
        EditorialRun without = EditorialRun.build(new LyricLine[]{noTr}, 0, 1080, 2400, M);
        check(!withTr.trans.isEmpty() && withTr.nextY > without.nextY, "the translation takes room under the active block");

        // the word-level focus and the line progress
        EditorialRun r0 = EditorialRun.build(lines, 0, 1080, 2400, M);
        EditorialRun.Word w0 = r0.words[0];
        check(EditorialRun.wordLit(w0, w0.start - 1f) == 0.42f, "an unsung word is quiet");
        check(EditorialRun.wordLit(w0, w0.end + 0.01f) == 1f, "a sung word is full ink");
        float mid = EditorialRun.wordLit(w0, (w0.start + w0.end) * 0.5f);
        check(mid > 0.42f && mid < 1f, "a word being sung is part way up: " + mid);
        check(r0.progress(9f) == 0f, "before the line the rule is empty");
        check(r0.progress(12f) > 0.49f && r0.progress(12f) < 0.51f, "half way through the line the rule is half full");
        check(r0.progress(15f) == 1f, "after the line the rule is full");

        // edges: the first and last line have no neighbour on one side, and an empty song is safe
        check(EditorialRun.build(lines, 0, 1080, 2400, M).prev.isEmpty(), "the first line has no previous line");
        check(EditorialRun.build(lines, 3, 1080, 2400, M).next.isEmpty(), "the last line has no next line");
        EditorialRun one = EditorialRun.build(new LyricLine[]{line("One", 0f, 1f, null)}, 0, 1080, 2400, M);
        check(one.rows.size() == 1 && one.words.length == 1, "a one-word song lays out");
        check(EditorialRun.build(new LyricLine[0], 0, 1080, 2400, M).rows.size() == 1, "an empty song does not crash");
        EditorialRun nil = EditorialRun.build(null, 0, 1080, 2400, M);
        check(nil.words.length == 0, "a null song does not crash");

        System.out.println((fails == 0 ? "EDITORIAL CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
