package com.dhruv.lyricmotion.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Asks the lyric providers about one song and hands over answers as they get better.
 *
 * All main providers start together. The first confident line-synced answer is shown almost at once (a
 * short grace lets a word-timed one overtake it), a doubtful or plain one only when the good providers
 * had their chance, and a better answer that arrives later replaces the one on stage. Starting a new
 * lookup or calling {@link Job#cancel} drops the old one, connections included.
 *
 * No Android in here: the network is an interface, so the JVM tests can play slow, failing and lying
 * servers.
 */
public final class LyricLookup {

    // ---------------------------------------------------------------- the outside world

    /** One lookup's connections. */
    public interface Http {
        /** Blocking GET. @param etag for a conditional request, or null */
        Reply get(String url, String referer, String etag) throws IOException;

        /** Drop everything in flight; later calls fail. */
        void close();
    }

    public interface Network {
        Http open();

        /** False only when the device is certainly without a connection. */
        boolean online();
    }

    public static final class Reply {
        public final int code;
        public final String body, etag;
        /** seconds the server asked us to wait, or 0 */
        public final int retryAfterSec;

        public Reply(int code, String body, String etag, int retryAfterSec) {
            this.code = code;
            this.body = body;
            this.etag = etag;
            this.retryAfterSec = retryAfterSec;
        }
    }

    /** A provider gave no answer. That is not the same as "not found" and is never remembered as a miss. */
    static final class Down extends Exception {
        final boolean offline;

        Down(boolean offline) {
            super(offline ? "unreachable" : "refused", null, false, false);
            this.offline = offline;
        }
    }

    // ---------------------------------------------------------------- answers

    public static final int FOUND = 0, INSTRUMENTAL = 1, NOT_FOUND = 2, OFFLINE = 3, UNAVAILABLE = 4;

    /** Lyrics that belong to the song, as a provider sent them. */
    public static final class Answer {
        public final String source, note;
        /** as {@link LyricFormats#normalise} writes it */
        public final String raw;
        public final LyricFormats.Parsed lyrics;
        public final float score;
        /** see {@link LyricsRank#rank} */
        public final int rank;
        public final boolean sure;

        Answer(String source, String note, String raw, LyricFormats.Parsed lyrics, LyricMatch.Score score) {
            this.source = source;
            this.note = note;
            this.raw = raw;
            this.lyrics = lyrics;
            this.score = score.value;
            this.sure = score.confident();
            this.rank = LyricsRank.rank(LyricsRank.tier(lyrics.synced, lyrics.wordTimed), sure);
        }
    }

    /** Called on lookup threads, one call at a time per job, never after the job was cancelled. */
    public interface Listener {
        /** The best lyrics so far. A later call always brings better ones. */
        void onLyrics(Answer answer);

        /**
         * Nothing (yet) to show: INSTRUMENTAL, NOT_FOUND, OFFLINE or UNAVAILABLE. Lyrics can still
         * follow when a slow provider answers after all.
         */
        void onNothing(int status);

        /** Every provider is through. @param answered those that gave a definite answer, found or not */
        void onDone(Set<String> answered);
    }

    // ---------------------------------------------------------------- what is known already

    private static final long HOUR = 3600L * 1000L;
    /** A song nobody had may be added any day; a service answers the same within hours. */
    private static final long MISS_KEEPS = 12 * HOUR;
    /** Doubtful or untimed lyrics are looked up again soon, good line-synced ones now and then. */
    private static final long POOR_KEEPS = 48 * HOUR, GOOD_KEEPS = 14 * 24 * HOUR, INSTRUMENTAL_KEEPS = 30 * 24 * HOUR;

    /** How good the stored lyrics are for the track that is playing now. */
    public static int rankOf(LyricStore.Entry e, LyricFormats.Parsed lyrics, double durationSec) {
        if (e == null || lyrics == null || !lyrics.usable()) return 0;
        // found before the player told the length: right song, but perhaps not this recording
        boolean checked = e.sure && (e.durationSec > 0 || durationSec <= 0);
        return LyricsRank.rank(LyricsRank.tier(lyrics.synced, lyrics.wordTimed), checked);
    }

    /**
     * The providers worth asking for a song, given what is stored for it; empty when nothing better can
     * be expected. A provider that has not answered yet (new, switched on again, or unreachable last
     * time) is always worth asking.
     *
     * @param rank {@link #rankOf} the stored entry
     */
    public static String[] toAsk(LyricStore.Entry e, int rank, String[] enabled, double durationSec, long now) {
        if (e == null) return enabled;
        if (LyricsRank.isBest(rank)) return new String[0];
        long age = now - e.savedAt;
        long keeps = e.instrumental ? INSTRUMENTAL_KEEPS : rank == 0 ? MISS_KEEPS : LyricsRank.isGood(rank) ? GOOD_KEEPS : POOR_KEEPS;
        if (age < 0 || age > keeps || (e.durationSec <= 0 && durationSec > 0)) return enabled;
        List<String> out = new ArrayList<>();
        for (String p : enabled) {
            if (!e.asked.contains(p) && !((LyricsRank.isGood(rank) || e.instrumental) && isReserve(p))) out.add(p);
        }
        return out.toArray(new String[0]);
    }

    // ---------------------------------------------------------------- timing

    /** How long the first line-synced answer waits for a word-timed one. */
    private static final long GRACE_MS = 350;
    /** Then the reserve providers are asked too, unless a good answer is in. */
    private static final long RESERVE_MS = 1500;
    /** Then the best doubtful or plain answer will do. */
    private static final long PATIENCE_MS = 3000;
    /** Then the screen says that nothing answers. */
    private static final long GIVE_UP_MS = 12000;
    /** A search by hand shows what it has by then. */
    private static final long SEARCH_MS = 9000;
    /** Lookups that follow each other faster than this belong to someone skipping through a playlist. */
    private static final long SKIPPING_MS = 900, SKIP_DELAY_MS = 300;

    /** Asked only when the main providers have nothing good: they have no word times and no way to check a match. */
    private static final List<String> RESERVE = Arrays.asList("lyricsovh");

    /** Whether a provider is asked only when the others have nothing good. */
    public static boolean isReserve(String provider) {
        return RESERVE.contains(provider);
    }

    private final Network network;
    private final LyricSources sources;
    private final ExecutorService pool = Executors.newCachedThreadPool(daemons("lyrics"));
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(daemons("lyrics-timer"));
    /** host -> when it may be asked again (nanoTime based) */
    private final Map<String, Long> resting = new HashMap<>();
    private Job current;
    private long lastStart;

    /** @param cacheDir where the AMLL catalogue is kept */
    public LyricLookup(Network network, File cacheDir) {
        this.network = network;
        this.sources = new LyricSources(new AmllIndex(new File(cacheDir, "amll-index.tsv"), network, pool));
    }

    private static ThreadFactory daemons(final String name) {
        return new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                return t;
            }
        };
    }

    /**
     * Look a song up; a lookup still running from before is cancelled.
     *
     * @param providers ids to ask, the user's favourite first
     * @param floor     rank of the lyrics already on stage: only better ones are reported. 0 for none
     */
    public synchronized Job start(LyricMatch.Song song, String[] providers, int floor, Listener listener) {
        if (current != null) current.cancel();
        long now = System.nanoTime() / 1_000_000L;
        long delay = lastStart != 0 && now - lastStart < SKIPPING_MS ? SKIP_DELAY_MS : 0;
        lastStart = now;
        final Job job = new Job(song, providers, floor, listener);
        current = job;
        timer.schedule(new Runnable() {
            @Override
            public void run() {
                job.begin();
            }
        }, delay, TimeUnit.MILLISECONDS);
        return job;
    }

    /** What a search by hand brought. */
    public static final class Found {
        public final List<LyricSources.Hit> hits = new ArrayList<>();
        /** no provider answered at all */
        public boolean unreachable;
    }

    /** Search by hand: every hit, not only confident ones. Blocking; call it on a background thread. */
    public Found search(final String query, final Http http) {
        List<Future<List<LyricSources.Hit>>> asked = new ArrayList<>();
        for (final String p : LyricSources.SEARCHABLE) {
            asked.add(pool.submit(new Callable<List<LyricSources.Hit>>() {
                @Override
                public List<LyricSources.Hit> call() throws Down {
                    return sources.search(p, query, new Fetch(http, null));
                }
            }));
        }
        Found out = new Found();
        out.unreachable = true;
        long until = System.nanoTime() + SEARCH_MS * 1_000_000L;
        for (Future<List<LyricSources.Hit>> f : asked) {
            try {
                out.hits.addAll(f.get(Math.max(0, until - System.nanoTime()), TimeUnit.NANOSECONDS));
                out.unreachable = false;
            } catch (ExecutionException | TimeoutException e) {
                f.cancel(false);                 // the other providers' hits still count
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        http.close();
        LyricSources.bestTimedFirst(out.hits);
        return out;
    }

    // ---------------------------------------------------------------- one lookup

    public final class Job implements LyricSources.Sink {
        private final LyricMatch.Song song;
        private final String[] providers;
        private final Listener listener;
        private final Http http;
        private final Set<String> answered = new TreeSet<>();
        private volatile boolean closed;
        private Answer best;
        private int shown;                 // rank on stage
        private int running;
        private boolean reserveAsked, instrumental, anyOffline, anyRefused, saidNothing;

        Job(LyricMatch.Song song, String[] providers, int floor, Listener listener) {
            this.song = song;
            this.providers = providers;
            this.shown = floor;
            this.listener = listener;
            this.http = network.open();
        }

        /** Stop asking. Nothing is reported after this returns. */
        public void cancel() {
            synchronized (this) {
                if (closed) return;
                closed = true;
            }
            pool.execute(new Runnable() {      // closing a TLS socket can block; never on the caller's thread
                @Override
                public void run() {
                    http.close();
                }
            });
        }

        private synchronized void begin() {
            if (closed) return;
            if (!network.online()) {
                anyOffline = true;
                finish();
                return;
            }
            for (String p : providers) if (!RESERVE.contains(p)) ask(p);
            if (running == 0) askReserve();
            after(RESERVE_MS, new Runnable() {
                @Override
                public void run() {
                    if (best == null || !LyricsRank.isGood(best.rank)) askReserve();
                }
            });
            after(PATIENCE_MS, new Runnable() {
                @Override
                public void run() {
                    patienceOver = true;
                    show();
                    if (best == null && instrumental) nothing(INSTRUMENTAL);
                }
            });
            after(GIVE_UP_MS, new Runnable() {
                @Override
                public void run() {
                    if (best == null) nothing(verdict());
                }
            });
        }

        /** Run something later under the job's lock, unless it was cancelled meanwhile. */
        private void after(long ms, final Runnable what) {
            timer.schedule(new Runnable() {
                @Override
                public void run() {
                    synchronized (Job.this) {
                        if (!closed) what.run();
                    }
                }
            }, ms, TimeUnit.MILLISECONDS);
        }

        /** Nothing better came in time: from now on every answer is shown as it arrives. */
        private boolean patienceOver;

        private void askReserve() {
            if (reserveAsked || instrumental) return;
            reserveAsked = true;
            for (String p : providers) if (RESERVE.contains(p)) ask(p);
        }

        private void ask(final String provider) {
            running++;
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    Down down = null;
                    try {
                        sources.ask(provider, song, new Fetch(http, Job.this), Job.this);
                    } catch (Down d) {
                        down = d;
                    } catch (RuntimeException e) {
                        down = new Down(false);     // an answer in a shape nobody expected is no answer
                    }
                    done(provider, down);
                }
            });
        }

        private synchronized void done(String provider, Down down) {
            if (closed) return;
            running--;
            if (down == null) answered.add(provider);
            else if (down.offline) anyOffline = true;
            else anyRefused = true;
            if (running > 0) return;
            if (best == null || !LyricsRank.isGood(best.rank)) askReserve();
            if (running == 0) finish();
        }

        private void finish() {
            show();
            if (best == null) nothing(verdict());
            closed = true;
            listener.onDone(answered);
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    http.close();
                }
            });
        }

        private int verdict() {
            if (instrumental) return INSTRUMENTAL;
            if (!answered.isEmpty()) return NOT_FOUND;
            return anyOffline && !anyRefused ? OFFLINE : UNAVAILABLE;
        }

        private void nothing(int status) {
            if (shown > 0 || saidNothing) return;
            saidNothing = true;
            listener.onNothing(status);
        }

        private void show() {
            if (best == null || best.rank <= shown) return;
            shown = best.rank;
            listener.onLyrics(best);
        }

        private int priority(String provider) {
            for (int i = 0; i < providers.length; i++) if (providers[i].equals(provider)) return i;
            return providers.length;
        }

        // ------------------------------------------------ LyricSources.Sink

        @Override
        public boolean offer(String source, String raw, String note, LyricMatch.Score score) {
            if (closed || score.use == LyricMatch.REJECT || raw == null || raw.trim().isEmpty()) return false;
            String text = score.use == LyricMatch.WORDS_ONLY ? LyricFormats.plainText(raw) : LyricFormats.normalise(raw);
            LyricFormats.Parsed parsed = LyricFormats.parse(text, (float) song.durationSec);
            if (parsed.instrumental) {
                offerInstrumental(score);
                return true;
            }
            if (!parsed.usable()) return false;
            if (score.use == LyricMatch.WORDS_ONLY) note = "Words from another version of this song";
            Answer a = new Answer(source, note, text, parsed, score);
            synchronized (this) {
                if (closed) return true;
                boolean first = best == null;
                boolean better = first || (best.source.equals(source) && best.rank == a.rank ? a.score > best.score
                        : LyricsRank.pick(new int[]{a.rank, best.rank}, new int[]{priority(source), priority(best.source)}) == 0);
                if (!better) return true;
                best = a;
                if (LyricsRank.isBest(a.rank) || patienceOver || (shown > 0 && a.rank > shown)) show();
                else if (LyricsRank.isGood(a.rank)) after(GRACE_MS, new Runnable() {
                    @Override
                    public void run() {
                        show();
                    }
                });
            }
            return true;
        }

        @Override
        public synchronized void offerInstrumental(LyricMatch.Score score) {
            if (score.confident()) instrumental = true;
        }

        @Override
        public synchronized boolean satisfied() {
            return closed || (best != null && LyricsRank.isBest(best.rank));
        }

        @Override
        public boolean cancelled() {
            return closed;
        }
    }

    // ---------------------------------------------------------------- polite requests

    /** GET with one retry, that leaves a busy server alone for as long as it asks. */
    final class Fetch {
        private final Http http;
        /** null for a search by hand */
        private final Job job;

        Fetch(Http http, Job job) {
            this.http = http;
            this.job = job;
        }

        /** The body, or null when the server understood the question and has nothing. */
        String text(String url, String referer) throws Down {
            String host = url.substring(url.indexOf("//") + 2);
            host = host.substring(0, host.indexOf('/'));
            for (int attempt = 0; ; attempt++) {
                if (job != null && job.cancelled()) throw new Down(false);
                synchronized (resting) {
                    Long until = resting.get(host);
                    if (until != null && System.nanoTime() < until) throw new Down(false);
                }
                boolean last = attempt > 0;
                Reply r;
                try {
                    r = http.get(url, referer, null);
                } catch (IOException e) {
                    if (last) throw new Down(true);
                    pause(400);
                    continue;
                }
                if (r.code == 200) return r.body == null ? "" : r.body;
                if (r.code == 429 || r.code == 503) {
                    int wait = r.retryAfterSec > 0 ? r.retryAfterSec : last ? 30 : 1;
                    if (!last && wait <= 3) {
                        pause(wait * 1000L);
                        continue;
                    }
                    synchronized (resting) {
                        resting.put(host, System.nanoTime() + Math.max(5, Math.min(wait, 900)) * 1_000_000_000L);
                    }
                    throw new Down(false);
                }
                if (r.code >= 500 && !last) {
                    pause(500);
                    continue;
                }
                // 404 and 400 are answers; a closed door (401, 403, 451) or a broken server is not
                if (r.code == 404 || r.code == 400 || r.code == 410 || r.code == 422) return null;
                throw new Down(false);
            }
        }

        private void pause(long ms) throws Down {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Down(false);
            }
        }
    }
}
