package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.dhruv.lyricmotion.core.Deva;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Vibe;

/**
 * The stage. Full-screen typography, a quiet player bar at the bottom (previous, play, next,
 * the song, a hairline progress, and the settings button). Everything else lives in Settings.
 */
public class MainActivity extends Activity implements MediaWatcher.Listener {

    /** Modes, in the order the settings list shows them. */
    static final String[] STYLES = {"auto", "drift", "angle", "scatter", "poster", "depth", "impact", "slice", "glitch",
            "echo", "cinema", "whip", "message", "graph", "solo", "auto2", "auto1"};

    private StageView stage;
    private MediaWatcher watcher;
    private LyricsRepository repo;
    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView titleTv, artistTv, playBtn, lyricsBtn;
    private ProgressLine progress;
    private View onboarding, playerBar;
    private TextView onboardingHint;
    private TextView gestureHint;

    private TrackInfo track;
    private LyricLine[] currentLines = new LyricLine[0];   // as loaded (may be Devanagari)
    private LyricLine[] shownLines = new LyricLine[0];    // what the stage draws (romanised or not)
    private Palette currentPalette;
    private Vibe currentVibe;
    private Bitmap currentArt;
    private int currentSeed = 1;
    private AudioPulse pulse;
    private int fetchToken = 0;
    private int palToken = 0;
    private int styleIndex = 0;
    private float syncOffset = 0f;
    private String providersUsed = "";
    private boolean wasGranted;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("lyricmotion", MODE_PRIVATE);
        repo = new LyricsRepository(this);
        styleIndex = Math.max(0, Math.min(STYLES.length - 1, prefs.getInt("style", 0)));

        goFullscreen();

