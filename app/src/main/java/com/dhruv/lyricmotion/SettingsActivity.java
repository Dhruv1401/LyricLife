package com.dhruv.lyricmotion;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.dhruv.lyricmotion.core.Backdrop;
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
 * Settings as a control panel: a compact header, four segmented tabs (Look · Words · Rhythm ·
 * Lyrics), grouped trays, custom capsule switches and pill sliders, a tap-tempo pad, and a live
 * mini stage that follows every change. Inter throughout; the accent comes from the playing song.
 * All preference keys are the ones MainActivity and StageView already read.
 */
public class SettingsActivity extends Activity {
    private static final int REQ_LRC = 51;
    private static final int REQ_AUDIO = 42;

    // surface steps (no pure black) and text tones
    private static final int BG = 0xFF0E0E10;
    private static final int CARD = 0xFF17171A;
    private static final int ELEV = 0xFF26262B;
    private static final int PILL = 0xFF222226;
    private static final int TEXT = 0xFFF2F2F4;
    private static final int SUB = 0xFF8E8E93;
    private static final int HEAD = 0xFF787880;
    private static final int HAIR = 0x14FFFFFF;
    private static final int TRACK_OFF = 0xFF2A2A2F;

    private static final String[] STYLE_DESC = {
            "Infinite canvas; the camera travels line to line.",
            "Two tilted words, a curve between them, dotted arcs.",
            "Rows at different tilts, flying in with a zoom.",
            "A collage of words, pushed apart, some vertical.",
            "Editorial cover: full-bleed rows, accent wipe, watermark.",
            "3D stage: words swing in and settle at depths.",
            "All-caps block stack; words slam in, hero in a box.",
            "Hero word cut in two halves, whipping in from both sides.",
            "Strip slicing, RGB split and glyph scramble.",
            "Hero word as an outline repeat stack, beat pulse.",
            "Serif + italic hero, tracking tightens, rack focus.",
            "The page whips in rotated 90° and snaps square.",
            "iMessage thread: bubbles, typing dots, 3D page tilt.",
            "One continuous vine; the camera follows it.",
            "One word at a time, with a karaoke row below.",
            "The 2.0 auto: drift, angle, graph, solo.",
            "The 1.0 auto, with its blurred cover backdrop.",
    };

    private static final String[] TABS = {"Look", "Words", "Rhythm", "Lyrics"};
    private static final String[] CATS = {"All", "Editorial", "AMV", "Classic"};

    private SharedPreferences prefs;
    private LyricsRepository repo;
    private Typeface inter, interMed, interSemi;
    private int accent = 0xFFE4E4E7;

    private int tab = 0;
    private String cat = "All";
    private LinearLayout tabContent;
    private ScrollView scroll;
    private final TextView[] tabViews = new TextView[4];
    private final LinearLayout[] tabPills = new LinearLayout[4];

    private FrameLayout previewWrap;
    private StageView preview;

    private final List<Long> taps = new ArrayList<>();
    private TextView bpmBig, bpmNote;
    private TextView syncRead;
    private final HashMap<String, Toggle> toggles = new HashMap<>();
    private Toggle audioToggle;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("lyricmotion", MODE_PRIVATE);
        repo = new LyricsRepository(this);
        inter = typeface("fonts/Inter.ttf", 400);
        interMed = typeface("fonts/Inter.ttf", 500);
        interSemi = typeface("fonts/Inter.ttf", 600);
        accent = readAccent();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(buildHeader());
        root.addView(buildTabs());

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        tabContent = new LinearLayout(this);
        tabContent.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        tabContent.setPadding(pad, dp(4), pad, dp(48));
        scroll.addView(tabContent, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        setContentView(root);

        selectTab(0, false);
        if (getIntent() != null && getIntent().getBooleanExtra("openSearch", false)) {
            selectTab(3, false);
            tabContent.post(new Runnable() {
                @Override
                public void run() {
                    openSearchDialog();
                }
            });
        }
    }

