package com.dhruv.lyriclife;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.dhruv.lyriclife.core.PlayClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Follows whatever is playing, in any player, through the active media sessions: title, artist,
 * length, cover, play state and position. Every session is watched, so starting music in another
 * app moves the stage there. Use it from the main thread.
 */
public class MediaWatcher {

    public interface Listener {
        /** Current track, or null when nothing is active. Called again when its cover or length arrives. */
        void onTrack(TrackInfo track);

        void onPlayback(boolean playing);
    }

    /** Gives the renderer the current playback position. */
    public interface Clock {
        float positionSec();
    }

    private static final int MAX_ART = 1024, MAX_ART_BYTES = 6 * 1024 * 1024;
    private static final int SEEN = 8;
    /** Players say where they are when something changes; this catches the ones that forget to. */
    private static final long POLL_MS = 1000;
    /** Between two songs many players have no title for a moment. */
    private static final long GAP_MS = 900;

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ComponentName cn;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final SharedPreferences prefs;
    private MediaSessionManager msm;
    private boolean started;
    private volatile boolean closed;

    private final Map<MediaSession.Token, Watch> sessions = new LinkedHashMap<>();
    private Watch current;
    private final PlayClock clock = new PlayClock();
    private long polledAt;
    private Boolean toldPlaying;
    private TrackInfo told;
    private String artUri;
    private Bitmap uriArt;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override
                public void onActiveSessionsChanged(List<MediaController> controllers) {
                    refresh();
                }
            };

    /** One session and what it last said. */
    private final class Watch extends MediaController.Callback {
        final MediaController c;
        boolean playing;

        Watch(MediaController controller) {
            c = controller;
            playing = isPlaying(c.getPlaybackState());
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            if (this == current) emitTrack(metadata);
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            boolean was = playing;
            playing = isPlaying(state);
            if (this == current) {
                report(state, false);
                if (was && !playing) choose(null);
                emitPlaying();
            } else if (playing && !was) choose(this);
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    }

    public MediaWatcher(Context context, Listener listener) {
        this.ctx = context.getApplicationContext();
        this.listener = listener;
        this.cn = new ComponentName(context, NowPlayingListener.class);
        this.prefs = this.ctx.getSharedPreferences("lyriclife", Context.MODE_PRIVATE);
    }

    public boolean hasAccess() {
        if (android.os.Build.VERSION.SDK_INT < 27) {        // Android 8.0 has no call for this
            String on = android.provider.Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (on != null) for (String s : on.split(":")) if (cn.equals(ComponentName.unflattenFromString(s))) return true;
            return false;
        }
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationListenerAccessGranted(cn);
    }

    /** Throws SecurityException when notification access is not granted. */
    public void start() {
        if (started) return;
        if (!hasAccess()) throw new SecurityException("Notification access is not granted");
        msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (msm == null) return;
        msm.addOnActiveSessionsChangedListener(sessionsListener, cn, handler);
        started = true;
        told = null;
        toldPlaying = null;
        refresh();
    }

    public void stop() {
        if (!started) return;
        started = false;
        handler.removeCallbacks(nothing);
        handler.removeCallbacks(lookAgain);
        msm.removeOnActiveSessionsChangedListener(sessionsListener);
        for (Watch w : sessions.values()) w.c.unregisterCallback(w);
        sessions.clear();
        current = null;
    }

    /**
     * The activity is going away for good: stop watching and end the cover-art thread. After this
     * the watcher cannot be started again; a new activity makes a new one.
     */
    public void close() {
        closed = true;
        stop();
        handler.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }

    // ------------------------------------------------------------------ which player

    private static boolean isPlaying(PlaybackState s) {
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    private void refresh() {
        if (!started) return;
        List<MediaController> list;
        try {
            list = msm.getActiveSessions(cn);
        } catch (SecurityException e) {     // access was taken away while running
            list = new ArrayList<>();
        }
        Map<MediaSession.Token, Watch> now = new LinkedHashMap<>();
        for (MediaController c : list) {
            Watch w = sessions.remove(c.getSessionToken());
            if (w == null) {
                w = new Watch(c);
                c.registerCallback(w, handler);
            }
            now.put(c.getSessionToken(), w);
            remember(c.getPackageName());
        }
        for (Watch gone : sessions.values()) gone.c.unregisterCallback(gone);
        sessions.clear();
        sessions.putAll(now);
        choose(null);
    }

    /**
     * The app the user picked wins while it has a session. Otherwise: what has just started, then
     * what is playing already, then what we were following, then the most recent session.
     */
    private void choose(Watch justStarted) {
        Watch best = null;
        String wanted = prefs.getString("playerPkg", "");
        if (wanted != null && !wanted.isEmpty()) {
            for (Watch w : sessions.values()) if (wanted.equals(w.c.getPackageName()) && (best == null || w.playing && !best.playing)) best = w;
        }
        if (best == null) best = justStarted;
        if (best == null && sessions.containsValue(current) && current.playing) best = current;
        if (best == null) for (Watch w : sessions.values()) if (w.playing) {
            best = w;
            break;
        }
        if (best == null && sessions.containsValue(current)) best = current;
        if (best == null && !sessions.isEmpty()) best = sessions.values().iterator().next();
        boolean other = best != current;
        current = best;
        if (current == null) {
            clock.reset();
            emitTrack(null);
        } else if (other || told == null) {
            emitTrack(current.c.getMetadata());
            report(current.c.getPlaybackState(), true);
        }
        emitPlaying();
    }

    private void emitPlaying() {
        boolean on = isPlaying();
        if (toldPlaying != null && toldPlaying == on) return;
        toldPlaying = on;
        listener.onPlayback(on);
    }

    // ------------------------------------------------------------------ what it plays

    private final Runnable nothing = new Runnable() {
        @Override
        public void run() {
            told = null;
            if (started) listener.onTrack(null);
        }
    };

    private final Runnable lookAgain = new Runnable() {
        @Override
        public void run() {
            if (started && current != null) emitTrack(current.c.getMetadata());
        }
    };

    private static String first(MediaMetadata md, String... keys) {
        for (String k : keys) {
            String v = md.getString(k);
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return null;
    }

    private void emitTrack(MediaMetadata md) {
        String title = md == null ? null : first(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        handler.removeCallbacks(nothing);
        if (title == null) {
            handler.postDelayed(nothing, told == null ? 0 : GAP_MS);
            return;
        }
        String artist = first(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        long length = Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        Bitmap art = null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON})
            if (art == null) art = md.getBitmap(k);
        String uri = art != null ? null : first(md, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
        String pkg = current.c.getPackageName();
        if (art == null && uri != null && uri.equals(artUri)) art = uriArt;
        // the notification follows a moment later, so what it shows now may still be the last song's
        boolean fromNotification = art == null;
        if (art == null) art = NowPlayingListener.artFor(pkg);
        art = capArt(art);
        TrackInfo t = new TrackInfo(title, artist, md.getString(MediaMetadata.METADATA_KEY_ALBUM), length, art, pkg, md.getString(MediaMetadata.METADATA_KEY_GENRE));

        boolean song = told == null || !told.key().equals(t.key());
        if (!song) {
            // the same cover comes as a new object every time; keep the one that is already in use
            if (t.art == null || told.art != null && told.art.sameAs(t.art)) t = t.withArt(told.art);
            if (t.art == told.art && t.durationMs == told.durationMs) {
                if (uri != null && !uri.equals(artUri)) loadArt(uri, t);
                return;
            }
        }
        told = t;
        clock.setDuration(length);
        if (song) report(current.c.getPlaybackState(), true);
        listener.onTrack(t);
        if (uri != null && (!uri.equals(artUri) || uriArt == null)) loadArt(uri, t);
        handler.removeCallbacks(lookAgain);
        if (song && fromNotification) handler.postDelayed(lookAgain, 1500);
    }

    /** Covers given as an address: from the player's own provider, a file, or the web. */
    private void loadArt(final String uri, final TrackInfo t) {
        if (closed) return;
        artUri = uri;
        uriArt = null;
        io.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                try {
                    byte[] raw = uri.startsWith("http") ? download(uri) : read(ctx.getContentResolver().openInputStream(Uri.parse(uri)));
                    if (raw != null) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                        o.inJustDecodeBounds = false;
                        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / MAX_ART)));
                        b = capArt(BitmapFactory.decodeByteArray(raw, 0, raw.length, o));
                    }
                } catch (IOException | RuntimeException e) {
                    // not readable from here: the palette stays the one made from the title
                }
                final Bitmap art = b;
                if (closed) return;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (closed || !uri.equals(artUri)) return;
                        uriArt = art;
                        if (art == null || !started || told == null || !told.key().equals(t.key())) return;
                        told = told.withArt(art);
                        listener.onTrack(told);
                    }
                });
            }
        });
    }

    private static byte[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        try {
            return c.getResponseCode() == 200 ? read(c.getInputStream()) : null;
        } finally {
            c.disconnect();
        }
    }

    private static byte[] read(InputStream from) throws IOException {
        if (from == null) return null;
        try (InputStream in = from) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > MAX_ART_BYTES) return null;
            }
            return out.toByteArray();
        }
    }

    private static Bitmap capArt(Bitmap src) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight(), max = Math.max(w, h);
        if (max <= MAX_ART) return src;
        float s = MAX_ART / (float) max;
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), true);
    }

    // ------------------------------------------------------------------ position

    private void report(PlaybackState st, boolean jump) {
        polledAt = SystemClock.elapsedRealtime();
        if (st == null) {
            clock.reset();
            return;
        }
        float speed = 0f;
        if (isPlaying(st)) speed = st.getPlaybackSpeed() > 0f ? st.getPlaybackSpeed() : 1f;     // some players leave it at 0
        clock.report(st.getPosition(), st.getLastPositionUpdateTime(), speed, polledAt, jump);
    }

    public boolean isPlaying() {
        return current != null && current.playing;
    }

    public float positionSec() {
        if (current == null) return 0f;
        long now = SystemClock.elapsedRealtime();
        if (now - polledAt > POLL_MS) {
            // asked like this, the system works the position out itself, and cannot when the player gives no speed or length
            PlaybackState st = current.c.getPlaybackState();
            if (isPlaying(st) && (st.getPlaybackSpeed() <= 0f || told != null && told.durationMs <= 0)) polledAt = now;
            else report(st, false);
        }
        return (float) (clock.position(now) / 1000.0);
    }

    /** False when the player says it cannot be moved. */
    public boolean canSeek() {
        PlaybackState st = current == null ? null : current.c.getPlaybackState();
        return st != null && (st.getActions() == 0 || (st.getActions() & PlaybackState.ACTION_SEEK_TO) != 0);
    }

    // ------------------------------------------------------------------ the player's buttons

    public void seekTo(long ms) {
        if (current == null) return;
        long at = Math.max(0L, ms);
        current.c.getTransportControls().seekTo(at);
        clock.seek(at, SystemClock.elapsedRealtime());
        polledAt = SystemClock.elapsedRealtime();       // an answer from before the jump must not pull it back
    }

    public void togglePlay() {
        if (current == null) return;
        if (current.playing) current.c.getTransportControls().pause();
        else current.c.getTransportControls().play();
    }

    public void next() {
        if (current != null) current.c.getTransportControls().skipToNext();
    }

    public void previous() {
        if (current != null) current.c.getTransportControls().skipToPrevious();
    }

    // ------------------------------------------------------------------ players seen, for "Follow"

    public static String[] seenPackages(SharedPreferences p) {
        String s = p.getString("seenPkgs", "");
        return s == null || s.trim().isEmpty() ? new String[0] : s.split("\\|");
    }

    public static String seenLabel(SharedPreferences p, String pkg) {
        return p.getString("pkgLabel:" + pkg, pkg);
    }

    private void remember(String pkg) {
        String[] seen = seenPackages(prefs);
        for (String s : seen) if (s.equals(pkg)) return;
        StringBuilder all = new StringBuilder();
        for (int i = Math.max(0, seen.length - SEEN + 1); i < seen.length; i++) all.append(seen[i]).append('|');
        String label = pkg;
        try {
            label = String.valueOf(ctx.getPackageManager().getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            // hidden from this app; its package name still tells the players apart
        }
        prefs.edit().putString("seenPkgs", all.append(pkg).toString()).putString("pkgLabel:" + pkg, label).apply();
    }
}
