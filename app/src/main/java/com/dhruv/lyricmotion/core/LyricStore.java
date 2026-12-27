package com.dhruv.lyricmotion.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lyrics on disk, one small text file per song: a few "name=value" rows, an empty row, then the lyrics
 * as {@link LyricFormats#normalise} left them. Writes are atomic (temporary file, then rename), so a
 * killed process never leaves half a song. What the app fetched is dropped oldest-used first when it
 * outgrows its limit; what the user loaded or pinned is never dropped.
 */
public final class LyricStore {
    private static final String MAGIC = "lyricmotion-lyrics 1";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long DAY = 24L * 3600L * 1000L;

    /** What is known about one song. */
    public static final class Entry {
        /** null when no lyrics are stored: a miss, or an instrumental */
        public String body;
        /** provider id, or "manual" */
        public String source = "";
        public String note = "";
        /** the lyrics were checked against the song's title, artist and length */
        public boolean sure;
        public boolean instrumental;
        /** when the providers were last asked for all of this, wall clock ms */
        public long savedAt;
        /** length of the track they were saved for, 0 if unknown */
        public double durationSec;
        /** providers that have given their final answer for this song */
        public final Set<String> asked = new TreeSet<>();
    }

    private final File dir;
    private final long maxBytes;
    /** bytes of fetched entries on disk; -1 until counted */
    private long used = -1;

    public LyricStore(File dir, long maxBytes) {
        this.dir = dir;
        this.maxBytes = maxBytes;
    }

    /** 128 bits of SHA-256: a 32-bit hash could show one song's lyrics on another. */
    static String fileName(String key, boolean own) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF8));
            StringBuilder sb = new StringBuilder(40);
            for (int i = 0; i < 16; i++) sb.append(String.format(Locale.ROOT, "%02x", h[i] & 255));
            return sb.append(own ? ".own" : ".lyrics").toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);      // every Java platform must have SHA-256
        }
    }

    /** @param own the user's own lyrics for the song, or the ones the app found */
    public synchronized Entry read(String key, boolean own) {
        File f = new File(dir, fileName(key, own));
        if (!f.isFile()) return null;
        Entry e = decode(readAll(f, 4L * LyricFormats.MAX_CHARS));
        long now = System.currentTimeMillis();
        // remembers use for the size limit; once a day is precise enough and spares the flash
        if (e != null && !own && now - f.lastModified() > DAY) f.setLastModified(now);
        return e;
    }

    public synchronized boolean write(String key, boolean own, Entry e) {
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        File f = new File(dir, fileName(key, own));
        long before = own ? 0 : f.length();
        byte[] data = encode(e);
        if (!writeAtomic(f, data)) return false;
        if (!own) {
            if (used >= 0) used += data.length - before;
            trim(f);
        }
        return true;
    }

    public synchronized void delete(String key, boolean own) {
        File f = new File(dir, fileName(key, own));
        long size = f.length();
        if (f.delete() && !own && used >= 0) used -= size;
    }

    /** Forget everything the app fetched; the user's own lyrics stay. */
    public synchronized void clearFetched() {
        for (File f : fetched()) f.delete();
        used = 0;
    }

    private List<File> fetched() {
        List<File> out = new ArrayList<>();
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (f.getName().endsWith(".lyrics")) out.add(f);
        return out;
    }

    /** Drop the longest unused entries until a tenth of the space is free again. */
    private void trim(File justWritten) {
        if (used >= 0 && used <= maxBytes) return;
        File[] all = fetched().toArray(new File[0]);
        final long[] when = new long[all.length];
        long total = 0;
        Integer[] order = new Integer[all.length];
        for (int i = 0; i < all.length; i++) {
            when[i] = all[i].lastModified();
            total += all[i].length();
            order[i] = i;
        }
        if (total > maxBytes) {
            Arrays.sort(order, new Comparator<Integer>() {
                @Override
                public int compare(Integer a, Integer b) {
                    return Long.compare(when[a], when[b]);
                }
            });
            for (int i : order) {
                if (total <= maxBytes - maxBytes / 10) break;
                long size = all[i].length();
                if (!all[i].equals(justWritten) && all[i].delete()) total -= size;
            }
        }
        used = total;
    }

    // ---------------------------------------------------------------- files

    static byte[] readAll(File f, long limit) {
        if (f.length() > limit) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length() + 16);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    static boolean writeAtomic(File f, byte[] data) {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.flush();
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(f)) return true;
        tmp.delete();
        return false;
    }

    private static byte[] encode(Entry e) {
        StringBuilder sb = new StringBuilder(MAGIC).append('\n');
        row(sb, "source", e.source);
        row(sb, "note", e.note);
        if (e.sure) row(sb, "sure", "1");
        row(sb, "saved", String.valueOf(e.savedAt));
        row(sb, "duration", String.valueOf(e.durationSec));
        if (e.instrumental) row(sb, "instrumental", "1");
        for (String p : e.asked) row(sb, "asked", p);
        if (e.body != null) sb.append('\n').append(e.body);
        return sb.toString().getBytes(UTF8);
    }

    private static void row(StringBuilder sb, String name, String value) {
        if (value != null && !value.isEmpty()) sb.append(name).append('=').append(value.replace('\n', ' ')).append('\n');
    }

    private static Entry decode(byte[] data) {
        if (data == null) return null;
        String s = new String(data, UTF8);
        if (!s.startsWith(MAGIC + "\n")) return null;
        Entry e = new Entry();
        int at = MAGIC.length() + 1;
        while (at < s.length()) {
            int nl = s.indexOf('\n', at);
            if (nl < 0) nl = s.length();
            if (nl == at) {                          // the empty row: the rest is the lyrics
                e.body = s.substring(at + 1);
                break;
            }
            String row = s.substring(at, nl);
            int eq = row.indexOf('=');
            if (eq > 0) set(e, row.substring(0, eq), row.substring(eq + 1));
            at = nl + 1;
        }
        return e;
    }

    private static void set(Entry e, String name, String value) {
        switch (name) {
            case "source": e.source = value; break;
            case "note": e.note = value; break;
            case "sure": e.sure = "1".equals(value); break;
            case "saved": e.savedAt = (long) Json.number(value, 0); break;
            case "duration": e.durationSec = Json.number(value, 0); break;
            case "instrumental": e.instrumental = "1".equals(value); break;
            case "asked": e.asked.add(value); break;
            default:                                 // written by a newer version
        }
    }
}
