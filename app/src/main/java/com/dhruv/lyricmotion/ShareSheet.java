package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.net.Uri;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Tr;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

/** "Share this moment": a video or a picture, with the exact thing that will be exported playing in the sheet. */
final class ShareSheet {
    private static final int[][] SIZES = {{720, 1280}, {1080, 1080}, {1280, 720}};
    private static final float[] LENGTHS = {8f, 15f, 30f};

    private final Activity a;
    private final Kit k;
    private final ClipMaker.Moment m;
    private final float duration;
    private final int previewH;
    private final Sheet sheet;
    private final FrameLayout preview;
    private StageView stage;
    private final TextView lineText, note;
    private final LinearLayout videoOnly, from;
    private final Press go, prev, next;
    private boolean video = true, poster, closed;
    private int line, shape;
    private long began;
    private volatile boolean cancel;
    private Thread worker;

    static void open(Activity a, Skin skin, ClipMaker.Moment m, float now, float duration) {
        new ShareSheet(a, skin, m, now, duration).sheet.show();
    }

    private ShareSheet(Activity act, Skin skin, ClipMaker.Moment moment, float now, float songLength) {
        a = act;
        k = new Kit(act, skin);
        m = moment;
        duration = songLength;
        for (int i = 0; i < m.lines.length; i++) if (m.lines[i].start <= now + 0.2f) line = i;
        sheet = new Sheet(k, "Share this moment", null);
        from = k.rowBox();
        videoOnly = k.column();

        sheet.body.addView(k.segments(new String[]{"Video", "Picture", "Whole song"}, null, 0, new Kit.Pick() {
            @Override
            public void at(int i) {
                video = i == 0;
                poster = i == 2;
                from.setVisibility(poster ? View.GONE : View.VISIBLE);
                videoOnly.setVisibility(video ? View.VISIBLE : View.GONE);
                restart();
            }
        }), Kit.wide());

        previewH = Math.min(k.dp(248), Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.29f));
        preview = new FrameLayout(a);
        LinearLayout.LayoutParams pl = k.wide(14);
        pl.height = previewH;
        sheet.body.addView(preview, pl);

        from.setGravity(Gravity.CENTER_VERTICAL);
        prev = k.iconButton(R.drawable.ic_prev, "Start one line earlier", new Runnable() {
            @Override
            public void run() {
                move(-1);
            }
        });
        next = k.iconButton(R.drawable.ic_next, "Start one line later", new Runnable() {
            @Override
            public void run() {
                move(1);
            }
        });
        lineText = k.text("", 15, k.s.title(), k.s.text);
        lineText.setGravity(Gravity.CENTER);
        lineText.setMaxLines(2);
        lineText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        from.addView(prev, Kit.wrap());
        from.addView(lineText, Kit.fill(1f));
        from.addView(next, Kit.wrap());
        sheet.body.addView(from, k.wide(8));

        sheet.body.addView(k.segments(new String[]{"Tall", "Square", "Wide"}, null, 0, new Kit.Pick() {
            @Override
            public void at(int i) {
                shape = i;
                restart();
            }
        }), k.wide(8));

        videoOnly.addView(k.segments(new String[]{"8 s", "15 s", "30 s"}, null, 1, new Kit.Pick() {
            @Override
            public void at(int i) {
                m.length = LENGTHS[i];
                restart();
            }
        }), k.wide(8));
        sheet.body.addView(videoOnly, Kit.wide());
        Kit.Group g = k.group();
        g.row(k.toggle("Song and app name", "Small, at the top", true, new Kit.Turn() {
            @Override
            public void to(boolean on) {
                m.credits = on;
                restart();
            }
        }));
        sheet.body.addView(g, k.wide(10));
        note = k.note("");
        sheet.body.addView(note, k.wide(10));

