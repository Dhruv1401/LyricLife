package com.dhruv.lyricmotion;

import android.content.SharedPreferences;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.Look;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where looks live: one for every song, optionally one of its own per song, and the user's saved
 * collection. All of them are stored as the same JSON that is shared as a file.
 */
final class LookStore {
    private static final String GLOBAL = "look", MINE = "mylook:", SONG = "songlook:", BEAT = "songbeat:";
    private final SharedPreferences p;

    LookStore(SharedPreferences prefs) {
        p = prefs;
        if (!p.contains(GLOBAL)) p.edit().putString(GLOBAL, fromOldSettings().toJson()).apply();
    }

    /** Version 11 kept every option in its own preference; carry the user's choices over once. */
    private Look fromOldSettings() {
        Look l = new Look();
        l.name = "Director";
        if (!p.contains("style") && !p.contains("backdrop") && !p.contains("typeScale")) return l;
        l.name = "My settings";
        int i = p.getInt("style", 0);
        if (i >= 0 && i < Modes.OLD_ORDER.length) l.mode = Modes.OLD_ORDER[i];
        l.vinyl = p.getBoolean("vinyl", true);
        l.caption = p.getBoolean("caption", true);
        l.fx = p.getBoolean("editFx", true);
        if (!p.getBoolean("beatSync", true)) l.beat = 0f;
        l.backdrop = p.getInt("backdrop", -1);
        l.customColors = p.getInt("bgSource", 0) == 1;
        l.c0 = p.getInt("bgA", l.c0);
        l.c1 = p.getInt("bgB", l.c1);
        l.c2 = p.getInt("bgC", l.c2);
        l.num("flow", p.getFloat("bgFlow", 1f));
        l.num("intensity", p.getFloat("bgIntensity", 1f));
        l.num("typeScale", p.getFloat("typeScale", 1f));
        return l;
    }

    /** 64-bit FNV-1a: two songs must not share a look by accident. */
    static String id(String key) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            h ^= key.charAt(i);
            h *= 0x100000001b3L;
        }
        return Long.toHexString(h);
    }

    private Look read(String pref) {
        String s = p.getString(pref, null);
        return s == null ? null : Look.fromJson(s);
    }

    /** The look to show for a song: its own if it has one, otherwise the general one. */
    Look current(String songKey) {
        Look l = hasOwn(songKey) ? read(SONG + id(songKey)) : null;
        if (l == null) l = read(GLOBAL);
        return l == null ? new Look() : l;
    }

    boolean hasOwn(String songKey) {
        return songKey != null && p.contains(SONG + id(songKey));
    }

    /** Saves to the song when it has its own look, to the general one otherwise. */
    void save(Look l, String songKey) {
        p.edit().putString(hasOwn(songKey) ? SONG + id(songKey) : GLOBAL, l.toJson()).apply();
    }

    /** Give this song its own look, or let it follow the general one again. */
    void setOwn(String songKey, Look l) {
        if (songKey == null) return;
        SharedPreferences.Editor e = p.edit();
        if (l == null) e.remove(SONG + id(songKey));
        else e.putString(SONG + id(songKey), l.toJson());
        e.apply();
    }

    // ------------------------------------------------------------------ the user's collection

    List<Look> mine() {
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) if (e.getKey().startsWith(MINE)) names.add(e.getKey());
        java.util.Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        List<Look> out = new ArrayList<>();
        for (String n : names) {
            Look l = read(n);
            if (l != null) out.add(l);
        }
        return out;
    }

    boolean isMine(String name) {
        return p.contains(MINE + name);
    }

    void keep(Look l) {
        p.edit().putString(MINE + l.name, l.toJson()).apply();
    }

    void remove(String name) {
        p.edit().remove(MINE + name).apply();
    }

    /** "Name", "Name 2", "Name 3": importing never overwrites a look the user made. */
    String free(String name) {
        String n = name;
        for (int i = 2; isMine(n); i++) {
            String end = " " + i;
            n = name.substring(0, Math.min(name.length(), 40 - end.length())) + end;       // names are cut at 40 when read
        }
        return n;
    }

    // ------------------------------------------------------------------ the tempo the user tapped

    BeatGrid beat(String songKey) {
        String s = songKey == null ? null : p.getString(BEAT + id(songKey), null);
        if (s == null) return BeatGrid.NONE;
        try {
            String[] a = s.split(",");
            return new BeatGrid(Float.parseFloat(a[0]), Float.parseFloat(a[1]), 1f, BeatGrid.SRC_TAP);
        } catch (RuntimeException e) {
            return BeatGrid.NONE;
        }
    }

    void setBeat(String songKey, BeatGrid g) {
        if (songKey == null) return;
        SharedPreferences.Editor e = p.edit();
        if (g == null || g.bpm <= 0f) e.remove(BEAT + id(songKey));
        else e.putString(BEAT + id(songKey), g.bpm + "," + g.anchorSec);
        e.apply();
    }
}
