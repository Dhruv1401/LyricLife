import com.dhruv.lyricmotion.core.NoteText;

/** Plain-JVM checks for the wording of the notification line. */
public class NoteTest {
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
        same(NoteText.title("Paper Boats", "The Sample"), "Paper Boats \u2014 The Sample", "title and artist");
        same(NoteText.title("Paper Boats", ""), "Paper Boats", "title only");
        same(NoteText.title("", "The Sample"), "The Sample", "artist only");
        same(NoteText.title("", ""), "", "neither");
        same(NoteText.title(null, null), "", "null is empty, never the word null");
        same(NoteText.title("  Paper Boats  ", "  The Sample  "), "Paper Boats \u2014 The Sample", "spaces trimmed");

        same(NoteText.body("paper boats on the river", null), "paper boats on the river", "line only");
        same(NoteText.body("paper boats", "\u6CB3\u4E0A\u7684\u7EB8\u8239"), "paper boats\n\u6CB3\u4E0A\u7684\u7EB8\u8239", "line and translation");
        same(NoteText.body("paper boats", "paper boats"), "paper boats", "a translation equal to the line is not repeated");
        same(NoteText.body("Paper Boats", "paper boats"), "Paper Boats", "the same in another case is not repeated");
        same(NoteText.body("paper boats", "  "), "paper boats", "a blank translation is nothing");
        same(NoteText.body(null, null), "", "null line and translation");
        same(NoteText.body("", "\u6CB3\u4E0A\u7684\u7EB8\u8239"), "\u6CB3\u4E0A\u7684\u7EB8\u8239", "a translation with no line still shows");
        same(NoteText.body("  paper boats  ", "  \u6CB3\u4E0A\u7684\u7EB8\u8239  "), "paper boats\n\u6CB3\u4E0A\u7684\u7EB8\u8239", "spaces trimmed on both");
        check(!NoteText.body("line", "trans").contains("null"), "never the word null");

        System.out.println((fails == 0 ? "NOTE CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
