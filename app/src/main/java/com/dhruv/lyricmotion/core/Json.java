package com.dhruv.lyricmotion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small tolerant JSON reader: objects become Map, arrays List, numbers Double, null stays null.
 *
 * The framework's org.json is only a stub outside a device, so provider answers could not be tested on
 * the plain JVM with it, and its optString() turns a JSON null into the text "null", which once put the
 * word "null" on stage as a lyric. It also reads the flow style ({a: 1}, [x, 'y']) that YAML allows
 * inside a Lyricsfile.
 */
final class Json {
    private static final int MAX_DEPTH = 64;

    private final String s;
    private int i;

    private Json(String s) {
        this.s = s;
    }

    /** The value, or null when the text is not JSON. */
    static Object parse(String text) {
        if (text == null) return null;
        Json j = new Json(text);
        try {
            j.space();
            return j.value(0);
        } catch (IllegalStateException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- reading values out

    /** The object at key, or an empty map. */
    static Map<?, ?> map(Object o, String key) {
        Object v = o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
        return v instanceof Map ? (Map<?, ?>) v : new LinkedHashMap<String, Object>();
    }

    /** The array at key, or an empty list. */
    static List<?> list(Object o, String key) {
        Object v = o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
        return v instanceof List ? (List<?>) v : new ArrayList<>();
    }

    /** The text at key; "" for null, a missing key, an object or an array. */
    static String str(Object o, String key) {
        Object v = o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
        if (v instanceof String) return (String) v;
        if (v instanceof Double) {
            double d = (Double) v;
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(d);
        }
        return v instanceof Boolean ? v.toString() : "";
    }

    static double num(Object o, String key, double fallback) {
        Object v = o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
        if (v instanceof Double) return (Double) v;
        if (v instanceof String) return number((String) v, fallback);
        return fallback;
    }

    static boolean bool(Object o, String key) {
        Object v = o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
        return Boolean.TRUE.equals(v) || "true".equals(v);
    }

    static double number(String s, double fallback) {
        try {
            double d = Double.parseDouble(s.trim());
            return Double.isNaN(d) || Double.isInfinite(d) ? fallback : d;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ---------------------------------------------------------------- parser

    private IllegalStateException bad() {
        return new IllegalStateException("not JSON at " + i);
    }

    private void space() {
        while (i < s.length() && (s.charAt(i) <= ' ' || s.charAt(i) == '\uFEFF')) i++;
    }

    private Object value(int depth) {
        if (depth > MAX_DEPTH || i >= s.length()) throw bad();
        char c = s.charAt(i);
        if (c == '{') return object(depth);
        if (c == '[') return array(depth);
        if (c == '"' || c == '\'') return string(c);
        return bare();
    }

    private Map<String, Object> object(int depth) {
        Map<String, Object> out = new LinkedHashMap<>();
        i++;
        while (true) {
            space();
            if (i >= s.length()) throw bad();
            char c = s.charAt(i);
            if (c == '}') {
                i++;
                return out;
            }
            if (c == ',') {
                i++;
                continue;
            }
            String key;
            if (c == '"' || c == '\'') key = string(c);
            else {
                int colon = s.indexOf(':', i);
                if (colon < 0) throw bad();
                key = s.substring(i, colon).trim();
                i = colon;
            }
            space();
            if (i >= s.length() || s.charAt(i) != ':') throw bad();
            i++;
            space();
            out.put(key, value(depth + 1));
        }
    }

    private List<Object> array(int depth) {
        List<Object> out = new ArrayList<>();
        i++;
        while (true) {
            space();
            if (i >= s.length()) throw bad();
            char c = s.charAt(i);
            if (c == ']') {
                i++;
                return out;
            }
            if (c == ',') {
                i++;
                continue;
            }
            out.add(value(depth + 1));
        }
    }

    private String string(char quote) {
        StringBuilder sb = new StringBuilder();
        i++;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == quote) {
                if (quote == '\'' && i < s.length() && s.charAt(i) == '\'') {      // YAML's '' escape
                    sb.append('\'');
                    i++;
                    continue;
                }
                return sb.toString();
            }
            if (c != '\\' || quote == '\'') {
                sb.append(c);
                continue;
            }
            if (i >= s.length()) break;
            i = unescape(s, i, sb);
        }
        throw bad();
    }

    /** Append the escape whose letter is at i (after the backslash) and return the index after it. */
    static int unescape(String s, int i, StringBuilder sb) {
        char e = s.charAt(i++);
        int hex = e == 'u' ? 4 : e == 'x' ? 2 : e == 'U' ? 8 : 0;
        if (hex > 0) {
            if (i + hex <= s.length()) {
                try {
                    sb.appendCodePoint(Integer.parseInt(s.substring(i, i + hex), 16));
                    return i + hex;
                } catch (IllegalArgumentException ignored) {
                    // not an escape after all: fall through and keep the letter
                }
            }
            sb.append(e);
            return i;
        }
        switch (e) {
            case 'n': sb.append('\n'); break;
            case 't': sb.append('\t'); break;
            case 'r': sb.append('\r'); break;
            case 'b': sb.append('\b'); break;
            case 'f': sb.append('\f'); break;
            case 'e': sb.append('\u001B'); break;
            case '0': sb.append('\0'); break;
            case 'N': sb.append('\u0085'); break;
            case '_': sb.append('\u00A0'); break;
            default: sb.append(e);
        }
        return i;
    }

    private Object bare() {
        int from = i;
        while (i < s.length() && ",]}\n".indexOf(s.charAt(i)) < 0) i++;
        if (i == from) throw bad();
        return scalar(s.substring(from, i).trim());
    }

    /** An unquoted word: true, false, null, a number, or itself. */
    static Object scalar(String t) {
        if (t.isEmpty() || t.equals("null") || t.equals("~")) return null;
        if (t.equals("true")) return Boolean.TRUE;
        if (t.equals("false")) return Boolean.FALSE;
        char c = t.charAt(0);
        if (c == '-' || c == '.' || (c >= '0' && c <= '9')) {
            for (int k = 0; k < t.length(); k++) if ("0123456789+-.eE".indexOf(t.charAt(k)) < 0) return t;
            double d = number(t, Double.NaN);
            if (!Double.isNaN(d)) return d;
        }
        return t;
    }
}
