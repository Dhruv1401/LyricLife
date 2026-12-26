package com.dhruv.lyricmotion;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Follows whatever is playing, in any player (SimpMusic, Spotify, YouTube Music, Poweramp...), through the active
 * media session: title, artist, duration, artwork, play state and live position.
 */
public class MediaWatcher {

    public interface Listener {
        /** Current track, or null when nothing is active. Called again when artwork arrives. */
        void onTrack(TrackInfo track);

        void onPlayback(boolean playing);
    }

    /** Gives the renderer the current playback position. */
    public interface Clock {
        float positionSec();
    }

    private static final String SIMP = "com.maxrave.simpmusic";
    private static final int MAX_ART = 1024;

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ComponentName cn;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private MediaSessionManager msm;
    private MediaController controller;
    private final SharedPreferences prefs;
    private boolean started;
    private String lastArtUri;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override
                public void onActiveSessionsChanged(List<MediaController> controllers) {
                    refresh();
                }
            };

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            emitMetadata();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            listener.onPlayback(isPlaying());
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    public MediaWatcher(Context context, Listener listener) {
        this.ctx = context.getApplicationContext();
        this.listener = listener;
        this.cn = new ComponentName(context, NowPlayingListener.class);
        this.prefs = this.ctx.getSharedPreferences("lyricmotion", Context.MODE_PRIVATE);
    }

    public boolean hasAccess() {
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
        refresh();
    }

    public void stop() {
        if (!started) return;
        started = false;
        if (msm != null) {
            try {
                msm.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Throwable ignored) {
            }
        }
        if (controller != null) {
            try {
                controller.unregisterCallback(callback);
            } catch (Throwable ignored) {
            }
            controller = null;
        }
    }

    /**
     * Any active player is fair game (SimpMusic, Spotify, YouTube Music, Poweramp...). If the user
     * pinned one in Settings > Source player, that one wins when it is active; otherwise a playing
     * session is preferred, SimpMusic breaking ties, then the first session in the list.
     */
    private MediaController choose(List<MediaController> list) {
        if (list == null || list.isEmpty()) return null;
        String preferred = prefs.getString("playerPkg", "");
        if (preferred != null && !preferred.isEmpty()) {
            for (MediaController c : list) if (preferred.equals(c.getPackageName())) return c;
        }
        // any player: the first one actually playing wins, otherwise the most recent session
        for (MediaController c : list) if (isPlaying(c)) return c;
        return list.get(0);
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState st = c.getPlaybackState();
        return st != null && st.getState() == PlaybackState.STATE_PLAYING;
    }

    /** Jump the current player to a position (ms). */
    public void seekTo(long ms) {
        MediaController c = controller;
        if (c == null) return;
        try {
            c.getTransportControls().seekTo(Math.max(0L, ms));
        } catch (Throwable ignored) {
        }
    }

    /** Packages of the players seen so far, for the Source player list in Settings. */
    public static String[] seenPackages(SharedPreferences p) {
        String s = p.getString("seenPkgs", "");
        if (s == null || s.trim().isEmpty()) return new String[0];
        return s.split("\\|");
    }

    public static String seenLabel(SharedPreferences p, String pkg) {
        return p.getString("pkgLabel:" + pkg, pkg);
    }

    private void refresh() {
        if (!started || msm == null) return;
        List<MediaController> list;
        try {
            list = msm.getActiveSessions(cn);
        } catch (SecurityException e) {
            listener.onTrack(null);
            return;
        }
        MediaController best = choose(list);
        if (best == controller) {
            if (best != null) {
                emitMetadata();
                listener.onPlayback(isPlaying());
            }
            return;
        }
        if (controller != null) {
            try {
                controller.unregisterCallback(callback);
            } catch (Throwable ignored) {
            }
        }
        controller = best;
        if (controller == null) {
            listener.onTrack(null);
            return;
        }
        controller.registerCallback(callback, handler);
        emitMetadata();
        listener.onPlayback(isPlaying());
    }

    private void emitMetadata() {
        MediaController c = controller;
        if (c == null) {
            listener.onTrack(null);
            return;
        }
        MediaMetadata md = c.getMetadata();
        if (md == null) {
            listener.onTrack(null);
            return;
        }
        String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
        String genre = md.getString(MediaMetadata.METADATA_KEY_GENRE);
        long duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (title == null || title.trim().isEmpty()) {
            listener.onTrack(null);
            return;
        }
        String pkg = c.getPackageName();
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (art == null) art = NowPlayingListener.artFor(pkg);
        final TrackInfo info = new TrackInfo(title, artist, album, duration, capArt(art), pkg, genre);
        listener.onTrack(info);

        if (info.art == null) {
            String uri = md.getString(MediaMetadata.METADATA_KEY_ART_URI);
            if (uri == null) uri = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
            if (uri == null) uri = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
            if (uri != null && !uri.equals(lastArtUri)) {
                lastArtUri = uri;
                loadArtAsync(uri, info);
            }
        }
    }

    private void loadArtAsync(final String uri, final TrackInfo info) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(uri));
                    if (in != null) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inSampleSize = 1;
                        bmp = BitmapFactory.decodeStream(in, null, opts);
                        in.close();
                    }
                } catch (Throwable ignored) {
                    // artwork URI not readable from this app: keep the gradient palette
                }
                final Bitmap art = capArt(bmp);
                if (art == null) return;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (started && info.key().equals(currentKey())) {
                            listener.onTrack(info.withArt(art));
                        }
                    }
                });
            }
        });
    }

    private void rememberPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        try {
            String s = prefs.getString("seenPkgs", "");
            boolean has = false;
            if (s != null) for (String p : s.split("\\|")) if (pkg.equals(p)) has = true;
            if (!has) {
                String next = (s == null || s.isEmpty()) ? pkg : (s + "|" + pkg);
                String[] arr = next.split("\\|");
                if (arr.length > 6) next = arr[arr.length - 6] + "|" + arr[arr.length - 5] + "|" + arr[arr.length - 4] + "|" + arr[arr.length - 3] + "|" + arr[arr.length - 2] + "|" + arr[arr.length - 1];
                prefs.edit().putString("seenPkgs", next).apply();
                String label = pkg;
                try {
                    android.content.pm.ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
                    label = String.valueOf(ctx.getPackageManager().getApplicationLabel(ai));
                } catch (Throwable ignored) {
                }
                prefs.edit().putString("pkgLabel:" + pkg, label).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    private String currentKey() {
        MediaController c = controller;
        if (c == null) return null;
        MediaMetadata md = c.getMetadata();
        if (md == null) return null;
        String t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        return ((a == null ? "" : a) + "|" + (t == null ? "" : t)).toLowerCase();
    }

    private static Bitmap capArt(Bitmap src) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        int max = Math.max(w, h);
        if (max <= MAX_ART) return src;
        float s = MAX_ART / (float) max;
        int nw = Math.max(1, Math.round(w * s)), nh = Math.max(1, Math.round(h * s));
        return Bitmap.createScaledBitmap(src, nw, nh, true);
    }

    public boolean isPlaying() {
        return controller != null && isPlaying(controller);
    }

    public float positionSec() {
        MediaController c = controller;
        if (c == null) return 0f;
        PlaybackState st = c.getPlaybackState();
        if (st == null) return 0f;
        long pos = st.getPosition();
        if (st.getState() == PlaybackState.STATE_PLAYING) {
            long dt = SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime();
            if (dt > 0 && dt < 60000) pos += (long) (dt * st.getPlaybackSpeed());
        }
        return Math.max(0f, pos / 1000f);
    }

    public void togglePlay() {
        if (controller == null) return;
        MediaController.TransportControls tc = controller.getTransportControls();
        if (tc == null) return;
        PlaybackState st = controller.getPlaybackState();
        if (st != null && st.getState() == PlaybackState.STATE_PLAYING) tc.pause();
        else tc.play();
    }

    public void next() {
        if (controller != null && controller.getTransportControls() != null) controller.getTransportControls().skipToNext();
    }

    public void previous() {
        if (controller != null && controller.getTransportControls() != null) controller.getTransportControls().skipToPrevious();
    }
}
