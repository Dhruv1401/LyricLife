package com.dhruv.lyricmotion;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.LyricsRank;
import com.dhruv.lyricmotion.core.TextSanitizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds synced lyrics for a track. Several free providers, tried in the order the user enabled
 * them, each a fallback for the last:
 *
 *   LRCLIB          synced (line timing) + plain, no key
 *   NetEase         synced, word-level (yrc) and romanised lines, no key
 *   Textyl          synced (line timing), no key
 *   Lyrics.ovh      plain lyrics, no key
 *
 * Manual .lrc always wins. Results are cached per song.
 */
public final class LyricsRepository {

    public static final String[] PROVIDER_IDS = {"lrclib", "netease", "textyl", "lyricsovh"};
    public static final String[] PROVIDER_NAMES = {"LRCLIB", "NetEase Cloud Music", "Textyl", "Lyrics.ovh"};
    public static final String[] PROVIDER_NOTES = {
            "Synced lyrics and plain lyrics. The main source.",
            "Synced lyrics, word-level timing and romanised lines.",
            "Synced lyrics with line timing.",
            "Plain lyrics only."
    };

    public static final class Result {
        public final LyricLine[] lines;
        public final boolean synced;
        public final String source;   // provider id, "manual", or null
        public final String note;
        public final String raw;
        public final boolean instrumental;
        public final boolean wordTimed;

        public Result(LyricLine[] lines, boolean synced, String source, String note, String raw, boolean instrumental, boolean wordTimed) {
            this.lines = lines;
            this.synced = synced;
            this.source = source;
            this.note = note;
            this.raw = raw;
            this.instrumental = instrumental;
            this.wordTimed = wordTimed;
        }
    }

    public interface Callback {
        void onResult(Result result);
    }

    private static final String UA = "LyricMotion/1.0 (Android; personal lyric visualizer)";
    private static final long MISS_RETRY_MS = 30L * 60L * 1000L;
    private static final Result NOT_FOUND = new Result(null, false, null, "No lyrics found for this song", null, false, false);

    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    public LyricsRepository(Context ctx) {
        prefs = ctx.getApplicationContext().getSharedPreferences("lyricmotion_lyrics", Context.MODE_PRIVATE);
    }

    private static String k(TrackInfo t) {
        return Integer.toHexString(t.key().hashCode());
    }

    /** Default provider order (what a fresh install uses). */
    public static String[] defaultProviders() {
        return PROVIDER_IDS.clone();
    }

    /** Lyrics already known for this track (manual first, then cached), or null. */
    public Result cached(TrackInfo t) {
        String key = k(t);
        String manual = prefs.getString("manual:" + key, null);
        if (manual != null && !manual.trim().isEmpty()) {
            Result r = fromSynced(manual, t, "manual", true);
            if (r != null) return r;
        }
        String lrc = prefs.getString("lrc:" + key, null);
        if (lrc != null && !lrc.trim().isEmpty()) {
            Result r = fromSynced(lrc, t, prefs.getString("lrcsrc:" + key, "lrclib"), prefs.getBoolean("lrcw:" + key, false));
            if (r != null) return r;
        }
        String plain = prefs.getString("plain:" + key, null);
        if (plain != null && !plain.trim().isEmpty()) {
            Result r = fromPlain(plain, t, prefs.getString("plainsrc:" + key, "lrclib"));
            if (r != null) return r;
        }
        return null;
    }

    public boolean hasManual(TrackInfo t) {
        String s = prefs.getString("manual:" + k(t), null);
        return s != null && !s.trim().isEmpty();
    }

    public Result saveManual(TrackInfo t, String lrc) {
        prefs.edit().putString("manual:" + k(t), lrc).apply();
        Result r = fromSynced(lrc, t, "manual", false);
        if (r == null) r = fromPlain(lrc, t, "manual");
        return r;
    }

    public void clearManual(TrackInfo t) {
        prefs.edit().remove("manual:" + k(t)).apply();
    }

