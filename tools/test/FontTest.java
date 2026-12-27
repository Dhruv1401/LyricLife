import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.Vibe;

/** Plain-JVM checks for fonts the user imported: the list, the look and the saved file. */
public class FontTest {
    static int fails = 0, passed = 0;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) {
        int base = Look.FONTS.length;
        check(Look.allFonts().size() == base, "only the built-in faces at first");

        Look.CUSTOM.add(new String[]{"user:abc", "My Font", "/tmp/my-font.ttf", "/tmp/my-font.ttf"});
        check(Look.allFonts().size() == base + 1, "an imported font joins the list");
        check("My Font".equals(Look.allFonts().get(base)[1]), "and comes after the built-ins");

        Look l = new Look();
        l.font = "user:abc";
        Vibe v = l.apply(Vibe.of(Vibe.CALM));
        check("/tmp/my-font.ttf".equals(v.displayFont) && "/tmp/my-font.ttf".equals(v.textFont),
                "the look uses the imported face for display and text");

        Look back = Look.fromJson(l.toJson());
        check(back != null && "user:abc".equals(back.font), "a saved look keeps the imported font id");

        Look unknown = Look.fromJson("{\"lyricmotion_look\":1,\"font\":\"user:nope\"}");
        check(unknown != null && "user:nope".equals(unknown.font), "an unknown user font id is kept as written");
        Vibe fallback = unknown.apply(Vibe.of(Vibe.CALM));
        check(!"user:nope".equals(fallback.displayFont), "a missing imported face falls back to the built-in choice");

        Look bad = Look.fromJson("{\"lyricmotion_look\":1,\"font\":\"zzz\"}");
        check(bad != null && !"zzz".equals(bad.font), "a font id that is neither built in nor a user font is dropped");

        // the font is gone from the list: the look no longer draws with it
        Look.CUSTOM.clear();
        Vibe gone = l.apply(Vibe.of(Vibe.CALM));
        check(!"/tmp/my-font.ttf".equals(gone.displayFont), "without the imported font the look falls back");

        // built-in faces still work exactly as before
        Look b = new Look();
        b.font = "anton";
        Vibe vb = b.apply(Vibe.of(Vibe.HYPE));
        check("fonts/Anton-Regular.ttf".equals(vb.displayFont), "a built-in face still resolves");

        System.out.println((fails == 0 ? "FONT CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
