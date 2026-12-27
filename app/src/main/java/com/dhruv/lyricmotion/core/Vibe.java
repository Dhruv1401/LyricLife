package com.dhruv.lyricmotion.core;

/**
 * The mood of a song, read from its lyrics, its pace and its artwork, and turned into a type
 * system: which fonts to set it in, how much motion energy to give it, how vivid the accent is,
 * how fast the surface flows. A slow sad song gets a serif that fades in; a hype song gets
 * condensed caps that slam.
 *
 * Vibes: SAD, CALM, WARM, BOLD, HYPE. Fonts are bundled OFL faces in assets/fonts.
 */
public final class Vibe {
    public static final int SAD = 0, CALM = 1, WARM = 2, BOLD = 3, HYPE = 4;
    public static final String[] NAMES = {"melancholy", "calm", "warm", "bold", "hype"};

    private static final String[][] FONTS_LATIN = {
            {"fonts/InstrumentSerif-Regular.ttf", "fonts/InstrumentSerif-Italic.ttf"}, // SAD
            {"fonts/DMSerifDisplay-Regular.ttf", "fonts/InstrumentSerif-Italic.ttf"},  // CALM
            {"fonts/RozhaOne-Regular.ttf", "fonts/Mukta-Regular.ttf"},                // WARM
            {"fonts/ArchivoBlack-Regular.ttf", "fonts/Khand-Medium.ttf"},             // BOLD
            {"fonts/Anton-Regular.ttf", "fonts/Khand-Bold.ttf"},                      // HYPE
    };
    private static final String[][] FONTS_DEVANAGARI = {
            {"fonts/TiroDevanagariHindi-Regular.ttf", "fonts/TiroDevanagariHindi-Regular.ttf"},
            {"fonts/TiroDevanagariHindi-Regular.ttf", "fonts/Mukta-Regular.ttf"},
            {"fonts/RozhaOne-Regular.ttf", "fonts/Mukta-Regular.ttf"},
            {"fonts/Khand-Bold.ttf", "fonts/Mukta-Bold.ttf"},
            {"fonts/Khand-Bold.ttf", "fonts/Khand-Medium.ttf"},
    };

    // per kind: energy, accentLum, accentSat, trails, flowSpeed, flowDepth, cardTilt
    private static final float[][] PROFILE = {
            {0.22f, 0.74f, 0.62f, 0f, 0.55f, 0.85f, 0.6f},  // SAD
            {0.36f, 0.76f, 0.70f, 1f, 0.70f, 0.90f, 0.8f},  // CALM
            {0.60f, 0.76f, 0.86f, 1f, 0.90f, 1.00f, 1.0f},  // WARM
            {0.82f, 0.76f, 0.95f, 1f, 1.05f, 1.05f, 1.1f},  // BOLD
            {1.00f, 0.78f, 0.98f, 1f, 1.22f, 1.10f, 1.2f},  // HYPE
    };

    public final int kind;
    public final String name;
    public final String displayFont;   // asset path, or null = system black
    public final String textFont;
    public final float energy;         // 0..1: spring speed, travel, zoom, skew, typing
    public final float accentLum, accentSat;
    public final boolean trails;
    public final boolean randomHighlights; // the v2 look: a few random words per line in colour
    public final float flowSpeed, flowDepth, cardTilt;
    /** beats per minute the motion is paced to (0 = unknown) */
    public final float bpm;
    /** overall type size multiplier (settings slider): 0.6 .. 1.3 */
    public final float typeScale;
    /** entrance damping: 1 = critically damped (no overshoot), < 1 = springs past and settles back */
    public final float zeta;
    /** letter-spacing animation on entrance, in em: + wide-to-tight, - tight-to-pop */
    public final float track;
    /** how much bigger the hero word is than the anchor size */
    public final float heroBoost;
    /** how fast the supporting words step down from the anchor */
    public final float sizeDecay;
    /** chance that a line's hero word is set hollow (outline only) */
    public final float heroOutline;

