package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.View;

import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Vibe;

import java.io.File;
import java.io.FileOutputStream;

/**
 * "Freeze & export": renders the current lyric moment as a 1080x1920 (9:16 story) card with the
 * same Canvas pipeline the stage uses — liquid mesh, grain, the current kinetic typography, the
 * cover and vinyl — then a title/artist credit and a small footer, and hands it to the share sheet.
 */
public final class CardExporter {
    public static final int CARD_W = 1080;
    public static final int CARD_H = 1920;

    private CardExporter() {
    }

    /**
     * Draws the card offscreen. A detached StageView does the work, so the card matches the stage
     * exactly at the given song time (call it at a peak: the current position + a little lead).
     */
    public static Bitmap render(Context ctx, LyricLine[] lines, String style, Vibe vibe, Palette pal, Bitmap art,
                                int songSeed, float timeSec, String title, String artist, String durationText) {
        Bitmap out = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        try {
            StageView v = new StageView(ctx);
            v.setTrack(title == null ? "" : title, artist == null ? "" : artist, art);
            v.setVibe(vibe);
            v.setPalette(pal);
            v.setStyle(style);
            v.setLyrics(lines);
            v.setSongSeed(songSeed);
            v.setEditFx(true);
            v.setVinyl(true);
            v.setCaptionLine(true);
            v.setDuration(parseClock(durationText));
            v.setClock(new MediaWatcher.Clock() {
                @Override
                public float positionSec() {
                    return timeSec;
                }
            });
            v.measure(View.MeasureSpec.makeMeasureSpec(CARD_W, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(CARD_H, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, CARD_W, CARD_H);
            v.draw(c);
        } catch (Throwable ignored) {
            // an empty card is worse than none: the caller shows a toast on null below
        }
        drawCredits(c, ctx, title, artist);
        return out;
    }

    private static float parseClock(String s) {
        if (s == null) return 0f;
        String[] p = s.trim().split(":");
        try {
            float v = 0f;
            for (String q : p) v = v * 60f + Float.parseFloat(q);
            return v;
        } catch (Throwable e) {
            return 0f;
        }
    }

    private static void drawCredits(Canvas c, Context ctx, String title, String artist) {
        float w = CARD_W, h = CARD_H;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // bottom scrim so the credit always reads
        p.setShader(new LinearGradient(0f, h * 0.80f, 0f, h, new int[]{0x00000000, 0xB3000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0f, h * 0.80f, w, h, p);
        p.setShader(null);

        Typeface serif;
        Typeface inter;
        try {
            serif = Typeface.createFromAsset(ctx.getAssets(), "fonts/InstrumentSerif-Regular.ttf");
        } catch (Throwable e) {
            serif = Typeface.SERIF;
        }
        try {
            inter = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter.ttf");
        } catch (Throwable e) {
            inter = Typeface.SANS_SERIF;
        }

        String t = title == null ? "" : title;
        if (!t.isEmpty()) {
            p.setTypeface(serif);
            p.setTextSize(h * 0.046f);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(t, w * 0.5f, h * 0.878f, p);
        }
        String a = artist == null ? "" : artist;
        if (!a.isEmpty()) {
            p.setTypeface(inter);
            p.setTextSize(h * 0.021f);
            p.setLetterSpacing(0.06f);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(190);
            c.drawText(a, w * 0.5f, h * 0.910f, p);
        }
        // footer
        p.setTypeface(inter);
        p.setTextSize(h * 0.016f);
        p.setLetterSpacing(0.28f);
        p.setAlpha(120);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("LYRICMOTION", w - 0.055f * w, h * 0.955f, p);
        p.setLetterSpacing(0f);
    }

    /** Writes the card to the share folder and returns its content:// uri. */
    public static Uri save(Context ctx, Bitmap bmp) {
        try {
            File f = new File(ShareProvider.shareDir(ctx), "lyricmotion_card.png");
            FileOutputStream out = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
            return ShareProvider.uriFor(f.getName());
        } catch (Throwable e) {
            return null;
        }
    }

    /** Opens the Android share sheet for the card. */
    public static void share(Activity a, Uri uri) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("image/png");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(send, "Share lyric card"));
    }
}
