package com.dhruv.lyricmotion;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.graphics.Outline;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricWord;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Scene;
import com.dhruv.lyricmotion.core.Vibe;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Settings, in a quiet register: a warm near-black page, serif headings, hairline rules, one
 * muted gold accent. Every mode is shown as a live still of itself, so nothing is chosen blind.
 */
public class SettingsActivity extends Activity {

    private static final int REQ_LRC = 51;

    private static final int BG = 0xFF0B0A09;
    private static final int IVORY = 0xFFEDE6DA;
    private static final int MUTED = 0x8CEDE6DA;
    private static final int FAINT = 0x59EDE6DA;
    private static final int GOLD = 0xFFC8A96A;
    private static final int HAIR = 0x1AEDE6DA;

    private static final String[] STYLE_DESC = {
            "Infinite canvas. Each line keeps its place; the camera travels on.",
            "Two tilted words at a time, joined by a curve; dotted arcs; depth.",
            "Rows at different tilts, flying in with a zoom.",
            "A collage: every word placed freely, pushed apart, some vertical.",
            "An editorial cover: rows fill the frame, solid and hollow alternate, the hero gets an accent wipe.",
            "A 3D stage: words swing in on X/Y and settle at different depths, the hero nearest the eye.",
            "All-caps block stack: rows fill the width, every word slams in, the hero sits in an accent box.",
            "The hero word cut in two halves — top from the left, bottom from the right — locking on a hairline.",
            "Cyber selector: strip slicing, RGB split and glyph scramble on entrance and on the beat.",
            "The hero word as an outline repeat stack, solid in front, pulsing on the beat.",
            "Serif tracking and a rack-focus pull: quiet, slow, editorial.",
            "The whole page whips in rotated 90° and snaps square on the first word, with ghost trails.",
            "The lyric as an iMessage thread: blue and light bubbles, a phrase each, typed in.",
            "One continuous vine for the whole song; the camera follows it.",
            "One word at a time, large, with a karaoke row below.",
            "The previous auto: drift, angle, graph, solo. Line replaces line.",
            "The first version's auto, with its blurred cover and blooms."
    };

    private SharedPreferences prefs;
    private LyricsRepository repo;
    private LinearLayout column;
    private Typeface serif, serifItalic, sans, sansMed;
    private final HashMap<String, TextView> checks = new HashMap<>();
    private final HashMap<String, Switch> switches = new HashMap<>();
    private final HashMap<String, TextView> playerChecks = new HashMap<>();
    private EditText bpmField;
    private TextView bpmNote;
    private final List<Long> taps = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("lyricmotion", MODE_PRIVATE);
        repo = new LyricsRepository(this);
        serif = typeface("fonts/InstrumentSerif-Regular.ttf");
        serifItalic = typeface("fonts/InstrumentSerif-Italic.ttf");
        sans = Typeface.create("sans-serif", Typeface.NORMAL);
        sansMed = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        column.setPadding(pad, dp(28), pad, dp(48));
        sv.addView(column, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        sv.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        build();
        if (getIntent() != null && getIntent().getBooleanExtra("openSearch", false)) {
            column.post(new Runnable() {
                @Override
                public void run() {
                    openSearchDialog();
                }
            });
        }
    }

    private Typeface typeface(String path) {
        try {
            return Typeface.createFromAsset(getAssets(), path);
        } catch (Throwable e) {
            return Typeface.SERIF;
        }
    }

    // ------------------------------------------------------------------ the page

    private void build() {
        column.removeAllViews();
        checks.clear();
        switches.clear();

        column.addView(label("LYRICMOTION", GOLD, 11, 0.24f));
        column.addView(nowPlayingHeader());
        TextView h = new TextView(this);
        h.setText("Settings");
        h.setTypeface(serif);
        h.setTextColor(IVORY);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46);
        h.setPadding(0, dp(2), 0, dp(14));
        column.addView(h);
        column.addView(hairline());

