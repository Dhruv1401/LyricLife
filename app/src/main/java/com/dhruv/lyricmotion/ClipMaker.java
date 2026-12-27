package com.dhruv.lyricmotion;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.View;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Scene;
import com.dhruv.lyricmotion.core.Vibe;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A few seconds of the stage as a silent video. The stage is stepped frame by frame on its own
 * clock, so the file is as smooth as the renderer can draw, however slow the phone is.
 */
final class ClipMaker {
    static final int FPS = 30;

    /** One moment of one song, as it looks now. */
    static final class Moment {
        LyricLine[] lines;
        Look look;
        Vibe vibe;
        Palette palette;
        Bitmap art;
        BeatGrid beat = BeatGrid.NONE;
        int seed;
        String title = "", artist = "";
        /** where the clip begins and how long it is, in seconds of the song */
        float from, length = 15f;
        int w = 720, h = 1280;
        boolean credits = true;

        Moment copy() {
            Moment m = new Moment();
            m.lines = lines;
            m.look = look.copy();
            m.vibe = vibe;
            m.palette = palette;
            m.art = art;
            m.beat = beat;
            m.seed = seed;
            m.title = title;
            m.artist = artist;
            m.from = from;
            m.length = length;
            m.w = w;
            m.h = h;
            m.credits = credits;
            return m;
        }
    }

    private ClipMaker() {
    }

    /** A stage set up for the moment; the caller gives it a clock. */
    static StageView stage(Context ctx, Moment m) {
        StageView v = new StageView(ctx);
        v.setTrack(m.title, m.artist, m.art);
        v.setVibe(m.vibe);
        v.setPalette(m.palette);
        v.setLook(m.look);
        v.setBeatGrid(m.beat);
        v.setSongSeed(m.seed);
        v.setStatus(StageView.STATUS_SYNCED, "");
        v.setLyrics(m.lines);
        v.setPlaying(true);
        return v;
    }

    /** Blocks until the file is written; call it off the main thread with a stage made by stage(). */
    static void write(Context ctx, Moment m, StageView stage, File out, ClipEncoder.Progress progress) throws IOException {
        ClipEncoder.write(out, m.w, m.h, FPS, Math.round(m.length * FPS), painter(ctx, m, stage), progress);
    }

    /** Writes a picture where other apps may read it, and returns its address. */
    static Uri save(Context ctx, Bitmap b) throws IOException {
        File f = new File(ShareProvider.shareDir(ctx), "lyricmotion.png");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("the picture was not written");
        }
        return ShareProvider.uriFor(f.getName());
    }

    /** One frame, 1080 px on its short side: exactly what the video shows at that moment. */
    static Bitmap picture(Context ctx, Moment m, StageView stage, float at) {
        float from = m.from, k = 1080f / Math.min(m.w, m.h);
        int w = m.w, h = m.h;
        m.from = at;
        m.w = Math.round(w * k);
        m.h = Math.round(h * k);
        try {
            Bitmap b = Bitmap.createBitmap(m.w, m.h, Bitmap.Config.ARGB_8888);
            painter(ctx, m, stage).paint(new Canvas(b), 0);
            return b;
        } finally {
            m.from = from;
            m.w = w;
            m.h = h;
        }
    }

    /** Paints frame after frame of the clip; frames must be asked for in order. */
    static ClipEncoder.Painter painter(Context ctx, final Moment m, final StageView stage) {
        final float[] at = {m.from};
        stage.setClock(new MediaWatcher.Clock() {
            @Override
            public float positionSec() {
                return at[0];
            }
        });
        stage.measure(View.MeasureSpec.makeMeasureSpec(m.w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.h, View.MeasureSpec.EXACTLY));
        stage.layout(0, 0, m.w, m.h);
        stage.setHeader(!m.credits);
        final Credits credits = m.credits && !Scene.MESSAGE.equals(m.look.mode) ? new Credits(ctx, m.title, m.artist, m.w, m.h) : null;
        final Canvas off = new Canvas(Bitmap.createBitmap(m.w, m.h, Bitmap.Config.ARGB_8888));
        return new ClipEncoder.Painter() {
            @Override
            public void paint(Canvas c, int frame) {
                // a second of run-up, so the clip opens in the middle of the motion, not at rest
                if (frame == 0) for (int i = FPS; i > 0; i--) step(off, -i);
                step(c, frame);
                if (credits != null) credits.draw(c);
            }

            private void step(Canvas c, int frame) {
                at[0] = Math.max(0f, m.from + frame / (float) FPS);
                stage.setFrameTime(1_000_000L + frame * 1000L / FPS);
                stage.draw(c);
            }
        };
    }

    /** Song and app name, small, above the part that Shorts and Reels cover with buttons. */
    static final class Credits {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface bold, plain;
        private final String title, artist;
        private final float x, y, size, right;

        Credits(Context ctx, String title, String artist, int w, int h) {
            float u = Math.min(w, h);
            size = u * 0.026f;
            x = u * 0.06f;
            right = w - x;
            y = h > w ? h * 0.075f : h - u * 0.06f;
            bold = face(ctx, 600);
            plain = face(ctx, 450);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(size);
            p.setTypeface(bold);
            float room = w * 0.62f;
            this.title = fit(title, room);
            p.setTypeface(plain);
            this.artist = fit(artist, room);
        }

        private static Typeface face(Context ctx, int weight) {
            try {
                return new Typeface.Builder(ctx.getAssets(), "fonts/Inter.ttf").setFontVariationSettings("'wght' " + weight).build();
            } catch (RuntimeException e) {
                return Typeface.DEFAULT;
            }
        }

        private String fit(String s, float room) {
            if (s == null) return "";
            return android.text.TextUtils.ellipsize(s, new android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END).toString();
        }

        void draw(Canvas c) {
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(bold);
            p.setAlpha(230);
            c.drawText(title, x, y, p);
            p.setTypeface(plain);
            p.setAlpha(165);
            c.drawText(artist, x, y + size * 1.4f, p);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("LyricMotion", right, y, p);
        }
    }

    /** Copies the video to the gallery; null where that needs a permission this app does not ask for (before Android 10). */
    static Uri keep(Context ctx, File f, String name) {
        if (Build.VERSION.SDK_INT < 29) return null;
        ContentResolver r = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/LyricMotion");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = null;
        try {
            u = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (u == null) return null;
            try (InputStream in = new FileInputStream(f); OutputStream o = r.openOutputStream(u)) {
                if (o == null) throw new IOException("no stream");
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(u, v, null, null);
            return u;
        } catch (IOException | RuntimeException e) {
            if (u != null) r.delete(u, null, null);
            return null;
        }
    }
}
