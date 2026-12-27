package com.dhruv.lyricmotion;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;

import com.dhruv.lyricmotion.core.LyricFormats;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricLookup;
import com.dhruv.lyricmotion.core.LyricMatch;
import com.dhruv.lyricmotion.core.LyricSources;
import com.dhruv.lyricmotion.core.LyricStore;
import com.dhruv.lyricmotion.core.LyricsRank;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Lyrics for the playing track: the user's own first, then what is stored, then the free providers
 * (see {@link LyricLookup} for how they are asked and {@link LyricMatch} for what is accepted).
 *
 * Call it from the main thread; every callback arrives there too. Files, parsing and the network are
 * handled elsewhere, except in {@link #cached}, {@link #hasManual} and the save methods, which read or
 * write one small file at once.
 */
public final class LyricsRepository {

    /** Every provider, in the order a fresh install asks them. */
    public static final String[] PROVIDER_IDS = {"lrclib", "amll", "netease", "lyricsovh"};

    public static String nameOf(String id) {
        if (id == null) return "";
        switch (id) {
            case "lrclib": return "LRCLIB";
            case "amll": return "AMLL TTML DB";
            case "netease": return "NetEase Cloud Music";
            case "lyricsovh": return "Lyrics.ovh";
            case "manual": return "Your own";
            default: return id;
        }
    }

    /** What a provider offers, for the list in Settings. */
    public static String noteOf(String id) {
        switch (id) {
            case "lrclib": return "Synced and plain lyrics. The main source.";
            case "amll": return "Hand timed word by word, with syllables and backing voices.";
            case "netease": return "Word timing, romanised lines and translations.";
            case "lyricsovh": return "Plain text. Asked when the others have nothing.";
            default: return "";
        }
    }

    /** {@link Result#status} */
    public static final int FOUND = LyricLookup.FOUND, INSTRUMENTAL = LyricLookup.INSTRUMENTAL, NOT_FOUND = LyricLookup.NOT_FOUND,
            OFFLINE = LyricLookup.OFFLINE, UNAVAILABLE = LyricLookup.UNAVAILABLE;

    public static final class Result {
        /** null unless status is FOUND */
        public final LyricLine[] lines;
        /** the line times are real, not estimated from the song's length */
        public final boolean synced;
        /** provider id, "manual", or null */
        public final String source;
        /** one line for the user: a credit, a caveat, or why there are no lyrics. Null when there is nothing to say */
        public final String note;
        public final String raw;
        public final boolean instrumental;
        public final boolean wordTimed;
        /** FOUND, INSTRUMENTAL, NOT_FOUND, OFFLINE (nobody was reached) or UNAVAILABLE (they answered, but with errors) */
        public final int status;

        private Result(int status, LyricFormats.Parsed p, String source, String note, String raw) {
            this.status = status;
            this.lines = status == FOUND ? p.lines : null;
            this.synced = p != null && p.synced;
            this.wordTimed = p != null && p.wordTimed;
            this.source = source;
            this.note = note == null || note.isEmpty() ? null : note;
            this.raw = raw;
            this.instrumental = status == INSTRUMENTAL;
        }

        private static Result none(int status) {
            String why = status == INSTRUMENTAL ? "Instrumental track" : status == OFFLINE ? "You are offline. Lyrics load when the connection is back."
                    : status == UNAVAILABLE ? "The lyric services are not answering right now" : "No lyrics found for this song";
            return new Result(status, null, null, why, null);
        }
    }

    public interface Callback {
        /**
         * Can be called more than once for one {@link #fetch}: first with what is stored or the first
         * good answer, again when better lyrics arrive (line times first, word times a second later), and
         * after OFFLINE when the connection is back. The last result is always the one to show.
         */
        void onResult(Result result);
    }

    private static final long MAX_STORE_BYTES = 6L * 1024 * 1024;
    /** Stored times fit a recording whose length differs by no more than this. */
    private static final double OTHER_RECORDING_SEC = 8;
    private static final int RETRIES_AFTER_OFFLINE = 3;

    // one set for the whole process: the player and Settings work on the same songs
    private static LyricStore store;
    private static LyricLookup lookup;
    private static HttpNet net;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(daemon("lyrics-store"));

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Request current;
    private boolean closed;

    public LyricsRepository(Context context) {
        ctx = context.getApplicationContext();
        synchronized (LyricsRepository.class) {
            if (store == null) {
                store = new LyricStore(new File(ctx.getFilesDir(), "lyrics"), MAX_STORE_BYTES);
                net = new HttpNet(ctx);
                lookup = new LyricLookup(net, ctx.getCacheDir());
            }
        }
    }

    private static ThreadFactory daemon(final String name) {
        return new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                return t;
            }
        };
    }

    /** Default provider order (what a fresh install uses). */
    public static String[] defaultProviders() {
        return PROVIDER_IDS.clone();
    }

    // ---------------------------------------------------------------- what is stored

    /** Lyrics already known for this track (manual first, then found ones), or null. */
    public Result cached(TrackInfo t) {
        LyricStore.Entry own = read(t, true);
        if (own != null) {
            Result r = result(own, t);
            if (r != null) return r;
        }
        return result(read(t, false), t);
    }

    public boolean hasManual(TrackInfo t) {
        return read(t, true) != null;
    }

    /** Null when the entry holds no lyrics that fit the track. */
    private static Result result(LyricStore.Entry e, TrackInfo t) {
        if (e == null) return null;
        if (e.instrumental) return Result.none(INSTRUMENTAL);
        if (e.body == null) return null;
        LyricFormats.Parsed p = LyricFormats.parse(e.body, t.durationMs / 1000f);
        return p.usable() ? new Result(FOUND, p, e.source, e.note, e.body) : null;
    }

    private LyricStore.Entry read(TrackInfo t, boolean own) {
        String key = t.key();
        LyricStore.Entry e = store.read(key, own);
        if (e == null) e = OldLyrics.take(ctx, key, own, store);
        if (e == null || own) return e;
        boolean other = e.body != null && e.durationSec > 0 && t.durationMs > 0 && Math.abs(e.durationSec - t.durationMs / 1000.0) > OTHER_RECORDING_SEC;
        return other ? null : e;
    }

    // ---------------------------------------------------------------- the user's own choice

    /** Use these lyrics for the track from now on, in any format the app reads. Null when they hold no words. */
    public Result saveManual(TrackInfo t, String text) {
        return saveOwn(t, text, "");
    }

    /** The same from a file's bytes, whatever its encoding. */
    public Result saveManual(TrackInfo t, byte[] file) {
        return saveOwn(t, LyricFormats.decode(file), "");
    }

    private Result saveOwn(TrackInfo t, String text, String note) {
        if (t == null || text == null) return null;
        LyricStore.Entry e = new LyricStore.Entry();
        e.body = LyricFormats.normalise(text);
        e.source = "manual";
        e.note = note;
        e.savedAt = System.currentTimeMillis();
        e.durationSec = t.durationMs / 1000.0;
        Result r = result(e, t);
        return r != null && store.write(t.key(), true, e) ? r : null;
    }

    /** Back to automatic lyrics. Without own lyrics to drop, the stored ones are looked up afresh. */
    public void clearManual(TrackInfo t) {
        if (hasManual(t)) store.delete(t.key(), true);
        else forget(t);
    }

    /** Drop what the providers gave for this track, misses included: the next {@link #fetch} asks them all. */
    public void forget(TrackInfo t) {
        forgotten = read(t, false);          // moves an entry of an older version out of the way too
        forgottenKey = t.key();
        store.delete(t.key(), false);
    }

    /** Takes back the last {@link #forget}: the providers could not be reached, so there is nothing newer. */
    public void restore(TrackInfo t) {
        if (forgotten != null && t.key().equals(forgottenKey)) store.write(forgottenKey, false, forgotten);
        forgotten = null;
    }

    private LyricStore.Entry forgotten;
    private String forgottenKey;

    // ---------------------------------------------------------------- finding lyrics

    /**
     * Find lyrics for a track; an earlier fetch is cancelled. Delivers what is stored, if anything, and
     * asks the providers only when something better can be expected, so it can be called on every track
     * change. See {@link Callback} for how often it answers.
     */
    public void fetch(TrackInfo t, String[] enabledProviders, Callback cb) {
        cancel();
        if (closed) return;
        String[] ask = enabledProviders == null || enabledProviders.length == 0 ? defaultProviders() : enabledProviders;
        current = new Request(t, ask, cb);
        WORK.execute(current);
    }

    /** Stop looking. No callback runs after this. */
    public void cancel() {
        if (current != null) current.drop();
        current = null;
    }

    /** For onDestroy: like {@link #cancel}, and a running search reports nothing either. */
    public void close() {
        cancel();
        closed = true;
    }

    private final class Request implements Runnable, LyricLookup.Listener {
        private final TrackInfo track;
        private final String[] enabled;
        private final Callback cb;
        private final double durationSec;
        private LyricLookup.Job job;
        private boolean dropped;
        private ConnectivityManager.NetworkCallback waiting;       // main thread only
        private int retries;

        /** What is stored for the track. An entry is only changed on the store's thread, once others can see it. */
        private volatile LyricStore.Entry known;
        private volatile int status = NOT_FOUND;

        Request(TrackInfo track, String[] enabled, Callback cb) {
            this.track = track;
            this.enabled = enabled;
            this.cb = cb;
            this.durationSec = track.durationMs / 1000.0;
        }

        /** On the store's thread. */
        @Override
        public void run() {
            LyricStore.Entry own = read(track, true);
            Result mine = result(own, track);
            if (mine != null) {
                deliver(mine);
                return;
            }
            LyricStore.Entry e = read(track, false);
            known = e;
            LyricFormats.Parsed p = e == null || e.body == null ? null : LyricFormats.parse(e.body, (float) durationSec);
            int rank = LyricLookup.rankOf(e, p, durationSec);
            boolean first = retries == 0;
            if (rank > 0 && first) deliver(new Result(FOUND, p, e.source, e.note, e.body));
            String[] ask = LyricLookup.toAsk(e, rank, enabled, durationSec, System.currentTimeMillis());
            if (ask.length == 0) {
                if (rank == 0) deliver(Result.none(e.instrumental ? INSTRUMENTAL : NOT_FOUND));
                return;
            }
            if (e != null && e.instrumental && first) deliver(Result.none(INSTRUMENTAL));
            // timed lyrics on stage are not given up for untimed ones
            int floor = rank > 0 && p.synced ? Math.max(rank, LyricsRank.rank(LyricsRank.PLAIN, true)) : rank;
            LyricMatch.Song song = new LyricMatch.Song(track.title, track.artist, track.album, durationSec);
            synchronized (this) {
                if (!dropped) job = lookup.start(song, ask, floor, this);
            }
        }

        void drop() {
            LyricLookup.Job j;
            synchronized (this) {
                dropped = true;
                j = job;
            }
            if (j != null) j.cancel();
            stopWaiting();
        }

        private void deliver(final Result r) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (current == Request.this) cb.onResult(r);
                }
            });
        }

        // ------------------------------------------------ LyricLookup.Listener, on lookup threads

        @Override
        public void onLyrics(LyricLookup.Answer a) {
            LyricStore.Entry e = new LyricStore.Entry();
            e.body = a.raw;
            e.source = a.source;
            e.note = a.note;
            e.sure = a.sure;
            e.durationSec = durationSec;
            LyricStore.Entry before = known;
            if (before != null) e.asked.addAll(before.asked);
            known = e;
            // a check that only confirms what is on stage must not restart its animation
            if (before == null || !a.raw.equals(before.body)) deliver(new Result(FOUND, a.lyrics, a.source, a.note, a.raw));
            save(e, null);
        }

        @Override
        public void onNothing(int why) {
            if (known != null && known.instrumental) return;       // already said, and nothing speaks against it
            status = why;
            deliver(Result.none(why));
            if (why == OFFLINE) waitForNetwork();
        }

        @Override
        public void onDone(Set<String> answered) {
            if (answered.isEmpty()) return;
            if (known == null) {
                known = new LyricStore.Entry();
                known.durationSec = durationSec;
            }
            save(known, answered);
        }

        /** @param answered the providers that are through with this song, or null while they are still at it */
        private void save(final LyricStore.Entry e, final Set<String> answered) {
            final long now = System.currentTimeMillis();
            WORK.execute(new Runnable() {
                @Override
                public void run() {
                    if (answered != null) {
                        e.asked.addAll(answered);
                        if (e.body == null && status == INSTRUMENTAL) e.instrumental = true;
                    }
                    e.savedAt = now;
                    store.write(track.key(), false, e);
                }
            });
        }

        // ------------------------------------------------ coming back online

        private void waitForNetwork() {
            main.post(new Runnable() {
                @Override
                public void run() {
                    // with a network that leads nowhere the callback would fire at once, again and again
                    if (current != Request.this || net.online() || retries >= RETRIES_AFTER_OFFLINE) return;
                    ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                    ConnectivityManager.NetworkCallback c = new ConnectivityManager.NetworkCallback() {
                        @Override
                        public void onAvailable(Network n) {
                            main.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (waiting == null) return;
                                    stopWaiting();
                                    retries++;
                                    WORK.execute(Request.this);
                                }
                            });
                        }
                    };
                    try {
                        cm.registerDefaultNetworkCallback(c);
                        waiting = c;
                    } catch (RuntimeException e) {
                        // the system allows a limited number of these; the next track change asks again anyway
                    }
                }
            });
        }

        private void stopWaiting() {
            if (waiting == null) return;
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            try {
                cm.unregisterNetworkCallback(waiting);
            } catch (IllegalArgumentException ignored) {
                // already gone
            }
            waiting = null;
        }
    }

    // ---------------------------------------------------------------- search by hand

    /** One hit of a search. */
    public static final class Match {
        /** provider id, see {@link #nameOf} */
        public final String source;
        public final String title, artist, album;
        public final double durationSec;
        public final boolean synced, wordTimed;
        final String raw, note;

        private Match(LyricSources.Hit h) {
            source = h.source;
            title = h.title;
            artist = h.artist;
            album = h.album;
            durationSec = h.durationSec;
            synced = h.synced;
            wordTimed = h.wordTimed;
            raw = h.raw;
            note = h.note;
        }
    }

    public interface SearchCallback {
        /** Best timed first; empty when nobody has the song. */
        void onResults(List<Match> matches);

        /** No provider could be reached. */
        default void onUnreachable() {
            onResults(new ArrayList<Match>());
        }
    }

    /** Search by free text ("song artist"), for when the automatic pick is wrong. Answers once. */
    public void search(final String query, final SearchCallback cb) {
        Thread t = daemon("lyrics-search").newThread(new Runnable() {
            @Override
            public void run() {
                final LyricLookup.Found found = lookup.search(query, net.open());
                final List<Match> out = new ArrayList<>();
                for (LyricSources.Hit h : found.hits) out.add(new Match(h));
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (closed) return;
                        if (found.unreachable) cb.onUnreachable();
                        else cb.onResults(out);
                    }
                });
            }
        });
        t.start();
    }

    /** Pin a search hit to the track: it becomes the user's own lyrics and wins over every provider. */
    public Result pin(TrackInfo t, Match m) {
        return m == null ? null : saveOwn(t, m.raw, m.note);
    }

    // ---------------------------------------------------------------- lyrics stored by versions up to 11.1

    /**
     * Older versions kept every song in one SharedPreferences file, under a 32-bit hash. A song's entry
     * moves to {@link LyricStore} when the song is next asked for: the full key is only known then.
     */
    private static final class OldLyrics {
        static LyricStore.Entry take(Context ctx, String key, boolean own, LyricStore to) {
            SharedPreferences p = ctx.getSharedPreferences("lyricmotion_lyrics", Context.MODE_PRIVATE);
            String k = Integer.toHexString(key.hashCode());
            String[] names = own ? new String[]{"manual:"} : new String[]{"lrc:", "plain:"};
            LyricStore.Entry e = null;
            for (String n : names) {
                String body = p.getString(n + k, null);
                if (e != null || body == null || body.trim().isEmpty()) continue;
                e = new LyricStore.Entry();
                // "lrc:" also held NetEase's own format, which could not be read back; this repairs it
                e.body = LyricFormats.normalise(body);
                e.source = own ? "manual" : p.getString(("lrc:".equals(n) ? "lrcsrc:" : "plainsrc:") + k, "lrclib");
            }
            if (e != null && !to.write(key, own, e)) return e;      // storage full: leave the old copy alone
            if (own) {
                if (e != null) p.edit().remove("manual:" + k).apply();
            } else if (e != null || p.contains("miss:" + k)) {
                p.edit().remove("lrc:" + k).remove("lrcsrc:" + k).remove("lrcw:" + k).remove("plain:" + k).remove("plainsrc:" + k).remove("miss:" + k).apply();
            }
            return e;
        }
    }
}
