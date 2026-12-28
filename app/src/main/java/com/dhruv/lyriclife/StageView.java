package com.dhruv.lyriclife;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import com.dhruv.lyriclife.core.Backdrop;
import com.dhruv.lyriclife.core.BeatGrid;
import com.dhruv.lyriclife.core.Breaks;
import com.dhruv.lyriclife.core.GraphRun;
import com.dhruv.lyriclife.core.InfiniteRun;
import com.dhruv.lyriclife.core.LegacyV1;
import com.dhruv.lyriclife.core.Liquid;
import com.dhruv.lyriclife.core.Look;
import com.dhruv.lyriclife.core.LyricLine;
import com.dhruv.lyriclife.core.LyricParser;
import com.dhruv.lyriclife.core.LyricWord;
import com.dhruv.lyriclife.core.Moments;
import com.dhruv.lyriclife.core.Oklab;
import com.dhruv.lyriclife.core.Palette;
import com.dhruv.lyriclife.core.Scene;
import com.dhruv.lyriclife.core.EditorialRun;
import com.dhruv.lyriclife.core.SingRun;
import com.dhruv.lyriclife.core.StageLayout;
import com.dhruv.lyriclife.core.TextMeasurer;
import com.dhruv.lyriclife.core.Turn;
import com.dhruv.lyriclife.core.Vibe;
import com.dhruv.lyriclife.ui.Tr;

import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;

