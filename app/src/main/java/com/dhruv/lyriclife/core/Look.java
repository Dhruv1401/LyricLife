package com.dhruv.lyriclife.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A look: everything that decides how the stage appears and moves, in one plain object that
 * round-trips through a small JSON file. Saving, sharing, importing and per-song looks are all
 * just copies of this. A look never contains lyrics, song names or anything about the user.
 *
 * Adding a control: add a field, a KNOBS / CHOICES / FLAGS entry, and the two switch cases.
 * Settings builds its sliders, chips and switches from those tables, and unknown keys in a file
 * are ignored, so older and newer versions can read each other's looks.
 */
public final class Look {
    public static final int VERSION = 1;

    // ---- identity
    public String name = "Untitled look";
    public String author = "";

    // ---- type
    /** stage mode id: auto, sing, poster, impact, cinema, solo, message, drift, angle, scatter, depth, graph ... */
    public String mode = "auto";
    /** how words arrive: auto (the mode decides), rise, slam, slice, whip, glitch, echo */
    public String entrance = "auto";
    /** auto (by mood) or a face id from FONTS */
    public String font = "auto";
    /** auto (the mode decides), asis, upper, lower */
    public String textCase = "auto";
    /** overall type size */
    public float typeScale = 1f;
    /** word gap, as a multiple of the face's own space */
    public float spacing = 1f;

    // ---- motion
    /** strength of entrances, exits and travel */
    public float motion = 1f;
    /** how much a word performs while it is being sung: lift, swell, glow on held notes */
    public float sing = 1f;
    /** response to the beat (nothing moves on a beat that is not known) */
    public float beat = 1f;
    /** camera travel, tilt and punch */
    public float camera = 1f;
    /** how far words sit apart in the free layouts */
    public float spread = 1f;
    /** how far words lean in the free layouts */
    public float tilt = 1f;

    // ---- light
    public float glow = 1f;
    public float grain = 0.5f;
    public float vignette = 0.5f;
    /** trails, colour split and shake on impact */
    public boolean fx = true;
    /** curves and dotted arcs between words */
    public boolean links = true;

    // ---- background
    /** -1 = by mood, else a Backdrop id */
    public int backdrop = -1;
    public float flow = 1f;
    public float intensity = 1f;
    /** darkens the background behind the words */
    public float dim = 0f;
    /** false: colours from the cover; true: c0..c2 */
    public boolean customColors = false;
    public int c0 = 0xFFFFD9C2, c1 = 0xFFFFB38A, c2 = 0xFFFF8FA3;

    // ---- decor
    public boolean cover = true;
    public boolean vinyl = true;
    public boolean caption = false;
    /** words that do what they mean, see WordActs */
    public boolean acts = true;

    // ---- the song drives the look
    /** layout for the lines that come back; "" = the same as everywhere */
    public String chorus = "";
    /** which edition the Editorial layout prints: margin, index, paperback, oversized, monograph, proof */
    public String edition = "margin";
    /** dials that can follow the song, and what each follows (an index into SIGNALS) */
    public static final String[] DRIVEN = {"glow", "intensity", "flow", "dim", "vignette", "grain"};
    public static final String[] SIGNALS = {"", "beat", "word", "voice", "chorus", "song"};
    public final int[] drive = new int[DRIVEN.length];

    // ------------------------------------------------------------------ tables the UI is built from

    /** A numeric control. */
    public static final class Knob {
        public final String key, label, note;
        public final float min, max, def;
        /** group: "type", "motion", "light", "background" */
        public final String group;

        Knob(String group, String key, String label, String note, float min, float max, float def) {
            this.group = group;
            this.key = key;
            this.label = label;
            this.note = note;
            this.min = min;
            this.max = max;
            this.def = def;
        }
    }

