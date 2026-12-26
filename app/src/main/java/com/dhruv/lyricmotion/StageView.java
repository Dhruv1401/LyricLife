package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Camera;
import android.graphics.Matrix;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.dhruv.lyricmotion.core.Backdrop;
import com.dhruv.lyricmotion.core.GraphRun;
import com.dhruv.lyricmotion.core.InfiniteRun;
import com.dhruv.lyricmotion.core.LegacyV1;
import com.dhruv.lyricmotion.core.Liquid;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;
import com.dhruv.lyricmotion.core.LyricWord;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Rng;
import com.dhruv.lyricmotion.core.Scene;
import com.dhruv.lyricmotion.core.StageLayout;
import com.dhruv.lyricmotion.core.TextMeasurer;
import com.dhruv.lyricmotion.core.Vibe;

import java.util.Locale;

import java.util.HashMap;

/**
 * The show. Modes:
 *   auto          v3 auto on an infinite canvas (each line keeps its place, the camera travels)
 *   drift/angle/scatter/solo/graph   one style for every line
 *   auto2         the v2 auto (drift / angle / graph / solo, line replaces line)
 *   auto1         the v1 auto (stack / slide / zoom / letters / scatter / flow / solo + v1 backdrop)
 */
public class StageView extends View {

    public interface Callback {
        void onTap();

        /** double-tap on the left third (-1) or right third (+1) of the stage */
        void onSkip(int direction);

        /** pinch on the stage: multiplies the type size */
        void onPinch(float factor);
    }

    public static final int STATUS_IDLE = 0;
    public static final int STATUS_LOADING = 1;
    public static final int STATUS_SYNCED = 2;
    public static final int STATUS_UNSYNCED = 3;
    public static final int STATUS_NONE = 4;

    public static final float LEAD = 0.15f;
    private static final float EXIT_SEC = 0.26f;
    private static final float[] AGE_ALPHA = {1f, 0.50f, 0.30f};            // graph: 3 lines
    private static final float[] AGE_ALPHA_INF = {1f, 0.46f, 0.24f, 0.11f}; // infinite canvas: 4 lines

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface black = Typeface.create("sans-serif-black", Typeface.BOLD);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final float glowMax;
    private final HashMap<String, Typeface> tfCache = new HashMap<>();

    private MediaWatcher.Clock clock;
    private Callback callback;

    // lyrics + scenes
    private LyricLine[] lines = new LyricLine[0];
    private Scene[] scenes = new Scene[0];      // v2 auto scenes
    private int[] lineSeeds = new int[0];
    private StageLayout[] layouts;
    private InfiniteRun infinite;
    private LegacyV1.Layout[] v1Layouts;
    private GraphRun graph;
    private int songSeed = 1;
    private String styleChoice = "auto";
    private Vibe vibe = Vibe.V2;
    private Typeface tfDisplay, tfText, tfMessage;

    // surface
    private Palette palette = Palette.fallback(1);
    private Bitmap art, artBlur;
    private Bitmap liquidBmp;
    private int[] liquidPx;
    private int liqW, liqH;
    private final Rect fullRect = new Rect();
    private final RectF cardRect = new RectF();
    private final Rect artSrc = new Rect();
    private final Path cardPath = new Path();
    private final Path linkPath = new Path();
    private LinearGradient scrimTop, scrimBottom;
    private int scrimH;
    private RadialGradient[] blooms;
    private float bloomR;
    private LinearGradient v1Scrim;
    private int v1ScrimH;
    private RadialGradient vignette;
    private int vigW, vigH;

    // title card
    private String trackTitle = "", trackArtist = "";
    private StageLayout titleLayout;
    private String titleLayoutKey;
    private long trackStartUptime = SystemClock.uptimeMillis();
    private String caption = "";
    private int status = STATUS_IDLE;

    // motion state
    private float syncOffset;
    private float energy;
    private boolean vinyl = true;        // the album art spins as a record
    private boolean captionLine = true;  // the plain current line, small, next to the artwork
    private boolean beatSync = true;
    private boolean staticPreview;       // settings thumbnails: draw once, no animation loop
    private boolean editFx = true;       // grain, vignette, motion trails, RGB split, beat punch
    private boolean playing = true;
    private Bitmap grainBmp;
    private final Paint grainPaint = new Paint();
    private final android.graphics.Matrix grainMatrix = new android.graphics.Matrix();
    private float split;                 // RGB split pulse (1 -> 0 in ~90 ms)
    private float audioBass, audioMid, audioHigh;   // real-time audio bands (0..1), from AudioPulse
    private float durationSec;           // track length, for the Poster HUD
    private float stageTiltY;            // Depth: touch parallax tilt
    private long lastGrainShift;
    private Typeface tfSerif, tfSerifItalic;
    private float msgTilt, msgTiltVel, msgScroll, lastMsgThreadH;
    private float msgZoom, msgFocusX, msgFocusY;
    private final StageLayout.Bubble typingBubble = new StageLayout.Bubble();
    private boolean bgAuto = true;
    private int bgStyle = 0;
    private boolean bgCustom;
    private int bgC0 = 0xFFFFD9C2, bgC1 = 0xFFFFB38A, bgC2 = 0xFFFF8FA3;
    private float bgFlow = 1f, bgIntensity = 1f, bgLum = 0.22f;
    private Bitmap bgBmp;
    private int[] bgPx;
    private int bgW, bgH;
    private boolean aod, aodDim;
    private float aodT;
    private StageLayout prevModeLayout;
    private float prevModeT;
    private BlurMaskFilter haloFilter;
    private float haloRadius;
    private int clockSec = -1;
    private String clockText = "00:00";
    private String hudRight = "";
    private float hudBpm = -1f;
    private long timeOfDayAt;
    private String timeOfDayText = "9:41 AM";
    private StageLayout lastMsgLayout;
    private float shake, dipAmp, dipPhase;
    private final StageLayout.Pose msgBoxPose = new StageLayout.Pose();
    private final StageLayout.Pose fxPose = new StageLayout.Pose();
    private static final String GLITCH_POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#/0123456789";
    private static final String[] GLITCH_CHARS = new String[GLITCH_POOL.length()];
    static {
        for (int i = 0; i < GLITCH_CHARS.length; i++) GLITCH_CHARS[i] = String.valueOf(GLITCH_POOL.charAt(i));
    }
    private final Path tailPath = new Path();
    private final Path chromePath = new Path();
    private final RectF chromeRect = new RectF();
    private final Camera cam3d = new Camera();
    private final Matrix cam3dMatrix = new Matrix();
    private float punch;                 // zoom punch (1 -> 0)
    private float camTilt;               // camera tilt in degrees while travelling
    private float camVx, camVy;          // camera velocity, px/s
    private float lastBeatPhase = -1f;
    private long grainFrame;
    private long lastTapUptime;
    private float lastTapX, lastTapY;
    private float pinchSpan;
    private static final int[] SPLIT_CYAN = {0x00, 0xF0, 0xFF};
    private static final int[] SPLIT_MAGENTA = {0xFF, 0x00, 0x55};
    private final Liquid.Ripple[] ripples = new Liquid.Ripple[8];
    private int rippleCount;
    private long lastFrameUptime;
    private int lastLine = -2, lastRevealed = -1;
    private float camX, camY;
    private boolean camInit;
    private boolean running;

    private final StageLayout.Pose pose = new StageLayout.Pose();
    private final StageLayout.Pose ghost = new StageLayout.Pose();
    private final LegacyV1.Pose v1Pose = new LegacyV1.Pose();
    private final LegacyV1.Pose v1Ghost = new LegacyV1.Pose();
    private final float[] pt = new float[2];

    private final TextMeasurer measurer = new TextMeasurer() {
        @Override
        public float width(String text, float sizePx) {
            return width(text, sizePx, 0);
        }

        @Override
        public float width(String text, float sizePx, int role) {
            textPaint.setTypeface(typefaceFor(role));
            textPaint.setTextSize(sizePx);
            return textPaint.measureText(text);
        }
    };

