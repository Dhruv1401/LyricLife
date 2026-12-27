package com.dhruv.lyricmotion.core;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The update check against the app's own GitHub releases. Pure logic — the network is the caller's —
 * so the version comparison and the parsing are checked on a desktop JVM.
 */
public final class Update {
    public static final String RELEASES = "https://api.github.com/repos/Dhruv1401/LyricMotion/releases/latest";
    public static final String PAGE = "https://github.com/Dhruv1401/LyricMotion/releases/latest";

    /** A newer release than the one running. */
    public static final class Found {
        /** "12.4" */
        public final String version;
        /** the release page */
        public final String url;
        /** the APK asset's download address, "" when the release carries none */
        public final String apk;
        public final String apkName;

        Found(String version, String url, String apk, String apkName) {
            this.version = version;
            this.url = url;
            this.apk = apk;
            this.apkName = apkName;
        }
    }

    private Update() {
    }

    /**
     * Compares two versions number by number: "12.10" is newer than "12.9", "v12.4" equals "12.4",
     * a missing part counts as zero, and a tag with no number at all equals anything.
     */
    public static int compare(String a, String b) {
        int[] x = parts(a), y = parts(b);
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    static int[] parts(String v) {
        if (v == null) return new int[0];
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int i = 0;
        while (i < s.length() && ((s.charAt(i) >= '0' && s.charAt(i) <= '9') || s.charAt(i) == '.')) i++;
        if (i == 0) return new int[0];
        String[] bits = s.substring(0, i).split("\\.");
        int[] out = new int[bits.length];
        for (int k = 0; k < bits.length; k++) {
            try {
                out[k] = Integer.parseInt(bits[k]);
            } catch (NumberFormatException e) {
                out[k] = 0;
            }
        }
        return out;
    }

    /**
     * Reads a GitHub "latest release" answer. Null when there is nothing newer, or when the answer is
     * not a release: a draft, a prerelease, an error object, empty, or not JSON at all.
     */
    public static Found check(String json, String currentVersion) {
        if (json == null || json.trim().isEmpty()) return null;
        Object o = Json.parse(json);
        if (!(o instanceof Map)) return null;
        if (Json.bool(o, "draft") || Json.bool(o, "prerelease")) return null;
        String tag = Json.str(o, "tag_name").trim();
        if (tag.isEmpty()) return null;
        if (compare(tag, currentVersion) <= 0) return null;
        String version = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        String url = Json.str(o, "html_url").trim();
        if (url.isEmpty()) url = PAGE;
        String apk = "", apkName = "";
        List<?> assets = Json.list(o, "assets");
        for (Object a : assets) {
            String n = Json.str(a, "name");
            String u = Json.str(a, "browser_download_url");
            if (n.toLowerCase(Locale.US).endsWith(".apk") && !u.isEmpty()) {
                apk = u;
                apkName = n;
                break;
            }
        }
        return new Found(version, url, apk, apkName);
    }
}
