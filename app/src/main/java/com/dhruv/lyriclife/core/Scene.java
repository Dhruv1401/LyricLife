package com.dhruv.lyriclife.core;

/**
 * Picks the typography style for one lyric line, seeded by song + line text so repeated lines
 * (the chorus) look the same.
 *
 * Two auto pickers live here:
 *  - choose():    the v2 auto (drift / angle / graph / solo) — kept for the "Auto v2" mode
 *  - chooseV3():  the v3 auto, used on the infinite canvas (drift / angle / scatter / solo),
 *                 weighted by the song's vibe: slow sad songs drift, fast songs scatter and tilt
 */
public final class Scene {
    public static final String DRIFT = "drift";
    public static final String ANGLE = "angle";
    public static final String SCATTER = "scatter";
    public static final String POSTER = "poster";
    public static final String DEPTH = "depth";
    public static final String IMPACT = "impact";
    public static final String SLICE = "slice";
    public static final String GLITCH = "glitch";
    public static final String ECHO = "echo";
    public static final String CINEMA = "cinema";
    public static final String WHIP = "whip";
    public static final String MESSAGE = "message";
    public static final String GRAPH = "graph";
    public static final String SOLO = "solo";
    public static final String STAIRS = "stairs";
    public static final String WAVE = "wave";
    public static final String SPINE = "spine";
    /** The readable one: whole lines, lit word by word as they are sung. See {@link SingRun}. */
    public static final String SING = "sing";
    /** The printed page: one line large in serif, its neighbours small above and below. See {@link EditorialRun}. */
    public static final String EDITORIAL = "editorial";

    /** The v3 single styles, in the order the settings list shows them. */
    public static final String[] ALL = {SING, DRIFT, ANGLE, SCATTER, POSTER, DEPTH, IMPACT, SLICE, GLITCH, ECHO, CINEMA, WHIP,
            MESSAGE, GRAPH, SOLO, STAIRS, WAVE, SPINE};

    /** Styles that draw no link curves (their words are set as blocks or stacks). */
    public static boolean linkless(String style) {
        return POSTER.equals(style) || IMPACT.equals(style) || SLICE.equals(style) || GLITCH.equals(style)
                || ECHO.equals(style) || CINEMA.equals(style) || WHIP.equals(style) || MESSAGE.equals(style)
                || SING.equals(style)
                || STAIRS.equals(style) || WAVE.equals(style) || SPINE.equals(style);
    }

    public final String template;

    public Scene(String template) {
        this.template = template;
    }

    public static String displayName(String id) {
        if ("auto".equals(id)) return "Auto";
        if (DRIFT.equals(id)) return "Drift";
        if (ANGLE.equals(id)) return "Angle";
        if (SCATTER.equals(id)) return "Scatter";
        if (POSTER.equals(id)) return "Poster";
        if (DEPTH.equals(id)) return "Depth";
        if (STAIRS.equals(id)) return "Stairs";
        if (WAVE.equals(id)) return "Wave";
        if (SPINE.equals(id)) return "Spine";
        if (IMPACT.equals(id)) return "Impact";
        if (SLICE.equals(id)) return "Slice";
        if (GLITCH.equals(id)) return "Glitch";
        if (ECHO.equals(id)) return "Echo";
        if (CINEMA.equals(id)) return "Cinema";
        if (WHIP.equals(id)) return "Whip";
        if (MESSAGE.equals(id)) return "Message";
        if (GRAPH.equals(id)) return "Graph";
        if (SOLO.equals(id)) return "Solo";
        if (SING.equals(id)) return "Sing";
        if (EDITORIAL.equals(id)) return "Editorial";
        if ("auto2".equals(id)) return "Auto v2";
        if ("auto1".equals(id)) return "Auto v1";
        return id;
    }

    private static String pick(Rng r, Object... pairs) {
        float total = 0f;
        for (int i = 1; i < pairs.length; i += 2) total += ((Number) pairs[i]).floatValue();
        float x = r.next() * total;
        for (int i = 0; i < pairs.length; i += 2) {
            x -= ((Number) pairs[i + 1]).floatValue();
            if (x <= 0) return (String) pairs[i];
        }
        return (String) pairs[0];
    }

    /** v2 auto: drift, angle, graph, solo. Unchanged, so "Auto v2" behaves exactly as before. */
    public static Scene choose(LyricLine line, int songSeed, String forced) {
        Rng r = new Rng(songSeed ^ LyricParser.hash(line.text));
        int n = line.words.length;
        float wps = n / Math.max(0.5f, line.end - line.start);
        boolean chorus = line.repeats >= 3;
        boolean energetic = wps > 2.4f;

        String t;
        if (forced != null && !"auto".equals(forced)) t = forced;
        else if (n <= 2) t = pick(r, SOLO, 3f, DRIFT, 2f, ANGLE, 1f);
        else if (n >= 9 || wps > 3.6f) t = pick(r, GRAPH, 3f, DRIFT, 2f);
        else if (chorus && n <= 7) t = pick(r, ANGLE, 2f, DRIFT, 2f, GRAPH, 1f);
        else t = pick(r, DRIFT, 4f, ANGLE, 2.5f, GRAPH, n >= 6 ? 1.6f : 0.7f, SOLO, 0.4f,
                ANGLE, energetic ? 1f : 0f);
        return new Scene(t);
    }

    /**
     * v3 auto (infinite canvas): drift / angle / scatter / solo, weighted by the song's vibe.
     * A calm song mostly drifts; a hype song scatters and tilts.
     */
    public static Scene chooseV3(LyricLine line, int songSeed, Vibe vibe) {
        Rng r = new Rng(songSeed ^ LyricParser.hash(line.text) ^ 0x5bd1e995);
        int n = line.words.length;
        float wps = n / Math.max(0.5f, line.end - line.start);
        boolean chorus = line.repeats >= 3;
        float e = vibe == null ? 0.6f : vibe.energy;

        // Message is never chosen automatically: it is a deliberate look, picked by hand
        if (n <= 2) return new Scene(pick(r, SOLO, 2.5f, DRIFT, 2f, SCATTER, 0.6f + e));
        if (chorus && n <= 7) return new Scene(pick(r, ANGLE, 2f + 2f * e, DRIFT, 2f, SCATTER, 1.5f * e));
        // Poster joins the rotation on chorus-sized lines; Depth stays a deliberate choice.
        // The AMV styles are weighted by the vibe: hype gets Impact/Slice/Glitch/Whip, slow songs Cinema/Echo.
        return new Scene(pick(r,
                DRIFT, 3.0f - 1.4f * e,
                ANGLE, 1.2f + 1.2f * e,
                SCATTER, 0.4f + 2.6f * e,
                POSTER, 0.4f + (chorus ? 0.8f : 0.2f),
                IMPACT, e > 0.55f ? 1.5f * e : 0.25f,
                SLICE, e > 0.5f ? 1.3f * e : 0f,
                GLITCH, e > 0.72f ? 1.2f : 0f,
                ECHO, chorus ? 1.3f : 0.25f,
                CINEMA, (1f - e) * 1.5f + 0.3f,
                WHIP, wps > 2.4f ? 1.1f : 0.12f,
                SOLO, 0.25f,
                ANGLE, wps > 2.6f ? 1.0f : 0f));
    }
}
