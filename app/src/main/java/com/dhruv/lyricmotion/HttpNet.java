package com.dhruv.lyricmotion;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

import com.dhruv.lyricmotion.core.LyricLookup;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** The network as {@link LyricLookup} needs it: small GETs that can all be dropped at once. */
final class HttpNet implements LyricLookup.Network {
    private static final int CONNECT_MS = 6000, READ_MS = 8000;
    /** For a server that keeps sending, but too slowly to be of use. */
    private static final long TOTAL_MS = 25000;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    private final Context ctx;
    private final String userAgent;

    HttpNet(Context ctx) {
        this.ctx = ctx;
        String version = "";
        try {
            version = "/" + ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // the app always finds itself; without a version the name still says who asks
        }
        // LRCLIB and GitHub ask callers to say who they are and where to find them
        userAgent = "LyricMotion" + version + " (https://github.com/Dhruv1401/LyricMotion)";
    }

    @Override
    public boolean online() {
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        try {
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) {
            return true;                  // some devices throw here; the request itself will tell
        }
    }

    @Override
    public LyricLookup.Http open() {
        return new Session();
    }

    private final class Session implements LyricLookup.Http {
        private final List<HttpURLConnection> open = new ArrayList<>();
        private boolean closed;

        @Override
        public LyricLookup.Reply get(String url, String referer, String etag) throws IOException {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            synchronized (this) {
                if (closed) throw new IOException("cancelled");
                open.add(c);
            }
            try {
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                c.setRequestProperty("User-Agent", userAgent);
                c.setRequestProperty("Accept", "application/json, text/plain, */*");
                if (referer != null) c.setRequestProperty("Referer", referer);
                if (etag != null) c.setRequestProperty("If-None-Match", etag);
                int code = c.getResponseCode();
                if (code < 0) throw new IOException("not HTTP");
                String body = code == 200 ? read(c.getInputStream()) : null;
                return new LyricLookup.Reply(code, body, c.getHeaderField("ETag"), retryAfter(c));
            } catch (RuntimeException e) {
                throw new IOException(e);      // the platform's client can throw these when closed mid-way
            } finally {
                synchronized (this) {
                    open.remove(c);
                }
                c.disconnect();
            }
        }

        @Override
        public void close() {
            List<HttpURLConnection> all;
            synchronized (this) {
                closed = true;
                all = new ArrayList<>(open);
            }
            for (HttpURLConnection c : all) c.disconnect();
        }
    }

    private static String read(InputStream from) throws IOException {
        long until = System.nanoTime() + TOTAL_MS * 1_000_000L;
        try (InputStream in = from) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("too large");
                if (System.nanoTime() > until) throw new IOException("too slow");
            }
            return out.toString("UTF-8");
        }
    }

    /** Seconds, whether the header gives a number or a date; 0 without one. */
    private static int retryAfter(HttpURLConnection c) {
        int sec = c.getHeaderFieldInt("Retry-After", 0);
        if (sec > 0) return sec;
        long date = c.getHeaderFieldDate("Retry-After", 0);
        return date <= 0 ? 0 : (int) Math.max(1, Math.min(3600, (date - System.currentTimeMillis()) / 1000));
    }
}
