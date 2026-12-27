import com.dhruv.lyricmotion.core.Update;

/** Plain-JVM checks for the update check's version comparison and release parsing. */
public class UpdateTest {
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

    static String release(String tag, boolean draft, boolean pre, String apk) {
        return "{\"tag_name\":\"" + tag + "\",\"name\":\"LyricMotion " + tag + "\",\"draft\":" + draft + ",\"prerelease\":" + pre
                + ",\"html_url\":\"https://github.com/Dhruv1401/LyricMotion/releases/tag/" + tag + "\",\"assets\":["
                + (apk == null ? "" : "{\"name\":\"" + apk + "\",\"browser_download_url\":\"https://example.test/" + apk + "\"}")
                + "]}";
    }

    public static void main(String[] args) {
        // ---- comparison
        check(Update.compare("12.4", "12.3") > 0, "12.4 is newer than 12.3");
        check(Update.compare("12.3", "12.4") < 0, "12.3 is older than 12.4");
        same(Update.compare("12.4", "12.4"), 0, "the same version is equal");
        same(Update.compare("v12.4", "12.4"), 0, "a leading v does not matter");
        check(Update.compare("12.10", "12.9") > 0, "12.10 is newer than 12.9 (numbers, not text)");
        check(Update.compare("13.0", "12.9") > 0, "13.0 is newer than 12.9");
        same(Update.compare("12", "12.0"), 0, "a missing part counts as zero");
        check(Update.compare("12.4.1", "12.4") > 0, "a third part makes it newer");
        same(Update.compare("12.4-beta1", "12.4"), 0, "a suffix after the numbers is ignored");
        check(Update.compare("", "12.4") < 0, "an empty version is older than any real one");
        check(Update.compare(null, "12.4") < 0, "a null version is older than any real one");
        check(Update.compare("abc", "12.4") < 0, "a tag with no number is older than any real one");
        check(Update.compare("12.4", "") > 0, "a real version is newer than an unreadable one");

        // ---- a newer release
        Update.Found f = Update.check(release("v12.5", false, false, "LyricMotion-12.5.apk"), "12.4");
        check(f != null, "a newer release is found");
        if (f != null) {
            same(f.version, "12.5", "the version has no leading v");
            same(f.apk, "https://example.test/LyricMotion-12.5.apk", "the apk asset is picked");
            same(f.apkName, "LyricMotion-12.5.apk", "and its name");
            check(f.url.contains("/releases/tag/v12.5"), "the release page is the url");
        }
        // ---- the same version, an older one
        check(Update.check(release("v12.4", false, false, null), "12.4") == null, "the same version is not an update");
        check(Update.check(release("v12.3", false, false, null), "12.4") == null, "an older version is not an update");
        // ---- not a release at all
        check(Update.check(release("v12.5", true, false, null), "12.4") == null, "a draft is not an update");
        check(Update.check(release("v12.5", false, true, null), "12.4") == null, "a prerelease is not an update");
        check(Update.check("{\"message\":\"API rate limit exceeded\"}", "12.4") == null, "an error object is not an update");
        check(Update.check("", "12.4") == null, "empty is not an update");
        check(Update.check(null, "12.4") == null, "null is not an update");
        check(Update.check("not json at all", "12.4") == null, "a page that is not JSON is not an update");
        check(Update.check("{\"tag_name\":\"\"}", "12.4") == null, "a release with no tag is not an update");
        // ---- a release with no asset or no page still offers the release
        Update.Found g = Update.check(release("v12.6", false, false, null), "12.4");
        check(g != null && g.apk.isEmpty(), "a release with no apk is still an update, without an asset");
        Update.Found h = Update.check("{\"tag_name\":\"v12.7\"}", "12.4");
        check(h != null && !h.url.isEmpty(), "a release with no page falls back to the releases page");

        System.out.println((fails == 0 ? "UPDATE CHECKS PASSED (" + passed + ")" : fails + " CHECK(S) FAILED"));
        if (fails != 0) System.exit(1);
    }
}
