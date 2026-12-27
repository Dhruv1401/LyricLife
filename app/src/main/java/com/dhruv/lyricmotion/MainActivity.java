package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.Deva;
import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.NoteText;
import com.dhruv.lyricmotion.core.Update;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Romanize;
import com.dhruv.lyricmotion.core.SleepTimer;
import com.dhruv.lyricmotion.core.Vibe;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Spring;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import android.graphics.Typeface;

/**
 * The only screen. The stage fills it; the player floats at the bottom; the control deck sits
 * behind the stage and is uncovered when the stage shrinks into its card. The song comes from a
 * media session, or from the built-in demo until there is one.
 */
public class MainActivity extends Activity implements MediaWatcher.Listener, PlayerCard.Host, DeckHost {
    private static final LyricLine[] NO_LINES = new LyricLine[0];

    private final Handler main = new Handler(Looper.getMainLooper());
    private static final int REQ_NOTE = 912;
    private Updater updater;
    private LineNote lineNote;
    private boolean lineNoteOn;
    private final SleepTimer sleepTimer = new SleepTimer();
    private boolean asleep;
    private final Runnable sleepFire = new Runnable() {
        @Override
        public void run() {
            fallAsleep();
        }
    };
    private SharedPreferences prefs;
    private LookStore store;
    private LyricsRepository repo;
    private MediaWatcher watcher;
    private DemoPlayer demo;
    private AudioPulse pulse;
    private Thumbs thumbs;

    private Skin skin;
    private Kit kit;
    private FrameLayout root;
    private StageView stage;
    private PlayerCard player;
    private Press chip;
    private Runnable chipAction;
    private Welcome welcome;
    private Deck deck;
    private final Rect safe = new Rect(), slot = new Rect();
    private Spring open, bar;
    private float stageRadius;
    private int lastTab = Deck.LOOKS;

