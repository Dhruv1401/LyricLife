package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LRC parsing and timing, ported from LyricalStudio's parser (MIT).
 * Handles plain LRC, enhanced word-level LRC, and estimates word timing for plain lines.
 */
public final class LyricParser {
    private LyricParser() {
    }

    public static final class RawLine {
        public boolean duet;      // second voice (TTML ttm:agent="v2")
        public float start;
        public String text;
        public float[] wordStarts;
        public String[] wordTexts;
    }

    private static final Pattern TIME_TAG = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]");
    private static final Pattern WORD_TAG = Pattern.compile("<(\\d+):(\\d+(?:\\.\\d+)?)>");
    private static final Pattern OFFSET_TAG = Pattern.compile("^\\[offset:\\s*([+-]?\\d+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAREN = Pattern.compile("\\([^)]*\\)");
    private static final Pattern BRACKET = Pattern.compile("\\[[^]]*\\]");
    private static final Pattern TINY = Pattern.compile("^(a|an|the|to|of|in|on|at|by|for|and|or|but|so|is|am|are|be|i|i'm|me|my|we|it|oh|ooh|ah|yeah)$");

    private static final float[] SEC_PER_WEIGHT = {0.32f, 0.16f, 0.2f, 0.3f, 0.3f}; // en, ja, ko, hi, other

    private static float secPerWeight(String lang) {
        if ("en".equals(lang)) return SEC_PER_WEIGHT[0];
        if ("ja".equals(lang)) return SEC_PER_WEIGHT[1];
        if ("ko".equals(lang)) return SEC_PER_WEIGHT[2];
        if ("hi".equals(lang)) return SEC_PER_WEIGHT[3];
        return SEC_PER_WEIGHT[4];
    }

    private static float toSec(String m, String s) {
        return Integer.parseInt(m) * 60f + Float.parseFloat(s);
    }

    // ---------------------------------------------------------------- parse

    /** Parse LRC (including enhanced word-level LRC) into timed raw lines. */
    public static List<RawLine> parseLrc(String raw) {
        List<RawLine> out = new ArrayList<>();
        if (raw == null) return out;
        float offset = 0f;
        for (String rawLine : raw.split("\\r?\\n")) {
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty()) continue;
            Matcher om = OFFSET_TAG.matcher(trimmed);
            if (om.find()) {
                offset = Integer.parseInt(om.group(1)) / 1000f;
                continue;
            }
            List<float[]> times = new ArrayList<>();
            Matcher tm = TIME_TAG.matcher(rawLine);
            while (tm.find()) times.add(new float[]{Float.parseFloat(tm.group(1)), Float.parseFloat(tm.group(2))});
            if (times.isEmpty()) continue;
            String body = TIME_TAG.matcher(rawLine).replaceAll("").trim();

            float[] wordStarts = null;
            String[] wordTexts = null;
            if (body.indexOf('<') >= 0) {
                Matcher wm = WORD_TAG.matcher(body);
                List<float[]> wTimes = new ArrayList<>();
                List<Integer> wStarts = new ArrayList<>();
                List<Integer> wEnds = new ArrayList<>();
                while (wm.find()) {
                    wTimes.add(new float[]{Float.parseFloat(wm.group(1)), Float.parseFloat(wm.group(2))});
                    wStarts.add(wm.start());
                    wEnds.add(wm.end());
                }
                if (!wTimes.isEmpty()) {
                    List<Float> ws = new ArrayList<>();
                    List<String> wt = new ArrayList<>();
                    for (int i = 0; i < wTimes.size(); i++) {
                        int from = wEnds.get(i);
                        int to = i + 1 < wTimes.size() ? wStarts.get(i + 1) : body.length();
                        String txt = body.substring(from, Math.max(from, to)).trim();
                        if (!txt.isEmpty()) {
                            ws.add(toSec(String.valueOf((int) wTimes.get(i)[0]), String.valueOf(wTimes.get(i)[1])) - offset);
                            wt.add(txt);
                        }
                    }
                    if (!ws.isEmpty()) {
                        wordStarts = new float[ws.size()];
                        wordTexts = new String[ws.size()];
                        for (int i = 0; i < ws.size(); i++) {
                            wordStarts[i] = Math.max(0f, ws.get(i));
                            wordTexts[i] = wt.get(i);
                        }
                    }
                }
            }
            String text = WORD_TAG.matcher(body).replaceAll("").replaceAll("\\s+", " ").trim();
            for (float[] t : times) {
                RawLine r = new RawLine();
                r.start = Math.max(0f, toSec(String.valueOf((int) t[0]), String.valueOf(t[1])) - offset);
                r.text = text;
                r.wordStarts = wordStarts;
                r.wordTexts = wordTexts;
                out.add(r);
            }
        }
        Collections.sort(out, new Comparator<RawLine>() {
            @Override
            public int compare(RawLine a, RawLine b) {
                return Float.compare(a.start, b.start);
            }
        });
        return out;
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
        String lower = letters.toString().toLowerCase();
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

    private static List<RawLine> mergeSameTime(List<RawLine> raw) {
        List<RawLine> out = new ArrayList<>();
        for (RawLine r : raw) {
            RawLine prev = out.isEmpty() ? null : out.get(out.size() - 1);
            if (prev != null && !r.text.isEmpty() && !prev.text.isEmpty() && Math.abs(prev.start - r.start) < 0.05f) {
                prev.text = prev.text + " / " + r.text;
            } else {
                RawLine c = new RawLine();
                c.start = r.start;
                c.text = r.text;
                c.wordStarts = r.wordStarts;
                c.wordTexts = r.wordTexts;
                out.add(c);
            }
        }
        return out;
    }

    /** Turn parsed raw lines into timed lyric lines with word timings. */
    public static LyricLine[] buildLines(List<RawLine> input, float songDuration) {
        List<RawLine> raw = mergeSameTime(input);
        Map<String, Integer> counts = new HashMap<>();
        for (RawLine r : raw) if (!r.text.isEmpty()) {
            String k = norm(r.text);
            Integer c = counts.get(k);
            counts.put(k, c == null ? 1 : c + 1);
        }

        // Learn this song's singing pace (slow ballads stretch each syllable far longer than rap).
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
        Collections.sort(paces);
        float paceFactor = 1f;
        if (paces.size() >= 4) {
            float median = paces.get(paces.size() >> 1);
            paceFactor = Math.max(0.6f, Math.min(3f, median * 0.85f));
        }

        List<LyricLine> lines = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            RawLine r = raw.get(i);
            if (r.text.isEmpty()) continue; // empty timestamp = instrumental break marker
            RawLine nextRaw = i + 1 < raw.size() ? raw.get(i + 1) : null;
            boolean explicitBreak = nextRaw != null && nextRaw.text.isEmpty();
            float next = nextRaw != null ? nextRaw.start : Math.max(r.start + 4f, songDuration > 0 ? songDuration : r.start + 8f);
            float gap = Math.max(0.3f, next - r.start);
            String lang = detectLang(r.text);

            LyricWord[] words;
            if (r.wordStarts != null && r.wordStarts.length > 0) {
                words = new LyricWord[r.wordStarts.length];
                for (int k = 0; k < words.length; k++) {
                    float s = r.wordStarts[k];
                    float e = k + 1 < words.length ? r.wordStarts[k + 1] : Math.min(next, s + 1.2f);
                    words[k] = new LyricWord(r.wordTexts[k], s, e);
                }
            } else {
                String[] tokens = tokenize(r.text, lang);
                float[] weights = new float[tokens.length];
                float total = 0f;
                for (int k = 0; k < tokens.length; k++) {
                    weights[k] = weight(tokens[k], lang);
                    total += weights[k];
                }
                if (total <= 0f) total = 1f;
                float estimated = total * secPerWeight(lang) * paceFactor;
                float span = Math.min(gap * 0.95f, Math.max(0.6f, estimated * 1.1f));
                words = new LyricWord[tokens.length];
                float t = r.start;
                for (int k = 0; k < tokens.length; k++) {
                    float d = (weights[k] / total) * span;
                    words[k] = new LyricWord(tokens[k], t, t + d);
                    t += d;
                }
            }

            // backing vocals in parentheses, and words held longer than usual
            int depth = 0;
            float sum = 0f;
            for (LyricWord w : words) sum += (w.end - w.start);
            float mean = sum / Math.max(1, words.length);
            for (LyricWord w : words) {
                if (w.text.indexOf('(') >= 0) depth++;
                w.backing = depth > 0;
                if (w.text.indexOf(')') >= 0) depth = Math.max(0, depth - 1);
                w.emphasis = words.length >= 3 && (w.end - w.start) > mean * 1.7f;
            }

            float lastWordEnd = words.length > 0 ? words[words.length - 1].end : r.start + 1f;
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
            if (words == null || words.length == 0) continue;      // nothing to show for this line
            LyricLine ll = new LyricLine(r.text, r.start, end, words, lang, rep == null ? 1 : rep, null);
            ll.backing = isBackingText(r.text);
            ll.duet = r.duet;
            lines.add(ll);
        }
        return lines.toArray(new LyricLine[0]);
    }

    /**
     * Plain (unsynced) lyrics: estimate timing. Each line gets time in proportion to how long
     * it takes to sing; stanza breaks become short pauses.
     */
    public static LyricLine[] buildUnsyncedLines(String plain, float songDuration) {
        if (plain == null) return new LyricLine[0];
        List<String> items = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        for (String row : plain.split("\\r?\\n")) {
            String text = TIME_TAG.matcher(row).replaceAll("").trim();
            if (text.isEmpty()) {
                if (!items.isEmpty() && !items.get(items.size() - 1).isEmpty()) {
                    items.add("");
                    weights.add(4f);
                }
                continue;
            }
            if (text.matches("^\\[[^]]*]$")) continue; // section labels like [Chorus]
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
        boolean any = false;
        for (String s : items) if (!s.isEmpty()) any = true;
        if (!any) return new LyricLine[0];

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
        String u = s.toUpperCase();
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

    private static boolean endsWithVirama(String s) {
        if (s.isEmpty()) return false;
        char c = s.charAt(s.length() - 1);
        return c == 0x094D || c == 0x09CD || c == 0x0A4D || c == 0x0ACD || c == 0x0B4D || c == 0x0BCD || c == 0x0C4D || c == 0x0CCD || c == 0x0D4D;
    }

    /** Stable 32-bit hash of a string (FNV-1a). */
    /** Backing vocals in plain LRC are written in parentheses: "(ooh, yeah)". */
    public static boolean isBackingText(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.length() > 2 && ((t.startsWith("(") && t.endsWith(")")) || (t.startsWith("（") && t.endsWith("）")));
    }

    // ------------------------------------------------------------------ TTML (Apple Music style)

    private static final Pattern TTML_P = Pattern.compile("<p\\b([^>]*)>(.*?)</p>", Pattern.DOTALL);
    private static final Pattern TTML_SPAN = Pattern.compile("<span\\b([^>]*)>(.*?)</span>", Pattern.DOTALL);
    private static final Pattern TTML_BR = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TTML_TAG = Pattern.compile("<[^>]+>");

    /**
     * Apple-style TTML: {@code <p begin="00:12.500" end="00:16.000" ttm:agent="v1"><span begin="..." end="...">word</span> ...</p>}.
     * Backing vocals carry ttm:role="x-bg"; the second voice of a duet carries ttm:agent="v2".
     * Returns lines with word-level timing when spans are present, else syllable-estimated words.
     */
    public static LyricLine[] parseTtml(String xml, float songDuration) {
        if (xml == null) return new LyricLine[0];
        String src = xml.replace("\r", "");
        List<LyricLine> out = new ArrayList<>();
        Matcher pm = TTML_P.matcher(src);
        while (pm.find()) {
            String attrs = pm.group(1) == null ? "" : pm.group(1);
            String inner = pm.group(2) == null ? "" : pm.group(2);
            float begin = ttmlTime(attr(attrs, "begin"), -1f);
            float end = ttmlTime(attr(attrs, "end"), -1f);
            if (begin < 0f) continue;
            boolean bg = attrs.toLowerCase().contains("x-bg");
            boolean duet = "v2".equalsIgnoreCase(attr(attrs, "ttm:agent"));

            List<Float> ws = new ArrayList<>();
            List<String> wt = new ArrayList<>();
            StringBuilder plain = new StringBuilder();
            Matcher sm = TTML_SPAN.matcher(inner);
            int last = 0;
            while (sm.find()) {
                plain.append(cleanTtml(inner.substring(last, sm.start()))).append(' ');
                String sa = sm.group(1) == null ? "" : sm.group(1);
                String st = cleanTtml(sm.group(2));
                float sb = ttmlTime(attr(sa, "begin"), -1f);
                if (sb >= 0f && !st.isEmpty()) {
                    ws.add(sb);
                    wt.add(st);
                } else if (!st.isEmpty()) {
                    for (String tok : st.split("\\s+")) {
                        if (tok.isEmpty()) continue;
                        ws.add(-1f);
                        wt.add(tok);
                    }
                }
                plain.append(st).append(' ');
                last = sm.end();
            }
            plain.append(cleanTtml(inner.substring(last)));
            String text = plain.toString().replaceAll("\\s+", " ").trim();
            if (text.isEmpty() || ws.isEmpty()) {
                if (text.isEmpty()) continue;
                for (String tok : text.split("\\s+")) {
                    ws.add(-1f);
                    wt.add(tok);
                }
            }
            // words without their own timestamp share the line evenly
            float span = Math.max(0.4f, (end > begin ? end - begin : Math.max(1.2f, wt.size() * 0.32f)));
            int unknown = 0;
            for (float w0 : ws) if (w0 < 0f) unknown++;
            float cursor = begin;
            for (int i = 0; i < ws.size(); i++) {
                if (ws.get(i) < 0f) {
                    ws.set(i, cursor);
                    cursor += span / Math.max(1, wt.size());
                }
            }
            LyricWord[] words = new LyricWord[wt.size()];
            for (int i = 0; i < wt.size(); i++) {
                float st = ws.get(i);
                float en = i + 1 < ws.size() ? Math.max(st + 0.05f, ws.get(i + 1)) : Math.max(st + 0.2f, end > st ? end : st + 0.4f);
                LyricWord w = new LyricWord(wt.get(i), st, en);
                w.backing = bg || isBackingText(text);
                words[i] = w;
            }
            if (words == null || words.length == 0) continue;
            LyricLine ll = new LyricLine(text, begin, end > begin ? end : begin + span, words, detectLang(text), 1, null);
            ll.backing = bg || isBackingText(text);
            ll.duet = duet;
            out.add(ll);
        }
        Collections.sort(out, new Comparator<LyricLine>() {
            @Override
            public int compare(LyricLine a, LyricLine b) {
                return Float.compare(a.start, b.start);
            }
        });
        // the last line runs to the end of the song at most
        for (int i = 0; i < out.size(); i++) {
            LyricLine l = out.get(i);
            if (i + 1 < out.size() && l.end > out.get(i + 1).start) {
                // keep the given end; overlapping ends are fine for rendering
            }
        }
        return out.toArray(new LyricLine[0]);
    }

    private static String cleanTtml(String s) {
        if (s == null) return "";
        String t = TTML_BR.matcher(s).replaceAll(" ");
        t = TTML_TAG.matcher(t).replaceAll("");
        t = t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'");
        return t.trim();
    }

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("(?i)\\b" + Pattern.quote(name) + "\\s*=\\s*\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    /** TTML time: "00:01:23.450", "01:23.45", "12.5s" or "12.5" -> seconds; -1 when unreadable. */
    public static float ttmlTime(String s, float fallback) {
        if (s == null) return fallback;
        String t = s.trim().toLowerCase(Locale.US);
        if (t.isEmpty()) return fallback;
        try {
            if (t.endsWith("ms")) return Float.parseFloat(t.substring(0, t.length() - 2)) / 1000f;
            if (t.endsWith("s")) t = t.substring(0, t.length() - 1);
            String[] p = t.split(":");
            float v = 0f;
            for (String q : p) v = v * 60f + Float.parseFloat(q);
            return v;
        } catch (Throwable e) {
            return fallback;
        }
    }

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
            String bare = w.text.replaceAll("[^\\p{L}']", "").toLowerCase();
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
