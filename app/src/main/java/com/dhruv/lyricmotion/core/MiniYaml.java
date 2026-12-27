package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The part of YAML that LRCLIB's Lyricsfile uses: nested block mappings and sequences, plain, quoted
 * and block scalars, and flow collections. No anchors, tags or multiple documents. Values come out as
 * in {@link Json} (Map, List, String, Double, Boolean, null). Anything it cannot place is skipped, and
 * it always moves forward, so a broken file gives a short answer rather than an error.
 */
final class MiniYaml {
    private static final int MAX_DEPTH = 24;

    private final String[] rows;
    private final int[] indent;
    private int r;

    private MiniYaml(String text) {
        rows = LyricParser.rows(text);
        indent = new int[rows.length];
        for (int i = 0; i < rows.length; i++) indent[i] = indentOf(rows[i]);
    }

    static Object parse(String text) {
        return text == null ? null : new MiniYaml(text).block(0, 0);
    }

    private static int indentOf(String s) {
        int n = 0;
        while (n < s.length() && s.charAt(n) == ' ') n++;
        return n;
    }

    private boolean skippable(int i) {
        String t = rows[i].trim();
        return t.isEmpty() || t.charAt(0) == '#' || t.equals("---") || t.equals("...") || t.startsWith("%");
    }

    private void skip() {
        while (r < rows.length && skippable(r)) r++;
    }

    private boolean atItem() {
        String t = rows[r];
        int i = indent[r];
        return t.startsWith("- ", i) || (t.length() == i + 1 && t.charAt(i) == '-');
    }

    /** The mapping, sequence or scalar that starts at the cursor, if it is indented at least this far. */
    private Object block(int min, int depth) {
        skip();
        if (r >= rows.length || indent[r] < min || depth > MAX_DEPTH) return null;
        if (atItem()) return sequence(indent[r], depth);
        String t = rows[r].trim();
        if (colon(t) < 0) {
            r++;
            return scalar(t, min - 1);
        }
        return mapping(indent[r], depth);
    }