    private Vibe(int kind, String name, String displayFont, String textFont, float energy, float accentLum,
                 float accentSat, boolean trails, boolean randomHighlights, float flowSpeed, float flowDepth, float cardTilt,
                 float bpm, float typeScale, float zeta, float track, float heroBoost, float sizeDecay, float heroOutline) {
        this.kind = kind;
        this.name = name;
        this.displayFont = displayFont;
        this.textFont = textFont;
        this.energy = energy;
        this.accentLum = accentLum;
        this.accentSat = accentSat;
        this.trails = trails;
        this.randomHighlights = randomHighlights;
        this.flowSpeed = flowSpeed;
        this.flowDepth = flowDepth;
        this.cardTilt = cardTilt;
        this.bpm = bpm;
        this.typeScale = typeScale;
        this.zeta = zeta;
        this.track = track;
        this.heroBoost = heroBoost;
        this.sizeDecay = sizeDecay;
        this.heroOutline = heroOutline;
    }

    /** The v2 look, kept exactly for the "Auto v2" mode: system black type, random accents, full energy. */
    public static final Vibe V2 = new Vibe(-1, "v2", null, null, 1f, 0.74f, 0.92f, true, true, 1f, 1f, 1f, 0f, 1f, 1f, 0f, 1f, 0.56f, 0f);

    public static Vibe of(int kind) {
        return of(kind, false);
    }

    public static Vibe of(int kind, boolean devanagari) {
        int k = Math.max(0, Math.min(4, kind));
        String[][] f = devanagari ? FONTS_DEVANAGARI : FONTS_LATIN;
        float[] p = PROFILE[k];
        // easing personality: Bold/Hype spring past their mark and tighten from a tight start;
        // Melancholy/Calm settle with no overshoot and open from wide tracking
        float zeta = (k == BOLD || k == HYPE) ? 0.62f : (k == WARM ? 0.86f : 1f);
        float track = (k == SAD || k == CALM) ? 0.11f : (k == WARM ? 0.05f : (k == BOLD ? -0.05f : -0.075f));
        float heroBoost = (k == BOLD || k == HYPE) ? 1.16f : 1.10f;
        float decay = (k == SAD || k == CALM) ? 0.60f : (k == WARM ? 0.64f : 0.68f);
        float outline = (k == SAD || k == CALM) ? 0f : (k == WARM ? 0.25f : 0.40f);
        return new Vibe(k, NAMES[k], f[k][0], f[k][1], p[0], p[1], p[2], p[3] > 0.5f, false, p[4], p[5], p[6], 0f, 1f,
                zeta, track, heroBoost, decay, outline);
    }

    /** A copy of this vibe set in other faces (asset paths). */
    public Vibe withFonts(String display, String text) {
        return new Vibe(kind, name, display, text, energy, accentLum, accentSat, trails, randomHighlights,
                flowSpeed, flowDepth, cardTilt, bpm, typeScale, zeta, track, heroBoost, sizeDecay, heroOutline);
    }

    /** A copy of this vibe with the overall type size scaled (settings slider). */
    public Vibe withTypeScale(float scale) {
        float ts = Math.max(0.55f, Math.min(1.6f, scale));
        if (Math.abs(ts - typeScale) < 0.001f) return this;
        return new Vibe(kind, name, displayFont, textFont, energy, accentLum, accentSat, trails, randomHighlights,
                flowSpeed, flowDepth, cardTilt, bpm, ts, zeta, track, heroBoost, sizeDecay, heroOutline);
    }

    /**
     * A copy of this vibe paced to a tempo. The beat pulls the motion energy up or down: a
     * 150 BPM track pushes even a warm song toward hype, a 70 BPM ballad calms a bold one.
     *
     * @param bpm beats per minute (0 = keep the vibe's own energy)
     */
    public Vibe withBpm(float bpm) {
        if (bpm <= 0f) return this;
        float beat = Math.max(0f, Math.min(1f, (bpm - 68f) / 96f));
        float energy2 = Math.max(0.15f, Math.min(1f, 0.58f * energy + 0.42f * beat));
        float flow2 = flowSpeed * (0.72f + 0.50f * beat);
        return new Vibe(kind, name, displayFont, textFont, energy2, accentLum, accentSat, trails, randomHighlights,
                flow2, flowDepth, cardTilt, bpm, typeScale, zeta, track, heroBoost, sizeDecay, heroOutline);
    }

