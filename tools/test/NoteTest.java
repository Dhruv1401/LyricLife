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

        // ---- the two-hour snooze after a dismissal
        long now = 5_000_000L;
        long until = NoteText.snoozeUntil(now);
        same(until - now, 2L * 3600L * 1000L, "a snooze lasts two hours");
        check(NoteText.snoozed(until, now), "snoozed right after dismissing");
        check(NoteText.snoozed(until, until - 1), "snoozed a millisecond before it ends");
        check(!NoteText.snoozed(until, until), "not snoozed when it ends");
        check(!NoteText.snoozed(until, until + 1), "not snoozed after it ends");
        check(!NoteText.snoozed(0L, now), "no snooze set means not snoozed");
        check(!NoteText.snoozed(-1L, now), "a negative snooze is not snoozed");
        same(NoteText.snoozeUntil(0L), NoteText.SNOOZE_MS, "a snooze from zero ends two hours later");

        System.out.println((fails == 0 ? "NOTE CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
