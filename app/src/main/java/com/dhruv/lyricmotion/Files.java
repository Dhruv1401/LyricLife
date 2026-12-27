package com.dhruv.lyricmotion;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Reads and writes documents the user picked. */
final class Files {
    /** The whole text, or null when it cannot be read or is larger than max bytes. */
    static String read(Context c, Uri uri, int max) {
        return text(bytes(c, uri, max));
    }

    static String read(InputStream in, int max) throws java.io.IOException {
        return text(bytes(in, max));
    }

    private static String text(byte[] b) {
        try {
            return b == null ? null : new String(b, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    static byte[] bytes(Context c, Uri uri, int max) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            return in == null ? null : bytes(in, max);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] bytes(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            bo.write(b, 0, n);
            if (bo.size() > max) return null;
        }
        return bo.toByteArray();
    }

    static boolean write(Context c, Uri uri, String text) {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) return false;
            out.write(text.getBytes("UTF-8"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Files() {
    }
}