    public static final Knob[] KNOBS = {
            new Knob("type", "typeScale", "Size", "Relative to the screen", 0.6f, 1.6f, 1f),
            new Knob("type", "spacing", "Word spacing", "Relative to the typeface's own space", 0.6f, 2f, 1f),
            new Knob("motion", "motion", "Motion", "How hard words arrive and leave", 0f, 1.6f, 1f),
            new Knob("motion", "sing", "Singing", "Lift, swell and glow while a word is sung", 0f, 1.6f, 1f),
            new Knob("motion", "beat", "Beat", "How strongly the stage answers the beat", 0f, 1.6f, 1f),
            new Knob("motion", "camera", "Camera", "Travel, tilt and punch", 0f, 1.6f, 1f),
            new Knob("motion", "spread", "Spread", "Distance between words in free layouts", 0.5f, 1.6f, 1f),
            new Knob("motion", "tilt", "Tilt", "How far words lean in free layouts", 0f, 2f, 1f),
            new Knob("light", "glow", "Glow", "Light around the accent word", 0f, 2f, 1f),
            new Knob("light", "grain", "Grain", "Film noise over the picture", 0f, 1f, 0.5f),
            new Knob("light", "vignette", "Vignette", "Darker edges", 0f, 1f, 0.5f),
            new Knob("background", "flow", "Flow", "How fast the background moves", 0f, 2f, 1f),
            new Knob("background", "intensity", "Colour", "How strong the colour is", 0.3f, 1.6f, 1f),
            new Knob("background", "dim", "Dim", "Darken the background behind the words", 0f, 0.8f, 0f),
    };

    /** Font ids: auto, then {id, label, display face, text face}. */
    public static final String[][] FONTS = {
            {"auto", "By mood", null, null},
            {"anton", "Anton", "fonts/Anton-Regular.ttf", "fonts/Khand-Bold.ttf"},
            {"archivo", "Archivo Black", "fonts/ArchivoBlack-Regular.ttf", "fonts/Khand-Medium.ttf"},
            {"rozha", "Rozha One", "fonts/RozhaOne-Regular.ttf", "fonts/Mukta-Regular.ttf"},
            {"dmserif", "DM Serif", "fonts/DMSerifDisplay-Regular.ttf", "fonts/InstrumentSerif-Italic.ttf"},
            {"instrument", "Instrument", "fonts/InstrumentSerif-Regular.ttf", "fonts/InstrumentSerif-Italic.ttf"},
            {"khand", "Khand", "fonts/Khand-Bold.ttf", "fonts/Khand-Medium.ttf"},
            {"inter", "Inter", "fonts/Inter.ttf", "fonts/Inter.ttf"},
    };

    /** Fonts the user imported, in the same shape as FONTS: {id, label, display path, text path}. */
    public static final java.util.List<String[]> CUSTOM = new java.util.ArrayList<>();

    /** The built-in faces and the imported ones, in the order the picker shows them. */
    public static java.util.List<String[]> allFonts() {
        java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
        for (String[] f : FONTS) out.add(f);
        out.addAll(CUSTOM);
        return out;
    }

    public static final String[] ENTRANCES = {"auto", "rise", "slam", "slice", "whip", "glitch", "echo"};
    public static final String[] CASES = {"auto", "asis", "upper", "lower"};

    public static Knob knob(String key) {
        for (Knob k : KNOBS) if (k.key.equals(key)) return k;
        return null;
    }

    public float num(String key) {
        switch (key) {
            case "typeScale": return typeScale;
            case "spacing": return spacing;
            case "motion": return motion;
            case "sing": return sing;
            case "beat": return beat;
            case "camera": return camera;
            case "spread": return spread;
            case "tilt": return tilt;
            case "glow": return glow;
            case "grain": return grain;
            case "vignette": return vignette;
            case "flow": return flow;
            case "intensity": return intensity;
            case "dim": return dim;
            default: return 0f;
        }
    }

    /** Sets a knob, clamped to its range; unknown keys and non-numbers are ignored. */
    public Look num(String key, float v) {
        Knob k = knob(key);
        if (k == null || Float.isNaN(v) || Float.isInfinite(v)) return this;
        float x = Math.max(k.min, Math.min(k.max, v));
        switch (key) {
            case "typeScale": typeScale = x; break;
            case "spacing": spacing = x; break;
            case "motion": motion = x; break;
            case "sing": sing = x; break;
            case "beat": beat = x; break;
            case "camera": camera = x; break;
            case "spread": spread = x; break;
            case "tilt": tilt = x; break;
            case "glow": glow = x; break;
            case "grain": grain = x; break;
            case "vignette": vignette = x; break;
            case "flow": flow = x; break;
            case "intensity": intensity = x; break;
            case "dim": dim = x; break;
            default: break;
        }
        return this;
    }

    public static final String[] FLAGS = {"fx", "links", "customColors", "cover", "vinyl", "caption", "acts"};

    public boolean flag(String key) {
        switch (key) {
            case "fx": return fx;
            case "links": return links;
            case "customColors": return customColors;
            case "cover": return cover;
            case "vinyl": return vinyl;
            case "caption": return caption;
            case "acts": return acts;
            default: return false;
        }
    }