        go = k.button(Press.FILLED, R.drawable.ic_share, "Make the video", new Runnable() {
            @Override
            public void run() {
                press();
            }
        });
        sheet.foot(go);
        sheet.dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                closed = true;
                cancel = true;
                if (stage != null) stage.stop();
            }
        });
        restart();
    }

    private void move(int d) {
        int n = line + d;
        // blank lines are breaks in the singing: nothing to start on
        while (n >= 0 && n < m.lines.length && m.lines[n].text.trim().isEmpty()) n += d;
        if (n < 0 || n >= m.lines.length) return;
        line = n;
        restart();
    }

    /** Builds the preview again for the chosen moment; it plays the clip in a loop. */
    private void restart() {
        if (closed) return;
        LyricLine l = m.lines[line];
        m.from = Math.max(0f, l.start - 0.35f);
        if (duration > 0f) m.from = Math.max(0f, Math.min(m.from, duration - 2f));
        m.w = SIZES[shape][0];
        m.h = SIZES[shape][1];
        lineText.setText("“" + l.text.trim() + "”");
        prev.setEnabled(line > 0);
        next.setEnabled(line < m.lines.length - 1);
        if (worker == null) go.label(video ? "Make the video" : "Share the picture", 14);
        note.setText(Tr.t(poster ? "Every line on one page. Lines that come back are in colour." : video
                ? "The video has no sound: add the song from the library in Reels, Shorts or TikTok, so it is credited there."
                : "Shows the line fully on the stage."));

        if (stage != null) stage.stop();
        preview.removeAllViews();
        if (poster) {
            stage = null;
            android.widget.ImageView v = new android.widget.ImageView(a);
            v.setImageBitmap(SongPoster.draw(a, m));
            preview.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }
        stage = ClipMaker.stage(a, m);
        final float still = stillAt();
        began = SystemClock.uptimeMillis();
        stage.setClock(new MediaWatcher.Clock() {
            @Override
            public float positionSec() {
                if (!video) return still;
                float t = (SystemClock.uptimeMillis() - began) / 1000f;
                return m.from + t % (m.length + 0.4f);
            }
        });
        // drawn at the size of the export and scaled down, so line breaks and sizes are the real ones
        final int ph = previewH, pw = Math.min(k.dp(440), Math.round(ph * m.w / (float) m.h));
        float s = Math.min(pw / (float) m.w, ph / (float) m.h);
        FrameLayout frame = new FrameLayout(a);
        frame.setClipToOutline(true);
        final float r = k.s.px(16);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });
        stage.setPivotX(0f);
        stage.setPivotY(0f);
        stage.setScaleX(s);
        stage.setScaleY(s);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // the parent is small on purpose; an unbounded holder lets the stage keep its real size
        FrameLayout holder = new FrameLayout(a) {
            @Override
            protected void measureChildWithMargins(View c, int ws, int wu, int hs, int hu) {
                c.measure(MeasureSpec.makeMeasureSpec(m.w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.h, MeasureSpec.EXACTLY));
            }

            @Override
            public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                return true;        // taps belong to the sheet, not to the small stage
            }
        };
        holder.addView(stage, new FrameLayout.LayoutParams(m.w, m.h));
        frame.addView(holder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview.addView(frame, new FrameLayout.LayoutParams(Math.round(m.w * s), Math.round(m.h * s), Gravity.CENTER));
        stage.start();
    }

    /** the moment the last word of the line has landed */
    private float stillAt() {
        LyricLine l = m.lines[line];
        float t = l.words.length > 0 ? l.words[l.words.length - 1].start + 0.35f : l.start + 1f;
        return Math.max(l.start, Math.min(t, l.end - 0.05f)) - StageView.LEAD;
    }

    private void press() {
        if (worker != null) {       // it says "Stop" while it works
            cancel = true;
            return;
        }
        if (stage != null) stage.stop();
        cancel = false;
        final boolean asVideo = video, whole = poster;
        final ClipMaker.Moment m = this.m.copy();       // the sheet stays usable while this is written
        final StageView own = ClipMaker.stage(a, m);
        final float still = stillAt();
        go.label(Tr.f("Stop · %s%%", 0), 14);
        a.getWindow().getDecorView().setKeepScreenOn(true);
        worker = new Thread("clip") {
            @Override
            public void run() {
                String failed = null;
                Uri out = null;
                boolean stored = false;
                try {
                    if (asVideo) {
                        File f = new File(ShareProvider.shareDir(a), "lyricmotion.mp4");
                        ClipMaker.write(a, m, own, f, new ClipEncoder.Progress() {
                            int shown = -1;

                            @Override
                            public boolean at(int frame, int frames) {
                                final int p = frame * 100 / frames;
                                if (p != shown) {
                                    shown = p;
                                    a.runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (!closed && worker != null) go.label(Tr.f("Stop · %s%%", p), 14);
                                        }
                                    });
                                }
                                return !cancel;
                            }
                        });
                        stored = ClipMaker.keep(a, f, name()) != null;
                        out = ShareProvider.uriFor(f.getName());
                    } else {
                        Bitmap b = whole ? SongPoster.draw(a, m) : ClipMaker.picture(a, m, own, still);
                        out = ClipMaker.save(a, b);
                    }
                } catch (ClipEncoder.Stopped e) {
                    failed = "";
                } catch (IOException | RuntimeException e) {
                    android.util.Log.w("LyricMotion", "export failed", e);
                    failed = asVideo ? Tr.f("This phone could not write the video: %s", e.getMessage()) : "Could not save the picture";
                } catch (OutOfMemoryError e) {
                    failed = "Not enough memory. Try the shorter clip";
                }
                final String problem = failed;
                final Uri uri = out;
                final boolean kept = stored;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        finished(problem, uri, asVideo, kept);
                    }
                });
            }
        };
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    private void finished(String problem, Uri uri, boolean asVideo, boolean kept) {
        worker = null;
        a.getWindow().getDecorView().setKeepScreenOn(false);
        if (closed || a.isFinishing()) return;
        if (problem != null) {
            restart();
            if (!problem.isEmpty()) note.setText(Tr.t(problem));
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND).setType(asVideo ? "video/mp4" : "image/png")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri("", uri));
        a.startActivity(Intent.createChooser(send, Tr.t(asVideo ? "Share the video" : "Share the picture")));
        restart();
        if (kept) note.setText(Tr.t("Saved to the gallery, in Movies/LyricMotion."));
    }

    private String name() {
        String s = (m.title + " " + m.artist).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "-").replaceAll("^-|-$", "");
        return "lyricmotion-" + (s.length() > 60 ? s.substring(0, 60) : s) + "-" + Math.round(m.from) + "s.mp4";
    }
}