    /** Would the stage look the same with either? */
    public boolean same(Vibe v) {
        return v != null && kind == v.kind && energy == v.energy && typeScale == v.typeScale && bpm == v.bpm && track == v.track && zeta == v.zeta
                && randomHighlights == v.randomHighlights && flowSpeed == v.flowSpeed && accentLum == v.accentLum && accentSat == v.accentSat
                && String.valueOf(displayFont).equals(String.valueOf(v.displayFont)) && String.valueOf(textFont).equals(String.valueOf(v.textFont));
    }

    // ------------------------------------------------------------------ detection

    private static final String[] SAD_WORDS = {
            "sad", "cry", "crying", "tears", "tear", "alone", "lonely", "broken", "miss", "missing", "gone",
            "lost", "hurt", "pain", "goodbye", "without", "empty", "cold", "rain", "silence", "memories",
            "sorry", "regret", "wounds", "scars", "fade", "fading", "numb", "hollow", "ghost", "wish", "was",
            "tanha", "tanhai", "akela", "akeli", "juda", "judai", "yaad", "yaadein", "ansu", "aansu", "dukhi",
            "dard", "toota", "tuta", "bikhra", "adhura", "adhuri", "intezaar", "bewafa", "kho", "khoya",
            "rona", "rota", "roti", "bichhad", "tadap", "zakhm", "khamosh", "saza", "dhoka"
    };
    private static final String[] CALM_WORDS = {
            "slow", "quiet", "soft", "breathe", "breeze", "ocean", "river", "moon", "stars", "sky", "float",
            "drift", "peace", "still", "gentle", "sleep", "dream", "dreaming", "morning", "light", "sunrise",
            "chain", "saans", "sukoon", "shanti", "nadi", "chand", "tara", "tare", "hawa", "dheere", "aaram",
            "neend", "khwab", "sapna", "sapne", "subah", "roshni"
    };
    private static final String[] WARM_WORDS = {
            "love", "heart", "baby", "sweet", "smile", "forever", "together", "home", "darling", "honey",
            "kiss", "hold", "close", "mine", "yours", "always", "sunshine", "beautiful", "lovely",
            "pyar", "pyaar", "ishq", "mohabbat", "jaan", "sanam", "sajna", "sajni", "khushi", "hasna",
            "hasi", "muskura", "dhadkan", "dil", "zindagi", "bahaar", "mehka", "chahat", "dilbar", "jaana"
    };
    private static final String[] BOLD_WORDS = {
            "fire", "fight", "war", "king", "crown", "rise", "stand", "power", "strong", "win", "winner",
            "blood", "steel", "burn", "thunder", "storm", "legends", "legend", "champion", "boss", "hustle",
            "grind", "money", "street", "game", "enemy", "enemies", "rebel", "roar", "savage", "beast",
            "jung", "jeet", "fateh", "taqat", "sher", "baadshah", "badshah", "raja", "khoon", "toofan",
            "aag", "dhamaka", "josh", "garv", "vijay"
    };
    private static final String[] HYPE_WORDS = {
            "run", "jump", "shout", "louder", "tonight", "party", "wild", "crazy", "dance", "move", "fast",
            "go", "now", "hey", "yeah", "woo", "oh", "naacho", "naach", "uchal", "bhag", "daud", "shor",
            "pataka", "blast", "full", "energy", "masti", "dhamaal", "dhoom", "chal", "ud", "udta", "speed"
    };

    private static float hits(String text, String[] words) {
        float n = 0f;
        for (String w : words) {
            int from = 0;
            while (true) {
                int i = text.indexOf(w, from);
                if (i < 0) break;
                boolean startOk = i == 0 || !Character.isLetter(text.charAt(i - 1));
                int end = i + w.length();
                boolean endOk = end >= text.length() || !Character.isLetter(text.charAt(end));
                if (startOk && endOk) n += 1f;
                from = end;
            }
        }
        return n;
    }