    public Look flag(String key, boolean on) {
        switch (key) {
            case "fx": fx = on; break;
            case "links": links = on; break;
            case "customColors": customColors = on; break;
            case "cover": cover = on; break;
            case "vinyl": vinyl = on; break;
            case "caption": caption = on; break;
            case "acts": acts = on; break;
            default: break;
        }
        return this;
    }

    // ------------------------------------------------------------------ copies and comparison

    /**
     * Every field this look has, written into another one. A copy and the deck's look switching both
     * come through here, so a field added above is copied everywhere or nowhere: LookTest fails if
     * one is left out.
     */
    public void copyTo(Look to) {
        to.name = name;
        to.author = author;
        to.mode = mode;
        to.entrance = entrance;
        to.font = font;
        to.textCase = textCase;
        for (Knob k : KNOBS) to.num(k.key, num(k.key));
        for (String f : FLAGS) to.flag(f, flag(f));
        to.chorus = chorus;
        to.edition = edition;
        System.arraycopy(drive, 0, to.drive, 0, drive.length);
        to.backdrop = backdrop;
        to.c0 = c0;
        to.c1 = c1;
        to.c2 = c2;
    }

    public Look copy() {
        Look l = new Look();
        copyTo(l);
        return l;
    }

    /** Same picture and motion, whatever the two looks are called. */
    public boolean sameAs(Look o) {
        if (o == null) return false;
        if (!mode.equals(o.mode) || !entrance.equals(o.entrance) || !font.equals(o.font) || !textCase.equals(o.textCase)) return false;
        if (!chorus.equals(o.chorus) || !edition.equals(o.edition) || !java.util.Arrays.equals(drive, o.drive)) return false;
        for (Knob k : KNOBS) if (Math.abs(num(k.key) - o.num(k.key)) > 0.005f) return false;
        for (String f : FLAGS) if (flag(f) != o.flag(f)) return false;
        return backdrop == o.backdrop && (!customColors || (c0 == o.c0 && c1 == o.c1 && c2 == o.c2));
    }

    /** The mood's typography with this look's face and size on top. */
    public Vibe apply(Vibe v) {
        Vibe out = v.withTypeScale(typeScale);
        for (String[] f : allFonts()) if (f[0].equals(font) && f[2] != null) out = out.withFonts(f[2], f[3]);
        return out;
    }

    // ------------------------------------------------------------------ JSON

    public String toJson() {
        StringBuilder b = new StringBuilder("{\n");
        put(b, "lyriclife_look", VERSION);
        put(b, "name", name);
        if (!author.isEmpty()) put(b, "author", author);
        put(b, "mode", mode);
        put(b, "entrance", entrance);
        put(b, "font", font);
        put(b, "textCase", textCase);
        for (Knob k : KNOBS) put(b, k.key, Math.round(num(k.key) * 100f) / 100f);
        for (String f : FLAGS) put(b, f, flag(f));
        if (!chorus.isEmpty()) put(b, "chorus", chorus);
        if (edition != null && !edition.isEmpty() && !"margin".equals(edition)) put(b, "edition", edition);
        String follow = "";
        for (int i = 0; i < drive.length; i++) if (drive[i] > 0) follow += (follow.isEmpty() ? "" : " ") + DRIVEN[i] + ":" + SIGNALS[drive[i]];
        if (!follow.isEmpty()) put(b, "follow", follow);
        put(b, "backdrop", backdropName(backdrop));
        put(b, "colors", hex(c0) + " " + hex(c1) + " " + hex(c2));
        b.setLength(b.length() - 2);
        return b.append("\n}\n").toString();
    }

