package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;

import com.dhruv.lyricmotion.core.Palette;

import java.util.HashMap;

/**
 * The app's design tokens. Every control reads its colours, corners, type and motion from here,
 * so a whole design language is one object:
 *
 *   STUDIO      quiet and technical: neutral near-black, hairlines, small corners, one accent
 *   EXPRESSIVE  Material 3 Expressive: surfaces tinted by the song, large corners that morph when
 *               pressed, heavier type, springs that overshoot a little
 *
 *   PAPER       the light one: warm paper, dark ink, serif titles
 *   NIGHT       pure black for OLED screens, outlines instead of surfaces
 *
 * All take their accent from the playing song, a fixed colour or the system (Android 12+).
 */
public final class Skin {
    public static final int STUDIO = 0, EXPRESSIVE = 1, PAPER = 2, NIGHT = 3;
    public static final String PREF_STYLE = "uiStyle", PREF_ACCENT = "uiAccent";

    /** Fixed accents offered next to "song" (0) and "system" (1). */
    public static final int[] ACCENTS = {0, 1, 0xFFFF8A5C, 0xFFFFC94D, 0xFF8BD450, 0xFF4CD6C0, 0xFF6FB1FF, 0xFFA993FF, 0xFFFF86B5};
    public static final String[] ACCENT_NAMES = {"Song", "System", "Coral", "Amber", "Leaf", "Lagoon", "Sky", "Iris", "Rose"};

    public final int style;
    /** the shapes and springs of Expressive; Paper shares them */
    public final boolean expressive;
    public final boolean light;

    // colour roles
    public final int bg, card, high, highest, text, sub, faint, line;
    public final int accent, onAccent, soft, onSoft, track;

    // corners, dp
    public final float cardR, buttonR, pressR, chipR, innerR;

    private final Context ctx;
    private static final HashMap<Integer, Typeface> FACES = new HashMap<>();

    private Skin(Context c, int style, int seed) {
        ctx = c;
        this.style = style;
        expressive = style == EXPRESSIVE || style == PAPER;
        light = style == PAPER;
        float[] hsl = Palette.toHsl(seed);
        float h = hsl[0];
        // a grey cover must stay grey: only tint as strongly as the seed itself is coloured
        float k = Math.min(1f, hsl[1] * 1.6f);
        if (light) {
            bg = Palette.fromHsl(h, 0.22f * k, 0.955f);
            card = Palette.fromHsl(h, 0.35f * k, 0.985f);
            high = Palette.fromHsl(h, 0.20f * k, 0.905f);
            highest = Palette.fromHsl(h, 0.20f * k, 0.855f);
            text = Palette.fromHsl(h, 0.22f * k, 0.105f);
            sub = Palette.fromHsl(h, 0.12f * k, 0.335f);
            faint = Palette.fromHsl(h, 0.10f * k, 0.40f);
            line = Palette.fromHsl(h, 0.16f * k, 0.845f);
            accent = darker(Palette.fromHsl(h, 0.62f * k, 0.36f), high);
            onAccent = 0xFFFFFFFF;
            soft = Palette.fromHsl(h, 0.55f * k, 0.86f);
            onSoft = Palette.fromHsl(h, 0.60f * k, 0.16f);
            track = Palette.fromHsl(h, 0.22f * k, 0.82f);
            cardR = 22f;
            buttonR = 24f;
            pressR = 12f;
            chipR = 20f;
            innerR = 7f;
        } else if (style == NIGHT) {
            bg = 0xFF000000;
            card = 0xFF060607;
            high = 0xFF17171A;
            highest = 0xFF26262B;
            text = 0xFFEDEDF0;
            sub = 0xFF9C9CA5;
            faint = 0xFF84848D;
            line = 0xFF34343B;
            accent = readable(Palette.fromHsl(h, Math.min(1f, hsl[1] * 1.3f), 0.72f), bg);
            onAccent = 0xFF000000;
            soft = Palette.mix(bg, accent, 0.24f);
            onSoft = Palette.mix(accent, 0xFFFFFFFF, 0.35f);
            track = 0xFF2A2A30;
            cardR = 22f;
            buttonR = 22f;
            pressR = 12f;
            chipR = 22f;
            innerR = 6f;
        } else if (expressive) {
            bg = Palette.fromHsl(h, 0.16f * k, 0.062f);
            card = Palette.fromHsl(h, 0.17f * k, 0.108f);
            high = Palette.fromHsl(h, 0.18f * k, 0.160f);
            highest = Palette.fromHsl(h, 0.18f * k, 0.215f);
            text = Palette.fromHsl(h, 0.30f * k, 0.935f);
            sub = Palette.fromHsl(h, 0.14f * k, 0.735f);
            faint = Palette.fromHsl(h, 0.12f * k, 0.60f);
            line = Palette.fromHsl(h, 0.16f * k, 0.24f);
            accent = readable(Palette.fromHsl(h, 0.92f * k, 0.79f), bg);
            onAccent = Palette.fromHsl(h, 0.80f * k, 0.13f);
            soft = Palette.fromHsl(h, 0.42f * k, 0.27f);
            onSoft = Palette.fromHsl(h, 0.95f * k, 0.91f);
            track = Palette.fromHsl(h, 0.28f * k, 0.24f);
            cardR = 26f;
            buttonR = 24f;
            pressR = 12f;
            chipR = 20f;
            innerR = 7f;
        } else {
            bg = 0xFF0D0D0F;
            card = 0xFF161619;
            high = 0xFF222226;
            highest = 0xFF2E2E34;
            text = 0xFFF3F3F5;
            sub = 0xFFA0A0A8;
            faint = 0xFF85858E;
            line = 0xFF26262B;
            accent = readable(Palette.fromHsl(h, Math.min(0.90f, hsl[1] * 1.15f), Math.max(0.66f, hsl[2])), bg);
            onAccent = 0xFF101012;
            soft = Palette.mix(card, accent, 0.20f);
            onSoft = Palette.mix(accent, 0xFFFFFFFF, 0.25f);
            track = 0xFF2C2C32;
            cardR = 14f;
            buttonR = 10f;
            pressR = 7f;
            chipR = 9f;
            innerR = 4f;
        }
    }

