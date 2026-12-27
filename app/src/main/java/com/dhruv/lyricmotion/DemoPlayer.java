package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.LyricParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * A silent built-in song, so the stage can be seen before any permission is given. The words were
 * written for this app and the timing sits on a real 96 BPM grid.
 */
final class DemoPlayer {
    static final float LENGTH = 70f;
    static final BeatGrid BEAT = new BeatGrid(96f, 0f, 1f, BeatGrid.SRC_LYRICS);

    final TrackInfo track;
    final LyricLine[] lines;
    private long since = SystemClock.elapsedRealtime();
    private float at = 1.2f;
    private boolean playing = true;

    DemoPlayer(Context c) {
        track = new TrackInfo("Afterglow", "LyricMotion demo", "", (long) (LENGTH * 1000), cover(), "", "pop");
        LyricLine[] l = new LyricLine[0];
        try (InputStream in = c.getAssets().open("demo.lrc")) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
            l = LyricParser.buildLines(LyricParser.parseLrc(new String(bo.toByteArray(), "UTF-8")), LENGTH);
        } catch (Exception ignored) {
            // the stage then shows the idle picture; nothing else depends on the demo
        }
        lines = l;
    }

    float positionSec() {
        float t = playing ? at + (SystemClock.elapsedRealtime() - since) / 1000f : at;
        return t % LENGTH;
    }

    boolean isPlaying() {
        return playing;
    }

    void toggle() {
        at = positionSec();
        since = SystemClock.elapsedRealtime();
        playing = !playing;
    }

    void seek(float sec) {
        at = Math.max(0f, Math.min(LENGTH - 0.1f, sec));
        since = SystemClock.elapsedRealtime();
    }

    /** A low sun over water, drawn here so that no artwork has to be shipped. */
    private static Bitmap cover() {
        int n = 480;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, n, new int[]{0xFF1B1140, 0xFF6A1E6B, 0xFFE8476A, 0xFFFFA45C}, new float[]{0f, 0.42f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawPaint(p);
        p.setShader(new RadialGradient(n * 0.5f, n * 0.60f, n * 0.42f, new int[]{0xCCFFD9A0, 0x00FFD9A0}, null, Shader.TileMode.CLAMP));
        c.drawPaint(p);
        p.setShader(new LinearGradient(0, n * 0.36f, 0, n * 0.84f, 0xFFFFF0C8, 0xFFFF7A5C, Shader.TileMode.CLAMP));
        c.drawCircle(n * 0.5f, n * 0.60f, n * 0.24f, p);
        p.setShader(null);
        for (int i = 0; i < 9; i++) {
            float y = n * (0.66f + i * 0.042f);
            p.setColor(0xFF2A1248);
            c.drawRect(0, y, n, y + n * (0.004f + i * 0.0042f), p);
        }
        return b;
    }
}