        FrameLayout root = new FrameLayout(this);
        stage = new StageView(this);
        root.addView(stage, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        playerBar = buildPlayerBar();
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(playerBar, blp);

        onboarding = buildOnboarding();
        root.addView(onboarding, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // a one-time gesture hint, floating just above the player bar
        gestureHint = new TextView(this);
        gestureHint.setText("Tap to ripple  ·  Double-tap the sides to skip  ·  Pinch to resize");
        gestureHint.setTextColor(0xCCEDE6DA);
        gestureHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        gestureHint.setLetterSpacing(0.02f);
        gestureHint.setGravity(Gravity.CENTER);
        gestureHint.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable hbg = new GradientDrawable();
        hbg.setColor(0xCC0B0A09);
        hbg.setCornerRadius(dp(20));
        hbg.setStroke(Math.max(1, dp(1)), 0x22FFFFFF);
        gestureHint.setBackground(hbg);
        gestureHint.setAlpha(0f);
        gestureHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = dp(104);
        root.addView(gestureHint, hlp);

        setContentView(root);

        // edge-to-edge: keep the player bar above the navigation bar / gesture pill and the
        // onboarding clear of the status bar and any camera cutout
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                int bottom = insets.getSystemWindowInsetBottom();
                int top = insets.getSystemWindowInsetTop();
                try {
                    android.view.DisplayCutout cut = insets.getDisplayCutout();
                    if (cut != null) top = Math.max(top, cut.getSafeInsetTop());
                } catch (Throwable ignored) {
                }
                ViewGroup.LayoutParams lp = playerBar.getLayoutParams();
                if (lp instanceof FrameLayout.LayoutParams) {
                    int want = Math.max(bottom, dp(6));
                    if (((FrameLayout.LayoutParams) lp).bottomMargin != want) {
                        ((FrameLayout.LayoutParams) lp).bottomMargin = want;
                        playerBar.setLayoutParams(lp);
                    }
                }
                onboarding.setPadding(0, top, 0, bottom);
                return insets;
            }
        });

        watcher = new MediaWatcher(this, this);
        stage.setClock(new MediaWatcher.Clock() {
            @Override
            public float positionSec() {
                return watcher.positionSec();
            }
        });
        stage.setCallback(new StageView.Callback() {
            @Override
            public void onTap() {
                showBar(2600);
            }

            @Override
            public void onSkip(int direction) {
                if (direction < 0) watcher.previous();
                else watcher.next();
                showBar(2400);
            }

            @Override
            public void onPinch(float factor) {
                // pinch on the stage: the type size slider follows the fingers
                float ts = prefs.getFloat("typeScale", 1f) * factor;
                ts = Math.max(0.6f, Math.min(1.3f, ts));
                prefs.edit().putFloat("typeScale", ts).apply();
                updateVibe();
                showBar(1600);
            }
        });
    }

    // ---- the player bar slips away by itself; a tap on the stage brings it back

    private final Runnable hideBar = new Runnable() {
        @Override
        public void run() {
            hideBarNow();
        }
    };

    private void showBar(long ms) {
        if (playerBar.getVisibility() != View.VISIBLE) {
            playerBar.setVisibility(View.VISIBLE);
            playerBar.setAlpha(0f);
            playerBar.setTranslationY(dp(14));
        }
        playerBar.animate().alpha(1f).translationY(0f)
                .setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        main.removeCallbacks(hideBar);
        main.postDelayed(hideBar, ms);
    }

    private void hideBarNow() {
        playerBar.animate().alpha(0f).translationY(dp(14))
                .setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (playerBar.getAlpha() < 0.05f) playerBar.setVisibility(View.GONE);
                    }
                }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        goFullscreen();
        boolean granted = watcher.hasAccess();
        if (granted) {
            onboarding.setVisibility(View.GONE);
            try {
                watcher.start();
                stage.start();
            } catch (SecurityException e) {
                showOnboarding("Waiting for access…");
            }
        } else {
            showOnboarding("Waiting for access…");
        }
        boolean first = !wasGranted;
        wasGranted = granted;
        applySettings(first);
        startProgressLoop();
        startPulse();
        showBar(3200);
        if (granted && !prefs.getBoolean("gestureHintShown", false)) {
            prefs.edit().putBoolean("gestureHintShown", true).apply();
            showGestureHint();
        }
    }

    /** One quiet line explaining the stage gestures, then it fades for good. */
    /** The song's accent, passed to Settings so its controls match what is playing. */
    private boolean playingNow;

    /** Awake while a song plays, or always in AOD (stand / screen share). */
    private void updateKeepScreen() {
        if (playingNow || prefs.getBoolean("aod", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private int accentColor() {
        if (currentPalette == null) return 0xFFE4E4E7;
        return Palette.vivid(currentPalette.accents[0], 0.55f, 0.90f);
    }

    private void showGestureHint() {
        if (gestureHint == null) return;
        gestureHint.setVisibility(View.VISIBLE);
        gestureHint.animate().alpha(1f).setDuration(350).setStartDelay(900).start();
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gestureHint == null) return;
                gestureHint.animate().alpha(0f).setDuration(600).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (gestureHint != null) gestureHint.setVisibility(View.GONE);
                    }
                }).start();
            }
        }, 6500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        watcher.stop();
        stage.stop();
        stopPulse();
        main.removeCallbacks(progressTick);
    }

    private void showOnboarding(String hint) {
        onboarding.setVisibility(View.VISIBLE);
        if (onboardingHint != null) onboardingHint.setText(hint);
        stage.stop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) goFullscreen();
    }

    @SuppressWarnings("deprecation")
    private void goFullscreen() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View d = w.getDecorView();
        d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        if (Build.VERSION.SDK_INT >= 28) {
            w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    // ------------------------------------------------------------------ settings -> stage

    private void applySettings(boolean first) {
        styleIndex = Math.max(0, Math.min(STYLES.length - 1, prefs.getInt("style", 0)));
        stage.setStyle(STYLES[styleIndex]);
        stage.setVinyl(prefs.getBoolean("vinyl", true));
        stage.setCaptionLine(prefs.getBoolean("caption", true));
        stage.setBeatSync(prefs.getBoolean("beatSync", true));
        stage.setEditFx(prefs.getBoolean("editFx", true));
        stage.setBackdrop(prefs.getInt("backdrop", -1), prefs.getInt("bgSource", 0) == 1,
                prefs.getInt("bgA", 0xFFFFD9C2), prefs.getInt("bgB", 0xFFFFB38A), prefs.getInt("bgC", 0xFFFF8FA3),
                prefs.getFloat("bgFlow", 1f), prefs.getFloat("bgIntensity", 1f));
        stage.setAod(prefs.getBoolean("aod", false));
        updateKeepScreen();
        if (track != null) {
            syncOffset = prefs.getFloat("sync_" + track.key().hashCode(), 0f);
            stage.setSyncOffset(syncOffset);
        }
        updateVibe();

        boolean dirty = prefs.getBoolean("lyrics_dirty", false);
        String providers = prefs.getString("providers", join(LyricsRepository.PROVIDER_IDS));
        boolean providersChanged = !providers.equals(providersUsed);
        if (track != null && (dirty || (providersChanged && !first))) {
            prefs.edit().putBoolean("lyrics_dirty", false).apply();
            loadLyrics(track);
        }
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(a[i]);
        }
        return sb.toString();
    }

    private String[] enabledProviders() {
        String s = prefs.getString("providers", join(LyricsRepository.PROVIDER_IDS));
        String[] parts = s.split(",");
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            boolean known = false;
            for (String id : LyricsRepository.PROVIDER_IDS) if (id.equals(p)) known = true;
            if (known) out.add(p);
        }
        if (out.isEmpty()) return LyricsRepository.defaultProviders();
        return out.toArray(new String[0]);
    }

    // ------------------------------------------------------------------ media watcher callbacks

    @Override
    public void onTrack(TrackInfo t) {
        if (t == null) {
            track = null;
            stage.setTrack("", "", null);
            stage.setLyrics(null);
            stage.setStatus(StageView.STATUS_IDLE, "");
            titleTv.setText("Nothing playing");
            artistTv.setText("Start a song in your player");
            progress.setProgress(0f);
            return;
        }
        boolean same = track != null && track.key().equals(t.key());
        track = t;
        titleTv.setText(t.title);
        artistTv.setText(t.artist);
        stage.setTrack(t.title, t.artist, t.art);
        // remembered for the Settings screen (lyric tools work on the song that is playing)
        prefs.edit()
                .putString("last_key", t.key())
                .putString("last_title", t.title)
                .putString("last_artist", t.artist)
                .putLong("last_duration", t.durationMs)
                .putString("last_genre", t.genre)
                .apply();
        currentArt = t.art;
        stage.setDuration(t.durationMs / 1000f);
        if (!same) {
            showBar(3200);
            int seed = LyricParser.hash(t.key()) ^ (int) (System.currentTimeMillis() & 0xFFFF);
            currentSeed = seed;
            currentLines = new LyricLine[0];
            shownLines = new LyricLine[0];
            currentPalette = null;
            stage.setSongSeed(seed);
            stage.setPalette(Palette.fallback(seed));
            updateVibe();
            syncOffset = prefs.getFloat("sync_" + t.key().hashCode(), 0f);
            stage.setSyncOffset(syncOffset);
            loadLyrics(t);
        }
        if (t.art != null) extractPalette(t);
    }

    @Override
    public void onPlayback(boolean playing) {
        playingNow = playing;
        playBtn.setText(playing ? "⏸" : "▶");
        stage.setPlaying(playing);
        // screen awake while the music plays, released when it pauses
        updateKeepScreen();
        showBar(2200);
    }

    // ------------------------------------------------------------------ lyrics

    private void loadLyrics(final TrackInfo t) {
        final int token = ++fetchToken;
        providersUsed = prefs.getString("providers", join(LyricsRepository.PROVIDER_IDS));
        LyricsRepository.Result cached = repo.cached(t);
        if (cached != null) {
            applyLyrics(t, cached);
            return;
        }
        stage.setLyrics(null);
        stage.setStatus(StageView.STATUS_LOADING, "Finding lyrics…");
        repo.fetch(t, enabledProviders(), new LyricsRepository.Callback() {
            @Override
            public void onResult(LyricsRepository.Result r) {
                if (token != fetchToken) return;
                if (track == null || !track.key().equals(t.key())) return;
                applyLyrics(t, r);
            }
        });
    }

    private void applyLyrics(TrackInfo t, LyricsRepository.Result r) {
        if (r != null && r.instrumental) {
            currentLines = new LyricLine[0];
            shownLines = new LyricLine[0];
            stage.setLyrics(null);
            stage.setStatus(StageView.STATUS_NONE, "Instrumental track");
            if (lyricsBtn != null) lyricsBtn.setVisibility(View.VISIBLE);
            updateVibe();
            return;
        }
        if (r == null || r.lines == null || r.lines.length == 0) {
            currentLines = new LyricLine[0];
            shownLines = new LyricLine[0];
            stage.setLyrics(null);
            stage.setStatus(StageView.STATUS_NONE, "No lyrics found — tap Lyrics to search");
            if (lyricsBtn != null) lyricsBtn.setVisibility(View.VISIBLE);
            updateVibe();
            return;
        }
        if (lyricsBtn != null) lyricsBtn.setVisibility(View.GONE);
        currentLines = r.lines;
        shownLines = prefs.getBoolean("romanize", true) ? Deva.romanizeLines(r.lines) : r.lines;
        stage.setLyrics(shownLines);
        if (r.synced) stage.setStatus(StageView.STATUS_SYNCED, "");
        else stage.setStatus(StageView.STATUS_UNSYNCED, "Timing is estimated — this source has no word timing");
        updateVibe();
    }

    private void extractPalette(final TrackInfo t) {
        final android.graphics.Bitmap art = t.art;
        if (art == null) return;
        final int token = ++palToken;
        final String key = t.key();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Palette p;
                try {
                    android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(art, 40, 40, true);
                    int[] px = new int[40 * 40];
                    small.getPixels(px, 0, 40, 0, 0, 40, 40);
                    p = Palette.fromPixels(px, 40, 40, LyricParser.hash(key));
                } catch (Throwable e) {
                    return;
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (token == palToken && track != null && track.key().equals(key)) {
                            currentPalette = p;
                            stage.setPalette(p);
                            updateVibe();
                        }
                    }
                });
            }
        }, "palette").start();
    }

    /** The song's type system: vibe from lyrics + pace + cover + genre, paced to its tempo. */
    private void updateVibe() {
        Vibe v = Vibe.of(shownLines, Vibe.avgWps(shownLines), currentPalette,
                track == null ? "" : track.genre, track == null ? "" : track.title, track == null ? "" : track.artist);
        float bpm = prefs.getFloat("bpm", 0f);
        if (bpm <= 0f) bpm = Vibe.estimateBpm(Vibe.avgWps(shownLines));
        Vibe v2 = bpm > 0f ? v.withBpm(bpm) : v;
        currentVibe = v2.withTypeScale(prefs.getFloat("typeScale", 1f));
        stage.setVibe(currentVibe);
    }

    // ------------------------------------------------------------------ player bar

    private View buildPlayerBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x99000000, 0xE6000000});
        bar.setBackground(bg);

        progress = new ProgressLine(this);
        bar.addView(progress, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(6), dp(16), dp(10));

        TextView prev = pill("⏮", 17);
        playBtn = pill("▶", 17);
        TextView next = pill("⏭", 17);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                watcher.previous();
            }
        });
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                watcher.togglePlay();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                watcher.next();
            }
        });

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, dp(8), 0);
        titleTv = new TextView(this);
        titleTv.setText("Nothing playing");
        titleTv.setTextColor(0xFFFFFFFF);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artistTv = new TextView(this);
        artistTv.setText("");
        artistTv.setTextColor(0xA6FFFFFF);
        artistTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        artistTv.setMaxLines(1);
        artistTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(titleTv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(2);
        titles.addView(artistTv, alp);

        TextView share = pill("↗", 17);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareCard();
            }
        });

        lyricsBtn = pill("Lyrics", 12);
        lyricsBtn.setVisibility(View.GONE);
        lyricsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, SettingsActivity.class);
                i.putExtra("openSearch", true);
                i.putExtra("accent", accentColor());
                startActivity(i);
            }
        });

        TextView gear = pill("⚙", 17);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, SettingsActivity.class);
                i.putExtra("accent", accentColor());
                startActivity(i);
            }
        });

        // 12dp between controls (6 + 6), 16dp outer margins
        row.addView(prev, lp(dp(6), 0, dp(6), 0));
        row.addView(playBtn, lp(dp(6), 0, dp(6), 0));
        row.addView(next, lp(dp(6), 0, dp(6), 0));
        row.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(share, lp(dp(6), 0, 0, 0));
        row.addView(lyricsBtn, lp(dp(4), 0, dp(4), 0));
        row.addView(gear, lp(dp(6), 0, 0, 0));
        bar.addView(row);
        return bar;
    }

    /** Freeze the current moment into a 9:16 lyric card and open the share sheet. */
    private void shareCard() {
        if (track == null || shownLines.length == 0) {
            toast("Play a song with lyrics first");
            return;
        }
        float t = watcher.positionSec() + StageView.LEAD - syncOffset;
        Vibe v = currentVibe != null ? currentVibe : Vibe.of(Vibe.WARM);
        Palette p = currentPalette != null ? currentPalette : Palette.fallback(currentSeed);
        Bitmap card = CardExporter.render(this, shownLines, STYLES[styleIndex], v, p, currentArt, currentSeed, t,
                track.title, track.artist, "");
        android.net.Uri uri = CardExporter.save(this, card);
        if (uri == null) {
            toast("Could not save the card");
            return;
        }
        CardExporter.share(this, uri);
    }

    // ------------------------------------------------------------------ audio reactivity

    private final Runnable pulseTick = new Runnable() {
        @Override
        public void run() {
            if (pulse != null && pulse.isRunning()) {
                stage.setAudioLevels(pulse.bass(), pulse.mid(), pulse.high());
                main.postDelayed(this, 16);
            }
        }
    };

    private void startPulse() {
        if (!prefs.getBoolean("audioReactive", false)) return;
        if (pulse == null) pulse = new AudioPulse();
        if (pulse.start(this)) {
            main.removeCallbacks(pulseTick);
            main.post(pulseTick);
        } else {
            pulse = null;      // no permission or the OEM blocks session 0: tempo mode stays
            stage.setAudioLevels(0f, 0f, 0f);
        }
    }

    private void stopPulse() {
        main.removeCallbacks(pulseTick);
        if (pulse != null) pulse.stop();
        pulse = null;
        stage.setAudioLevels(0f, 0f, 0f);
    }

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (track != null) {
                long dur = track.durationMs;
                if (dur <= 0 && shownLines.length > 0) dur = (long) (shownLines[shownLines.length - 1].end * 1000f);
                if (dur > 0) progress.setProgress(Math.max(0f, Math.min(1f, watcher.positionSec() * 1000f / dur)));
            }
            main.postDelayed(this, 400);
        }
    };

    private void startProgressLoop() {
        main.removeCallbacks(progressTick);
        main.post(progressTick);
    }

    /** A hairline progress bar for the player; drag it to seek. 2.5dp track, 4.5dp + thumb while dragging. */
    private class ProgressLine extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();
        private float progress;
        private long lastSeekAt;
        private boolean dragging;

        ProgressLine(Activity ctx) {
            super(ctx);
            setClickable(true);
        }

        void setProgress(float v) {
            if (dragging) return;
            if (Math.abs(v - progress) < 0.002f) return;
            progress = v;
            invalidate();
        }

        float fraction() {
            return progress;
        }

        private float inset() {
            return dp(16);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int w = getWidth();
            if (w <= 0) return false;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (action == MotionEvent.ACTION_DOWN) {
                    dragging = true;
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                float x = Math.max(inset(), Math.min(w - inset(), e.getX()));
                float f = (x - inset()) / Math.max(1f, w - 2f * inset());
                progress = Math.max(0f, Math.min(1f, f));
                invalidate();
                long now = android.os.SystemClock.uptimeMillis();
                boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
                if (!end && now - lastSeekAt > 140) {
                    lastSeekAt = now;
                    seekToFraction(progress);
                } else if (action == MotionEvent.ACTION_UP) {
                    seekToFraction(progress);
                }
                if (end) {
                    dragging = false;
                    invalidate();
                    showBar(2600);
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float mid = h * 0.5f;
            float in = inset();
            float trackH = dragging ? dp(4.5f) : dp(2.5f);
            float half = trackH * 0.5f;
            float rad = half;
            p.setColor(0x2EFFFFFF);
            track.set(in, mid - half, w - in, mid + half);
            c.drawRoundRect(track, rad, rad, p);
            if (progress > 0f) {
                p.setColor(0xFFEDE6DA);
                track.set(in, mid - half, in + (w - 2f * in) * progress, mid + half);
                c.drawRoundRect(track, rad, rad, p);
            }
            if (dragging) {
                p.setColor(0xFFEDE6DA);
                c.drawCircle(in + (w - 2f * in) * progress, mid, dp(6), p);
            }
        }
    }

    private void seekToFraction(float f) {
        if (track == null) return;
        long dur = track.durationMs;
        if (dur <= 0 && shownLines.length > 0) dur = (long) (shownLines[shownLines.length - 1].end * 1000f);
        if (dur <= 0) return;
        watcher.seekTo((long) (dur * f));
    }

    private TextView pill(String label, int sizeSp) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        tv.setMinWidth(dp(48));
        tv.setMinHeight(dp(48));
        tv.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x26000000);
        bg.setCornerRadius(dp(24));
        bg.setStroke(Math.max(1, dp(1)), 0x1FFFFFFF);
        tv.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), bg, null));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ onboarding

    private View buildOnboarding() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(0xFF0B0A09);
        page.setPadding(dp(30), dp(30), dp(30), dp(30));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.START);
        int maxW = dp(420);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.width = maxW;

        TextView eyebrow = new TextView(this);
        eyebrow.setText("LYRICMOTION");
        eyebrow.setTextColor(0xFFC8A96A);
        eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        eyebrow.setLetterSpacing(0.30f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        col.addView(eyebrow);

        Typeface serif;
        try {
            serif = Typeface.createFromAsset(getAssets(), "fonts/InstrumentSerif-Regular.ttf");
        } catch (Throwable e) {
            serif = Typeface.SERIF;
        }
        TextView head = new TextView(this);
        head.setText("Your lyrics,\nalive.");
        head.setTextColor(0xFFEDE6DA);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        head.setTypeface(serif);
        head.setLineSpacing(0f, 0.92f);
        head.setPadding(0, dp(14), 0, dp(6));
        col.addView(head);

        TextView sub = new TextView(this);
        sub.setText("Kinetic typography in time with whatever is playing.");
        sub.setTextColor(0x99EDE6DA);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        col.addView(sub);

        View rule = new View(this);
        rule.setBackgroundColor(0x1AEDE6DA);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        rlp.topMargin = dp(26);
        rlp.bottomMargin = dp(8);
        col.addView(rule, rlp);

        String[][] steps = {
                {"01", "Tap Allow below and turn on LyricMotion under Notification access."},
                {"02", "Come back to this screen."},
                {"03", "Play a song in any player — Spotify, YouTube Music, SimpMusic, Poweramp… Lyrics are found for you."}
        };
        Typeface serifItalic;
        try {
            serifItalic = Typeface.createFromAsset(getAssets(), "fonts/InstrumentSerif-Italic.ttf");
        } catch (Throwable e) {
            serifItalic = serif;
        }
        for (int i = 0; i < steps.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(12), 0, dp(12));
            TextView num = new TextView(this);
            num.setText(steps[i][0]);
            num.setTextColor(0xFFC8A96A);
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            num.setTypeface(serifItalic);
            num.setPadding(0, 0, dp(16), 0);
            row.addView(num);
            TextView txt = new TextView(this);
            txt.setText(steps[i][1]);
            txt.setTextColor(0xCCEDE6DA);
            txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            txt.setLineSpacing(dp(2), 1f);
            row.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            col.addView(row);
        }

        final TextView grant = new TextView(this);
        grant.setText("Allow notification access");
        grant.setTextColor(0xFF14110C);
        grant.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        grant.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        grant.setGravity(Gravity.CENTER);
        grant.setPadding(dp(26), dp(15), dp(26), dp(15));
        android.graphics.drawable.GradientDrawable gbg = new android.graphics.drawable.GradientDrawable();
        gbg.setColor(0xFFC8A96A);
        gbg.setCornerRadius(dp(28));
        grant.setBackground(gbg);
        grant.setClickable(true);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(26);
        col.addView(grant, glp);
        grant.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    } catch (Exception e2) {
                        toast("Open Settings › Apps › Special access › Notification access");
                    }
                }
            }
        });

        onboardingHint = new TextView(this);
        onboardingHint.setText("Waiting for access…");
        onboardingHint.setTextColor(0x66EDE6DA);
        onboardingHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        onboardingHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(14);
        col.addView(onboardingHint, hlp);

        page.addView(col, clp);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0B0A09);
        sv.setFillViewport(true);
        sv.addView(page, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        return sv;
    }

}
