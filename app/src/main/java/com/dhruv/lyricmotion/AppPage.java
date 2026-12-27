package com.dhruv.lyricmotion;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.dhruv.lyricmotion.ui.Dial;
import com.dhruv.lyricmotion.ui.Flip;
import com.dhruv.lyricmotion.ui.Icon;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Shape;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.LinkedHashSet;
import com.dhruv.lyricmotion.core.SleepTimer;

/** Choices that hold for every song: how the controls look, which player and sources to use. */
final class AppPage extends Deck.Page {
    static final int REQ_AUDIO = 42;
    static final String PREF_BAR = "playerBar";
    static final int BAR_HIDES = 0, BAR_STAYS = 1, BAR_ASKED = 2;

    AppPage(Deck d) {
        super(d);
    }

    @Override
    View build() {
        ScrollView sv = new ScrollView(k.c);
        LinearLayout col = d.scroll(sv);
        final SharedPreferences p = h.prefs();

        TextView t = k.heading("Style of the controls");
        t.setPadding(k.dp(4), k.dp(8), k.dp(4), k.dp(10));
        col.addView(t);
        LinearLayout two = k.rowBox();
        two.addView(sample(s.as(Skin.EXPRESSIVE), "Expressive", "Round, bold, springy"), Kit.fill(1f));
        LinearLayout.LayoutParams lp = Kit.fill(1f);
        lp.leftMargin = k.dp(10);
        two.addView(sample(s.as(Skin.STUDIO), "Studio", "Quiet, flat, precise"), lp);
        col.addView(two, Kit.wide());
        two = k.rowBox();
        two.addView(sample(s.as(Skin.PAPER), "Paper", "Light, with serif titles"), Kit.fill(1f));
        lp = Kit.fill(1f);
        lp.leftMargin = k.dp(10);
        two.addView(sample(s.as(Skin.NIGHT), "Night", "Pure black, outlines"), lp);
        col.addView(two, k.wide(10));
        col.addView(swatches(p), k.wide(14));

        col.addView(k.heading("Player on the stage"));
        col.addView(k.segments(new String[]{"Hides itself", "Always there", "Only on tap"}, null, p.getInt(PREF_BAR, 0), new Kit.Pick() {
            @Override
            public void at(int i) {
                p.edit().putInt(PREF_BAR, i).apply();
                h.settingsChanged();
            }
        }), Kit.wide());

        col.addView(k.heading("Music"));
        Kit.Group g = k.group();
        String pkg = p.getString("playerPkg", "");
        g.row(k.action(R.drawable.ic_play, "Follow", pkg == null || pkg.isEmpty() ? "Whichever app is playing" : MediaWatcher.seenLabel(p, pkg), null, new Runnable() {
            @Override
            public void run() {
                pickPlayer();
            }
        }));
        g.row(k.toggle("Listen to the music", "Hears the beat and the loudness of what this phone plays. Nothing is recorded or sent. Some phones and players do not allow it.",
                p.getBoolean("audioReactive", false) && allowed(), new Kit.Turn() {
                    @Override
                    public void to(boolean on) {
                        if (on && !allowed()) {
                            h.activity().requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                            return;
                        }
                        p.edit().putBoolean("audioReactive", on).apply();
                        h.settingsChanged();
                    }
                }));
        g.row(k.slider("Headphone delay", "For Bluetooth: raise it when words come before you hear them", -0.3f, 0.8f, 0f, p.getFloat("latency", 0f), new Kit.Format() {
            @Override
            public String of(float v) {
                return Math.round(v * 100f) * 10 + " ms";
            }
        }, new com.dhruv.lyricmotion.ui.Dial.OnMove() {
            @Override
            public void at(float v, boolean done) {
                p.edit().putFloat("latency", Math.round(v * 100f) / 100f).apply();
                h.syncChanged();
            }
        }));
        col.addView(g, Kit.wide());

        col.addView(k.heading("Lyrics come from"));
        Kit.Group src = k.group();
        for (int i = 0; i < LyricsRepository.PROVIDER_IDS.length; i++) {
            final String id = LyricsRepository.PROVIDER_IDS[i];
            final View[] row = new View[1];
            row[0] = k.toggle(LyricsRepository.nameOf(id), LyricsRepository.noteOf(id), sources().contains(id), new Kit.Turn() {
                @Override
                public void to(boolean on) {
                    LinkedHashSet<String> set = sources();
                    if (on) set.add(id);
                    else set.remove(id);
                    if (set.isEmpty()) {
                        d.toast("Keep at least one source on");
                        ((Flip) row[0].getTag()).set(true, true);
                        return;
                    }
                    StringBuilder b = new StringBuilder();
                    for (String x : LyricsRepository.PROVIDER_IDS) if (set.contains(x)) b.append(b.length() > 0 ? "," : "").append(x);
                    p.edit().putString("providers", b.toString()).apply();
                    h.settingsChanged();
                }
            });
            src.row(row[0]);
        }
        src.row(k.toggle("Lyrics in Latin letters", "Shows \u0926\u093F\u0932 as \u201Cdil\u201D, \u3055\u304F\u3089 as \u201Csakura\u201D, \uC0AC\uB791 as \u201Csarang\u201D", p.getBoolean("romanize", true), new Kit.Turn() {
            @Override
            public void to(boolean on) {
                p.edit().putBoolean("romanize", on).apply();
                h.settingsChanged();
            }
        }));
        src.row(k.toggle("Translation under the line", "A second line, when the lyric source carries one", p.getBoolean("transLine", true), new Kit.Turn() {
            @Override
            public void to(boolean on) {
                p.edit().putBoolean("transLine", on).apply();
                h.settingsChanged();
            }
        }));
        col.addView(src, Kit.wide());

        col.addView(k.heading("Display"));
        Kit.Group disp = k.group();
        disp.row(k.action(R.drawable.ic_lyrics, "Language", Tr.current(p), null, new Runnable() {
            @Override
            public void run() {
                pickLanguage();
            }
        }));
        if (h.activity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            disp.row(k.toggle("Floating lyrics", "Leave the app while a song plays and the stage shrinks into a small window over your other apps", p.getBoolean("floating", false), new Kit.Turn() {
                @Override
                public void to(boolean on) {
                    p.edit().putBoolean("floating", on).apply();
                }
            }));
        }
        disp.row(k.toggle("Standby", "Black background, dim words, always on. For a phone on a stand", p.getBoolean("aod", false), new Kit.Turn() {
            @Override
            public void to(boolean on) {
                p.edit().putBoolean("aod", on).apply();
                h.settingsChanged();
            }
        }));
        disp.row(k.action(R.drawable.ic_moon, "Sleep timer", sleepLabel(p), null, new Runnable() {
            @Override
            public void run() {
                pickSleep();
            }
        }));
        disp.row(k.toggle("Line in the notification", "The line being sung, in the shade and on the lock screen", p.getBoolean("lineNote", false), new Kit.Turn() {
            @Override
            public void to(boolean on) {
                p.edit().putBoolean("lineNote", on).apply();
                h.settingsChanged();
            }
        }));
        if (p.getBoolean("lineNote", false)) {
            disp.row(k.action(R.drawable.ic_lyrics, "Notification style",
                    p.getInt("lineNoteStyle", LineNote.STYLE_CARD) == LineNote.STYLE_CARD ? "Now-playing card" : "Plain text", null,
                    new Runnable() {
                        @Override
                        public void run() {
                            pickNoteStyle();
                        }
                    }));
        }
        disp.row(k.action(R.drawable.ic_sparkle, "Play the demo song", "Silent, to try looks without music", null, new Runnable() {
            @Override
            public void run() {
                h.startDemo();
            }
        }));
        col.addView(disp, Kit.wide());

        col.addView(k.heading("About"));
        Kit.Group about = k.group();
        about.row(k.action(R.drawable.ic_shield, "What this app can see",
                "The song your player reports, and a player notification\u2019s cover when the player gives none. Song title and artist are sent to the lyric sources above. Nothing else leaves the phone.", null, null));
        about.row(k.action(R.drawable.ic_refresh, "Updates", updateNote(p), null, new Runnable() {
            @Override
            public void run() {
                String page = updatePage(p);
                if (page != null) {
                    try {
                        h.activity().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)));
                    } catch (Exception e) {
                        d.toast(page);
                    }
                    return;
                }
                h.checkUpdates(true);
            }
        }));
        about.row(k.action(R.drawable.ic_link, "Source code", Tr.f("MIT licence \u00B7 version %s", version()), null, new Runnable() {
            @Override
            public void run() {
                try {
                    h.activity().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Dhruv1401/LyricMotion")));
                } catch (Exception e) {
                    d.toast("github.com/Dhruv1401/LyricMotion");
                }
            }
        }));
        col.addView(about, Kit.wide());
        return sv;
    }

    private String version() {
        try {
            return h.activity().getPackageManager().getPackageInfo(h.activity().getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private boolean allowed() {
        return h.activity().checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private LinkedHashSet<String> sources() {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        String v = h.prefs().getString("providers", null);
        for (String x : v == null ? LyricsRepository.PROVIDER_IDS : v.split(",")) if (!x.trim().isEmpty()) set.add(x.trim());
        return set;
    }

    // ------------------------------------------------------------------ style

    /** A working miniature in the other design language, so the choice is seen and not read. */
    private View sample(final Skin of, String name, String note) {
        Kit o = new Kit(k.c, of);
        boolean on = of.style == s.style;
        LinearLayout b = o.column();
        b.setPadding(k.dp(14), k.dp(14), k.dp(14), k.dp(12));
        b.setBackground(new Shape(of.card, of.px(of.cardR)).stroke(on ? s.accent : s.line, s.px(on ? 2 : 1)));
        LinearLayout r = o.rowBox();
        r.addView(new Press(of, k.c, Press.FILLED).label("Aa", 14).pad(18, 0), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, k.dp(48)));
        r.addView(new View(k.c), new LinearLayout.LayoutParams(0, 1, 1f));
        r.addView(new Flip(of, k.c, true));
        b.addView(r, Kit.wide());
        Dial dial = new Dial(of, k.c, 0f, 1f, 0.5f, 0.66f, new Dial.OnMove() {
            @Override
            public void at(float v, boolean done) {
            }
        });
        b.addView(dial, Kit.wide());
        b.addView(o.text(name, 15, of.title(), of.text));
        b.addView(o.oneLine(o.text(note, 12, of.body(), of.sub)));
        FrameLayout f = new FrameLayout(k.c);
        f.addView(b, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        // one target on top: the parts below are only there to be looked at
        View cover = new View(k.c);
        cover.setClickable(true);
        cover.setFocusable(true);
        cover.setContentDescription(Tr.t(name) + ". " + Tr.t(note) + (on ? ". " + Tr.t("Selected") : ""));
        cover.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (of.style == s.style) return;
                h.prefs().edit().putInt(Skin.PREF_STYLE, of.style).apply();
                h.skinChanged();
            }
        });
        f.addView(cover, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return f;
    }

    private View swatches(final SharedPreferences p) {
        LinearLayout box = k.column();
        Kit.Flow sources = new Kit.Flow(k.c, k.dp(8), k.dp(8)), f = new Kit.Flow(k.c, k.dp(4), k.dp(4));
        box.addView(sources, Kit.wide());
        box.addView(f, k.wide(8));
        int cur = p.getInt(Skin.PREF_ACCENT, 0);
        for (int i = 0; i < Skin.ACCENTS.length; i++) {
            if (i == 1 && Build.VERSION.SDK_INT < 31) continue;
            final int idx = i;
            Press b;
            if (i < 2) b = k.chip(i == 0 ? "From the song" : "From the wallpaper").on(cur == i, false);
            else {
                b = new Press(s, k.c, Press.PLAIN).named(Tr.t(Skin.ACCENT_NAMES[i]) + (cur == i ? ", " + Tr.t("Selected") : ""));
                Icon dot = new Icon(k.c, cur == i ? R.drawable.ic_check : 0, k.dp(18), 0xFF101012);
                dot.setBackground(new Shape(Skin.ACCENTS[i], s.px(s.expressive ? 18 : 8)));
                b.addView(dot, new LinearLayout.LayoutParams(k.dp(36), k.dp(36)));
                b.setMinimumWidth(k.dp(44));
                b.setMinimumHeight(k.dp(44));
            }
            b.tap(new Runnable() {
                @Override
                public void run() {
                    p.edit().putInt(Skin.PREF_ACCENT, idx).apply();
                    h.skinChanged();
                }
            });
            (i < 2 ? sources : f).addView(b);
        }
        return box;
    }

    private void pickLanguage() {
        final Sheet sh = new Sheet(k, "Language", "Something reads oddly? Each language is one text file in the source code.");
        Kit.Group g = k.group();
        String cur = h.prefs().getString(Tr.PREF, "");
        for (final String[] l : Tr.LANGUAGES) {
            g.row(k.action(0, l[1], null, l[0].equals(cur) ? new Icon(k.c, R.drawable.ic_check, k.dp(22), s.accent) : null, new Runnable() {
                @Override
                public void run() {
                    h.prefs().edit().putString(Tr.PREF, l[0]).apply();
                    sh.dialog.dismiss();
                    Tr.load(h.activity(), h.prefs());
                    h.skinChanged();
                }
            }));
        }
        sh.body.addView(g, Kit.wide());
        sh.show();
    }

    private void pickPlayer() {
        final SharedPreferences p = h.prefs();
        final Sheet sh = new Sheet(k, "Follow which app?", "Apps appear here after they have played something.");
        Kit.Group g = k.group();
        String cur = p.getString("playerPkg", "");
        g.row(choice(sh, "", "Whichever app is playing", cur == null || cur.isEmpty()));
        for (String pkg : MediaWatcher.seenPackages(p)) g.row(choice(sh, pkg, MediaWatcher.seenLabel(p, pkg), pkg.equals(cur)));
        sh.body.addView(g, Kit.wide());
        sh.show();
    }

    private View choice(final Sheet sh, final String pkg, String name, boolean on) {
        return k.action(0, name, null, on ? new Icon(k.c, R.drawable.ic_check, k.dp(22), s.accent) : null, new Runnable() {
            @Override
            public void run() {
                h.prefs().edit().putString("playerPkg", pkg).apply();
                sh.dialog.dismiss();
                h.settingsChanged();
                d.rebuild(Deck.APP);
            }
        });
    }

    /** The answer to the microphone question. */
    void audioAnswer(boolean ok) {
        h.prefs().edit().putBoolean("audioReactive", ok).apply();
        h.settingsChanged();
        d.rebuild(Deck.APP);
        if (!ok) d.toast("Without that permission the beat comes from the lyrics or your taps");
    }

    /** What the sleep row says right now: Off, 30 min, or End of song. */
    private static String sleepLabel(android.content.SharedPreferences p) {
        long until = p.getLong("sleepUntil", 0L);
        if (until > 0L) {
            long left = until - System.currentTimeMillis();
            if (left <= 0L) return "Now";
            return ((left + 59999L) / 60000L) + " min";
        }
        return p.getBoolean("sleepEnd", false) ? "End of song" : "Off";
    }

    /** The timer choices: off, 15 / 30 / 45 / 60 minutes, or the end of this song. */
    private void pickSleep() {
        final android.content.SharedPreferences p = h.prefs();
        final Sheet sh = new Sheet(k, "Sleep timer", "When it runs out the stage goes black and quiet. Tap it to wake.");
        Kit.Group g = k.group();
        g.row(k.action(0, "Off", "No timer", null, new Runnable() {
            @Override
            public void run() {
                p.edit().putLong("sleepUntil", 0L).putBoolean("sleepEnd", false).apply();
                h.settingsChanged();
                sh.dialog.dismiss();
            }
        }));
        for (final int m : SleepTimer.MINUTES) {
            g.row(k.action(0, m + " min", "From now", null, new Runnable() {
                @Override
                public void run() {
                    p.edit().putLong("sleepUntil", System.currentTimeMillis() + m * 60000L).putBoolean("sleepEnd", false).apply();
                    h.settingsChanged();
                    sh.dialog.dismiss();
                }
            }));
        }
        g.row(k.action(0, "End of this song", "When the music stops or the next song starts", null, new Runnable() {
            @Override
            public void run() {
                p.edit().putLong("sleepUntil", 0L).putBoolean("sleepEnd", true).apply();
                h.settingsChanged();
                sh.dialog.dismiss();
            }
        }));
        sh.body.addView(g, Kit.wide());
        sh.show();
    }

    /** What the Updates row says: the newer version when one was found, else what was checked. */
    private String updateNote(android.content.SharedPreferences p) {
        String found = p.getString("updateFound", "");
        if (found != null && !found.isEmpty()) {
            int cut = found.indexOf('|');
            String v = cut < 0 ? found : found.substring(0, cut);
            return "Version " + v + " is available \u00B7 tap to open";
        }
        long at = p.getLong("updateCheckedAt", 0L);
        if (at <= 0L) return "Not checked yet";
        long days = (System.currentTimeMillis() - at) / (24L * 3600L * 1000L);
        return days <= 0 ? "Up to date \u00B7 checked today" : "Up to date";
    }

    /** The release page saved when an update was found, or null when there is none to open. */
    private String updatePage(android.content.SharedPreferences p) {
        String found = p.getString("updateFound", "");
        if (found == null || found.isEmpty()) return null;
        int a = found.indexOf('|');
        if (a < 0) return null;
        int b = found.indexOf('|', a + 1);
        String url = b < 0 ? found.substring(a + 1) : found.substring(a + 1, b);
        return url.startsWith("http") ? url : null;
    }

    /** Plain text, or a now-playing card with the cover, the colour and a progress bar. */
    private void pickNoteStyle() {
        final android.content.SharedPreferences p = h.prefs();
        final Sheet sh = new Sheet(k, "Notification style", "Plain is one line of text. The card adds the cover, the song\u2019s colour and a progress bar.");
        Kit.Group g = k.group();
        g.row(k.action(0, "Plain text", "Just the line", null, new Runnable() {
            @Override
            public void run() {
                p.edit().putInt("lineNoteStyle", LineNote.STYLE_PLAIN).apply();
                h.settingsChanged();
                sh.dialog.dismiss();
                h.refreshApp();
            }
        }));
        g.row(k.action(0, "Now-playing card", "Cover, colour and a progress bar", null, new Runnable() {
            @Override
            public void run() {
                p.edit().putInt("lineNoteStyle", LineNote.STYLE_CARD).apply();
                h.settingsChanged();
                sh.dialog.dismiss();
                h.refreshApp();
            }
        }));
        sh.body.addView(g, Kit.wide());
        sh.show();
    }
}