    private int readAccent() {
        int a = getIntent() != null ? getIntent().getIntExtra("accent", 0xFFE4E4E7) : 0xFFE4E4E7;
        a |= 0xFF000000;
        float lum = Palette.luminance(a);
        if (lum < 0.50f) a = mix(a, 0xFFF2F2F4, (0.50f - lum) / 0.50f * 0.55f);
        return a;
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private Typeface typeface(String path, int weight) {
        try {
            Typeface base = Typeface.createFromAsset(getAssets(), path);
            if (weight == 400) return base;
            return Typeface.create(base, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        } catch (Throwable e) {
            return Typeface.create("sans-serif", weight >= 500 ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    // ------------------------------------------------------------------ header + tabs

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(16), 0);
        bar.setMinimumHeight(dp(56));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextColor(TEXT);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        back.setTypeface(inter);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setClickable(true);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText("Controls");
        t.setTypeface(interSemi);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titles.addView(t);
        String song = prefs.getString("last_title", "");
        TextView s = new TextView(this);
        s.setText(song == null || song.isEmpty() ? "Nothing playing" : song);
        s.setTypeface(inter);
        s.setTextColor(SUB);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s.setMaxLines(1);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(s);
        bar.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
    }

    private View buildTabs() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setPadding(dp(16), dp(2), dp(16), dp(10));
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(roundRect(CARD, 14, 0, HAIR));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout pill = new LinearLayout(this);
            pill.setGravity(Gravity.CENTER);
            TextView tv = new TextView(this);
            tv.setText(TABS[i]);
            tv.setTypeface(interMed);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tv.setGravity(Gravity.CENTER);
            pill.addView(tv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            pill.setMinimumHeight(dp(40));
            pill.setClickable(true);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (tab != idx) selectTab(idx, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            seg.addView(pill, lp);
            tabPills[i] = pill;
            tabViews[i] = tv;
        }
        wrap.addView(seg, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    private void selectTab(final int i, boolean animate) {
        tab = i;
        for (int k = 0; k < 4; k++) {
            boolean on = k == i;
            tabPills[k].setBackground(on ? roundRect(ELEV, 10, 0, 0) : null);
            tabViews[k].setTextColor(on ? accent : SUB);
        }
        if (!animate) {
            buildTabContent();
            return;
        }
        tabContent.animate().cancel();
        tabContent.animate().alpha(0f).setDuration(90).withEndAction(new Runnable() {
            @Override
            public void run() {
                buildTabContent();
                tabContent.setAlpha(0f);
                tabContent.animate().alpha(1f).setDuration(180).start();
            }
        }).start();
        scroll.scrollTo(0, 0);
    }

    private void buildTabContent() {
        tabContent.removeAllViews();
        toggles.clear();
        audioToggle = null;
        if (previewWrap != null && previewWrap.getParent() != null) {
            ((ViewGroup) previewWrap.getParent()).removeView(previewWrap);
        }
        try {
            if (tab == 0) buildLook();
            else if (tab == 1) buildWords();
            else if (tab == 2) buildRhythm();
            else buildLyrics();
        } catch (Throwable e) {
            android.util.Log.e("LyricMotion", "settings tab " + tab + " failed", e);
            tabContent.removeAllViews();
            tabContent.addView(fallbackError(e));
        }
    }

    /** If a tab cannot be built, show what happened and a plain way out instead of crashing. */
    private View fallbackError(Throwable e) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(24), 0, 0);
        TextView t = new TextView(this);
        t.setText("This tab could not be drawn.");
        t.setTypeface(interMed);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        box.addView(t);
        TextView d = new TextView(this);
        d.setText(String.valueOf(e));
        d.setTypeface(inter);
        d.setTextColor(SUB);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        d.setPadding(0, dp(8), 0, dp(16));
        box.addView(d);
        TextView close = smallButton("Back to the stage");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        box.addView(close, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return box;
    }

    // ------------------------------------------------------------------ Look tab

    private void buildLook() {
        attachPreview();
        tabContent.addView(sectionHead("Mode"));
        // category filter pills
        LinearLayout cats = new LinearLayout(this);
        cats.setOrientation(LinearLayout.HORIZONTAL);
        cats.setPadding(0, dp(2), 0, dp(10));
        for (final String c : CATS) {
            TextView p = new TextView(this);
            p.setText(c);
            p.setTypeface(interMed);
            p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            p.setTextColor(c.equals(cat) ? BG : TEXT);
            p.setGravity(Gravity.CENTER);
            p.setPadding(dp(14), dp(8), dp(14), dp(8));
            p.setBackground(roundRect(c.equals(cat) ? accent : ELEV, 18, 0, 0));
            p.setClickable(true);
            p.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cat = c;
                    buildTabContent();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            cats.addView(p, lp);
        }
        tabContent.addView(cats);

        String cur = MainActivity.STYLES[Math.max(0, Math.min(MainActivity.STYLES.length - 1, prefs.getInt("style", 0)))];
        Vibe v = previewVibe();
        LinearLayout row = null;
        int shown = 0;
        int total = MainActivity.STYLES.length;
        int match = 0;
        for (int i = 0; i < total; i++) if (catMatches(MainActivity.STYLES[i])) match++;
        for (int i = 0; i < total; i++) {
            final String id = MainActivity.STYLES[i];
            if (!catMatches(id)) continue;
            if (shown % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(12);
                tabContent.addView(row, rlp);
            }
            View card = modeCard(id, Scene.displayName(id), STYLE_DESC[i], i, id.equals(cur), v);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = (shown % 2 == 0) ? 0 : dp(6);
            clp.rightMargin = (shown % 2 == 0) ? dp(6) : 0;
            row.addView(card, clp);
            shown++;
        }
        if (shown % 2 == 1 && row != null) {
            View filler = new View(this);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(1), 1f);
            flp.leftMargin = dp(6);
            row.addView(filler, flp);
        }

        tabContent.addView(sectionHead("Effects"));
        LinearLayout tray = tray();
        tray.addView(toggleRow("editFx", "Edit FX", "Grain, vignette, trails, RGB split, beat punch", true, null));
        tabContent.addView(tray);

        buildBackgroundSection();
    }

    private static final String[] BG_CHIPS = {"Auto", "Liquid", "Mesh", "Glass", "Lines", "Light", "Plasma", "Ink", "Satin"};

    private TextView chip(String label, boolean on) {
        TextView p = new TextView(this);
        p.setText(label);
        p.setTypeface(interMed);
        p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        p.setTextColor(on ? BG : TEXT);
        p.setGravity(Gravity.CENTER);
        p.setPadding(dp(14), dp(8), dp(14), dp(8));
        p.setBackground(roundRect(on ? accent : ELEV, 18, 0, 0));
        p.setClickable(true);
        return p;
    }

    private android.widget.HorizontalScrollView chipRow() {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        return hs;
    }

    private void buildBackgroundSection() {
        tabContent.addView(sectionHead("Background"));
        final int cur = prefs.getInt("backdrop", -1);
        android.widget.HorizontalScrollView hs = chipRow();
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(2), dp(8), dp(10));
        for (int i = 0; i < BG_CHIPS.length; i++) {
            final int val = i == 0 ? -1 : i - 1;
            TextView p = chip(BG_CHIPS[i], val == cur);
            p.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    prefs.edit().putInt("backdrop", val).apply();
                    buildTabContent();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            chips.addView(p, lp);
        }
        hs.addView(chips);
        tabContent.addView(hs);

        LinearLayout tray = tray();
        // colour source: album art or a preset gradient
        final int src = prefs.getInt("bgSource", 0);
        LinearLayout srcRow = new LinearLayout(this);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        srcRow.setPadding(0, dp(8), 0, dp(4));
        TextView alb = chip("Album art", src == 0);
        alb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putInt("bgSource", 0).apply();
                buildTabContent();
            }
        });
        TextView cus = chip("Custom gradient", src == 1);
        cus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putInt("bgSource", 1).apply();
                buildTabContent();
            }
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp1.rightMargin = dp(8);
        srcRow.addView(alb, lp1);
        srcRow.addView(cus);
        tray.addView(srcRow);

        if (src == 1) {
            android.widget.HorizontalScrollView ps = chipRow();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(6), dp(8), dp(8));
            final int ca = prefs.getInt("bgA", 0xFFFFD9C2);
            for (int k = 0; k < Backdrop.PRESETS.length; k++) {
                final int[] pr = Backdrop.PRESETS[k];
                TextView p = chip(Backdrop.PRESET_NAMES[k], ca == pr[0]);
                p.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        prefs.edit().putInt("bgA", pr[0]).putInt("bgB", pr[1]).putInt("bgC", pr[2]).apply();
                        refreshPreview();
                        buildTabContent();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(8);
                row.addView(p, lp);
            }
            ps.addView(row);
            tray.addView(ps);
        }

        // flow and intensity
        final float flow = Math.max(0.5f, Math.min(2f, prefs.getFloat("bgFlow", 1f)));
        final TextView flowPill = valuePill(String.format(java.util.Locale.US, "%.1f×", flow));
        Slider fs = new Slider(this, (flow - 0.5f) / 1.5f);
        fs.detent = 1f / 3f;
        fs.listener = new OnSlide() {
            @Override
            public void onSlide(float f, boolean fromUser) {
                float v = 0.5f + 1.5f * f;
                flowPill.setText(String.format(java.util.Locale.US, "%.1f×", v));
                if (fromUser) {
                    prefs.edit().putFloat("bgFlow", v).apply();
                    refreshPreview();
                }
            }
        };
        tray.addView(rowWithControl("Flow", "How fast the background moves", flowPill, fs));

        final float inten = Math.max(0.5f, Math.min(1.5f, prefs.getFloat("bgIntensity", 1f)));
        final TextView intPill = valuePill(String.format(java.util.Locale.US, "%.1f×", inten));
        Slider is = new Slider(this, (inten - 0.5f) / 1.0f);
        is.detent = 0.5f;
        is.listener = new OnSlide() {
            @Override
            public void onSlide(float f, boolean fromUser) {
                float v = 0.5f + 1.0f * f;
                intPill.setText(String.format(java.util.Locale.US, "%.1f×", v));
                if (fromUser) {
                    prefs.edit().putFloat("bgIntensity", v).apply();
                    refreshPreview();
                }
            }
        };
        tray.addView(rowWithControl("Intensity", "How strong the colour is", intPill, is));
        tabContent.addView(tray);
    }

    private boolean catMatches(String id) {
        if ("All".equals(cat)) return true;
        if ("AMV".equals(cat)) return "impact".equals(id) || "slice".equals(id) || "glitch".equals(id) || "echo".equals(id) || "whip".equals(id);
        if ("Editorial".equals(cat)) return "poster".equals(id) || "depth".equals(id) || "cinema".equals(id) || "drift".equals(id) || "angle".equals(id);
        return !catMatches0(id);
    }

    private boolean catMatches0(String id) {
        return "impact".equals(id) || "slice".equals(id) || "glitch".equals(id) || "echo".equals(id) || "whip".equals(id)
                || "poster".equals(id) || "depth".equals(id) || "cinema".equals(id) || "drift".equals(id) || "angle".equals(id);
    }

    private View modeCard(final String id, String name, String desc, final int index, boolean selected, Vibe vibe) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(roundRect(0x00000000, 14, selected ? 2 : 0, selected ? accent : 0));
        int inset = selected ? dp(2) : 0;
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
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        clip.addView(pv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        frame.addView(clip, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (selected) {
            TextView dot = new TextView(this);
            dot.setText("\u2713");
            dot.setTextColor(BG);
            dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            dot.setTypeface(interSemi);
            dot.setGravity(Gravity.CENTER);
            dot.setBackground(roundRect(accent, 10, 0, 0));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END);
            dlp.topMargin = dp(8);
            dlp.rightMargin = dp(8);
            frame.addView(dot, dlp);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(84));
        card.addView(frame, flp);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTypeface(interMed);
        t.setTextColor(selected ? accent : TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(0, dp(8), 0, 0);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTypeface(inter);
        d.setTextColor(SUB);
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
                buildTabContent();
            }
        });
        return card;
    }

    // ------------------------------------------------------------------ Words tab

    private void buildWords() {
        attachPreview();
        tabContent.addView(sectionHead("Type size"));
        LinearLayout sizeTray = tray();
        final float saved = Math.max(0.6f, Math.min(1.3f, prefs.getFloat("typeScale", 1f)));
        final TextView valuePill = valuePill(Math.round(saved * 100) + "%");
        Slider sl = new Slider(this, (saved - 0.6f) / 0.7f);
        sl.detent = (1.0f - 0.6f) / 0.7f;                 // 100 %
        sl.listener = new OnSlide() {
            @Override
            public void onSlide(float f, boolean fromUser) {
                float scale = 0.6f + 0.7f * f;
                valuePill.setText(Math.round(scale * 100) + "%");
                if (fromUser) {
                    prefs.edit().putFloat("typeScale", scale).apply();
                    refreshPreview();
                }
            }
        };
        sizeTray.addView(rowWithControl("Overall type scale", "Every mode, 60 % to 130 %", valuePill, sl));
        tabContent.addView(sizeTray);

        tabContent.addView(sectionHead("Words"));
        LinearLayout tray2 = tray();
        tray2.addView(toggleRow("romanize", "Romanise Hindi", "Devanagari lines shown in Hinglish", true, new Runnable() {
            @Override
            public void run() {
                prefs.edit().putBoolean("lyrics_dirty", true).apply();
            }
        }));
        tray2.addView(divider());
        tray2.addView(toggleRow("caption", "Caption line", "The plain current line, small, near the art", true, new Runnable() {
            @Override
            public void run() {
                refreshPreview();
            }
        }));
        tray2.addView(divider());
        tray2.addView(toggleRow("vinyl", "Vinyl", "The record turning over the cover's corner", true, new Runnable() {
            @Override
            public void run() {
                refreshPreview();
            }
        }));
        tabContent.addView(tray2);
    }

    // ------------------------------------------------------------------ Rhythm tab

    private void buildRhythm() {
        tabContent.addView(sectionHead("Tempo"));
        LinearLayout tray = tray();

        final float bpmNow = prefs.getFloat("bpm", 0f);
        final TextView pad = new TextView(this);
        pad.setGravity(Gravity.CENTER);
        pad.setTypeface(interSemi);
        pad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        pad.setFontFeatureSettings("tnum");
        pad.setTextColor(TEXT);
        pad.setText(bpmNow > 0 ? String.valueOf(Math.round(bpmNow)) : "--");
        pad.setPadding(0, dp(18), 0, dp(18));
        pad.setBackground(roundRect(ELEV, 16, 1, HAIR));
        pad.setClickable(true);
        pad.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTempoTap(v, pad);
            }
        });
        tray.addView(pad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        bpmBig = pad;

        bpmNote = new TextView(this);
        bpmNote.setTypeface(inter);
        bpmNote.setTextColor(SUB);
        bpmNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bpmNote.setPadding(0, dp(8), 0, dp(4));
        bpmNote.setText(bpmNow > 0 ? "Tap to the beat to change it" : "Tap the pad on the beat — or leave it, estimated from the song");
        tray.addView(bpmNote);

        LinearLayout stepRow = new LinearLayout(this);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        stepRow.setGravity(Gravity.CENTER_VERTICAL);
        stepRow.setPadding(0, dp(8), 0, 0);
        TextView minus = pillButton("\u2212 5");
        TextView reset = pillButton("Auto");
        TextView plus = pillButton("+ 5");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stepBpm(-5);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stepBpm(5);
            }
        });
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveBpm(0);
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        plp.rightMargin = dp(8);
        stepRow.addView(minus, plp);
        LinearLayout.LayoutParams rlp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rlp2.leftMargin = dp(4);
        rlp2.rightMargin = dp(4);
        stepRow.addView(reset, rlp2);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        qlp.leftMargin = dp(8);
        stepRow.addView(plus, qlp);
        tray.addView(stepRow);
        tabContent.addView(tray);

        tabContent.addView(sectionHead("Feel"));
        LinearLayout tray2 = tray();
        tray2.addView(toggleRow("beatSync", "Beat swell", "The surface breathes on every beat", true, null));
        tray2.addView(divider());
        tray2.addView(toggleRow("audioReactive", "Audio reactive", "Bass, mids and highs from the output mix (needs microphone)", false, null));
        tray2.addView(divider());
        tray2.addView(toggleRow("aod", "AOD \u2014 always-on black", "Everything fades to black; slow dim lyrics for a stand or a screen share. The screen stays awake", false, null));
        tabContent.addView(tray2);
    }

    private void onTempoTap(View pad, TextView big) {
        pad.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        long now = android.os.SystemClock.uptimeMillis();
        if (!taps.isEmpty() && now - taps.get(taps.size() - 1) > 2500L) taps.clear();
        taps.add(now);
        if (taps.size() > 8) taps.remove(0);
        // press pulse
        pad.animate().scaleX(0.96f).scaleY(0.96f).setDuration(60).withEndAction(new Runnable() {
            @Override
            public void run() {
                pad.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(new OvershootInterpolator(1.6f)).start();
            }
        }).start();
        if (taps.size() >= 2) {
            float sum = 0f;
            for (int i = 1; i < taps.size(); i++) sum += taps.get(i) - taps.get(i - 1);
            float avg = sum / (taps.size() - 1);
            int b = Math.round(60000f / avg);
            if (b >= 40 && b <= 220) saveBpm(b);
        }
    }

    private void stepBpm(int delta) {
        float cur = prefs.getFloat("bpm", 0f);
        int base = cur > 0 ? Math.round(cur) : 0;
        if (base == 0 && delta < 0) base = 105;
        if (base == 0 && delta > 0) base = 95;
        int b = base + delta;
        if (b < 40 || b > 220) b = Math.max(40, Math.min(220, b));
        saveBpm(b);
    }

    private void saveBpm(int b) {
        prefs.edit().putFloat("bpm", b).apply();
        if (bpmBig != null) bpmBig.setText(b > 0 ? String.valueOf(b) : "--");
        if (bpmNote != null) bpmNote.setText(b > 0 ? "Tap to the beat to change it" : "Tap the pad on the beat — or leave it, estimated from the song");
        refreshPreview();
    }

    // ------------------------------------------------------------------ Lyrics tab

    private void buildLyrics() {
        tabContent.addView(sectionHead("Sync"));
        LinearLayout syncTray = tray();
        final LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(roundRect(ELEV, 12, 0, 0));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        TextView minus = segButton("\u2212 0.25 s");
        syncRead = segButton("0.00 s");
        TextView plus = segButton("+ 0.25 s");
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
        syncRead.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSync(0f);
            }
        });
        seg.addView(minus, new LinearLayout.LayoutParams(0, dp(40), 1f));
        seg.addView(syncRead, new LinearLayout.LayoutParams(0, dp(40), 1f));
        seg.addView(plus, new LinearLayout.LayoutParams(0, dp(40), 1f));
        syncTray.addView(seg, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView syncNote = note("Nudge the lyrics if they run early or late. Tap the centre to reset.");
        syncTray.addView(syncNote);
        tabContent.addView(syncTray);
        updateSyncRead();

        tabContent.addView(sectionHead("Providers"));
        LinearLayout pTray = tray();
        boolean first = true;
        for (String id : LyricsRepository.PROVIDER_IDS) {
            if (!first) pTray.addView(divider());
            first = false;
            pTray.addView(providerRow(id));
        }
        tabContent.addView(pTray);

        tabContent.addView(sectionHead("Lyrics for this song"));
        LinearLayout tTray = tray();
        TextView row1 = smallButton("Load .lrc / .ttml file");
        row1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLrcFile();
            }
        });
        TextView row2 = smallButton("Paste lyrics");
        row2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteLyrics();
            }
        });
        TextView row3 = smallButton("Wrong lyrics? Search");
        row3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSearchDialog();
            }
        });
        TextView row4 = smallButton("Back to automatic");
        row4.setOnClickListener(new View.OnClickListener() {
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
        tTray.addView(buttonRow(row1, row2));
        tTray.addView(buttonRow(row3, row4));
        tabContent.addView(tTray);

        tabContent.addView(sectionHead("Player"));
        LinearLayout plTray = tray();
        String pinned = prefs.getString("playerPkg", "");
        plTray.addView(playerRow("", "Any active player", "Whichever app is playing", "".equals(pinned)));
        for (String pkg : MediaWatcher.seenPackages(prefs)) {
            plTray.addView(divider());
            plTray.addView(playerRow(pkg, MediaWatcher.seenLabel(prefs, pkg), pkg, pkg.equals(pinned)));
        }
        tabContent.addView(plTray);

        // about, out of the control flow
        TextView about = new TextView(this);
        about.setText("LyricMotion " + versionName() + "  ·  MIT licence  ·  github.com/Dhruv1401/LyricMotion");
        about.setTypeface(inter);
        about.setTextColor(HEAD);
        about.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        about.setGravity(Gravity.CENTER);
        about.setPadding(dp(12), dp(14), dp(12), dp(14));
        about.setBackground(roundRect(CARD, 14, 0, HAIR));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(24);
        tabContent.addView(about, alp);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private TextView segButton(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(interMed);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setGravity(Gravity.CENTER);
        t.setFontFeatureSettings("tnum");
        t.setClickable(true);
        return t;
    }

    private void updateSyncRead() {
        if (syncRead == null) return;
        TrackInfo t = lastTrack();
        float v = t == null ? 0f : prefs.getFloat(syncKey(t), 0f);
        syncRead.setText(String.format(java.util.Locale.US, "%+.2f s", v));
        syncRead.setTextColor(Math.abs(v) < 0.001f ? SUB : accent);
    }

    private View providerRow(final String id) {
        String name;
        String note;
        if ("lrclib".equals(id)) {
            name = "LRCLIB";
            note = "Synced and plain, no key";
        } else if ("netease".equals(id)) {
            name = "NetEase Cloud Music";
            note = "Word-level yrc timing";
        } else if ("textyl".equals(id)) {
            name = "Textyl";
            note = "Line-synced lyrics";
        } else {
            name = "Lyrics.ovh";
            note = "Plain lyrics";
        }
        final String pid = id;
        return toggleRow("provider:" + id, name, note, providerOn(id), new Runnable() {
            @Override
            public void run() {
            }
        }, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                setProvider(pid, on);
            }
        });
    }

    // ------------------------------------------------------------------ controls

    /** A grouped tray: rounded 16 dp card with a 1 px hairline border and 16 dp padding. */
    private LinearLayout tray() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundRect(CARD, 16, 0, HAIR));
        box.setPadding(dp(16), dp(6), dp(16), dp(6));
        return box;
    }

    private TextView sectionHead(String text) {
        TextView t = new TextView(this);
        t.setText(text.toUpperCase(java.util.Locale.US));
        t.setTypeface(interMed);
        t.setTextColor(HEAD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setLetterSpacing(0.10f);
        t.setPadding(dp(4), dp(20), 0, dp(8));
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(HAIR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView rowTitle(String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTypeface(interMed);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        return t;
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(inter);
        t.setTextColor(SUB);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setLineSpacing(dp(1), 1f);
        t.setPadding(0, dp(4), 0, dp(2));
        return t;
    }

    /** title + note on the left, a capsule toggle on the right. */
    private LinearLayout toggleRow(final String key, String title, String note, boolean def, final Runnable after) {
        return toggleRow(key, title, note, def, after, null);
    }

    private LinearLayout toggleRow(final String key, String title, String note, boolean def, final Runnable after, final OnToggle extra) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(0, dp(6), 0, dp(6));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(rowTitle(title));
        TextView n = new TextView(this);
        n.setText(note);
        n.setTypeface(inter);
        n.setTextColor(SUB);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(n);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Toggle tg = new Toggle(this, prefs.getBoolean(key, def));
        tg.setOnToggle(new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                prefs.edit().putBoolean(key, on).apply();
                if (after != null) after.run();
                if (extra != null) extra.onToggle(on);
            }
        });
        row.addView(tg, new LinearLayout.LayoutParams(dp(44), dp(24)));
        toggles.put(key, tg);
        if ("audioReactive".equals(key)) {
            audioToggle = tg;
            tg.setOnToggle(new OnToggle() {
                @Override
                public void onToggle(boolean on) {
                    if (on) {
                        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            prefs.edit().putBoolean("audioReactive", true).apply();
                        } else {
                            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                        }
                    } else {
                        prefs.edit().putBoolean("audioReactive", false).apply();
                    }
                }
            });
        }
        return row;
    }

    private TextView valuePill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(interMed);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setFontFeatureSettings("tnum");
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(roundRect(PILL, 6, 0, 0));
        return t;
    }

    private View rowWithControl(String title, String note, TextView valuePill, View control) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, dp(8));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(rowTitle(title));
        TextView n = new TextView(this);
        n.setText(note);
        n.setTypeface(inter);
        n.setTextColor(SUB);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(n);
        head.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(valuePill);
        box.addView(head);
        box.addView(control, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        return box;
    }

    private TextView smallButton(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(interMed);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(12), dp(10), dp(12));
        tv.setMinHeight(dp(48));
        tv.setBackground(roundRect(ELEV, 12, 0, 0));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private TextView pillButton(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(interMed);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(48));
        tv.setBackground(roundRect(ELEV, 12, 0, 0));
        tv.setClickable(true);
        return tv;
    }

    private LinearLayout buttonRow(View a, View b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(8);
        row.addView(a, lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(b, rp);
        return row;
    }

    private View playerRow(final String pkg, String title, String note, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(0, dp(6), 0, dp(6));
        row.setClickable(true);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(rowTitle(title));
        TextView n = new TextView(this);
        n.setText(note);
        n.setTypeface(inter);
        n.setTextColor(SUB);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(n);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView check = new TextView(this);
        check.setText(selected ? "\u2713" : "");
        check.setTextColor(accent);
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        check.setPadding(dp(10), 0, dp(2), 0);
        row.addView(check);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                prefs.edit().putString("playerPkg", pkg).apply();
                buildTabContent();
            }
        });
        return row;
    }

    // ------------------------------------------------------------------ the live preview

    private boolean previewFailed;

    private void attachPreview() {
        if (previewFailed) return;
        try {
            attachPreviewInner();
        } catch (Throwable e) {
            android.util.Log.e("LyricMotion", "settings preview failed", e);
            previewFailed = true;
            preview = null;
            previewWrap = null;
        }
    }

    private void attachPreviewInner() {
        if (preview == null) {
            previewWrap = new FrameLayout(this);
            previewWrap.setClipToOutline(true);
            previewWrap.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
                }
            });
            previewWrap.setBackground(roundRect(CARD, 16, 0, HAIR));
            preview = new StageView(this);
            preview.setStaticPreview(true);
            preview.setSongSeed(4242);
            preview.setPalette(Palette.fallback(4242));
            preview.setLyrics(new LyricLine[]{sampleLine()});
            preview.setClock(new MediaWatcher.Clock() {
                @Override
                public float positionSec() {
                    return 1.9f;
                }
            });
            previewWrap.addView(preview, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        if (previewWrap.getParent() != null) ((ViewGroup) previewWrap.getParent()).removeView(previewWrap);
        refreshPreview();
        int wpx = getResources().getDisplayMetrics().widthPixels - dp(32);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(wpx * 0.625f));
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(4);
        tabContent.addView(previewWrap, lp);
    }

    private void refreshPreview() {
        if (preview == null) return;
        int idx = Math.max(0, Math.min(MainActivity.STYLES.length - 1, prefs.getInt("style", 0)));
        preview.setVibe(previewVibe());
        preview.setVinyl(prefs.getBoolean("vinyl", true));
        preview.setCaptionLine(prefs.getBoolean("caption", true));
        preview.setEditFx(prefs.getBoolean("editFx", true));
        preview.setBackdrop(prefs.getInt("backdrop", -1), prefs.getInt("bgSource", 0) == 1,
                prefs.getInt("bgA", 0xFFFFD9C2), prefs.getInt("bgB", 0xFFFFB38A), prefs.getInt("bgC", 0xFFFF8FA3),
                prefs.getFloat("bgFlow", 1f), prefs.getFloat("bgIntensity", 1f));
        preview.setStyle(MainActivity.STYLES[idx]);
        preview.invalidate();
    }

    private Vibe previewVibe() {
        Vibe v = Vibe.of(Vibe.WARM);
        float bpm = prefs.getFloat("bpm", 0f);
        if (bpm > 0f) v = v.withBpm(bpm);
        return v.withTypeScale(prefs.getFloat("typeScale", 1f));
    }

    private LyricLine sampleLine() {
        String[] w = {"We", "are", "only", "getting", "started"};
        LyricWord[] words = new LyricWord[w.length];
        for (int i = 0; i < w.length; i++) words[i] = new LyricWord(w[i], 0.05f + i * 0.09f, 0.13f + i * 0.09f);
        return new LyricLine("We are only getting started", 0f, 6f, words, "en", 1, null);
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
        if (t == null) {
            toast("Play a song first");
            return;
        }
        setSync(prefs.getFloat(syncKey(t), 0f) + d);
    }

    private void setSync(float v) {
        TrackInfo t = lastTrack();
        if (t == null) return;
        v = Math.max(-6f, Math.min(6f, v));
        prefs.edit().putFloat(syncKey(t), v).apply();
        updateSyncRead();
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
        et.setTextColor(TEXT);
        et.setHintTextColor(SUB);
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
            Toggle tg = toggles.get("provider:" + id);
            if (tg != null) tg.setChecked(true);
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

    private void openSearchDialog() {
        final TrackInfo t = lastTrack();
        if (t == null) {
            toast("Play a song first");
            return;
        }
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText((t.title + " " + t.artist).trim());
        et.setTextColor(TEXT);
        et.setHintTextColor(SUB);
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

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_AUDIO) return;
        boolean ok = grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        prefs.edit().putBoolean("audioReactive", ok).apply();
        if (audioToggle != null) audioToggle.setChecked(ok);
        toast(ok ? "Audio reactive is on" : "Microphone access not granted — the tempo engine stays on");
    }

    // ------------------------------------------------------------------ small pieces

    private GradientDrawable roundRect(int fill, int radiusDp, int strokeDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dp(strokeDp)), stroke);
        return g;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ custom controls

    /** Capsule switch: 44 x 24 dp, accent track when on, spring thumb. */
    interface OnToggle {
        void onToggle(boolean on);
    }

    private class Toggle extends View {
        private boolean on;
        private float pos;
        private OnToggle listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private ValueAnimator anim;

        Toggle(Context c, boolean on) {
            super(c);
            this.on = on;
            this.pos = on ? 1f : 0f;
            setClickable(true);
            setFocusable(true);
            setContentDescription(on ? "on" : "off");
        }

        void setOnToggle(OnToggle l) {
            listener = l;
        }

        void setChecked(boolean v) {
            if (on == v) return;
            on = v;
            animateTo(v ? 1f : 0f);
        }

        private void animateTo(float target) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(pos, target);
            anim.setDuration(220);
            anim.setInterpolator(new OvershootInterpolator(1.8f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    pos = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP) {
                performClick();
                on = !on;
                animateTo(on ? 1f : 0f);
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                if (listener != null) listener.onToggle(on);
                return true;
            }
            return a == MotionEvent.ACTION_DOWN || super.onTouchEvent(e);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(dp(44), dp(24));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            r.set(0f, 0f, w, h);
            p.setColor(mix(TRACK_OFF, accent, pos));
            c.drawRoundRect(r, h * 0.5f, h * 0.5f, p);
            float rad = h * 0.5f - dp(2);
            float cx = h * 0.5f + pos * (w - h);
            p.setColor(0xFFF2F2F4);
            c.drawCircle(cx, h * 0.5f, rad, p);
        }
    }

    /** Pill slider: 6 dp track, accent fill, white thumb, optional detent tick. */
    interface OnSlide {
        void onSlide(float fraction, boolean fromUser);
    }

    private class Slider extends View {
        private float frac;
        private float detent = -1f;
        private float lastTick = -9f;
        private boolean dragging;
        private OnSlide listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Slider(Context c, float frac) {
            super(c);
            this.frac = Math.max(0f, Math.min(1f, frac));
            setClickable(true);
        }

        private float pad() {
            return dp(10);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(MeasureSpec.getSize(wSpec), dp(44));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                float w = getWidth() - 2f * pad();
                float f = Math.max(0f, Math.min(1f, (e.getX() - pad()) / Math.max(1f, w)));
                if (a == MotionEvent.ACTION_DOWN) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                frac = f;
                if (detent >= 0f && Math.abs(frac - detent) < 0.03f && Math.abs(lastTick - detent) > 0.02f) {
                    lastTick = detent;
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                } else if (detent >= 0f && Math.abs(frac - detent) > 0.05f) {
                    lastTick = -9f;
                }
                if (listener != null) listener.onSlide(frac, true);
                invalidate();
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    dragging = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), mid = getHeight() * 0.5f;
            float in = pad();
            float trackH = dp(6);
            r.set(in, mid - trackH * 0.5f, w - in, mid + trackH * 0.5f);
            p.setColor(ELEV);
            c.drawRoundRect(r, trackH * 0.5f, trackH * 0.5f, p);
            float x = in + (w - 2f * in) * frac;
            r.set(in, mid - trackH * 0.5f, x, mid + trackH * 0.5f);
            p.setColor(accent);
            c.drawRoundRect(r, trackH * 0.5f, trackH * 0.5f, p);
            float th = dp(20);
            r.set(x - dp(2.5f), mid - th * 0.5f, x + dp(2.5f), mid + th * 0.5f);
            p.setColor(0xFFF2F2F4);
            c.drawRoundRect(r, dp(3), dp(3), p);
        }
    }
}
