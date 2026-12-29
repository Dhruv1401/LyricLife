package com.dhruv.lyriclife;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.dhruv.lyriclife.core.Update;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Asks GitHub for the newest release: once a day by itself, or at once when asked by hand. */
final class Updater {
    interface Done {
        /** found is null when there is nothing newer; fromNetwork false when the check was skipped */
        void onResult(Update.Found found, boolean fromNetwork);
    }

    private static final long DAY = 24L * 3600L * 1000L;

    private final Context ctx;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closed;

    Updater(Context c) {
        ctx = c.getApplicationContext();
    }

    /** The activity is going away for good: stop asking and end the update thread. */
    void close() {
        closed = true;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    void check(final boolean manual, final Done done) {
        if (closed) return;
        final SharedPreferences p = ctx.getSharedPreferences("lyriclife", Context.MODE_PRIVATE);
        long last = p.getLong("updateCheckedAt", 0L);
        if (!manual && System.currentTimeMillis() - last < DAY) {
            if (done != null) done.onResult(null, false);
            return;
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                String body = null;
                try {
                    body = get(Update.RELEASES);
                } catch (Exception e) {
                    body = null;               // offline, blocked: nothing is said about it
                }
                final String json = body;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (closed) return;
                        if (json == null) {
                            if (done != null) done.onResult(null, false);
                            return;
                        }
                        Update.Found f = Update.check(json, versionName());
                        SharedPreferences.Editor e = p.edit().putLong("updateCheckedAt", System.currentTimeMillis());
                        if (f != null) e.putString("updateFound", f.version + "|" + f.url + "|" + f.apk);
                        else e.remove("updateFound");
                        e.apply();
                        if (done != null) done.onResult(f, true);
                    }
                });
            }
        });
    }

    /** The version running, from the package; "" when the phone cannot say. */
    String versionName() {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "LyricLife (https://github.com/Dhruv1401/LyricLife)");
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < 200_000) {
                out.write(buf, 0, n);
                total += n;
            }
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
