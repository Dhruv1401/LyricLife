package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads Apple Music style TTML lyrics (also what the AMLL TTML DB publishes):
 *
 * <pre>{@code
 * <p begin="10.1" end="13.4" ttm:agent="v1"><span begin="10.1" end="10.4">beau</span><span ...>ti</span> ...
 *   <span ttm:role="x-bg"><span begin="12.8" end="13.4">(ooh)</span></span>
 *   <span ttm:role="x-roman">...</span></p>
 * }</pre>
 *
 * Spans with nothing between them are syllables of one word. A tolerant single pass over the tags
 * rather than an XML parser: real files carry undeclared prefixes and stray entities that a strict
 * parser refuses, and it has to run in the plain JVM tests.
 */
final class TtmlReader {
    private TtmlReader() {
    }

    private static final int LEAD = 0, BACKING = 1, ROMAN = 2, TRANSLATION = 3, IGNORED = 4;

    private static final class Span {
        final int role;
        final float begin, end;

        Span(int role, float begin, float end) {
            this.role = role;
            this.begin = begin;
            this.end = end;
        }
    }

    /** One {@code <p>} while it is being read. */
    private static final class Line {
        float begin, end;
        boolean backing;
        String agent, key;
        final List<LyricParser.Frag> lead = new ArrayList<>(), back = new ArrayList<>();
        final StringBuilder roman = new StringBuilder(), translation = new StringBuilder();
    }

    static List<LyricParser.RawLine> read(String xml) {
        List<Line> lines = new ArrayList<>();
        Map<String, String> headRoman = new HashMap<>();
        String lead = null;                    // the first singer named: everyone else is the second voice
        List<String> groups = new ArrayList<>();
        List<Span> spans = new ArrayList<>();
        Line cur = null;
        boolean head = false, romanBlock = false, spacesInSpans = false;
        String headKey = null;
        StringBuilder headText = new StringBuilder();

        int n = xml.length(), i = 0;
        while (i < n) {
            int lt = xml.indexOf('<', i);
            String text = xml.substring(i, lt < 0 ? n : lt);
            if (!text.isEmpty()) {
                if (cur != null) spacesInSpans |= addText(cur, spans, unescape(text));
                else if (headKey != null) headText.append(unescape(text));
            }
            if (lt < 0) break;
            if (xml.startsWith("<!--", lt)) {
                int e = xml.indexOf("-->", lt + 4);
                i = e < 0 ? n : e + 3;
                continue;
            }
            if (xml.startsWith("<![CDATA[", lt)) {
                int e = xml.indexOf("]]>", lt + 9);
                if (cur != null) spacesInSpans |= addText(cur, spans, xml.substring(lt + 9, e < 0 ? n : e));
                i = e < 0 ? n : e + 3;
                continue;
            }
            int gt = tagEnd(xml, lt);
            if (gt < 0) break;
            String tag = xml.substring(lt + 1, gt);
            i = gt + 1;
            boolean closing = tag.startsWith("/");
            boolean empty = tag.endsWith("/");
            String name = localName(tag, closing ? 1 : 0);

            if ("head".equals(name)) head = !closing && !empty;
            else if ("agent".equals(name) && !closing) {
                String id = attr(tag, "id"), type = attr(tag, "type");
                if ("group".equals(type) && id != null) groups.add(id);
                else if (lead == null) lead = id;
            } else if ("transliteration".equals(name)) romanBlock = head && !closing;
            else if ("text".equals(name) && head) {
                if (!closing && romanBlock) {
                    headKey = attr(tag, "for");
                    headText.setLength(0);
                } else if (closing && headKey != null) {
                    headRoman.put(headKey, LyricParser.tidy(headText.toString()));
                    headKey = null;
                }
            } else if ("p".equals(name) && !head) {
                if (cur != null) lines.add(cur);
                cur = null;
                spans.clear();
                if (!closing && !empty) {
                    cur = new Line();
                    cur.begin = time(attr(tag, "begin"), -1f);
                    cur.end = time(attr(tag, "end"), -1f);
                    cur.backing = "x-bg".equalsIgnoreCase(attr(tag, "role"));
                    cur.agent = attr(tag, "agent");
                    cur.key = attr(tag, "key");
                }
            } else if ("span".equals(name) && cur != null) {
                if (closing) {
                    if (!spans.isEmpty()) spans.remove(spans.size() - 1);
                } else if (!empty) {
                    Span parent = spans.isEmpty() ? null : spans.get(spans.size() - 1);
                    spans.add(new Span(role(attr(tag, "role"), attr(tag, "lang"), parent), time(attr(tag, "begin"), -1f), time(attr(tag, "end"), -1f)));
                }
            } else if ("br".equals(name) && cur != null) {
                addText(cur, spans, " ");
            }
        }
        if (cur != null) lines.add(cur);

        if (lead == null) for (Line l : lines) if (l.agent != null) {
            lead = l.agent;
            break;
        }
        List<LyricParser.RawLine> out = new ArrayList<>();
        for (Line l : lines) {
            LyricParser.RawLine r = finish(l, spacesInSpans);
            if (r == null) continue;
            r.duet = l.agent != null && !l.agent.equals(lead) && !groups.contains(l.agent);
            if (r.sub == null && l.key != null) r.sub = headRoman.get(l.key);
            out.add(r);
        }
        LyricParser.sortByStart(out);
        return out;
    }

