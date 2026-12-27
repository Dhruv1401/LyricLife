package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;

import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricWord;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Vibe;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Spring;

/**
 * Small pictures of looks and layouts, painted by the real stage in the colours of the playing
 * song. They are drawn once, off the main thread, and kept, so a grid of them scrolls freely.
 */
final class Thumbs {
    private static final float MOMENT = 4.55f;
    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private StageView stage;        // touched by the worker only
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(14 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount() / 1024;
        }
    };

    Thumbs(Context c) {
        ctx = c;
    }

    /** Three original lines: chat, vine and sing need company around the line being sung. */
    private static LyricLine[] sample() {
        return new LyricLine[]{line("Neon on the glass", 0f), line("Turn the night on", 3f), line("Stay until the sun", 6f)};
    }

    private static LyricLine line(String text, float at) {
        String[] w = text.split(" ");
        LyricWord[] words = new LyricWord[w.length];
        for (int i = 0; i < w.length; i++) words[i] = new LyricWord(w[i], at + 0.05f + i * 0.16f, at + 0.20f + i * 0.16f);
        return new LyricLine(text, at, at + 3f, words, "en", 1, null);
    }

    private static String key(Look l, Palette p, int w, int h) {
        Look c = l.copy();
        c.name = "";
        c.author = "";
        return c.toJson() + java.util.Arrays.hashCode(p.accents) + "/" + w + "x" + h;
    }

    void request(final Look look, final Palette pal, final Vibe mood, final int w, final int h, final Pic into) {
        if (w <= 0 || h <= 0) return;
        final String k = key(look, pal, w, h);
        into.want = k;
        Bitmap b = cache.get(k);
        if (b != null) {
            into.show(b, false);
            return;
        }
        if (thread == null) {
            thread = new HandlerThread("thumbs", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        final Look copy = look.copy();
        worker.post(new Runnable() {
            @Override
            public void run() {
                if (!k.equals(into.want)) return;       // the card has moved on to another picture
                final Bitmap out;
                try {
                    out = paint(copy, pal, mood, w, h);
                } catch (Throwable e) {
                    android.util.Log.w("LyricMotion", "thumbnail failed", e);
                    return;
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cache.put(k, out);
                        if (k.equals(into.want)) into.show(out, true);
                    }
                });
            }
        });
    }

    private Bitmap paint(Look look, Palette pal, Vibe mood, int w, int h) {
        if (stage == null) {
            stage = new StageView(ctx);
            stage.setStaticPreview(true);
            stage.setSongSeed(4242);
            stage.setLyrics(sample());
            stage.setClock(new MediaWatcher.Clock() {
                @Override
                public float positionSec() {
                    return MOMENT;
                }
            });
        }
        look.caption = false;
        look.vinyl = false;
        look.cover = false;
        stage.setPalette(pal);
        stage.setVibe(look.apply(mood));
        stage.setLook(look);
        stage.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        stage.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        stage.draw(new Canvas(b));
        return b;
    }

    void close() {
        if (thread != null) thread.quitSafely();
        thread = null;
        worker = null;
        stage = null;
    }

    /** Shows one picture with rounded corners and, when chosen, a ring that stands off it. */
    static final class Pic extends View {
        volatile String want = "";
        private final Skin s;
        private final float radius;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final Spring ring, fade;
        private Bitmap b;
        private boolean on;
        private Runnable sized;

        Pic(Skin skin, Context c, float radiusDp) {
            super(c);
            s = skin;
            radius = s.px(radiusDp);
            Spring.Sink r = new Spring.Sink() {
                @Override
                public void at(float v) {
                    invalidate();
                }
            };
            ring = new Spring(0f, s.expressive ? Spring.LIVELY : Spring.FAST, r);
            fade = new Spring(0f, Spring.FADE, r);
        }

        void whenSized(Runnable r) {
            sized = r;
        }

        void chosen(boolean v, boolean animate) {
            on = v;
            if (animate) ring.to(v ? 1f : 0f);
            else ring.snap(v ? 1f : 0f);
        }

        boolean isChosen() {
            return on;
        }

        void show(Bitmap bmp, boolean animate) {
            b = bmp;
            if (animate && isShown()) {
                fade.snap(0f);
                fade.to(1f);
            } else fade.snap(1f);
        }

        /** the ring needs room around the picture */
        int inset() {
            return s.dp(5);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (sized != null) sized.run();
        }

        @Override
        protected void onDraw(Canvas c) {
            float k = Math.max(0f, ring.value()), in = s.px(5f) * k, w = getWidth(), h = getHeight();
            float r = Math.max(0f, radius - in * 0.8f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(s.high);
            c.drawRoundRect(in, in, w - in, h - in, r, r, p);
            if (b != null) {
                BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float f = Math.max((w - 2 * in) / b.getWidth(), (h - 2 * in) / b.getHeight());
                m.setScale(f, f);
                m.postTranslate((w - b.getWidth() * f) / 2f, (h - b.getHeight() * f) / 2f);
                sh.setLocalMatrix(m);
                p.setShader(sh);
                p.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, fade.value()))));
                c.drawRoundRect(in, in, w - in, h - in, r, r, p);
                p.setShader(null);
                p.setAlpha(255);
            }
            if (k > 0.02f) {
                float sw = s.px(2.5f) * Math.min(1f, k);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                p.setColor(s.accent);
                c.drawRoundRect(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f, radius, radius, p);
            }
        }
    }
}
