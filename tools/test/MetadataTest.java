import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The store metadata in fastlane/ is read by F-Droid and IzzyOnDroid, and a wrong file there is
 * found by a reviewer days later instead of by us. These checks are the same ones a reviewer runs
 * by eye: the files exist, the lengths are inside the limits, the changelog matches the version
 * code we are about to release.
 */
public class MetadataTest {
    static int n;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError("FAIL: " + what);
    }

    static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
    }

    static boolean isImage(File f) throws Exception {
        if (!f.isFile() || f.length() < 8) return false;
        byte[] b = Files.readAllBytes(f.toPath());
        boolean png = (b[0] & 255) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean jpg = (b[0] & 255) == 0xFF && (b[1] & 255) == 0xD8;
        return png || jpg;
    }

    public static void main(String[] a) throws Exception {
        Properties v = new Properties();
        v.load(Files.newInputStream(new File("version.properties").toPath()));
        String code = v.getProperty("VERSION_CODE", "").trim();
        String name = v.getProperty("VERSION_NAME", "").trim();
        check(!code.isEmpty() && !name.isEmpty(), "version.properties has a code and a name");

        File dir = new File("fastlane/metadata/android/en-US");
        check(dir.isDirectory(), "fastlane/metadata/android/en-US is there");

        File title = new File(dir, "title.txt");
        check(title.isFile(), "title.txt exists");
        String t = read(title);
        check(!t.isEmpty() && t.length() <= 50, "title is 1 to 50 characters (" + t.length() + ")");

        File shortd = new File(dir, "short_description.txt");
        check(shortd.isFile(), "short_description.txt exists");
        String sd = read(shortd);
        check(!sd.isEmpty() && sd.length() <= 80, "short description is at most 80 characters (" + sd.length() + ")");
        check(!sd.endsWith("."), "short description has no trailing dot, which F-Droid strips anyway");

        File full = new File(dir, "full_description.txt");
        check(full.isFile(), "full_description.txt exists");
        String fd = read(full);
        check(fd.length() >= 200 && fd.length() <= 4000, "full description is 200 to 4000 characters (" + fd.length() + ")");
        check(!fd.contains("\r"), "full description uses plain newlines");

        // the changelog is picked by versionCode, literally, with no padding
        File change = new File(dir, "changelogs/" + code + ".txt");
        check(change.isFile(), "changelogs/" + code + ".txt exists for version " + name + " (" + code + ")");
        String ch = read(change);
        check(!ch.isEmpty() && ch.length() <= 500, "the changelog for " + code + " is at most 500 characters (" + ch.length() + ")");

        File[] all = new File(dir, "changelogs").listFiles();
        List<String> bad = new ArrayList<>();
        if (all != null) for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            if (!f.getName().matches("\\d+\\.txt")) bad.add(f.getName());
            else if (read(f).length() > 500) bad.add(f.getName() + " is over 500 characters");
        }
        check(bad.isEmpty(), "every changelog is <versionCode>.txt and at most 500 characters: " + bad);

        check(isImage(new File(dir, "images/icon.png")), "images/icon.png is a PNG or JPEG");

        File[] shots = new File(dir, "images/phoneScreenshots").listFiles();
        int good = 0;
        if (shots != null) for (File f : shots) if (isImage(f)) good++;
        check(good >= 1, "at least one phone screenshot (" + good + " found)");

        // the README must not name a build from an older version
        String readme = read(new File("README.md"));
        Matcher m = Pattern.compile("LyricMotion-(\\d+\\.\\d+)\\.apk").matcher(readme);
        while (m.find()) {
            check(m.group(1).equals(name), "README names LyricMotion-" + m.group(1) + ".apk but the version is " + name);
        }

        System.out.println("METADATA CHECKS PASSED (" + n + ")");
    }
}
