package com.dhruv.lyricmotion.core;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What each provider is asked, and how its answer is read. Every record is scored against the playing
 * song by {@link LyricMatch} before its lyrics are looked at.
 */
public final class LyricSources {

    /** Where answers go while a provider is still being asked. */
    interface Sink {
        /** @return false when the text holds no usable lyrics */
        boolean offer(String source, String raw, String note, LyricMatch.Score score);

        void offerInstrumental(LyricMatch.Score score);

        /** Nothing better can come: stop asking. */
        boolean satisfied();

        boolean cancelled();
    }

    /** One record of a search by hand. */
    public static final class Hit {
        public final String source, title, artist, album, raw, note;
        public final double durationSec;
        public final boolean synced, wordTimed;

        Hit(String source, String title, String artist, String album, double durationSec, String raw, String note, LyricFormats.Parsed p) {
            this.source = source;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.durationSec = durationSec;
            this.raw = raw;
            this.note = note;
            this.synced = p.synced;
            this.wordTimed = p.wordTimed;
        }
    }

    private final AmllIndex amll;

    LyricSources(AmllIndex amll) {
        this.amll = amll;
    }

    void ask(String provider, LyricMatch.Song song, LyricLookup.Fetch net, Sink sink) throws LyricLookup.Down {
        switch (provider) {
            case "lrclib": lrclib(song, net, sink); break;
            case "amll": amll(song, net, sink); break;
            case "netease": netease(song, net, sink); break;
            case "lyricsovh": lyricsOvh(song, net, sink); break;
            default:                                   // a provider this version no longer has
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- LRCLIB

    private static final String LRCLIB = "https://lrclib.net/api/";

    /**
     * /api/get finds the exact title, artist and length (within 2 s) but returns the oldest record, not the
     * best one, so /api/search follows for word times. One request at a time, as the service asks.
     */
    private static void lrclib(LyricMatch.Song song, LyricLookup.Fetch net, Sink sink) throws LyricLookup.Down {
        TextSanitizer.Reading first = song.readings.get(0);
        boolean found = false;
        if (!first.artist.isEmpty()) {
            String url = LRCLIB + "get?track_name=" + enc(first.title) + "&artist_name=" + enc(first.artist);
            // the server refuses lengths over an hour
            if (song.durationSec >= 1 && song.durationSec <= 3600) url += "&duration=" + Math.round(song.durationSec);
            found = offerRecord(Json.parse(net.text(url, null)), song, sink);
        }
        Set<String> searches = new LinkedHashSet<>();
        for (TextSanitizer.Reading r : song.readings) {
            List<String> who = TextSanitizer.artists(r.artist);
            searches.add("track_name=" + enc(r.title) + (who.isEmpty() ? "" : "&artist_name=" + enc(who.get(0))));
        }
        List<String> who = TextSanitizer.artists(first.artist);
        searches.add("q=" + enc((first.title + " " + (who.isEmpty() ? "" : who.get(0))).trim()));
        if (Deva.hasDevanagari(first.title)) searches.add("q=" + enc(Deva.romanize(first.title)));
        for (String q : searches) {
            if (sink.satisfied()) return;
            found |= offerBest(Json.parse(net.text(LRCLIB + "search?" + q, null)), song, sink);
            if (found) return;
        }
    }

    private static final class Record implements LyricMatch.Scored {
        final Object json;
        final LyricMatch.Score score;

        Record(Object json, LyricMatch.Score score) {
            this.json = json;
            this.score = score;
        }

        @Override
        public LyricMatch.Score score() {
            return score;
        }
    }

    /** Offer the records of a search that belong to the song; true when one had lyrics. */
    static boolean offerBest(Object array, LyricMatch.Song song, Sink sink) {
        if (!(array instanceof List)) return false;
        List<Record> fit = new ArrayList<>();
        for (Object o : (List<?>) array) {
            LyricMatch.Score s = lrclibScore(o, song);
            if (s.use != LyricMatch.REJECT) fit.add(new Record(o, s));
        }
        LyricMatch.bestFirst(fit);
        boolean any = false;
        for (int i = 0; i < Math.min(8, fit.size()); i++) any |= offerRecord(fit.get(i).json, song, sink);
        return any;
    }

    private static LyricMatch.Score lrclibScore(Object o, LyricMatch.Song song) {
        String title = Json.str(o, "trackName");
        return LyricMatch.score(song, title.isEmpty() ? Json.str(o, "name") : title, Json.str(o, "artistName"), Json.num(o, "duration", 0));
    }

    static boolean offerRecord(Object o, LyricMatch.Song song, Sink sink) {
        if (!(o instanceof Map)) return false;
        LyricMatch.Score s = lrclibScore(o, song);
        if (s.use == LyricMatch.REJECT) return false;
        if (Json.bool(o, "instrumental")) {
            sink.offerInstrumental(s);
            return false;
        }
        String raw = lrclibText(o);
        return sink.offer("lrclib", raw, "", s) || sink.offer("lrclib", Json.str(o, "syncedLyrics"), "", s)
                || sink.offer("lrclib", Json.str(o, "plainLyrics"), "", s);
    }

    /** The best timed text a record has: word sync (as a Lyricsfile), then line sync, then plain. */
    private static String lrclibText(Object o) {
        String file = Json.str(o, "lyricsfile");
        if (Json.bool(o, "hasWordSync") && !file.isEmpty()) return file;
        String synced = Json.str(o, "syncedLyrics");
        if (!synced.trim().isEmpty()) return synced;
        String plain = Json.str(o, "plainLyrics");
        return plain.trim().isEmpty() ? file : plain;
    }

    // ---------------------------------------------------------------- AMLL TTML DB

    private void amll(LyricMatch.Song song, LyricLookup.Fetch net, Sink sink) throws LyricLookup.Down {
        for (AmllIndex.Row row : amll.find(song)) {
            if (sink.satisfied()) return;
            String xml = net.text(row.url(), null);
            if (xml != null && sink.offer("amll", xml, amllNote(row), fitLength(row.score, xml, song))) return;
        }
    }

    private static String amllNote(AmllIndex.Row row) {
        return row.author.isEmpty() ? "AMLL TTML DB" : "Timed by " + row.author + " \u00B7 AMLL TTML DB";
    }

    /** The catalogue has no track lengths, but words that go on after the track ends belong to another version. */
    static LyricMatch.Score fitLength(LyricMatch.Score s, String xml, LyricMatch.Song song) {
        if (song.durationSec <= 0) return s;
        double sung = LyricFormats.parse(xml, 0f).sungUntil();
        if (sung > song.durationSec + 3) return new LyricMatch.Score(LyricMatch.WORDS_ONLY, s.value * 0.8f);
        // half a song without words is possible, but more often a longer recording
        if (song.durationSec - sung > Math.max(60, song.durationSec * 0.4)) return new LyricMatch.Score(s.use, s.value * 0.85f);
        return s;
    }

    // ---------------------------------------------------------------- NetEase

    /** Not search/get/web: outside China that one scrambles its answer. */
    private static final String NETEASE = "https://music.163.com/";

    private static final class NetSong implements LyricMatch.Scored {
        String id, title, artist, album;
        double durationSec;
        LyricMatch.Score score = LyricMatch.NO;

        @Override
        public LyricMatch.Score score() {
            return score;
        }
    }

    private static List<NetSong> neteaseSearch(String query, int limit, LyricLookup.Fetch net) throws LyricLookup.Down {
        Object root = Json.parse(net.text(NETEASE + "api/search/get?s=" + enc(query) + "&type=1&limit=" + limit + "&offset=0", NETEASE));
        // the service answers 200 with an error code of its own, or with scrambled text, when it refuses a caller
        if (root == null || Json.num(root, "code", 200) != 200 || !Json.str(root, "result").isEmpty()) throw new LyricLookup.Down(false);
        List<NetSong> out = new ArrayList<>();
        for (Object o : Json.list(Json.map(root, "result"), "songs")) {
            NetSong s = new NetSong();
            s.id = Json.str(o, "id");
            s.title = Json.str(o, "name");
            StringBuilder who = new StringBuilder();
            for (Object a : Json.list(o, "artists")) who.append(who.length() > 0 ? ", " : "").append(Json.str(a, "name"));
            s.artist = who.toString();
            s.album = Json.str(Json.map(o, "album"), "name");
            s.durationSec = Json.num(o, "duration", 0) / 1000;
            if (!s.id.isEmpty()) out.add(s);
        }
        return out;
    }

    private static void netease(LyricMatch.Song song, LyricLookup.Fetch net, Sink sink) throws LyricLookup.Down {
        for (TextSanitizer.Reading r : song.readings) {
            List<String> who = TextSanitizer.artists(r.artist);
            List<NetSong> fit = new ArrayList<>();
            for (NetSong s : neteaseSearch((r.title + " " + (who.isEmpty() ? "" : who.get(0))).trim(), 10, net)) {
                s.score = LyricMatch.score(song, s.title, s.artist, s.durationSec);
                if (s.score.use != LyricMatch.REJECT) fit.add(s);
            }
            LyricMatch.bestFirst(fit);
            for (int i = 0; i < Math.min(2, fit.size()); i++) {
                if (sink.satisfied()) return;
                if (offerNetease(neteaseLyric(fit.get(i).id, net), fit.get(i).score, sink)) return;
            }
        }
    }

    /** The word-timed endpoint first; the older one still has line times when it gives nothing. */
    private static Object neteaseLyric(String id, LyricLookup.Fetch net) throws LyricLookup.Down {
        Object v1 = Json.parse(net.text(NETEASE + "api/song/lyric/v1?id=" + enc(id) + "&cp=false&tv=-1&lv=0&rv=0&kv=0&yv=0&ytv=0&yrv=0", NETEASE));
        if (!neteaseText(v1).isEmpty() || Json.bool(v1, "nolyric")) return v1;
        return Json.parse(net.text(NETEASE + "api/song/lyric?id=" + enc(id) + "&lv=1&kv=1&tv=-1&rv=1", NETEASE));
    }

    static boolean offerNetease(Object answer, LyricMatch.Score score, Sink sink) {
        if (Json.bool(answer, "nolyric")) {
            sink.offerInstrumental(score);
            return true;
        }
        return sink.offer("netease", neteaseText(answer), "", score);
    }

    /** Word-timed text if there is any, else line-timed, with the romanised and translated rows merged in; "" for none. */
    static String neteaseText(Object answer) {
        String yrc = lyricIn(answer, "yrc"), lrc = lyricIn(answer, "lrc");
        boolean words = LyricFormats.isYrc(yrc);
        String main = words ? yrc : lrc;
        if (main.trim().isEmpty()) return "";
        String roman = lyricIn(answer, words ? "yromalrc" : "romalrc");
        if (roman.isEmpty()) roman = lyricIn(answer, "romalrc");
        String trans = lyricIn(answer, "tlyric");
        if (roman.isEmpty() && trans.isEmpty()) return main;
        List<LyricParser.RawLine> rows = words ? LyricFormats.readYrc(main) : LyricParser.parseLrc(main);
        if (!roman.isEmpty()) LyricFormats.attachSub(rows, roman);
        if (!trans.isEmpty()) LyricFormats.attachTrans(rows, trans);
        return LyricFormats.toLrc(rows);
    }

    /**
     * {"yrc":{"version":3,"lyric":"..."}} is what the service sends. Earlier copies of the API are said to
     * send a list of such objects, so that is read as well.
     */
    private static String lyricIn(Object answer, String key) {
        Object v = answer instanceof Map ? ((Map<?, ?>) answer).get(key) : null;
        if (v instanceof String) return (String) v;
        String text = Json.str(v, "lyric");
        if (!text.isEmpty()) return text;
        List<?> parts = v instanceof List ? (List<?>) v : Json.list(v, key);
        StringBuilder sb = new StringBuilder();
        for (Object p : parts) sb.append(p instanceof String ? (String) p : Json.str(p, "lyric")).append('\n');
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- Lyrics.ovh

    /** The service does not say which song it found, so its answer is never a confident one. */
    private static final float UNCHECKED = 0.6f;

    private static void lyricsOvh(LyricMatch.Song song, LyricLookup.Fetch net, Sink sink) throws LyricLookup.Down {
        TextSanitizer.Reading r = song.readings.get(0);
        if (r.artist.isEmpty()) return;
        // the names are path segments here, where a space is %20 and "+" is a plus
        String url = "https://api.lyrics.ovh/v1/" + enc(r.artist).replace("+", "%20") + "/" + enc(r.title).replace("+", "%20");
        sink.offer("lyricsovh", ovhText(Json.parse(net.text(url, null))), "", new LyricMatch.Score(LyricMatch.FULL, UNCHECKED));
    }

    static String ovhText(Object answer) {
        String text = Json.str(answer, "lyrics");
        // some songs start with a French header: "Paroles de la chanson … par …"
        return text.startsWith("Paroles de la chanson") ? text.substring(text.indexOf('\n') + 1) : text;
    }

    // ---------------------------------------------------------------- search by hand

    /** The providers that can be searched by free text. */
    static final String[] SEARCHABLE = {"lrclib", "amll", "netease"};

    /** Everything one provider has for a free text, in its own order. */
    List<Hit> search(String provider, String query, LyricLookup.Fetch net) throws LyricLookup.Down {
        List<Hit> out = new ArrayList<>();
        switch (provider) {
            case "lrclib":
                Object found = Json.parse(net.text(LRCLIB + "search?q=" + enc(query), null));
                if (found instanceof List) for (Object o : (List<?>) found) {
                    if (out.size() >= 8) break;
                    if (Json.bool(o, "instrumental")) continue;
                    String title = Json.str(o, "trackName");
                    add(out, "lrclib", title.isEmpty() ? Json.str(o, "name") : title, Json.str(o, "artistName"), Json.str(o, "albumName"),
                            Json.num(o, "duration", 0), lrclibText(o), "");
                }
                break;
            case "amll":
                for (AmllIndex.Row row : amll.search(query)) {
                    add(out, "amll", row.titles[0], row.artists.length > 0 ? row.artists[0] : "", "", 0, net.text(row.url(), null), amllNote(row));
                }
                break;
            case "netease":
                List<NetSong> songs = neteaseSearch(query, 5, net);
                for (int i = 0; i < Math.min(3, songs.size()); i++) {
                    NetSong s = songs.get(i);
                    add(out, "netease", s.title, s.artist, s.album, s.durationSec, neteaseText(neteaseLyric(s.id, net)), "");
                }
                break;
            default:
        }
        return out;
    }

    /** Best timed first; otherwise the order the hits came in, which is each provider's own relevance. */
    static void bestTimedFirst(List<Hit> hits) {
        Collections.sort(hits, new java.util.Comparator<Hit>() {
            @Override
            public int compare(Hit a, Hit b) {
                return LyricsRank.tier(b.synced, b.wordTimed) - LyricsRank.tier(a.synced, a.wordTimed);
            }
        });
    }

    private static void add(List<Hit> out, String source, String title, String artist, String album, double sec, String raw, String note) {
        if (raw == null) return;
        String text = LyricFormats.normalise(raw);
        LyricFormats.Parsed p = LyricFormats.parse(text, (float) sec);
        if (p.usable()) out.add(new Hit(source, title, artist, album, sec, text, note, p));
    }
}
