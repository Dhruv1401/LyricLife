package com.dhruv.lyricmotion.core;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises and reads every lyric format the app meets: LRC and word-level LRC, Apple style TTML,
 * NetEase yrc, LRCLIB's Lyricsfile, SubRip/WebVTT, and plain text. The format is found from the text
 * itself, so a file the user loads, a pinned search hit and a cached download all go through
 * {@link #parse} and need no label that could be lost or wrong.
 */
public final class LyricFormats {
    private LyricFormats() {
    }

    /** Bigger than any real lyric file; past it a file is something else. */
    public static final int MAX_CHARS = 2_000_000;

    /** What a text turned into. */
    public static final class Parsed {
        public final LyricLine[] lines;
        /** the line times come from the text, not from an estimate */
        public final boolean synced;
        /** at least half the lines carry their own word times */
        public final boolean wordTimed;
        /** the source says the track has no vocals */
        public final boolean instrumental;

        Parsed(LyricLine[] lines, boolean synced, boolean wordTimed, boolean instrumental) {
            this.lines = lines;
            this.synced = synced;
            this.wordTimed = wordTimed;
            this.instrumental = instrumental;
        }

        public boolean usable() {
            return lines.length > 0;
        }

        /** When the last word ends, or 0. */
        public float sungUntil() {
            float t = 0f;
            for (LyricLine l : lines) for (LyricWord w : l.words) t = Math.max(t, w.end);
            return t;
        }
    }

    private static final Pattern CREDIT = Pattern.compile("^\\s*(?:"
            // NetEase opens songs with rows like "作词 : name"
            + "[\u4e00-\u9fff/ ]{0,8}(?:词|詞|曲|制作|製作|制作人|製作人|监制|監製|录音|錄音|混音|母带|母帶|出品|发行|發行|统筹|策划|和声|和聲|吉他|贝斯|鼓|键盘|弦乐|企划|宣传|封面|版权|工程师|工程師)"
            + "|(?:lyrics?|music|words|composed|written|produced|arranged|mixed|mastered|recorded|vocals?) by"
            + "|lyricist|composer|producer|arranger|songwriters?|mixing engineer|mastering engineer|recording engineer"
            + "|OP|SP|ISRC)\\s*[:\uFF1A].*", Pattern.CASE_INSENSITIVE);
    private static final Pattern INSTRUMENTAL_TAG = Pattern.compile("^\\s*\\[au:\\s*instrumental\\s*]", Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);

    // ---------------------------------------------------------------- entry points

    /** Read lyrics in any known format. Never throws and never returns null. */
    public static Parsed parse(String raw, float songDuration) {
        if (raw == null || raw.length() > MAX_CHARS || raw.trim().isEmpty()) return new Parsed(new LyricLine[0], false, false, false);
        List<LyricParser.RawLine> rows;
        boolean voices = false;
        if (isTtml(raw)) {
            rows = TtmlReader.read(raw);
            voices = true;
        } else rows = timedRows(raw);
        if (rows.isEmpty() && INSTRUMENTAL_TAG.matcher(raw).find()) return new Parsed(new LyricLine[0], false, false, true);

        int sung = dropCredits(rows);
        if (sung < 0) return new Parsed(new LyricLine[0], false, false, true);
        if (sung == 0) return plain(isTtml(raw) || isYrc(raw) || isLyricsfile(raw) ? "" : raw, songDuration);
        if (allAtOnce(rows)) return plain(textOf(rows), songDuration);
        LyricLine[] lines = LyricParser.buildLines(rows, songDuration, voices);
        int timed = 0;
        for (LyricLine l : lines) if (l.wordTimed) timed++;
        return new Parsed(lines, true, timed * 2 >= lines.length, false);
    }

    private static Parsed plain(String text, float songDuration) {
        return new Parsed(LyricParser.buildUnsyncedLines(text, songDuration), false, false, false);
    }

    /** The words alone, one line per row: for using the text of a version whose times do not fit. */
    public static String plainText(String raw) {
        if (isTtml(raw)) return textOf(TtmlReader.read(raw));
        List<LyricParser.RawLine> rows = timedRows(raw);
        dropCredits(rows);
        return rows.isEmpty() ? raw : textOf(rows);
    }

    /**
     * The form lyrics are stored in: yrc, Lyricsfile and SubRip become word-level LRC, which keeps their
     * times to the millisecond in a third of the space; LRC, TTML and plain text stay as they came.
     */
    public static String normalise(String raw) {
        if (raw == null || !(isYrc(raw) || isLyricsfile(raw) || isSubRip(raw))) return raw;
        List<LyricParser.RawLine> rows = timedRows(raw);
        dropCredits(rows);
        return rows.isEmpty() ? raw : toLrc(rows);
    }

    private static List<LyricParser.RawLine> timedRows(String raw) {
        if (isYrc(raw)) return readYrc(raw);
        if (isLyricsfile(raw)) return readLyricsfile(MiniYaml.parse(raw));
        if (isSubRip(raw)) return readSubRip(raw);
        return LyricParser.parseLrc(raw);
    }

    // ---------------------------------------------------------------- recognising a format

    static boolean isTtml(String raw) {
        int p = raw.indexOf("<p");
        return p >= 0 && (raw.contains("<tt") || raw.indexOf("begin=", p) > 0);
    }

    /** yrc rows start "[12340,3400]", often after JSON credit rows. */
    static boolean isYrc(String raw) {
        int from = 0;
        for (int tries = 0; tries < 40 && from >= 0 && from < raw.length(); tries++) {
            int[] n = new int[3];
            if (numbers(raw, LyricParser.isSpace(raw.charAt(from)) ? from + 1 : from, '[', ']', 2, n) > 0) return true;
            int nl = raw.indexOf('\n', from);
            from = nl < 0 ? -1 : nl + 1;
        }
        return false;
    }

    static boolean isLyricsfile(String raw) {
        return raw.contains("start_ms:") && raw.contains("lines:");
    }

    static boolean isSubRip(String raw) {
        int arrow = raw.indexOf("-->");
        return arrow > 0 && arrow < 4000 && raw.lastIndexOf(':', arrow) > 0;
    }

    // ---------------------------------------------------------------- yrc

    /** Read count whole numbers "12,34" between two brackets at i; returns the index after them, or -1. */
    private static int numbers(String s, int i, char open, char close, int count, int[] out) {
        if (i >= s.length() || s.charAt(i) != open) return -1;
        i++;
        for (int k = 0; k < count; k++) {
            boolean minus = i < s.length() && s.charAt(i) == '-';
            if (minus) i++;
            int from = i;
            long v = 0;
            while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9' && i - from < 9) v = v * 10 + (s.charAt(i++) - '0');
            if (i == from || i >= s.length() || s.charAt(i) != (k == count - 1 ? close : ',')) return -1;
            out[k] = (int) (minus ? -v : v);
            i++;
        }
        return i;
    }

    /** NetEase yrc: "[lineMs,durMs](wordMs,durMs,0)beau(wordMs,durMs,0)tiful (…)…" with JSON credit rows between. */
    static List<LyricParser.RawLine> readYrc(String raw) {
        List<LyricParser.RawLine> out = new ArrayList<>();
        int[] n = new int[3];
        for (String row : LyricParser.rows(raw)) {
            int i = 0;
            while (i < row.length() && LyricParser.isSpace(row.charAt(i))) i++;
            i = numbers(row, i, '[', ']', 2, n);
            if (i < 0 || n[0] < 0) continue;
            LyricParser.RawLine r = new LyricParser.RawLine();
            r.start = n[0] / 1000f;
            r.end = n[1] > 0 ? r.start + n[1] / 1000f : -1f;
            List<LyricParser.Frag> frags = new ArrayList<>();
            float start = -1f, end = -1f;
            int from = i;
            for (int p = i; p <= row.length(); p++) {
                int next = p == row.length() ? p : row.charAt(p) == '(' ? numbers(row, p, '(', ')', 3, n) : -1;
                if (next < 0) continue;
                if (p > from) frags.add(new LyricParser.Frag(row.substring(from, p), start, end));
                if (p == row.length()) break;
                start = Math.max(0, n[0]) / 1000f;
                end = start + Math.max(0, n[1]) / 1000f;
                from = next;
                p = next - 1;
            }
            r.text = LyricParser.joinText(frags);
            if (r.text.isEmpty()) continue;
            boolean timed = true;
            for (LyricParser.Frag f : frags) timed &= f.start >= 0f;
            if (timed && !LyricParser.contradicts(frags, r.start)) r.frags = frags;
            out.add(r);
        }
        LyricParser.sortByStart(out);
        return out;
    }

    // ---------------------------------------------------------------- LRCLIB Lyricsfile

    /**
     * lines[] of {text, start_ms, end_ms, words[] of {text, start_ms, end_ms}}. A word's trailing space is
     * part of its text; when a line has words, their text wins over the line's. metadata.offset_ms is
     * left alone: the format's own spec says its meaning is not settled.
     */
    static List<LyricParser.RawLine> readLyricsfile(Object doc) {
        List<LyricParser.RawLine> out = new ArrayList<>();
        for (Object line : Json.list(doc, "lines")) {
            double start = Json.num(line, "start_ms", -1);
            if (start < 0 || start > LyricParser.MAX_TIME * 1000) continue;
            LyricParser.RawLine r = new LyricParser.RawLine();
            r.start = (float) (start / 1000);
            double end = Json.num(line, "end_ms", -1);
            r.end = end > start ? (float) (end / 1000) : -1f;
            r.text = LyricParser.tidy(Json.str(line, "text"));
            List<LyricParser.Frag> frags = new ArrayList<>();
            for (Object word : Json.list(line, "words")) {
                double ws = Json.num(word, "start_ms", -1), we = Json.num(word, "end_ms", -1);
                String text = Json.str(word, "text");
                if (text.isEmpty()) continue;
                if (ws < 0) {                       // one untimed word: the line time is all we can trust
                    frags.clear();
                    break;
                }
                frags.add(new LyricParser.Frag(text, (float) (ws / 1000), we > ws ? (float) (we / 1000) : -1f));
            }
            if (!frags.isEmpty()) {
                String joined = LyricParser.joinText(frags);
                if (joined.indexOf(' ') < 0 && r.text.indexOf(' ') > 0) frags = respace(frags, r.text);
                r.text = LyricParser.joinText(frags);
                if (!LyricParser.contradicts(frags, r.start)) r.frags = frags;
            }
            out.add(r);
        }
        LyricParser.sortByStart(out);
        return out;
    }

    /** Some writers leave out the spaces between words; the line's text still has them. */
    private static List<LyricParser.Frag> respace(List<LyricParser.Frag> frags, String text) {
        List<LyricParser.Frag> out = new ArrayList<>();
        int at = 0;
        for (LyricParser.Frag f : frags) {
            int found = text.indexOf(f.text, at);
            if (found < 0) return frags;
            at = found + f.text.length();
            boolean gap = at < text.length() && text.charAt(at) == ' ';
            out.add(gap ? new LyricParser.Frag(f.text + " ", f.start, f.end) : f);
        }
        return out;
    }

    // ---------------------------------------------------------------- SubRip / WebVTT

    static List<LyricParser.RawLine> readSubRip(String raw) {
        List<LyricParser.RawLine> out = new ArrayList<>();
        LyricParser.RawLine cur = null;
        for (String row : LyricParser.rows(raw)) {
            String t = row.trim();
            int arrow = t.indexOf("-->");
            if (arrow > 0) {
                String to = t.substring(arrow + 3).trim();
                int sp = to.indexOf(' ');            // WebVTT puts cue settings after the time
                float start = TtmlReader.time(t.substring(0, arrow).trim().replace(',', '.'), -1f);
                float end = TtmlReader.time((sp < 0 ? to : to.substring(0, sp)).replace(',', '.'), -1f);
                cur = null;
                if (start < 0f) continue;
                cur = new LyricParser.RawLine();
                cur.start = start;
                cur.end = end > start ? end : -1f;
                out.add(cur);
            } else if (t.isEmpty()) cur = null;
            else if (cur != null) cur.text = LyricParser.tidy(cur.text + " " + t.replaceAll("<[^>]{0,40}>|\\{\\\\[^}]{0,40}\\}", ""));
        }
        LyricParser.sortByStart(out);
        return out;
    }

    // ---------------------------------------------------------------- rows that are not lyrics

    static boolean isCredit(String text) {
        return CREDIT.matcher(text).matches();
    }

    /** Take out credit rows. Returns how many sung rows are left, or -1 when the text says "instrumental". */
    private static int dropCredits(List<LyricParser.RawLine> rows) {
        int sung = 0;
        boolean instrumental = false;
        for (int i = rows.size() - 1; i >= 0; i--) {
            String t = rows.get(i).text;
            if (t.isEmpty()) continue;
            if (isCredit(t)) rows.remove(i);
            else if (t.contains("\u7eaf\u97f3\u4e50") || t.contains("\u7d14\u97f3\u6a02")) {      // "pure music, please enjoy"
                instrumental = true;
                rows.remove(i);
            } else sung++;
        }
        return sung == 0 && instrumental ? -1 : sung;
    }

    /** Several lines on one timestamp are plain lyrics in LRC clothing. */
    private static boolean allAtOnce(List<LyricParser.RawLine> rows) {
        int sung = 0;
        float first = Float.MAX_VALUE, last = 0f;
        for (LyricParser.RawLine r : rows) if (!r.text.isEmpty()) {
            sung++;
            first = Math.min(first, r.start);
            last = Math.max(last, r.start);
        }
        return sung >= 4 && last - first < 1f;
    }

    private static String textOf(List<LyricParser.RawLine> rows) {
        StringBuilder sb = new StringBuilder();
        for (LyricParser.RawLine r : rows) sb.append(r.text).append('\n');
        return sb.toString();
    }

    // ---------------------------------------------------------------- writing word-level LRC

    /**
     * Word-level LRC that reads back to the same words, syllables and times. Syllables follow each other
     * without a space, a tag after a word gives its end when there is a rest before the next one, and a
     * second row with the same time holds the romanisation.
     */
    static String toLrc(List<LyricParser.RawLine> rows) {
        StringBuilder sb = new StringBuilder();
        for (LyricParser.RawLine r : rows) {
            stamp(sb, r.start, '[', ']');
            if (r.duet) sb.append("v2:");
            if (r.frags != null) writeFrags(sb, r.frags);
            else {
                sb.append(r.text);
                if (r.end > r.start && !r.text.isEmpty()) stamp(sb, r.end, '<', '>');
            }
            sb.append('\n');
            if (r.sub != null) {
                stamp(sb, r.start, '[', ']');
                sb.append(r.sub).append('\n');
            }
            if (r.trans != null) {
                stamp(sb, r.start, '[', ']');
                sb.append(TRANS_TAG).append(r.trans).append('\n');
            }
        }
        return sb.toString();
    }

    private static void writeFrags(StringBuilder sb, List<LyricParser.Frag> frags) {
        float open = -1f;                       // end of the fragment before, still to be written
        for (LyricParser.Frag f : frags) {
            if (f.start < 0f) {
                sb.append(f.text);
                continue;
            }
            if (open >= 0f && f.start - open > 0.004f) stamp(sb, open, '<', '>');
            stamp(sb, f.start, '<', '>');
            sb.append(f.text);
            open = f.end;
        }
        if (open >= 0f) stamp(sb, open, '<', '>');
    }

    private static void stamp(StringBuilder sb, float sec, char open, char close) {
        long ms = Math.round(sec * 1000.0);
        long m = ms / 60000, s = ms / 1000 % 60, f = ms % 1000;
        sb.append(open).append(m < 10 ? "0" : "").append(m).append(s < 10 ? ":0" : ":").append(s)
                .append(f < 10 ? ".00" : f < 100 ? ".0" : ".").append(f).append(close);
    }

    /** Marks a translation row inside the text the app passes around; it is never shown. */
    static final String TRANS_TAG = "\u2063";

    /** Attach translation rows to the lines they translate, by time, like {@link #attachSub}. */
    static void attachTrans(List<LyricParser.RawLine> rows, String transLrc) {
        List<LyricParser.RawLine> trans = LyricParser.parseLrc(transLrc);
        int k = 0;
        for (LyricParser.RawLine r : rows) {
            if (r.text.isEmpty()) continue;
            while (k < trans.size() && trans.get(k).start < r.start - 0.35f) k++;
            if (k < trans.size() && Math.abs(trans.get(k).start - r.start) <= 0.35f && !trans.get(k).text.isEmpty()
                    && !trans.get(k).text.equalsIgnoreCase(r.text)
                    && (r.sub == null || !trans.get(k).text.equalsIgnoreCase(r.sub))) r.trans = trans.get(k).text;
        }
    }

    /** Attach rows of a romanised LRC to the lines they belong to, by time. */
    static void attachSub(List<LyricParser.RawLine> rows, String subLrc) {
        List<LyricParser.RawLine> subs = LyricParser.parseLrc(subLrc);
        int k = 0;
        for (LyricParser.RawLine r : rows) {
            if (r.text.isEmpty()) continue;
            while (k < subs.size() && subs.get(k).start < r.start - 0.35f) k++;
            if (k < subs.size() && Math.abs(subs.get(k).start - r.start) <= 0.35f && !subs.get(k).text.isEmpty()
                    && !subs.get(k).text.equalsIgnoreCase(r.text)) r.sub = subs.get(k).text;
        }
    }

    // ---------------------------------------------------------------- bytes to text

    /** Decode a lyric file: UTF-8, UTF-16 with or without a byte order mark, else the Windows Latin page. */
    public static String decode(byte[] b) {
        if (b == null || b.length == 0) return "";
        int b0 = b[0] & 255, b1 = b.length > 1 ? b[1] & 255 : 0;
        if (b0 == 0xFF && b1 == 0xFE) return new String(b, 2, b.length - 2, Charset.forName("UTF-16LE"));
        if (b0 == 0xFE && b1 == 0xFF) return new String(b, 2, b.length - 2, Charset.forName("UTF-16BE"));
        // without a mark: the brackets and digits of any lyric file leave every other byte zero
        int even = 0, odd = 0, n = Math.min(b.length, 400) & ~1;
        for (int i = 0; i < n; i += 2) {
            if (b[i] == 0) even++;
            if (b[i + 1] == 0) odd++;
        }
        if (n >= 8 && odd > n / 6 && even < odd / 4) return new String(b, Charset.forName("UTF-16LE"));
        if (n >= 8 && even > n / 6 && odd < even / 4) return new String(b, Charset.forName("UTF-16BE"));
        String s = new String(b, Charset.forName("UTF-8"));
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') s = s.substring(1);
        return s.indexOf('\uFFFD') < 0 ? s : new String(b, Charset.forName("windows-1252"));
    }
}
