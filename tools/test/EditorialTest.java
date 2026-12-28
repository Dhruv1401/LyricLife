import com.dhruv.lyriclife.core.EditorialRun;
import com.dhruv.lyriclife.core.Look;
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
                line("Until the streetlamps flickered out", 22f, 26f, null),
                line("We turned left at the corner light", 26f, 30f, null),
                line("Stay, stay, stay", 30f, 34f, null),
                line("Hold on just a little longer", 34f, 38f, null)
        };

        for (EditorialRun.Edition ed : EditorialRun.EDITIONS) {
            for (int[] screen : new int[][]{{1080, 2400}, {720, 1280}, {2220, 1080}, {1600, 2560}}) {
                int w = screen[0], h = screen[1];
                for (int li = 0; li < lines.length; li++) {
                    EditorialRun r = EditorialRun.build(lines, li, w, h, M, ed);
                    String tag = ed.id + " " + w + "x" + h + " line " + li;
                    check(r.rows.size() >= 1 && r.rows.size() <= 3, "one to three rows, " + tag);
                    check(r.measure <= w - 2 * r.padX + 0.01f, "the measure fits inside the margins, " + tag);
                    check(r.left >= r.padX - 0.01f && r.left + r.measure <= w - r.padX + 0.01f, "the measure is on the page, " + tag);
                    check(r.activeSize > r.ctxSize * 1.6f, "the active line is much larger than its neighbours, " + tag);
                    check(r.above[0].y < r.ruleY && r.ruleY < r.rowBaseline[0], "previous line, rule, active line, " + tag);
                    check(r.below[0].y > r.blockBottom, "the next line sits below the active block, " + tag);
                    check(Math.abs((r.ruleX2 - r.ruleX1) - r.measure) < 0.01f, "the rule spans the measure, " + tag);
                    for (int i = 1; i < r.rowBaseline.length; i++) check(r.rowBaseline[i] > r.rowBaseline[i - 1], "rows run downwards, " + tag);
                    for (EditorialRun.Word wd : r.words) {
                        check(wd.x >= r.left - 0.01f, "a word starts inside the measure, " + tag);
                        check(wd.x + wd.w <= r.left + r.measure + r.activeSize, "a word ends near the measure, " + tag);
                    }
                    check(r.footY > r.below[0].y, "the footer is below the page, " + tag);
                    check(r.footY < h, "the footer is on the page, " + tag);
                    // the lines further out are smaller and quieter
                    for (int d = 1; d < 3; d++) {
                        check(r.above[d].alpha < r.above[d - 1].alpha, "higher lines are quieter, " + tag);
                        check(r.above[d].size < r.above[d - 1].size, "higher lines are smaller, " + tag);
                        check(r.above[d].y < r.above[d - 1].y, "higher lines are higher, " + tag);
                        check(r.below[d].y > r.below[d - 1].y, "lower lines are lower, " + tag);
                    }
                }
            }
        }

        // the three steps of the active size
        EditorialRun shortL = EditorialRun.build(lines, 2, 1080, 2400, M);
        EditorialRun std = EditorialRun.build(lines, 0, 1080, 2400, M);
        EditorialRun longL = EditorialRun.build(lines, 1, 1080, 2400, M);
        check(shortL.activeSize > std.activeSize, "a two-word line is set larger");
        check(longL.activeSize < std.activeSize, "a long line is set smaller");

        // context lines really are the neighbours, three each way
        EditorialRun mid = EditorialRun.build(lines, 3, 1080, 2400, M);
        check(mid.above[0].text.equals(lines[2].text) && mid.above[2].text.equals(lines[0].text), "the lines above are the three before it");
        check(mid.below[0].text.equals(lines[4].text) && mid.below[2].text.equals(lines[6].text), "the lines below are the three after it");
        check(mid.above[2].alpha > 0.05f, "the furthest line is still faintly there");

        // a translation pushes the next line down
        EditorialRun withTr = EditorialRun.build(lines, 1, 1080, 2400, M);
        LyricLine noTr = line(lines[1].text, 14f, 20f, null);
        EditorialRun without = EditorialRun.build(new LyricLine[]{noTr}, 0, 1080, 2400, M);
        check(!withTr.trans.isEmpty() && withTr.below[0].y > without.below[0].y, "the translation takes room under the active block");

        // the word-level focus and the line progress
        EditorialRun r0 = EditorialRun.build(lines, 0, 1080, 2400, M);
        EditorialRun.Word w0 = r0.words[0];
        check(EditorialRun.wordLit(w0, w0.start - 1f) == 0.42f, "an unsung word is quiet");
        check(EditorialRun.wordLit(w0, w0.end + 0.01f) == 1f, "a sung word is full ink");
        float half = EditorialRun.wordLit(w0, (w0.start + w0.end) * 0.5f);
        check(half > 0.42f && half < 1f, "a word being sung is part way up: " + half);
        check(r0.progress(9f) == 0f, "before the line the rule is empty");
        check(r0.progress(12f) > 0.49f && r0.progress(12f) < 0.51f, "half way through the line the rule is half full");
        check(r0.progress(15f) == 1f, "after the line the rule is full");

        // editions differ the way they say they do
        EditorialRun idx = EditorialRun.build(lines, 0, 1080, 2400, M, EditorialRun.INDEX);
        check(!idx.number.isEmpty() && idx.number.equals("01"), "Index numbers its lines");
        check(EditorialRun.build(lines, 0, 1080, 2400, M, EditorialRun.MARGIN).number.isEmpty(), "Margin Notes does not");
        check(EditorialRun.PAPERBACK.light && EditorialRun.PROOF.light, "Paperback and Proof are pale pages");
        check(!EditorialRun.MARGIN.light && !EditorialRun.INDEX.light, "Margin Notes and Index are dark pages");
        EditorialRun big = EditorialRun.build(lines, 0, 1080, 2400, M, EditorialRun.OVERSIZED);
        check(EditorialRun.OVERSIZED.upper && big.activeSize > std.activeSize, "Oversized is bigger than Margin Notes");
        check(String.join(" ", big.rows).equals("AND THE NOISE BEGAN TO FADE"), "Oversized really is in capitals: " + big.rows);
        check(EditorialRun.MARGIN.ruleOn && !EditorialRun.PAPERBACK.ruleOn, "only some editions draw the rule");

        // edges
        check(EditorialRun.build(lines, 0, 1080, 2400, M).above[0].text.isEmpty(), "the first line has no line above it");
        check(EditorialRun.build(lines, 6, 1080, 2400, M).below[0].text.isEmpty(), "the last line has no line below it");
        EditorialRun one = EditorialRun.build(new LyricLine[]{line("One", 0f, 1f, null)}, 0, 1080, 2400, M);
        check(one.rows.size() == 1 && one.words.length == 1, "a one-word song lays out");
        check(EditorialRun.build(new LyricLine[0], 0, 1080, 2400, M).rows.size() == 1, "an empty song does not crash");
        check(EditorialRun.build(null, 0, 1080, 2400, M).words.length == 0, "a null song does not crash");

        // a look remembers its edition
        Look lk = new Look();
        lk.edition = "proof";
        Look back = Look.fromJson(lk.toJson());
        check(back != null && "proof".equals(back.edition), "a saved look keeps its edition");
        check("margin".equals(Look.fromJson("{\"lyriclife_look\":1}").edition), "a look with no edition prints Margin Notes");

        System.out.println((fails == 0 ? "EDITORIAL CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