    /** The skin the user chose; songAccent is the playing cover's accent (0 when nothing plays). */
    public static Skin from(Context c, SharedPreferences p, int songAccent) {
        int which = p.getInt(PREF_ACCENT, 0);
        int seed = songAccent != 0 ? songAccent : 0xFFFF8A5C;
        if (which == 1 && Build.VERSION.SDK_INT >= 31) {
            seed = c.getColor(android.R.color.system_accent1_300);
        } else if (which >= 2 && which < ACCENTS.length) {
            seed = ACCENTS[which];
        }
        return new Skin(c, p.getInt(PREF_STYLE, EXPRESSIVE), seed | 0xFF000000);
    }

    /** The same accent in the other language, for the style picker's own samples. */
    public Skin as(int otherStyle) {
        return otherStyle == style ? this : new Skin(ctx, otherStyle, accent);
    }

    public boolean same(Skin o) {
        return o != null && o.style == style && o.accent == accent && o.bg == bg;
    }

    /** Lightens a colour until it reads on the background (4.5:1). */
    static int readable(int c, int on) {
        int out = c;
        for (int i = 0; i < 12 && contrast(out, on) < 4.5f; i++) out = Palette.mix(out, 0xFFFFFFFF, 0.12f);
        return out | 0xFF000000;
    }

    /** The same for a light background. */
    static int darker(int c, int on) {
        int out = c;
        for (int i = 0; i < 12 && contrast(out, on) < 4.5f; i++) out = Palette.mix(out, 0xFF000000, 0.12f);
        return out | 0xFF000000;
    }

    /** WCAG contrast ratio. */
    public static float contrast(int a, int b) {
        float la = lin(a), lb = lin(b);
        return (Math.max(la, lb) + 0.05f) / (Math.min(la, lb) + 0.05f);
    }

    private static float lin(int c) {
        return 0.2126f * ch((c >> 16) & 255) + 0.7152f * ch((c >> 8) & 255) + 0.0722f * ch(c & 255);
    }

    private static float ch(int v) {
        float s = v / 255f;
        return s <= 0.03928f ? s / 12.92f : (float) Math.pow((s + 0.055f) / 1.055f, 2.4);
    }

    // ------------------------------------------------------------------ type

    /** Inter at a real weight: the bundled file is variable, so 600 is drawn, not smeared. */
    public Typeface face(int weight) {
        Typeface t = FACES.get(weight);
        if (t == null) {
            try {
                t = new Typeface.Builder(ctx.getAssets(), "fonts/Inter.ttf")
                        .setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
            } catch (Throwable ignored) {
                t = null;
            }
            if (t == null) t = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
            FACES.put(weight, t);
        }
        return t;
    }

    public Typeface title() {
        if (light) {
            Typeface t = FACES.get(-1);
            if (t == null) {
                t = Typeface.createFromAsset(ctx.getAssets(), "fonts/DMSerifDisplay-Regular.ttf");
                FACES.put(-1, t);
            }
            return t;
        }
        return face(expressive ? 750 : 620);
    }

    public Typeface label() {
        return face(expressive ? 620 : 540);
    }

    public Typeface body() {
        return face(420);
    }

    // ------------------------------------------------------------------ units

    public int dp(float v) {
        return Math.round(px(v));
    }

    public float px(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }

    public static int alpha(int c, float a) {
        return (c & 0xFFFFFF) | (Math.round(255 * Math.max(0f, Math.min(1f, a))) << 24);
    }
}