        // ------------------------------------------------ Look
        column.addView(section("The look", "Tap a mode. Each one is a still of itself, in the fonts this song would use."));
        String cur = MainActivity.STYLES[Math.max(0, Math.min(MainActivity.STYLES.length - 1, prefs.getInt("style", 0)))];
        Vibe v = previewVibe();
        cardFrames.clear();
        cardTitles.clear();
        LinearLayout gridRow = null;
        for (int i = 0; i < MainActivity.STYLES.length; i++) {
            final String id = MainActivity.STYLES[i];
            if (i % 2 == 0) {
                gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                column.addView(gridRow);
            }
            View card = styleCard(id, Scene.displayName(id), STYLE_DESC[i], i, id.equals(cur), v);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = (i % 2 == 0) ? 0 : dp(6);
            clp.rightMargin = (i % 2 == 0) ? dp(6) : 0;
            clp.topMargin = dp(12);
            gridRow.addView(card, clp);
        }
        if (MainActivity.STYLES.length % 2 == 1 && gridRow != null) {
            View filler = new View(this);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(1), 1f);
            flp.leftMargin = dp(6);
            gridRow.addView(filler, flp);
        }
        column.addView(switchRow("editFx", "Edit FX", "Film grain, vignette, motion trails, RGB split on impact, beat punch. Off = clean.", true));
        column.addView(hairline());

        // ------------------------------------------------ Words
        column.addView(section("Words", null));
        column.addView(typeScaleRow());
        column.addView(switchRow("romanize", "Romanise Hindi", "Show Hindi lyrics in English letters (Hinglish), same timing.", true));
        column.addView(switchRow("caption", "Caption line", "The plain current line, very small, under or above the artwork.", true));
        column.addView(switchRow("vinyl", "Vinyl", "The album art turns as a record while the song plays.", true));
        column.addView(hairline());

        // ------------------------------------------------ Rhythm
        column.addView(section("Rhythm", "Tempo drives how fast words arrive and how the surface breathes."));
        column.addView(bpmRow());
        column.addView(switchRow("beatSync", "Beat swell", "The surface lifts gently on every beat.", true));
        column.addView(hairline());

        // ------------------------------------------------ Player
        String pinned = prefs.getString("playerPkg", "");
        String following = pinned == null || pinned.isEmpty() ? "Any active player" : MediaWatcher.seenLabel(prefs, pinned);
        column.addView(section("Player", "Now following: " + following + ". Any player works; pin one if several are open."));
        column.addView(playerRow("", "Any active player", "Whichever app is playing — SimpMusic, Spotify, YouTube Music, Poweramp…"));
        for (String pkg : MediaWatcher.seenPackages(prefs)) {
            column.addView(playerRow(pkg, MediaWatcher.seenLabel(prefs, pkg), pkg));
        }
        column.addView(hairline());

        // ------------------------------------------------ Lyrics
        column.addView(section("Lyrics", "Providers are queried at once. Word-timed lyrics win, then synced, then plain text."));
        for (int i = 0; i < LyricsRepository.PROVIDER_IDS.length; i++) {
            String id = LyricsRepository.PROVIDER_IDS[i];
            column.addView(switchRow("provider:" + id, LyricsRepository.PROVIDER_NAMES[i], LyricsRepository.PROVIDER_NOTES[i], providerOn(id)));
        }
        column.addView(lyricTools());
        column.addView(hairline());

        // ------------------------------------------------ About
        column.addView(section("About", null));
        TextView about = body("LyricMotion 4.0 — typography that breathes with the song.");
        column.addView(about);
        TextView src = body("Lyrics: LRCLIB, NetEase Cloud Music, Textyl, Lyrics.ovh. Fonts: Anton, Archivo Black, Instrument Serif, DM Serif Display, Rozha One, Khand, Mukta, Tiro Devanagari Hindi (SIL OFL).");
        src.setPadding(0, dp(6), 0, 0);
        src.setTextColor(FAINT);
        src.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        column.addView(src);
    }

    // ------------------------------------------------------------------ rows

    private final java.util.HashMap<String, FrameLayout> cardFrames = new java.util.HashMap<>();
    private final java.util.HashMap<String, TextView> cardTitles = new java.util.HashMap<>();

    /** A mode card: a rounded 14 dp still of the mode, a 1 dp gold border only when selected, its name underneath. */
    private View styleCard(final String id, String name, String desc, final int index, boolean selected, Vibe vibe) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);

        FrameLayout frame = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x00000000);
        bg.setCornerRadius(dp(14));
        if (selected) bg.setStroke(Math.max(1, dp(1)), GOLD);
        frame.setBackground(bg);
        int inset = selected ? dp(1) : 0;
        frame.setPadding(inset, inset, inset, inset);

        StageView pv = new StageView(this);
        pv.setStaticPreview(true);
        pv.setVinyl(false);
        pv.setCaptionLine(false);
        pv.setSongSeed(4242);
        pv.setPalette(Palette.fallback(4242));
        pv.setVibe(vibe);
        pv.setStyle(id);
        pv.setLyrics(new LyricLine[]{sampleLine()});
        pv.setClock(new MediaWatcher.Clock() {
            @Override
            public float positionSec() {
                return 1.9f;
            }
        });
        FrameLayout clip = new FrameLayout(this);
        clip.setClipToOutline(true);
        clip.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(13));
            }
        });
        clip.addView(pv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        frame.addView(clip, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        card.addView(frame, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(86)));
        cardFrames.put(id, frame);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTypeface(serif);
        t.setTextColor(selected ? IVORY : 0xCCEDE6DA);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setPadding(0, dp(8), 0, 0);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(t);
        cardTitles.put(id, t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTypeface(sans);
        d.setTextColor(MUTED);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        d.setMaxLines(2);
        d.setEllipsize(android.text.TextUtils.TruncateAt.END);
        d.setLineSpacing(dp(1), 1f);
        d.setPadding(0, dp(2), 0, 0);
        card.addView(d);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                prefs.edit().putInt("style", index).apply();
                for (String key : cardFrames.keySet()) {
                    boolean on = key.equals(id);
                    GradientDrawable b2 = new GradientDrawable();
                    b2.setColor(0x00000000);
                    b2.setCornerRadius(dp(14));
                    if (on) b2.setStroke(Math.max(1, dp(1)), GOLD);
                    FrameLayout f2 = cardFrames.get(key);
                    f2.setBackground(b2);
                    int ins = on ? dp(1) : 0;
                    f2.setPadding(ins, ins, ins, ins);
                    TextView tt = cardTitles.get(key);
                    if (tt != null) tt.setTextColor(on ? IVORY : 0xCCEDE6DA);
                }
            }
        });
        return card;
    }

    private View switchRow(final String key, String title, String note, boolean def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setMinimumHeight(dp(56));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTypeface(sansMed);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        texts.addView(t);
        if (note != null) {
            TextView d = new TextView(this);
            d.setText(note);
            d.setTypeface(sans);
            d.setTextColor(MUTED);
            d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            d.setPadding(0, dp(2), dp(8), 0);
            texts.addView(d);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        boolean on = key.startsWith("provider:") ? def : prefs.getBoolean(key, def);
        sw.setChecked(on);
        styleSwitch(sw);
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (key.startsWith("provider:")) {
                    setProvider(key.substring("provider:".length()), isChecked);
                } else {
                    prefs.edit().putBoolean(key, isChecked).apply();
                    if ("romanize".equals(key)) prefs.edit().putBoolean("lyrics_dirty", true).apply();
                }
            }
        });
        row.addView(sw, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        switches.put(key, sw);
        return row;
    }

    /** Overall type size: 60 % to 130 %, applied to every mode. */
    private View typeScaleRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(10));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("Type size");
        t.setTypeface(sansMed);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView val = new TextView(this);
        float saved = Math.max(0.6f, Math.min(1.3f, prefs.getFloat("typeScale", 1f)));
        val.setText(Math.round(saved * 100) + "%");
        val.setTypeface(sansMed);
        val.setTextColor(GOLD);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        head.addView(val);
        box.addView(head);

        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(70);
        sb.setProgress(Math.round((saved - 0.6f) / 0.7f * 70f));
        sb.setProgressTintList(ColorStateList.valueOf(GOLD));
        sb.setThumbTintList(ColorStateList.valueOf(GOLD));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x26FFFFFF));
        sb.setPadding(0, dp(6), 0, 0);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            private int lastTick = -99;

            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                float scale = 0.6f + 0.7f * progress / 70f;
                val.setText(Math.round(scale * 100) + "%");
                if (fromUser) {
                    prefs.edit().putFloat("typeScale", scale).apply();
                    if (Math.abs(progress - lastTick) >= 2) {   // a light tick every 2 % of the slider
                        lastTick = progress;
                        seekBar.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        box.addView(sb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView d = new TextView(this);
        d.setText("Makes every mode's type smaller or larger. 100% is the design size.");
        d.setTypeface(sans);
        d.setTextColor(MUTED);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        d.setPadding(0, dp(2), 0, 0);
        box.addView(d);
        return box;
    }

    /** Audio reactive: needs the microphone permission, off by default; silent fallback when refused. */
    private View audioRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(10));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("Audio reactive");
        t.setTypeface(sansMed);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean("audioReactive", false));
        sw.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD, 0x66EDE6DA}));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0x66C8A96A, 0x33FFFFFF}));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (!isChecked) {
                    prefs.edit().putBoolean("audioReactive", false).apply();
                    return;
                }
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    prefs.edit().putBoolean("audioReactive", true).apply();
                } else {
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 42);
                }
            }
        });
        row.addView(sw);
        box.addView(row);
        TextView d = new TextView(this);
        d.setText("Bass swells the surface and the beat punch, mids breathe the accent word, highs sparkle the grain. Needs microphone access to read the output mix; without it the tempo engine stays on.");
        d.setTypeface(sans);
        d.setTextColor(MUTED);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        d.setPadding(0, dp(4), 0, 0);
        box.addView(d);
        audioSwitch = sw;
        return box;
    }

    private Switch audioSwitch;

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean ok = requestCode == 42 && grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        prefs.edit().putBoolean("audioReactive", ok).apply();
        if (audioSwitch != null) audioSwitch.setChecked(ok);
        toast(ok ? "Audio reactive is on" : "Microphone access not granted — the tempo engine stays on");
    }

    private View bpmRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText("Tempo");
        t.setTypeface(sansMed);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        bpmNote = new TextView(this);
        bpmNote.setText("Beats per minute. Empty = estimated from the sung pace.");
        bpmNote.setTypeface(sans);
        bpmNote.setTextColor(MUTED);
        bpmNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(t);
        texts.addView(bpmNote);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        bpmField = new EditText(this);
        bpmField.setInputType(InputType.TYPE_CLASS_NUMBER);
        bpmField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        bpmField.setTextColor(IVORY);
        bpmField.setTypeface(sansMed);
        bpmField.setGravity(Gravity.CENTER);
        bpmField.setSingleLine(true);
        bpmField.setHintTextColor(FAINT);
        bpmField.setHint("auto");
        bpmField.setBackground(rounded(0x14FFFFFF, 1, 0x26FFFFFF, dp(10)));
        bpmField.setPadding(dp(10), dp(8), dp(10), dp(8));
        float saved = prefs.getFloat("bpm", 0f);
        if (saved > 0f) bpmField.setText(String.valueOf(Math.round(saved)));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(74), LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.rightMargin = dp(8);
        row.addView(bpmField, flp);

        TextView tap = smallButton("Tap");
        tap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = SystemClock.uptimeMillis();
                if (!taps.isEmpty() && now - taps.get(taps.size() - 1) > 2500) taps.clear();
                taps.add(now);
                if (taps.size() > 6) taps.remove(0);
                if (taps.size() >= 2) {
                    long total = taps.get(taps.size() - 1) - taps.get(0);
                    float bpm = 60000f * (taps.size() - 1) / Math.max(1, total);
                    int b = Math.round(bpm);
                    if (b >= 40 && b <= 220) {
                        bpmField.setText(String.valueOf(b));
                        saveBpm(b);
                    }
                }
            }
        });
        row.addView(tap);
        bpmField.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) commitBpm();
            }
        });
        return row;
    }

    private void commitBpm() {
        String s = bpmField.getText().toString().trim();
        int b = 0;
        try {
            b = Integer.parseInt(s);
        } catch (Exception ignored) {
        }
        if (b < 40 || b > 220) b = 0;
        saveBpm(b);
    }

    private void saveBpm(int b) {
        prefs.edit().putFloat("bpm", b).apply();
        bpmNote.setText(b > 0 ? "Tempo set to " + b + " BPM." : "Beats per minute. Empty = estimated from the sung pace.");
    }

    private View lyricTools() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, 0);

        TextView head = new TextView(this);
        head.setText("Sync and manual lyrics for the current song");
        head.setTypeface(sansMed);
        head.setTextColor(IVORY);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        head.setPadding(0, dp(8), 0, dp(8));
        box.addView(head);

        LinearLayout syncRow = new LinearLayout(this);
        syncRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView minus = smallButton("− 0.25 s");
        TextView reset = smallButton("Reset");
        TextView plus = smallButton("+ 0.25 s");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nudge(-0.25f);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nudge(0.25f);
            }
        });
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSync(0f);
            }
        });
        LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        m.rightMargin = dp(8);
        syncRow.addView(minus, m);
        syncRow.addView(reset, m);
        syncRow.addView(plus, m);
        box.addView(syncRow);

        LinearLayout fileRow = new LinearLayout(this);
        fileRow.setOrientation(LinearLayout.HORIZONTAL);
        fileRow.setPadding(0, dp(12), 0, 0);
        TextView load = smallButton("Load .lrc file");
        TextView paste = smallButton("Paste lyrics");
        TextView auto = smallButton("Automatic");
        TextView wrong = smallButton("Wrong lyrics? Search");
        wrong.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSearchDialog();
            }
        });
        load.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLrcFile();
            }
        });
        paste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteLyrics();
            }
        });
        auto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TrackInfo t = lastTrack();
                if (t == null) {
                    toast("Play a song first");
                    return;
                }
                repo.clearManual(t);
                prefs.edit().putBoolean("lyrics_dirty", true).apply();
                toast("Back to automatic lyrics");
            }
        });
        fileRow.addView(load, m);
        fileRow.addView(paste, m);
        fileRow.addView(auto, m);
        box.addView(fileRow);
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setPadding(0, dp(8), 0, 0);
        searchRow.addView(wrong, m);
        box.addView(searchRow);

        TextView note = body("Manual lyrics are kept per song and always win over the providers.");
        note.setTextColor(FAINT);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(0, dp(10), 0, 0);
        box.addView(note);
        return box;
    }

    // ------------------------------------------------------------------ actions

    private TrackInfo lastTrack() {
        String title = prefs.getString("last_title", "");
        if (title.isEmpty()) return null;
        return new TrackInfo(title, prefs.getString("last_artist", ""), "", prefs.getLong("last_duration", 0), null, "", prefs.getString("last_genre", ""));
    }

    private String syncKey(TrackInfo t) {
        return "sync_" + t.key().hashCode();
    }

    private void nudge(float d) {
        TrackInfo t = lastTrack();
        if (t == null) return;
        setSync(prefs.getFloat(syncKey(t), 0f) + d);
    }

    private void setSync(float v) {
        TrackInfo t = lastTrack();
        if (t == null) return;
        v = Math.max(-6f, Math.min(6f, v));
        prefs.edit().putFloat(syncKey(t), v).apply();
        toast(String.format(java.util.Locale.US, "Lyrics shifted %+.2f s", v));
    }

    private void pickLrcFile() {
        if (lastTrack() == null) {
            toast("Play a song first");
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_LRC);
        } catch (Exception e) {
            toast("No file picker available: " + e.getMessage());
        }
    }

    private void pasteLyrics() {
        final TrackInfo t = lastTrack();
        if (t == null) {
            toast("Play a song first");
            return;
        }
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(6);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setHint("[00:12.34] first line\n[00:15.80] second line");
        et.setTextColor(IVORY);
        et.setHintTextColor(FAINT);
        et.setPadding(dp(20), dp(12), dp(20), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Paste lyrics (LRC with timings, or plain)")
                .setView(et)
                .setPositiveButton("Use", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String text = et.getText().toString();
                        if (text.trim().isEmpty()) return;
                        LyricsRepository.Result r = repo.saveManual(t, text);
                        if (r == null) toast("Those lyrics have no usable lines");
                        else {
                            prefs.edit().putBoolean("lyrics_dirty", true).apply();
                            toast(r.synced ? "Lyrics loaded" : "Lyrics loaded — timing is estimated");
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_LRC || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        TrackInfo t = lastTrack();
        if (uri == null || t == null) return;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                toast("Could not open that file");
                return;
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            LyricsRepository.Result r = repo.saveManual(t, new String(bo.toByteArray(), "UTF-8"));
            if (r == null) {
                toast("Those lyrics have no usable lines");
            } else {
                prefs.edit().putBoolean("lyrics_dirty", true).apply();
                toast(r.synced ? "Lyrics loaded" : "Lyrics loaded — timing is estimated");
            }
        } catch (Exception e) {
            toast("Could not read that file: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ providers

    private boolean providerOn(String id) {
        String s = prefs.getString("providers", null);
        if (s == null) return true;
        for (String p : s.split(",")) if (id.equals(p.trim())) return true;
        return false;
    }

    private void setProvider(String id, boolean on) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        String s = prefs.getString("providers", null);
        if (s == null) {
            for (String p : LyricsRepository.PROVIDER_IDS) set.add(p);
        } else {
            for (String p : s.split(",")) if (!p.trim().isEmpty()) set.add(p.trim());
        }
        if (on) set.add(id);
        else set.remove(id);
        if (set.isEmpty()) {
            toast("Keep at least one provider on");
            Switch sw = switches.get("provider:" + id);
            if (sw != null) sw.setChecked(true);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String p : LyricsRepository.PROVIDER_IDS) {
            if (!set.contains(p)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(p);
        }
        prefs.edit().putString("providers", sb.toString()).putBoolean("lyrics_dirty", true).apply();
    }

    /** Quiet header: what is playing, which app is being followed, which mode is set. */
    private View nowPlayingHeader() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(20), 0, dp(4));

        TextView eyebrow = label("NOW PLAYING", GOLD, 10, 0.24f);
        box.addView(eyebrow);

        String title = prefs.getString("last_title", "");
        TextView t = new TextView(this);
        t.setText(title == null || title.isEmpty() ? "Nothing playing yet" : title);
        t.setTypeface(serif);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, dp(6), 0, 0);
        box.addView(t);

        String artist = prefs.getString("last_artist", "");
        if (artist != null && !artist.isEmpty()) {
            TextView a = new TextView(this);
            a.setText(artist);
            a.setTypeface(sans);
            a.setTextColor(MUTED);
            a.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            box.addView(a);
        }

        String pinned = prefs.getString("playerPkg", "");
        String following = pinned == null || pinned.isEmpty() ? "Any active player" : MediaWatcher.seenLabel(prefs, pinned);
        int styleIndex = Math.max(0, Math.min(MainActivity.STYLES.length - 1, prefs.getInt("style", 0)));
        TextView meta = new TextView(this);
        meta.setText(following + "   ·   " + Scene.displayName(MainActivity.STYLES[styleIndex]));
        meta.setTypeface(sansMed);
        meta.setTextColor(GOLD);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        meta.setLetterSpacing(0.08f);
        meta.setPadding(0, dp(10), 0, dp(2));
        box.addView(meta);
        return box;
    }

    private View playerRow(final String pkg, String title, String note) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.setMinimumHeight(dp(52));
        row.setClickable(true);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTypeface(sansMed);
        t.setTextColor(IVORY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        texts.addView(t);
        TextView d = new TextView(this);
        d.setText(note);
        d.setTypeface(sans);
        d.setTextColor(MUTED);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(d);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView check = new TextView(this);
        boolean on = pkg.equals(prefs.getString("playerPkg", ""));
        check.setText(on ? "✓" : "");
        check.setTextColor(GOLD);
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        check.setPadding(dp(10), 0, dp(2), 0);
        row.addView(check);
        playerChecks.put(pkg, check);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString("playerPkg", pkg).apply();
                for (String k : playerChecks.keySet()) playerChecks.get(k).setText(k.equals(pkg) ? "✓" : "");
            }
        });
        return row;
    }

    /** "Wrong lyrics? Search": free-text search on LRCLIB + NetEase, pick the right hit, pin it. */
    private void openSearchDialog() {
        final TrackInfo t = lastTrack();
        if (t == null) {
            toast("Play a song first");
            return;
        }
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText((t.title + " " + t.artist).trim());
        et.setTextColor(IVORY);
        et.setHintTextColor(FAINT);
        et.setPadding(dp(22), dp(12), dp(22), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Search lyrics")
                .setView(et)
                .setPositiveButton("Search", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        runSearch(et.getText().toString().trim());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runSearch(final String query) {
        if (query.isEmpty()) return;
        toast("Searching…");
        repo.search(query, new LyricsRepository.SearchCallback() {
            @Override
            public void onResults(final List<LyricsRepository.Match> matches) {
                if (matches.isEmpty()) {
                    toast("No matches for \"" + query + "\"");
                    return;
                }
                String[] labels = new String[matches.size()];
                for (int i = 0; i < matches.size(); i++) {
                    LyricsRepository.Match m = matches.get(i);
                    String mark = m.synced ? (m.wordTimed ? "◆ " : "◇ ") : "· ";
                    String dur = m.durationSec > 0 ? "  " + Math.round(m.durationSec) + "s" : "";
                    labels[i] = mark + m.title + " — " + m.artist + dur + "  (" + ("netease".equals(m.source) ? "NetEase" : "LRCLIB") + ")";
                }
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Pick the right lyrics   ◆ word-timed  ◇ synced  · plain")
                        .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which) {
                                LyricsRepository.Result r = repo.pin(lastTrack(), matches.get(which));
                                if (r == null) {
                                    toast("That match has no usable lyrics");
                                    return;
                                }
                                prefs.edit().putBoolean("lyrics_dirty", true).apply();
                                toast("Pinned to this song");
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
    }

    // ------------------------------------------------------------------ small pieces

    private LyricLine sampleLine() {
        String[] w = {"We", "are", "only", "getting", "started"};
        LyricWord[] words = new LyricWord[w.length];
        for (int i = 0; i < w.length; i++) words[i] = new LyricWord(w[i], 0.05f + i * 0.09f, 0.13f + i * 0.09f);
        return new LyricLine("We are only getting started", 0f, 6f, words, "en", 1, null);
    }

    private Vibe previewVibe() {
        // a warm default, paced and scaled like the current settings
        Vibe v = Vibe.of(Vibe.WARM);
        float bpm = prefs.getFloat("bpm", 0f);
        if (bpm > 0f) v = v.withBpm(bpm);
        return v.withTypeScale(prefs.getFloat("typeScale", 1f));
    }

    private TextView label(String text, int color, int sizeSp, float spacing) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTypeface(sansMed);
        t.setLetterSpacing(spacing);
        return t;
    }

    private View section(String title, String sub) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(28), 0, dp(6));
        box.addView(label(title.toUpperCase(), GOLD, 11, 0.22f));
        if (sub != null) {
            TextView d = new TextView(this);
            d.setText(sub);
            d.setTypeface(serifItalic);
            d.setTextColor(MUTED);
            d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            d.setPadding(0, dp(4), 0, dp(6));
            box.addView(d);
        }
        return box;
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(HAIR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(sans);
        t.setTextColor(MUTED);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    private TextView smallButton(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(IVORY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(sansMed);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setMinHeight(dp(44));
        tv.setBackground(rounded(0x14FFFFFF, 1, 0x2EEDE6DA, dp(22)));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private GradientDrawable rounded(int fill, int strokeW, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        g.setStroke(Math.max(1, dp(strokeW)), stroke);
        return g;
    }

    private void styleSwitch(Switch sw) {
        sw.setShowText(false);
        sw.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD, 0xFF6B655D}));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0x59C8A96A, 0x26FFFFFF}));
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
