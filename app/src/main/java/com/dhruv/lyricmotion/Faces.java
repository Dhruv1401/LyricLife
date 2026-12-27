package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Typeface;

import java.util.HashMap;

/** Loads a typeface from the app's assets or from a file the user imported. One cache for both. */
final class Faces {
    private static final HashMap<String, Typeface> CACHE = new HashMap<>();

    private Faces() {
    }

    /** null when the face cannot be read: the caller picks its own fallback. */
    static Typeface get(Context c, String path) {
        if (path == null || path.isEmpty()) return null;
        Typeface t = CACHE.get(path);
        if (t != null) return t;
        try {
            t = path.startsWith("/") ? Typeface.createFromFile(path) : Typeface.createFromAsset(c.getAssets(), path);
        } catch (Throwable e) {
            t = null;
        }
        if (t != null) CACHE.put(path, t);
        return t;
    }
}
