package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Tr;

/**
 * The first screen. The stage is already running the demo song behind it, so the app explains
 * itself by doing what it does; this only adds one sentence and the one permission it needs.
 */
final class Welcome extends FrameLayout {
    private final Activity a;
    private final Kit k;
    private final Skin s;
    private final ScrollView text;
    private final boolean wide;

    Welcome(Activity act, Skin skin, boolean wide, Rect safe, final Runnable tryIt) {
        super(act);
        a = act;
        s = skin;
        k = new Kit(act, s);
        this.wide = wide;

        LinearLayout col = k.column();
        // the stage runs on under the first part of the text block and fades out there
        final GradientDrawable fade = new GradientDrawable(wide ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Skin.alpha(s.bg, 0f), s.bg});
        col.setPadding(k.dp(24) + safe.left, k.dp(wide ? 24 : 72) + safe.top * (wide ? 1 : 0), k.dp(wide ? 76 : 24), k.dp(20) + safe.bottom);
        TextView head = k.text("Your lyrics,\nalive.", 46, serif(), s.text);
        head.setLineSpacing(0f, 0.9f);
        if (Build.VERSION.SDK_INT >= 28) head.setAccessibilityHeading(true);
        col.addView(head, Kit.wide());
        TextView sub = k.text("Moving type in time with whatever is playing: Spotify, YouTube Music, Poweramp, any player.", 15.5f, s.body(), s.sub);
        sub.setLineSpacing(0f, 1.2f);
        col.addView(sub, k.wide(10));

        Press go = k.button(Press.FILLED, 0, "Connect my music", new Runnable() {
            @Override
            public void run() {
                ask();
            }
        });
        go.labelView().setTextSize(16);
        go.setMinimumHeight(k.dp(56));
        col.addView(go, k.wide(22));
        Press demo = k.button(Press.TONAL, 0, "Try the demo first", tryIt);
        demo.setMinimumHeight(k.dp(52));
        col.addView(demo, k.wide(8));

        TextView why = k.note("Android calls this notification access. It is the only way to learn which song is playing. "
                + "Messages and other notifications are never read, and only the song title and artist are used to look up lyrics.");
        why.setTextColor(s.faint);
        col.addView(why, k.wide(16));
        if (Build.VERSION.SDK_INT >= 33) {
            Press help = k.button(Press.PLAIN, 0, "The switch is greyed out?", new Runnable() {
                @Override
                public void run() {
                    restricted();
                }
            });
            help.pad(4, 0);
            col.addView(help, Kit.wrap());
        }

        ScrollView sv = new ScrollView(act) {
            /** the moving stage is the argument: with large text the words scroll, the stage stays */
            @Override
            protected void onMeasure(int ws, int hs) {
                super.onMeasure(ws, wide ? hs : MeasureSpec.makeMeasureSpec(Math.round(MeasureSpec.getSize(hs) * 0.72f), MeasureSpec.AT_MOST));
            }

            @Override
            protected void onDraw(Canvas c) {
                int f = k.dp(64), w = getWidth(), h = getHeight(), y = getScrollY();
                if (wide) fade.setBounds(w - f, y, w, y + h);
                else fade.setBounds(0, y, w, y + f);
                fade.draw(c);
                solid.setColor(s.bg);
                if (wide) c.drawRect(0, y, w - f, y + h, solid);
                else c.drawRect(0, y + f, w, y + h, solid);
            }
        };
        sv.setWillNotDraw(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(wide);
        if (wide) col.setGravity(Gravity.CENTER_VERTICAL);
        sv.addView(col);
        text = sv;
        int w = act.getResources().getDisplayMetrics().widthPixels;
        LayoutParams lp = new LayoutParams(wide ? Math.min(w / 2 + k.dp(40), k.dp(480)) : w, wide ? LayoutParams.MATCH_PARENT : LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | (wide ? Gravity.START : Gravity.CENTER_HORIZONTAL));
        addView(sv, lp);
    }

    private final Paint solid = new Paint();

    void whenPlaced(final Runnable r) {
        text.addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int rr, int b, int ol, int ot, int or, int ob) {
                if (rr - l != or - ol || b - t != ob - ot) post(r);
            }
        });
    }

    /** How much of the screen the text needs for itself, in px, along the long side. */
    int taken() {
        return Math.max(0, (wide ? text.getWidth() : text.getHeight()) - k.dp(64));
    }

    private Typeface serif() {
        try {
            return Typeface.createFromAsset(a.getAssets(), "fonts/InstrumentSerif-Regular.ttf");
        } catch (RuntimeException e) {
            return Typeface.SERIF;
        }
    }

    private void ask() {
        if (Build.VERSION.SDK_INT >= 30 && open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(a, NowPlayingListener.class).flattenToString()))) return;
        if (open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) || open(new Intent(Settings.ACTION_SETTINGS))) return;
        Toast.makeText(a, Tr.t("Open Settings, then Apps, Special access, Notification access"), Toast.LENGTH_LONG).show();
    }

    private boolean open(Intent i) {
        try {
            a.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Android 13 and later lock this switch for apps installed from outside a store. */
    private void restricted() {
        new Sheet(k, "When the switch is greyed out", "Android locks it for apps that were not installed from a store. To unlock it once:\n\n"
                + "1.  Tap \u201CConnect my music\u201D and try the switch. Android then says it is a restricted setting.\n"
                + "2.  Open the app info page below.\n"
                + "3.  Tap the three dots at the top right, then \u201CAllow restricted settings\u201D.\n"
                + "4.  Come back here and connect again.")
                .button(Press.PLAIN, "Close", null)
                .button(Press.FILLED, "Open app info", new Runnable() {
                    @Override
                    public void run() {
                        open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
                    }
                }).show();
    }

    /** Touches beside the text go to the stage, which is worth playing with. */
    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        return false;
    }
}
