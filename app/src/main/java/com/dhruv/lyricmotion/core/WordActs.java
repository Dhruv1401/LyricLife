package com.dhruv.lyricmotion.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Some words do what they mean while they are sung: "fall" falls, "slow" stretches, "dil" beats.
 * It stays a surprise because it is rare: at most one word in a line and one line in three, never
 * the same act twice running, and never after a "don't".
 *
 * {@link #mark} reads the song once; {@link #apply} is a pure function of song time.
 */
public final class WordActs {
    static final int NONE = 0, FALL = 1, RISE = 2, SHAKE = 3, GROW = 4, SHRINK = 5, SPREAD = 6, TURN = 7, BURN = 8, WAVE = 9, HEART = 10;

    /** Lines between two acts. */
    static final int REST = 3;

    /** A trailing * also takes longer forms: fall* is fall, falls, falling. */
    private static final String[] WORDS = {
            null,
            "fall* fell drop* down sink* drown* tumbl* collaps* gir* gira* girta doob* cae* caer caigo cair tomb* fallen",
            "rise* rising fly* flew climb* higher high sky heaven* lift* wing* float* udd* udta udja aasman asmaan falak vuel* cielo voar voa* c\u00e9u ciel vol* \u0909\u0921\u093c* \u0906\u0938\u092e\u093e\u0928",
            "shak* break* broke* shatter* thunder* trembl* crash* scream* crazy tut* toot* toofan pagal romper roto temblar quebr* bris* \u091f\u0942\u091f* \u092a\u093e\u0917\u0932",
            "loud* big* huge grow* strong* power* forever everything world bada zor duniya grande fuerte mundo forte monde",
            "quiet* whisper* small* little silent* silence hush tiny chup* khamosh* dheere silencio callad* baixinho doucement",
            "slow* far away alone lonely lonesome long* space* wide apart tanha akel* door judaa juda sol* lejos sozinh* longe seul* loin \u0924\u0928\u094d\u0939\u093e \u0905\u0915\u0947\u0932* \u0926\u0942\u0930",
            "turn* spin* around round roll* circle* twist* dizzy ghum* ghoom* gol gira* vuelta* rodar tourn* \u0918\u0942\u092e*",
            "burn* fire* flame* glow* shin* light* sun* star* spark* bright* aag jal* roshni chamak* sitar* taare suraj fuego luz sol estrell* fogo feu soleil lumi* \u0906\u0917 \u091c\u0932*",
            "wave* sea ocean* river* water* rain* swim* danc* tide* lehr* samundar dariya baarish* barish* naach* nach* mar lluvia bail* chuva dan* mer pluie \u092c\u093e\u0930\u093f\u0936 \u0928\u093e\u091a*",
            "heart* beat* dil dhadk* dhadak* coraz* cora\u00e7* c\u0153ur coeur \u0926\u093f\u0932 \u0927\u0921\u093c\u0915*"};

    private static final String NOT = " not no never dont don't won't wont can't cant without stop nahi nahin na mat bina no nunca sin sem n\u00e3o nao pas jamais \u0928 \u0928\u0939\u0940\u0902 \u092e\u0924 ";

    private static final Map<String, Integer> EXACT = new HashMap<>(), STEM = new HashMap<>();

    static {
        for (int a = 1; a < WORDS.length; a++) for (String w : WORDS[a].split(" ")) {
            if (w.endsWith("*")) {
                String s = w.substring(0, w.length() - 1);
                if (!STEM.containsKey(s)) STEM.put(s, a);
            } else if (!EXACT.containsKey(w)) EXACT.put(w, a);
        }
    }

    private WordActs() {
    }

    static String bare(String word) {
        return word.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("^[^\\p{L}\\p{M}]+|[^\\p{L}\\p{M}]+$", "");
    }

    /** What a word would do on its own, or NONE. */
    static int of(String word) {
        String w = bare(word);
        Integer a = EXACT.get(w);
        if (a != null) return a;
        // the ending may be an inflection, not half of another word: "starve" is no star
        for (int n = w.length(); n >= 2 && w.length() - n <= 4; n--) {
            a = STEM.get(w.substring(0, n));
            if (a != null && ending(w.substring(n))) return a;
        }
        return NONE;
    }

    private static boolean ending(String e) {
        if (e.isEmpty() || e.charAt(0) > 0x0900 && e.charAt(0) < 0x0980) return true;
        return " s es ed d en n ing in' in er est ly y a e i o ti ta te na ne ni ar as an ia is\u00f3n \u00f3n \u00f5es \u00e3o es ur ons ent \u00e9 \u00e9e aa ein iyan ke kar kan nein ".contains(" " + e + " ");
    }

    /** Chooses the words of a song that act. Safe to call again on the same lines. */
    public static void mark(LyricLine[] lines) {
        int rested = REST, last = NONE;
        for (LyricLine l : lines) {
            for (LyricWord w : l.words) w.act = NONE;
            rested++;
            if (rested <= REST || l.backing) continue;
            for (int i = l.words.length - 1; i >= 0; i--) {
                int a = of(l.words[i].text);
                if (a == NONE || a == last || l.words[i].end - l.words[i].start < 0.16f) continue;
                boolean negated = false;
                for (int j = Math.max(0, i - 2); j < i; j++) negated |= NOT.contains(" " + bare(l.words[j].text) + " ");
                if (negated) continue;
                l.words[i].act = a;
                last = a;
                rested = 0;
                break;
            }
        }
    }

    /** Adds the act of letter b at song time t. Stays within the space Performance measured. */
    static void apply(StageLayout.Box b, float t, StageLayout.Pose p, float amount) {
        float since = t - b.wordStart;
        if (b.act == NONE || since <= 0f || b.letterCount == 0) return;
        float dur = Math.max(0.45f, b.wordEnd - b.wordStart);
        float gone = 1f - Performance.smooth((since - dur - 0.35f) / 0.45f);
        if (gone <= 0f) return;
        float in = Performance.smooth(since / Math.min(0.5f, dur));
        float k = Math.min(1.2f, amount) * in * gone, em = b.size, o = b.order;
        float lx = 0f, ly = 0f, grow = 0f;
        switch (b.act) {
            case FALL: {
                float x = Performance.smooth((since - 0.10f - 0.18f * o) / 0.32f) * k;
                ly = 0.15f * em * x;
                p.rotDeg += (o < 0.5f ? -1f : 1f) * (5f + 9f * o) * x;
                break;
            }
            case RISE:
                ly = -Math.min(0.17f * em, 0.05f * em + 2f * b.lift) * Performance.smooth((since - 0.14f * o) / 0.4f) * k;
                break;
            case SHAKE:
                lx = 0.022f * em * k * (float) Math.sin(61f * t + 9f * o);
                ly = 0.026f * em * k * (float) Math.sin(53f * t + 17f * o);
                p.rotDeg += 3f * k * (float) Math.sin(47f * t + 5f * o);
                break;
            case GROW:
                grow = Math.min(0.20f, 0.3f * Math.max(0f, b.maxSwell)) * k;
                break;
            case SHRINK:
                grow = -0.20f * k;
                p.alpha *= 1f - 0.22f * k;
                break;
            case SPREAD:
                lx = b.lx * Math.min(0.16f, 0.35f * Math.max(0f, b.maxSwell)) * k * Performance.smooth(since / dur);
                break;
            case TURN:
                p.rotDeg += 15f * k * (float) Math.sin(6.5f * since - 2.6f * o);
                break;
            case BURN:
                p.glow = Math.max(p.glow, k * (0.75f + 0.25f * (float) Math.sin(17f * t + 7f * o)));
                ly = -0.02f * em * k * (1f + (float) Math.sin(11f * t + 8f * o));
                break;
            case WAVE:
                ly = 0.06f * em * k * (float) Math.sin(7.5f * t - 4.5f * o);
                p.rotDeg += 4f * k * (float) Math.cos(7.5f * t - 4.5f * o);
                break;
            case HEART: {
                // lub-dub, then a rest
                float beat = since % 0.86f;
                grow = Math.min(0.12f, 0.35f * Math.max(0f, b.maxSwell)) * k
                        * ((float) Math.exp(-60f * (beat - 0.07f) * (beat - 0.07f)) + 0.7f * (float) Math.exp(-60f * (beat - 0.29f) * (beat - 0.29f)));
                break;
            }
            default:
        }
        if (grow != 0f) {
            lx += b.lx * grow;
            p.sx *= 1f + grow;
            p.sy *= 1f + grow;
        }
        float rad = (float) Math.toRadians(b.rotDeg), cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        p.dx += lx * cos - ly * sin;
        p.dy += lx * sin + ly * cos;
    }
}
