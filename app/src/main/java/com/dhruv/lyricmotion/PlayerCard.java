package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.ui.CoverView;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.PlayKey;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.SeekWave;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Spring;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.List;

/**
 * The player on the stage: a small pill with the cover, the song and one play key, whose surface
 * is underlined as the song goes by. Tapping it (or swiping up) opens the full card: a seekable wave,
 * skip keys, lyric search, sharing and the looks to flick through. The pill and the card are one
 * surface that grows, not two views that swap.
 */
final class PlayerCard extends FrameLayout {
    interface Host {
        void play();

        void skip(int dir);

        void seek(float fraction);

        void openDeck(int tab);

        void share();

        void useLook(Look l);

        /** something was touched: restart the hide timer */
        void busy(boolean expanded);
    }

    static final int PILL = 64;

    private final Kit k;
    private final Skin s;
    private final Host host;
    private final LinearLayout pill, full;
    private final CoverView pillArt, fullArt;
    private final TextView pillTitle, pillArtist, fullTitle, fullArtist, now, left;
    private final PlayKey pillKey, fullKey;
    private final SeekWave wave;
    private final LinearLayout looks;
    private final Spring open;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private final int slop;
    private float at, frac, downX, downY;
    private boolean expanded, dragging;
    private float duration;

    PlayerCard(Context c, Skin skin, Host h) {
        super(c);
        s = skin;
        k = new Kit(c, s);
        host = h;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setWillNotDraw(false);

        // ---- the pill
        pill = k.rowBox();
        pill.setPadding(k.dp(10), 0, k.dp(8), 0);
        pillArt = new CoverView(s, c, s.expressive ? 14 : 9);
        pill.addView(pillArt, new LinearLayout.LayoutParams(k.dp(44), k.dp(44)));
        LinearLayout t = k.column();
        pillTitle = k.oneLine(k.text("", 14.5f, s.face(s.expressive ? 640 : 580), s.text));
        pillArtist = k.oneLine(k.text("", 12.5f, s.body(), s.sub));
        t.addView(pillTitle);
        t.addView(pillArtist, k.wide(1));
        LinearLayout.LayoutParams tl = Kit.fill(1f);
        tl.leftMargin = k.dp(12);
        tl.rightMargin = k.dp(8);
        pill.addView(t, tl);
        pillKey = new PlayKey(s, c, 44, false);
        pill.addView(pillKey);
        pill.addView(k.iconButton(R.drawable.ic_tune, "Looks and settings", new Runnable() {
            @Override
            public void run() {
                host.openDeck(-1);
            }
        }), new LinearLayout.LayoutParams(k.dp(48), k.dp(48)));
        pill.setContentDescription(Tr.t("Player. Open controls"));
        pill.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                expand(true);
            }
        });

        // ---- the card
        full = k.column();
        full.setPadding(k.dp(16), k.dp(16), k.dp(16), k.dp(12));
        LinearLayout head = k.rowBox();
        fullArt = new CoverView(s, c, s.expressive ? 20 : 10);
        head.addView(fullArt, new LinearLayout.LayoutParams(k.dp(64), k.dp(64)));
        LinearLayout ft = k.column();
        fullTitle = k.text("", 18, s.title(), s.text);
        fullTitle.setMaxLines(2);
        fullTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        fullArtist = k.oneLine(k.text("", 13.5f, s.body(), s.sub));
        ft.addView(fullTitle);
        ft.addView(fullArtist, k.wide(2));
        LinearLayout.LayoutParams fl = Kit.fill(1f);
        fl.leftMargin = k.dp(14);
        head.addView(ft, fl);
        full.addView(head, Kit.wide());

        wave = new SeekWave(s, c);
        full.addView(wave, k.wide(10));
        LinearLayout times = k.rowBox();
        now = k.text("0:00", 12, s.face(520), s.sub);
        left = k.text("", 12, s.face(520), s.sub);
        now.setFontFeatureSettings("tnum");
        left.setFontFeatureSettings("tnum");
        times.addView(now, Kit.fill(1f));
        times.addView(left);
        times.setPadding(k.dp(6), 0, k.dp(6), 0);
        full.addView(times, Kit.wide());

        LinearLayout keys = k.rowBox();
        keys.setPadding(0, k.dp(6), 0, k.dp(10));
        fullKey = new PlayKey(s, c, 64, true);
        keys.addView(key(R.drawable.ic_lyrics, "Find lyrics", new Runnable() {
            @Override
            public void run() {
                host.openDeck(Deck.SONG);
            }
        }));
        keys.addView(gap());
        keys.addView(key(R.drawable.ic_prev, "Previous song", new Runnable() {
            @Override
            public void run() {
                host.skip(-1);
            }
        }));
        LinearLayout.LayoutParams kl = Kit.wrap();
        kl.leftMargin = kl.rightMargin = k.dp(14);
        keys.addView(fullKey, kl);
        keys.addView(key(R.drawable.ic_next, "Next song", new Runnable() {
            @Override
            public void run() {
                host.skip(1);
            }
        }));
        keys.addView(gap());
        keys.addView(key(R.drawable.ic_share, "Share this moment", new Runnable() {
            @Override
            public void run() {
                host.share();
            }
        }));
        full.addView(keys, Kit.wide());

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(k.dp(24));
        looks = k.rowBox();
        hs.addView(looks);
        full.addView(hs, Kit.wide());

        addView(full, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP));
        addView(pill, new LayoutParams(LayoutParams.MATCH_PARENT, k.dp(PILL), Gravity.TOP));

        OnClickListener play = new OnClickListener() {
            @Override
            public void onClick(View v) {
                host.play();
            }
        };
        pillKey.setOnClickListener(play);
        fullKey.setOnClickListener(play);
        wave.listener(new SeekWave.Seek() {
            @Override
            public void to(float f) {
                host.seek(f);
            }

            @Override
            public void preview(float f) {
                aiming = f >= 0f;
                if (f >= 0f && duration > 0f) now.setText(time(f * duration));
                host.busy(true);
            }
        });
        open = new Spring(0f, s.expressive ? new float[]{480f, 0.86f} : Spring.NORMAL, new Spring.Sink() {
            @Override
            public void at(float v) {
                at = v;
                place();
            }
        });
        place();
    }

    private Press key(int icon, String name, Runnable run) {
        Press b = k.iconButton(icon, name, run);
        b.setLayoutParams(new LinearLayout.LayoutParams(k.dp(48), k.dp(48)));
        return b;
    }

    private View gap() {
        View v = new View(getContext());
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    // ------------------------------------------------------------------ content

    void song(String title, String artist, Bitmap art) {
        pillTitle.setText(title);
        pillArtist.setText(artist);
        pillArtist.setVisibility(artist.isEmpty() ? GONE : VISIBLE);
        fullTitle.setText(title);
        fullArtist.setText(artist);
        pillArt.set(art);
        fullArt.set(art);
    }

    void playing(boolean on, boolean animate) {
        pillKey.setPlaying(on, animate);
        fullKey.setPlaying(on, animate);
        wave.setPlaying(on);
    }

    private boolean aiming;

    void position(float sec, float dur, boolean seekable) {
        duration = dur;
        float f = dur > 0f ? Math.max(0f, Math.min(1f, sec / dur)) : 0f;
        wave.set(f);
        wave.setSeekable(seekable && dur > 0f);
        if (Math.abs(f - frac) * getWidth() > 0.5f && at < 0.98f) invalidate();
        frac = f;
        String a = time(sec), b = dur > 0f ? time(dur) : "";
        if (!aiming && !a.contentEquals(now.getText())) now.setText(a);
        if (!b.contentEquals(left.getText())) left.setText(b);
    }

    private static String time(float sec) {
        int t = Math.max(0, (int) sec);
        return (t / 60) + ":" + (t % 60 < 10 ? "0" : "") + (t % 60);
    }

    /** The looks to flick through; the one in use is filled. */
    void looks(List<Look> all, Look current) {
        looks.removeAllViews();
        for (final Look l : all) {
            Press b = k.chip(l.name).on(l.sameAs(current), false);
            b.tap(new Runnable() {
                @Override
                public void run() {
                    host.useLook(l);
                    host.busy(true);
                }
            });
            LinearLayout.LayoutParams lp = Kit.wrap();
            if (looks.getChildCount() > 0) lp.leftMargin = k.dp(6);
            looks.addView(b, lp);
        }
    }

    void markLook(List<Look> all, Look current) {
        for (int i = 0; i < looks.getChildCount() && i < all.size(); i++) {
            ((Press) looks.getChildAt(i)).on(all.get(i).sameAs(current), true);
        }
    }

    // ------------------------------------------------------------------ growing

    void expand(boolean on) {
        if (expanded != on) {
            expanded = on;
            open.to(on ? 1f : 0f);
        }
        host.busy(on);
    }

    void snap(boolean on) {
        expanded = on;
        open.snap(on ? 1f : 0f);
    }

    boolean isExpanded() {
        return expanded;
    }

    private float cardTop() {
        float h = getHeight(), small = k.dp(PILL);
        return h - (small + (h - small) * at);
    }

    private void place() {
        if (pill == null) return;
        float y = cardTop(), a = Math.max(0f, Math.min(1f, at));
        pill.setTranslationY(y);
        full.setTranslationY(y);
        pill.setAlpha(Math.max(0f, 1f - a * 2.5f));
        full.setAlpha(Math.max(0f, (a - 0.25f) / 0.75f));
        pill.setVisibility(a > 0.45f ? INVISIBLE : VISIBLE);
        full.setVisibility(a < 0.05f ? INVISIBLE : VISIBLE);
        invalidate();
    }

    @Override
    protected void onLayout(boolean ch, int l, int t, int rr, int b) {
        super.onLayout(ch, l, t, rr, b);
        place();
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        float h = getHeight(), w = getWidth(), a = Math.max(0f, Math.min(1f, at));
        float rad = s.expressive ? s.px(32) : s.px(18);
        r.set(0f, Math.max(0f, cardTop()), w, h);
        clip.rewind();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Skin.alpha(s.card, 0.94f));
        c.drawRoundRect(r, rad, rad, p);
        int save = c.save();
        c.clipPath(clip);
        if (a < 0.98f && frac > 0f) {
            // the lower edge of the pill is the progress bar
            p.setColor(Skin.alpha(s.accent, 1f - a));
            c.drawRect(0f, h - s.px(3f), w * frac, h, p);
        }
        super.dispatchDraw(c);
        c.restoreToCount(save);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, s.px(0.75f)));
        p.setColor(Skin.alpha(s.text, 0.10f));
        c.drawRoundRect(r, rad, rad, p);
    }

    // ---- swipe up opens, swipe down closes; touches above the card belong to the stage

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (e.getY() < cardTop()) return false;
            host.busy(expanded);
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
        } else if (a == MotionEvent.ACTION_MOVE) {
            float dy = e.getY() - downY;
            if (Math.abs(dy) > slop * 1.5f && Math.abs(dy) > 1.4f * Math.abs(e.getX() - downX)) {
                dragging = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && dragging) expand(e.getY() < downY);
        return true;
    }

    /** Width it wants: full width on a phone held upright, a centred card when there is room. */
    static int widthFor(Kit k, int parent) {
        return Math.min(parent - 2 * k.dp(12), k.dp(460));
    }
}