/**
 * The show. Modes:
 *   auto          lines on an infinite canvas; each keeps its place and the camera travels
 *   graph         one continuous vine of words with a following camera
 *   auto2, auto1  the automatic modes of earlier versions
 *   anything else one style for every line, line replacing line
 *
 * Almost everything drawn is worked out from the song position: word entrances, the camera, the
 * beat, punches, breaks. Nothing is remembered from frame to frame unless a person caused it (a
 * touch, a change of mode, play and pause), so motion is the same at any frame rate, a seek lands
 * on the right picture at once, and one still can be exported from a view that never ran.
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

    /** Words are shown this much before they are heard: an entrance needs time to be seen. */
    public static final float LEAD = 0.15f;
    private static final float EXIT_SEC = 0.30f;
    private static final float SWITCH_SEC = 0.5f;           // cross-fade between two modes
    private static final float[] AGE_ALPHA = {1f, 0.50f, 0.30f, 0f};            // graph: 3 lines
    private static final float[] AGE_ALPHA_INF = {1f, 0.42f, 0.20f, 0.08f, 0f}; // infinite canvas: 4 lines

    /** One mode with everything laid out for it, so two of them can be on screen during a switch. */
    private static final class Mode {
        final String id;
        StageLayout[] layouts;
        InfiniteRun infinite;
        GraphRun graph;
        LegacyV1.Layout[] v1;
        /** whole words, by their first letter's box: settled words are drawn in one piece */
        final IdentityHashMap<Object, String> words = new IdentityHashMap<>();
        /** where each word of the song sits on screen, 0..1; NaN until asked for */
        float[] wordX, wordY;
        /** per line: 0 not looked at yet, 1 its words reach the cover's corner, 2 they do not */
        byte[] corner;

        Mode(String id) {
            this.id = id;
        }
    }

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface black = Typeface.create("sans-serif-black", Typeface.BOLD);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final float glowMax;
    private final HashMap<String, Typeface> tfCache = new HashMap<>();
    private Typeface tfDisplay, tfText, tfMessage;

    private MediaWatcher.Clock clock;
    private Callback callback;

    // the song
    private LyricLine[] lines = new LyricLine[0];
    private Moments moments = new Moments(lines);
    private Breaks breaks = new Breaks(lines);
    private Scene[] scenes = new Scene[0];      // v2 auto scenes
    private int[] lineSeeds = new int[0];
    private int songSeed = 1;
    private Vibe vibe = Vibe.V2;
    private Palette palette = Palette.fallback(1), userPalette;
    private Bitmap art;
    private String trackTitle = "", trackArtist = "", caption = "";
    private float durationSec;
    private long trackStartUptime = now();

    // the look
    private Look look = new Look();
    /** where the dials that follow the song stand when it asks for nothing */
    private final float[] resting = new float[Look.DRIVEN.length];
    private BeatGrid grid = BeatGrid.NONE;
    private boolean beatSync = true;
    private float syncOffset;
    private float audioBass, audioMid, audioHigh;
    private boolean aod;
    /** the system's animations are switched off: no camera moves, hits, shakes or flashes */
    private boolean calm;

    // what is drawn
    private Mode mode = new Mode("auto"), leaving;
    /** id of the mode being drawn: during a switch the outgoing one takes its turn */
    private String styleChoice = "auto";
    private float leavingLeft;                  // seconds left of the switch
    private final StageSurface surface;
    private final StageCover coverArt = new StageCover();
    private StageLayout aodLayout;
    private int aodLine = -1;
    private int insetTop, insetBottom;

    // time
    private boolean playing = true, running, staticPreview;
    private long lastFrameUptime = now();
    /** seconds the surface has flowed; a double, because it runs for days on a phone used as a stand */
    private double flowTime;
    /** 1 while the song plays, easing to 0 when it is paused: the surface runs out instead of freezing */
    private float live = 1f;
    private float aodT;
    private final Liquid.Ripple[] touches = new Liquid.Ripple[8];
    private int touchCount;

    // this frame, from song time
    private static final int WORD_HITS = 10;
    private final Liquid.Ripple[] hits = new Liquid.Ripple[WORD_HITS + 8];
    private int hitCount;
    private float energy, swell, punch, split, jolt;
    private final Breaks.State rest = new Breaks.State();
    /** camera of the travelling modes: x, y, velocity x, velocity y */
    private final float[] cam = new float[4];
    /** how far the lines behind the newest one have aged; fractional while the camera is on its way */
    private final float[] arrived = new float[8];
    private int newest;

    // scratch
    private final StageLayout.Pose pose = new StageLayout.Pose();
    private final StageLayout.Pose ghost = new StageLayout.Pose();
    private final StageLayout.Pose fxPose = new StageLayout.Pose();
    private final LegacyV1.Pose v1Pose = new LegacyV1.Pose();
    private final LegacyV1.Pose v1Ghost = new LegacyV1.Pose();
    private final float[] pt = new float[2];
    private final float[] slot = new float[3];
    private final float[] boxOrigin = new float[2];
    private final Path linkPath = new Path();
    private final Path shapePath = new Path();
    private final RectF rect = new RectF();
    private final float[] corners = new float[8];
    private final Matrix turnMatrix = new Matrix();
    private final float[] turnValues = new float[9];
    private final BlurMaskFilter[] halos = new BlurMaskFilter[14];

    // text that changes at most once a second
    private boolean header = true;
    private int hudSec = -1;
    private String hudClock = "";
    private float hudBpm = -1f;
    private String hudMood = "";
    private long clockReadAt = -1L;
    private String clockText = "";
    private LyricLine captionFor;
    private float captionRoom;
    private String captionText = "";
    private boolean showTranslation = true;
    private LyricLine transFor;
    private float transRoom;
    private String[] transRows = new String[0];
    private LyricLine miniFor;
    private float miniSize;
    private float[] miniWidths = new float[0];

    // the quiet page (see quietPage)
    private int quietW, quietH;
    private boolean quietWide;
    private float quietX, quietY, quietCover, quietTextX, quietTop, quietSize;
    private String[] quietRows = new String[0];
    private String quietArtist = "";

    // the chat
    private int chatAccent, chatFill;
    private float chatRoom = -1f;
    private String chatName = "", chatFrom = "";

    // touch
    private long lastTapUptime;
    private float lastTapX, lastTapY, lastTouchX, lastTouchY, pinchSpan;

    private static final int CYAN = 0x00F0FF, MAGENTA = 0xFF0055;
    private static final String GLITCH_POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#/0123456789";
    private static final String[] GLITCH_CHARS = new String[GLITCH_POOL.length()];

    static {
        for (int i = 0; i < GLITCH_CHARS.length; i++) GLITCH_CHARS[i] = String.valueOf(GLITCH_POOL.charAt(i));
    }

    /** Has its own paint: layouts are built in the middle of a frame, and must not see the last text drawn. */
    private final TextMeasurer measurer = new TextMeasurer() {
        private final Paint.FontMetrics fm = new Paint.FontMetrics();
        private final android.graphics.Rect ink = new android.graphics.Rect();

        @Override
        public float width(String text, float sizePx) {
            return width(text, sizePx, 0);
        }

        @Override
        public float width(String text, float sizePx, int role) {
            measurePaint.setTypeface(typefaceFor(role));
            measurePaint.setTextSize(sizePx);
            return measurePaint.measureText(text);
        }

        /** How far below the centre of a box {@link #baselineOffset} puts the baseline, in em. */
        @Override
        public float baseline(int role) {
            measurePaint.setTypeface(typefaceFor(role));
            measurePaint.setTextSize(100f);
            measurePaint.getFontMetrics(fm);
            return -(fm.ascent + fm.descent) / 200f;
        }

        /** Ink of a text in em: height over the baseline, depth under it, empty space before and after. */
        @Override
        public void ink(String text, int role, float[] out) {
            measurePaint.setTypeface(typefaceFor(role));
            measurePaint.setTextSize(100f);
            measurePaint.getTextBounds(text, 0, text.length(), ink);
            out[0] = -ink.top / 100f;
            out[1] = Math.max(0, ink.bottom) / 100f;
            out[2] = ink.left / 100f;
            out[3] = (measurePaint.measureText(text) - ink.right) / 100f;
        }
    };

    public StageView(Context context) {
        super(context);
        textPaint.setTypeface(black);
        textPaint.setTextAlign(Paint.Align.CENTER);
        linkPaint.setStyle(Paint.Style.STROKE);
        linkPaint.setStrokeCap(Paint.Cap.ROUND);
        linkPaint.setStrokeJoin(Paint.Join.ROUND);
        float density = context.getResources().getDisplayMetrics().density;
        glowMax = 36f * density;
        surface = new StageSurface(density);
        for (int i = 0; i < touches.length; i++) touches[i] = new Liquid.Ripple(0f, 0f, 99f, 0f);
        for (int i = 0; i < hits.length; i++) hits[i] = new Liquid.Ripple(0f, 0f, 99f, 0f);
        setBackgroundColor(0xFF05050A);
    }

    // ------------------------------------------------------------------ wiring

    public void setClock(MediaWatcher.Clock c) {
        clock = c;
    }

    public void setCallback(Callback c) {
        callback = c;
    }

    /** Everything tunable about the picture, in one object. The view keeps its own copy. */
    public void setLook(Look l) {
        Look next = l == null ? new Look() : l.copy();
        boolean relay = relays(look, next);
        String id = next.mode;
        next.mode = look.mode;
        look = next;
        for (int i = 0; i < resting.length; i++) resting[i] = look.num(Look.DRIVEN[i]);
        if (relay) forgetLayouts();
        quietW = 0;
        applyColours();
        setStyle(id);
        refresh();
    }

    public Look getLook() {
        return look;
    }

    /** Whether going from one look to another moves or re-sets any word. */
    private static boolean relays(Look a, Look b) {
        return a.typeScale != b.typeScale || a.spacing != b.spacing || a.motion != b.motion || a.spread != b.spread
                || a.tilt != b.tilt || a.links != b.links || a.acts != b.acts || !a.chorus.equals(b.chorus) || a.sing != b.sing || !a.font.equals(b.font)
                || !a.entrance.equals(b.entrance) || !a.textCase.equals(b.textCase);
    }

    public void setStyle(String styleId) {
        String id = styleId == null ? "auto" : styleId;
        look.mode = id;
        if (id.equals(mode.id)) return;
        // the outgoing mode keeps its layouts and stays on stage for the length of the cross-fade
        if (!staticPreview && isAttachedToWindow() && getWidth() > 0) {
            leaving = mode;
            leavingLeft = SWITCH_SEC;
        }
        mode = new Mode(id);
        styleChoice = id;
        refresh();
    }

    public String getStyle() {
        return mode.id;
    }

    public void setSyncOffset(float sec) {
        syncOffset = sec;
        refresh();
    }

    public void setVinyl(boolean on) {
        look.vinyl = on;
        quietW = 0;
        refresh();
    }

    /** The translated line, in a small second line under the lyric. Off shows nothing extra. */
    public void setShowTranslation(boolean on) {
        if (showTranslation == on) return;
        showTranslation = on;
        invalidate();
    }

    public void setCaptionLine(boolean on) {
        look.caption = on;
        refresh();
    }

    /** Motion trails, colour split and shake. Off = clean. */
    public void setEditFx(boolean on) {
        look.fx = on;
        refresh();
    }

    /** Background: -1 = by mood, else a Backdrop id. Custom colours optional. */
    public void setBackdrop(int style, boolean custom, int c0, int c1, int c2, float flow, float intensity) {
        look.backdrop = Math.max(-1, Math.min(Backdrop.NAMES.length - 1, style));
        look.customColors = custom;
        look.c0 = c0;
        look.c1 = c1;
        look.c2 = c2;
        look.num("flow", flow).num("intensity", intensity);
        applyColours();
        refresh();
    }

    private void applyColours() {
        userPalette = look.customColors ? new Palette(new int[]{look.c0, look.c1, look.c2}, Oklab.shade(look.c0, 0.17f, 0.4f)) : null;
    }

    /** False switches every reaction to the beat off. */
    public void setBeatSync(boolean on) {
        beatSync = on;
    }

    /** The beat in song time; BeatGrid.NONE when no trustworthy beat is known. */
    public void setBeatGrid(BeatGrid g) {
        grid = g == null ? BeatGrid.NONE : g;
    }

    /** Real-time audio energy bands 0..1 (bass, mids, highs); zero = no audio reactivity. */
    public void setAudioLevels(float bass, float mid, float high) {
        audioBass = bass;
        audioMid = mid;
        audioHigh = high;
    }

    /** Always-on black: everything fades to black and the line is drawn slow and dim. */
    public void setAod(boolean on) {
        if (aod == on) return;
        aod = on;
        refresh();
    }

    public void setPlaying(boolean on) {
        if (playing == on) return;
        playing = on;
        refresh();
    }

    public void setDuration(float sec) {
        durationSec = sec;
        hudSec = -1;
    }

    /** Settings thumbnails: one still frame at a fixed time, no frame loop. */
    public void setStaticPreview(boolean on) {
        staticPreview = on;
        if (on) stop();
    }

    /**
     * Room at the top and bottom, in px, that the words and the cover keep out of. The background
     * still fills the whole view.
     */
    public void setContentInsets(int top, int bottom) {
        if (insetTop == top && insetBottom == bottom) return;
        insetTop = Math.max(0, top);
        insetBottom = Math.max(0, bottom);
        forgetLayouts();
        refresh();
    }

    /** A ripple on the surface at a stage position (0..1 of width / height). */
    public void addRipple(float fx, float fy, float amp) {
        int s = 0;
        for (int i = 1; i < touches.length; i++) if (touches[i].age > touches[s].age) s = i;
        touches[s].x = fx;
        touches[s].y = fy;
        touches[s].age = 0f;
        touches[s].amp = amp;
        refresh();
    }

    /** Off when a credit is printed where Poster has its header. */
    public void setHeader(boolean on) {
        header = on;
    }

    public void setSongSeed(int seed) {
        songSeed = seed;
        readSong();
    }

    /** The song's type system: fonts, motion energy, accent strength, surface flow. */
    public void setVibe(Vibe v) {
        if (v != null && tfDisplay != null && v.same(vibe)) return;       // asked on every move of a slider
        vibe = v == null ? Vibe.V2 : v;
        tfDisplay = typeface(vibe.displayFont);
        tfText = typeface(vibe.textFont);
        hudBpm = -1f;
        forgetLayouts();
        refresh();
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
            coverArt.art(artwork);
            surface.art(artwork);
        }
        if (changed) trackStartUptime = now();
        quietW = 0;
        chatRoom = -1f;
        refresh();
    }

    public void setPalette(Palette p) {
        if (p == null) return;
        palette = p;
        forgetLayouts();
        refresh();
    }

    public void setStatus(int newStatus, String newCaption) {
        caption = newCaption == null ? "" : newCaption;
        if (newStatus != STATUS_SYNCED && newStatus != STATUS_UNSYNCED) trackStartUptime = now();
        refresh();
    }

    public void setLyrics(LyricLine[] newLines) {
        lines = newLines == null ? new LyricLine[0] : newLines;
        readSong();
    }

    private void readSong() {
        com.dhruv.lyriclife.core.WordActs.mark(lines);
        moments = new Moments(lines);
        breaks = new Breaks(lines);
        scenes = new Scene[lines.length];
        lineSeeds = new int[lines.length];
        for (int i = 0; i < lines.length; i++) {
            scenes[i] = Scene.choose(lines[i], songSeed, null);
            lineSeeds[i] = songSeed ^ LyricParser.hash(lines[i].text);
        }
        forgetLayouts();
        refresh();
    }

    // ------------------------------------------------------------------ type

    private Typeface typeface(String path) {
        if (path == null) return black;
        Typeface t = tfCache.get(path);
        if (t == null) {
            t = Faces.get(getContext(), path);
            if (t == null) t = black;
            tfCache.put(path, t);
        }
        return t;
    }

    private boolean legacyLook() {
        return "auto1".equals(styleChoice) || "auto2".equals(styleChoice);
    }

    /** 0 display, 1 text, 2 message, 3 serif, 4 serif italic. */
    private Typeface typefaceFor(int role) {
        if (legacyLook()) return black;
        if (role == 2) return messageTypeface();
        if (role == 3) return typeface("fonts/InstrumentSerif-Regular.ttf");
        if (role == 4) return typeface("fonts/InstrumentSerif-Italic.ttf");
        if (tfDisplay == null) return black;
        return role == 0 ? tfDisplay : tfText;
    }

    /** Inter at medium weight: the chat, and every small label on the stage. */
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

    // ------------------------------------------------------------------ layouts

    private void forgetLayouts() {
        mode = new Mode(mode.id);
        leaving = null;
        leavingLeft = 0f;
        aodLayout = null;
        quietW = 0;
        chatRoom = -1f;
        captionFor = null;
        miniFor = null;
    }

    /** Height left for the words. */
    private int stageHeight() {
        return Math.max(1, getHeight() - insetTop - insetBottom);
    }

    private String styleFor(int i) {
        if ("auto2".equals(styleChoice)) return scenes[i].template;
        if (!look.chorus.isEmpty() && lines[i].repeats >= 2 && perLine(styleChoice) && perLine(look.chorus)) return look.chorus;
        return styleChoice;
    }

    /** Layouts that set each line on a page of its own, so that two of them can take turns. */
    private static boolean perLine(String id) {
        if (Scene.MESSAGE.equals(id) || Scene.GRAPH.equals(id) || Scene.SING.equals(id) || Scene.EDITORIAL.equals(id)) return false;
        for (String s : Scene.ALL) if (s.equals(id)) return true;
        return false;
    }

    /** The song turns the dials that are linked to it. */
    private void drive(float t, int li) {
        for (int i = 0; i < Look.DRIVEN.length; i++) {
            if (look.drive[i] == 0) continue;
            float v = 0f;
            switch (look.drive[i]) {
                case 1: v = grid.known() ? (float) Math.pow(1f - grid.phase(t), 2.5) : energy; break;
                case 2: v = energy; break;
                case 3: v = voice(t, li); break;
                case 4: v = li >= 0 && lines[li].repeats >= 2 ? smooth((t - lines[li].start) / 0.5f + (li > 0 && lines[li - 1].repeats >= 2 ? 1f : 0f)) : 0f; break;
                case 5: v = lines.length == 0 ? 0f : clamp01(t / Math.max(1f, lines[lines.length - 1].end)); break;
                default: break;
            }
            Look.Knob k = Look.knob(Look.DRIVEN[i]);
            look.num(k.key, resting[i] + 0.6f * (k.max - k.min) * clamp01(v));
        }
    }

    /** How long the word on the lips has been held, 0..1. */
    private float voice(float t, int li) {
        if (li < 0) return 0f;
        for (com.dhruv.lyriclife.core.LyricWord w : lines[li].words) if (t >= w.start && t < w.end + 0.3f) {
            return smooth((t - w.start) / 1.2f) * (1f - smooth((t - w.end) / 0.3f));
        }
        return 0f;
    }

    private StageLayout layoutFor(int i) {
        if (mode.layouts == null || mode.layouts.length != lines.length) mode.layouts = new StageLayout[lines.length];
        StageLayout lay = mode.layouts[i];
        if (lay == null) {
            if (Scene.MESSAGE.equals(styleFor(i))) {
                // the whole thread up to this line: older bubbles stay and scroll up, like a real chat
                lay = StageLayout.buildMessageThread(lines, i, chatWidth(getWidth(), stageHeight()), stageHeight(), songSeed, palette, measurer, activeVibe());
            } else {
                lay = StageLayout.build(styleFor(i), lines[i], getWidth(), stageHeight(), lineSeeds[i], palette, measurer, activeVibe(), look);
            }
            mode.layouts[i] = lay;
        }
        return lay;
    }

    private InfiniteRun infiniteFor() {
        if (mode.infinite == null) {
            mode.infinite = InfiniteRun.build(lines, getWidth(), stageHeight(), songSeed, palette, measurer, activeVibe(), look);
        }
        return mode.infinite;
    }

    private GraphRun graphFor() {
        if (mode.graph == null) {
            mode.graph = GraphRun.build(lines, getWidth(), stageHeight(), songSeed, palette, measurer, activeVibe(), look);
        }
        return mode.graph;
    }

    private LegacyV1.Layout v1LayoutFor(int i) {
        if (mode.v1 == null || mode.v1.length != lines.length) mode.v1 = new LegacyV1.Layout[lines.length];
        LegacyV1.Layout lay = mode.v1[i];
        if (lay == null) {
            String style = LegacyV1.chooseStyle(lines[i], songSeed);
            float tilt = LegacyV1.tiltFor(lines[i], songSeed);
            lay = LegacyV1.build(style, lines[i], getWidth(), stageHeight(), lineSeeds[i], palette, measurer, tilt);
            mode.v1[i] = lay;
        }
        return lay;
    }

    // ------------------------------------------------------------------ frame loop

    public void start() {
        if (staticPreview || !isAttachedToWindow()) return;
        readMotionScale();
        running = true;
        lastFrameUptime = now();
        wake();
    }

    public void stop() {
        running = false;
        removeCallbacks(tick);
    }

    /** Redraws now, and brings a resting loop back to full rate for whatever just changed. */
    private void refresh() {
        invalidate();
        wake();
    }

    /** There is one loop: any pending round is taken back before a new one is posted. */
    private void wake() {
        if (!running) return;
        removeCallbacks(tick);
        postOnAnimation(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            if (moving()) postOnAnimation(this);
            else postDelayed(this, aod && playing ? 60 : 1000);
        }
    };

    /**
     * Whether the next frame can differ from this one. A paused stage runs at full rate until the
     * last ripple, fade and drift has settled, then only wakes once a second to move the picture
     * by a hair, so an OLED never holds the same edge for long.
     */
    private boolean moving() {
        if (Math.abs((aod ? 1f : 0f) - aodT) > 0.004f || leavingLeft > 0f) return true;
        if (aod) return false;
        if (playing || live > 0.004f || surface.changing(now())) return true;
        for (Liquid.Ripple r : touches) if (r.age < Liquid.RIPPLE_LIFE) return true;
        return now() - trackStartUptime < 3500L;
    }

    /** Animations switched off in the system settings (accessibility, battery) quieten the stage too. */
    private void readMotionScale() {
        try {
            calm = Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Throwable e) {
            calm = false;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        forgetLayouts();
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
                moved = false;
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                pinchSpan = pointerSpan(e);
                moved = true;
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
                    moved = true;
                    // dragging a finger stirs the surface: a faint ripple every ~24 px
                    lastTouchX = e.getX();
                    lastTouchY = e.getY();
                    addRipple(e.getX() / w, e.getY() / h, 0.45f);
                }
            } else if (action == MotionEvent.ACTION_UP) {
                performClick();
                long now = now();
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
                    } else if (!moved) {
                        callback.onTap();
                    }
                }
            }
        }
        return true;
    }

    /** This touch became a pinch or a drag, so lifting the finger is not a tap. */
    private boolean moved;

    @Override
    protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        removeCallbacks(tick);
        if (v == VISIBLE && running) {
            lastFrameUptime = now();
            wake();
        }
    }

    private float pointerSpan(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0f;
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    /** The line on stage right now, or null when nobody is singing. For the notification. */
    public LyricLine currentLine() {
        if (lines == null || lines.length == 0 || clock == null) return null;
        float t = clock.positionSec() + LEAD - syncOffset;
        int li = LyricParser.lineAt(lines, t);
        return li >= 0 && li < lines.length ? lines[li] : null;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    // ------------------------------------------------------------------ one frame

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = now();
        float dt = Math.min(0.1f, Math.max(0f, (now - lastFrameUptime) / 1000f));
        lastFrameUptime = now;
        float t = clock != null ? clock.positionSec() + LEAD - syncOffset : 0f;
        int li = LyricParser.lineAt(lines, t);
        breaks.at(t, li, rest);
        advance(dt, t);
        react(t, li);
        drive(t, li);

        if (aodT < 0.99f) drawScene(canvas, w, h, now, t, li);
        if (aodT > 0.01f) drawAod(canvas, w, h, t, li, smooth(aodT));
    }

    /** The few things that do run on the clock on the wall: what people did, and the surface. */
    private void advance(float dt, float t) {
        float pace = vibe.flowSpeed * look.flow;
        if (running) {
            live += ((playing ? 1f : 0f) - live) * (1f - (float) Math.exp(-dt * 2.4f));
            aodT += ((aod ? 1f : 0f) - aodT) * (1f - (float) Math.exp(-dt * 5f));
            flowTime += dt * pace * live;
        } else {
            // nothing is running: a still for a preview or an exported card, the same every time
            live = 1f;
            aodT = aod ? 1f : 0f;
            flowTime = Math.max(0f, t) * pace;
        }
        for (Liquid.Ripple r : touches) r.age += dt;
        if (leavingLeft > 0f) {
            leavingLeft -= dt;
            if (leavingLeft <= 0f) leaving = null;
        }
    }

    /** What the song is doing to the picture at this moment, all of it a function of song time. */
    private void react(float t, int li) {
        int last = moments.lastWord(t, li);
        energy = last < 0 ? 0f : (float) Math.exp(-3.4f * (t - moments.at[last]));
        float sinceHero = moments.sinceHero(t, li);
        boolean loud = vibe.kind == Vibe.BOLD || vibe.kind == Vibe.HYPE;
        boolean flashes = look.fx && loud && !calm;
        punch = 0.8f * hit(sinceHero);
        // the split lands when the word has locked into place, not while its letters are still flying
        float sinceFlash = moments.sinceFlash(t, li) - 0.12f;
        split = flashes && sinceFlash >= 0f ? (float) Math.exp(-11f * sinceFlash) : 0f;
        jolt = look.fx && !calm ? hit(sinceHero) : 0f;

        swell = 0f;
        if (beatSync && grid.known() && look.beat > 0f) {
            float trust = grid.confidence * look.beat * live;
            float phase = grid.phase(t);
            swell = 0.34f * trust * (float) Math.pow(1f - phase, 3.5);
            if (Math.floorMod(grid.index(t), 4L) == 0) {
                float sinceBar = phase * 60f / grid.bpm;
                punch = Math.max(punch, 0.8f * trust * hit(sinceBar));
                if (flashes) split = Math.max(split, 0.4f * trust * (float) Math.exp(-11f * sinceBar));
            }
        }
        punch = calm ? 0f : Math.min(1f, punch) * look.camera;
    }

    /** A blow and its decay: up within two frames, most of it gone after a third of a second. */
    private static float hit(float age) {
        return age < 0f || age > 2f ? 0f : Math.min(1f, age / 0.035f) * (float) Math.exp(-age * 6.5f);
    }

    private void drawScene(Canvas canvas, int w, int h, long now, float t, int li) {
        // a chat is a different room: it covers the stage, which goes on existing underneath
        boolean chat = Scene.MESSAGE.equals(mode.id);
        float chatIn = chat && li == 0 ? smooth((t - lines[0].start) / 0.35f) : 1f;
        boolean covered = chat && li >= 0 && leaving == null && chatIn >= 1f;
        if (!covered) {
            gatherHits(t, li, h);
            drawSurface(canvas, w, h, now, t, li);
        }

        int ch = stageHeight();
        canvas.save();
        canvas.translate(0f, insetTop);
        if (!playing && !covered) {
            // paused: the type creeps a few pixels so an OLED never holds one frame still
            float k = 1f - live;
            canvas.translate((float) Math.sin((now % 257611L) / 41000.0) * 0.006f * w * k, (float) Math.cos((now % 358142L) / 57000.0) * 0.004f * h * k);
        }
        if (li < 0) {
            drawIntro(canvas, w, ch, now, t);
        } else {
            boolean plain = !covered && !Scene.MESSAGE.equals(mode.id);
            if (plain) {
                drawCover(canvas, w, ch, t, li, rest.show, 1f);
                if (look.caption && rest.leave <= 0f) drawCaption(canvas, w, ch, lines[li]);
                if (showTranslation && rest.leave <= 0f) drawSecondLine(canvas, w, ch, lines[li]);
            }
            float in = leaving == null ? 1f : smooth(1f - leavingLeft / SWITCH_SEC);
            if (in < 1f) {
                Mode coming = mode;
                canvas.saveLayerAlpha(0f, -insetTop, w, h - insetTop, Math.round(255f * (1f - in)));
                mode = leaving;
                styleChoice = leaving.id;
                try {
                    drawMode(canvas, li, t, w, ch);
                } finally {
                    mode = coming;
                    styleChoice = coming.id;
                    canvas.restore();
                }
            }
            float a = in * chatIn;
            if (a > 0.004f) {
                if (a < 1f) canvas.saveLayerAlpha(0f, -insetTop, w, h - insetTop, Math.round(255f * a));
                drawMode(canvas, li, t, w, ch);
                if (a < 1f) canvas.restore();
            }
            if (plain && rest.show > 0.004f) drawQuiet(canvas, w, ch, t, rest.show, rest.age - 1.1f);
        }
        canvas.restore();
    }

    private void drawSurface(Canvas c, int w, int h, long now, float t, int li) {
        StageSurface s = surface;
        s.still = staticPreview;
        // the first version stood its words on the blurred cover
        s.style = look.backdrop >= 0 ? look.backdrop : "auto1".equals(styleChoice) ? Backdrop.ART : Backdrop.autoFor(vibe.kind);
        s.palette = userPalette != null ? userPalette : palette;
        s.time = flowTime;
        s.intensity = look.intensity;
        s.depth = vibe.flowDepth;
        s.dim = look.dim;
        s.vignette = look.vignette;
        s.grain = look.grain;
        float hold = 1f - 0.8f * rest.breath;       // just before the voice returns the surface goes still
        s.lift = Math.min(1f, (0.45f * energy + swell + 0.5f * audioBass * look.beat * live) * hold);
        s.bass = Math.min(1f, (audioBass * live + swell) * look.beat);
        s.high = Math.min(1f, audioHigh * look.beat * live);
        s.breath = calm ? 0f : Breaks.gather(rest.breath);
        s.tone = moments.tone(t, li);
        s.hits = hits;
        s.hitCount = hitCount;
        s.shiftX = 0f;
        s.shiftY = 0f;
        if (li >= 0 && !calm && travels()) {
            // the surface is far behind the words: it answers the camera with a fraction of its travel
            follow(t, li);
            s.shiftX = -0.016f * look.camera / 1.6f * (float) Math.sin(cam[0] / w * 0.8f);
            s.shiftY = -0.016f * look.camera / 1.6f * (float) Math.sin(cam[1] / h * 0.8f);
        }
        // grain lies under the words: a texture on the ground, never dirt on the type
        s.draw(c, w, h, now);
    }

    /** The words that landed in the last seconds, and the touches: what disturbs the surface now. */
    private void gatherHits(float t, int li, int h) {
        hitCount = 0;
        for (int k = moments.lastWord(t, li); k >= 0 && hitCount < WORD_HITS; k--) {
            float age = t - moments.at[k];
            if (age > Backdrop.INK_LIFE) break;
            if (age < 0f || !moments.drop[k] || !locate(k)) continue;
            Liquid.Ripple r = hits[hitCount++];
            r.x = mode.wordX[k];
            r.y = (mode.wordY[k] * stageHeight() + insetTop) / h;
            r.age = age;
            r.amp = moments.hero(moments.lineOf[k]) == moments.wordOf[k] ? 0.55f : 0.30f;
        }
        for (Liquid.Ripple r : touches) {
            if (r.age >= Backdrop.INK_LIFE || hitCount >= hits.length) continue;
            Liquid.Ripple o = hits[hitCount++];
            o.x = r.x;
            o.y = r.y;
            o.age = r.age;
            o.amp = r.amp;
        }
    }

    /** Works out, once, where a word of the song lands on screen; false when this mode has no place for it. */
    private boolean locate(int k) {
        int n = moments.at.length;
        if (mode.wordX == null || mode.wordX.length != n) {
            mode.wordX = new float[n];
            mode.wordY = new float[n];
            Arrays.fill(mode.wordX, Float.NaN);
        }
        if (!Float.isNaN(mode.wordX[k])) return mode.wordX[k] > -1f;
        int line = moments.lineOf[k], word = moments.wordOf[k];
        float x = 0f, y = 0f;
        int letters = 0;
        String style = styleFor(line);
        if ("auto1".equals(styleChoice)) {
            for (LegacyV1.Box b : v1LayoutFor(line).boxes) {
                if (b.wordIndex != word) continue;
                x += b.cx;
                y += b.cy;
                letters++;
            }
        } else if (!Scene.MESSAGE.equals(style)) {
            for (StageLayout.Box b : boxesOf(line, style)) {
                if (b.wordIndex != word) continue;
                x += b.cx - boxOrigin[0];
                y += b.cy - boxOrigin[1];
                letters++;
            }
        }
        if (letters == 0) {
            mode.wordX[k] = -9f;
            return false;
        }
        mode.wordX[k] = clamp01(x / letters / getWidth());
        mode.wordY[k] = clamp01(y / letters / stageHeight());
        return true;
    }

    /** The letters of a line in the current mode; boxOrigin says where the screen is among them. */
    private StageLayout.Box[] boxesOf(int line, String style) {
        boxOrigin[0] = boxOrigin[1] = 0f;
        if ("auto".equals(styleChoice)) return infiniteFor().lines[line].layout.boxes;
        if (Scene.SING.equals(style)) {
            SingRun run = singFor(getWidth(), stageHeight());
            boxOrigin[1] = run.scroll(lines[line].start + 0.4f) - run.focusY;
            return run.lines[line].boxes;
        }
        if (!Scene.GRAPH.equals(style)) return layoutFor(line).boxes;
        boxOrigin[0] = graphFor().camX(line);
        boxOrigin[1] = graphFor().camY(line);
        return graphFor().lines[line].boxes;
    }

    // ------------------------------------------------------------------ modes

    private void drawMode(Canvas canvas, int li, float t, int w, int h) {
        String style = styleFor(li);
        if (Scene.SING.equals(style)) {
            drawSing(canvas, t, w, h);
            return;
        }
        if (Scene.EDITORIAL.equals(style)) {
            drawEditorial(canvas, li, t, w, h);
            return;
        }
        if (Scene.MESSAGE.equals(style)) {
            drawMessagePage(canvas, li, t, w, h);
            return;
        }
        // the punch belongs to the camera, so every mode feels it the same way
        float zoom = InfiniteRun.punchScale(punch);
        canvas.save();
        if (zoom != 1f) canvas.scale(zoom, zoom, w * 0.5f, h * 0.5f);
        if ("auto1".equals(styleChoice)) drawAuto1(canvas, li, t, w, h);
        else if ("auto".equals(styleChoice)) drawInfinite(canvas, li, t, w, h);
        else if (Scene.GRAPH.equals(style)) drawGraph(canvas, li, t, w, h);
        else drawSingle(canvas, li, t, w, h, style);
        canvas.restore();
    }

    /** One line at a time: the last one leaves as this one arrives. */
    private void drawSingle(Canvas canvas, int li, float t, int w, int h, String style) {
        LyricLine line = lines[li];
        float age = t - line.start;
        if (li > 0 && age < EXIT_SEC && oneLine(styleFor(li - 1)) && breaks.sungEnd(li - 1) > line.start - Breaks.MIN) {
            drawLayout(canvas, layoutFor(li - 1), t, 1f, age / EXIT_SEC, w, h);
        }
        StageLayout lay = layoutFor(li);
        canvas.save();
        if (Scene.WHIP.equals(style) && !calm) {
            // the page whips in rotated ±90° and snaps square as the first word lands
            float left = 1f - StageLayout.ease(age + 0.30f, 13f, 0.85f);
            canvas.rotate(lay.whipDeg * left, w * 0.5f, h * 0.5f);
            canvas.translate(Math.signum(lay.whipDeg) * 0.45f * w * left, 0f);
        }
        if ((Scene.WHIP.equals(style) || Scene.IMPACT.equals(style) || "slam".equals(look.entrance)) && jolt > 0.01f) {
            // the hero word hits the floor: a short rattle and a dip that swings back
            float a = jolt * look.motion, u = Math.min(w, h), s = moments.sinceHero(t, li);
            float dip = 1f + 0.035f * a * (float) Math.sin(s * 20f);
            canvas.translate((float) Math.sin(s * 93f) * 0.008f * u * a, (float) Math.cos(s * 71f) * 0.006f * u * a);
            canvas.scale(dip, dip, w * 0.5f, h * 0.5f);
        }
        drawLayout(canvas, lay, t, 1f, 0f, w, h);
        canvas.restore();
        if (Scene.SOLO.equals(style)) drawMini(canvas, line, lay.wordColors, lay.soloMiniSize, lay.soloMiniY, t, w);
        if (Scene.POSTER.equals(style) && header) drawPosterHud(canvas, w, h, t);
    }

    private static boolean oneLine(String style) {
        return !Scene.GRAPH.equals(style) && !Scene.MESSAGE.equals(style);
    }

    // ---- the travelling camera of auto and graph

    private boolean travels() {
        return "auto".equals(styleChoice) || Scene.GRAPH.equals(styleChoice);
    }

    /**
     * Where the camera is. Each line starts one critically damped move of the camera by the step
     * from the line before it; the moves add up. That is exactly a spring chasing a target that
     * jumps from line to line, written as a function of time: no kink when a new line starts
     * before the last move is over, and the same path after a seek.
     */
    private void follow(float t, int li) {
        boolean graph = !"auto".equals(styleChoice);
        InfiniteRun run = graph ? null : infiniteFor();
        GraphRun vine = graph ? graphFor() : null;
        newest = li + 1 < lines.length && t >= moveStart(li + 1) ? li + 1 : li;
        float omega = calm || look.camera < 0.05f ? 40f : (6.8f + 4.2f * activeVibe().energy) * (0.75f + 0.25f * look.camera);
        int base = Math.max(0, newest - (arrived.length - 1));
        float px = graph ? vine.camX(base) : run.camX(base), py = graph ? vine.camY(base) : run.camY(base);
        cam[0] = px;
        cam[1] = py;
        cam[2] = 0f;
        cam[3] = 0f;
        for (int i = base + 1; i <= newest; i++) {
            float x = graph ? vine.camX(i) : run.camX(i), y = graph ? vine.camY(i) : run.camY(i);
            float s = Math.max(0f, t - moveStart(i)), fall = (float) Math.exp(-omega * s);
            float k = 1f - (1f + omega * s) * fall, v = omega * omega * s * fall;
            cam[0] += (x - px) * k;
            cam[1] += (y - py) * k;
            cam[2] += (x - px) * v;
            cam[3] += (y - py) * v;
            arrived[newest - i] = k;
            px = x;
            py = y;
        }
        if (!calm) {
            // a hand holds the camera
            float hand = 0.006f * Math.min(getWidth(), stageHeight()) * look.camera;
            cam[0] += hand * (float) (Math.sin(t * 0.43) + 0.5 * Math.sin(t * 0.91 + 1.0));
            cam[1] += hand * (float) (Math.cos(t * 0.37) + 0.5 * Math.sin(t * 0.79));
        }
    }

    /** The camera sets off early enough to arrive with the first word, but not while the last word is landing. */
    private float moveStart(int i) {
        float s = lines[i].start;
        if (i == 0) return s;
        LyricWord[] before = lines[i - 1].words;
        float busy = before.length == 0 ? 0f : before[before.length - 1].start + 0.30f;
        return Math.max(s - 0.38f, Math.min(s, busy));
    }

    /** Opacity of a line behind the newest one: fades as the camera leaves it, not at a cut. */
    private float ageAlpha(float[] table, int line) {
        float age = 0f;
        for (int i = line + 1; i <= newest && newest - i < arrived.length; i++) age += arrived[newest - i];
        int k = Math.min(table.length - 2, (int) age);
        return table[k] + (table[k + 1] - table[k]) * Math.min(1f, age - k);
    }

    private void drawInfinite(Canvas c, int li, float t, int w, int h) {
        InfiniteRun run = infiniteFor();
        follow(t, li);
        c.save();
        if (!calm) c.rotate(InfiniteRun.camTiltDeg(cam[2], Math.min(w, h)) * look.camera, w * 0.5f, h * 0.5f);
        c.translate(-cam[0], -cam[1]);
        for (int k = Math.max(0, li - 3); k <= li; k++) {
            InfiniteRun.Placed p = run.lines[k];
            float a = ageAlpha(AGE_ALPHA_INF, k);
            if (a <= 0.004f || Math.abs(p.ox - cam[0]) > 1.1f * w || Math.abs(p.oy - cam[1]) > 1.1f * h) continue;
            c.save();
            c.translate(p.ox, p.oy);
            drawLayout(c, p.layout, t, a, 0f, w, h);
            c.restore();
        }
        c.restore();
        StageLayout cur = run.lines[li].layout;
        if (Scene.SOLO.equals(cur.style)) drawMini(c, lines[li], cur.wordColors, cur.soloMiniSize, cur.soloMiniY, t, w);
    }

    // ---- graph: the continuous vine with a following camera

    private void drawGraph(Canvas c, int li, float t, int w, int h) {
        GraphRun run = graphFor();
        follow(t, li);
        c.save();
        c.translate(-cam[0], -cam[1]);
        int from = Math.max(0, li - 2);
        for (int k = from; k <= li; k++) {
            float a = ageAlpha(AGE_ALPHA, k);
            if (a <= 0.004f) continue;
            GraphRun.Placed p = run.lines[k];
            drawLinks(c, p.links, t, a);
            // one dot per word (boxes are letters now), drawn when the word starts
            for (int i = 0; i < p.wordCount; i++) {
                float s = StageLayout.spring(t - p.wordStart[i], 16f * (0.72f + 0.50f * activeVibe().energy));
                if (s <= 0.01f) continue;
                shapePaint.setColor(0xFFFFFFFF);
                shapePaint.setAlpha((int) (200 * a * (1f - rest.leave) * Math.min(1f, s * 1.5f)));
                c.drawCircle(p.nodeX[i], p.nodeY[i], p.nodeR[i] * (0.4f + 0.6f * s), shapePaint);
            }
            for (int i = 0, j; i < p.boxes.length; i = j) {
                j = wordEnd(p.boxes, i);
                drawWord(c, null, p.boxes, i, j, t, a);
            }
        }
        c.restore();
    }

    // ---- links (curves + dotted arcs)

    private void drawLinks(Canvas c, StageLayout.Link[] links, float t, float alphaMul) {
        float shown = alphaMul * (1f - smooth(rest.leave * 1.6f));
        if (!look.links || shown <= 0.004f) return;
        for (StageLayout.Link lk : links) {
            float frac = StageLayout.linkProgress(lk, t);
            if (frac <= 0.01f) continue;
            if (lk.dotted) {
                int count = (int) (frac * lk.curve.length / lk.dotGap);
                shapePaint.setColor(lk.color);
                for (int k = 0; k <= count; k++) {
                    float f = (k * lk.dotGap) / lk.curve.length;
                    lk.curve.pointAt(f, pt);
                    float a = lk.alpha * shown * (0.30f + 0.70f * (k + 1) / (float) (count + 1));
                    shapePaint.setAlpha((int) (255f * Math.min(1f, a)));
                    c.drawCircle(pt[0], pt[1], lk.dotRadius, shapePaint);
                }
            } else {
                linkPath.rewind();
                int idx = lk.curve.indexAt(frac);
                linkPath.moveTo(lk.curve.xs[0], lk.curve.ys[0]);
                for (int k = 1; k <= idx; k++) linkPath.lineTo(lk.curve.xs[k], lk.curve.ys[k]);
                lk.curve.pointAt(frac, pt);
                linkPath.lineTo(pt[0], pt[1]);
                linkPaint.setColor(lk.color);
                linkPaint.setAlpha((int) (255f * Math.min(1f, lk.alpha * shown)));
                linkPaint.setStrokeWidth(lk.width);
                c.drawPath(linkPath, linkPaint);
            }
        }
    }

    // ------------------------------------------------------------------ typography

    /** Which finishing move a layout's words get: its own, or the one the look asks for. */
    private String finish(StageLayout lay) {
        boolean own = "auto".equals(look.entrance) || Scene.SOLO.equals(lay.style) || "sing".equals(lay.style);
        return own ? lay.style : look.entrance;
    }

    private void drawLayout(Canvas c, StageLayout lay, float t, float alphaMul, float exit, int w, int h) {
        c.save();
        if (exit > 0f) {
            c.translate(0f, -exit * exit * 0.08f * h);
            c.scale(1f + 0.04f * exit, 1f + 0.04f * exit, w * 0.5f, h * 0.5f);
            alphaMul *= Math.max(0f, 1f - exit) * (1f - 0.4f * exit);
        }
        if (lay.watermark != null) drawWatermark(c, lay.watermark, t, alphaMul, w, h);
        drawLinks(c, lay.links, t, alphaMul);
        if (lay.bubbles != null) drawBubbles(c, lay, t, alphaMul);
        String finish = finish(lay);
        boolean depth = Scene.DEPTH.equals(lay.style), slice = Scene.SLICE.equals(finish), echo = Scene.ECHO.equals(finish);
        boolean glitch = Scene.GLITCH.equals(finish) && !calm, cinema = Scene.CINEMA.equals(finish);
        boolean trail = look.fx && !calm && StageLayout.hasTrail(lay.style) && activeVibe().trails;
        float heroStart = 1e9f;
        if (slice || echo) for (StageLayout.Box b : lay.boxes) if (b.hero) heroStart = Math.min(heroStart, b.start);

        StageLayout.Box[] bs = lay.boxes;
        for (int i = 0, j; i < bs.length; i = j) {
            j = wordEnd(bs, i);
            if (depth) {
                c.save();
                sway(c, bs, i, j, t);
            }
            if (echo && bs[i].hero) drawEchoes(c, lay, bs, i, j, t, heroStart, alphaMul);
            boolean cutting = slice && bs[i].hero && t - heroStart < 0.24f;
            if (cutting || !(glitch && split > 0.05f)) {
                if (!cutting && drawSettled(c, lay, bs, i, j, t, alphaMul)) {
                    if (depth) c.restore();
                    continue;
                }
            }
            for (int k = i; k < j; k++) {
                StageLayout.Box b = bs[k];
                boolean entering = place(lay, b, t, pose);
                if (pose.alpha <= 0.004f) continue;
                if (trail && entering && t - b.start < 0.45f) {
                    for (int g = 2; g >= 1; g--) {
                        place(lay, b, t - 0.028f * g, ghost);
                        if (ghost.alpha > 0.02f) drawBox(c, b, ghost, alphaMul * (g == 1 ? 0.20f : 0.10f));
                    }
                }
                if (cutting) drawCut(c, b, t - heroStart, alphaMul, w);
                else if (glitch && glitched(t - b.start) > 0.03f) drawGlitched(c, b, t, glitched(t - b.start), alphaMul, w);
                else {
                    if (cinema && entering) drawRackFocus(c, b, t - b.start, alphaMul);
                    if (depth) drawTurned(c, b, w, h, alphaMul);
                    else if (b.masked && entering) drawMasked(c, b, alphaMul);
                    else drawBox(c, b, pose, alphaMul);
                }
            }
            if (depth) c.restore();
        }
        if (slice && heroStart < 1e8f) drawCutLine(c, bs, t - heroStart, alphaMul, w, h);
        c.restore();
    }

    /** End (exclusive) of the word that starts at box i. */
    private static int wordEnd(StageLayout.Box[] bs, int i) {
        int j = i + 1;
        while (j < bs.length && bs[j].wordIndex == bs[i].wordIndex && bs[j].letterIndex == bs[j - 1].letterIndex + 1) j++;
        return j;
    }

    /**
     * A letter's pose now: its entrance, then its singing, then (in a break) its letting go.
     * @return true while the letter is still on its way in
     */
    private boolean place(StageLayout lay, StageLayout.Box b, float t, StageLayout.Pose p) {
        p.glow = 0f;
        if (lay == null) GraphRun.pose(b, t, p, activeVibe().energy);
        else lay.pose(b, t, p);
        boolean entering = p.alpha < 0.995f || Math.abs(p.dx) + Math.abs(p.dy) > 0.012f * b.size || Math.abs(p.sx - 1f) > 0.01f;
        if (lay != null) lay.perform(b, t, p, look.sing);
        else GraphRun.perform(b, t, p, look.sing);
        if (rest.leave > 0f) loosen(b, p, rest.leave);
        return entering;
    }

    /** A sung word lets go: its letters drift up and apart, each in its own time, and are gone. */
    private void loosen(StageLayout.Box b, StageLayout.Pose p, float leave) {
        int id = b.wordIndex * 31 + b.letterIndex;
        float when = hash01(songSeed, id), side = hash01(id, songSeed + 7) - 0.5f;
        float k = smooth(leave * 1.7f - 0.7f * when);
        p.dy -= b.size * (0.25f + 0.45f * when) * k;
        p.dx += b.size * 0.55f * side * k;
        p.rotDeg += 18f * side * k;
        p.alpha *= 1f - k;
        p.glow *= 1f - k;
    }

    /**
     * Draws a word in one piece when all its letters rest together, which is most of the time and
     * most of the screen: one draw instead of one per letter, with the face's own kerning.
     * @return false when some letter is on its own and the word has to be drawn letter by letter
     */
    private boolean drawSettled(Canvas c, StageLayout lay, StageLayout.Box[] bs, int from, int to, float t, float alphaMul) {
        StageLayout.Box first = bs[from], last = bs[to - 1];
        place(lay, first, t, fxPose);
        if (!atRest(fxPose, fxPose, first)) return false;
        for (int k = from + 1; k < to; k++) {
            StageLayout.Box b = bs[k];
            place(lay, b, t, pose);
            if (b.size != first.size || b.color != first.color || b.fontRole != first.fontRole || !atRest(pose, fxPose, b)) return false;
        }
        if (fxPose.alpha <= 0.004f) return true;
        double r = Math.toRadians(first.rotDeg);
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r);
        float x = 0.5f * (first.cx - first.tw * 0.5f * cos + last.cx + last.tw * 0.5f * cos);
        float y = 0.5f * (first.cy - first.tw * 0.5f * sin + last.cy + last.tw * 0.5f * sin);
        // the accent word keeps a little light of its own once it has been sung
        float light = first.highlight && first.fontRole != 2 ? 0.34f * look.glow * smooth((t - first.wordEnd) / 0.6f) : 0f;
        drawText(c, first, wholeWord(bs, from, to), x, y, fxPose, alphaMul, light);
        return true;
    }

    private static boolean atRest(StageLayout.Pose p, StageLayout.Pose with, StageLayout.Box b) {
        return p.glow < 0.02f && p.color == 0 && p.skewDeg == 0f && Math.abs(p.sx - 1f) < 0.003f && Math.abs(p.sy - 1f) < 0.003f
                && Math.abs(p.rotDeg - b.rotDeg) < 0.05f && Math.abs(p.dx - with.dx) < 0.3f && Math.abs(p.dy - with.dy) < 0.3f
                && Math.abs(p.alpha - with.alpha) < 0.01f && Math.abs(p.rotX) + Math.abs(p.rotY) < 0.05f && Math.abs(p.z - with.z) < 0.3f;
    }

    private String wholeWord(StageLayout.Box[] bs, int from, int to) {
        String s = mode.words.get(bs[from]);
        if (s == null) {
            StringBuilder b = new StringBuilder();
            for (int k = from; k < to; k++) b.append(bs[k].text);
            s = b.toString();
            mode.words.put(bs[from], s);
        }
        return s;
    }

    /** Settled if possible, letter by letter if not, with no other finishing. */
    private void drawWord(Canvas c, StageLayout lay, StageLayout.Box[] bs, int from, int to, float t, float alphaMul) {
        if (drawSettled(c, lay, bs, from, to, t, alphaMul)) return;
        for (int k = from; k < to; k++) {
            place(lay, bs[k], t, pose);
            drawBox(c, bs[k], pose, alphaMul);
        }
    }

    private void drawWatermark(Canvas c, StageLayout.Watermark wm, float t, float alphaMul, int w, int h) {
        // the hero word, huge and faint, drifting against the foreground
        textPaint.setTypeface(typefaceFor(0));
        textPaint.setTextSize(wm.size);
        textPaint.setLetterSpacing(0f);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setAlpha((int) (255f * wm.alpha * alphaMul * (1f - smooth(rest.leave))));
        textPaint.clearShadowLayer();
        float drift = calm ? 0f : (float) Math.sin(t * 0.09f + wm.phase) * 0.035f * w;
        c.drawText(wm.text, w * 0.5f - drift, h * 0.5f + wm.size * 0.30f, textPaint);
    }

    // ---- depth

    /** Depth: every word hangs in space and turns a little about its own centre. */
    private void sway(Canvas c, StageLayout.Box[] bs, int from, int to, float t) {
        if (calm) return;
        float x = 0.5f * (bs[from].cx + bs[to - 1].cx), y = 0.5f * (bs[from].cy + bs[to - 1].cy);
        turn(c, (float) Math.sin(t * 0.8f + from) * 3.2f * look.camera, (float) Math.cos(t * 0.53f + from) * 4.4f * look.camera, x, y, 1f);
    }

    private void turn(Canvas c, float xDeg, float yDeg, float x, float y, float scale) {
        Turn.matrix(xDeg, yDeg, x, y, scale, 1.1f * Math.min(getWidth(), stageHeight()), turnValues);
        turnMatrix.setValues(turnValues);
        c.concat(turnMatrix);
    }

    /** A letter still swinging in: rotated about its centre and pushed along Z. */
    private void drawTurned(Canvas c, StageLayout.Box b, int w, int h, float alphaMul) {
        float k = 1f + pose.z / (0.95f * Math.min(w, h));
        if (pose.rotX == 0f && pose.rotY == 0f && k == 1f) {
            drawBox(c, b, pose, alphaMul);
            return;
        }
        c.save();
        turn(c, pose.rotX, pose.rotY, b.cx + pose.dx, b.cy + pose.dy, k);
        drawBox(c, b, pose, alphaMul);
        c.restore();
    }

    // ---- entrances that need more than a pose

    /** The hero word rises from behind its own baseline: only what is above the line shows. */
    private void drawMasked(Canvas c, StageLayout.Box b, float alphaMul) {
        c.save();
        c.rotate(b.rotDeg, b.cx, b.cy);
        c.clipRect(b.cx - b.tw * 0.5f - b.size * 0.3f, b.cy - b.size * 0.72f, b.cx + b.tw * 0.5f + b.size * 0.3f, b.cy + b.size * 0.66f);
        c.rotate(-b.rotDeg, b.cx, b.cy);
        drawBox(c, b, pose, alphaMul);
        c.restore();
    }

    /** Slice: the hero word in two halves, the top from the left, the bottom from the right. */
    private void drawCut(Canvas c, StageLayout.Box b, float age, float alphaMul, int w) {
        float u = clamp01(age / 0.22f);
        float off = 0.10f * w * (1f - u) * (1f - u) * (1f - u) * Math.max(0.3f, look.motion);
        float pad = b.size * 0.4f, lx = b.cx - b.tw * 0.5f - pad, rx = b.cx + b.tw * 0.5f + pad;
        c.save();
        c.clipRect(lx - off, b.cy - b.size * 0.8f, rx - off, b.cy);
        c.translate(-off, 0f);
        drawBox(c, b, pose, alphaMul);
        c.restore();
        c.save();
        c.clipRect(lx + off, b.cy, rx + off, b.cy + b.size * 0.8f);
        c.translate(off, 0f);
        drawBox(c, b, pose, alphaMul);
        c.restore();
    }

    /** The hairline along the cut; it fades as the halves lock. */
    private void drawCutLine(Canvas c, StageLayout.Box[] bs, float age, float alphaMul, int w, int h) {
        float a = alphaMul * (1f - clamp01(age / 0.24f));
        if (age < 0f || a < 0.02f) return;
        float x0 = 1e9f, x1 = -1e9f, y = 0f, size = 0f;
        for (StageLayout.Box b : bs) {
            if (!b.hero) continue;
            x0 = Math.min(x0, b.cx - b.tw * 0.5f);
            x1 = Math.max(x1, b.cx + b.tw * 0.5f);
            y = b.cy;
            size = b.size;
        }
        shapePaint.setColor(0xFFFFFFFF);
        shapePaint.setAlpha((int) (230f * a));
        float lw = Math.max(1.5f, 0.0015f * Math.min(w, h));
        c.drawRect(x0 - size * 0.15f, y - lw * 0.5f, x1 + size * 0.15f, y + lw * 0.5f, shapePaint);
    }

    /** Echo: hollow copies of the hero word receding upward behind it, one after another. */
    private void drawEchoes(Canvas c, StageLayout lay, StageLayout.Box[] bs, int from, int to, float t, float heroStart, float alphaMul) {
        StageLayout.Box first = bs[from], last = bs[to - 1];
        place(lay, last, t, pose);
        float x = 0.5f * (first.cx - first.tw * 0.5f + last.cx + last.tw * 0.5f), y = 0.5f * (first.cy + last.cy);
        textPaint.setTypeface(typefaceFor(first.fontRole));
        textPaint.setTextSize(first.size);
        textPaint.setLetterSpacing(0f);
        textPaint.clearShadowLayer();
        textPaint.setStyle(Paint.Style.STROKE);
        textPaint.setStrokeWidth(Math.max(1.2f, first.size * 0.016f));
        String word = wholeWord(bs, from, to);
        float gone = 1f - smooth(rest.leave);
        for (int k = 4; k >= 1; k--) {
            float s = StageLayout.ease(t - (heroStart + 0.10f + k * 0.045f), 11f, 1f);
            if (s <= 0.01f) continue;
            // the beat runs up through the copies
            float up = k * first.size * (0.17f + 0.05f * punch) * s, scale = 1f - 0.03f * k;
            textPaint.setColor(first.color);
            textPaint.setAlpha((int) (255f * clamp01(alphaMul * gone * pose.alpha * s * (0.55f - 0.11f * (k - 1)))));
            c.save();
            c.translate(x, y - up);
            c.rotate(first.rotDeg);
            c.scale(scale, scale);
            c.drawText(word, 0f, baseline(), textPaint);
            c.restore();
        }
        textPaint.setStyle(Paint.Style.FILL);
    }

    /** 1 as a letter arrives, 0 after 180 ms; a permitted flash brings it back for a moment. */
    private float glitched(float age) {
        return Math.max(age < 0f ? 0f : 1f - age / 0.18f, split * 0.8f);
    }

    /** Glitch: colour ghosts either side, and the letter torn into three strips. */
    private void drawGlitched(Canvas c, StageLayout.Box b, float t, float g, float alphaMul, int w) {
        float d = b.size * 0.05f * (0.5f + g);
        drawTinted(c, b, pose, alphaMul * 0.55f * g, -d, CYAN);
        drawTinted(c, b, pose, alphaMul * 0.55f * g, d, MAGENTA);
        int tick = (int) (t * 24f);
        float y0 = b.cy - b.size * 0.72f, band = b.size * 1.44f / 3f;
        for (int k = 0; k < 3; k++) {
            float shift = (hash01(b.wordIndex * 31 + k * 7, tick) * 2f - 1f) * b.size * 0.16f * g * look.motion;
            c.save();
            c.clipRect(-w, y0 + k * band, 3 * w, y0 + (k + 1) * band);
            c.translate(shift, 0f);
            drawText(c, b, g > 0.45f && t - b.start < 0.18f ? scrambled(b, tick) : b.text, b.cx, b.cy, pose, alphaMul, 0f);
            c.restore();
        }
    }

    private String scrambled(StageLayout.Box b, int tick) {
        return GLITCH_CHARS[(int) (hash01(b.wordIndex * 131 + b.letterIndex * 17, tick) * (GLITCH_CHARS.length - 1))];
    }

    private void drawTinted(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alpha, float dx, int rgb) {
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setLetterSpacing(0f);
        textPaint.clearShadowLayer();
        textPaint.setColor(0xFF000000 | rgb);
        textPaint.setAlpha((int) (255f * clamp01(alpha * p.alpha)));
        c.save();
        c.translate(b.cx + p.dx + dx, b.cy + p.dy);
        c.rotate(p.rotDeg);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
    }

    /** Cinema: the letter comes into focus. Soft copies converge on the sharp one. */
    private void drawRackFocus(Canvas c, StageLayout.Box b, float age, float alphaMul) {
        if (age < 0f || age >= 0.40f || Build.VERSION.SDK_INT < 28) return;   // older GPUs ignore blur masks and would draw hard ghosts
        float u = age / 0.40f;
        // the lens has a fixed set of steps, so no blur is created while it turns
        int step = Math.min(halos.length - 1, Math.round((float) (Math.log(Math.max(1f, b.size * 0.16f * (1f - u))) / Math.log(1.45))));
        if (halos[step] == null) halos[step] = new BlurMaskFilter((float) Math.pow(1.45, step), BlurMaskFilter.Blur.NORMAL);
        textPaint.setMaskFilter(halos[step]);
        drawText(c, b, b.text, b.cx, b.cy, pose, alphaMul * 0.5f * (1f - u), 0f);
        textPaint.setMaskFilter(null);
    }

    // ---- one piece of type

    private void drawBox(Canvas c, StageLayout.Box b, StageLayout.Pose p, float alphaMul) {
        drawText(c, b, b.text, b.cx, b.cy, p, alphaMul, 0f);
    }

    /**
     * @param text  the box's letter, or its whole word
     * @param light 0..1 extra light around it, on top of the light it has from being sung
     */
    private void drawText(Canvas c, StageLayout.Box b, String text, float cx, float cy, StageLayout.Pose p, float alphaMul, float light) {
        int col = p.color != 0 ? p.color : b.color;
        float a = clamp01((Color.alpha(col) / 255f) * p.alpha * alphaMul * (b.backing ? 0.62f : 1f));
        if (a <= 0.004f) return;
        textPaint.setTypeface(typefaceFor(b.fontRole));
        textPaint.setTextSize(b.size);
        textPaint.setLetterSpacing(0f);
        textPaint.setColor(col);
        textPaint.setAlpha(Math.round(255f * a));
        float glow = b.fontRole == 2 || b.onBar ? 0f : clamp01(light + 0.8f * p.glow * look.glow);
        // one radius per size: the renderer keeps the blurred glyphs and only their strength changes
        if (glow > 0.02f) textPaint.setShadowLayer(Math.min(b.size * 0.30f, glowMax), 0f, 0f, Palette.withAlpha(col, 0.75f * glow * a));
        else textPaint.clearShadowLayer();
        c.save();
        c.translate(cx + p.dx, cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        if (p.sx != 1f || p.sy != 1f) c.scale(p.sx, p.sy);
        if (p.skewDeg != 0f) c.skew((float) Math.tan(Math.toRadians(p.skewDeg)), 0f);
        float y = baseline();
        if (split > 0.05f && b.highlight && b.fontRole != 2 && !b.outline) {
            // the accent word locks in: its colours part for a tenth of a second
            float d = b.size * 0.035f * split;
            textPaint.setColor(0xFF000000 | CYAN);
            textPaint.setAlpha(Math.round(150f * split * a));
            c.drawText(text, -d, y, textPaint);
            textPaint.setColor(0xFF000000 | MAGENTA);
            textPaint.setAlpha(Math.round(150f * split * a));
            c.drawText(text, d, y, textPaint);
            textPaint.setColor(col);
            textPaint.setAlpha(Math.round(255f * a));
        }
        if (b.outline) {
            textPaint.setStyle(Paint.Style.STROKE);
            textPaint.setStrokeWidth(Math.max(1.5f, b.size * 0.030f));
            c.drawText(text, 0f, y, textPaint);
            textPaint.setStyle(Paint.Style.FILL);
        } else {
            c.drawText(text, 0f, y, textPaint);
        }
        c.restore();
    }

    private float baseline() {
        return -(textPaint.ascent() + textPaint.descent()) / 2f;
    }

    private void label(Typeface tf, float size, int color, float alpha, float spacing, Paint.Align align) {
        textPaint.setTypeface(tf);
        textPaint.setTextSize(size);
        textPaint.setLetterSpacing(spacing);
        textPaint.setColor(color);
        textPaint.setAlpha(Math.round(255f * clamp01(alpha)));
        textPaint.clearShadowLayer();
        textPaint.setTextAlign(align);
    }

    private void labelDone() {
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(0f);
    }

    /** Text cut to a width with an ellipsis. Called when a text changes, not per frame. */
    private static String fit(Paint p, String s, float room) {
        if (p.measureText(s) <= room) return s;
        int n = p.breakText(s, true, Math.max(0f, room - p.measureText("…")), null);
        if (n > 0 && Character.isHighSurrogate(s.charAt(n - 1))) n--;
        return s.substring(0, n).trim() + "…";
    }

    // ---- small rows around the type

    /** Solo: the line's words in a small row at the bottom, lighting up as they are sung. */
    private void drawMini(Canvas c, LyricLine line, int[] colors, float size, float y, float t, int w) {
        label(legacyLook() || tfText == null ? black : tfText, size, 0xFFFFFFFF, 1f, 0f, Paint.Align.LEFT);
        int n = line.words.length;
        float gap = 0.30f * size;
        if (miniFor != line || miniSize != size) {
            miniFor = line;
            miniSize = size;
            if (miniWidths.length < n) miniWidths = new float[n];
            for (int i = 0; i < n; i++) miniWidths[i] = textPaint.measureText(line.words[i].text);
        }
        float total = gap * (n - 1);
        for (int i = 0; i < n; i++) total += miniWidths[i];
        c.save();
        float k = Math.min(1f, 0.90f * w / Math.max(1f, total));
        c.translate(w * 0.5f, y);
        c.scale(k, k);
        float x = -total * 0.5f, gone = 1f - smooth(rest.leave * 1.4f);
        for (int i = 0; i < n; i++) {
            LyricWord word = line.words[i];
            float sung = smooth((t - word.start) / 0.14f), over = smooth((t - word.end) / 0.4f);
            textPaint.setColor(colors != null && i < colors.length ? colors[i] : 0xFFFFFFFF);
            textPaint.setAlpha(Math.round(255f * gone * (0.32f + 0.68f * sung - 0.28f * over)));
            c.drawText(word.text, x, 0f, textPaint);
            x += miniWidths[i] + gap;
        }
        c.restore();
        labelDone();
    }

    /** Poster: tiny editorial data in the top corners over hairline rules, like a magazine cover. */
    private void drawPosterHud(Canvas c, int w, int h, float t) {
        float u = Math.min(w, h), size = 0.020f * u;
        int sec = Math.max(0, Math.round(t));
        if (sec != hudSec) {
            hudSec = sec;
            float dur = durationSec > 0f ? durationSec : (lines.length > 0 ? lines[lines.length - 1].end : 0f);
            hudClock = fmtClock(sec) + " / " + fmtClock(Math.round(dur));
        }
        float bpm = beatSync && grid.known() ? grid.bpm : 0f;
        if (bpm != hudBpm) {
            hudBpm = bpm;
            hudMood = (bpm > 0f ? Math.round(bpm) + " BPM  ·  " : "") + (vibe.name == null ? "" : vibe.name.toUpperCase(Locale.US));
        }
        float top = 0.070f * h, margin = 0.055f * w, rule = top + size * 0.70f, thick = Math.max(1f, 0.0016f * u);
        label(messageTypeface(), size, 0xFFFFFFFF, 0.75f, 0.12f, Paint.Align.LEFT);
        c.drawText(hudClock, margin, top, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(hudMood, w - margin, top, textPaint);
        labelDone();
        shapePaint.setColor(0x4DFFFFFF);
        c.drawRect(margin, rule, w - margin, rule + thick, shapePaint);
        shapePaint.setColor(0xE6FFFFFF);
        float dur = durationSec > 0f ? durationSec : (lines.length > 0 ? lines[lines.length - 1].end : 0f);
        if (dur > 0f) c.drawRect(margin, rule, margin + (w - 2f * margin) * clamp01(t / dur), rule + thick, shapePaint);
    }

    private static String fmtClock(int sec) {
        int s = Math.max(0, sec);
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ cover and caption

    /** Where the cover rests while somebody sings: the same corner for the whole song. */
    private void cornerSlot(int w, int h) {
        float u = Math.min(w, h), size = 0.20f * u, margin = 0.055f * u;
        // Poster prints along its top edge and Solo along its foot; the cover takes the other side
        boolean top = !header ? w >= h : Scene.SOLO.equals(styleChoice) || !Scene.POSTER.equals(styleChoice) && (songSeed & 2) == 0;
        slot[0] = (songSeed & 1) == 0 ? w - margin - size * 0.5f : margin + size * 0.5f;
        slot[1] = top ? margin + size * 0.5f : h - margin - size * 0.5f;
        slot[2] = size;
    }

    /** 1 when a line leaves the corner of the cover free, 0 when its words reach into it. */
    private float cornerFree(int line, int w, int h) {
        if (line < 0 || line >= lines.length) return 1f;
        if (mode.corner == null || mode.corner.length != lines.length) mode.corner = new byte[lines.length];
        if (mode.corner[line] == 0) {
            cornerSlot(w, h);
            float reach = slot[2] * 0.56f;
            boolean hit = false;
            String style = styleFor(line);
            if ("auto1".equals(styleChoice)) {
                for (LegacyV1.Box b : v1LayoutFor(line).boxes) hit |= reaches(b.cx, b.cy, b.tw, b.size, reach);
            } else {
                StageLayout.Box[] boxes = boxesOf(line, style);
                float ox = boxOrigin[0], oy = boxOrigin[1];
                for (StageLayout.Box b : boxes) hit |= reaches(b.cx - ox, b.cy - oy, b.tw, b.size, reach);
                if ("auto".equals(styleChoice)) {
                    InfiniteRun run = infiniteFor();
                    // a Solo line prints its words along the foot of the stage
                    hit |= Scene.SOLO.equals(run.lines[line].layout.style) && slot[1] > h * 0.5f;
                    // the line before is still in the picture, one move of the camera away
                    if (line > 0) {
                        ox = run.camX(line) - run.camX(line - 1);
                        oy = run.camY(line) - run.camY(line - 1);
                        for (StageLayout.Box b : run.lines[line - 1].layout.boxes) hit |= reaches(b.cx - ox, b.cy - oy, b.tw, b.size, reach);
                    }
                }
            }
            mode.corner[line] = (byte) (hit ? 1 : 2);
        }
        return mode.corner[line] - 1;
    }

    private boolean reaches(float x, float y, float tw, float size, float reach) {
        return Math.abs(x - slot[0]) < reach + tw * 0.5f && Math.abs(y - slot[1]) < reach + size * 0.42f;
    }

    /**
     * The cover. It waits in a corner, steps back when a line needs the room, and comes to the
     * middle of the stage when nobody is singing.
     *
     * @param quiet 0 = in its corner, 1 = in the middle
     */
    private void drawCover(Canvas c, int w, int h, float t, int li, float quiet, float alpha) {
        if (!look.cover || !coverArt.ready()) return;
        quiet = smooth(quiet * 1.12f);
        float room = cornerFree(li, w, h);
        if (li > 0) {
            float before = cornerFree(li - 1, w, h);
            room = before + (room - before) * smooth((t - lines[li].start + 0.1f) / 0.45f);
        }
        room += (1f - room) * quiet;
        if (room <= 0.004f) return;
        cornerSlot(w, h);
        quietPage(w, h);
        float x = slot[0] + (quietX - slot[0]) * quiet, y = slot[1] + (quietY - slot[1]) * quiet;
        float size = slot[2] + (quietCover - slot[2]) * quiet;
        if (!calm) {
            float u = Math.min(w, h);
            x += (float) Math.sin(t * 0.21f + songSeed % 100) * 0.005f * u;
            y += (float) Math.cos(t * 0.17f + songSeed % 100) * 0.006f * u;
            size *= 1f + quiet * (0.012f * (float) Math.sin(t * 0.9f) + 0.045f * Breaks.gather(rest.breath));
        }
        // in the corner the record leans into the picture; on its way to the middle it changes to the right
        float inward = slot[0] < w * 0.5f ? 0.24f : -0.24f;
        float slide = inward + (0.40f - inward) * quiet;
        coverArt.draw(c, x, y, size * (0.92f + 0.08f * room), look.vinyl, slide, (t * 36f + songSeed % 360) % 360f, alpha * room);
    }

    /** The line as plain small text, beside the cover or at the foot of the stage. Never leaves the screen. */
    private void drawCaption(Canvas c, int w, int h, LyricLine line) {
        float u = Math.min(w, h), size = 0.024f * u, margin = 0.055f * u;
        boolean card = look.cover && coverArt.ready();
        cornerSlot(w, h);
        boolean top = card && slot[1] < h * 0.5f, left = card && slot[0] < w * 0.5f;
        label(legacyLook() || tfText == null ? medium : messageTypeface(), size, 0xFFFFFFFF, 0.72f, 0f,
                !card ? Paint.Align.CENTER : left ? Paint.Align.LEFT : Paint.Align.RIGHT);
        float room = card ? 0.62f * w : w - 2f * margin;
        if (captionFor != line || captionRoom != room) {
            captionFor = line;
            captionRoom = room;
            captionText = fit(textPaint, line.text, room);
        }
        float x = !card ? w * 0.5f : left ? margin : w - margin;
        float y = !card ? h - margin : top ? slot[1] + slot[2] * 0.5f + 2.1f * size : slot[1] - slot[2] * 0.5f - 1.2f * size;
        c.drawText(captionText, x, y, textPaint);
        labelDone();
    }

    /**
     * The translation, in a small second line under the lyric: one row when it fits, else two,
     * split at the word boundary that keeps the rows the same width. Never wider than the stage.
     */
    private void drawSecondLine(Canvas c, int w, int h, LyricLine line) {
        if (line == null || line.trans == null || line.trans.isEmpty()) return;
        float u = Math.min(w, h), size = 0.025f * u, margin = 0.055f * u;
        float room = 0.84f * w;
        if (transFor != line || transRoom != room) {
            transFor = line;
            transRoom = room;
            transRows = twoRows(line.trans, size, room);
        }
        Typeface tf = tfText == null || legacyLook() ? messageTypeface() : tfText;
        label(tf, size, 0xFFFFFFFF, 0.80f, 0f, Paint.Align.CENTER);
        float y = h - margin - (look.caption ? 1.9f * size : 0f);
        float step = size * 1.28f;
        for (int i = 0; i < transRows.length; i++) {
            c.drawText(transRows[i], w * 0.5f, y - (transRows.length - 1 - i) * step, textPaint);
        }
        labelDone();
    }

    /** One row when the text fits, else two rows of roughly the same width. */
    private String[] twoRows(String text, float size, float room) {
        textPaint.setTypeface(tfText == null || legacyLook() ? messageTypeface() : tfText);
        textPaint.setTextSize(size);
        if (textPaint.measureText(text) <= room) return new String[]{text};
        String[] words = text.trim().split("\\s+");
        if (words.length < 2) return new String[]{fit(textPaint, text, room)};
        int best = -1;
        float bestGap = Float.MAX_VALUE;
        for (int i = 1; i < words.length; i++) {
            String a = join(words, 0, i), b = join(words, i, words.length);
            float wa = textPaint.measureText(a), wb = textPaint.measureText(b);
            if (wa <= room && wb <= room && Math.abs(wa - wb) < bestGap) {
                bestGap = Math.abs(wa - wb);
                best = i;
            }
        }
        if (best < 0) return new String[]{fit(textPaint, text, room)};
        return new String[]{join(words, 0, best), fit(textPaint, join(words, best, words.length), room)};
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ when nobody sings

    /**
     * The quiet page: cover, title, artist, and three dots that count toward the next line. The
     * intro, every break and a song without lyrics share it, so the stage has one place to rest.
     */
    private void quietPage(int w, int h) {
        if (quietW == w && quietH == h) return;
        quietW = w;
        quietH = h;
        float u = Math.min(w, h);
        boolean card = look.cover && coverArt.ready();
        quietWide = w > 1.25f * h && card;
        quietCover = (quietWide ? 0.50f : 0.46f) * u;
        // the record sticks out on the right: balance the pair, not the sleeve
        float lean = look.vinyl ? 0.17f * quietCover : 0f;
        float width, size;
        if (quietWide) {
            quietX = 0.5f * w - 0.52f * u - lean;
            quietY = 0.5f * h;
            quietTextX = quietX + quietCover * (look.vinyl ? 1.10f : 0.64f);
            width = w - quietTextX - 0.08f * u;
            size = 0.115f * u;
        } else {
            quietX = 0.5f * w - lean;
            quietY = 0.5f * h - 0.17f * u;
            quietTextX = 0.5f * w;
            width = w - 0.16f * u;
            size = (card ? 0.092f : 0.118f) * u;
        }
        textPaint.setTypeface(typefaceFor(0));
        textPaint.setLetterSpacing(0f);
        String title = trackTitle.trim().isEmpty() ? Tr.t("Play a song in any player") : trackTitle.trim();
        quietRows = rows(title, size, width);
        textPaint.setTextSize(size);
        float widest = 1f;
        for (String s : quietRows) widest = Math.max(widest, textPaint.measureText(s));
        quietSize = Math.max(size * 0.55f, Math.min(size, size * width / widest));
        textPaint.setTextSize(quietSize);
        for (int i = 0; i < quietRows.length; i++) quietRows[i] = fit(textPaint, quietRows[i], width);
        textPaint.setTypeface(messageTypeface());
        textPaint.setTextSize(quietSize * 0.42f);
        String artist = trackTitle.trim().isEmpty() ? Tr.t("LyricLife follows what is playing") : trackArtist.trim();
        quietArtist = fit(textPaint, artist, width);
        float block = quietSize * (1.02f * quietRows.length + 1.9f);
        quietTop = quietWide ? 0.5f * h - block * 0.5f + quietSize * 0.8f
                : card ? quietY + quietCover * 0.5f + quietSize * 1.55f : 0.5f * h - block * 0.5f + quietSize * 0.8f;
    }

    /** One row if the title fits, otherwise two of about the same length. */
    private String[] rows(String s, float size, float width) {
        textPaint.setTextSize(size);
        if (textPaint.measureText(s) <= width) return new String[]{s};
        int best = -1;
        float bestW = Float.MAX_VALUE;
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            float longer = Math.max(textPaint.measureText(s, 0, i), textPaint.measureText(s, i + 1, s.length()));
            if (longer < bestW) {
                bestW = longer;
                best = i;
            }
        }
        return best < 0 ? new String[]{s} : new String[]{s.substring(0, best), s.substring(best + 1)};
    }

    /**
     * @param show 0..1 presence
     * @param age  seconds since the page began to appear; its words come in one after another
     */
    private void drawQuiet(Canvas c, int w, int h, float t, float show, float age) {
        // the cover has to be in its place before the words around it appear, and they go before it moves
        show = smooth((show - 0.72f) / 0.28f);
        if (show <= 0.004f) return;
        quietPage(w, h);
        Paint.Align align = quietWide ? Paint.Align.LEFT : Paint.Align.CENTER;
        float lineH = quietSize * 1.02f, y = quietTop;
        for (String row : quietRows) {
            float in = calm ? 1f : StageLayout.ease(age, 6.5f, 1f);
            label(typefaceFor(0), quietSize, 0xFFFFFFFF, show * clamp01(in * 1.3f), 0f, align);
            c.drawText(row, quietTextX, y + quietSize * 0.35f * (1f - in), textPaint);
            y += lineH;
            age -= 0.10f;
        }
        y += quietSize * 0.02f;
        float in = calm ? 1f : StageLayout.ease(age, 6.5f, 1f);
        if (!quietArtist.isEmpty()) {
            label(messageTypeface(), quietSize * 0.42f, 0xFFFFFFFF, 0.72f * show * in, 0f, align);
            c.drawText(quietArtist, quietTextX, y, textPaint);
            y += quietSize * 0.95f;
        }
        if (rest.on && rest.next) {
            drawDots(c, quietTextX, y + quietSize * 0.10f, quietSize * 0.115f, t, show * in);
        } else if (!caption.isEmpty() && lines.length == 0) {
            label(messageTypeface(), quietSize * 0.34f, 0xFFFFFFFF, 0.55f * show * in, 0f, align);
            c.drawText(caption, quietTextX, y, textPaint);
        }
        labelDone();
    }

    /** Three dots, each a third of the way to the next line. In the last second they draw together. */
    private void drawDots(Canvas c, float x, float y, float r, float t, float alpha) {
        float gather = calm ? 0f : Breaks.gather(rest.breath);
        float pitch = r * (5.2f - 2.2f * gather);
        if (quietWide) x += pitch + r;
        for (int i = 0; i < 3; i++) {
            float full = clamp01(rest.fill * 3f - i);
            boolean filling = full > 0f && full < 1f;
            float breathe = calm ? 0f : 0.5f + 0.5f * (float) Math.sin(t * 2.1f - i * 0.7f);
            float k = 0.86f + 0.30f * smooth(full) + (filling ? 0.16f : 0.05f) * breathe + 0.35f * gather;
            shapePaint.setColor(0xFFFFFFFF);
            shapePaint.setAlpha(Math.round(255f * clamp01(alpha * (0.26f + 0.74f * full))));
            c.drawCircle(x + (i - 1) * pitch, y, r * k, shapePaint);
        }
    }

    /** Before the first line, and for songs without lyrics. */
    private void drawIntro(Canvas c, int w, int h, long now, float t) {
        // a view that is not running shows the finished page
        float age = running ? (now - trackStartUptime) / 1000f : 99f;
        float in = smooth(age / 0.7f);
        float leave = lines.length == 0 ? 0f : Breaks.clearing(t, lines[0].start);
        drawCover(c, w, h, t, -1, 1f - leave, in);
        drawQuiet(c, w, h, t, 1f - leave, age - 0.15f);
    }

    // ------------------------------------------------------------------ always-on display

    /** The line alone on black: sung words brighter, no movement but a drift against burn-in. */
    private void drawAod(Canvas c, int w, int h, float t, int li, float k) {
        shapePaint.setColor(0xFF000000);
        shapePaint.setAlpha(Math.round(255f * k));
        c.drawRect(0f, 0f, w, h, shapePaint);
        c.save();
        c.translate((float) Math.sin(t * 0.05f) * 0.02f * w, (float) Math.cos(t * 0.037f) * 0.015f * h);
        if (li >= 0 && rest.leave < 1f) {
            if (aodLayout == null || aodLine != li) {
                aodLine = li;
                aodLayout = StageLayout.build(Scene.CINEMA, lines[li], w, h, lineSeeds[li], palette, measurer, activeVibe(), look);
            }
            LyricLine line = lines[li];
            float left = li + 1 < lines.length ? smooth((line.end - t) / 0.4f) : 1f;
            float a = k * smooth((t - line.start + 0.1f) / 0.5f) * left * (1f - smooth(rest.leave));
            StageLayout.Box[] bs = aodLayout.boxes;
            fxPose.dx = fxPose.dy = fxPose.skewDeg = fxPose.glow = 0f;
            fxPose.sx = fxPose.sy = 1f;
            fxPose.color = 0xFFEDE6DA;
            for (int i = 0, j; i < bs.length; i = j) {
                j = wordEnd(bs, i);
                fxPose.rotDeg = bs[i].rotDeg;
                fxPose.alpha = 0.26f + 0.36f * smooth((t - bs[i].wordStart) / 0.35f);
                float r = (float) Math.toRadians(bs[i].rotDeg);
                float from = bs[i].cx - 0.5f * bs[i].tw * (float) Math.cos(r), to = bs[j - 1].cx + 0.5f * bs[j - 1].tw * (float) Math.cos(r);
                drawText(c, bs[i], wholeWord(bs, i, j), 0.5f * (from + to), 0.5f * (bs[i].cy + bs[j - 1].cy), fxPose, a, 0f);
            }
        }
        label(messageTypeface(), 0.034f * Math.min(w, h), 0xFFFFFFFF, 0.45f * k, 0f, Paint.Align.CENTER);
        c.drawText(timeOfDay(), 0.5f * w, h * 0.93f, textPaint);
        labelDone();
        c.restore();
    }

    private String timeOfDay() {
        long now = now();
        if (clockReadAt < 0L || now - clockReadAt >= 5000L) {
            clockReadAt = now;
            clockText = android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date());
        }
        return clockText;
    }

    // ------------------------------------------------------------------ message

    /** Fill of the bubbles on the right: the cover's colour, as light as white type on it allows. */
    private int outgoing(boolean dark) {
        int accent = (userPalette != null ? userPalette : palette).accents[0];
        if (chatAccent != accent) {
            chatAccent = accent;
            chatFill = 0xFF000000;
            for (float l = 0.64f; l > 0.2f; l -= 0.01f) {
                chatFill = 0xFF000000 | Oklab.shade(accent, l, 1f);
                if (Oklab.contrast(chatFill, 0xFFFFFFFF) >= 4.6f) break;
            }
        }
        return chatFill;
    }

    /** Smooth step of a critically damped spring, for things that are pushed rather than thrown. */
    private static float step(float s, float omega) {
        return StageLayout.ease(s, omega, 1f);
    }

    /**
     * Message: the song as a conversation. Every bubble that lands pushes the thread up; the page
     * leans toward whoever is speaking.
     */
    private void drawMessagePage(Canvas c, int li, float t, int stageW, int h) {
        // the thread makes room a moment before its next line lands
        int page = li + 1 < lines.length && t >= lines[li + 1].start - 0.35f ? li + 1 : li;
        int w = chatWidth(stageW, h);
        StageLayout lay = layoutFor(page);
        StageLayout.Bubble[] bs = lay.bubbles;
        float du = lay.msgUnit > 0f ? lay.msgUnit : StageLayout.dpUnit(w);
        boolean dark = lay.msgDark;
        c.drawColor(dark ? 0xFF111114 : 0xFFF6F5F3);
        float top = 58f * du, foot = h - 48f * du;
        c.save();
        c.translate((stageW - w) * 0.5f, 0f);

        // scroll: what is still to come of this line has not pushed the thread up yet
        float below = 0f, lean = 0f, side = 0f, landed = 99f;
        StageLayout.Bubble newestBubble = null, nextBubble = null;
        for (int g = 0; g < bs.length; g++) {
            StageLayout.Bubble b = bs[g];
            float s = t - b.start;
            float sideNow = b.tailRight ? -1f : 1f;
            lean += (sideNow - side) * step(s + 0.12f, 6.5f);
            side = sideNow;
            if (g > 0 && b.wordIndex / 1000 == page) {
                float push = b.cy + b.h * 0.5f - bs[g - 1].cy - bs[g - 1].h * 0.5f;
                below += push * (1f - step(s + 0.16f, 13f));
            }
            if (s >= 0f) {
                newestBubble = b;
                landed = s;
            } else if (nextBubble == null) nextBubble = b;
        }
        float lift = Math.max(0f, 0.885f * h - (foot - 16f * du));       // short screens: stay above the composer

        c.save();
        c.clipRect(-stageW, top, 2f * stageW, foot);
        if (!calm && look.camera > 0f) {
            // the speaker's side comes toward the eye, the other falls away
            float deg = lean * (4f + 3f * hash01(songSeed, page)) * look.camera;
            turn(c, deg * 0.35f * (hash01(songSeed, page + 99) - 0.5f), deg, w * 0.5f, h * 0.5f, 1f);
            // perspective makes the near side larger: take exactly that much back, so no bubble is cut
            float fit = 1f - 0.48f * w * (float) Math.abs(Math.sin(Math.toRadians(deg))) / (1.1f * Math.min(w, h));
            c.scale(fit, fit, w * 0.5f, (top + foot) * 0.5f);
        }
        c.translate(0f, below - lift);
        drawMessageThread(c, lay, t, dark, lift - below, top, foot);
        // a receipt under the newest bubble when it is ours
        if (newestBubble != null && newestBubble.tailRight) {
            label(messageTypeface(), 10f * du, 0xFF8C8C92, smooth((landed - 0.35f) / 0.2f), 0f, Paint.Align.RIGHT);
            c.drawText(landed > 1.1f ? "Seen" : "Sent", newestBubble.cx + newestBubble.w * 0.5f - 3f * du, newestBubble.cy + newestBubble.h * 0.5f + 13f * du, textPaint);
            labelDone();
        }
        c.restore();

        // somebody is typing: just before an answer, and all through a break
        float typing = rest.next ? rest.show : 0f;
        if (nextBubble != null && !nextBubble.tailRight) typing = Math.max(typing, smooth((0.42f - (nextBubble.start - t)) / 0.16f));
        if (typing > 0.01f) drawTyping(c, 0.045f * w, foot - 10f * du, du, t, typing, dark);
        drawMessageChrome(c, w, h, t, du, dark, nextBubble, bs);
        c.restore();
    }

    /** A chat keeps a phone's proportions; on a wide stage it stands in the middle. */
    private static int chatWidth(int w, int h) {
        return Math.min(w, Math.round(h * 0.95f));
    }

    /**
     * Every bubble with its text, posed as one piece.
     * @param scroll how far the thread is shifted up; bubbles outside top..foot are skipped
     */
    private void drawMessageThread(Canvas c, StageLayout lay, float t, boolean dark, float scroll, float top, float foot) {
        StageLayout.Bubble[] bs = lay.bubbles;
        StageLayout.Box[] boxes = lay.boxes;
        int out = outgoing(dark), in = dark ? 0xFF2A2A2F : 0xFFE4E3E6, inInk = dark ? 0xFFF3F2F4 : 0xFF18181B;
        fxPose.dx = fxPose.dy = fxPose.rotDeg = fxPose.skewDeg = fxPose.glow = 0f;
        fxPose.sx = fxPose.sy = 1f;
        int i = 0;
        for (int g = 0; g < bs.length; g++) {
            StageLayout.Bubble b = bs[g];
            int until = g + 1 < bs.length ? bs[g + 1].wordIndex : Integer.MAX_VALUE;
            int from = i;
            while (i < boxes.length && boxes[i].wordIndex < until) i++;
            StageLayout.poseBubble(b, t, pose);
            if (pose.alpha <= 0.004f || b.cy + b.h - scroll < top || b.cy - b.h - scroll > foot) continue;
            fxPose.alpha = pose.alpha;
            fxPose.color = b.tailRight ? 0xFFFFFFFF : inInk;
            float left = Math.max(0f, 1f - StageLayout.ease(t - b.start, b.omega, b.zeta));
            c.save();
            c.translate(b.cx + pose.dx, b.cy + pose.dy);
            c.scale(pose.sx, pose.sy);
            chatBubble(c, b.w, b.h, b.radius, b.tail, b.tailRight, b.tailRight ? out : in, pose.alpha);
            c.translate(-b.cx, -b.cy);
            for (int k = from, j; k < i; k = j) {
                j = Math.min(i, wordEnd(boxes, k));
                StageLayout.Box a = boxes[k], z = boxes[j - 1];
                if (left > 0.001f && (a.inDx != 0f || a.inDy != 0f)) {
                    // the letters fly in from both sides and meet in the bubble
                    for (int m = k; m < j; m++) {
                        fxPose.dx = boxes[m].inDx * left;
                        fxPose.dy = boxes[m].inDy * left;
                        drawText(c, boxes[m], boxes[m].text, boxes[m].cx, boxes[m].cy, fxPose, 1f, 0f);
                    }
                    fxPose.dx = fxPose.dy = 0f;
                } else {
                    drawText(c, a, wholeWord(boxes, k, j), 0.5f * (a.cx - a.tw * 0.5f + z.cx + z.tw * 0.5f), a.cy, fxPose, 1f, 0f);
                }
            }
            c.restore();
        }
    }

    /** A rounded bubble; the last one of a turn has a tight corner on its speaker's side. */
    private void chatBubble(Canvas c, float bw, float bh, float radius, boolean last, boolean right, int color, float alpha) {
        float r = Math.min(bh * 0.5f, radius > 0f ? radius : bh * 0.46f), tight = r * 0.28f;
        shapePaint.setColor(color);
        shapePaint.setAlpha(Math.round(255f * clamp01(alpha)));
        rect.set(-bw * 0.5f, -bh * 0.5f, bw * 0.5f, bh * 0.5f);
        if (!last) {
            c.drawRoundRect(rect, r, r, shapePaint);
            return;
        }
        Arrays.fill(corners, r);
        int k = right ? 4 : 6;                  // bottom right, bottom left
        corners[k] = corners[k + 1] = tight;
        shapePath.rewind();
        shapePath.addRoundRect(rect, corners, Path.Direction.CW);
        c.drawPath(shapePath, shapePaint);
    }

    private void drawTyping(Canvas c, float x, float foot, float du, float t, float in, boolean dark) {
        float bw = 56f * du, bh = 34f * du, k = 0.5f + 0.5f * in, dot = 3.6f * du;
        c.save();
        c.translate(x, foot);
        c.scale(k, k);
        c.translate(bw * 0.5f, -bh * 0.5f);
        chatBubble(c, bw, bh, 17f * du, true, false, dark ? 0xFF2A2A2F : 0xFFE4E3E6, in);
        for (int i = 0; i < 3; i++) {
            float bump = (float) Math.max(0.0, Math.sin(t * 5.2f - i * 0.9f));
            shapePaint.setColor(0xFF8C8C92);
            shapePaint.setAlpha(Math.round(255f * in * (0.45f + 0.55f * bump)));
            c.drawCircle((i - 1) * 12f * du, -2.6f * du * bump, dot, shapePaint);
        }
        c.restore();
    }

    /** Who is speaking at the top, a place to write at the bottom. */
    private void drawMessageChrome(Canvas c, int w, int h, float t, float du, boolean dark, StageLayout.Bubble next, StageLayout.Bubble[] bs) {
        int page = dark ? 0xFF111114 : 0xFFF6F5F3, ink = dark ? 0xFFF3F2F4 : 0xFF18181B, quiet = 0xFF8C8C92;
        float barH = 58f * du, r = 18f * du, cy = barH * 0.54f, ax = 16f * du + r;
        shapePaint.setColor(dark ? 0x24FFFFFF : 0x1F000000);
        c.drawRect(0f, barH - Math.max(1f, 0.6f * du), w, barH, shapePaint);
        if (coverArt.ready()) {
            coverArt.drawRound(c, ax, cy, r);
        } else {
            shapePaint.setColor(outgoing(dark));
            c.drawCircle(ax, cy, r, shapePaint);
        }
        float tx = ax + r + 10f * du, room = w - tx - 16f * du;
        if (chatRoom != room) {
            chatRoom = room;
            textPaint.setTypeface(messageTypeface());
            textPaint.setLetterSpacing(0f);
            textPaint.setTextSize(16f * du);
            chatName = fit(textPaint, trackTitle.isEmpty() ? "Unknown song" : trackTitle, room);
            textPaint.setTextSize(12f * du);
            chatFrom = fit(textPaint, trackArtist.isEmpty() ? "now playing" : trackArtist, room);
        }
        label(messageTypeface(), 16f * du, ink, 1f, 0f, Paint.Align.LEFT);
        c.drawText(chatName, tx, cy - 1.5f * du, textPaint);
        label(messageTypeface(), 12f * du, quiet, 1f, 0f, Paint.Align.LEFT);
        c.drawText(rest.show > 0.5f && rest.next ? "typing…" : chatFrom, tx, cy + 14f * du, textPaint);
        if (rest.show > 0.004f && rest.next) {
            // how far it is to the next message
            shapePaint.setColor(outgoing(dark));
            shapePaint.setAlpha(Math.round(255f * rest.show));
            c.drawRect(0f, barH - 1.6f * du, w * rest.fill, barH, shapePaint);
        }

        float compH = 36f * du, compY = h - 12f * du - compH;
        rect.set(12f * du, compY, w - 12f * du, compY + compH);
        shapePaint.setColor(dark ? 0xFF1D1D21 : 0xFFFFFFFF);
        c.drawRoundRect(rect, compH * 0.5f, compH * 0.5f, shapePaint);
        label(messageTypeface(), 14.5f * du, quiet, 1f, 0f, Paint.Align.LEFT);
        c.drawText("Message", rect.left + 16f * du, compY + compH * 0.5f + baseline(), textPaint);
        labelDone();

        // the send key answers when one of our own messages leaves
        float pulse = 0f;
        for (StageLayout.Bubble b : bs) if (b.tailRight && t >= b.start) pulse = Math.max(pulse, hit(t - b.start));
        float sr = 13f * du * (1f + 0.16f * pulse), sx = rect.right - 19f * du, sy = compY + compH * 0.5f, ar = sr * 0.42f;
        shapePaint.setColor(outgoing(dark));
        c.drawCircle(sx, sy, sr, shapePaint);
        linkPath.rewind();
        linkPath.moveTo(sx - ar * 0.55f, sy - ar);
        linkPath.lineTo(sx + ar * 0.65f, sy);
        linkPath.lineTo(sx - ar * 0.55f, sy + ar);
        linkPaint.setColor(0xFFFFFFFF);
        linkPaint.setStrokeWidth(2f * du);
        c.drawPath(linkPath, linkPaint);
    }

    /** Bars behind words (Poster), and any other plate a layout asks for. */
    private void drawBubbles(Canvas c, StageLayout lay, float t, float alphaMul) {
        float shown = alphaMul * (1f - smooth(rest.leave * 1.5f));
        for (StageLayout.Bubble b : lay.bubbles) {
            StageLayout.poseBubble(b, t, pose);
            if (pose.alpha * shown <= 0.004f) continue;
            c.save();
            c.translate(b.cx + pose.dx, b.cy + pose.dy);
            c.rotate(pose.rotDeg);
            c.scale(pose.sx, pose.sy);
            shapePaint.setColor(b.color);
            shapePaint.setAlpha(Math.round(Color.alpha(b.color) * clamp01(pose.alpha * shown)));
            float r = b.wipe ? 0f : b.radius > 0f ? b.radius : 0.46f * b.h;
            c.drawRoundRect(-b.w * 0.5f, -b.h * 0.5f, b.w * 0.5f, b.h * 0.5f, r, r, shapePaint);
            c.restore();
        }
    }

    // ==== sing: whole lines on a scrolling page, filling with light as they are sung ==============
    // Layout, scroll and opacity come from core/SingRun; everything here is a function of t.

    private SingRun sing;
    private LyricLine[] singLines;
    private Palette singPalette;
    private Vibe singVibe;
    private Look singLook;
    /** one soft-edged light per text colour: solid on the left, gone on the right */
    private final SparseArray<LinearGradient> singLight = new SparseArray<>();
    private final Matrix singMatrix = new Matrix();

    private SingRun singFor(int w, int h) {
        if (sing == null || sing.w != w || sing.h != h || singLines != lines || singPalette != palette
                || singVibe != activeVibe() || singLook != look) {
            singLines = lines;
            singPalette = palette;
            singVibe = activeVibe();
            singLook = look;
            sing = SingRun.build(lines, w, h, songSeed, palette, measurer, singVibe, look);
            singLight.clear();
        }
        return sing;
    }

    private void drawSing(Canvas c, float t, int w, int h) {
        SingRun run = singFor(w, h);
        float index = run.index(t), scroll = run.scroll(t);
        // a break clears the page; the next lines come back as the quiet ends
        float gone = rest.leave > 0f ? 1f - smooth(rest.leave) * Math.min(1f, 2f * rest.show) : 1f;
        for (int i = run.first(index); i <= run.last(index); i++) {
            float unsung = run.unsung(i, index);
            for (StageLayout.Box b : run.lines[i].boxes) {
                run.pose(i, b, t, index, scroll, pose, look.sing);
                pose.alpha *= gone;
                pose.glow *= gone;
                if (pose.alpha <= 0.004f) continue;
                int col = b.color | 0xFF000000;
                float lit = SingRun.progress(b, t);
                textPaint.setTypeface(typefaceFor(b.fontRole));
                textPaint.setTextSize(b.size);
                textPaint.setLetterSpacing(0f);
                textPaint.setShadowLayer(0f, 0f, 0f, 0);
                c.save();
                c.translate(b.cx + pose.dx, b.cy + pose.dy);
                c.scale(pose.sx, pose.sy);
                float baseY = baseline();
                if (lit < 1f) {
                    textPaint.setColor(0xFFFFFFFF);
                    textPaint.setAlpha((int) (255f * pose.alpha * unsung));
                    c.drawText(b.text, 0f, baseY, textPaint);
                }
                if (lit > 0f) {
                    textPaint.setColor(col);
                    textPaint.setAlpha((int) (255f * pose.alpha));
                    if (lit < 1f) {
                        LinearGradient light = singLight.get(col);
                        if (light == null) {
                            light = new LinearGradient(0f, 0f, 1f, 0f, col, col & 0xFFFFFF, Shader.TileMode.CLAMP);
                            singLight.put(col, light);
                        }
                        float soft = SingRun.SOFT * b.size;
                        singMatrix.setScale(soft, 1f);
                        singMatrix.postTranslate(SingRun.edge(b, t) - soft * 0.5f, 0f);
                        light.setLocalMatrix(singMatrix);
                        textPaint.setShader(light);
                    }
                    float glow = pose.glow * Math.min(1.5f, look.glow);
                    if (glow > 0.01f) {
                        textPaint.setShadowLayer(Math.min(b.size * (0.18f + 0.22f * glow), glowMax), 0f, 0f,
                                Palette.withAlpha(col, Math.min(1f, 0.75f * glow * pose.alpha * lit)));
                    }
                    c.drawText(b.text, 0f, baseY, textPaint);
                    textPaint.setShader(null);
                }
                c.restore();
            }
        }
    }

    // ==== end of sing =============================================================================

    // ==== editorial: the lyric as a printed page ====================================================
    // Geometry comes from core/EditorialRun; this draws it. Two pages are built at once, the line
    // that is leaving and the line that has arrived, and the view blends them: nothing in this
    // layout ever cuts.

    private EditorialRun edCur, edPrev;
    private int edLi = -1;
    private LyricLine[] edLines;
    private float edW, edH;
    private String edKey = "";

    private void editorialRuns(int li, int w, int h) {
        String key = look.edition + "/" + w + "x" + h;
        if (edCur == null || edLines != lines || edLi != li || edW != w || edH != h || !edKey.equals(key)) {
            edLines = lines;
            edLi = li;
            edW = w;
            edH = h;
            edKey = key;
            EditorialRun.Edition e = EditorialRun.edition(look.edition);
            edCur = EditorialRun.build(lines, li, w, h, measurer, e);
            edPrev = li > 0 ? EditorialRun.build(lines, li - 1, w, h, measurer, e) : null;
        }
    }

    private void drawEditorial(Canvas c, int li, float t, int w, int h) {
        editorialRuns(li, w, h);
        EditorialRun cur = edCur, prev = edPrev;
        float gone = rest.leave > 0f ? 1f - smooth(rest.leave) * Math.min(1f, 2f * rest.show) : 1f;
        if (gone <= 0.004f) return;

        float age = t - cur.start;
        float span = Math.max(0.12f, cur.end - cur.start);
        float fade = Math.min(0.34f, Math.max(0.14f, span * 0.35f));
        float e = prev == null ? 1f : smooth(Math.max(0f, Math.min(1f, age / fade)));

        if (cur.ed.light) {
            shapePaint.setStyle(Paint.Style.FILL);
            shapePaint.setColor(cur.ed.bg);
            shapePaint.setAlpha(Math.round(255 * gone));
            c.drawRect(0f, 0f, w, h, shapePaint);
        }

        // the page that is leaving drifts up and fades; the page that arrived rises into place
        if (prev != null && e < 1f) drawEditorialPage(c, prev, t, 1f - e, -0.012f * cur.u * e, 1f, gone, false);
        drawEditorialPage(c, cur, t, e, 0.012f * cur.u * (1f - e), 1f + 0.015f * (1f - e), gone, true);
    }

    private void drawEditorialPage(Canvas c, EditorialRun r, float t, float alpha,
                                   float dy, float scale, float gone, boolean entering) {
        if (alpha <= 0.004f) return;
        EditorialRun.Edition ed = r.ed;
        Typeface serif = typeface("fonts/InstrumentSerif-Regular.ttf");
        Typeface inter = typeface("fonts/Inter.ttf");
        Typeface active = ed.serif ? serif : typefaceFor(0);
        float p = r.progress(t);

        c.save();
        if (scale != 1f) c.scale(scale, scale, r.left + r.measure * 0.5f, r.blockCentre);
        if (dy != 0f) c.translate(0f, dy);

        textPaint.setLetterSpacing(0f);
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        textPaint.setShader(null);
        textPaint.setTextAlign(Paint.Align.LEFT);

        // the lines above and below, each one further back than the last
        float ctxX = ed.centre ? r.left + r.measure * 0.5f : r.left;
        for (EditorialRun.Ctx x : r.above) {
            if (x.text.isEmpty()) continue;
            textPaint.setTypeface(inter);
            textPaint.setTextSize(x.size);
            textPaint.setColor(ed.ink2);
            textPaint.setAlpha(Math.round(255 * x.alpha * alpha * gone));
            textPaint.setTextAlign(ed.centre ? Paint.Align.CENTER : Paint.Align.LEFT);
            c.drawText(fit(textPaint, x.text, r.measure), ctxX, x.y - x.depth * 0.016f * r.u * (p - 0.5f), textPaint);
        }
        for (EditorialRun.Ctx x : r.below) {
            if (x.text.isEmpty()) continue;
            textPaint.setTypeface(inter);
            textPaint.setTextSize(x.size);
            textPaint.setColor(ed.ink2);
            textPaint.setAlpha(Math.round(255 * x.alpha * alpha * gone));
            textPaint.setTextAlign(ed.centre ? Paint.Align.CENTER : Paint.Align.LEFT);
            c.drawText(fit(textPaint, x.text, r.measure), ctxX, x.y - x.depth * 0.016f * r.u * (p - 0.5f), textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);

        // the line number in the margin, when the edition numbers its lines
        if (!r.number.isEmpty() && r.rowBaseline.length > 0) {
            textPaint.setTypeface(inter);
            textPaint.setTextSize(r.footSize);
            textPaint.setColor(ed.accent);
            textPaint.setAlpha(Math.round(255 * 0.85f * alpha * gone));
            textPaint.setTextAlign(Paint.Align.RIGHT);
            c.drawText(r.number, r.left - r.footSize * 0.9f, r.rowBaseline[0], textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        // the datum rule: a hairline that fills from left to right as the line is sung
        if (ed.ruleOn) {
            shapePaint.setStyle(Paint.Style.FILL);
            shapePaint.setColor(ed.rule);
            shapePaint.setAlpha(Math.round(255 * alpha * gone));
            c.drawRect(r.ruleX1, r.ruleY, r.ruleX2, r.ruleY + r.ruleH, shapePaint);
            if (p > 0f) {
                shapePaint.setColor(ed.accent);
                shapePaint.setAlpha(Math.round(255 * alpha * gone));
                c.drawRect(r.ruleX1, r.ruleY - r.ruleH * 0.25f,
                        r.ruleX1 + (r.ruleX2 - r.ruleX1) * p, r.ruleY + r.ruleH * 1.25f, shapePaint);
            }
        }

        // the line being sung: each word rises a little and comes up to full ink as it is sung
        textPaint.setTypeface(active);
        textPaint.setTextSize(r.activeSize);
        textPaint.setTextAlign(Paint.Align.LEFT);
        float age = t - r.start;
        for (int i = 0; i < r.words.length; i++) {
            EditorialRun.Word wd = r.words[i];
            float lit = EditorialRun.wordLit(wd, t);
            float in = 1f, lift = 0f;
            if (entering && age < 1.1f) {
                float w0 = i * 0.035f;
                in = Math.max(0f, Math.min(1f, (age - w0) / 0.20f));
                lift = (1f - in) * 0.30f * r.activeSize;
            }
            textPaint.setColor(ed.ink);
            textPaint.setAlpha(Math.round(255 * lit * in * alpha * gone));
            c.drawText(wd.text, wd.x, wd.y + lift, textPaint);
        }

        if (!r.trans.isEmpty()) {
            textPaint.setTypeface(inter);
            textPaint.setTextSize(r.transSize);
            textPaint.setColor(ed.ink2);
            textPaint.setAlpha(Math.round(255 * 0.78f * alpha * gone));
            textPaint.setTextAlign(ed.centre ? Paint.Align.CENTER : Paint.Align.LEFT);
            c.drawText(fit(textPaint, r.trans, r.measure), ctxX, r.transY, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        if (header) {
            textPaint.setTypeface(inter);
            textPaint.setTextSize(r.footSize);
            textPaint.setColor(ed.ink2);
            textPaint.setAlpha(Math.round(255 * 0.58f * alpha * gone));
            textPaint.setTextAlign(Paint.Align.LEFT);
            String title = trackTitle.trim(), artist = trackArtist.trim();
            String who = title.isEmpty() ? "" : artist.isEmpty() ? title : title + " \u2014 " + artist;
            if (!who.isEmpty()) c.drawText(fit(textPaint, who, r.measure - r.footSize * 4f), r.left, r.footY, textPaint);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            c.drawText(fmtClock(Math.round(t)), r.left + r.measure, r.footY, textPaint);
        }

        c.restore();
    }

    // ==== end of editorial =========================================================================

    // ------------------------------------------------------------------ auto v1

    private void drawAuto1(Canvas c, int li, float t, int w, int h) {
        LyricLine line = lines[li];
        if (li > 0 && t - line.start < EXIT_SEC && breaks.sungEnd(li - 1) > line.start - Breaks.MIN) {
            drawV1Layout(c, v1LayoutFor(li - 1), t, (t - line.start) / EXIT_SEC, w, h);
        }
        LegacyV1.Layout lay = v1LayoutFor(li);
        drawV1Layout(c, lay, t, 0f, w, h);
        if (LegacyV1.SOLO.equals(lay.style)) drawMini(c, line, null, lay.soloMiniSize, lay.soloMiniY, t, w);
    }

    private void drawV1Layout(Canvas c, LegacyV1.Layout lay, float t, float exit, int w, int h) {
        float alphaMul = 1f;
        c.save();
        if (lay.tiltDeg != 0f) c.rotate(lay.tiltDeg, w * 0.5f, h * 0.5f);
        if (exit > 0f) {
            c.translate(0f, -exit * 0.10f * h);
            c.scale(1f + 0.05f * exit, 1f + 0.05f * exit, w * 0.5f, h * 0.5f);
            alphaMul = Math.max(0f, 1f - exit);
        }
        if (rest.leave > 0f) {
            float k = smooth(rest.leave);
            c.translate(0f, -0.05f * h * k);
            alphaMul *= 1f - k;
        }
        boolean trail = LegacyV1.hasTrail(lay.style) && look.fx && !calm;
        for (LegacyV1.Box b : lay.boxes) {
            LegacyV1.pose(lay, b, t, v1Pose);
            if (v1Pose.alpha <= 0.004f) continue;
            if (trail && t - b.start < 0.45f && v1Pose.alpha < 0.97f) {
                for (int k = 2; k >= 1; k--) {
                    LegacyV1.pose(lay, b, t - 0.028f * k, v1Ghost);
                    if (v1Ghost.alpha > 0.02f) drawV1Box(c, b, v1Ghost, alphaMul * (k == 1 ? 0.26f : 0.13f));
                }
            }
            drawV1Box(c, b, v1Pose, alphaMul);
        }
        c.restore();
    }

    private void drawV1Box(Canvas c, LegacyV1.Box b, LegacyV1.Pose p, float alphaMul) {
        int col = p.color != 0 ? p.color : b.color;
        float a = clamp01((Color.alpha(col) / 255f) * p.alpha * alphaMul);
        if (a <= 0.004f) return;
        label(black, b.size, col, a, 0f, Paint.Align.CENTER);
        if (p.color == 0 && b.highlight && look.glow > 0f) {
            textPaint.setShadowLayer(Math.min(b.size * 0.30f, glowMax), 0f, 0f, Palette.withAlpha(col, clamp01(0.4f * look.glow) * a));
        }
        c.save();
        c.translate(b.cx + p.dx, b.cy + p.dy);
        if (p.rotDeg != 0f) c.rotate(p.rotDeg);
        if (p.sx != 1f || p.sy != 1f) c.scale(p.sx, p.sy);
        if (p.skewDeg != 0f) c.skew((float) Math.tan(Math.toRadians(p.skewDeg)), 0f);
        c.drawText(b.text, 0f, baseline(), textPaint);
        c.restore();
    }

    // ------------------------------------------------------------------ small maths

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float smooth(float v) {
        return Breaks.smooth(v);
    }

    /** Deterministic 0..1 hash of two ints. */
    private static float hash01(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= (h >>> 16);
        return (h & 0x7FFFFFFF) / 2147483647f;
    }

    // ------------------------------------------------------------------ time

    private long frameTime;

    /** Steps the stage by hand, for a video: every frame says what time it is, in milliseconds. 0 goes back to the real clock. */
    void setFrameTime(long ms) {
        frameTime = ms;
    }

    private long now() {
        return frameTime > 0 ? frameTime : SystemClock.uptimeMillis();
    }
}