    private Map<String, Object> mapping(int ind, int depth) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (skip(); r < rows.length && indent[r] == ind && !atItem(); skip()) {
            String t = rows[r].substring(ind);
            int colon = colon(t);
            r++;
            if (colon < 0) continue;
            String key = unquote(t.substring(0, colon).trim());
            String rest = t.substring(colon + 1).trim();
            if (!rest.isEmpty() && rest.charAt(0) != '#') {
                out.put(key, scalar(rest, ind));
                continue;
            }
            skip();
            if (r >= rows.length) break;
            // a sequence may sit at the same indentation as the key that owns it
            if (indent[r] > ind) out.put(key, block(ind + 1, depth + 1));
            else if (indent[r] == ind && atItem()) out.put(key, sequence(ind, depth + 1));
        }
        return out;
    }

    private List<Object> sequence(int ind, int depth) {
        List<Object> out = new ArrayList<>();
        for (skip(); r < rows.length && indent[r] == ind && atItem(); skip()) {
            String t = rows[r];
            int col = ind + 1;
            while (col < t.length() && t.charAt(col) == ' ') col++;
            if (col >= t.length()) {
                r++;
                out.add(block(ind + 1, depth + 1));
                continue;
            }
            // read "- key: value" as a mapping whose first row starts where the key does
            char[] blank = new char[col];
            java.util.Arrays.fill(blank, ' ');
            rows[r] = new String(blank) + t.substring(col);
            indent[r] = col;
            char c = t.charAt(col);
            if (c == '"' || c == '\'' || c == '[' || c == '{' || colon(t.substring(col)) < 0 && !atItem()) {
                r++;
                out.add(scalar(t.substring(col).trim(), ind));
            } else out.add(block(col, depth + 1));
            // whatever could not be read stays behind at a deeper indentation: step over it
            while (r < rows.length && (skippable(r) || indent[r] > ind)) r++;
        }
        return out;
    }

    /** Where the key ends in "key: value"; -1 when the row is not a mapping entry. */
    private static int colon(String t) {
        int from = 0;
        if (!t.isEmpty() && (t.charAt(0) == '"' || t.charAt(0) == '\'')) {
            from = t.indexOf(t.charAt(0), 1);
            if (from < 0) return -1;
        }
        for (int i = t.indexOf(':', from); i >= 0; i = t.indexOf(':', i + 1)) {
            if (i + 1 == t.length() || t.charAt(i + 1) == ' ') return i;
        }
        return -1;
    }

    private static String unquote(String t) {
        int n = t.length();
        return n >= 2 && (t.charAt(0) == '"' || t.charAt(0) == '\'') && t.charAt(n - 1) == t.charAt(0) ? t.substring(1, n - 1) : t;
    }

    /** A value whose first row is t; the cursor is on the row after it. Its owner is indented by ind. */
    private Object scalar(String t, int ind) {
        if (t.isEmpty()) return null;
        char c = t.charAt(0);
        if (c == '|' || c == '>') return blockScalar(t, ind);
        if (c == '"' || c == '\'') return quoted(t, c);
        if (c == '[' || c == '{') return flow(t);
        int comment = t.indexOf(" #");
        StringBuilder sb = new StringBuilder(comment >= 0 ? t.substring(0, comment).trim() : t);
        boolean more = false;
        while (r < rows.length && comment < 0 && !rows[r].trim().isEmpty() && indent[r] > ind) {      // a folded plain scalar
            sb.append(' ').append(rows[r].trim());
            more = true;
            r++;
        }
        return more ? sb.toString() : Json.scalar(sb.toString());
    }

    private String blockScalar(String header, int ind) {
        boolean folded = header.charAt(0) == '>', strip = header.indexOf('-') > 0;
        int col = -1;
        StringBuilder sb = new StringBuilder();
        for (; r < rows.length; r++) {
            if (rows[r].trim().isEmpty()) {
                sb.append('\n');
                continue;
            }
            if (indent[r] <= ind) break;
            if (col < 0) col = indent[r];
            sb.append(rows[r].substring(Math.min(col, indent[r])));
            sb.append(folded ? ' ' : '\n');
        }
        int end = sb.length();
        while (end > 0 && (sb.charAt(end - 1) == '\n' || sb.charAt(end - 1) == ' ')) end--;
        sb.setLength(end);
        return strip || end == 0 ? sb.toString() : sb.append('\n').toString();
    }

    private String quoted(String first, char quote) {
        StringBuilder sb = new StringBuilder();
        String t = first;
        int i = 1;
        while (true) {
            while (i < t.length()) {
                char c = t.charAt(i++);
                if (c == quote) {
                    if (quote != '\'' || i >= t.length() || t.charAt(i) != '\'') return sb.toString();
                    sb.append('\'');
                    i++;
                } else if (c == '\\' && quote == '"') {
                    if (i >= t.length()) break;          // an escaped line break joins without a space
                    i = Json.unescape(t, i, sb);
                } else sb.append(c);
            }
            if (r >= rows.length) return sb.toString();
            boolean joined = quote == '"' && t.endsWith("\\");
            t = rows[r++].trim();
            i = 0;
            if (t.isEmpty()) sb.append('\n');
            else if (!joined && sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append(' ');
        }
    }

    /** "[...]" or "{...}", which may run over several rows. */
    private Object flow(String first) {
        StringBuilder sb = new StringBuilder(first);
        for (int left = 400; left > 0 && !balanced(sb) && r < rows.length; left--) sb.append(' ').append(rows[r++].trim());
        return Json.parse(sb.toString());
    }

    private static boolean balanced(CharSequence s) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"') i++;
                else if (c == quote) quote = 0;
            } else if (c == '"' || (c == '\'' && !Character.isLetterOrDigit(i == 0 ? ' ' : s.charAt(i - 1)))) quote = c;
            else if (c == '[' || c == '{') depth++;
            else if (c == ']' || c == '}') depth--;
        }
        return depth <= 0;
    }
}