    /**
     * Read the vibe of a song.
     *
     * @param lines   the timed lyrics (may be empty)
     * @param avgWps  average sung words per second (0 if unknown)
     * @param pal     the album palette
     * @param genre   genre tag from the player, or null
     */
    public static Vibe of(LyricLine[] lines, float avgWps, Palette pal, String genre, String title, String artist) {
        StringBuilder sb = new StringBuilder();
        int nLines = 0, devLines = 0;
        if (lines != null) {
            for (LyricLine l : lines) {
                sb.append(' ').append(l.text.toLowerCase(java.util.Locale.ROOT));
                nLines++;
                if ("hi".equals(l.lang)) devLines++;
            }
        }
        String text = sb.toString();
        String head = ((title == null ? "" : title) + " " + (artist == null ? "" : artist)).toLowerCase(java.util.Locale.ROOT);
        String g = genre == null ? "" : genre.toLowerCase(java.util.Locale.ROOT);
        boolean devanagari = nLines > 0 && devLines * 2 >= nLines;

        float[] score = new float[5];
        // words (a hit in the title/artist counts double)
        score[SAD] += hits(text, SAD_WORDS) + 2f * hits(head, SAD_WORDS);
        score[CALM] += hits(text, CALM_WORDS) + 2f * hits(head, CALM_WORDS);
        score[WARM] += hits(text, WARM_WORDS) + 2f * hits(head, WARM_WORDS);
        score[BOLD] += hits(text, BOLD_WORDS) + 2f * hits(head, BOLD_WORDS);
        score[HYPE] += hits(text, HYPE_WORDS) + 2f * hits(head, HYPE_WORDS);

        // pace
        if (avgWps > 0f) {
            if (avgWps >= 3.2f) { score[HYPE] += 4f; score[BOLD] += 1.5f; }
            else if (avgWps >= 2.3f) { score[WARM] += 1.5f; score[HYPE] += 1.5f; score[BOLD] += 1f; }
            else if (avgWps >= 1.5f) { score[CALM] += 1.5f; score[WARM] += 1f; }
            else { score[SAD] += 2.5f; score[CALM] += 1.5f; }
        }

        // genre tag from the player
        if (g.contains("sad") || g.contains("acoustic") || g.contains("ballad") || g.contains("slow") || g.contains("ghazal")) score[SAD] += 3f;
        if (g.contains("classical") || g.contains("ambient") || g.contains("lofi") || g.contains("lo-fi") || g.contains("instrumental")) score[CALM] += 3f;
        if (g.contains("romantic") || g.contains("love") || g.contains("pop") || g.contains("bollywood")) score[WARM] += 2f;
        if (g.contains("rock") || g.contains("hip") || g.contains("rap") || g.contains("metal") || g.contains("punk")) score[BOLD] += 3f;
        if (g.contains("edm") || g.contains("dance") || g.contains("house") || g.contains("party") || g.contains("electro") || g.contains("techno")) score[HYPE] += 3f;

        // palette: a grey, dark cover leans melancholy; a vivid one leans warm or bold
        if (pal != null) {
            float sat = 0f, lum = 0f;
            for (int a : pal.accents) {
                float[] hsl = Palette.toHsl(a & 0xFFFFFF);
                sat += hsl[1];
                lum += hsl[2];
            }
            sat /= 3f;
            lum /= 3f;
            if (sat < 0.5f) { score[SAD] += 1f; score[CALM] += 1f; }
            if (lum > 0.66f) { score[WARM] += 0.8f; score[HYPE] += 0.5f; }
        }

        int best = CALM;
        for (int k = 0; k < 5; k++) if (score[k] > score[best]) best = k;
        return of(best, devanagari);
    }

    /** Words per second sung, from the timed lines (0 when unknown). */
    public static float avgWps(LyricLine[] lines) {
        if (lines == null || lines.length == 0) return 0f;
        float words = 0f, secs = 0f;
        for (LyricLine l : lines) {
            words += l.words.length;
            secs += Math.max(0.5f, l.end - l.start);
        }
        return secs > 0f ? words / secs : 0f;
    }
}
