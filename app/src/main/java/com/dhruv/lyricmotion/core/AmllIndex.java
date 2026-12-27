package com.dhruv.lyricmotion.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

/**
 * The catalogue of the AMLL TTML DB (github.com/amll-dev/amll-ttml-db), a community collection of hand
 * timed, word-synced lyrics. The project has no search service: it publishes one JSON row per file, oldest
 * first. That file is reduced to the four things a lookup needs, kept on disk, and checked for changes
 * every few days with its ETag, which costs nothing while it is unchanged.
 */
final class AmllIndex {
    private static final String BASE = "https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main/";
    private static final String INDEX = BASE + "metadata/raw-lyrics-index.jsonl";
    private static final long REFRESH_MS = 4L * 24L * 3600L * 1000L;
    /** After a failed check, wait before asking again: the old catalogue still serves. */
    private static final long RETRY_MS = 3600L * 1000L;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final char SEP = '\u001F';
    private static final Pattern FILE_NAME = Pattern.compile("[\\w.-]{1,120}\\.ttml");

    /** One timed file. */
    static final class Row implements LyricMatch.Scored {
        final String[] titles, artists;
        final String file, author;
        private final String[] norms;
        LyricMatch.Score score = LyricMatch.NO;

        Row(String[] titles, String[] artists, String file, String author) {
            this.titles = titles;
            this.artists = artists;
            this.file = file;
            this.author = author;
            norms = new String[titles.length];
            for (int i = 0; i < norms.length; i++) norms[i] = TextSanitizer.norm(titles[i]);
        }

        @Override
        public LyricMatch.Score score() {
            return score;
        }

        String url() {
            return BASE + "raw-lyrics/" + file;
        }
    }

    private final File file;
    private final LyricLookup.Network network;
    private final Executor background;
    private List<Row> rows;
    private String etag = "";
    private long checkedAt;
    private boolean checking;

    AmllIndex(File file, LyricLookup.Network network, Executor background) {
        this.file = file;
        this.network = network;
        this.background = background;
    }

    /** The files that match a song, best first and newest first among equals; at most two. */
    synchronized List<Row> find(LyricMatch.Song song) throws LyricLookup.Down {
        ready();
        List<String> wanted = new ArrayList<>();
        for (TextSanitizer.Reading r : song.readings) {
            wanted.add(TextSanitizer.norm(r.title));
            if (Deva.hasDevanagari(r.title)) wanted.add(TextSanitizer.norm(Deva.romanize(r.title)));
        }
        List<Row> hits = new ArrayList<>();
        for (int i = rows.size() - 1; i >= 0; i--) {
            Row row = rows.get(i);
            if (!mayMatch(row, wanted)) continue;
            LyricMatch.Score best = LyricMatch.NO;
            StringBuilder names = new StringBuilder();
            for (String a : row.artists) names.append(names.length() > 0 ? ", " : "").append(a);
            for (String t : row.titles) {
                LyricMatch.Score s = LyricMatch.score(song, t, names.toString(), 0);
                if (s.use > best.use || (s.use == best.use && s.value > best.value)) best = s;
            }
            if (best.use == LyricMatch.REJECT) continue;
            row.score = best;
            hits.add(row);
        }
        LyricMatch.bestFirst(hits);
        return hits.size() > 2 ? hits.subList(0, 2) : hits;
    }

