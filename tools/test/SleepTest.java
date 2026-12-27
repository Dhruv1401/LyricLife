import com.dhruv.lyricmotion.core.SleepTimer;

/** Plain-JVM checks for the sleep timer's arithmetic and wording. */
public class SleepTest {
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
        SleepTimer t = new SleepTimer();
        check(!t.on(), "a new timer is off");
        same(t.label(1000L), "Off", "and says Off");
        check(t.leftMs(1000L) == -1L, "no minute timer means no time left");

        // a minute timer
        long now = 1_000_000L;
        t.minutes(30, now);
        check(t.on() && !t.isAtSongEnd(), "30 minutes is on");
        same(t.deadlineMs(), now + 30 * 60000L, "the deadline is now plus 30 minutes");
        same(t.leftMs(now), 30 * 60000L, "30 minutes left at the start");
        same(t.label(now), "30 min", "the row says 30 min");
        check(!t.due(now), "not due at the start");
        check(!t.due(now + 30 * 60000L - 1), "not due a millisecond before");
        check(t.due(now + 30 * 60000L), "due exactly on the deadline");
        check(t.due(now + 40 * 60000L), "still due after it");
        same(t.leftMs(now + 40 * 60000L), 0L, "never negative time left");
        // the label rounds up, so 12 min 1 s says 13 min and 12 min 0 s says 12
        same(t.label(now + 18 * 60000L), "12 min", "12 minutes left");
        same(t.label(now + 18 * 60000L + 1000L), "12 min", "11 min 59 s left still says 12 min");
        same(t.label(now + 29 * 60000L + 59999L), "1 min", "one second left says 1 min");
        same(t.label(now + 30 * 60000L + 5), "Now", "past the deadline says Now");

        // off and the edge values
        t.off();
        check(!t.on(), "off turns it off");
        t.minutes(0, now);
        check(!t.on(), "zero minutes is off");
        t.minutes(-5, now);
        check(!t.on(), "a negative number of minutes is off");
        t.minutes(1, now);
        same(t.label(now), "1 min", "one minute says 1 min");

        // end of song replaces a minute timer and the other way round
        t.atSongEnd();
        check(t.on() && t.isAtSongEnd(), "end of song is on");
        same(t.label(now), "End of song", "and says End of song");
        check(t.leftMs(now) == -1L && !t.due(now), "end of song has no deadline");
        t.minutes(15, now);
        check(t.on() && !t.isAtSongEnd(), "a minute timer replaces end of song");
        t.atSongEnd();
        check(t.isAtSongEnd() && t.deadlineMs() == 0L, "end of song replaces the minute timer");

        // restoring a deadline from the settings
        SleepTimer u = new SleepTimer();
        u.until(now + 60000L);
        same(u.leftMs(now), 60000L, "a restored deadline keeps its time left");
        check(!u.due(now) && u.due(now + 60000L), "a restored deadline comes due on time");
        u.until(now - 5);
        check(u.due(now) && u.leftMs(now) == 0L, "a deadline already past is due at once");

        // the option labels and the list itself
        same(SleepTimer.optionLabel(0), "Off", "option 0 says Off");
        same(SleepTimer.optionLabel(30), "30 min", "option 30 says 30 min");
        check(SleepTimer.MINUTES.length >= 4 && SleepTimer.MINUTES[0] > 0, "at least four minute choices, all positive");
        for (int m : SleepTimer.MINUTES) check(m > 0 && SleepTimer.optionLabel(m).endsWith(" min"), "every option reads as minutes");

        System.out.println((fails == 0 ? "SLEEP CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
