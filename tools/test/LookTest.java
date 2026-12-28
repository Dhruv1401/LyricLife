import com.dhruv.lyriclife.core.*;

/** Look files must round-trip, and a bad file must never produce a broken look. */
public class LookTest {
    static int n;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError("FAIL: " + what);
    }

    public static void main(String[] a) throws Exception {
        for (Look l : Look.builtIns()) {
            Look r = Look.fromJson(l.toJson());
            check(r != null && r.sameAs(l) && r.name.equals(l.name), "round trip " + l.name + "\n" + l.toJson());
            check(l.copy().sameAs(l), "copy " + l.name);
        }
        Look q = new Look();
        q.name = "He said \"go\" \\ फिर";
        check(Look.fromJson(q.toJson()).name.equals(q.name), "quotes, backslash and Devanagari in a name");
        for (Look.Knob k : Look.KNOBS) {
            check(k.def >= k.min && k.def <= k.max, k.key + " default in range");
            check(Math.abs(new Look().num(k.key) - k.def) < 1e-6, k.key + " field default matches its knob");
            Look x = new Look().num(k.key, 999f);
            check(x.num(k.key) == k.max, k.key + " is wired and clamps");
            check(!x.sameAs(new Look()) || k.max == k.def, k.key + " counts as a difference");
        }
        for (String f : Look.FLAGS) check(new Look().flag(f, !new Look().flag(f)).flag(f) != new Look().flag(f), f + " is wired");
        for (String bad : new String[]{"", "{}", "[]", "hello", "{\"name\":\"x\"}", "{\"lyriclife_look\":1", "{\"lyriclife_look\":{\"a\":1}}", null})
            check(Look.fromJson(bad) == null, "rejects " + bad);
        Look e = Look.fromJson("{\"lyriclife_look\":9,\"typeScale\":1e9,\"motion\":\"NaN\",\"entrance\":\"rm\",\"mode\":\"../x\",\"font\":\"zzz\",\"colors\":\"red\",\"future\":3}");
        check(e != null && e.typeScale == 1.6f && e.motion == 1f && e.entrance.equals("auto") && e.mode.equals("auto") && e.font.equals("auto"), "hostile values fall back");
        BeatGrid g = new BeatGrid(120f, 1f, 1f, BeatGrid.SRC_TAP);
        check(Math.abs(g.phase(1.25f) - 0.5f) < 1e-4 && g.index(1.6f) == 1 && g.index(0.9f) == -1 && !BeatGrid.NONE.known(), "beat grid");
        for (int i = 0; i < 3000; i++) {
            Look s = Look.surprise(new java.util.Random(i));
            check(Look.fromJson(s.toJson()).sameAs(s), "a surprise survives saving " + s.toJson());
        }
        files();
        System.out.println("LOOK CHECKS PASSED (" + n + ")");
    }

    /** Every contributed look: valid, credited, uniquely named, and free of keys nobody reads. */
    static void files() throws Exception {
        java.io.File dir = new java.io.File("app/src/main/assets/looks");
        java.io.File[] all = dir.listFiles();
        check(all != null && all.length > 0, "run from the project folder: " + dir + " not found");
        java.util.Set<String> names = new java.util.HashSet<>(), known = keys(new Look().toJson());
        known.add("author");
        known.add("chorus");        // written only when set
        known.add("follow");
        known.add("edition");    // written only when it is not margin
        for (Look l : Look.builtIns()) names.add(l.name.toLowerCase());
        for (java.io.File f : all) {
            String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"), at = f.getName() + ": ";
            Look l = Look.fromJson(text);
            check(l != null, at + "is not a look (is it valid JSON with \"lyriclife_look\": 1?)");
            check(!l.name.trim().isEmpty() && l.name.length() <= 24, at + "needs a name of up to 24 letters");
            check(names.add(l.name.toLowerCase()), at + "the name \"" + l.name + "\" is taken");
            check(!l.author.isEmpty(), at + "needs an author");
            check(f.getName().equals(l.name.toLowerCase().replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "-") + ".look.json"), at + "should be named after the look");
            for (String k : keys(text)) {
                check(known.contains(k), at + "unknown key \"" + k + "\"");
                check(value(text, k).equals(value(l.toJson(), k)), at + k + " " + value(text, k) + " is not allowed; it would become " + value(l.toJson(), k));
            }
        }
    }

    static java.util.Set<String> keys(String json) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(\\w+)\"\\s*:").matcher(json);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    static String value(String json, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*(\"[^\"]*\"|[^,\\s}]+)").matcher(json);
        return m.find() ? m.group(1) : "";
    }
}