    /** @return whether a timed span carried its own white space, so line breaks between spans are only layout */
    private static boolean addText(Line line, List<Span> spans, String text) {
        Span s = spans.isEmpty() ? null : spans.get(spans.size() - 1);
        int role = s == null ? LEAD : s.role;
        if (role == ROMAN) line.roman.append(text);
        else if (role == TRANSLATION) line.translation.append(text);
        if (role != LEAD && role != BACKING) return false;
        boolean blank = LyricParser.tidy(text).isEmpty();
        // white space outside the timed spans separates words; between two spans it has no time of its own
        float begin = blank || s == null ? -1f : s.begin, end = blank || s == null ? -1f : s.end;
        (role == BACKING ? line.back : line.lead).add(new LyricParser.Frag(text, begin, end));
        return begin >= 0f && (LyricParser.isSpace(text.charAt(0)) || LyricParser.isSpace(text.charAt(text.length() - 1)));
    }

    private static LyricParser.RawLine finish(Line l, boolean spacesInSpans) {
        List<LyricParser.Frag> lead = settle(l.lead, l.begin, l.end, spacesInSpans);
        List<LyricParser.Frag> back = settle(l.back, l.begin, l.end, spacesInSpans);
        LyricParser.RawLine r = new LyricParser.RawLine();
        String leadText = LyricParser.joinText(lead), backText = LyricParser.joinText(back);
        if (leadText.isEmpty()) {              // only a backing voice in this line
            lead = back;
            leadText = backText;
            back = new ArrayList<>();
            backText = "";
            r.backing = true;
        }
        if (leadText.isEmpty()) return null;
        r.backing |= l.backing;
        r.text = LyricParser.tidy(leadText + " " + backText);
        boolean timed = firstStart(lead) >= 0f;
        r.start = l.begin >= 0f ? l.begin : firstStart(lead);
        if (r.start < 0f) return null;
        if (timed && !LyricParser.contradicts(lead, r.start)) {
            r.frags = lead;
            if (firstStart(back) >= 0f) r.backingFrags = back;
        }
        r.end = l.end > r.start ? l.end : -1f;
        String roman = LyricParser.tidy(l.roman.toString()), translation = LyricParser.tidy(l.translation.toString());
        r.sub = !roman.isEmpty() ? roman : !translation.isEmpty() ? translation : null;
        return r;
    }

    /** Drop layout white space and give untimed text between timed spans the gap it sits in. */
    private static List<LyricParser.Frag> settle(List<LyricParser.Frag> in, float begin, float end, boolean spacesInSpans) {
        List<LyricParser.Frag> out = new ArrayList<>();
        boolean timed = firstStart(in) >= 0f;
        float clock = Math.max(0f, begin);
        for (int i = 0; i < in.size(); i++) {
            LyricParser.Frag f = in.get(i);
            if (LyricParser.tidy(f.text).isEmpty()) {
                if (!(spacesInSpans && f.text.indexOf('\n') >= 0)) out.add(f);
                continue;
            }
            if (f.start < 0f && timed) {
                float next = end;
                for (int k = i + 1; k < in.size(); k++) if (in.get(k).start >= 0f) {
                    next = in.get(k).start;
                    break;
                }
                f = new LyricParser.Frag(f.text, clock, Math.max(next, clock + 0.05f));
            }
            out.add(f);
            clock = Math.max(clock, f.end);
        }
        return out;
    }

    private static float firstStart(List<LyricParser.Frag> frags) {
        for (LyricParser.Frag f : frags) if (f.start >= 0f && !LyricParser.tidy(f.text).isEmpty()) return f.start;
        return -1f;
    }

    /** A translation is only worth keeping in the reader's own language. */
    private static int role(String role, String lang, Span parent) {
        if (role == null) return parent == null ? LEAD : parent.role;
        String r = role.toLowerCase(Locale.ROOT);
        if (r.equals("x-bg")) return BACKING;
        boolean ofBacking = parent != null && parent.role == BACKING;
        if (r.startsWith("x-roman")) return ofBacking ? IGNORED : ROMAN;
        if (r.startsWith("x-translation")) {
            boolean readable = lang == null || lang.toLowerCase(Locale.ROOT).startsWith(Locale.getDefault().getLanguage());
            return ofBacking || !readable ? IGNORED : TRANSLATION;
        }
        return r.startsWith("x-") ? IGNORED : parent == null ? LEAD : parent.role;
    }