    /** Look up lyrics on a background thread; the callback runs on the main thread. */
    public void fetch(final TrackInfo t, final String[] enabledProviders, final Callback cb) {
        final String key = k(t);
        final String[] order = (enabledProviders == null || enabledProviders.length == 0) ? defaultProviders() : enabledProviders;
        io.execute(new Runnable() {
            @Override
            public void run() {
                final Result r = lookup(t, key, order);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onResult(r);
                    }
                });
            }
        });
    }

    /**
     * Ask every enabled provider at once (a ~3.2 s deadline), then rank what came back:
     * word-synced (yrc / enhanced LRC) > line-synced > plain, ties to the higher-priority provider.
     */
    private Result lookup(TrackInfo t, String key, String[] order) {
        long missAt = prefs.getLong("miss:" + key, 0L);
        if (missAt > 0 && System.currentTimeMillis() - missAt < MISS_RETRY_MS) return NOT_FOUND;
        final int n = order.length;
        final Result[] res = new Result[n];
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(4, n)));
        List<Future<Result>> futures = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final String id = order[i];
            futures.add(pool.submit(new Callable<Result>() {
                @Override
                public Result call() {
                    return fetchProvider(id, t);
                }
            }));
        }
        long deadline = System.currentTimeMillis() + 3200L;
        for (int i = 0; i < n; i++) {
            long wait = Math.max(1L, deadline - System.currentTimeMillis());
            try {
                res[i] = futures.get(i).get(wait, TimeUnit.MILLISECONDS);
            } catch (TimeoutException te) {
                futures.get(i).cancel(true);
                res[i] = null;
            } catch (Throwable e) {
                res[i] = null;
            }
        }
        pool.shutdownNow();
        for (int i = 0; i < n; i++) {
            if (res[i] != null && res[i].instrumental) {
                prefs.edit().remove("miss:" + key).apply();
                return res[i];
            }
        }
        int[] tiers = new int[n];
        int[] prio = new int[n];
        for (int i = 0; i < n; i++) {
            tiers[i] = res[i] == null ? 0 : LyricsRank.tier(res[i].synced, res[i].wordTimed);
            prio[i] = i;
        }
        int best = LyricsRank.pick(tiers, prio);
        if (best >= 0) {
            prefs.edit().remove("miss:" + key).apply();
            cacheResult(key, res[best]);
            return res[best];
        }
        prefs.edit().putLong("miss:" + key, System.currentTimeMillis()).apply();
        return NOT_FOUND;
    }

    private Result fetchProvider(String id, TrackInfo t) {
        try {
            if ("lrclib".equals(id)) return lrclib(t);
            if ("netease".equals(id)) return netease(t);
            if ("textyl".equals(id)) return textyl(t);
            if ("lyricsovh".equals(id)) return lyricsOvh(t);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void cacheResult(String key, Result r) {
        if (r.raw == null) return;
        SharedPreferences.Editor e = prefs.edit();
        if (r.synced) {
            e.putString("lrc:" + key, r.raw);
            e.putString("lrcsrc:" + key, r.source == null ? "lrclib" : r.source);
            e.putBoolean("lrcw:" + key, r.wordTimed);
            e.remove("plain:" + key);
        } else {
            e.putString("plain:" + key, r.raw);
            e.putString("plainsrc:" + key, r.source == null ? "lrclib" : r.source);
            e.remove("lrc:" + key);
        }
        e.apply();
    }

    private Result fromSynced(String lrc, TrackInfo t, String source, boolean wordTimed) {
        if (lrc != null && lrc.contains("<p") && (lrc.contains("<tt") || lrc.contains("xmlns"))) {
            // Apple-style TTML: word-level <span> timing, backing vocals and duet agents
            LyricLine[] tl = LyricParser.parseTtml(lrc, t.durationMs / 1000f);
            if (tl != null && tl.length > 0) return new Result(tl, true, source, null, lrc, false, wordTimed);
        }
        LyricLine[] lines = LyricParser.buildLines(LyricParser.parseLrc(lrc), t.durationMs / 1000f);
        if (lines == null || lines.length == 0) return null;
        return new Result(lines, true, source, null, lrc, false, wordTimed);
    }

    private Result fromPlain(String plain, TrackInfo t, String source) {
        LyricLine[] lines = LyricParser.buildUnsyncedLines(plain, t.durationMs / 1000f);
        if (lines == null || lines.length == 0) return null;
        return new Result(lines, false, source, null, plain, false, false);
    }

    // ------------------------------------------------------------------ HTTP

    private String getText(String url, String referer) {
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(9000);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/json");
                if (referer != null) conn.setRequestProperty("Referer", referer);
                int code = conn.getResponseCode();
                if (code == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    return sb.toString();
                }
                if (code < 500) return null; // 404 etc: no point retrying
            } catch (Throwable e) {
                // network error or timeout: retry once
            } finally {
                if (conn != null) conn.disconnect();
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ LRCLIB

    private Result lrclib(TrackInfo t) {
        String[] titles = titleVariants(t.title);
        String[] artists = artistVariants(t.artist);
        for (String title : titles) {
            String artist = artists.length > 0 ? artists[0] : "";
            JSONObject exact = null;
            try {
                String url = "https://lrclib.net/api/get?track_name=" + enc(title) + "&artist_name=" + enc(artist);
                if (t.durationMs > 0) url += "&duration=" + Math.round(t.durationMs / 1000.0);
                String body = getText(url, null);
                if (body != null) exact = new JSONObject(body);
            } catch (Throwable ignored) {
            }
            Result er = exact == null ? null : fromLrclibRecord(exact, t);
            if (er != null && (er.synced || er.instrumental)) return er;
            try {
                String url = "https://lrclib.net/api/search?track_name=" + enc(title) + "&artist_name=" + enc(artist);
                String body = getText(url, null);
                if (body != null) {
                    Result sr = pickLrclib(new JSONArray(body), t);
                    if (sr != null) return sr;
                }
            } catch (Throwable ignored) {
            }
            if (er != null) return er;
        }
        return null;
    }

    private Result fromLrclibRecord(JSONObject o, TrackInfo t) {
        if (o == null) return null;
        if (o.optBoolean("instrumental", false)) {
            return new Result(null, false, "lrclib", "Instrumental track", null, true, false);
        }
        String synced = o.optString("syncedLyrics", "");
        if (synced != null && !synced.trim().isEmpty()) {
            Result r = fromSynced(synced, t, "lrclib", false);
            if (r != null) return r;
        }
        String plain = o.optString("plainLyrics", "");
        if (plain != null && !plain.trim().isEmpty()) return fromPlain(plain, t, "lrclib");
        return null;
    }

    private Result pickLrclib(JSONArray arr, TrackInfo t) {
        JSONObject best = null;
        double bestScore = -1e9;
        double wantDur = t.durationMs > 0 ? t.durationMs / 1000.0 : -1;
        String nTitle = norm(t.title);
        String nArtist = norm(t.artist);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            boolean instr = o.optBoolean("instrumental", false);
            String synced = o.optString("syncedLyrics", "");
            String plain = o.optString("plainLyrics", "");
            boolean hasSynced = synced != null && !synced.trim().isEmpty();
            boolean hasPlain = plain != null && !plain.trim().isEmpty();
            if (!instr && !hasSynced && !hasPlain) continue;
            double score = hasSynced ? 100 : 0;
            double dur = o.optDouble("duration", -1);
            if (wantDur > 0 && dur > 0) {
                double d = Math.abs(dur - wantDur);
                if (d < 1.5) score += 50;
                else if (d < 5) score += 25;
                else if (d > 20) score -= 30;
            }
            String cn = norm(o.optString("trackName", ""));
            String an = norm(o.optString("artistName", ""));
            if (!nTitle.isEmpty() && !cn.isEmpty() && (cn.contains(nTitle) || nTitle.contains(cn))) score += 12;
            if (!nArtist.isEmpty() && !an.isEmpty() && (an.contains(nArtist) || nArtist.contains(an))) score += 12;
            if (score > bestScore) {
                bestScore = score;
                best = o;
            }
        }
        return best == null ? null : fromLrclibRecord(best, t);
    }

    // ------------------------------------------------------------------ NetEase

    private static final Pattern YRC_LINE = Pattern.compile("^\\[(\\d+),(\\d+)\\]");
    private static final Pattern YRC_WORD = Pattern.compile("\\((\\d+),(\\d+),-?\\d+\\)");

    private Result netease(TrackInfo t) {
        String title = titleVariants(t.title).length > 0 ? titleVariants(t.title)[0] : t.title;
        String artist = artistVariants(t.artist).length > 0 ? artistVariants(t.artist)[0] : t.artist;
        String q = (title + " " + artist).trim();
        String sbody = getText("https://music.163.com/api/search/get/web?s=" + enc(q) + "&type=1&limit=6&offset=0", "https://music.163.com/");
        if (sbody == null) return null;
        JSONObject root;
        try {
            root = new JSONObject(sbody);
        } catch (Throwable e) {
            return null;
        }
        JSONObject result = root.optJSONObject("result");
        JSONArray songs = result == null ? null : result.optJSONArray("songs");
        if (songs == null || songs.length() == 0) return null;
        double wantDur = t.durationMs > 0 ? t.durationMs / 1000.0 : -1;
        String nTitle = norm(t.title);
        String nArtist = norm(t.artist);
        long bestId = -1;
        double bestScore = -1e9;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s = songs.optJSONObject(i);
            if (s == null) continue;
            double score = 0;
            double dur = s.optLong("duration", 0) / 1000.0;
            if (wantDur > 0 && dur > 0) {
                double d = Math.abs(dur - wantDur);
                if (d < 1.5) score += 50;
                else if (d < 5) score += 25;
                else if (d > 20) score -= 30;
            }
            String nm = norm(s.optString("name", ""));
            if (!nTitle.isEmpty() && !nm.isEmpty() && (nm.contains(nTitle) || nTitle.contains(nm))) score += 14;
            JSONArray ar = s.optJSONArray("artists");
            if (ar != null && ar.length() > 0) {
                String an = norm(ar.optJSONObject(0) == null ? "" : ar.optJSONObject(0).optString("name", ""));
                if (!nArtist.isEmpty() && !an.isEmpty() && (an.contains(nArtist) || nArtist.contains(an))) score += 14;
            }
            if (score > bestScore) {
                bestScore = score;
                bestId = s.optLong("id", -1);
            }
        }
        if (bestId < 0) return null;
        String lbody = getText("https://music.163.com/api/song/lyric?id=" + bestId + "&lv=1&kv=1&tv=1&rv=1&yv=1&yrv=1&ytv=1", "https://music.163.com/");
        if (lbody == null) return null;
        JSONObject lr;
        try {
            lr = new JSONObject(lbody);
        } catch (Throwable e) {
            return null;
        }
        float dur = t.durationMs / 1000f;
        // word-level yrc first
        String yrc = joinYrc(lr.optJSONObject("yrc"));
        if (yrc != null) {
            Result r = fromYrc(yrc, t, dur);
            if (r != null) return r;
        }
        String lrc = "";
        JSONObject lrcObj = lr.optJSONObject("lrc");
        if (lrcObj != null) lrc = lrcObj.optString("lyric", "");
        if (lrc != null && !lrc.trim().isEmpty()) {
            Result r = fromSynced(lrc, t, "netease", false);
            if (r != null) return r;
        }
        String roma = "";
        JSONObject ro = lr.optJSONObject("romalrc");
        if (ro != null) roma = ro.optString("lyric", "");
        if (roma != null && !roma.trim().isEmpty()) return fromPlain(roma, t, "netease");
        return null;
    }

    private static String joinYrc(JSONObject yrcObj) {
        if (yrcObj == null) return null;
        JSONArray arr = yrcObj.optJSONArray("yrc");
        if (arr == null || arr.length() == 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String l = o.optString("lyric", "");
            if (!l.isEmpty()) sb.append(l).append('\n');
        }
        String s = sb.toString();
        return s.trim().isEmpty() ? null : s;
    }

    /** NetEase yrc: "[startMs,durMs](wStartMs,wDurMs,0)word (wStartMs,...)word ..." per line. */
    private Result fromYrc(String yrc, TrackInfo t, float dur) {
        List<LyricParser.RawLine> raw = new ArrayList<>();
        for (String line : yrc.split("\\r?\\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            Matcher lm = YRC_LINE.matcher(s);
            if (!lm.find()) continue;
            float start = Float.parseFloat(lm.group(1)) / 1000f;
            String body = s.substring(lm.end());
            Matcher wm = YRC_WORD.matcher(body);
            List<float[]> wTimes = new ArrayList<>();
            List<Integer> wStarts = new ArrayList<>();
            List<Integer> wEnds = new ArrayList<>();
            while (wm.find()) {
                wTimes.add(new float[]{Float.parseFloat(wm.group(1)) / 1000f, Float.parseFloat(wm.group(2)) / 1000f});
                wStarts.add(wm.start());
                wEnds.add(wm.end());
            }
            if (wTimes.isEmpty()) continue;
            LyricParser.RawLine r = new LyricParser.RawLine();
            r.start = start;
            List<Float> ws = new ArrayList<>();
            List<String> wt = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < wTimes.size(); i++) {
                int from = wEnds.get(i);
                int to = i + 1 < wTimes.size() ? wStarts.get(i + 1) : body.length();
                String word = body.substring(from, Math.max(from, to)).trim();
                if (word.isEmpty()) continue;
                ws.add(wTimes.get(i)[0]);
                wt.add(word);
                if (text.length() > 0) text.append(' ');
                text.append(word);
            }
            if (ws.isEmpty()) continue;
            r.text = text.toString();
            r.wordStarts = new float[ws.size()];
            r.wordTexts = wt.toArray(new String[0]);
            for (int i = 0; i < ws.size(); i++) r.wordStarts[i] = ws.get(i);
            raw.add(r);
        }
        if (raw.isEmpty()) return null;
        LyricLine[] lines = LyricParser.buildLines(raw, dur);
        if (lines == null || lines.length == 0) return null;
        return new Result(lines, true, "netease", null, yrc, false, true);
    }

    // ------------------------------------------------------------------ Textyl

    private Result textyl(TrackInfo t) {
        String q = (t.title + " " + t.artist).trim();
        String body = getText("https://api.textyl.co/api/lyrics?q=" + enc(q), null);
        if (body == null) return null;
        try {
            JSONArray arr = new JSONArray(body);
            StringBuilder lrc = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                int sec = o.optInt("seconds", -1);
                String txt = o.optString("lyrics", "");
                if (sec < 0 || txt.trim().isEmpty()) continue;
                lrc.append('[').append(String.format(java.util.Locale.US, "%02d:%05.2f", sec / 60, (float) (sec % 60))).append(']').append(txt).append('\n');
            }
            if (lrc.length() == 0) return null;
            return fromSynced(lrc.toString(), t, "textyl", false);
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Lyrics.ovh

    private Result lyricsOvh(TrackInfo t) {
        String artist = artistVariants(t.artist).length > 0 ? artistVariants(t.artist)[0] : t.artist;
        String title = titleVariants(t.title).length > 0 ? titleVariants(t.title)[0] : t.title;
        String body = getText("https://api.lyrics.ovh/v1/" + enc(artist) + "/" + enc(title), null);
        if (body == null) return null;
        try {
            JSONObject o = new JSONObject(body);
            String lyrics = o.optString("lyrics", "");
            if (lyrics.trim().isEmpty()) return null;
            // drop the "Paroles de la chanson ..." header lyrics.ovh adds
            StringBuilder clean = new StringBuilder();
            for (String line : lyrics.split("\\r?\\n")) {
                String s = line.trim();
                if (s.startsWith("Paroles de la chanson") || s.startsWith("Lyrics")) continue;
                clean.append(s).append('\n');
            }
            return fromPlain(clean.toString(), t, "lyricsovh");
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ title cleaning

    private static String norm(String s) {
        return TextSanitizer.norm(s);
    }

    static String[] titleVariants(String title) {
        return TextSanitizer.titleVariants(title);
    }

    static String[] artistVariants(String artist) {
        return TextSanitizer.artistVariants(artist);
    }

    // ------------------------------------------------------------------ manual search

    /** One search hit the user can pin to the current track. */
    public static final class Match {
        public final String source, title, artist, album, raw;
        public final double durationSec;
        public final boolean synced, wordTimed;

        public Match(String source, String title, String artist, String album, double durationSec,
                     boolean synced, boolean wordTimed, String raw) {
            this.source = source;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.durationSec = durationSec;
            this.synced = synced;
            this.wordTimed = wordTimed;
            this.raw = raw;
        }
    }

    public interface SearchCallback {
        void onResults(List<Match> matches);
    }

    /** Free-text search on LRCLIB and NetEase at once; up to ~9 hits, synced first. */
    public void search(final String query, final SearchCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                final List<Match> out = new ArrayList<>();
                try {
                    String body = getText("https://lrclib.net/api/search?q=" + enc(query), null);
                    if (body != null) {
                        JSONArray arr = new JSONArray(body);
                        for (int i = 0; i < arr.length() && out.size() < 6; i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            if (o.optBoolean("instrumental", false)) continue;
                            String synced = o.optString("syncedLyrics", "");
                            String plain = o.optString("plainLyrics", "");
                            boolean hasS = synced != null && !synced.trim().isEmpty();
                            boolean hasP = plain != null && !plain.trim().isEmpty();
                            if (!hasS && !hasP) continue;
                            out.add(new Match("lrclib", o.optString("trackName", ""), o.optString("artistName", ""),
                                    o.optString("albumName", ""), o.optDouble("duration", 0), hasS, false, hasS ? synced : plain));
                        }
                    }
                } catch (Throwable ignored) {
                }
                try {
                    String body = getText("https://music.163.com/api/search/get/web?s=" + enc(query) + "&type=1&limit=5&offset=0", "https://music.163.com/");
                    if (body != null) {
                        JSONObject root = new JSONObject(body);
                        JSONObject result = root.optJSONObject("result");
                        JSONArray songs = result == null ? null : result.optJSONArray("songs");
                        int added = 0;
                        for (int i = 0; songs != null && i < songs.length() && added < 3; i++) {
                            JSONObject s = songs.optJSONObject(i);
                            if (s == null) continue;
                            long id = s.optLong("id", -1);
                            if (id < 0) continue;
                            String lbody = getText("https://music.163.com/api/song/lyric?id=" + id + "&lv=1&kv=1&tv=1&rv=1&yv=1&yrv=1", "https://music.163.com/");
                            if (lbody == null) continue;
                            JSONObject lr = new JSONObject(lbody);
                            String yrc = joinYrc(lr.optJSONObject("yrc"));
                            String lrc = "";
                            JSONObject lo = lr.optJSONObject("lrc");
                            if (lo != null) lrc = lo.optString("lyric", "");
                            boolean hasY = yrc != null;
                            boolean hasL = lrc != null && !lrc.trim().isEmpty();
                            if (!hasY && !hasL) continue;
                            JSONArray ar = s.optJSONArray("artists");
                            String an = ar != null && ar.length() > 0 && ar.optJSONObject(0) != null ? ar.optJSONObject(0).optString("name", "") : "";
                            out.add(new Match("netease", s.optString("name", ""), an, s.optString("album", ""),
                                    s.optLong("duration", 0) / 1000.0, true, hasY, hasY ? yrc : lrc));
                            added++;
                        }
                    }
                } catch (Throwable ignored) {
                }
                // synced first, word-timed before line-timed
                java.util.Collections.sort(out, new java.util.Comparator<Match>() {
                    @Override
                    public int compare(Match a, Match b) {
                        int ta = LyricsRank.tier(a.synced, a.wordTimed), tb = LyricsRank.tier(b.synced, b.wordTimed);
                        return tb - ta;
                    }
                });
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onResults(out);
                    }
                });
            }
        });
    }

    /** Pin a search hit to the track: it becomes the manual lyrics and wins over every provider. */
    public Result pin(TrackInfo t, Match m) {
        if (t == null || m == null || m.raw == null) return null;
        return saveManual(t, m.raw);
    }
}
