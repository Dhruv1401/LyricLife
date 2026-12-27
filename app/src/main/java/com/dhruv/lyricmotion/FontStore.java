package com.dhruv.lyricmotion;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;

import com.dhruv.lyricmotion.core.Look;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Fonts the user brought in: the picked file is copied into the app's own folder, checked that it
 * opens, and listed next to the built-in faces. Kept in the settings as "id, label, path" rows.
 */
final class FontStore {
    private static final String PREF = "userFonts";
    private static final long MAX_BYTES = 4L * 1024L * 1024L;

    private FontStore() {
    }

    /** Reads the saved list into Look.CUSTOM. Called once when the app starts. */
    static void load(Context c, SharedPreferences p) {
        Look.CUSTOM.clear();
        String v = p.getString(PREF, "");
        if (v == null || v.isEmpty()) return;
        for (String row : v.split("\n")) {
            String[] f = row.split("\t");
            if (f.length == 3 && new File(f[2]).isFile()) Look.CUSTOM.add(new String[]{f[0], f[1], f[2], f[2]});
        }
    }

    /** Copies a picked font in, checks it opens; returns the new font id, or null. */
    static String add(Context c, SharedPreferences p, Uri uri, String name) {
        File dir = new File(c.getFilesDir(), "fonts");
        if (!dir.exists() && !dir.mkdirs()) return null;
        File out = new File(dir, "user-" + System.currentTimeMillis() + ".ttf");
        try {
            InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            FileOutputStream fo = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) {
                    in.close();
                    fo.close();
                    out.delete();
                    return null;
                }
                fo.write(buf, 0, n);
            }
            in.close();
            fo.close();
        } catch (Exception e) {
            out.delete();
            return null;
        }
        Typeface t;
        try {
            t = Typeface.createFromFile(out);
        } catch (Throwable e) {
            t = null;
        }
        if (t == null) {
            out.delete();
            return null;
        }
        String id = "user:" + out.getName().replace(".ttf", "");
        Look.CUSTOM.add(new String[]{id, label(name, out.getName()), out.getAbsolutePath(), out.getAbsolutePath()});
        save(p);
        return id;
    }

    private static String label(String name, String fallback) {
        String s = name == null ? "" : name.trim();
        int cut = s.lastIndexOf('/');
        if (cut >= 0) s = s.substring(cut + 1);
        int dot = s.lastIndexOf('.');
        if (dot > 0) s = s.substring(0, dot);
        if (s.length() > 24) s = s.substring(0, 24);
        return s.isEmpty() ? fallback : s;
    }

    private static void save(SharedPreferences p) {
        StringBuilder sb = new StringBuilder();
        for (String[] f : Look.CUSTOM) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]);
        }
        p.edit().putString(PREF, sb.toString()).apply();
    }
}
