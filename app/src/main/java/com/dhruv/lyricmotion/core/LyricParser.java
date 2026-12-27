package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LRC parsing and timing, ported from LyricalStudio's parser (MIT) and since extended.
 * Reads plain LRC, word-level LRC and its common dialects, joins timed fragments into words, and
 * estimates word times for lines whose source has none. Other formats live in {@link LyricFormats}
 * and {@link TtmlReader}; they all end in {@link #buildLines}.
 */
public final class LyricParser {
    private LyricParser() {
    }

    /** A piece of text the source timed: a word, a syllable, or the white space between two of them. */
    static final class Frag {
        /** exactly as in the source: white space at either end is what separates words */
        final String text;
        /** seconds; negative when the source gives none */
        final float start, end;

        Frag(String text, float start, float end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }
    }

    /** One line as the source wrote it, before word times are worked out. */
    public static final class RawLine {
        public float start;
        /** when the singing stops, or -1 when the source does not say */
        public float end = -1f;
        public String text = "";
        /** romanisation or translation that shares the line's time */
        public String sub;
        /** translation row that shares the line's time, marked with LyricFormats.TRANS_TAG */
        public String trans;
        public boolean duet, backing;
        /** timed fragments of the lead and of a backing voice inside the line; null when only the line is timed */
        List<Frag> frags, backingFrags;

        RawLine copy() {
            RawLine c = new RawLine();
            c.start = start;
            c.end = end;
            c.text = text;
            c.sub = sub;
            c.trans = trans;
            c.duet = duet;
            c.backing = backing;
            c.frags = frags;
            c.backingFrags = backingFrags;
            return c;
        }
    }

    private static final Pattern OFFSET_TAG = Pattern.compile("^\\s*\\[offset:\\s*([+\\-\u2212]?)\\s*(\\d{1,9})\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECTION_LABEL = Pattern.compile("^\\[[^\\]]*]$|^(?:verse|chorus|pre-chorus|bridge|intro|outro|hook|refrain)(?: \\d+)?:$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TINY = Pattern.compile("^(a|an|the|to|of|in|on|at|by|for|and|or|but|so|is|am|are|be|i|i'm|me|my|we|it|oh|ooh|ah|yeah)$");

    /** An offset beyond this is a typing mistake, not a correction. */
    private static final float MAX_OFFSET = 60f;
    /** Longer than any song; a tag past it is not a time. */
    static final float MAX_TIME = 24f * 3600f;
    /** A line with more words than this is a paragraph: it is shown in several parts. */
    private static final int LONG_LINE = 24, LONG_LINE_PART = 12;

    private static final float[] SEC_PER_WEIGHT = {0.32f, 0.16f, 0.2f, 0.3f, 0.3f}; // en, ja, ko, hi, other

    private static float secPerWeight(String lang) {
        if ("en".equals(lang)) return SEC_PER_WEIGHT[0];
        if ("ja".equals(lang)) return SEC_PER_WEIGHT[1];
        if ("ko".equals(lang)) return SEC_PER_WEIGHT[2];
        if ("hi".equals(lang)) return SEC_PER_WEIGHT[3];
        return SEC_PER_WEIGHT[4];
    }

    // ---------------------------------------------------------------- time tags

    /** The last tag {@link #readTag} accepted. */
    private static final class Tag {
        float sec;
        int next;                 // index after the closing bracket
        int first, third;         // the numbers of a three-part tag without a fraction, else third = -1
    }

    /**
     * Read "mm:ss", "mm:ss.xxx", "mm:ss,xxx", "mm:ss:xx" or "hh:mm:ss.xxx" between the bracket at i and
     * its partner. Hand-written because the regex version backtracks badly on hostile files.
     */
    private static boolean readTag(String s, int i, boolean hours, Tag out) {
        char close = s.charAt(i) == '<' ? '>' : ']';
        int n = s.length(), p = i + 1, parts = 0, digits = 0;
        long v0 = 0, v1 = 0, v2 = 0;
        long cur = 0;
        int lastDigits = 0;
        while (p < n) {
            char c = s.charAt(p);
            if (c >= '0' && c <= '9') {
                if (++digits > 6) return false;
                cur = cur * 10 + (c - '0');
                p++;
                continue;
            }
            if (digits == 0) return false;
            if (parts == 0) v0 = cur;
            else if (parts == 1) v1 = cur;
            else v2 = cur;
            parts++;
            lastDigits = digits;
            cur = 0;
            digits = 0;
            if (c != ':' || parts == 3) break;
            p++;
        }
        if (parts < 2 || p >= n) return false;
        float frac = 0f;
        boolean hasFrac = false;
        if (s.charAt(p) == '.' || s.charAt(p) == ',') {
            hasFrac = true;
            p++;
            float unit = 0.1f;
            while (p < n && s.charAt(p) >= '0' && s.charAt(p) <= '9') {
                frac += (s.charAt(p) - '0') * unit;
                unit *= 0.1f;
                p++;
            }
        }
        if (p >= n || s.charAt(p) != close) return false;
        out.first = (int) v0;
        out.third = parts == 3 && !hasFrac ? (int) v2 : -1;
        double sec;
        if (parts == 2) sec = v0 * 60.0 + v1 + frac;
        else if (hasFrac || hours) sec = v0 * 3600.0 + v1 * 60.0 + v2 + frac;
        else sec = v0 * 60.0 + v1 + v2 / Math.pow(10, lastDigits);
        if (sec > MAX_TIME) return false;
        out.sec = (float) sec;
        out.next = p + 1;
        return true;
    }

    /**
     * "[00:12:50]" is 12.50 s in old LRC files and 12 min 50 s in files that write hours. Only the
     * whole file can tell: with hours the first number stays 0 and the last never reaches 60.
     */
    private static boolean writesHours(String[] rows) {
        Tag tag = new Tag();
        int seen = 0;
        for (String row : rows) {
            for (int i = 0; i < row.length(); i++) {
                char c = row.charAt(i);
                if ((c != '[' && c != '<') || !readTag(row, i, false, tag)) continue;
                i = tag.next - 1;
                if (tag.third < 0) continue;
                if (tag.first > 0 || tag.third >= 60) return false;
                seen++;
            }
        }
        return seen >= 4;
    }

    /** Seconds to take off every time: a positive [offset:] makes the lyrics appear sooner. */
    private static float offsetOf(String[] rows) {
        for (String row : rows) {
            Matcher m = OFFSET_TAG.matcher(row);
            if (!m.find()) continue;
            float sec = Integer.parseInt(m.group(2)) / 1000f;
            if (sec > MAX_OFFSET) return 0f;
            return m.group(1).isEmpty() || "+".equals(m.group(1)) ? sec : -sec;
        }
        return 0f;
    }

    // ---------------------------------------------------------------- LRC

    static String[] rows(String raw) {
        String s = !raw.isEmpty() && raw.charAt(0) == '\uFEFF' ? raw.substring(1) : raw;
        return s.split("\\r\\n|\\n|\\r");
    }

    private static int skipSpace(String s, int i) {
        while (i < s.length() && isSpace(s.charAt(i))) i++;
        return i;
    }

    static boolean isSpace(char c) {
        return Character.isWhitespace(c) || c == '\u00A0' || c == '\u200B' || c == '\uFEFF';
    }

    static String tidy(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        boolean gap = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isSpace(c)) gap = true;
            else {
                if (gap && sb.length() > 0) sb.append(' ');
                gap = false;
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Parse LRC into timed lines, sorted by time. Understands several leading tags on one line (the line
     * repeats), word tags written {@code <mm:ss.xx>} or {@code [mm:ss.xx]} inside the text, a closing tag
     * after the last word, "v1:" / "v2:" singer prefixes and "[bg: ...]" backing rows.
     */
    public static List<RawLine> parseLrc(String raw) {
        List<RawLine> out = new ArrayList<>();
        if (raw == null) return out;
        String[] rows = rows(raw);
        boolean hours = writesHours(rows);
        float offset = offsetOf(rows);
        Tag tag = new Tag();
        List<Float> starts = new ArrayList<>();
        int rowFirst = 0;          // the line a "[bg: ...]" row belongs to: the first of the row above it
        for (String row : rows) {
            int i = skipSpace(row, 0);
            if (row.regionMatches(true, i, "[bg:", 0, 4)) {
                int close = row.lastIndexOf(']');
                String body = row.substring(i + 4, close > i + 4 ? close : row.length());
                if (rowFirst < out.size()) addBacking(out.get(rowFirst), body, hours, offset);
                continue;
            }
            starts.clear();
            while (i < row.length() && row.charAt(i) == '[' && readTag(row, i, hours, tag)) {
                starts.add(tag.sec);
                i = skipSpace(row, tag.next);
            }
            if (starts.isEmpty()) continue;
            boolean second = false;
            if (i + 2 < row.length() && row.charAt(i) == 'v' && row.charAt(i + 2) == ':'
                    && (row.charAt(i + 1) == '1' || row.charAt(i + 1) == '2')) {
                second = row.charAt(i + 1) == '2';
                i += 3;
            }
            String body = row.substring(i);
            float base = starts.get(0);
            List<Frag> frags = fragments(body, base, hours);
            if (starts.size() > 1 && frags.size() > 1) base = nearest(starts, frags.get(0).start);
            float end = -1f;
            String text = body;
            if (!frags.isEmpty()) {
                text = joinText(frags);
                Frag only = onlySung(frags);
                if (only != null) end = only.end;
                if (only != null || contradicts(frags, base)) frags = null;
            } else frags = null;
            rowFirst = out.size();
            for (float s : starts) {
                float shift = s - base - offset;
                RawLine r = new RawLine();
                r.start = Math.max(0f, s - offset);
                r.end = end < 0f ? -1f : Math.max(r.start, end + shift);
                r.text = tidy(text);
                r.duet = second;
                r.frags = shifted(frags, shift);
                out.add(r);
            }
        }
        sortByStart(out);
        return out;
    }

    private static void addBacking(RawLine line, String body, boolean hours, float offset) {
        List<Frag> f = fragments(body, line.start + offset, hours);
        if (!f.isEmpty() && line.frags != null) line.backingFrags = shifted(f, -offset);
        line.text = tidy(line.text + " " + (f.isEmpty() ? body : joinText(f)));
    }

    static void sortByStart(List<RawLine> lines) {
        Collections.sort(lines, new Comparator<RawLine>() {
            @Override
            public int compare(RawLine a, RawLine b) {
                return Float.compare(a.start, b.start);
            }
        });
    }

    /** The body cut at its word tags; empty when it has none. Text before the first tag starts with the line. */
    private static List<Frag> fragments(String body, float lineStart, boolean hours) {
        List<Frag> out = new ArrayList<>();
        Tag tag = new Tag();
        int from = 0;
        float start = lineStart;
        boolean tagged = false;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if ((c != '<' && c != '[') || !readTag(body, i, hours, tag)) continue;
            if (i > from) out.add(new Frag(body.substring(from, i), start, tag.sec));
            tagged = true;
            start = tag.sec;
            from = tag.next;
            i = tag.next - 1;
        }
        if (!tagged) return new ArrayList<>();
        if (from < body.length()) out.add(new Frag(body.substring(from), start, -1f));
        while (!out.isEmpty() && tidy(out.get(0).text).isEmpty()) out.remove(0);
        return out;
    }

    /** The one sung fragment of a line that is tagged only at its ends, else null. */
    private static Frag onlySung(List<Frag> frags) {
        Frag only = null;
        for (Frag f : frags) {
            if (tidy(f.text).isEmpty()) continue;
            if (only != null) return null;
            only = f;
        }
        return only;
    }

    /** Word times that do not belong to their own line are worse than an estimate. */
    static boolean contradicts(List<Frag> frags, float lineStart) {
        float first = Float.MAX_VALUE;
        for (Frag f : frags) if (f.start >= 0f && !tidy(f.text).isEmpty()) first = Math.min(first, f.start);
        return first < lineStart - 2f || first > lineStart + 20f;
    }

    private static float nearest(List<Float> times, float t) {
        float best = times.get(0);
        for (float x : times) if (Math.abs(x - t) < Math.abs(best - t)) best = x;
        return best;
    }

    private static List<Frag> shifted(List<Frag> frags, float by) {
        if (frags == null) return null;
        List<Frag> out = new ArrayList<>(frags.size());
        for (Frag f : frags) {
            out.add(new Frag(f.text, f.start < 0f ? -1f : Math.max(0f, f.start + by), f.end < 0f ? -1f : Math.max(0f, f.end + by)));
        }
        return out;
    }

    static String joinText(List<Frag> frags) {
        StringBuilder sb = new StringBuilder();
        for (Frag f : frags) sb.append(f.text);
        return tidy(sb.toString());
    }

    // ---------------------------------------------------------------- fragments -> words

    /** A word being put together from fragments. */
    private static final class Draft {
        final StringBuilder text = new StringBuilder();
        final List<String> syl = new ArrayList<>();
        final List<Float> sylStart = new ArrayList<>();
        float end;

        void add(String piece, float start, float pieceEnd) {
            text.append(piece);
            syl.add(piece);
            sylStart.add(start);
            end = pieceEnd;
        }

        LyricWord word() {
            float[] st = new float[sylStart.size()];
            for (int i = 0; i < st.length; i++) st[i] = sylStart.get(i);
            return new LyricWord(text.toString(), st[0], end, syl.toArray(new String[0]), st);
        }
    }

    /**
     * Words from timed fragments. A fragment continues the word before it unless the source has white
     * space between them; in scripts written without spaces, fragments gather into short phrases like
     * the ones {@link #tokenize} makes. A word whose end the source does not give has end -1.
     */
    static LyricWord[] joinFragments(List<Frag> frags) {
        List<LyricWord> out = new ArrayList<>();
        Draft cur = null;
        boolean gap = true;
        float clock = 0f;
        for (Frag f : frags) {
            String t = f.text;
            String bare = tidy(t);
            if (bare.isEmpty()) {
                gap |= !t.isEmpty();
                continue;
            }
            float start = Math.max(clock, f.start);
            float end = f.end < 0f ? -1f : Math.max(f.end, start + 0.03f);
            String[] pieces = bare.split(" ");
            gap |= isSpace(t.charAt(0));
            float total = 0f;
            String lang = detectLang(bare);
            for (String p : pieces) total += weight(p, lang);
            float at = start;
            for (int i = 0; i < pieces.length; i++) {
                boolean last = i == pieces.length - 1;
                // several words under one tag share its time by how long they take to sing
                float span = end < 0f ? 0.25f * pieces.length : end - start;
                float pieceEnd = last ? end : at + span * weight(pieces[i], lang) / total;
                if (cur != null && (gap || i > 0 || !continuesWord(cur.text, pieces[i]))) {
                    out.add(cur.word());
                    cur = null;
                }
                if (cur == null) cur = new Draft();
                cur.add(pieces[i], at, pieceEnd);
                gap = false;
                clock = at;
                if (!last) at = pieceEnd;
            }
            gap = isSpace(t.charAt(t.length() - 1));
        }
        if (cur != null) out.add(cur.word());
        return out.toArray(new LyricWord[0]);
    }

    private static boolean continuesWord(CharSequence word, String piece) {
        char a = word.charAt(word.length() - 1), b = piece.charAt(0);
        if (!unspaced(a) && !unspaced(b)) return true;
        if (opensQuote(b)) return false;
        if (opensQuote(a) || !hasLetter(piece)) return true;
        if (!isHanOrKana(a) && !isHanOrKana(b)) return false;      // Thai, Lao, Khmer, Burmese: one fragment, one word
        if (unspaced(a) && !unspaced(b)) return false;             // a Latin word after Japanese stands alone
        return word.length() + piece.length() <= 7 && (word.length() < 2 || isKana(piece));
    }

    private static boolean opensQuote(char c) {
        int type = Character.getType(c);
        return type == Character.START_PUNCTUATION || type == Character.INITIAL_QUOTE_PUNCTUATION;
    }

    private static boolean hasLetter(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) return true;
        return false;
    }

    private static boolean isHanOrKana(char c) {
        return (c >= 0x3040 && c <= 0x30FF) || (c >= 0x3400 && c <= 0x9FFF) || (c >= 0xF900 && c <= 0xFAFF);
    }

    /** Scripts that put no space between words. */
    private static boolean unspaced(char c) {
        return isHanOrKana(c) || (c >= 0x0E00 && c <= 0x0EFF) || (c >= 0x1000 && c <= 0x109F) || (c >= 0x1780 && c <= 0x17FF)
                || (c >= 0x3000 && c <= 0x303F) || (c >= 0xFF00 && c <= 0xFF0F);
    }

    // ---------------------------------------------------------------- language

    public static String detectLang(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x3040 && c <= 0x30FF) return "ja";
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) return "ja";
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x0900 && c <= 0x097F) return "hi";
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0xAC00 && c <= 0xD7AF) return "ko";
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return "en";
        }
        return "other";
    }

    private static boolean isKana(String s) {
        if (s.isEmpty() || s.length() > 2) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x3040 || c > 0x30FF) return false;
        }
        return true;
    }

    private static boolean isPunctOrSpace(char c) {
        return Character.isWhitespace(c) || Character.getType(c) == Character.OTHER_PUNCTUATION
                || Character.getType(c) == Character.START_PUNCTUATION || Character.getType(c) == Character.END_PUNCTUATION
                || Character.getType(c) == Character.MATH_SYMBOL || Character.getType(c) == Character.OTHER_SYMBOL;
    }

    private static boolean hasKanaOrHan(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x3040 && c <= 0x30FF) || (c >= 0x4E00 && c <= 0x9FFF)) return true;
        }
        return false;
    }

    /** Split Japanese into short phrase chunks (kana particles stay with the word before them). */
    private static String[] splitJapanese(String text) {
        List<String> chunks = new ArrayList<>();
        for (String part : text.split("\\s+")) {
            if (part.isEmpty()) continue;
            if (!hasKanaOrHan(part)) {
                chunks.add(part);
                continue;
            }
            String current = "";
            for (int i = 0; i < part.length(); i++) {
                String seg = String.valueOf(part.charAt(i));
                boolean attach = !current.isEmpty() && (isPunctOrSpace(part.charAt(i)) || isKana(seg) || current.length() < 2);
                if (attach && current.length() + seg.length() <= 7) current += seg;
                else {
                    if (!current.isEmpty()) chunks.add(current);
                    current = seg;
                }
            }
            if (!current.isEmpty()) chunks.add(current);
        }
        return chunks.toArray(new String[0]);
    }

    /** Split a line into animation tokens. */
    public static String[] tokenize(String text, String lang) {
        if ("ja".equals(lang)) return splitJapanese(text);
        List<String> out = new ArrayList<>();
        for (String s : text.split("\\s+")) if (!s.isEmpty()) out.add(s);
        return out.toArray(new String[0]);
    }

    /** Rough "how long does this take to sing" weight per token. */
    public static float weight(String token, String lang) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < token.length(); i++) if (!isPunctOrSpace(token.charAt(i))) letters.append(token.charAt(i));
        if (letters.length() == 0) return 0.3f;
        if ("ja".equals(lang) || "ko".equals(lang)) return letters.length();
        if ("hi".equals(lang)) return Math.max(1f, letters.length() * 0.6f);
        // english: vowel groups ~ syllables
        int groups = 0;
        boolean inVowel = false;
        String lower = letters.toString().toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            boolean vowel = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'y';
            if (vowel && !inVowel) groups++;
            inVowel = vowel;
        }
        return Math.max(1f, groups);
    }

    // ---------------------------------------------------------------- build lines

    private static String norm(String t) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /**
     * Rows that share a timestamp. In LRC the second one is a translation or romanisation of the first
     * (kept as {@link RawLine#sub}, never sung) unless it is a "(backing)" row; in TTML it is another
     * voice singing at the same moment, so its words join the line as backing.
     */
    private static List<RawLine> mergeSameTime(List<RawLine> raw, boolean voices) {
        List<RawLine> out = new ArrayList<>();
        for (RawLine r : raw) {
            RawLine prev = out.isEmpty() ? null : out.get(out.size() - 1);
            if (prev == null || r.text.isEmpty() || prev.text.isEmpty() || Math.abs(prev.start - r.start) >= 0.05f) {
                out.add(r.copy());
                continue;
            }
            if (r.text.startsWith(LyricFormats.TRANS_TAG)) {
                String tr = r.text.substring(LyricFormats.TRANS_TAG.length()).trim();
                if (!tr.isEmpty() && prev.trans == null && !norm(prev.text).equals(norm(tr))) prev.trans = tr;
                continue;
            }
            if (norm(prev.text).equals(norm(r.text))) continue;
            boolean second = voices || isBackingText(r.text);
            if (second && prev.frags != null && r.frags != null && prev.backingFrags == null) {
                prev.backingFrags = r.frags;
                prev.text = prev.text + " " + r.text;
            } else if (second && prev.frags == null && r.frags == null) {
                prev.text = prev.text + " " + r.text;
            } else if (prev.sub == null) {
                prev.sub = r.text;
            }
        }
        return out;
    }

    /** Turn parsed raw lines into timed lyric lines with word timings. */
    public static LyricLine[] buildLines(List<RawLine> input, float songDuration) {
        return buildLines(input, songDuration, false);
    }

    /** @param voices rows at the same time are two singers, not a translation (see {@link #mergeSameTime}) */
    static LyricLine[] buildLines(List<RawLine> input, float songDuration, boolean voices) {
        List<RawLine> raw = mergeSameTime(input, voices);
        Map<String, Integer> counts = new HashMap<>();
        for (RawLine r : raw) if (!r.text.isEmpty()) {
            String k = norm(r.text);
            Integer c = counts.get(k);
            counts.put(k, c == null ? 1 : c + 1);
        }
        float paceFactor = pace(raw);

        List<LyricLine> lines = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            RawLine r = raw.get(i);
            if (r.text.isEmpty()) continue; // empty timestamp = instrumental break marker
            RawLine nextRaw = i + 1 < raw.size() ? raw.get(i + 1) : null;
            boolean explicitBreak = nextRaw != null && nextRaw.text.isEmpty();
            float next = nextRaw != null ? nextRaw.start : Math.max(r.start + 4f, songDuration > 0 ? songDuration : r.start + 8f);
            String lang = detectLang(r.text);

            LyricWord[] words = r.frags != null ? timedWords(r, next) : estimateWords(r, next, lang, paceFactor);
            if (words.length == 0) continue;      // nothing to show for this line
            markVoices(words, r.backing);

            float lastWordEnd = r.start;
            for (LyricWord w : words) lastWordEnd = Math.max(lastWordEnd, w.end);
            float nextSung = next;
            for (int k = i + 1; k < raw.size(); k++) {
                if (!raw.get(k).text.isEmpty()) {
                    nextSung = raw.get(k).start;
                    break;
                }
            }
            float end = nextSung;
            if (nextRaw == null || nextSung - lastWordEnd > 14f) {
                end = Math.min(nextSung, Math.max(lastWordEnd + 5f, r.start + 9f));
            } else if (explicitBreak && nextSung - next >= 10f) {
                end = next;
            }
            Integer rep = counts.get(norm(r.text));
            boolean backing = r.backing || isBackingText(r.text);
            for (int from = 0; from < words.length; ) {
                int left = words.length - from;
                int to = words.length > LONG_LINE && left > LONG_LINE_PART + 3 ? from + LONG_LINE_PART : words.length;
                boolean whole = from == 0 && to == words.length;
                LyricWord[] part = whole ? words : java.util.Arrays.copyOfRange(words, from, to);
                float start = whole ? Math.min(r.start, words[0].start) : part[0].start;
                LyricLine ll = new LyricLine(whole ? r.text : joinWords(part, lang), start,
                        to == words.length ? Math.max(end, start + 0.1f) : words[to].start, part, lang, rep == null ? 1 : rep, from == 0 ? r.sub : null);
                ll.backing = backing;
                ll.duet = r.duet;
                ll.wordTimed = r.frags != null;
                ll.trans = from == 0 ? r.trans : null;
                lines.add(ll);
                from = to;
            }
        }
        // a first word sung just ahead of its line may have moved a start back; lineAt() needs them in order
        Collections.sort(lines, new Comparator<LyricLine>() {
            @Override
            public int compare(LyricLine a, LyricLine b) {
                return Float.compare(a.start, b.start);
            }
        });
        return lines.toArray(new LyricLine[0]);
    }

    /** Learn this song's singing pace (slow ballads stretch each syllable far longer than rap). */
    private static float pace(List<RawLine> raw) {
        List<Float> paces = new ArrayList<>();
        for (int i = 0; i < raw.size() - 1; i++) {
            RawLine r = raw.get(i);
            RawLine n = raw.get(i + 1);
            if (r.text.isEmpty() || n.text.isEmpty()) continue;
            String lang = detectLang(r.text);
            float total = 0f;
            for (String tok : tokenize(r.text, lang)) total += weight(tok, lang);
            float gap = n.start - r.start;
            if (total > 0 && gap > 0.5f && gap < 12f) paces.add(gap / total / secPerWeight(lang));
        }
        if (paces.size() < 4) return 1f;
        Collections.sort(paces);
        float median = paces.get(paces.size() >> 1);
        return Math.max(0.6f, Math.min(3f, median * 0.85f));
    }

    /** The line's own word times, lead first and any overlapping backing words after it. */
    private static LyricWord[] timedWords(RawLine r, float next) {
        LyricWord[] lead = closeEnds(joinFragments(r.frags), r.end, next);
        if (r.backingFrags == null) return lead;
        LyricWord[] back = closeEnds(joinFragments(r.backingFrags), -1f, next);
        for (LyricWord w : back) w.backing = true;
        if (back.length == 0) return lead;
        if (lead.length == 0) return back;
        // an answer sung wholly before the lead comes first, everything else after it
        boolean before = back[back.length - 1].end <= lead[0].start + 0.05f;
        LyricWord[] out = new LyricWord[lead.length + back.length];
        System.arraycopy(before ? back : lead, 0, out, 0, before ? back.length : lead.length);
        System.arraycopy(before ? lead : back, 0, out, before ? back.length : lead.length, before ? lead.length : back.length);
        return out;
    }

    /** Give words without an end one: the next word's start, or a held last syllable. */
    private static LyricWord[] closeEnds(LyricWord[] words, float lineEnd, float next) {
        for (int k = 0; k < words.length; k++) {
            LyricWord w = words[k];
            if (w.end > w.start) continue;
            float held = Math.max(lastStart(w) + 0.15f, Math.min(lineEnd > w.start ? lineEnd : next, lastStart(w) + 1.2f));
            float end = k + 1 < words.length ? Math.max(lastStart(w) + 0.03f, words[k + 1].start) : held;
            words[k] = new LyricWord(w.text, w.start, end, w.sylText, w.sylStart);
        }
        return words;
    }

    private static float lastStart(LyricWord w) {
        return w.sylStart == null ? w.start : w.sylStart[w.sylStart.length - 1];
    }

    /** Word times for a line whose source times only the line. */
    private static LyricWord[] estimateWords(RawLine r, float next, String lang, float paceFactor) {
        String[] tokens = tokenize(r.text, lang);
        float gap = Math.max(0.3f, next - r.start);
        float[] weights = new float[tokens.length];
        float total = 0f;
        for (int k = 0; k < tokens.length; k++) {
            weights[k] = weight(tokens[k], lang);
            total += weights[k];
        }
        if (total <= 0f) total = 1f;
        float estimated = total * secPerWeight(lang) * paceFactor;
        float span = Math.min(gap * 0.95f, Math.max(0.6f, estimated * 1.1f));
        if (r.end > r.start + 0.2f) span = r.end - r.start;
        LyricWord[] words = new LyricWord[tokens.length];
        float t = r.start;
        for (int k = 0; k < tokens.length; k++) {
            float d = (weights[k] / total) * span;
            words[k] = new LyricWord(tokens[k], t, t + d);
            t += d;
        }
        return words;
    }

    /** Flag words in parentheses as backing, and words held longer than usual as emphasis. */
    private static void markVoices(LyricWord[] words, boolean allBacking) {
        int depth = 0;
        float sum = 0f;
        for (LyricWord w : words) sum += (w.end - w.start);
        float mean = sum / Math.max(1, words.length);
        for (LyricWord w : words) {
            if (w.text.indexOf('(') >= 0 || w.text.indexOf('\uFF08') >= 0) depth++;
            w.backing |= allBacking || depth > 0;
            if (w.text.indexOf(')') >= 0 || w.text.indexOf('\uFF09') >= 0) depth = Math.max(0, depth - 1);
            w.emphasis = words.length >= 3 && (w.end - w.start) > mean * 1.7f;
        }
    }

    private static String joinWords(LyricWord[] words, String lang) {
        StringBuilder sb = new StringBuilder();
        for (LyricWord w : words) {
            if (sb.length() > 0 && !"ja".equals(lang)) sb.append(' ');
            sb.append(w.text);
        }
        return sb.toString();
    }

    /**
     * Plain (unsynced) lyrics: estimate timing. Each line gets time in proportion to how long
     * it takes to sing; stanza breaks become short pauses.
     */
    public static LyricLine[] buildUnsyncedLines(String plain, float songDuration) {
        if (plain == null) return new LyricLine[0];
        List<String> items = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        for (String row : rows(plain)) {
            String text = tidy(withoutTags(row));
            if (text.isEmpty()) {
                if (!items.isEmpty() && !items.get(items.size() - 1).isEmpty()) {
                    items.add("");
                    weights.add(4f);
                }
                continue;
            }
            if (SECTION_LABEL.matcher(text).matches() || LyricFormats.isCredit(text)) continue;
            String lang = detectLang(text);
            float w = 1.5f;
            for (String tok : tokenize(text, lang)) w += weight(tok, lang);
            items.add(text);
            weights.add(w);
        }
        while (!items.isEmpty() && items.get(items.size() - 1).isEmpty()) {
            items.remove(items.size() - 1);
            weights.remove(weights.size() - 1);
        }
        if (items.isEmpty()) return new LyricLine[0];

        float dur = songDuration > 0 ? songDuration : 180f;
        float intro = Math.min(12f, dur * 0.07f);
        float outro = Math.min(10f, dur * 0.05f);
        float span = Math.max(10f, dur - intro - outro);
        float total = 0f;
        for (float w : weights) total += w;
        float t = intro;
        List<RawLine> raw = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            RawLine r = new RawLine();
            r.start = t;
            r.text = items.get(i);
            raw.add(r);
            t += (weights.get(i) / total) * span;
        }
        return buildLines(raw, dur);
    }

    /** The row without any time tags in it. */
    static String withoutTags(String row) {
        if (row.indexOf('[') < 0 && row.indexOf('<') < 0) return row;
        StringBuilder sb = new StringBuilder(row.length());
        Tag tag = new Tag();
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if ((c == '[' || c == '<') && readTag(row, i, false, tag)) i = tag.next - 1;
            else sb.append(c);
        }
        return sb.toString();
    }

    /** Index of the line active at time t (binary search). -1 before the first line. */
    public static int lineAt(LyricLine[] lines, float t) {
        if (lines == null) return -1;
        int lo = 0, hi = lines.length - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines[mid].start <= t) {
                ans = mid;
                lo = mid + 1;
            } else hi = mid - 1;
        }
        return ans;
    }

    // ---------------------------------------------------------------- text helpers

    /** Approximate rendered width of a string in "em" for black uppercase type. */
    public static float visualLength(String s) {
        String u = s.toUpperCase(java.util.Locale.ROOT);
        float n = 0f;
        for (int i = 0; i < u.length(); i++) {
            char ch = u.charAt(i);
            if ((ch >= 0x3000 && ch <= 0x30FF) || (ch >= 0x4E00 && ch <= 0x9FFF) || (ch >= 0xAC00 && ch <= 0xD7AF) || (ch >= 0xFF00 && ch <= 0xFFEF))
                n += 1f;
            else if (ch >= 0x0900 && ch <= 0x097F) n += 0.62f;
            else if (ch == 'M' || ch == 'W' || ch == '@') n += 0.98f;
            else if ("I.,'!|:;".indexOf(ch) >= 0) n += 0.3f;
            else if (ch == 'J') n += 0.56f;
            else if (ch == ' ') n += 0.26f;
            else if (ch >= '0' && ch <= '9') n += 0.66f;
            else n += 0.72f;
        }
        return Math.max(n, 0.5f);
    }

    /** Group words into at most maxRows rows of similar visual width. */
    public static List<List<LyricWord>> groupRows(LyricWord[] words, int maxRows) {
        List<List<LyricWord>> rows = new ArrayList<>();
        if (words.length <= maxRows) {
            for (LyricWord w : words) {
                List<LyricWord> row = new ArrayList<>();
                row.add(w);
                rows.add(row);
            }
            return rows;
        }
        float total = 0f;
        for (LyricWord w : words) total += visualLength(w.text) + 0.3f;
        float target = total / maxRows;
        List<LyricWord> cur = new ArrayList<>();
        rows.add(cur);
        float width = 0f;
        for (LyricWord w : words) {
            float len = visualLength(w.text) + 0.3f;
            if (width > 0f && width + len / 2f > target && rows.size() < maxRows) {
                cur = new ArrayList<>();
                rows.add(cur);
                width = 0f;
            }
            cur.add(w);
            width += len;
        }
        return rows;
    }

    /**
     * Split a word into the units a reader sees as single letters, so animating them one by
     * one never orphans a vowel sign, accent or virama.
     */
    public static String[] splitLetters(String word) {
        // letters of these scripts join, and run the other way: the word stays in one piece
        if (isRightToLeft(word)) return new String[]{word};
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < word.length()) {
            int cp = word.codePointAt(i);
            String cluster = new String(Character.toChars(cp));
            i += Character.charCount(cp);
            while (i < word.length()) {
                int nx = word.codePointAt(i);
                int type = Character.getType(nx);
                boolean combining = type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK;
                boolean joiner = nx == 0x200C || nx == 0x200D;
                boolean afterVirama = endsWithVirama(cluster);
                if (combining || joiner || afterVirama) {
                    cluster += new String(Character.toChars(nx));
                    i += Character.charCount(nx);
                } else break;
            }
            out.add(cluster);
        }
        return out.toArray(new String[0]);
    }

    /** Arabic, Urdu, Persian, Hebrew...: decided by the first letter that has a direction. */
    public static boolean isRightToLeft(String s) {
        for (int i = 0; s != null && i < s.length(); i += Character.charCount(s.codePointAt(i))) {
            byte d = Character.getDirectionality(s.codePointAt(i));
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
        }
        return false;
    }

    private static boolean endsWithVirama(String s) {
        if (s.isEmpty()) return false;
        char c = s.charAt(s.length() - 1);
        return c == 0x094D || c == 0x09CD || c == 0x0A4D || c == 0x0ACD || c == 0x0B4D || c == 0x0BCD || c == 0x0C4D || c == 0x0CCD || c == 0x0D4D;
    }

    /** Backing vocals in plain LRC are written in parentheses: "(ooh, yeah)". */
    public static boolean isBackingText(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.length() > 2 && ((t.startsWith("(") && t.endsWith(")")) || (t.startsWith("（") && t.endsWith("）")));
    }

    // ------------------------------------------------------------------ TTML (Apple Music style)

    /** Apple-style TTML with word or syllable spans, backing vocals and duets: see {@link TtmlReader}. */
    public static LyricLine[] parseTtml(String xml, float songDuration) {
        if (xml == null) return new LyricLine[0];
        return buildLines(TtmlReader.read(xml), songDuration, true);
    }

    /** TTML time: "00:01:23.450", "01:23.45", "12.5s", "500ms" or "12.5" -> seconds. */
    public static float ttmlTime(String s, float fallback) {
        return TtmlReader.time(s, fallback);
    }

    // ------------------------------------------------------------------ seeds and accents

    /** Stable 32-bit hash of a string (FNV-1a). */
    public static int hash(String s) {
        int h = 0x811C9DC5;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x01000193;
        }
        return h;
    }

    /** Which words of a line get the vivid accent color: 1 to 4 real words, seeded. */
    public static boolean[] highlightSet(LyricLine line, int seed) {
        int n = line.words.length;
        boolean[] out = new boolean[n];
        Rng r = new Rng(seed ^ 0x51ED27);
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            LyricWord w = line.words[i];
            if (w.backing) continue;
            String bare = w.text.replaceAll("[^\\p{L}']", "").toLowerCase(java.util.Locale.ROOT);
            if (!TINY.matcher(bare).matches()) pool.add(i);
        }
        if (pool.isEmpty()) {
            for (int i = 0; i < n; i++) if (!line.words[i].backing) pool.add(i);
        }
        for (int i = pool.size() - 1; i > 0; i--) {
            int j = Math.min(i, (int) (r.next() * (i + 1)));
            int tmp = pool.get(i);
            pool.set(i, pool.get(j));
            pool.set(j, tmp);
        }
        int count = Math.max(1, Math.min(Math.min(4, pool.size()), Math.round(n * (0.18f + r.next() * 0.17f))));
        for (int k = 0; k < count && k < pool.size(); k++) out[pool.get(k)] = true;
        return out;
    }
}