    private TrackInfo track;
    private LyricLine[] loaded = NO_LINES;      // as found (may be Devanagari)
    private LyricLine[] shown = NO_LINES;       // as drawn (romanised or not)
    private String note = "";
    private Palette palette;
    private Vibe mood = Vibe.of(Vibe.WARM);
    private Look look = new Look();
    private int seed = 1, lyricsTurn, paletteTurn;
    private String providersUsed = "";
    private BeatGrid tapped = BeatGrid.NONE;
    private boolean romanized = true, playing, resumed, barWanted = true, welcomeClosed;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("lyricmotion", MODE_PRIVATE);
        store = new LookStore(prefs);
        Tr.load(this, prefs);
        repo = new LyricsRepository(this);
        thumbs = new Thumbs(getApplicationContext());
        look = store.current(null);
        romanized = prefs.getBoolean("romanize", true);
        skin = Skin.from(this, prefs, 0);
        kit = new Kit(this, skin);
        goFullscreen();

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        stage = new StageView(this);
        stage.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), stageRadius);
            }
        });
        root.addView(stage, match());
        open = new Spring(0f, Spring.NORMAL, new Spring.Sink() {
            @Override
            public void at(float v) {
                placeStage(v);
            }
        });
        bar = new Spring(0f, Spring.NORMAL, new Spring.Sink() {
            @Override
            public void at(float v) {
                placeBar(v);
            }
        });
        buildPlayer(false);
        setContentView(root);

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                Rect r = new Rect(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
                    r.left = Math.max(r.left, in.getDisplayCutout().getSafeInsetLeft());
                    r.top = Math.max(r.top, in.getDisplayCutout().getSafeInsetTop());
                    r.right = Math.max(r.right, in.getDisplayCutout().getSafeInsetRight());
                    r.bottom = Math.max(r.bottom, in.getDisplayCutout().getSafeInsetBottom());
                }
                if (!r.equals(safe)) {
                    safe.set(r);
                    relayout();
                }
                return in;
            }
        });
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) main.post(new Runnable() {
                    @Override
                    public void run() {
                        relayout();
                    }
                });
            }
        });

        watcher = new MediaWatcher(this, this);
        stage.setClock(new MediaWatcher.Clock() {
            @Override
            public float positionSec() {
                return position();
            }
        });
        stage.setCallback(new StageView.Callback() {
            @Override
            public void onTap() {
                if (asleep) {
                    wake();
                    return;
                }
                if (deck != null) closeDeck();
                else if (barWanted && player.isExpanded()) player.expand(false);
                else if (barWanted && !barStays()) hideBar();
                else showBar();
            }

            @Override
            public void onSkip(int dir) {
                if (deck == null) skip(dir);
            }

            @Override
            public void onPinch(float factor) {
                look.num("typeScale", look.typeScale * factor);
                show();
                main.removeCallbacks(saveLook);
                main.postDelayed(saveLook, 400);
            }
        });
        stage.setLook(look);
        stage.setShowTranslation(prefs.getBoolean("transLine", true));
        if (Build.VERSION.SDK_INT >= 33) Back33.follow(this, new Runnable() {
            @Override
            public void run() {
                back();
            }
        });
        launched(getIntent());
    }

    /** From Android 13 on, back arrives through a callback; the old method is no longer called. */
    @android.annotation.TargetApi(33)
    private static final class Back33 {
        static void follow(final MainActivity a, final Runnable r) {
            a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, new android.window.OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    r.run();
                }
            });
        }
    }

    private void back() {
        if (deck != null) closeDeck();
        else if (player.isExpanded()) player.expand(false);
        else moveTaskToBack(true);
    }

    @Override
    protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        launched(i);
    }

    /** The shortcuts on the launcher icon. */
    private void launched(android.content.Intent i) {
        String go = i == null ? null : i.getStringExtra("go");
        if (go == null) return;
        i.removeExtra("go");
        if ("standby".equals(go)) {
            prefs.edit().putBoolean("aod", !prefs.getBoolean("aod", false)).apply();
            settingsChanged();
        } else if ("demo".equals(go)) main.post(new Runnable() {
            @Override
            public void run() {
                startDemo();
            }
        });
    }

    // ------------------------------------------------------------------ the small window

    /** set while this app itself opens another one: a file picker must not turn the stage into a window */
    private boolean leaving;

    @Override
    public void startActivityForResult(android.content.Intent i, int code, android.os.Bundle o) {
        leaving = true;
        try {
            super.startActivityForResult(i, code, o);
        } catch (RuntimeException e) {
            leaving = false;
            throw e;
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (leaving || demo != null || !playing || !prefs.getBoolean("floating", false) || !getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return;
        try {
            enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(4, 5)).build());
        } catch (IllegalStateException | IllegalArgumentException e) {
            android.util.Log.w("LyricMotion", "no small window", e);        // some phones switch the feature off per app
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean small, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(small, c);
        if (small) {
            if (deck != null) {
                closeDeck();
                open.snap(0f);
            }
            hideBar();
            bar.snap(0f);
        }
        if (chip != null) chip.setVisibility(small ? View.GONE : View.VISIBLE);
    }

    private final Runnable saveLook = new Runnable() {
        @Override
        public void run() {
            commit();
        }
    };

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    }

    @Override
    protected void onResume() {
        super.onResume();
        leaving = false;
        goFullscreen();
    }

    /** Visible is enough: beside another app, older Android versions pause the one not touched last. */
    @Override
    protected void onStart() {
        super.onStart();
        resumed = true;
        connect();
        settingsChanged();
        if (updater == null) updater = new Updater(this);
        updater.check(false, null);
        stage.start();
        main.removeCallbacks(tick);
        main.post(tick);
        if (barWanted) showBar();
    }

    /** Follows the media session when allowed; otherwise the demo plays behind the welcome panel. */
    private void connect() {
        boolean ok = watcher.hasAccess();
        if (ok) {
            try {
                watcher.start();
            } catch (SecurityException e) {
                ok = false;
            }
        }
        if (ok) {
            hideWelcome();
            if (track == null) idle();
            else if (demo != null && chip != null) offer(null, null);
        } else {
            if (demo == null) startDemo();
            if (!welcomeClosed) showWelcome();
            else offerConnect();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        resumed = false;
        watcher.stop();
        stage.stop();
        stopPulse();
        main.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        lyricsTurn++;
        paletteTurn++;
        thumbs.close();
        repo.close();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) goFullscreen();
    }

    @android.annotation.SuppressLint("GestureBackNavigation")       // Android 12 and older; Back33 does the rest
    @Override
    public void onBackPressed() {
        back();
    }

    @SuppressWarnings("deprecation")
    private void goFullscreen() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        if (Build.VERSION.SDK_INT >= 28) w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }

    private boolean wide() {
        return root.getWidth() > root.getHeight();
    }

    /** The screen changed shape: everything placed by hand is placed again. */
    private void relayout() {
        if (root.getWidth() == 0) return;
        buildPlayer(player.isExpanded());
        if (welcome != null) {
            hideWelcome();
            showWelcome();
        }
        if (chip != null) offer(String.valueOf(chip.labelView().getText()), chipAction);
        if (deck != null) {
            int t = deck.tab();
            Deck old = deck;
            root.removeView(deck);
            deck = null;
            openDeck(t);
            deck.inherit(old);
            open.snap(1f);
        }
    }

    // ------------------------------------------------------------------ one timer for everything slow

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            boolean close = deck != null || player.isExpanded();
            player.position(position(), duration(), demo != null || watcher != null && watcher.canSeek());
            if (deck != null) deck.tick();
            stage.setBeatGrid(stageBeat());
            if (lineNoteOn) updateLineNote();
            main.postDelayed(this, close ? 50 : 250);
        }
    };

    private float duration() {
        if (track != null && track.durationMs > 0) return track.durationMs / 1000f;
        return shown.length > 0 ? shown[shown.length - 1].end : 0f;
    }

    // ------------------------------------------------------------------ welcome, demo and hints

    private void showWelcome() {
        if (welcome != null) return;
        welcome = new Welcome(this, skin, wide(), safe, new Runnable() {
            @Override
            public void run() {
                welcomeClosed = true;
                hideWelcome();
                offerConnect();
                showBar();
            }
        });
        root.addView(welcome, match());
        player.setVisibility(View.GONE);
        welcome.whenPlaced(new Runnable() {
            @Override
            public void run() {
                if (welcome == null) return;
                FrameLayout.LayoutParams lp = match();
                if (wide()) lp.leftMargin = welcome.taken();
                else lp.bottomMargin = welcome.taken();
                stage.setLayoutParams(lp);
            }
        });
    }

    private void hideWelcome() {
        if (welcome == null) return;
        root.removeView(welcome);
        welcome = null;
        stage.setLayoutParams(match());
        player.setVisibility(View.VISIBLE);
    }

    private void offerConnect() {
        offer("Connect my music", new Runnable() {
            @Override
            public void run() {
                welcomeClosed = false;
                offer(null, null);
                showWelcome();
            }
        });
    }

    /** One small button at the top of the stage for the single most useful next step. */
    private void offer(String text, final Runnable action) {
        if (chip != null) root.removeView(chip);
        chip = null;
        chipAction = action;
        if (text == null || deck != null && action == null) return;
        chip = new Press(skin, this, Press.SOFT).label(text, 14).pad(18, 0);
        chip.corners(24, 24, 24, 24);
        chip.tap(new Runnable() {
            @Override
            public void run() {
                if (chipAction != null) chipAction.run();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, kit.dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = safe.top + kit.dp(20);
        root.addView(chip, lp);
        chip.setAlpha(1f - Math.min(1f, open.value()));
        chip.setVisibility(deck != null ? View.GONE : View.VISIBLE);
    }

    private void idle() {
        if (demo != null) return;
        lyricsTurn++;
        repo.cancel();
        track = null;
        look = store.current(null);
        show();
        refreshLooks();
        loaded = shown = NO_LINES;
        note = "";
        stage.setTrack("", "", null);
        stage.setLyrics(null);
        stage.setStatus(StageView.STATUS_IDLE, "");
        player.song("Nothing playing", "Start a song in any music app", null);
        player.position(0f, 0f, false);
        offer("Play the demo song", new Runnable() {
            @Override
            public void run() {
                startDemo();
            }
        });
        if (deck != null) deck.songChanged();
    }

    @Override
    public void startDemo() {
        demo = new DemoPlayer(this);
        offer(null, null);
        take(demo.track);
        nowPlaying(true);
    }

    /** Real music always wins over the demo. */
    private void endDemo() {
        demo = null;
        track = null;
    }

    // ------------------------------------------------------------------ what is playing

    @Override
    public void onTrack(TrackInfo t) {
        boolean was = demo != null;
        if (was) {
            if (t == null || !watcher.isPlaying()) return;
            endDemo();
        }
        if (t == null) {
            idle();
            return;
        }
        take(t);
        if (was) nowPlaying(watcher.isPlaying());
    }

    private void take(TrackInfo t) {
        if (sleepTimer.isAtSongEnd() && track != null && !track.key().equals(t.key())) fallAsleep();
        boolean same = track != null && track.key().equals(t.key());
        boolean longer = same && t.durationMs > 0 && Math.abs(track.durationMs - t.durationMs) > 2000;
        boolean newArt = !same || track.art != t.art;
        track = t;
        player.song(t.title, t.artist, t.art);
        stage.setTrack(t.title, t.artist, t.art);
        stage.setDuration(t.durationMs / 1000f);
        if (!same) {
            offer(null, null);
            seed = LyricParser.hash(t.key()) ^ (int) (System.currentTimeMillis() & 0xFFFF);
            loaded = shown = NO_LINES;
            palette = null;
            stage.setSongSeed(seed);
            stage.setPalette(Palette.fallback(seed));
            look = store.current(t.key());
            syncChanged();
            beatChanged();
            if (pulse != null) pulse.newSong();
            loadLyrics(false);
            show();
            refreshLooks();
            if (barWanted || prefs.getInt(AppPage.PREF_BAR, 0) != AppPage.BAR_ASKED) showBar();
            if (deck != null) deck.songChanged();
        } else if (longer) loadLyrics(false);       // the length arrived late; matching and estimated times need it
        if (newArt && t.art != null) readPalette(t);
    }

    @Override
    public void onPlayback(boolean on) {
        if (demo != null) {
            if (!on) return;
            endDemo();
            // the session reported its track before it was playing; ask for it again
            watcher.stop();
            watcher.start();
            return;
        }
        nowPlaying(on);
    }

    private void nowPlaying(boolean on) {
        boolean changed = on != playing;
        playing = on;
        if (!on && sleepTimer.isAtSongEnd()) fallAsleep();
        player.playing(on, changed);
        stage.setPlaying(on);
        keepScreenOn();
        // players report their state many times a song; only a real change may bring the bar back
        if (changed && track != null && (barWanted || prefs.getInt(AppPage.PREF_BAR, 0) != AppPage.BAR_ASKED)) showBar();
    }

    // ------------------------------------------------------------------ a line in the notification

    /** On: a quiet notification with the line being sung. Asks for the permission once on Android 13+. */
    private void applyLineNote() {
        boolean want = prefs.getBoolean("lineNote", false);
        boolean granted = Build.VERSION.SDK_INT < 33
                || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        if (want && !granted) {
            prefs.edit().putBoolean("lineNote", false).apply();      // the answer sets it again
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTE);
            want = false;
        }
        if (want && lineNote == null) lineNote = new LineNote(this);
        lineNoteOn = want;
        if (!want && lineNote != null) lineNote.hide();
        if (want) updateLineNote();
    }

    private void updateLineNote() {
        if (lineNote == null) return;
        if (NoteText.snoozed(prefs.getLong("lineNoteSnooze", 0L), System.currentTimeMillis())) {
            lineNote.hide();
            return;
        }
        LyricLine l = stage.currentLine();
        String title = track == null ? "" : NoteText.title(track.title, track.artist);
        String line = l == null ? "" : l.text;
        String trans = l == null ? null : l.trans;
        if (NoteText.body(line, trans).isEmpty() && !playing) {
            lineNote.hide();
            return;
        }
        boolean card = prefs.getInt("lineNoteStyle", LineNote.STYLE_CARD) == LineNote.STYLE_CARD;
        int permille = -1;
        float dur = duration();
        if (card && dur > 1f) permille = Math.round(1000f * Math.max(0f, Math.min(1f, position() / dur)));
        int[] accents = palette != null ? palette.accents : Palette.fallback(seed).accents;
        String displayPath = "fonts/InstrumentSerif-Regular.ttf", metaPath = "fonts/Inter.ttf";
        for (String[] f : Look.FONTS) {
            if (f[0].equals(look == null ? "auto" : look.font) && f[2] != null && f[3] != null) {
                displayPath = f[2];
                metaPath = f[3];
            }
        }
        lineNote.show(title, line, trans, track == null ? null : track.art, permille, card, accents,
                noteFace(displayPath), noteFace(metaPath), displayPath);
    }

    private final java.util.HashMap<String, Typeface> noteFaces = new java.util.HashMap<>();

    /** The look's faces, loaded once and kept: the notification uses the same type as the stage. */
    private Typeface noteFace(String path) {
        Typeface t = noteFaces.get(path);
        if (t == null) {
            try {
                t = Typeface.createFromAsset(getAssets(), path);
            } catch (Throwable e) {
                t = Typeface.DEFAULT;
            }
            noteFaces.put(path, t);
        }
        return t;
    }

    // ------------------------------------------------------------------ sleep timer

    /** Reads the timer from the settings: a deadline, the end of the song, or nothing. */
    private void applySleep() {
        long until = prefs.getLong("sleepUntil", 0L);
        boolean end = prefs.getBoolean("sleepEnd", false);
        main.removeCallbacks(sleepFire);
        if (until > 0L) {
            sleepTimer.until(until);
            long left = sleepTimer.leftMs(System.currentTimeMillis());
            if (left <= 0L) {
                fallAsleep();
                return;
            }
            main.postDelayed(sleepFire, left);
        } else if (end) {
            sleepTimer.atSongEnd();
        } else {
            sleepTimer.off();
        }
        if (asleep && !sleepTimer.on()) wake();
    }

    /** The timer ran out: black stage, no screen-on flag, until a tap. */
    private void fallAsleep() {
        if (asleep) return;
        asleep = true;
        main.removeCallbacks(sleepFire);
        prefs.edit().putLong("sleepUntil", 0L).putBoolean("sleepEnd", false).apply();
        sleepTimer.off();
        stage.setAod(true);
        keepScreenOn();
        toast("Sleep timer: the stage is asleep. Tap to wake.");
    }

    private void wake() {
        if (!asleep) return;
        asleep = false;
        stage.setAod(prefs.getBoolean("aod", false));
        keepScreenOn();
    }

    private void keepScreenOn() {
        if (playing || prefs.getBoolean("aod", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ------------------------------------------------------------------ lyrics

    private String[] providers() {
        LinkedHashSet<String> on = new LinkedHashSet<>();
        String v = prefs.getString("providers", null);
        if (v == null) return LyricsRepository.defaultProviders();
        for (String id : LyricsRepository.PROVIDER_IDS) for (String p : v.split(",")) if (id.equals(p.trim())) on.add(id);
        return on.isEmpty() ? LyricsRepository.defaultProviders() : on.toArray(new String[0]);
    }

    private void loadLyrics(boolean again) {
        final TrackInfo t = track;
        if (t == null) return;
        final int turn = ++lyricsTurn;
        providersUsed = String.valueOf(prefs.getString("providers", null));
        if (demo != null && t == demo.track) {
            useLines(demo.lines, Tr.t("Word by word \u00B7 built in"), StageView.STATUS_SYNCED, "");
            return;
        }
        final LyricsRepository.Result old = again && !repo.hasManual(t) ? repo.cached(t) : null;
        if (old != null || again && !repo.hasManual(t)) repo.forget(t);
        final LyricsRepository.Result known = repo.cached(t);
        if (known != null) useResult(known);
        else useLines(NO_LINES, Tr.t("Looking for lyrics\u2026"), StageView.STATUS_LOADING, Tr.t("Finding lyrics\u2026"));
        // may answer again: first with line times, a moment later with word times, or once the phone is back online
        repo.fetch(t, providers(), new LyricsRepository.Callback() {
            private String raw = known == null ? null : known.raw;

            @Override
            public void onResult(LyricsRepository.Result r) {
                if (turn != lyricsTurn || track == null || !track.key().equals(t.key())) return;
                if (r.raw != null && r.raw.equals(raw)) return;
                raw = r.raw;
                if (old != null && (r.status == LyricsRepository.OFFLINE || r.status == LyricsRepository.UNAVAILABLE)) {
                    repo.restore(t);        // nobody answered: the old lines are better than none
                    useResult(old);
                } else useResult(r);
            }
        });
    }

    private void useResult(LyricsRepository.Result r) {
        if (r.lines == null || r.lines.length == 0) {
            String why = Tr.t(r.note == null ? "No lyrics found" : r.note);
            useLines(NO_LINES, why, StageView.STATUS_NONE, why);
            if (r.instrumental) offer(null, null);
            else if (r.status == LyricsRepository.OFFLINE || r.status == LyricsRepository.UNAVAILABLE) offer("Try again", new Runnable() {
                @Override
                public void run() {
                    offer(null, null);
                    loadLyrics(true);
                }
            });
            else offer("Search for the lyrics", new Runnable() {
                @Override
                public void run() {
                    openDeck(Deck.SONG);
                    deck.songPage().openSearch();
                }
            });
            return;
        }
        offer(null, null);
        String how = Tr.t(r.wordTimed ? "Word by word" : r.synced ? "Line by line" : "Timing is estimated");
        useLines(r.lines, how + " \u00B7 " + sourceName(r.source), r.synced ? StageView.STATUS_SYNCED : StageView.STATUS_UNSYNCED, "");
    }

    private static String sourceName(String id) {
        for (int i = 0; i < LyricsRepository.PROVIDER_IDS.length; i++) if (LyricsRepository.PROVIDER_IDS[i].equals(id)) return LyricsRepository.nameOf(id);
        return "manual".equals(id) ? Tr.t("chosen by you") : "saved";
    }

    private void useLines(LyricLine[] lines, String how, int status, String caption) {
        loaded = lines;
        note = how;
        showLines();
        stage.setStatus(status, caption);
        if (deck != null) deck.songPage().lyricsChanged();
    }

    private void showLines() {
        romanized = prefs.getBoolean("romanize", true);
        shown = romanized ? Romanize.lines(loaded) : loaded;
        stage.setLyrics(shown.length == 0 ? null : shown);
        updateMood();
    }

    private void readPalette(final TrackInfo t) {
        final int turn = ++paletteTurn;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Palette p;
                try {
                    Bitmap small = Bitmap.createScaledBitmap(t.art, 40, 40, true);
                    int[] px = new int[1600];
                    small.getPixels(px, 0, 40, 0, 0, 40, 40);
                    p = Palette.fromPixels(px, 40, 40, LyricParser.hash(t.key()));
                } catch (Throwable e) {
                    return;     // a hardware or recycled bitmap: the seeded palette stays
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (turn != paletteTurn || track == null || !track.key().equals(t.key())) return;
                        palette = p;
                        stage.setPalette(p);
                        updateMood();
                        skinChanged();
                    }
                });
            }
        }, "palette").start();
    }

    private void updateMood() {
        String g = track == null ? "" : track.genre, a = track == null ? "" : track.title, b = track == null ? "" : track.artist;
        mood = Vibe.of(shown, Vibe.avgWps(shown), palette, g, a, b);
        stage.setVibe(look.apply(mood));
    }

    // ------------------------------------------------------------------ the player card

    private void buildPlayer(boolean expanded) {
        if (player != null) root.removeView(player);
        player = new PlayerCard(this, skin, this);
        int w = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(PlayerCard.widthFor(kit, w), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.max(kit.dp(12), safe.bottom + kit.dp(4));
        root.addView(player, lp);
        if (track == null) player.song("Nothing playing", "Start a song in any music app", null);
        else player.song(track.title, track.artist, track.art);
        player.playing(playing, false);
        player.position(position(), duration(), demo != null || watcher != null && watcher.canSeek());
        refreshLooks();
        player.snap(expanded);
        if (welcome != null) {
            player.setVisibility(View.GONE);
            welcome.bringToFront();
        }
        placeBar(bar.value());
    }

    private List<Look> shelf() {
        List<Look> l = new ArrayList<>(store.mine());
        l.addAll(Look.builtIns());
        return l;
    }

    private void refreshLooks() {
        player.looks(shelf(), look);
    }

    private boolean barStays() {
        return prefs.getInt(AppPage.PREF_BAR, 0) == AppPage.BAR_STAYS;
    }

    private final Runnable barTimeout = new Runnable() {
        @Override
        public void run() {
            // while paused the bar waits with you
            if (playing) hideBar();
        }
    };

    private void showBar() {
        barWanted = true;
        bar.to(1f);
        busy(player.isExpanded());
    }

    private void hideBar() {
        barWanted = false;
        main.removeCallbacks(barTimeout);
        player.expand(false);
        main.removeCallbacks(barTimeout);
        bar.to(0f);
    }

    private void placeBar(float v) {
        float a = Math.max(0f, Math.min(1f, v)) * (1f - Math.max(0f, Math.min(1f, open.value() * 3f)));
        player.setAlpha(a);
        player.setTranslationY((1f - v) * kit.dp(28));
        if (welcome == null) player.setVisibility(a < 0.02f ? View.INVISIBLE : View.VISIBLE);
    }

    @Override
    public void busy(boolean expanded) {
        main.removeCallbacks(barTimeout);
        if (!barStays()) main.postDelayed(barTimeout, expanded ? 9000 : 3600);
    }

    @Override
    public void play() {
        busy(player.isExpanded());
        if (demo != null) {
            demo.toggle();
            nowPlaying(demo.isPlaying());
        } else watcher.togglePlay();
    }

    @Override
    public void skip(int dir) {
        if (demo != null) demo.seek(0f);
        else if (dir < 0) watcher.previous();
        else watcher.next();
        showBar();
    }

    @Override
    public void jump(float by) {
        float t = Math.max(0f, position() + by);
        if (demo != null) demo.seek(t);
        else watcher.seekTo((long) (t * 1000f));
    }

    @Override
    public void seek(float f) {
        float d = duration();
        if (d <= 0f) return;
        if (demo != null) demo.seek(f * d);
        else watcher.seekTo((long) (f * d * 1000f));
    }

    @Override
    public void useLook(Look l) {
        Deck.copyInto(l, look);
        commit();
        player.markLook(shelf(), look);
    }

    /** The current moment as a video or a picture. */
    @Override
    public void share() {
        if (track == null || shown.length == 0) {
            toast("Play a song with lyrics first");
            return;
        }
        ClipMaker.Moment m = new ClipMaker.Moment();
        m.lines = shown;
        m.look = look.copy();
        m.vibe = look.apply(mood);
        m.palette = palette();
        m.art = track.art;
        m.beat = stageBeat();
        m.seed = seed;
        m.title = track.title;
        m.artist = track.artist;
        ShareSheet.open(this, skin, m, position() - sync(), duration());
    }

    // ------------------------------------------------------------------ the control deck

    @Override
    public void openDeck(int tab) {
        if (deck != null || welcome != null) return;
        if (tab < 0) tab = lastTab;
        player.expand(false);
        deck = new Deck(this, skin, this, thumbs, wide(), safe, Math.max(1, root.getWidth()), Math.max(1, root.getHeight()));
        root.addView(deck, 0, match());
        deck.select(tab, false);
        if (chip != null) chip.setVisibility(View.GONE);
        final Deck d = deck;
        deck.post(new Runnable() {
            @Override
            public void run() {
                if (deck == d) open.to(1f);
            }
        });
    }

    @Override
    public void closeDeck() {
        if (deck == null) return;
        lastTab = deck.tab();
        closing = true;
        open.to(0f);
        refreshLooks();
    }

    private boolean closing;

    /** 0: the stage is the whole screen. 1: it is the card at the top of the deck. */
    private void placeStage(float v) {
        if (deck != null && deck.slotRect(slot) && stage.getWidth() > 0) {
            float k = 1f + (slot.width() / (float) stage.getWidth() - 1f) * v;
            stage.setPivotX(0f);
            stage.setPivotY(0f);
            stage.setScaleX(k);
            stage.setScaleY(k);
            stage.setTranslationX(slot.left * v);
            stage.setTranslationY(slot.top * v);
            stageRadius = Math.max(0f, Math.min(1f, v * 4f)) * deck.slotRadius() / Math.max(0.05f, k);
            stage.setClipToOutline(v > 0.001f);
            stage.invalidateOutline();
        }
        if (chip != null) {
            chip.setAlpha(1f - Math.max(0f, Math.min(1f, v * 3f)));
            chip.setVisibility(v > 0.4f ? View.GONE : View.VISIBLE);
        }
        placeBar(bar.value());
        if (closing && v < 0.002f) {
            closing = false;
            root.removeView(deck);
            deck = null;
            stage.setScaleX(1f);
            stage.setScaleY(1f);
            stage.setTranslationX(0f);
            stage.setTranslationY(0f);
            stage.setClipToOutline(false);
            showBar();
        }
    }

    @Override
    public Activity activity() {
        return this;
    }

    @Override
    public SharedPreferences prefs() {
        return prefs;
    }

    @Override
    public LookStore store() {
        return store;
    }

    @Override
    public LyricsRepository repo() {
        return repo;
    }

    @Override
    public TrackInfo song() {
        return track;
    }

    @Override
    public LyricLine[] lines() {
        return shown;
    }

    @Override
    public String lyricsNote() {
        return note;
    }

    @Override
    public Palette palette() {
        return palette != null ? palette : Palette.fallback(seed);
    }

    @Override
    public Vibe mood() {
        return mood;
    }

    @Override
    public float position() {
        return demo != null ? demo.positionSec() : watcher == null ? 0f : watcher.positionSec();
    }

    @Override
    public boolean playing() {
        return playing;
    }

    /** The user's taps win, then what is heard, then what the lyrics imply. */
    @Override
    public BeatGrid beat() {
        if (track == null) return BeatGrid.NONE;
        if (tapped.known()) return tapped;
        if (demo != null) return DemoPlayer.BEAT;
        return pulse == null ? BeatGrid.NONE : pulse.grid();
    }

    @Override
    public Look look() {
        return look;
    }

    @Override
    public void show() {
        stage.setVibe(look.apply(mood));
        stage.setLook(look);
    }

    @Override
    public void commit() {
        store.save(look, track == null ? null : track.key());
        show();
    }

    @Override
    public void manualDropped() {
        loadLyrics(false);
    }

    @Override
    public void reloadLyrics() {
        loadLyrics(true);
    }

    @Override
    public void syncChanged() {
        stage.setSyncOffset(sync());
    }

    /** This song's own correction plus the delay of the headphones, in seconds. */
    private float sync() {
        return prefs.getFloat("latency", 0f) + (track == null ? 0f : prefs.getFloat("sync_" + track.key().hashCode(), 0f));
    }

    @Override
    public void beatChanged() {
        tapped = track == null ? BeatGrid.NONE : store.beat(track.key());
        stage.setBeatGrid(stageBeat());
    }

    /** The beat in the time of the lyrics: a song's own correction moves the words, not the music. */
    private BeatGrid stageBeat() {
        BeatGrid g = beat();
        float s = track == null ? 0f : prefs.getFloat("sync_" + track.key().hashCode(), 0f);
        return s == 0f || !g.known() || demo != null ? g : new BeatGrid(g.bpm, g.anchorSec - s, g.confidence, g.source);
    }

    @Override
    public void refreshApp() {
        if (deck != null) deck.rebuild(Deck.APP);
    }

    @Override
    public void checkUpdates(final boolean manual) {
        if (updater == null) updater = new Updater(this);
        updater.check(manual, new Updater.Done() {
            @Override
            public void onResult(Update.Found found, boolean fromNetwork) {
                if (found != null) {
                    toast("LyricMotion " + found.version + " is available");
                    if (deck != null) deck.rebuild(Deck.APP);
                } else if (manual) {
                    toast(fromNetwork ? "You are on the latest version" : "Could not check for updates");
                }
            }
        });
    }

    @Override
    public void settingsChanged() {
        applySleep();
        applyLineNote();
        stage.setShowTranslation(prefs.getBoolean("transLine", true));
        stage.setAod(prefs.getBoolean("aod", false));
        keepScreenOn();
        if (romanized != prefs.getBoolean("romanize", true)) showLines();
        if (track != null && !providersUsed.equals(String.valueOf(prefs.getString("providers", null)))) loadLyrics(true);
        stopPulse();
        if (resumed) startPulse();
        String pkg = prefs.getString("playerPkg", "");
        if (resumed && followed != null && !followed.equals(pkg) && watcher.hasAccess()) {
            watcher.stop();
            watcher.start();
        }
        followed = pkg;
    }

    private String followed;

    @Override
    public void skinChanged() {
        Skin s = Skin.from(this, prefs, palette == null ? 0 : palette.accents[0]);
        if (s.same(skin)) return;
        skin = s;
        kit = new Kit(this, s);
        relayout();
    }

    // ------------------------------------------------------------------ listening to the music

    private final Runnable pulseTick = new Runnable() {
        @Override
        public void run() {
            if (pulse == null || !pulse.isRunning()) return;
            pulse.songTime(position(), playing);
            stage.setAudioLevels(pulse.bass(), pulse.mid(), pulse.high());
            main.postDelayed(this, 16);
        }
    };

    private void startPulse() {
        if (!prefs.getBoolean("audioReactive", false) || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        pulse = new AudioPulse();
        if (pulse.start(this)) main.post(pulseTick);
        else stopPulse();
    }

    private void stopPulse() {
        main.removeCallbacks(pulseTick);
        if (pulse != null) pulse.stop();
        pulse = null;
        stage.setAudioLevels(0f, 0f, 0f);
    }

    // ------------------------------------------------------------------ answers from other screens

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (deck == null) openDeck(code == SongPage.REQ_LRC ? Deck.SONG : Deck.LOOKS);
        if (deck != null) deck.onFile(code, data.getData());
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code == REQ_NOTE) {
            boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
            if (ok) prefs.edit().putBoolean("lineNote", true).apply();
            settingsChanged();
            return;
        }
        if (code != AppPage.REQ_AUDIO) return;
        boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
        if (deck != null) deck.appPage().audioAnswer(ok);
        else {
            prefs.edit().putBoolean("audioReactive", ok).apply();
            settingsChanged();
        }
    }

    private void toast(String m) {
        Toast.makeText(this, Tr.t(m), Toast.LENGTH_SHORT).show();
    }
}