    /** Search by hand: files whose title is in the query, those whose artist is in it too first; at most three. */
    synchronized List<Row> search(String query) throws LyricLookup.Down {
        ready();
        final String q = TextSanitizer.norm(query);
        final Map<Row, Integer> fit = new HashMap<>();
        for (Row row : rows) {
            int len = 0;
            boolean whole = false;
            for (String n : row.norms) {
                if (n.length() >= 2 && q.contains(n)) len = Math.max(len, n.length());
                whole |= n.equals(q) || (q.length() >= 3 && n.contains(q));
            }
            boolean artist = false;
            for (String a : row.artists) {
                String n = TextSanitizer.norm(a);
                artist |= n.length() >= 2 && q.contains(n);
            }
            if (whole || (len > 0 && artist)) fit.put(row, len + (artist ? 1000 : 0));
        }
        List<Row> out = new ArrayList<>(fit.keySet());
        Collections.sort(out, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int d = fit.get(b) - fit.get(a);
                return d != 0 ? d : b.file.compareTo(a.file);      // names start with the upload time
            }
        });
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    /** A cheap text test before the full comparison, which would be slow over thousands of rows. */
    private static boolean mayMatch(Row row, List<String> wanted) {
        for (String n : row.norms) {
            if (n.isEmpty()) continue;
            for (String w : wanted) {
                if (w.equals(n) || (Math.min(w.length(), n.length()) >= 3 && (w.contains(n) || n.contains(w)))) return true;
            }
        }
        return false;
    }

    /** Make sure there is a catalogue. An old one is used as it is while a newer one is fetched. */
    private void ready() throws LyricLookup.Down {
        if (rows == null) load();
        if (rows == null) {
            Update u = fetch("");
            if (u.rows.isEmpty()) throw new LyricLookup.Down(u.offline);
            apply(u);
            return;
        }
        long age = System.currentTimeMillis() - checkedAt;
        if ((age >= 0 && age < REFRESH_MS) || checking) return;
        checking = true;
        final String known = etag;
        background.execute(new Runnable() {
            @Override
            public void run() {
                Update u = fetch(known);
                synchronized (AmllIndex.this) {
                    apply(u);
                    checking = false;
                }
            }
        });
    }

    /** What a check of the published catalogue brought. */
    private static final class Update {
        List<Row> rows = new ArrayList<>();
        String etag = "";
        boolean unchanged, offline;
    }

    /**
     * Fetch the catalogue unless it is still the one with this ETag. On its own connection: skipping to
     * the next song must not throw away the half megabyte that every later song needs.
     */
    private Update fetch(String known) {
        Update u = new Update();
        LyricLookup.Http http = network.open();
        try {
            LyricLookup.Reply r = http.get(INDEX, null, known.isEmpty() ? null : known);
            u.unchanged = r.code == 304;
            if (r.code == 200 && r.body != null) u.rows = read(r.body);
            u.etag = r.etag == null ? "" : r.etag;
        } catch (IOException e) {
            u.offline = true;
        } finally {
            http.close();
        }
        return u;
    }

    private void apply(Update u) {
        long now = System.currentTimeMillis();
        if (!u.rows.isEmpty()) {
            rows = u.rows;
            etag = u.etag;
        } else if (!u.unchanged) {
            checkedAt = now - REFRESH_MS + RETRY_MS;
            return;
        }
        checkedAt = now;
        save();
    }

    /** The project's JSON rows: {"metadata":[["musicName",[...]],["artists",[...]],...],"rawLyricFile":"..."}. */
    static List<Row> read(String jsonl) {
        List<Row> out = new ArrayList<>();
        for (String line : LyricParser.rows(jsonl)) {
            Object o = Json.parse(line);
            String name = Json.str(o, "rawLyricFile");
            if (!FILE_NAME.matcher(name).matches()) continue;
            String[] titles = {}, artists = {};
            String author = "";
            for (Object pair : Json.list(o, "metadata")) {
                if (!(pair instanceof List) || ((List<?>) pair).size() < 2) continue;
                Object key = ((List<?>) pair).get(0), value = ((List<?>) pair).get(1);
                if ("musicName".equals(key)) titles = texts(value);
                else if ("artists".equals(key)) artists = texts(value);
                else if ("ttmlAuthorGithubLogin".equals(key) && texts(value).length > 0) author = texts(value)[0];
            }
            if (titles.length > 0) out.add(new Row(titles, artists, name, author));
        }
        return out;
    }

    private static String[] texts(Object list) {
        List<String> out = new ArrayList<>();
        if (list instanceof List) for (Object v : (List<?>) list) {
            if (v instanceof String && !((String) v).trim().isEmpty()) out.add(((String) v).replaceAll("[\\p{Cntrl}]", " ").trim());
        }
        return out.toArray(new String[0]);
    }

    // ---------------------------------------------------------------- the copy on disk

    private void load() {
        byte[] data = file.isFile() ? LyricStore.readAll(file, 8L * 1024 * 1024) : null;
        if (data == null) return;
        String[] lines = new String(data, UTF8).split("\n");
        String[] head = lines[0].split("\t", -1);
        if (head.length != 3 || !"amll 1".equals(head[0])) return;
        List<Row> out = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String[] c = lines[i].split("\t", -1);
            if (c.length == 4) out.add(new Row(c[0].split(String.valueOf(SEP)), c[1].split(String.valueOf(SEP)), c[2], c[3]));
        }
        if (out.isEmpty()) return;
        rows = out;
        checkedAt = (long) Json.number(head[1], 0);
        etag = head[2];
    }

    private void save() {
        StringBuilder sb = new StringBuilder("amll 1\t").append(checkedAt).append('\t').append(etag.replaceAll("\\s", "")).append('\n');
        for (Row r : rows) {
            sb.append(join(r.titles)).append('\t').append(join(r.artists)).append('\t').append(r.file).append('\t').append(r.author).append('\n');
        }
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
        LyricStore.writeAtomic(file, sb.toString().getBytes(UTF8));
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (String s : a) sb.append(sb.length() > 0 ? String.valueOf(SEP) : "").append(s);
        return sb.toString();
    }
}
