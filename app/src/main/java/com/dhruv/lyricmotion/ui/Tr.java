package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The app in other languages. The English text in the code is the key, and assets/lang holds one
 * plain file per language: line n of hi.txt is line n of en.txt in Hindi. A line that is missing or
 * equal shows in English, so a half-finished translation is already useful. tools/test checks that
 * the files line up; docs/TRANSLATING.md says how to add one.
 */
public final class Tr {
    public static final String PREF = "language";
    /** {code, name in the language itself}; "" follows the phone */
    public static final String[][] LANGUAGES = {{"", "Same as the phone"}, {"en", "English"}, {"hi", "\u0939\u093f\u0928\u094d\u0926\u0940"},
            {"es", "Espa\u00f1ol"}, {"pt", "Portugu\u00eas"}, {"id", "Bahasa Indonesia"}};

    private static volatile Map<String, String> words = new HashMap<>();

    private Tr() {
    }

    public static void load(Context c, SharedPreferences p) {
        String code = p.getString(PREF, "");
        if (code == null || code.isEmpty()) code = c.getResources().getConfiguration().getLocales().get(0).getLanguage();
        if ("in".equals(code)) code = "id";             // Java's old name for Indonesian
        Map<String, String> m = new HashMap<>();
        boolean known = false;
        for (String[] l : LANGUAGES) known |= !l[0].isEmpty() && !"en".equals(l[0]) && l[0].equals(code);
        if (known) try (BufferedReader en = open(c, "en"); BufferedReader to = open(c, code)) {
            String a, b;
            while ((a = en.readLine()) != null && (b = to.readLine()) != null) if (!b.trim().isEmpty()) m.put(a.replace("\\n", "\n"), b.replace("\\n", "\n"));
        } catch (IOException e) {
            m.clear();
        }
        words = m;
    }

    private static BufferedReader open(Context c, String code) throws IOException {
        return new BufferedReader(new InputStreamReader(c.getAssets().open("lang/" + code + ".txt"), StandardCharsets.UTF_8));
    }

    /** The text in the user's language, or as it is. */
    public static String t(String english) {
        if (english == null) return null;
        String s = words.get(english);
        return s == null ? english : s;
    }

    /** A sentence with %s in it. The sentence is translated, the values are not. */
    public static String f(String english, Object... values) {
        try {
            return String.format(Locale.ROOT, t(english), values);
        } catch (java.util.IllegalFormatException e) {
            return String.format(Locale.ROOT, english, values);
        }
    }

    public static String current(SharedPreferences p) {
        String code = p.getString(PREF, "");
        for (String[] l : LANGUAGES) if (l[0].equals(code)) return l[1];
        return LANGUAGES[0][1];
    }
}