    // ---------------------------------------------------------------- small XML helpers

    /** The '>' that closes the tag opened at lt, skipping any inside quotes. */
    private static int tagEnd(String xml, int lt) {
        char quote = 0;
        int limit = Math.min(xml.length(), lt + 4096);      // a lost quote must not swallow the file
        for (int i = lt + 1; i < limit; i++) {
            char c = xml.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return i;
        }
        return xml.indexOf('>', lt);
    }

    /** "ttm:agent xml:id=…" -> "agent" */
    private static String localName(String tag, int from) {
        int i = from;
        while (i < tag.length() && !Character.isWhitespace(tag.charAt(i)) && tag.charAt(i) != '/') i++;
        String full = tag.substring(from, i);
        return full.substring(full.indexOf(':') + 1).toLowerCase(Locale.ROOT);
    }

    /** The attribute whose name, without prefix, is the given one. */
    static String attr(String tag, String name) {
        int i = 0, n = tag.length();
        while (true) {
            int at = tag.indexOf(name, i);
            if (at < 0) return null;
            i = at + name.length();
            char before = at == 0 ? 'x' : tag.charAt(at - 1);
            if (before != ':' && !Character.isWhitespace(before)) continue;
            int eq = i;
            while (eq < n && Character.isWhitespace(tag.charAt(eq))) eq++;
            if (eq >= n || tag.charAt(eq) != '=') continue;
            eq++;
            while (eq < n && Character.isWhitespace(tag.charAt(eq))) eq++;
            if (eq >= n || (tag.charAt(eq) != '"' && tag.charAt(eq) != '\'')) continue;
            int close = tag.indexOf(tag.charAt(eq), eq + 1);
            return close < 0 ? null : unescape(tag.substring(eq + 1, close));
        }
    }

    static String unescape(String s) {
        int amp = s.indexOf('&');
        if (amp < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (amp >= 0) {
            sb.append(s, i, amp);
            int semi = s.indexOf(';', amp);
            String cp = semi < 0 || semi - amp > 10 ? null : entity(s.substring(amp + 1, semi));
            if (cp == null) {
                sb.append('&');
                i = amp + 1;
            } else {
                sb.append(cp);
                i = semi + 1;
            }
            amp = s.indexOf('&', i);
        }
        return sb.append(s, i, s.length()).toString();
    }

    private static String entity(String e) {
        switch (e) {
            case "amp": return "&";
            case "lt": return "<";
            case "gt": return ">";
            case "quot": return "\"";
            case "apos": return "'";
            case "nbsp": return " ";
            default:
        }
        if (e.length() < 2 || e.charAt(0) != '#') return null;
        try {
            boolean hex = e.charAt(1) == 'x' || e.charAt(1) == 'X';
            int cp = Integer.parseInt(e.substring(hex ? 2 : 1), hex ? 16 : 10);
            return Character.isValidCodePoint(cp) && cp >= 32 ? new String(Character.toChars(cp)) : "";
        } catch (NumberFormatException x) {
            return null;
        }
    }

    /** "00:01:23.450", "01:23.45", "12.5s", "500ms" or "12.5" -> seconds. */
    static float time(String s, float fallback) {
        if (s == null) return fallback;
        String t = s.trim().toLowerCase(Locale.ROOT);
        float scale = 1f;
        if (t.endsWith("ms")) {
            scale = 0.001f;
            t = t.substring(0, t.length() - 2);
        } else if (t.endsWith("s")) t = t.substring(0, t.length() - 1);
        double total = 0, part = 0, unit = 0;
        int digits = 0, colons = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') {
                digits++;
                if (unit == 0) part = part * 10 + (c - '0');
                else {
                    part += (c - '0') * unit;
                    unit *= 0.1;
                }
            } else if (c == '.' && unit == 0) unit = 0.1;
            else if (c == ':' && unit == 0 && digits > 0 && ++colons < 3) {
                total = (total + part) * 60;
                part = 0;
                digits = 0;
            } else return fallback;
        }
        if (digits == 0) return fallback;
        double v = (total + part) * scale;
        return v > LyricParser.MAX_TIME ? fallback : (float) v;
    }

    // ---------------------------------------------------------------- file facts

    /** An amll:meta value ("ttmlAuthorGithubLogin"), or null. */
    static String meta(String xml, String key) {
        int at = xml.indexOf("key=\"" + key + "\"");
        if (at < 0) return null;
        int lt = xml.lastIndexOf('<', at), gt = xml.indexOf('>', at);
        return lt < 0 || gt < 0 ? null : attr(xml.substring(lt + 1, gt), "value");
    }
}
