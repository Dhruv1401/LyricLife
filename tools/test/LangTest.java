import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The language files: every line in step with the English one, values and breaks in place, and no key that the code has lost. */
public final class LangTest {
    static int n, bad;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) {
            bad++;
            System.out.println("FAILED: " + what);
        }
    }

    static String marks(String s) {
        StringBuilder b = new StringBuilder();
        Matcher m = Pattern.compile("%.|\\\\n").matcher(s);
        while (m.find()) b.append(m.group());
        return b.toString();
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("app/src/main/assets/lang");
        List<String> en = Files.readAllLines(new File(dir, "en.txt").toPath(), StandardCharsets.UTF_8);
        check(new HashSet<>(en).size() == en.size(), "en.txt has the same line twice");
        String tr = new String(Files.readAllBytes(new File("app/src/main/java/com/dhruv/lyricmotion/ui/Tr.java").toPath()), StandardCharsets.UTF_8);
        String loc = new String(Files.readAllBytes(new File("app/src/main/res/xml/locales.xml").toPath()), StandardCharsets.UTF_8);
        for (File f : dir.listFiles()) {
            List<String> to = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            String code = f.getName().replace(".txt", "");
            check(tr.contains("{\"" + code + "\""), code + " is not in LANGUAGES in Tr.java");
            check(loc.contains("\"" + code + "\""), code + " is not in res/xml/locales.xml");
            check(to.size() == en.size(), f.getName() + " has " + to.size() + " lines, en.txt has " + en.size());
            for (int i = 0; i < Math.min(to.size(), en.size()); i++) if (!to.get(i).trim().isEmpty()) check(marks(en.get(i)).equals(marks(to.get(i))), f.getName() + " line " + (i + 1) + ": %s or \\n differ from the English line");
        }
        // every key still stands in the code, so a reworded text cannot lose its translations silently
        StringBuilder src = new StringBuilder();
        List<File> todo = new ArrayList<>();
        todo.add(new File("app/src/main/java"));
        while (!todo.isEmpty()) {
            File f = todo.remove(todo.size() - 1);
            if (f.isDirectory()) for (File c : f.listFiles()) todo.add(c);
            else src.append(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        Matcher m = Pattern.compile("\\\\u([0-9A-Fa-f]{4})").matcher(src.toString().replaceAll("\"\\s*\\+\\s*\"", ""));
        StringBuffer flat = new StringBuffer();
        while (m.find()) m.appendReplacement(flat, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        m.appendTail(flat);
        String all = flat.toString();
        for (String s : en) check(all.contains("\"" + s.replace("\"", "\\\"") + "\""), "no longer in the code: " + s);
        System.out.println(n + " checks, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