    public StageView(Context context) {
        super(context);
        textPaint.setTypeface(black);
        textPaint.setTextAlign(Paint.Align.CENTER);
        linkPaint.setStyle(Paint.Style.STROKE);
        linkPaint.setStrokeCap(Paint.Cap.ROUND);
        linkPaint.setStrokeJoin(Paint.Join.ROUND);
        glowMax = 36f * context.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFF05050A);
    }

    // ------------------------------------------------------------------ wiring

    public void setClock(MediaWatcher.Clock c) {
        clock = c;
    }

    public void setCallback(Callback c) {
        callback = c;
    }

    public void setStyle(String styleId) {
        if (styleId == null) styleId = "auto";
        if (styleId.equals(styleChoice)) return;
        if (!staticPreview && lines != null && lines.length > 0 && getWidth() > 0 && clock != null) {
            // keep the outgoing look for a moment so the mode switch cross-fades instead of cutting
            try {
                int li0 = LyricParser.lineAt(lines, clock.positionSec() + LEAD - syncOffset);
                if (li0 >= 0 && layouts != null && li0 < layouts.length && layouts[li0] != null) {
                    prevModeLayout = layouts[li0];
                    prevModeT = 0.45f;
                }
            } catch (Throwable ignored) {
            }
        }
        styleChoice = styleId;
        layouts = null;
        camInit = false;
        invalidate();
    }

    public String getStyle() {
        return styleChoice;
    }

    public void setSyncOffset(float sec) {
        syncOffset = sec;
    }

    public void setVinyl(boolean on) {
        vinyl = on;
        invalidate();
    }

    public void setCaptionLine(boolean on) {
        captionLine = on;
        invalidate();
    }

    public void setBeatSync(boolean on) {
        beatSync = on;
    }

    /** Edit FX: film grain, vignette, motion trails, RGB split on impact, beat punch. Off = clean minimal. */
    public void setEditFx(boolean on) {
        editFx = on;
        invalidate();
    }

    /** Background engine: -1 = auto by vibe, else Backdrop.LIQUID..SATIN. Custom colours optional. */
    public void setBackdrop(int style, boolean custom, int c0, int c1, int c2, float flow, float intensity) {
        bgAuto = style < 0;
        bgStyle = style < 0 ? 0 : Math.min(Backdrop.SATIN, style);
        bgCustom = custom;
        bgC0 = c0;
        bgC1 = c1;
        bgC2 = c2;
        bgFlow = Math.max(0.3f, Math.min(2.5f, flow));
        bgIntensity = Math.max(0.3f, Math.min(1.8f, intensity));
        invalidate();
    }

    /** Always-on black: everything fades to black and the line is drawn slow and dim. */
    public void setAod(boolean on) {
        aod = on;
        if (running && on) {
            removeCallbacks(tick);
            postDelayed(tick, 60);
        }
        invalidate();
    }

    private int resolvedBackdrop() {
        return bgAuto ? Backdrop.autoFor(activeVibe().kind) : bgStyle;
    }

    /** Any background other than the liquid surface is filled by Backdrop and drawn full-bleed. */
    private void drawBackground(Canvas c, int w, int h, float time, float lift) {
        int style = resolvedBackdrop();
        if (style == Backdrop.LIQUID) {
            bgLum = 0.22f;
            drawLiquid(c, w, h, time, lift);
            return;
        }
        int gw = 96, gh = Math.max(12, Math.round(96f * h / w));
        if (bgBmp == null || bgW != gw || bgH != gh) {
            bgW = gw;
            bgH = gh;
            bgBmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
            bgPx = new int[gw * gh];
        }
        int c0, c1, c2;
        if (bgCustom) {
            c0 = bgC0;
            c1 = bgC1;
            c2 = bgC2;
        } else {
            c0 = palette.accents[0];
            c1 = palette.accents[1];
            c2 = palette.accents[2];
        }
        Backdrop.fill(bgPx, gw, gh, style, c0, c1, c2, 0xFF0B0A10, time, bgFlow, bgIntensity);
        bgLum = Backdrop.luminance(bgPx);
        bgBmp.setPixels(bgPx, 0, gw, 0, 0, gw, gh);
        float sc = 1.12f;
        c.save();
        c.translate(w * 0.5f, h * 0.5f);
        c.scale(sc, sc);
        fullRect.set(Math.round(-w * 0.5f), Math.round(-h * 0.5f), Math.round(w * 0.5f), Math.round(h * 0.5f));
        c.drawBitmap(bgBmp, null, fullRect, bmpPaint);
        c.restore();
    }

    /** AOD: black, a slow dim line, a quiet clock; burn-in drift keeps the pixels moving. */
    private void drawAod(Canvas c, int w, int h, float t, int li, float k) {
        c.drawColor(0xFF000000);
        float dx = (float) Math.sin(t * 0.05f) * 0.02f * w;
        float dy = (float) Math.cos(t * 0.037f) * 0.015f * h;
        c.save();
        c.translate(dx, dy);
        if (li >= 0 && lines.length > 0) {
            aodDim = true;
            drawLayout(c, layoutFor(li), t, 0.50f * k, 0f, w, h);
            aodDim = false;
        }
        c.restore();
        float ts = 0.022f * Math.min(w, h);
        textPaint.setTypeface(typefaceFor(2));
        textPaint.setTextSize(ts);
        textPaint.setLetterSpacing(0.08f);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setAlpha((int) (120 * k));
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setTextAlign(Paint.Align.LEFT);
        c.drawText(timeOfDay(), 0.06f * w, h - 0.055f * h, textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(0f);
    }

    public void setPlaying(boolean on) {
        if (playing == on) return;
        playing = on;
        if (on && running) {
            removeCallbacks(tick);
            postOnAnimation(tick);
        }
    }

    /** Real-time audio energy bands 0..1 (bass, mids, highs); zero = no audio reactivity. */
    public void setAudioLevels(float bass, float mid, float high) {
        audioBass = bass;
        audioMid = mid;
        audioHigh = high;
    }

    public void setDuration(float sec) {
        durationSec = sec;
    }

    /** Settings thumbnails: one still frame at a fixed time, no frame loop. */
    public void setStaticPreview(boolean on) {
        staticPreview = on;
        if (on) running = false;
    }

    /** A ripple on the surface at a stage position (0..1 of width / height). */
    public void addRipple(float fx, float fy, float amp) {
        int slot;
        if (rippleCount < ripples.length) slot = rippleCount++;
        else {
            slot = 0;
            for (int i = 1; i < ripples.length; i++) if (ripples[i].age > ripples[slot].age) slot = i;
        }
        ripples[slot] = new Liquid.Ripple(fx, fy, 0f, amp);
    }

    private void ageRipples(float dt) {
        for (int i = 0; i < rippleCount; i++) ripples[i].age += dt;
    }

    public void setSongSeed(int seed) {
        songSeed = seed;
        recomputeScenes();
    }

    /** The song's type system: fonts, motion energy, accent strength, surface flow. */
    public void setVibe(Vibe v) {
        if (v == null) v = Vibe.V2;
        vibe = v;
        tfDisplay = typeface(v.displayFont);
        tfText = typeface(v.textFont);
        layouts = null;
        infinite = null;
        graph = null;
        v1Layouts = null;
        titleLayout = null;
        invalidate();
    }

    private Typeface typeface(String path) {
        if (path == null) return black;
        Typeface t = tfCache.get(path);
        if (t == null) {
            try {
                t = Typeface.createFromAsset(getContext().getAssets(), path);
            } catch (Throwable e) {
                t = black;
            }
            tfCache.put(path, t);
        }
        return t;
    }

    private boolean legacyLook() {
        return "auto1".equals(styleChoice) || "auto2".equals(styleChoice);
    }

    private Typeface typefaceFor(int role) {
        if (legacyLook()) return black;
        if (role == 2) return messageTypeface();
        if (role == 3 || role == 4) {
            if (tfSerif == null) {
                try {
                    tfSerif = Typeface.createFromAsset(getContext().getAssets(), "fonts/InstrumentSerif-Regular.ttf");
                } catch (Throwable e) {
                    tfSerif = tfDisplay != null ? tfDisplay : black;
                }
            }
            if (role == 3) return tfSerif;
            if (tfSerifItalic == null) {
                try {
                    tfSerifItalic = Typeface.createFromAsset(getContext().getAssets(), "fonts/InstrumentSerif-Italic.ttf");
                } catch (Throwable e) {
                    tfSerifItalic = tfSerif;
                }
            }
            return tfSerifItalic;
        }
        if (tfDisplay == null) return black;
        return role == 0 ? tfDisplay : tfText;
    }

    /** The Message style sets in Inter (the open face closest to SF Pro), medium weight. */
    private Typeface messageTypeface() {
        if (tfMessage == null) {
            try {
                tfMessage = new Typeface.Builder(getContext().getAssets(), "fonts/Inter.ttf")
                        .setFontVariationSettings("'wght' 500").build();
            } catch (Throwable e) {
                tfMessage = null;
            }
            if (tfMessage == null) tfMessage = bold;
        }
        return tfMessage;
    }

    private Vibe activeVibe() {
        return legacyLook() ? Vibe.V2 : vibe;
    }

    /** New track: title card, artwork, fresh look. */
    public void setTrack(String title, String artist, Bitmap artwork) {
        String newTitle = title == null ? "" : title;
        String newArtist = artist == null ? "" : artist;
        boolean changed = !newTitle.equals(trackTitle) || !newArtist.equals(trackArtist);
        trackTitle = newTitle;
        trackArtist = newArtist;
        if (artwork != art) {
            art = artwork;
            artBlur = artwork == null ? null : makeBlur(artwork);
        }
        if (changed) {
            titleLayout = null;
            trackStartUptime = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    public void setPalette(Palette p) {
        if (p == null) return;
        palette = p;
        rebuildBlooms();
        layouts = null;
        infinite = null;
        graph = null;
        v1Layouts = null;
        titleLayout = null;
        vignette = null;
        invalidate();
    }

    public void setStatus(int newStatus, String newCaption) {
        status = newStatus;
        caption = newCaption == null ? "" : newCaption;
        trackStartUptime = SystemClock.uptimeMillis();
        titleLayout = null;
        invalidate();
    }

    public void setLyrics(LyricLine[] newLines) {
        lines = newLines == null ? new LyricLine[0] : newLines;
        recomputeScenes();
        lastLine = -2;
        lastRevealed = -1;
        trackStartUptime = SystemClock.uptimeMillis();
        titleLayout = null;
        invalidate();
    }

    private void recomputeScenes() {
        scenes = new Scene[lines.length];
        lineSeeds = new int[lines.length];
        for (int i = 0; i < lines.length; i++) {
            scenes[i] = Scene.choose(lines[i], songSeed, null);
            lineSeeds[i] = songSeed ^ LyricParser.hash(lines[i].text);
        }
        layouts = null;
        infinite = null;
        graph = null;
        v1Layouts = null;
    }

    private String styleFor(int i) {
        if ("auto2".equals(styleChoice)) return scenes[i].template;
        return styleChoice;
    }

    private StageLayout layoutFor(int i) {
        if (layouts == null || layouts.length != lines.length) layouts = new StageLayout[lines.length];
        StageLayout lay = layouts[i];
        if (lay == null) {
            if (Scene.MESSAGE.equals(styleFor(i))) {
                // the whole thread up to this line: older bubbles stay and scroll up, like a real chat
                lay = StageLayout.buildMessageThread(lines, i, getWidth(), getHeight(), songSeed, palette, measurer, activeVibe());
            } else {
                lay = StageLayout.build(styleFor(i), lines[i], getWidth(), getHeight(), lineSeeds[i], palette, measurer, activeVibe());
            }
            layouts[i] = lay;
        }
        return lay;
    }

    private InfiniteRun infiniteFor() {
        if (infinite == null) {
            infinite = InfiniteRun.build(lines, getWidth(), getHeight(), songSeed, palette, measurer, activeVibe());
        }
        return infinite;
    }

    private GraphRun graphFor() {
        if (graph == null) graph = GraphRun.build(lines, getWidth(), getHeight(), songSeed, palette, measurer, activeVibe());
        return graph;
    }

    private LegacyV1.Layout v1LayoutFor(int i) {
        if (v1Layouts == null || v1Layouts.length != lines.length) v1Layouts = new LegacyV1.Layout[lines.length];
        LegacyV1.Layout lay = v1Layouts[i];
        if (lay == null) {
            String style = LegacyV1.chooseStyle(lines[i], songSeed);
            float tilt = LegacyV1.tiltFor(lines[i], songSeed);
            lay = LegacyV1.build(style, lines[i], getWidth(), getHeight(), lineSeeds[i], palette, measurer, tilt);
            v1Layouts[i] = lay;
        }
        return lay;
    }

    // ------------------------------------------------------------------ frame loop

    public void start() {
        if (staticPreview || running || !isAttachedToWindow()) return;
        running = true;
        lastFrameUptime = SystemClock.uptimeMillis();
        postOnAnimation(tick);
    }

    public void stop() {
        running = false;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            if (playing && !aod) postOnAnimation(this);
            else postDelayed(this, aod ? 60 : 100);   // paused / AOD: a slow loop is enough
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrameUptime = SystemClock.uptimeMillis();
        if (staticPreview) {
            running = false;
            invalidate();
            return;
        }
        running = true;
        postOnAnimation(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layouts = null;
        infinite = null;
        graph = null;
        v1Layouts = null;
        titleLayout = null;
        liquidBmp = null;
        scrimH = 0;
        v1ScrimH = 0;
        vigW = 0;
        rebuildBlooms();
    }

    private void rebuildBlooms() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        bloomR = 0.56f * Math.min(w, h);
        blooms = new RadialGradient[3];
        for (int i = 0; i < 3; i++) {
            int acc = palette.accents[i];
            blooms[i] = new RadialGradient(0f, 0f, bloomR,
                    new int[]{Palette.withAlpha(acc, 0.42f), Palette.withAlpha(acc, 0.15f), Palette.withAlpha(acc, 0f)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                addRipple(e.getX() / w, e.getY() / h, 1f);
                lastTouchX = e.getX();
                lastTouchY = e.getY();
                pinchSpan = 0f;
                invalidate();
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                pinchSpan = pointerSpan(e);
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (e.getPointerCount() >= 2) {
                    // pinch: the type size follows the fingers (MainActivity applies it to the slider)
                    float span = pointerSpan(e);
                    if (pinchSpan > 0f && span > 0f && callback != null) {
                        float f = span / pinchSpan;
                        if (f > 1.06f || f < 0.94f) {
                            callback.onPinch(f);
                            pinchSpan = span;
                        }
                    }
                } else if (Math.abs(e.getX() - lastTouchX) + Math.abs(e.getY() - lastTouchY) > 0.022f * w) {
                    // dragging a finger stirs the surface: a faint ripple every ~24 px
                    lastTouchX = e.getX();
                    lastTouchY = e.getY();
                    addRipple(e.getX() / w, e.getY() / h, 0.45f);
                }
            } else if (action == MotionEvent.ACTION_UP) {
                performClick();
                long now = SystemClock.uptimeMillis();
                float x = e.getX(), y = e.getY();
                boolean still = Math.abs(x - lastTouchX) < 0.05f * w && Math.abs(y - lastTouchY) < 0.05f * h;
                boolean doubleTap = now - lastTapUptime < 340 && Math.abs(x - lastTapX) < 0.2f * w && Math.abs(y - lastTapY) < 0.2f * h;
                lastTapUptime = now;
                lastTapX = x;
                lastTapY = y;
                if (callback != null) {
                    if (doubleTap && still) {
                        // double-tap the left third: previous track; the right third: next track
                        if (x < w * 0.34f) callback.onSkip(-1);
                        else if (x > w * 0.66f) callback.onSkip(+1);
                        lastTapUptime = 0; // a third tap starts fresh
                        addRipple(x / w, y / h, 0.8f);
                    } else {
                        callback.onTap();
                    }
                }
            }
        }
        return true;
    }

    private float pointerSpan(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0f;
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private float lastTouchX, lastTouchY;

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    // ------------------------------------------------------------------ draw

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, Math.max(0f, (now - lastFrameUptime) / 1000f));
        lastFrameUptime = now;
        float t = clock != null ? clock.positionSec() + LEAD - syncOffset : 0f;
        energy *= (float) Math.exp(-dt * 3.4f);
        ageRipples(dt);
        // the beat: a gentle swell of the surface on every beat, when the tempo is known
        float beatSwell = 0f;
        if (beatSync && vibe.bpm > 0f) {
            float phase = (t * vibe.bpm / 60f) % 1f;
            if (phase < 0f) phase += 1f;
            beatSwell = 0.30f * (float) Math.pow(1f - phase, 3.5);
            if (lastBeatPhase >= 0f && phase < lastBeatPhase) {   // a beat just landed
                punch = Math.max(punch, 0.75f);
                if (vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE) split = Math.max(split, 0.5f);
            }
            lastBeatPhase = phase;
        }
        split *= (float) Math.exp(-dt * 11f);      // ~90 ms
        punch *= InfiniteRun.punchDecay(dt);
        shake *= (float) Math.exp(-dt * 20f);      // ~160 ms
        if (prevModeT > 0f) {
            prevModeT -= dt;
            if (prevModeT <= 0f) prevModeLayout = null;
        }
        if (dipAmp > 0.001f) {
            dipPhase += dt * 20f;
            dipAmp *= (float) Math.exp(-dt * 7.5f);
        }
        stageTiltY *= (float) Math.exp(-dt * 2.2f);
        if (audioBass > 0.45f) {
            // the bass drives the surface swell, the camera punch and (Bold/Hype) the chromatic split
            punch = Math.max(punch, 0.35f + 0.65f * audioBass);
            if (vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE) split = Math.max(split, 0.35f * audioBass);
        }
        int li = -1;
        if (lines.length > 0) {
            li = LyricParser.lineAt(lines, t);
            if (li >= 0 && t > lines[li].end && li == lines.length - 1) li = -1;
        }
        if (!playing && editFx) {
            // paused: the whole picture creeps a few pixels so an OLED never holds one frame still
            canvas.save();
            canvas.translate((float) Math.sin(now / 41000.0) * 0.006f * w, (float) Math.cos(now / 57000.0) * 0.004f * h);
            drawFrame(canvas, w, h, now, dt, t, li, beatSwell);
            canvas.restore();
            return;
        }
        drawFrame(canvas, w, h, now, dt, t, li, beatSwell);
    }

    private void drawFrame(Canvas canvas, int w, int h, long now, float dt, float t, int li, float beatSwell) {
        aodT += ((aod ? 1f : 0f) - aodT) * (1f - (float) Math.exp(-dt * 3.5f));
        if (aodT > 0.02f) {
            drawAod(canvas, w, h, t, li, aodT);
            return;
        }
        if (li >= 0) {
            LyricLine line = lines[li];
            int revealed = 0;
            while (revealed < line.words.length && line.words[revealed].start <= t) revealed++;
            if (li != lastLine || revealed != lastRevealed) {
                energy = 1f;
                // a word landing stirs the surface, quietly
                if (revealed > 0) {
                    rippleAtWord(li, revealed - 1, w, h);
                    String st0 = styleFor(li);
                    if (Scene.IMPACT.equals(st0) || Scene.WHIP.equals(st0)) {
                        shake = 1f;                 // damped camera shake, ±6 px over ~160 ms
                        dipAmp = 1f;                // beat-anticipation dip: 1.0 -> 0.96 -> 1.04 -> 1.0
                        dipPhase = 0f;
                    }
                    if (isHeroWord(li, revealed - 1)) {
                        punch = Math.max(punch, 1f);
                        if (vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE) split = 1f;
                    }
                }
                lastLine = li;
                lastRevealed = revealed;
            }
        }

        boolean messageLook = li >= 0 && !"auto1".equals(styleChoice) && Scene.MESSAGE.equals(styleFor(li));
        if (messageLook) {
            // Message is a different room: a plain white or black page, like the phone's own messages
            shapePaint.setColor(StageLayout.isDarkMessage(activeVibe()) ? 0xFF000000 : 0xFFFFFFFF);
            canvas.drawRect(0f, 0f, w, h, shapePaint);
        } else if ("auto1".equals(styleChoice)) {
            drawV1Backdrop(canvas, w, h, now / 1000f);
        } else {
            drawBackground(canvas, w, h, now / 1000f, energy * 0.8f + beatSwell + audioBass * 0.55f);
            drawScrims(canvas, w, h);
            if (bgLum > 0.42f) {
                // a bright backdrop gets a contrast veil so every lyric mode stays readable on it
                shapePaint.setShader(null);
                shapePaint.setColor(0xFF000000);
                shapePaint.setAlpha((int) (255 * Math.min(0.42f, (bgLum - 0.42f) * 0.85f)));
                canvas.drawRect(0f, 0f, w, h, shapePaint);
                shapePaint.setAlpha(255);
            }
            if (editFx) {
                if (vignette == null || vigW != w || vigH != h) {
                    vignette = new RadialGradient(w / 2f, h / 2f, 0.72f * Math.max(w, h),
                            new int[]{0x00000000, 0x00000000, 0x66000000}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP);
                    vigW = w;
                    vigH = h;
                }
                shapePaint.setShader(vignette);
                canvas.drawRect(0f, 0f, w, h, shapePaint);
                shapePaint.setShader(null);
                drawGrain(canvas, w, h);
            }
            drawArtCard(canvas, w, h, t);
        }

        if (li < 0) {
            drawTitleCard(canvas, w, h, now);
            return;
        }
        if (captionLine && !messageLook && !"auto1".equals(styleChoice)) drawCaptionLine(canvas, w, h, lines[li]);
        if ("auto1".equals(styleChoice)) {
            drawAuto1(canvas, li, t, w, h);
            return;
        }
        if ("auto".equals(styleChoice)) {
            drawInfinite(canvas, li, t, dt, w, h);
            return;
        }
        String style = styleFor(li);
        if (Scene.GRAPH.equals(style)) {
            drawGraph(canvas, li, t, dt, w, h);
            return;
        }
        LyricLine line = lines[li];
        if (Scene.MESSAGE.equals(style)) {
            drawMessagePage(canvas, li, t, dt, w, h, line);
            return;
        }
        if (li > 0 && t - line.start < EXIT_SEC && !Scene.GRAPH.equals(styleFor(li - 1))
                && !Scene.MESSAGE.equals(styleFor(li - 1))) {
            drawLayout(canvas, layoutFor(li - 1), lines[li - 1].end, 1f, (t - line.start) / EXIT_SEC, w, h);
        }
        StageLayout lay = layoutFor(li);
        boolean whip = Scene.WHIP.equals(style);
        float dipScale = 1f - 0.04f * dipAmp * (float) Math.cos(dipPhase);
        if (whip || shake > 0.02f || dipScale != 1f) {
            canvas.save();
            if (whip) {
                // the page whips in rotated ±90° and snaps square as the first word lands
                float s1 = StageLayout.ease(t - (line.start - 0.30f), 13f, 0.85f);
                float ang = lay.whipDeg * (1f - s1);
                float dir = lay.whipDeg > 0 ? 1f : -1f;
                canvas.rotate(ang, w * 0.5f, h * 0.5f);
                canvas.translate(dir * 0.45f * w * (1f - s1), 0f);
            }
            if (shake > 0.02f) {
                float sx = (float) Math.sin(t * 93f) * 6f * shake;
                float sy = (float) Math.cos(t * 71f) * 4f * shake;
                canvas.translate(sx, sy);
            }
            if (dipScale != 1f) canvas.scale(dipScale, dipScale, w * 0.5f, h * 0.5f);
            drawLayout(canvas, lay, t, 1f, 0f, w, h);
            canvas.restore();
        } else {
            drawLayout(canvas, lay, t, 1f, 0f, w, h);
        }
        if (Scene.SOLO.equals(style)) drawSoloMini(canvas, line, lay, t, w);
        if (Scene.POSTER.equals(style)) drawPosterHud(canvas, w, h, t);
        drawPrevMode(canvas, t, w, h);
    }

    /** The outgoing mode, fading and shrinking away after a switch. */
    private void drawPrevMode(Canvas canvas, float t, int w, int h) {
        if (prevModeT <= 0f || prevModeLayout == null) return;
        float f = Math.max(0f, Math.min(1f, prevModeT / 0.45f));
        canvas.save();
        canvas.clipRect(0f, 0f, w, h);
        drawLayout(canvas, prevModeLayout, t, 1f, 1f - f, w, h);
        canvas.restore();
    }

    /**
     * Message: the whole thread as one page that tilts in 3D — the speaker's side comes toward the
     * eye, the other side falls away — swinging like a page turned halfway whenever the side
     * switches. New bubbles scroll the thread up; older bubbles never vanish.
     */
    private void drawMessagePage(Canvas canvas, int li, float t, float dt, int w, int h, LyricLine line) {
        StageLayout lay = layoutFor(li);
        float du = lay.msgUnit > 0f ? lay.msgUnit : StageLayout.dpUnit(w);
        float top = 58f * du;
        float bottom = h - (12f + 36f) * du;

        // which side is speaking now: the speaker's side tilts toward the eye (Camera rotateY
        // positive leans the right edge away, so outgoing takes the negative angle)
        float target = 0f;
        if (lay.bubbles != null) {
            for (StageLayout.Bubble b : lay.bubbles) if (b.start <= t) target = b.tailRight ? -1f : 1f;
        }
        // seeded per line: the swing angle, a little cross-axis lean and roll, the zoom strength
        // and the spring all change from line to line, so the page never moves the same way twice
        float tiltMax = 8f + 6f * hash01(songSeed, li * 7 + 1);
        float crossDeg = (hash01(songSeed, li * 7 + 2) - 0.5f) * 7f;
        float rollDeg = (hash01(songSeed, li * 7 + 3) - 0.5f) * 2.2f;
        float zoomAmp = 0.028f + 0.032f * hash01(songSeed, li * 7 + 4);
        float springK = 42f + 34f * hash01(songSeed, li * 7 + 5);
        float damp = 8.5f + 5f * hash01(songSeed, li * 7 + 6);
        float targetDeg = target * tiltMax;
        msgTiltVel += ((targetDeg - msgTilt) * springK - msgTiltVel * damp) * dt;
        msgTilt += msgTiltVel * dt;
        float swing = tiltMax > 0.01f ? Math.max(-1.2f, Math.min(1.2f, msgTilt / tiltMax)) : 0f;

        // scroll: when a new line rebuilds the thread, the content starts lower and slides up
        if (lay != lastMsgLayout) {
            if (lastMsgLayout != null) msgScroll += Math.max(0f, lay.msgThreadH - lastMsgThreadH);
            lastMsgLayout = lay;
            lastMsgThreadH = lay.msgThreadH;
        }
        msgScroll *= (float) Math.exp(-dt * 9f);
        if (msgScroll < 0.5f) msgScroll = 0f;

        canvas.save();
        canvas.clipRect(0f, top, w, bottom);
        cam3d.save();
        cam3d.rotateY(msgTilt);
        if (Math.abs(crossDeg) > 0.05f) cam3d.rotateX(crossDeg * swing);
        if (Math.abs(rollDeg) > 0.05f) cam3d.rotateZ(rollDeg * swing);
        cam3d.getMatrix(cam3dMatrix);
        cam3d.restore();
        cam3dMatrix.preTranslate(-w * 0.5f, -h * 0.5f);
        cam3dMatrix.postTranslate(w * 0.5f, h * 0.5f);
        canvas.concat(cam3dMatrix);

        // zoom into the bubble being typed into (its typing dots are up) and hold on the bubble
        // that just landed for a moment, then ease back out
        float focusX = w * 0.5f, focusY = (top + bottom) * 0.5f;
        float zoomTarget = 0f;
        if (lay.bubbles != null) {
            StageLayout.Bubble nextB = null, lastB = null;
            for (StageLayout.Bubble b : lay.bubbles) {
                if (b.start <= t) lastB = b;
                else if (nextB == null) nextB = b;
            }
            StageLayout.Bubble fb = null;
            if (nextB != null && nextB.start - t <= 0.42f) {
                fb = nextB;
                zoomTarget = 1f;
            } else if (lastB != null && t - lastB.start <= 0.55f) {
                fb = lastB;
                zoomTarget = 0.55f * (1f - (t - lastB.start) / 0.55f);
            }
            if (fb != null) {
                focusX = fb.cx;
                focusY = fb.cy;
            }
        }
        if (msgFocusX == 0f && msgFocusY == 0f) {
            msgFocusX = focusX;
            msgFocusY = focusY;
        }
        float zk = 1f - (float) Math.exp(-dt * 8f);
        msgZoom += (zoomTarget - msgZoom) * zk;
        msgFocusX += (focusX - msgFocusX) * zk;
        msgFocusY += (focusY - msgFocusY) * zk;
        // the 3D tilt grows the near side of the page; shrink by the same amount so no bubble
        // ever leaves the screen, then add the (gentler) zoom on top
        float persp = (0.48f * w) * Math.abs((float) Math.sin(Math.toRadians(msgTilt))) / 576f;
        float fit = 1f - persp;                      // cancels the perspective growth at the near edge
        float z = fit * (1f + zoomAmp * msgZoom);
        canvas.translate(w * 0.5f, (top + bottom) * 0.5f);
        canvas.scale(z, z);
        canvas.translate(-w * 0.5f, -(top + bottom) * 0.5f);
        if (msgZoom > 0.002f) {
            // ease the bubble being typed into toward the middle of the page as it grows
            boolean pivotBubble = hash01(songSeed, li * 7 + 8) > 0.35f;
            if (pivotBubble) {
                canvas.translate((w * 0.5f - msgFocusX) * 0.08f * msgZoom, ((top + bottom) * 0.5f - msgFocusY) * 0.30f * msgZoom);
            }
        }
        canvas.translate(0f, msgScroll);
        drawLayout(canvas, lay, t, 1f, 0f, w, h);
        canvas.restore();
        if (prevModeT > 0f && prevModeLayout != null) {
            canvas.save();
            canvas.clipRect(0f, top, w, bottom);
            drawPrevMode(canvas, t, w, h);
            canvas.restore();
        }
        drawMessageChrome(canvas, w, h, t, lay, line, li);
    }

    /** Poster: tiny editorial metadata in the top corners with hairline rules, like a magazine cover. */
    private void drawPosterHud(Canvas c, int w, int h, float t) {
        float U = Math.min(w, h);
        float ts = 0.020f * U;
        float dur = durationSec > 0f ? durationSec : (lines.length > 0 ? lines[lines.length - 1].end : 0f);
        int sec = Math.max(0, Math.round(t));
        if (sec != clockSec) {
            clockSec = sec;
            clockText = fmtClock(t) + " / " + fmtClock(dur);
        }
        String left = clockText;
        if (vibe.bpm != hudBpm || hudRight.isEmpty()) {
            hudBpm = vibe.bpm;
            hudRight = (vibe.bpm > 0f ? Math.round(vibe.bpm) + " BPM  ·  " : "") + (vibe.name == null ? "" : vibe.name.toUpperCase(Locale.US));
        }
        String right = hudRight;
        float top = 0.070f * h;
        float margin = 0.045f * w;
        float ruleY = top + ts * 0.62f;
        float ruleW = 0.0016f * U;

        textPaint.setTypeface(messageTypeface());
        textPaint.setTextSize(ts);
        textPaint.setLetterSpacing(0.12f);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setAlpha(190);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setTextAlign(Paint.Align.LEFT);
        c.drawText(left, margin, top, textPaint);
        float lw = textPaint.measureText(left);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(right, w - margin, top, textPaint);
        float rw = textPaint.measureText(right);
        shapePaint.setColor(0x55FFFFFF);
        c.drawRect(margin, ruleY, margin + lw + ts * 0.4f, ruleY + ruleW, shapePaint);
        c.drawRect(w - margin - rw - ts * 0.4f, ruleY, w - margin, ruleY + ruleW, shapePaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(0f);
    }

    private String fmtClock(float sec) {
        int s = Math.max(0, Math.round(sec));
        int m = s / 60;
        int r = s % 60;
        return (m < 10 ? "0" : "") + m + ":" + (r < 10 ? "0" : "") + r;
    }

    // ---- surface

    private void drawLiquid(Canvas c, int w, int h, float time, float lift) {
        int gw = 64;
        int gh = Math.max(8, Math.round(64f * h / w));
        if (liquidBmp == null || liqW != gw || liqH != gh) {
            liqW = gw;
            liqH = gh;
            liquidBmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
            liquidPx = new int[gw * gh];
        }
        // the surface never stops: the mesh drifts at the song's own pace; ripples bend it
        Liquid.fill(liquidPx, gw, gh, palette, time * vibe.flowSpeed, lift, vibe.flowDepth, ripples, rippleCount);
        liquidBmp.setPixels(liquidPx, 0, gw, 0, 0, gw, gh);
        // depth: the far layer of the surface slides a little against the camera
        float px = 0f, py = 0f;
        if ("auto".equals(styleChoice) || Scene.GRAPH.equals(styleChoice) || "auto2".equals(styleChoice)) {
            px = -Math.max(-1f, Math.min(1f, camX / Math.max(1f, w) * 0.6f)) * 0.022f * w;
            py = -Math.max(-1f, Math.min(1f, camY / Math.max(1f, h) * 0.6f)) * 0.022f * h;
        }
        float s = 1.12f;   // overscan: the surface bleeds past every edge, never a picture in a frame
        c.save();
        c.translate(w * 0.5f + px, h * 0.5f + py);
        c.scale(s, s);
        fullRect.set(Math.round(-w * 0.5f), Math.round(-h * 0.5f), Math.round(w * 0.5f), Math.round(h * 0.5f));
        if (Build.VERSION.SDK_INT >= 33 && LiquidShader33.draw(c, liquidBmp, fullRect, time, lift)) {
            // Android 13+: the same mesh, refracted at full resolution by an AGSL shader
            c.restore();
            return;
        }
        c.drawBitmap(liquidBmp, null, fullRect, bmpPaint);
        c.restore();
    }

    /** A tileable 128x128 monochrome noise tile at ~5% alpha, made once. */
    private void ensureGrain() {
        if (grainBmp != null) return;
        int n = 128;
        grainBmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        int[] px = new int[n * n];
        Rng rng = new Rng(0x6A1D);
        for (int i = 0; i < px.length; i++) {
            float v = rng.next();
            int a = (int) (v * 26f);                 // 0..26 of 255: a quiet 5-10% speckle
            int lum = v > 0.5f ? 255 : 0;
            px[i] = (a << 24) | (lum << 16) | (lum << 8) | lum;
        }
        grainBmp.setPixels(px, 0, n, 0, 0, n, n);
        grainPaint.setShader(new android.graphics.BitmapShader(grainBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        grainPaint.setAlpha(255);
    }

    private void drawGrain(Canvas c, int w, int h) {
        ensureGrain();
        // a new offset every third frame, so the grain shimmers like film instead of sitting still
        long nowMs = SystemClock.uptimeMillis();
        if (nowMs - lastGrainShift > 48) {           // ~3 frames at 60 Hz, identical speed on 90/120 Hz
            lastGrainShift = nowMs;
            grainFrame++;
            grainMatrix.setTranslate(-((grainFrame * 37) % 128), -((grainFrame * 53) % 128));
            ((android.graphics.BitmapShader) grainPaint.getShader()).setLocalMatrix(grainMatrix);
        }
        grainPaint.setAlpha((int) Math.min(255f, 255f * (0.55f + 0.75f * audioHigh)));   // highs sparkle the grain
        c.drawRect(0f, 0f, w, h, grainPaint);
    }

    private void drawScrims(Canvas c, int w, int h) {
        if (scrimTop == null || scrimH != h) {
            scrimH = h;
            scrimTop = new LinearGradient(0f, 0f, 0f, h * 0.26f, 0xAA000000, 0x00000000, Shader.TileMode.CLAMP);
            scrimBottom = new LinearGradient(0f, h * 0.74f, 0f, h, 0x00000000, 0xA5000000, Shader.TileMode.CLAMP);
        }
        shapePaint.setShader(scrimTop);
        c.drawRect(0f, 0f, w, h * 0.26f, shapePaint);
        shapePaint.setShader(scrimBottom);
        c.drawRect(0f, h * 0.74f, w, h, shapePaint);
        shapePaint.setShader(null);
    }

    /** Where the artwork sits on the stage (same slot for the vinyl, the card and the caption). */
    private float[] artSlot(int w, int h, float time, float size) {
        float U = Math.min(w, h);
        int slot = ((songSeed % 4) + 4) % 4;
        float margin = 0.045f * U;
        float cx = (slot == 0 || slot == 2) ? w - margin - size * 0.5f : margin + size * 0.5f;
        float cy = (slot == 0 || slot == 1) ? margin + size * 0.5f : h - margin - size * 0.5f;
        cx += (float) Math.sin(time * 0.21f + songSeed) * 0.006f * U;
        cy += (float) Math.cos(time * 0.17f + songSeed) * 0.008f * U;
        return new float[]{cx, cy, (slot == 0 || slot == 1) ? 0f : 1f}; // [cx, cy, 0 = top half, 1 = bottom half]
    }

    private void drawArtCard(Canvas c, int w, int h, float time) {
        if (art == null || art.isRecycled()) return;
        float U = Math.min(w, h);
        float size = 0.24f * U;
        float[] slot = artSlot(w, h, time, size);
        float cx = slot[0], cy = slot[1];
        float rot = (((songSeed % 9) - 4) * 1.1f + (float) Math.sin(time * 0.13f) * 1.4f) * vibe.cardTilt;
        float radius = size * 0.12f;

        // the cover: a rounded card
        c.save();
        c.translate(cx, cy);
        c.rotate(rot);
        shapePaint.setColor(0x78000000);
        c.drawRoundRect(-size * 0.5f + U * 0.006f, -size * 0.5f + U * 0.010f, size * 0.5f + U * 0.006f, size * 0.5f + U * 0.010f, radius, radius, shapePaint);
        cardRect.set(-size * 0.5f, -size * 0.5f, size * 0.5f, size * 0.5f);
        cardPath.reset();
        cardPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
        int bw = art.getWidth(), bh = art.getHeight();
        int side = Math.min(bw, bh);
        artSrc.set((bw - side) / 2, (bh - side) / 2, (bw + side) / 2, (bh + side) / 2);
        c.save();
        c.clipPath(cardPath);
        bmpPaint.setAlpha(255);
        c.drawBitmap(art, artSrc, cardRect, bmpPaint);
        shapePaint.setColor(0x22000000);
        c.drawRect(cardRect, shapePaint);
        c.restore();
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, U * 0.0011f));
        shapePaint.setColor(0x2EFFFFFF);
        c.drawPath(cardPath, shapePaint);
        shapePaint.setStyle(Paint.Style.FILL);
        c.restore();

        // the record: a disc overlapping the cover's lower corner, on the left or the right
        if (vinyl) drawVinylCorner(c, cx, cy, rot, size, time, U);
    }

    /** A vinyl record laid over a corner of the cover (left or right, seeded per song). */
    private void drawVinylCorner(Canvas c, float cx, float cy, float rot, float size, float time, float U) {
        float dir = ((songSeed % 2) == 0) ? 1f : -1f;
        float r = size * 0.36f;
        float px = cx + dir * size * 0.40f;
        float py = cy + size * 0.30f;
        float angle = (time * 36f + songSeed) % 360f;   // one turn every 10 s of song
        float rad = (float) Math.toRadians(rot);

        c.save();
        c.translate(px, py);
        // shadow, then the disc
        shapePaint.setColor(0x70000000);
        c.drawCircle(U * 0.006f, U * 0.010f, r, shapePaint);
        shapePaint.setColor(0xFF101014);
        c.drawCircle(0f, 0f, r, shapePaint);
        // grooves
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, r * 0.016f));
        for (int i = 0; i < 5; i++) {
            float gr = r * (0.70f + 0.06f * i);
            shapePaint.setColor(i % 2 == 0 ? 0x1AFFFFFF : 0x0DFFFFFF);
            c.drawCircle(0f, 0f, gr, shapePaint);
        }
        // label: a colour from the cover, turning
        c.save();
        c.rotate(angle);
        float lr = r * 0.40f;
        shapePaint.setStyle(Paint.Style.FILL);
        shapePaint.setColor(Palette.vivid(palette.accents[0], 0.62f, 0.85f));
        c.drawCircle(0f, 0f, lr, shapePaint);
        shapePaint.setColor(0x33FFFFFF);
        c.drawCircle(-lr * 0.32f, -lr * 0.32f, lr * 0.22f, shapePaint);
        shapePaint.setColor(0xFF101014);
        c.drawCircle(lr * 0.45f, lr * 0.30f, lr * 0.10f, shapePaint);
        c.restore();
        // spindle hole and rim light
        shapePaint.setColor(0xFF060608);
        c.drawCircle(0f, 0f, r * 0.05f, shapePaint);
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, U * 0.0011f));
        shapePaint.setColor(0x38FFFFFF);
        c.drawCircle(0f, 0f, r - 1f, shapePaint);
        shapePaint.setStyle(Paint.Style.FILL);
        c.restore();
    }

    /** The album art as a record: black disc, grooves, the cover as its label, turning with the song. */
    private void drawVinyl(Canvas c, int w, int h, float time, float U) {
        float size = 0.27f * U;
        float[] slot = artSlot(w, h, time, size);
        float cx = slot[0], cy = slot[1];
        float r = size * 0.5f;
        float tilt = ((songSeed % 7) - 3) * 0.8f * vibe.cardTilt;
        float angle = (time * 36f + songSeed) % 360f; // one turn every 10 s of song

        c.save();
        c.translate(cx, cy);
        c.rotate(tilt);
        // soft shadow
        shapePaint.setColor(0x78000000);
        c.drawCircle(U * 0.006f, U * 0.010f, r, shapePaint);
        // the disc
        shapePaint.setColor(0xFF111116);
        c.drawCircle(0f, 0f, r, shapePaint);
        // grooves
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, r * 0.006f));
        for (int i = 0; i < 6; i++) {
            float gr = r * (0.70f + 0.045f * i);
            shapePaint.setColor(i % 2 == 0 ? 0x16FFFFFF : 0x0CFFFFFF);
            c.drawCircle(0f, 0f, gr, shapePaint);
        }
        // the label: the cover art, turning
        c.save();
        c.rotate(angle);
        float lr = r * 0.42f;
        cardPath.reset();
        cardPath.addCircle(0f, 0f, lr, Path.Direction.CW);
        int bw = art.getWidth(), bh = art.getHeight();
        int side = Math.min(bw, bh);
        artSrc.set((bw - side) / 2, (bh - side) / 2, (bw + side) / 2, (bh + side) / 2);
        cardRect.set(-lr, -lr, lr, lr);
        c.save();
        c.clipPath(cardPath);
        bmpPaint.setAlpha(255);
        c.drawBitmap(art, artSrc, cardRect, bmpPaint);
        c.restore();
        // a glint on the label so the turn is visible even on a flat cover
        shapePaint.setColor(0x22FFFFFF);
        c.drawCircle(-lr * 0.35f, -lr * 0.35f, lr * 0.16f, shapePaint);
        c.restore();
        // spindle hole and rim
        shapePaint.setColor(0xFF0A0A0D);
        c.drawCircle(0f, 0f, r * 0.045f, shapePaint);
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, U * 0.0011f));
        shapePaint.setColor(0x30FFFFFF);
        c.drawCircle(0f, 0f, r - 1f, shapePaint);
        shapePaint.setStyle(Paint.Style.FILL);
        c.restore();
    }

    /** The plain current line, one at a time, very small, under (or above) the artwork. */
    private void drawCaptionLine(Canvas c, int w, int h, LyricLine line) {
        if (line == null) return;
        float U = Math.min(w, h);
        float size = 0.24f * U;
        float[] slot = artSlot(w, h, 0f, size);
        float cx = slot[0];
        float half = size * 0.5f;
        float y = slot[2] == 0f ? slot[1] + half + 0.052f * U : slot[1] - half - 0.030f * U;
        float ts = 0.019f * U;
        textPaint.setTypeface(tfText != null && !legacyLook() ? tfText : medium);
        textPaint.setTextSize(ts);
        textPaint.setShadowLayer(ts * 0.3f, 0f, ts * 0.12f, 0x99000000);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setAlpha(150);
        String s = line.text;
        float maxW = Math.min(0.46f * w, 5.2f * size);
        if (textPaint.measureText(s) > maxW) {
            int n = s.length();
            while (n > 4 && textPaint.measureText(s.substring(0, n) + "…") > maxW) n--;
            s = s.substring(0, n).trim() + "…";
        }
        c.drawText(s, cx, y, textPaint);
    }

    /** A word just landed: stir the surface under it. */
    private void rippleAtWord(int li, int wordIndex, int w, int h) {
        if (w == 0 || h == 0 || li < 0 || li >= lines.length) return;
        try {
            float bx = -1f, by = -1f;
            if ("auto".equals(styleChoice)) {
                InfiniteRun run = infiniteFor();
                StageLayout lay = run.lines[li].layout;
                for (StageLayout.Box b : lay.boxes) {
                    if (b.wordIndex == wordIndex) {
                        bx = (run.lines[li].ox - camX + b.cx) / w;
                        by = (run.lines[li].oy - camY + b.cy) / h;
                        break;
                    }
                }
            } else if ("auto1".equals(styleChoice)) {
                return; // v1 keeps its own ripple ring
            } else if (!Scene.GRAPH.equals(styleFor(li))) {
                StageLayout lay = layoutFor(li);
                for (StageLayout.Box b : lay.boxes) {
                    if (b.wordIndex == wordIndex) {
                        bx = b.cx / w;
                        by = b.cy / h;
                        break;
                    }
                }
            } else {
                GraphRun run = graphFor();
                GraphRun.Placed p = run.lines[li];
                for (int i = 0; i < p.boxes.length; i++) {
                    if (p.boxes[i].wordIndex == wordIndex) {
                        bx = (p.boxes[i].cx - camX) / w;
                        by = (p.boxes[i].cy - camY) / h;
                        break;
                    }
                }
            }
            if (bx >= -0.1f && bx <= 1.1f && by >= -0.1f && by <= 1.1f) {
                addRipple(Math.max(0f, Math.min(1f, bx)), Math.max(0f, Math.min(1f, by)), 0.32f);
            }
        } catch (Throwable ignored) {
        }
    }

    // ---- the v1 backdrop, kept for Auto v1: full-bleed blurred art, blooms, ripple ring

    private void drawV1Backdrop(Canvas c, int w, int h, float time) {
        float zoom = 1.12f + 0.035f * (float) Math.sin(time * 0.07f);
        float panX = 0.014f * (float) Math.sin(time * 0.05f + 0.7f);
        float panY = 0.011f * (float) Math.cos(time * 0.041f);
        if (art == null) {
            shapePaint.setColor(Palette.mix(palette.base, palette.accents[0], 0.10f));
            c.drawRect(0f, 0f, w, h, shapePaint);
        } else {
            if (artBlur != null) drawCover(c, artBlur, zoom, panX, panY, 1f, w, h);
            drawCover(c, art, zoom, panX, panY, 0.30f, w, h);
        }
        if (v1Scrim == null || v1ScrimH != h) {
            v1ScrimH = h;
            v1Scrim = new LinearGradient(0f, 0f, 0f, h,
                    new int[]{0xC0000000, 0x70000000, 0x56000000, 0xD8000000},
                    new float[]{0f, 0.28f, 0.60f, 1f}, Shader.TileMode.CLAMP);
        }
        shapePaint.setShader(v1Scrim);
        c.drawRect(0f, 0f, w, h, shapePaint);
        shapePaint.setShader(null);

        if (blooms != null) {
            float boost = Math.min(1.5f, energy);
            for (int i = 0; i < 3; i++) {
                float ph = i * 2.1f;
                float bx = w * (0.5f + 0.36f * (float) Math.sin(time * 0.13f + ph));
                float by = h * (0.5f + 0.32f * (float) Math.cos(time * 0.11f + ph * 1.7f));
                float sc = 1f + 0.22f * boost + 0.05f * (float) Math.sin(time * 0.5f + i);
                bloomPaint.setShader(blooms[i]);
                bloomPaint.setAlpha((int) (255 * Math.min(1f, 0.62f + 0.38f * boost)));
                c.save();
                c.translate(bx, by);
                c.scale(sc, sc);
                c.drawCircle(0f, 0f, bloomR, bloomPaint);
                c.restore();
            }
            bloomPaint.setShader(null);
        }
        if (energy > 0.02f) {
            float k = 1f - energy;
            float rad = Math.min(w, h) * (0.06f + 0.60f * k);
            shapePaint.setStyle(Paint.Style.STROKE);
            shapePaint.setStrokeWidth(Math.max(2f, Math.min(w, h) * 0.006f));
            shapePaint.setColor(Palette.withAlpha(palette.accents[0], 0.45f * energy));
            c.drawCircle(w * 0.5f, h * 0.5f, rad, shapePaint);
            shapePaint.setStyle(Paint.Style.FILL);
        }
        if (vignette == null || vigW != w || vigH != h) {
            vignette = new RadialGradient(w / 2f, h / 2f, 0.72f * Math.max(w, h),
                    new int[]{0x00000000, 0x00000000, 0x8C000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            vigW = w;
            vigH = h;
        }
        shapePaint.setShader(vignette);
        c.drawRect(0f, 0f, w, h, shapePaint);
        shapePaint.setShader(null);
    }

    private void drawCover(Canvas c, Bitmap bmp, float zoom, float panX, float panY, float alpha, int w, int h) {
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        if (bw <= 0 || bh <= 0) return;
        float sc = Math.max(w / bw, h / bh) * zoom;
        bmpPaint.setAlpha((int) (Math.min(1f, alpha) * 255));
        c.save();
        c.translate(w / 2f + panX * w, h / 2f + panY * h);
        c.scale(sc, sc);
        c.drawBitmap(bmp, -bw / 2f, -bh / 2f, bmpPaint);
        c.restore();
    }

    // ---- links (curves + dotted arcs)

    private void drawLinks(Canvas c, StageLayout.Link[] links, float t, float alphaMul) {
        for (StageLayout.Link lk : links) {
            float frac = StageLayout.linkProgress(lk, t);
            if (frac <= 0.01f) continue;
            if (lk.dotted) {
                int count = (int) (frac * lk.curve.length / lk.dotGap);
                shapePaint.setColor(lk.color);
                for (int k = 0; k <= count; k++) {
                    float f = (k * lk.dotGap) / lk.curve.length;
                    lk.curve.pointAt(f, pt);
                    float a = lk.alpha * alphaMul * (0.30f + 0.70f * (k + 1) / (float) (count + 1));
                    shapePaint.setAlpha((int) (255f * Math.min(1f, a)));
                    c.drawCircle(pt[0], pt[1], lk.dotRadius, shapePaint);
                }
            } else {
                linkPath.reset();
                int idx = lk.curve.indexAt(frac);
                linkPath.moveTo(lk.curve.xs[0], lk.curve.ys[0]);
                for (int k = 1; k <= idx; k++) linkPath.lineTo(lk.curve.xs[k], lk.curve.ys[k]);
                lk.curve.pointAt(frac, pt);
                linkPath.lineTo(pt[0], pt[1]);
                linkPaint.setColor(lk.color);
                linkPaint.setAlpha((int) (255f * Math.min(1f, lk.alpha * alphaMul)));
                linkPaint.setStrokeWidth(lk.width);
                c.drawPath(linkPath, linkPaint);
            }
        }
    }

    // ---- typography (v3)

    private void drawLayout(Canvas c, StageLayout lay, float t, float alphaMul, float exit, int w, int h) {
        c.save();
        if (exit > 0f) {
            c.translate(0f, -exit * 0.08f * h);
            c.scale(1f + 0.04f * exit, 1f + 0.04f * exit, w * 0.5f, h * 0.5f);
            alphaMul *= Math.max(0f, 1f - exit);
        }
        if (lay.watermark != null) {
            // Poster: the hero word, huge and faint, drifting opposite to the foreground
            StageLayout.Watermark wm = lay.watermark;
            textPaint.setTypeface(typefaceFor(0));
            textPaint.setTextSize(wm.size);
            textPaint.setLetterSpacing(0f);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setAlpha((int) (255f * wm.alpha * alphaMul));
            textPaint.setShadowLayer(0f, 0f, 0f, 0);
            float driftX = (float) Math.sin(t * 0.09f + wm.phase) * 0.035f * w;
            c.drawText(wm.text, w * 0.5f - driftX, h * 0.5f + wm.size * 0.30f, textPaint);
        }
        if (Scene.MESSAGE.equals(lay.style)) {
            drawMessageThread(c, lay, t, alphaMul, w, h);
            c.restore();
            return;
        }
        drawLinks(c, lay.links, t, alphaMul);
        if (lay.bubbles != null) drawBubbles(c, lay, t, alphaMul);
        boolean trail = StageLayout.hasTrail(lay.style) && activeVibe().trails;
        boolean is3d = Scene.DEPTH.equals(lay.style);
        boolean slice = Scene.SLICE.equals(lay.style);
        boolean echo = Scene.ECHO.equals(lay.style);
        boolean glitch = Scene.GLITCH.equals(lay.style);
        boolean cinema = Scene.CINEMA.equals(lay.style);
        float heroStart = 1e9f;
        if (slice || echo) {
            for (StageLayout.Box b : lay.boxes) if (b.hero) heroStart = Math.min(heroStart, b.start);
        }
        for (StageLayout.Box b : lay.boxes) {
            lay.pose(b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            if (is3d) {
                // Depth: rotate around the box centre and push along Z with android.graphics.Camera
                float rx = pose.rotX + (float) Math.sin(t * 0.8f) * 1.4f;
                float ry = pose.rotY + stageTiltY;
                float k = 1f + pose.z / (0.95f * Math.min(w, h));
                if (rx != 0f || ry != 0f || k != 1f) {
                    cam3d.save();
                    cam3d.rotateX(rx);
                    cam3d.rotateY(ry);
                    cam3d.getMatrix(cam3dMatrix);
                    cam3d.restore();
                    float px = b.cx + pose.dx, py = b.cy + pose.dy;
                    cam3dMatrix.preTranslate(-px, -py);
                    cam3dMatrix.postTranslate(px, py);
                    cam3dMatrix.postScale(k, k, px, py);
                    c.save();
                    c.concat(cam3dMatrix);
                    drawBox(c, b, pose, alphaMul);
                    c.restore();
                    continue;
                }
            }
            if (trail) {
                float age = t - b.start;
                if (age > 0f && age < 0.45f && pose.alpha < 0.97f) {
                    for (int k = 1; k <= 2; k++) {
                        lay.pose(b, t - 0.028f * k, ghost);
                        if (ghost.alpha > 0.02f) drawBox(c, b, ghost, alphaMul * (k == 1 ? 0.24f : 0.12f));
                    }
                }
            }
            if (slice && b.hero) {
                // Slice: the hero word in two clipped halves; top half from the left, bottom from the right
                float u = Math.max(0f, Math.min(1f, (t - heroStart) / 0.22f));
                float s1 = 1f - (1f - u) * (1f - u) * (1f - u);        // cubic whip
                float off = Math.max(3f, 0.10f * w) * (1f - s1);
                float pad = b.size * 0.4f;
                float top = b.cy - b.size * 0.62f, bot = b.cy + b.size * 0.62f;
                float lx = b.cx - b.tw * 0.5f - pad, rx = b.cx + b.tw * 0.5f + pad;
                c.save();
                c.clipRect(lx - off, top, rx - off, b.cy);
                c.translate(-off, 0f);
                drawBox(c, b, pose, alphaMul);
                c.restore();
                c.save();
                c.clipRect(lx + off, b.cy, rx + off, bot);
                c.translate(off, 0f);
                drawBox(c, b, pose, alphaMul);
                c.restore();
                continue;
            }
            if (echo && b.hero) {
                // Echo: four hollow copies receding upward, ~35 ms apart, then the solid word
                for (int k = 4; k >= 1; k--) {
                    float age = t - (heroStart + k * 0.035f);
                    if (age <= 0f) continue;
                    float s1 = StageLayout.ease(age, 12f, 1f);
                    fxPose.dx = pose.dx + k * 0.014f * b.size * s1;
                    fxPose.dy = pose.dy - k * 0.16f * b.size * s1;
                    fxPose.sx = pose.sx * (1f - 0.03f * k);
                    fxPose.sy = pose.sy * (1f - 0.03f * k);
                    fxPose.rotDeg = pose.rotDeg;
                    fxPose.skewDeg = pose.skewDeg;
                    fxPose.alpha = pose.alpha;
                    fxPose.color = 0;
                    float a = alphaMul * (0.45f - 0.09f * (k - 1)) * s1;
                    drawBoxStroke(c, b, fxPose, a, Math.max(1.5f, b.size * 0.035f));
                }
                float pulse = 1f + 0.035f * Math.min(1f, punch);
                fxPose.dx = pose.dx;
                fxPose.dy = pose.dy;
                fxPose.sx = pose.sx * pulse;
                fxPose.sy = pose.sy * pulse;
                fxPose.rotDeg = pose.rotDeg;
                fxPose.skewDeg = pose.skewDeg;
                fxPose.alpha = pose.alpha;
                fxPose.color = 0;
                drawBox(c, b, fxPose, alphaMul);
                continue;
            }
            if (glitch) {
                float age = t - b.start;
                float g = Math.max(0f, 1f - age / 0.18f);
                if (split > 0.05f) g = Math.max(g, split * 0.9f);     // beat hits too
                if (g > 0.03f) {
                    // RGB split ghosts
                    float d = 4f + 4f * g;
                    drawGlitchGhost(c, b, pose, alphaMul * 0.55f * g, -d, SPLIT_CYAN);
                    drawGlitchGhost(c, b, pose, alphaMul * 0.55f * g, d, SPLIT_MAGENTA);
                    // horizontal strip slicing: three bands, each shifted
                    int tick = (int) (t * 30f);
                    float y0 = b.cy - b.size * 0.62f, y1 = b.cy + b.size * 0.62f;
                    float bandH = (y1 - y0) / 3f;
                    for (int k = 0; k < 3; k++) {
                        int hsh = (b.wordIndex * 31 + k * 7 + tick * 13) * 1103515245 + 12345;
                        float sh = ((hsh >>> 8) % 1000) / 1000f * 2f - 1f;
                        c.save();
                        c.clipRect(0f, y0 + k * bandH, w, y0 + (k + 1) * bandH);
                        c.translate(sh * 18f * g, 0f);
                        drawBoxText(c, b, pose, alphaMul, g > 0.45f ? scrambleGlyph(b, t) : null);
                        c.restore();
                    }
                    continue;
                }
            }
            if (cinema) {
                float age = t - b.start;
                if (age >= 0f && age < 0.26f) {
                    // rack focus: two soft halo passes converging onto the crisp glyph
                    float u = age / 0.26f;
                    for (int k = 2; k >= 1; k--) {
                        float grow = 1f + 0.10f * k * (1f - u);
                        fxPose.dx = pose.dx;
                        fxPose.dy = pose.dy;
                        fxPose.sx = pose.sx * grow;
                        fxPose.sy = pose.sy * grow;
                        fxPose.rotDeg = pose.rotDeg;
                        fxPose.skewDeg = pose.skewDeg;
                        fxPose.alpha = pose.alpha;
                        fxPose.color = 0;
                        drawHalo(c, b, fxPose, alphaMul * (k == 1 ? 0.22f : 0.13f) * (1f - u), b.size * (0.02f + 0.10f * (1f - u)));
                    }
                }
            }
            if (b.masked) {
                // masked baseline reveal: only the part above the line is visible while the hero word rises
                c.save();
                if (b.rotDeg != 0f) c.rotate(b.rotDeg, b.cx, b.cy);
                c.clipRect(b.cx - b.tw * 0.5f - b.size * 0.3f, b.cy - b.size * 0.66f,
                        b.cx + b.tw * 0.5f + b.size * 0.3f, b.cy + b.size * 0.66f);
                if (b.rotDeg != 0f) c.rotate(-b.rotDeg, b.cx, b.cy);
                drawBox(c, b, pose, alphaMul);
                c.restore();
            } else {
                drawBox(c, b, pose, alphaMul);
            }
        }
        if (slice && heroStart < 1e8f) {
            // the hairline along the cut fades as the halves lock (~180 ms)
            float a = 1f - Math.max(0f, Math.min(1f, (t - heroStart) / 0.18f));
            if (a > 0.02f) {
                float hx0 = 1e9f, hx1 = -1e9f, hy = 0f, hs = 0f;
                for (StageLayout.Box b : lay.boxes) {
                    if (!b.hero) continue;
                    hx0 = Math.min(hx0, b.cx - b.tw * 0.5f);
                    hx1 = Math.max(hx1, b.cx + b.tw * 0.5f);
                    hy = b.cy;
                    hs = b.size;
                }
                shapePaint.setColor(0xFFFFFFFF);
                shapePaint.setAlpha((int) (255f * a * 0.9f));
                float lw = Math.max(1.5f, 0.0015f * Math.min(w, h));
                c.drawRect(hx0 - hs * 0.15f, hy - lw * 0.5f, hx1 + hs * 0.15f, hy + lw * 0.5f, shapePaint);
            }
        }
        c.restore();
    }

    /** One bubble shape (rounded rect, or the highlight wipe rect, plus the Apple tail) at the origin. */
    private void drawBubbleShape(Canvas c, StageLayout.Bubble b, float a) {
        float hw = b.w * 0.5f, hh = b.h * 0.5f;
        shapePaint.setColor(b.color);
        shapePaint.setAlpha((int) (255 * Math.min(1f, a)));
        if (b.wipe) {
            c.drawRect(-hw, -hh, hw, hh, shapePaint);
            return;
        }
        float rad = b.radius > 0f ? b.radius : Math.min(hh, hw * 0.5f) * 0.92f;
        c.drawRoundRect(-hw, -hh, hw, hh, rad, rad, shapePaint);
        if (b.tail) {
            c.save();
            if (!b.tailRight) c.scale(-1f, 1f);
            float tw = rad * 0.70f, th = rad * 0.74f;
            tailPath.reset();
            tailPath.moveTo(hw - rad * 1.05f, hh - rad * 0.55f);
            tailPath.cubicTo(hw - rad * 0.55f, hh + th * 0.40f, hw + tw * 0.30f, hh + th * 0.80f, hw + tw, hh + th * 0.66f);
            tailPath.cubicTo(hw + tw * 0.55f, hh + th * 0.20f, hw + rad * 0.35f, hh - rad * 0.10f, hw + rad * 0.10f, hh - rad * 0.70f);
            tailPath.close();
            c.drawPath(tailPath, shapePaint);
            c.restore();
        }
    }

    /**
     * The whole Message thread: each bubble and its letters drawn as one unit under the bubble's
     * spring-pop pose, so text appears with the bubble (no typewriter, no colour flash).
     */
    private void drawMessageThread(Canvas c, StageLayout lay, float t, float alphaMul, int w, int h) {
        StageLayout.Bubble[] bs = lay.bubbles;
        if (bs == null) return;
        msgBoxPose.dx = 0f;
        msgBoxPose.dy = 0f;
        msgBoxPose.sx = 1f;
        msgBoxPose.sy = 1f;
        msgBoxPose.rotDeg = 0f;
        msgBoxPose.skewDeg = 0f;
        msgBoxPose.alpha = 1f;
        msgBoxPose.color = 0;
        for (int g = 0; g < bs.length; g++) {
            StageLayout.Bubble b = bs[g];
            StageLayout.poseBubble(b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            float a = pose.alpha * alphaMul;
            c.save();
            c.translate(b.cx + pose.dx, b.cy + pose.dy);
            c.scale(pose.sx, pose.sy);
            drawBubbleShape(c, b, a);
            c.restore();
            int fromWord = b.wordIndex;
            int toWord = g + 1 < bs.length ? bs[g + 1].wordIndex : Integer.MAX_VALUE;
            c.save();
            c.translate(b.cx + pose.dx, b.cy + pose.dy);
            c.scale(pose.sx, pose.sy);
            c.translate(-b.cx, -b.cy);
            float sB = StageLayout.ease(t - b.start, b.omega, b.zeta);
            float leftB = Math.max(0f, 1f - sB);
            for (StageLayout.Box box : lay.boxes) {
                if (box.wordIndex < fromWord || box.wordIndex >= toWord) continue;
                if ((box.inDx != 0f || box.inDy != 0f) && leftB > 0.001f) {
                    // the spread morph: letters fly in from both sides and converge into the bubble
                    c.save();
                    c.translate(box.inDx * leftB, box.inDy * leftB);
                    drawBox(c, box, msgBoxPose, alphaMul * pose.alpha);
                    c.restore();
                } else {
                    drawBox(c, box, msgBoxPose, alphaMul * pose.alpha);
                }
            }
            c.restore();
        }
    }

    /** A glitch ghost: the letter offset sideways in a flat colour. */
    private void drawGlitchGhost(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul, float dx, int[] rgb) {
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setColor(Color.rgb(rgb[0], rgb[1], rgb[2]));
        textPaint.setAlpha((int) (255f * Math.max(0f, Math.min(1f, alphaMul))));
        c.save();
        c.translate(b.cx + p.dx + dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
    }

    /** A scrambled glyph for the Glitch entrance (uppercase ASCII pool). */
    private String scrambleGlyph(StageLayout.Box b, float t) {
        int tick = (int) (t * 42f);
        int hsh = (b.wordIndex * 131 + b.letterIndex * 17 + tick * 7) * 1103515245 + 12345;
        int i = (hsh >>> 9) % GLITCH_CHARS.length;
        return GLITCH_CHARS[i];
    }

    /** A soft halo pass (rack focus) around the word. */
    private void drawHalo(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul, float blurPx) {
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setAlpha((int) (255f * Math.max(0f, Math.min(1f, alphaMul))));
        try {
            float r = Math.max(1f, blurPx);
            if (haloFilter == null || Math.abs(r - haloRadius) > haloRadius * 0.2f) {
                haloFilter = new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL);
                haloRadius = r;
            }
            textPaint.setMaskFilter(haloFilter);
        } catch (Throwable e) {
            textPaint.setMaskFilter(null);
        }
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        c.save();
        c.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        c.scale(p.sx, p.sy);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
        textPaint.setMaskFilter(null);
    }

    /** drawBox forced to an outline stroke (Echo copies). */
    private void drawBoxStroke(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul, float strokePx) {
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setColor(b.color);
        textPaint.setAlpha((int) (255f * Math.max(0f, Math.min(1f, alphaMul))));
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setStyle(Paint.Style.STROKE);
        textPaint.setStrokeWidth(strokePx);
        c.save();
        c.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        c.scale(p.sx, p.sy);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
        textPaint.setStyle(Paint.Style.FILL);
    }

    /** iOS Messages bubbles: rounded rect at the layout's radius, Apple tail on the last of a group, no shadow. */
    private void drawBubbles(Canvas c, StageLayout lay, float t, float alphaMul) {
        for (StageLayout.Bubble b : lay.bubbles) {
            StageLayout.poseBubble(b, t, pose);
            if (pose.alpha <= 0.004f) continue;
            c.save();
            c.translate(b.cx + pose.dx, b.cy + pose.dy);
            c.rotate(pose.rotDeg);
            c.scale(pose.sx, pose.sy);
            drawBubbleShape(c, b, pose.alpha * alphaMul);
            c.restore();
        }
    }

    /** The Message style's chrome: contact header, timestamp pill, Delivered/Read, typing dots, composer pill. */
    private void drawMessageChrome(Canvas c, int w, int h, float t, StageLayout lay, LyricLine line, int li) {
        float du = lay.msgUnit > 0f ? lay.msgUnit : StageLayout.dpUnit(w);
        float font = lay.msgFont > 0f ? lay.msgFont : StageLayout.IOS_FONT_DP * du;
        boolean dark = lay.msgDark;
        int meta = StageLayout.IOS_META;
        int ink = dark ? 0xFFFFFFFF : 0xFF000000;
        int blue = dark ? StageLayout.IOS_BLUE_DARK : StageLayout.IOS_BLUE_LIGHT;
        int inFill = dark ? StageLayout.IOS_IN_DARK : StageLayout.IOS_IN_LIGHT;

        // ---- contact header: 82 % page colour, hairline, circular avatar, name + chevron, artist
        float barH = 58f * du;
        float avatarR = 19f * du;
        float cy = barH * 0.60f;
        shapePaint.setColor(dark ? 0xD1000000 : 0xD1FFFFFF);
        c.drawRect(0f, 0f, w, barH, shapePaint);
        shapePaint.setColor(dark ? 0x4DFFFFFF : 0x1F000000);
        c.drawRect(0f, barH - Math.max(1f, 0.5f * du), w, barH, shapePaint);
        float ax = 16f * du + avatarR;
        if (art != null && !art.isRecycled()) {
            c.save();
            chromePath.reset();
            chromePath.addCircle(ax, cy, avatarR, Path.Direction.CW);
            c.clipPath(chromePath);
            int side = Math.min(art.getWidth(), art.getHeight());
            artSrc.set((art.getWidth() - side) / 2, (art.getHeight() - side) / 2, (art.getWidth() + side) / 2, (art.getHeight() + side) / 2);
            chromeRect.set(ax - avatarR, cy - avatarR, ax + avatarR, cy + avatarR);
            bmpPaint.setAlpha(255);
            c.drawBitmap(art, artSrc, chromeRect, bmpPaint);
            c.restore();
        } else {
            shapePaint.setColor(Palette.vivid(palette.accents[0], 0.6f, 0.85f));
            c.drawCircle(ax, cy, avatarR, shapePaint);
            if (!trackTitle.isEmpty()) {
                textPaint.setTypeface(messageTypeface());
                textPaint.setTextSize(17f * du);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setColor(0xFFFFFFFF);
                textPaint.setLetterSpacing(0f);
                c.drawText(trackTitle.substring(0, 1).toUpperCase(Locale.US), ax, cy + 6f * du, textPaint);
            }
        }
        float tx = 16f * du + avatarR * 2f + 10f * du;
        textPaint.setTypeface(messageTypeface());
        textPaint.setLetterSpacing(0f);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setTextSize(17f * du);
        textPaint.setColor(ink);
        textPaint.setTextAlign(Paint.Align.LEFT);
        String name = trackTitle.isEmpty() ? "Messages" : trackTitle;
        c.drawText(name, tx, cy - 1f * du, textPaint);
        float nameW = textPaint.measureText(name);
        textPaint.setColor(meta);
        textPaint.setTextSize(17f * du);
        c.drawText("\u203A", tx + nameW + 5f * du, cy - 1f * du, textPaint);
        textPaint.setColor(meta);
        textPaint.setTextSize(12f * du);
        c.drawText(trackArtist.isEmpty() ? "now playing" : trackArtist, tx, cy + 14f * du, textPaint);

        // ---- timestamp pill at the top of a new verse
        boolean newVerse = li == 0 || (lines[li].start - lines[li - 1].end) > 0.5f;
        if (newVerse) {
            textPaint.setTextSize(11f * du);
            textPaint.setColor(meta);
            textPaint.setTextAlign(Paint.Align.CENTER);
            c.drawText("Today " + timeOfDay(), w * 0.5f, barH + 20f * du, textPaint);
        }

        // ---- Delivered / Read under the latest outgoing bubble
        int lastOut = -1;
        for (int g = 0; g < lay.bubbles.length; g++) {
            if (lay.bubbles[g].tailRight && t >= lay.bubbles[g].start + 0.30f) lastOut = g;
        }
        if (lastOut >= 0) {
            StageLayout.Bubble b = lay.bubbles[lastOut];
            boolean read = false;
            for (int g = lastOut + 1; g < lay.bubbles.length; g++) {
                if (!lay.bubbles[g].tailRight && t >= lay.bubbles[g].start) read = true;
            }
            textPaint.setTextSize(9.5f * du);
            textPaint.setColor(meta);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            c.drawText(read ? "Read" : "Delivered", b.cx + b.w * 0.5f - 2f * du, b.cy + b.h * 0.5f + 14f * du, textPaint);
        }

        // ---- typing indicator: an incoming bubble with a left tail and three rising dots,
        //      scaled in from its bottom-left corner, ~420 ms before the next phrase lands
        float padH = lay.msgPadH, padV = lay.msgPadV, lineH = lay.msgLineH;
        float dotD = 8.5f * du;
        float pitch = 12.5f * du;
        float tW = Math.max(57.5f * du, 2f * padH + 2f * pitch + dotD);
        float tH = Math.max(35f * du, lineH + 2f * padV);
        float compH = 36f * du;
        float compY = h - 12f * du - compH;
        float tCx = 0.045f * w + tW * 0.5f;
        float tCy = compY - 12f * du - tH * 0.5f;
        for (int g = 0; g < lay.bubbles.length; g++) {
            float dtNext = lay.bubbles[g].start - t;
            if (dtNext > 0f && dtNext <= 0.42f) {
                float in = Math.max(0f, Math.min(1f, (0.42f - dtNext) / 0.18f));       // 180 ms in
                float sc = 0.4f + 0.6f * (1f - (1f - in) * (1f - in) * (1f - in));      // ease-out cubic
                typingBubble.cx = 0f;
                typingBubble.cy = 0f;
                typingBubble.w = tW;
                typingBubble.h = tH;
                typingBubble.radius = lay.msgRadius;
                typingBubble.color = inFill;
                typingBubble.tail = true;
                typingBubble.tailRight = false;
                typingBubble.wipe = false;
                c.save();
                // pivot on the bottom-left corner, like the reply bubble it becomes
                c.translate(tCx - tW * 0.5f, tCy + tH * 0.5f);
                c.scale(sc, sc);
                c.translate(-(tCx - tW * 0.5f), -(tCy + tH * 0.5f));
                drawBubbleShape(c, typingBubble, in);
                float ph = ((t * 1000f) % 1200f) / 1200f;                              // 1.2 s loop
                shapePaint.setColor(meta);
                for (int i = 0; i < 3; i++) {
                    float u = (ph - i * (200f / 1200f) + 1f) % 1f;                     // 0.2 s stagger
                    float bump = (float) Math.max(0f, Math.sin(Math.PI * Math.min(1f, u / 0.6f)));
                    shapePaint.setAlpha((int) (255 * in * (0.35f + 0.65f * bump)));
                    c.drawCircle(tCx - pitch + i * pitch, tCy - 3f * du * bump, dotD * 0.5f * (1f + 0.06f * bump), shapePaint);
                }
                c.restore();
                break;
            }
        }

        // ---- composer pill: placeholder + blue send circle, pulsing when an outgoing lyric sends
        chromeRect.set(12f * du, compY, w - 12f * du, compY + compH);
        shapePaint.setColor(dark ? 0xFF1C1C1E : 0xFFFFFFFF);
        c.drawRoundRect(chromeRect, compH * 0.5f, compH * 0.5f, shapePaint);
        shapePaint.setStyle(Paint.Style.STROKE);
        shapePaint.setStrokeWidth(Math.max(1f, 0.8f * du));
        shapePaint.setColor(dark ? 0x33FFFFFF : 0x268E8E93);
        c.drawRoundRect(chromeRect, compH * 0.5f, compH * 0.5f, shapePaint);
        shapePaint.setStyle(Paint.Style.FILL);
        textPaint.setTextSize(15f * du);
        textPaint.setColor(meta);
        textPaint.setTextAlign(Paint.Align.LEFT);
        c.drawText("iMessage", chromeRect.left + 16f * du, compY + compH * 0.5f + 5f * du, textPaint);

        float sendR = 13f * du;
        float sendCx = chromeRect.right - 6f * du - sendR;
        float sendCy = compY + compH * 0.5f;
        float pulse = 0f;
        for (int g = 0; g < lay.bubbles.length; g++) {
            if (!lay.bubbles[g].tailRight) continue;
            float age = t - lay.bubbles[g].start;
            if (age >= 0f && age < 0.30f) pulse = Math.max(pulse, 1f - age / 0.30f);
        }
        float ps = 1f + 0.18f * pulse;
        shapePaint.setColor(blue);
        c.drawCircle(sendCx, sendCy, sendR * ps, shapePaint);
        // the upward arrow
        chromePath.reset();
        float ar = sendR * 0.52f * ps;
        chromePath.moveTo(sendCx, sendCy - ar);
        chromePath.lineTo(sendCx + ar * 0.78f, sendCy + ar * 0.35f);
        chromePath.lineTo(sendCx + ar * 0.18f, sendCy + ar * 0.35f);
        chromePath.lineTo(sendCx + ar * 0.18f, sendCy + ar);
        chromePath.lineTo(sendCx - ar * 0.18f, sendCy + ar);
        chromePath.lineTo(sendCx - ar * 0.18f, sendCy + ar * 0.35f);
        chromePath.lineTo(sendCx - ar * 0.78f, sendCy + ar * 0.35f);
        chromePath.close();
        shapePaint.setColor(0xFFFFFFFF);
        c.drawPath(chromePath, shapePaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** Deterministic 0..1 hash of two ints (no allocation, same value every frame). */
    private static float hash01(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= (h >>> 16);
        return (h & 0x7FFFFFFF) / 2147483647f;
    }

    private String timeOfDay() {
        long now = SystemClock.uptimeMillis();
        if (now - timeOfDayAt < 30000L) return timeOfDayText;
        timeOfDayAt = now;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int hr = cal.get(java.util.Calendar.HOUR_OF_DAY);
        int mn = cal.get(java.util.Calendar.MINUTE);
        String ap = hr < 12 ? "AM" : "PM";
        int h12 = hr % 12;
        if (h12 == 0) h12 = 12;
        timeOfDayText = h12 + ":" + (mn < 10 ? "0" : "") + mn + " " + ap;
        return timeOfDayText;
    }

    private void drawBox(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul) {
        drawBoxText(c, b, p, alphaMul, null);
    }

    private void drawBoxText(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul, String override) {
        int col = p.color != 0 ? p.color : b.color;
        if (aodDim) col = 0xFFEDE6DA;
        float a = (Color.alpha(col) / 255f) * p.alpha * alphaMul * (b.backing ? 0.62f : 1f);
        if (a <= 0.004f) return;
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setLetterSpacing(b.fontRole == 3 || b.fontRole == 4 ? 0.02f : 0f);
        textPaint.setColor(col);
        textPaint.setAlpha((int) (255f * Math.min(1f, a)));
        if (b.fontRole == 2) {
            textPaint.setShadowLayer(0f, 0f, 0f, 0);        // message text is flat: no shadow, no colour flash
        } else if (p.color == 0 && b.highlight) {
            textPaint.setShadowLayer(Math.min(b.size * 0.40f, glowMax), 0f, 0f, Palette.withAlpha(col, 0.45f * Math.min(1f, a)));
        } else {
            textPaint.setShadowLayer(b.size * 0.10f, 0f, b.size * 0.045f, 0x99000000);
        }
        c.save();
        c.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        float breathe = 1f + (b.highlight ? 0.035f * audioMid : 0f);   // mids: the accent word breathes
        if (p.sx != 1f || p.sy != 1f || breathe != 1f) c.scale(p.sx * breathe, p.sy * breathe);
        if (p.skewDeg != 0f) c.skew((float) Math.tan(Math.toRadians(p.skewDeg)), 0f);
        float baseY = baseline();
        // RGB split on impact (Bold / Hype only, Edit FX on): a brief cyan/magenta ghost either side
        if (editFx && split > 0.05f && b.highlight && (vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE)) {
            float d = Math.max(1.5f, b.size * 0.022f) * (0.5f + 0.7f * split);
            drawTint(c, b.text, -d, baseY, SPLIT_CYAN, 0.55f * split);
            drawTint(c, b.text, d, baseY, SPLIT_MAGENTA, 0.55f * split);
        }
        String txt = override != null ? override : b.text;
        if (b.outline) {
            textPaint.setStyle(Paint.Style.STROKE);
            textPaint.setStrokeWidth(Math.max(1.5f, b.size * 0.045f));
            textPaint.setShadowLayer(0f, 0f, 0f, 0);
            c.drawText(txt, 0f, baseY, textPaint);
            textPaint.setStyle(Paint.Style.FILL);
        } else {
            c.drawText(txt, 0f, baseY, textPaint);
        }
        c.restore();
    }

    private void drawTint(Canvas c, String text, float dx, float baseY, int[] rgb, float alpha) {
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setColor(Color.rgb(rgb[0], rgb[1], rgb[2]));
        textPaint.setAlpha((int) (255f * Math.max(0f, Math.min(1f, alpha))));
        c.drawText(text, dx, baseY, textPaint);
    }

    private float baseline() {
        return -(textPaint.ascent() + textPaint.descent()) / 2f;
    }

    /** For the solo style: the line's words in a small karaoke row at the bottom. */
    private void drawSoloMini(Canvas c, LyricLine line, StageLayout lay, float t, int w) {
        float size = lay.soloMiniSize;
        textPaint.setTypeface(legacyLook() ? black : (tfText != null ? tfText : black));
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        float gap = 0.018f * w;
        float total = 0f;
        float[] widths = new float[line.words.length];
        for (int i = 0; i < line.words.length; i++) {
            textPaint.setTextSize(size);
            widths[i] = textPaint.measureText(line.words[i].text);
            total += widths[i] + (i > 0 ? gap : 0f);
        }
        float x = (w - total) / 2f;
        for (int i = 0; i < line.words.length; i++) {
            LyricWord word = line.words[i];
            boolean sung = t >= word.start;
            boolean active = sung && t < word.end;
            int col = lay.wordColors != null && i < lay.wordColors.length ? lay.wordColors[i]
                    : (i < lay.boxes.length ? lay.boxes[i].color : 0xFFFFFFFF);
            textPaint.setTextSize(size);
            textPaint.setColor(col);
            textPaint.setAlpha((int) (255 * (sung ? (active ? 1f : 0.75f) : 0.28f)));
            c.drawText(word.text, x, lay.soloMiniY, textPaint);
            x += widths[i] + gap;
        }
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    // ---- v3 auto: the infinite canvas

    private void drawInfinite(Canvas c, int li, float t, float dt, int w, int h) {
        InfiniteRun run = infiniteFor();
        float tx = run.camX(li), ty = run.camY(li);
        float u = Math.min(w, h);
        float prevX = camX, prevY = camY;
        if (!camInit || Math.abs(tx - camX) > w * 1.5f || Math.abs(ty - camY) > h * 1.5f) {
            camX = tx;
            camY = ty;
            camInit = true;
            camVx = 0f;
            camVy = 0f;
        } else {
            // whip-pan: fast while far from the target, a soft settle as it arrives
            float dist = (float) Math.hypot(tx - camX, ty - camY);
            float k = editFx ? InfiniteRun.camK(dt, dist, u) : 1f - (float) Math.exp(-dt * 4.6f);
            camX += (tx - camX) * k;
            camY += (ty - camY) * k;
        }
        if (dt > 0.0001f) {
            camVx = (camX - prevX) / dt;
            camVy = (camY - prevY) / dt;
        }
        float tiltTarget = editFx ? InfiniteRun.camTiltDeg(camVx, u) : 0f;
        camTilt += (tiltTarget - camTilt) * (1f - (float) Math.exp(-dt * 7f));
        float ps = editFx ? InfiniteRun.punchScale(punch) : 1f;

        c.save();
        c.translate(w * 0.5f, h * 0.5f);
        if (Math.abs(camTilt) > 0.01f) c.rotate(camTilt);
        if (ps != 1f) c.scale(ps, ps);
        c.translate(-w * 0.5f, -h * 0.5f);
        c.translate(-camX, -camY);

        // velocity ghost passes: only while the camera is really travelling
        float camSpeed = (float) Math.hypot(camVx, camVy);
        boolean ghost = editFx && camSpeed > 0.9f * w;
        if (ghost) {
            StageLayout cur0 = run.lines[li].layout;
            c.save();
            c.translate(run.lines[li].ox, run.lines[li].oy);
            for (int g = 2; g >= 1; g--) {
                c.save();
                c.translate(-camVx * 0.012f * g, -camVy * 0.012f * g);
                drawLayout(c, cur0, t, g == 1 ? 0.16f : 0.08f, 0f, w, h);
                c.restore();
            }
            c.restore();
        }

        int from = Math.max(0, li - 3);
        for (int k = from; k <= li; k++) {
            float a = AGE_ALPHA_INF[Math.min(AGE_ALPHA_INF.length - 1, li - k)];
            InfiniteRun.Placed p = run.lines[k];
            c.save();
            c.translate(p.ox, p.oy);
            drawLayout(c, p.layout, t, a, 0f, w, h);
            c.restore();
        }
        c.restore();
        StageLayout cur = run.lines[li].layout;
        if (Scene.SOLO.equals(cur.style)) drawSoloMini(c, lines[li], cur, t, w);
    }

    /** True when the given word of the line is its hero word (the anchor). */
    private boolean isHeroWord(int li, int wordIndex) {
        try {
            if ("auto".equals(styleChoice)) {
                StageLayout lay = infiniteFor().lines[li].layout;
                for (StageLayout.Box b : lay.boxes) if (b.wordIndex == wordIndex) return b.hero;
            } else if (!"auto1".equals(styleChoice) && !Scene.GRAPH.equals(styleFor(li))) {
                StageLayout lay = layoutFor(li);
                for (StageLayout.Box b : lay.boxes) if (b.wordIndex == wordIndex) return b.hero;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ---- graph: the continuous vine with a following camera

    private void drawGraph(Canvas c, int li, float t, float dt, int w, int h) {
        GraphRun run = graphFor();
        float tx = run.camX(li), ty = run.camY(li);
        if (!camInit || Math.abs(tx - camX) > w * 1.5f || Math.abs(ty - camY) > h * 1.5f) {
            camX = tx;
            camY = ty;
            camInit = true;
        } else {
            float k = 1f - (float) Math.exp(-dt * 4.2f);
            camX += (tx - camX) * k;
            camY += (ty - camY) * k;
        }
        c.save();
        c.translate(-camX, -camY);
        int from = Math.max(0, li - 2);
        for (int k = from; k <= li; k++) {
            float a = AGE_ALPHA[Math.min(AGE_ALPHA.length - 1, li - k)];
            GraphRun.Placed p = run.lines[k];
            drawLinks(c, p.links, t, a);
            // one dot per word (boxes are letters now), drawn when the word starts
            for (int i = 0; i < p.wordCount; i++) {
                float s = StageLayout.spring(t - p.wordStart[i], 16f * (0.72f + 0.50f * activeVibe().energy));
                if (s <= 0.01f) continue;
                shapePaint.setColor(0xFFFFFFFF);
                shapePaint.setAlpha((int) (200 * a * Math.min(1f, s * 1.5f)));
                c.drawCircle(p.nodeX[i], p.nodeY[i], p.nodeR[i] * (0.4f + 0.6f * s), shapePaint);
            }
            for (StageLayout.Box b : p.boxes) {
                GraphRun.pose(b, t, pose, activeVibe().energy);
                if (pose.alpha <= 0.004f) continue;
                drawBox(c, b, pose, a);
            }
        }
        c.restore();
    }

    // ---- v1 auto (legacy engine + legacy backdrop)

    private void drawAuto1(Canvas c, int li, float t, int w, int h) {
        LyricLine line = lines[li];
        if (li > 0 && t - line.start < EXIT_SEC) {
            drawV1Layout(c, v1LayoutFor(li - 1), lines[li - 1].end, 1f, (t - line.start) / EXIT_SEC, w, h);
        }
        LegacyV1.Layout lay = v1LayoutFor(li);
        drawV1Layout(c, lay, t, 1f, 0f, w, h);
        if (LegacyV1.SOLO.equals(lay.style)) drawV1SoloMini(c, line, lay, t, w);
    }

    private void drawV1Layout(Canvas c, LegacyV1.Layout lay, float t, float alphaMul, float exit, int w, int h) {
        c.save();
        if (lay.tiltDeg != 0f) c.rotate(lay.tiltDeg, w * 0.5f, h * 0.5f);
        if (exit > 0f) {
            c.translate(0f, -exit * 0.10f * h);
            c.scale(1f + 0.05f * exit, 1f + 0.05f * exit, w * 0.5f, h * 0.5f);
            alphaMul *= Math.max(0f, 1f - exit);
        }
        boolean trail = LegacyV1.hasTrail(lay.style);
        for (LegacyV1.Box b : lay.boxes) {
            LegacyV1.pose(lay, b, t, v1Pose);
            if (v1Pose.alpha <= 0.004f) continue;
            if (trail) {
                float age = t - b.start;
                if (age > 0f && age < 0.45f && v1Pose.alpha < 0.97f) {
                    for (int k = 1; k <= 2; k++) {
                        LegacyV1.pose(lay, b, t - 0.028f * k, v1Ghost);
                        if (v1Ghost.alpha > 0.02f) drawV1Box(c, b, v1Ghost, alphaMul * (k == 1 ? 0.26f : 0.13f));
                    }
                }
            }
            drawV1Box(c, b, v1Pose, alphaMul);
        }
        c.restore();
    }

    private void drawV1Box(Canvas c, LegacyV1.Box b, LegacyV1.Pose p, float alphaMul) {
        int col = p.color != 0 ? p.color : b.color;
        float a = (Color.alpha(col) / 255f) * p.alpha * alphaMul;
        if (a <= 0.004f) return;
        textPaint.setTypeface(black);
        textPaint.setTextSize(b.size);
        textPaint.setColor(col);
        textPaint.setAlpha((int) (255f * Math.min(1f, a)));
        if (p.color == 0 && b.highlight) {
            textPaint.setShadowLayer(Math.min(b.size * 0.40f, glowMax), 0f, 0f, Palette.withAlpha(col, 0.5f * Math.min(1f, a)));
        } else {
            textPaint.setShadowLayer(b.size * 0.10f, 0f, b.size * 0.045f, 0x99000000);
        }
        c.save();
        c.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        if (p.sx != 1f || p.sy != 1f) c.scale(p.sx, p.sy);
        if (p.skewDeg != 0f) c.skew((float) Math.tan(Math.toRadians(p.skewDeg)), 0f);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
    }

    private void drawV1SoloMini(Canvas c, LyricLine line, LegacyV1.Layout lay, float t, int w) {
        float size = lay.soloMiniSize;
        textPaint.setTypeface(bold);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        float gap = 0.018f * w;
        float total = 0f;
        float[] widths = new float[line.words.length];
        for (int i = 0; i < line.words.length; i++) {
            textPaint.setTextSize(size);
            widths[i] = textPaint.measureText(line.words[i].text);
            total += widths[i] + (i > 0 ? gap : 0f);
        }
        float x = (w - total) / 2f;
        for (int i = 0; i < line.words.length; i++) {
            LyricWord word = line.words[i];
            boolean sung = t >= word.start;
            boolean active = sung && t < word.end;
            int col = i < lay.boxes.length ? lay.boxes[i].color : 0xFFFFFFFF;
            textPaint.setTextSize(size);
            textPaint.setColor(col);
            textPaint.setAlpha((int) (255 * (sung ? (active ? 1f : 0.75f) : 0.28f)));
            c.drawText(word.text, x, lay.soloMiniY, textPaint);
            x += widths[i] + gap;
        }
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(black);
    }

    // ---- title card

    private StageLayout titleLayout(int w, int h) {
        String key = trackTitle + "|" + w + "x" + h + "|" + songSeed + "|" + palette.accents[0] + "|" + vibe.name;
        if (titleLayout != null && key.equals(titleLayoutKey)) return titleLayout;
        String[] words = trackTitle.trim().split("\\s+");
        if (trackTitle.trim().isEmpty()) words = new String[]{""};
        LyricWord[] lw = new LyricWord[words.length];
        for (int i = 0; i < words.length; i++) {
            float s = 0.25f + i * 0.10f;
            lw[i] = new LyricWord(words[i], s, s + 0.10f);
        }
        LyricLine line = new LyricLine(trackTitle, 0f, 9999f, lw, "en", 1, null);
        // laid out for the upper part of the screen only: the artist and caption sit below it
        titleLayout = StageLayout.build(Scene.DRIFT, line, w, Math.round(h * 0.72f), songSeed ^ LyricParser.hash(trackTitle), palette, measurer, activeVibe());
        titleLayoutKey = key;
        return titleLayout;
    }

    private void drawTitleCard(Canvas c, int w, int h, long now) {
        float et = (now - trackStartUptime) / 1000f;
        if (trackTitle.isEmpty()) {
            drawCentered(c, "Play a song in any player", w / 2f, h * 0.47f, h * 0.048f, bold, 0xFFFFFFFF, 1f, 0f);
            drawCentered(c, "LyricMotion follows what is playing", w / 2f, h * 0.47f + h * 0.07f, h * 0.026f, medium, 0xFFFFFFFF, 0.6f, 0f);
            return;
        }
        StageLayout tl = titleLayout(w, h);
        drawLayout(c, tl, et, 1f, 0f, w, h);

        if (!trackArtist.isEmpty()) {
            float alpha = clamp01((et - 0.45f) * 1.6f);
            textPaint.setTypeface(bold);
            textPaint.setTextSize(h * 0.026f);
            textPaint.setLetterSpacing(0.14f);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setAlpha((int) (255 * 0.70f * alpha));
            textPaint.setShadowLayer(h * 0.010f, 0f, h * 0.005f, 0x99000000);
            c.drawText(trackArtist.toUpperCase(), w / 2f, h * 0.855f, textPaint);
            textPaint.setLetterSpacing(0f);
        }
        if (!caption.isEmpty()) {
            float alpha = clamp01((et - 0.8f) * 1.2f);
            drawCentered(c, caption, w / 2f, h * 0.895f, h * 0.022f, medium, 0xFFFFFFFF, 0.60f * alpha, h * 0.003f);
        }
    }

    private void drawCentered(Canvas c, String s, float x, float y, float size, Typeface tf, int color, float alpha, float shadow) {
        textPaint.setTypeface(tf);
        textPaint.setTextSize(size);
        textPaint.setColor(color);
        textPaint.setAlpha((int) (255 * clamp01(alpha)));
        if (shadow > 0f) textPaint.setShadowLayer(shadow, 0f, shadow * 0.4f, 0x99000000);
        else textPaint.setShadowLayer(0f, 0f, 0f, 0);
        c.drawText(s, x, y, textPaint);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    // ------------------------------------------------------------------ background blur (v1 backdrop)

    /** A small, box-blurred copy of the artwork used as the soft backdrop of Auto v1. */
    private static Bitmap makeBlur(Bitmap src) {
        int sw = src.getWidth(), sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return null;
        int bw = 48;
        int bh = Math.max(1, Math.round(48f * sh / sw));
        Bitmap small = Bitmap.createScaledBitmap(src, bw, bh, true);
        int[] px = new int[bw * bh];
        small.getPixels(px, 0, bw, 0, 0, bw, bh);
        for (int pass = 0; pass < 2; pass++) boxBlur(px, bw, bh, 2);
        small.setPixels(px, 0, bw, 0, 0, bw, bh);
        int outW = Math.min(360, Math.max(64, sw / 2));
        int outH = Math.max(1, Math.round(outW * sh / (float) sw));
        return Bitmap.createScaledBitmap(small, outW, outH, true);
    }

    private static void boxBlur(int[] px, int w, int h, int radius) {
        int[] tmp = new int[px.length];
        int win = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int a = 0, r = 0, g = 0, b = 0;
                for (int k = -radius; k <= radius; k++) {
                    int xx = Math.max(0, Math.min(w - 1, x + k));
                    int p = px[row + xx];
                    a += (p >>> 24) & 255;
                    r += (p >> 16) & 255;
                    g += (p >> 8) & 255;
                    b += p & 255;
                }
                tmp[row + x] = ((a / win) << 24) | ((r / win) << 16) | ((g / win) << 8) | (b / win);
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = 0, r = 0, g = 0, b = 0;
                for (int k = -radius; k <= radius; k++) {
                    int yy = Math.max(0, Math.min(h - 1, y + k));
                    int p = tmp[yy * w + x];
                    a += (p >>> 24) & 255;
                    r += (p >> 16) & 255;
                    g += (p >> 8) & 255;
                    b += p & 255;
                }
                px[y * w + x] = ((a / win) << 24) | ((r / win) << 16) | ((g / win) << 8) | (b / win);
            }
        }
    }
}