    private static void put(StringBuilder b, String k, Object v) {
        b.append("  \"").append(k).append("\": ");
        if (v instanceof String) b.append('"').append(escape((String) v)).append('"');
        else if (v instanceof Float) {
            float f = (Float) v;
            if (f == Math.rint(f)) b.append((int) f);
            else b.append(f);
        } else b.append(v);
        b.append(",\n");
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    private static String hex(int c) {
        String s = Integer.toHexString(c & 0xFFFFFF).toUpperCase(java.util.Locale.US);
        while (s.length() < 6) s = "0" + s;
        return "#" + s;
    }

    private static String backdropName(int id) {
        return id < 0 || id >= Backdrop.NAMES.length ? "auto" : Backdrop.NAMES[id].toLowerCase(java.util.Locale.US);
    }

    /**
     * Reads a look file. Returns null when the text is not a look; bad or unknown values fall
     * back to the defaults, so a file from a stranger can never put the stage in a broken state.
     */
    public static Look fromJson(String text) {
        if (text != null && text.startsWith("\uFEFF")) text = text.substring(1);       // some editors put a mark in front
        Map<String, String> m = flatJson(text);
        if (m == null || !m.containsKey("lyriclife_look")) return null;
        Look l = new Look();
        l.name = clip(m.get("name"), 40, l.name);
        l.author = clip(m.get("author"), 40, "");
        if (m.get("mode") != null && m.get("mode").matches("[a-z0-9]{2,16}")) l.mode = m.get("mode");
        l.entrance = oneOf(m.get("entrance"), ENTRANCES);
        l.textCase = oneOf(m.get("textCase"), CASES);
        String fnt = String.valueOf(m.get("font"));
        if (fnt.startsWith("user:")) l.font = fnt;
        else for (String[] f : FONTS) if (f[0].equals(fnt)) l.font = f[0];
        for (Knob k : KNOBS) {
            String v = m.get(k.key);
            if (v == null) continue;
            try {
                l.num(k.key, Float.parseFloat(v));
            } catch (NumberFormatException ignored) {
            }
        }
        for (String f : FLAGS) if (m.get(f) != null) l.flag(f, "true".equals(m.get(f)));
        if (m.get("chorus") != null && m.get("chorus").matches("[a-z0-9]{2,16}")) l.chorus = m.get("chorus");
        if (m.get("edition") != null && m.get("edition").matches("[a-z]{3,12}")) l.edition = m.get("edition");
        if (m.get("follow") != null) for (String pair : m.get("follow").split(" ")) {
            for (int i = 0; i < DRIVEN.length; i++) for (int j = 1; j < SIGNALS.length; j++) {
                if (pair.equals(DRIVEN[i] + ":" + SIGNALS[j])) l.drive[i] = j;
            }
        }
        String bd = m.get("backdrop");
        for (int i = 0; bd != null && i < Backdrop.NAMES.length; i++) if (Backdrop.NAMES[i].equalsIgnoreCase(bd)) l.backdrop = i;
        String cs = m.get("colors");
        if (cs != null) {
            String[] p = cs.trim().split("\\s+");
            if (p.length == 3) {
                l.c0 = color(p[0], l.c0);
                l.c1 = color(p[1], l.c1);
                l.c2 = color(p[2], l.c2);
            }
        }
        return l;
    }

    private static String clip(String s, int max, String def) {
        if (s == null) return def;
        String t = s.replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return def;
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String oneOf(String s, String[] all) {
        for (String a : all) if (a.equals(s)) return a;
        return all[0];
    }

    private static int color(String s, int def) {
        try {
            return s.matches("#[0-9A-Fa-f]{6}") ? (0xFF000000 | Integer.parseInt(s.substring(1), 16)) : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** A flat JSON object as strings; null when the text is not one. No nesting: looks do not need it. */
    static Map<String, String> flatJson(String s) {
        if (s == null || s.length() > 20000) return null;
        Map<String, String> out = new LinkedHashMap<>();
        int i = skip(s, 0);
        if (i >= s.length() || s.charAt(i) != '{') return null;
        i = skip(s, i + 1);
        while (i < s.length() && s.charAt(i) != '}') {
            if (s.charAt(i) != '"') return null;
            int[] end = new int[1];
            String key = str(s, i, end);
            if (key == null) return null;
            i = skip(s, end[0]);
            if (i >= s.length() || s.charAt(i) != ':') return null;
            i = skip(s, i + 1);
            if (i >= s.length()) return null;
            String val;
            if (s.charAt(i) == '"') {
                val = str(s, i, end);
                if (val == null) return null;
                i = end[0];
            } else {
                int j = i;
                while (j < s.length() && ",}\n\r\t ".indexOf(s.charAt(j)) < 0) j++;
                val = s.substring(i, j);
                if (val.isEmpty() || val.indexOf('{') >= 0 || val.indexOf('[') >= 0) return null;
                i = j;
            }
            out.put(key, val);
            i = skip(s, i);
            if (i < s.length() && s.charAt(i) == ',') i = skip(s, i + 1);
            else if (i < s.length() && s.charAt(i) != '}') return null;
        }
        return i < s.length() ? out : null;
    }

    private static int skip(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static String str(String s, int i, int[] end) {
        StringBuilder b = new StringBuilder();
        for (int k = i + 1; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '"') {
                end[0] = k + 1;
                return b.toString();
            }
            if (c == '\\' && k + 1 < s.length()) {
                char n = s.charAt(++k);
                if (n == 'n') b.append('\n');
                else if (n == 't') b.append('\t');
                else if (n == 'u' && k + 4 < s.length()) {
                    try {
                        b.append((char) Integer.parseInt(s.substring(k + 1, k + 5), 16));
                    } catch (NumberFormatException e) {
                        return null;
                    }
                    k += 4;
                } else b.append(n);
            } else b.append(c);
        }
        return null;
    }

    // ------------------------------------------------------------------ built-in looks

    /** The looks that ship with the app; each one should be recognisable from a single frame. */
    public static List<Look> builtIns() {
        List<Look> l = new ArrayList<>();
        l.add(make("Director", "auto", -1));
        Look a = make("Billboard", "impact", Backdrop.FLAT);
        a.entrance = "slam";
        a.cover = false;
        a.vinyl = false;
        a.links = false;
        a.grain = 0.2f;
        a.vignette = 0f;
        a.motion = 1.25f;
        l.add(a);
        Look b = make("Slow Cinema", "cinema", Backdrop.ART);
        b.font = "instrument";
        b.motion = 0.6f;
        b.beat = 0.3f;
        b.flow = 0.5f;
        b.grain = 0.8f;
        b.vignette = 0.9f;
        b.dim = 0.25f;
        b.vinyl = false;
        b.cover = false;
        l.add(b);
        Look c = make("Magazine", "poster", Backdrop.FLAT);
        c.font = "dmserif";
        c.beat = 0.5f;
        c.grain = 0.35f;
        c.vignette = 0f;
        c.cover = false;
        c.vinyl = false;
        l.add(c);
        Look d = make("Sing Along", "sing", Backdrop.ART);
        d.dim = 0.2f;
        d.sing = 1.2f;
        d.cover = false;
        d.vinyl = false;
        d.fx = false;
        l.add(d);
        Look e = make("Orbit", "scatter", Backdrop.LIQUID);
        e.spread = 1.3f;
        e.tilt = 1.4f;
        e.camera = 1.3f;
        e.glow = 1.4f;
        l.add(e);
        Look f = make("Broken Signal", "impact", Backdrop.LINES);
        f.entrance = "glitch";
        f.motion = 1.4f;
        f.beat = 1.4f;
        f.grain = 1f;
        f.cover = false;
        f.vinyl = false;
        f.links = false;
        l.add(f);
        Look g = make("Group Chat", "message", -1);
        l.add(g);
        return l;
    }

    /** A random look that still has a point of view: one strong idea, everything else near normal. */
    public static Look surprise(java.util.Random r) {
        String[] modes = {"poster", "impact", "cinema", "solo", "drift", "scatter", "depth", "sing", "auto", "stairs", "wave", "spine"};
        int[] grounds = {-1, Backdrop.LIQUID, Backdrop.LINES, Backdrop.INK, Backdrop.ART, Backdrop.FLAT, Backdrop.MESH};
        String[][] names = {{"Velvet", "Paper", "Midnight", "Static", "Golden", "Loose", "Heavy", "Slow", "Electric", "Salt"},
                {"Parade", "Letter", "Signal", "Tide", "Room", "Engine", "Sunday", "Orbit", "Echo", "Ribbon"}};
        Look l = make(names[0][r.nextInt(10)] + " " + names[1][r.nextInt(10)], modes[r.nextInt(modes.length)], grounds[r.nextInt(grounds.length)]);
        l.author = "";
        if (r.nextInt(3) > 0) l.font = FONTS[r.nextInt(FONTS.length)][0];
        if (r.nextInt(2) == 0) l.entrance = ENTRANCES[r.nextInt(ENTRANCES.length)];
        if (r.nextInt(3) == 0) l.textCase = CASES[r.nextInt(CASES.length)];
        for (Knob k : KNOBS) {
            if (k.key.equals("typeScale") || k.key.equals("dim")) continue;
            float reach = r.nextInt(4) == 0 ? 0.9f : 0.3f;
            l.num(k.key, k.def + (r.nextFloat() - 0.5f) * (k.max - k.min) * reach);
        }
        if (r.nextInt(3) == 0) l.drive[r.nextInt(3)] = 1 + r.nextInt(4);
        if (r.nextInt(4) == 0) l.chorus = "impact";
        l.vinyl = r.nextInt(3) == 0;
        l.cover = r.nextBoolean();
        l.links = r.nextInt(3) > 0;
        return l;
    }

    private static Look make(String name, String mode, int backdrop) {
        Look l = new Look();
        l.name = name;
        l.author = "LyricLife";
        l.mode = mode;
        l.backdrop = backdrop;
        return l;
    }
}
