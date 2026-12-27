import com.dhruv.lyricmotion.core.*;

/** Words that act, dials that follow the song, and the look file that carries them. */
public class ActsTest {
    static int bad, n;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) {
            bad++;
            System.out.println("FAIL: " + what);
        }
    }

    static String acts(String... lines) throws Exception {
        LyricLine[] l = new LyricLine[lines.length];
        for (int i = 0; i < l.length; i++) {
            String[] w = lines[i].split(" ");
            LyricWord[] ws = new LyricWord[w.length];
            for (int j = 0; j < w.length; j++) ws[j] = new LyricWord(w[j], i * 5 + j * 0.5f, i * 5 + j * 0.5f + 0.5f);
            l[i] = new LyricLine(lines[i], i * 5, i * 5 + 5, ws, "en", 1, null);
        }
        WordActs.mark(l);
        java.lang.reflect.Field f = LyricWord.class.getDeclaredField("act");
        f.setAccessible(true);
        StringBuilder b = new StringBuilder();
        for (LyricLine x : l) for (LyricWord w : x.words) if (f.getInt(w) != 0) b.append(w.text).append(':').append(f.getInt(w)).append(' ');
        return b.toString().trim();
    }

    static void same(String got, String want, String what) {
        check(got.equals(want), what + ": got \"" + got + "\", want \"" + want + "\"");
    }

    public static void main(String[] a) throws Exception {
        same(acts("I keep falling, darling"), "falling,:1", "an inflected word acts");
        same(acts("I will never fall"), "", "not after never");
        same(acts("Don\u2019t you break"), "", "not after don't, with a typeset apostrophe");
        same(acts("Starve the farmer"), "", "never half of another word");
        same(acts("Mera dil hai"), "dil:10", "Hinglish");
        same(acts("\u092E\u0947\u0930\u093E \u0926\u093F\u0932"), "\u0926\u093F\u0932:10", "Hindi");
        same(acts("fall down", "fire", "burn", "light", "burn it all"), "down:1 burn:8", "three lines of rest between acts");
        same(acts("fall", "x", "x", "x", "fall", "burn"), "fall:1 burn:8", "never the same act twice running");

        Look l = new Look();
        l.drive[0] = 1;
        l.drive[3] = 4;
        l.chorus = "impact";
        l.acts = false;
        Look r = Look.fromJson(l.toJson());
        check(r.sameAs(l) && l.copy().sameAs(l), "links, chorus and acts survive the file and a copy");
        check(!new Look().sameAs(l), "and count as a difference");
        Look evil = Look.fromJson("{\"lyricmotion_look\":1,\"follow\":\"glow:nothing x:beat :: glow\",\"chorus\":\"../etc\"}");
        check(evil.chorus.isEmpty() && evil.drive[0] == 0, "nonsense is ignored");
        System.out.println(bad == 0 ? "ACTS CHECKS PASSED (" + n + ")" : bad + " CHECK(S) FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
