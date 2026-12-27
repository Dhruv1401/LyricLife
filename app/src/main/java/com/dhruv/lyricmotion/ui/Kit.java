package com.dhruv.lyricmotion.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Builds the app's rows, cards and groups from a Skin, so every screen is made of the same parts. */
public final class Kit {
    public final Context c;
    public final Skin s;

    public interface Pick {
        void at(int index);
    }

    public interface Turn {
        void to(boolean on);
    }

    public Kit(Context c, Skin s) {
        this.c = c;
        this.s = s;
    }

    public int dp(float v) {
        return s.dp(v);
    }

    // ------------------------------------------------------------------ text

    public TextView text(String t, float sp, Typeface face, int color) {
        TextView v = new TextView(c);
        v.setText(Tr.t(t));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTypeface(face);
        v.setTextColor(color);
        return v;
    }

    public TextView oneLine(TextView v) {
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    public TextView heading(String t) {
        TextView v = s.expressive ? text(t, 15, s.face(680), s.text) : text(t, 13, s.face(600), s.text);
        v.setPadding(dp(4), dp(24), dp(4), dp(8));
        if (android.os.Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    public TextView note(String t) {
        TextView v = text(t, 12.5f, s.body(), s.sub);
        v.setLineSpacing(0f, 1.18f);
        return v;
    }

    // ------------------------------------------------------------------ layout

    public LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public LinearLayout rowBox() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams fill(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    public LinearLayout.LayoutParams wide(float topDp) {
        LinearLayout.LayoutParams lp = wide();
        lp.topMargin = dp(topDp);
        return lp;
    }

    /**
     * A group of rows. Expressive: each row is its own tile, big corners outside and small ones
     * between, like Material's segmented lists. Studio: one card with hairlines.
     */
    public final class Group extends LinearLayout {
        Group() {
            super(c);
            setOrientation(VERTICAL);
            if (!s.expressive) {
                setBackground(new Shape(s.card, s.px(s.cardR)).stroke(s.line, Math.max(1f, s.px(0.75f))));
                setClipToOutline(true);
            }
        }

        public Group row(View v) {
            LayoutParams lp = wide();
            if (getChildCount() > 0) {
                if (s.expressive) lp.topMargin = dp(3);
                else {
                    View line = new View(c);
                    line.setBackgroundColor(s.line);
                    LayoutParams ll = new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f)));
                    ll.leftMargin = dp(16);
                    addView(line, ll);
                }
            }
            addView(v, lp);
            if (s.expressive) shapeRows();
            return this;
        }

        private void shapeRows() {
            int n = getChildCount();
            float big = s.px(s.cardR), small = s.px(s.innerR);
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                float t = i == 0 ? big : small, b = i == n - 1 ? big : small;
                Shape sh = new Shape(s.card, 0f).corners(t, t, b, b);
                Shape mask = new Shape(0xFFFFFFFF, 0f).corners(t, t, b, b);
                v.setBackground(v.isClickable() ? new RippleDrawable(ripple(), sh, mask) : sh);
            }
        }
    }

    public Group group() {
        return new Group();
    }

    private ColorStateList ripple() {
        return ColorStateList.valueOf(Skin.alpha(s.text, 0.12f));
    }

    private LinearLayout rowBase() {
        LinearLayout r = rowBox();
        r.setMinimumHeight(dp(s.expressive ? 64 : 58));
        r.setPadding(dp(16), dp(10), dp(16), dp(10));
        return r;
    }

    private void clickable(View v, final Runnable r) {
        v.setClickable(true);
        v.setFocusable(true);
        if (!s.expressive) v.setBackground(new RippleDrawable(ripple(), null, new Shape(0xFFFFFFFF, 0f)));
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                x.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                r.run();
            }
        });
    }

    public LinearLayout texts(String title, String note) {
        LinearLayout t = column();
        t.addView(text(title, 15, s.face(s.expressive ? 580 : 520), s.text));
        if (note != null && !note.isEmpty()) {
            TextView n = note(note);
            n.setPadding(0, dp(2), 0, 0);
            t.addView(n);
        }
        return t;
    }

    /** A switch where the whole row is the target and TalkBack hears "title, switch, on". */
    public View toggle(final String title, String note, boolean on, final Turn t) {
        final Flip f = new Flip(s, c, on);
        LinearLayout r = new LinearLayout(c) {
            @Override
            public CharSequence getAccessibilityClassName() {
                return Switch.class.getName();
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setCheckable(true);
                info.setChecked(f.isOn());
            }
        };
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(s.expressive ? 64 : 58));
        r.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams lp = fill(1f);
        lp.rightMargin = dp(16);
        r.addView(texts(title, note), lp);
        r.addView(f);
        r.setTag(f);
        clickable(r, new Runnable() {
            @Override
            public void run() {
                f.set(!f.isOn(), true);
                t.to(f.isOn());
            }
        });
        return r;
    }

    /** A row that opens something. trailing may be null. */
    public LinearLayout action(int icon, String title, String note, View trailing, Runnable r) {
        LinearLayout row = rowBase();
        if (icon != 0) {
            if (s.expressive) {
                Icon ic = new Icon(c, icon, dp(22), s.onSoft);
                ic.setBackground(new Shape(s.soft, s.px(14)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
                lp.rightMargin = dp(14);
                row.addView(ic, lp);
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(22), dp(22));
                lp.rightMargin = dp(14);
                row.addView(new Icon(c, icon, dp(20), s.sub), lp);
            }
        }
        row.addView(texts(title, note), fill(1f));
        if (trailing != null) {
            LinearLayout.LayoutParams lp = wrap();
            lp.leftMargin = dp(12);
            row.addView(trailing, lp);
        }
        if (r != null) clickable(row, r);
        return row;
    }

    /** Name, live value and slider. Tapping the value puts the default back. */
    public View slider(final String label, String note, float min, float max, final float def, float value,
                       final Format fmt, final Dial.OnMove move) {
        LinearLayout box = column();
        box.setPadding(dp(16), dp(12), dp(16), dp(4));
        LinearLayout head = rowBox();
        head.addView(texts(label, note), fill(1f));
        final TextView val = text(fmt.of(value), 13, s.face(600), s.accent);
        val.setFontFeatureSettings("tnum");
        val.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        val.setMinWidth(dp(56));
        val.setMinHeight(dp(40));
        val.setPadding(dp(8), 0, 0, 0);
        head.addView(val);
        box.addView(head);
        final Dial[] d = new Dial[1];
        d[0] = new Dial(s, c, min, max, def, value, new Dial.OnMove() {
            @Override
            public void at(float v, boolean done) {
                val.setText(fmt.of(v));
                tint(val, v, def);
                move.at(v, done);
            }
        });
        d[0].setContentDescription(Tr.t(label));
        tint(val, value, def);
        val.setClickable(true);
        val.setContentDescription(Tr.f("Reset %s", Tr.t(label)));
        val.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                d[0].set(def);
                val.setText(fmt.of(def));
                tint(val, def, def);
                move.at(def, true);
            }
        });
        box.addView(d[0], wide());
        return box;
    }

    private void tint(TextView v, float x, float def) {
        v.setTextColor(Math.abs(x - def) < 1e-3f ? s.sub : s.accent);
    }

    public interface Format {
        String of(float v);
    }

    public static final Format PERCENT = new Format() {
        @Override
        public String of(float v) {
            return Math.round(v * 100f) + "%";
        }
    };

    // ------------------------------------------------------------------ choices

    /** Buttons that belong together; the chosen one opens into a pill (Expressive) or fills (Studio). */
    public LinearLayout segments(String[] labels, int[] icons, int selected, final Pick pick) {
        final LinearLayout g = rowBox();
        final Press[] all = new Press[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Press b = new Press(s, c, Press.TONAL);
            if (icons != null) b.icon(icons[i], 18);
            b.label(labels[i], 13).pad(8, 0);
            float out = s.expressive ? 24f : s.buttonR, in = s.expressive ? s.innerR : 3f;
            boolean first = i == 0, last = i == labels.length - 1;
            b.corners(first ? out : in, last ? out : in, last ? out : in, first ? out : in);
            if (s.expressive) b.roundWhenOn(24f);
            b.on(i == selected, false);
            b.tap(new Runnable() {
                @Override
                public void run() {
                    for (int k = 0; k < all.length; k++) all[k].on(k == idx, true);
                    pick.at(idx);
                }
            });
            LinearLayout.LayoutParams lp = fill(1f);
            if (i > 0) lp.leftMargin = dp(s.expressive ? 3 : 2);
            g.addView(b, lp);
            all[i] = b;
        }
        return g;
    }

    /** Chips that wrap, so no option hides off the side of the screen. */
    public Flow chips(String[] labels, int selected, final Pick pick) {
        final Flow f = new Flow(c, dp(8), dp(4));
        final Press[] all = new Press[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Press b = chip(labels[i]).on(i == selected, false);
            b.tap(new Runnable() {
                @Override
                public void run() {
                    for (int k = 0; k < all.length; k++) all[k].on(k == idx, true);
                    pick.at(idx);
                }
            });
            all[i] = b;
            f.addView(b);
        }
        return f;
    }

    public Press chip(String label) {
        Press b = new Press(s, c, Press.TONAL).label(label, 13.5f).pad(15, 0);
        b.corners(s.chipR, s.chipR, s.chipR, s.chipR);
        b.setMinimumHeight(dp(44));
        return b;
    }

    public Press button(int kind, int icon, String label, Runnable r) {
        Press b = new Press(s, c, kind);
        if (icon != 0) b.icon(icon, 20);
        return b.label(label, 14).pad(18, 0).tap(r);
    }

    public Press iconButton(int icon, String name, Runnable r) {
        Press b = new Press(s, c, Press.PLAIN).icon(icon, 22).named(name).tap(r);
        b.corners(24, 24, 24, 24);
        b.setMinimumWidth(dp(48));
        return b;
    }

    /** Lays children left to right and wraps. */
    public static final class Flow extends ViewGroup {
        private final int gapX, gapY;

        public Flow(Context c, int gapX, int gapY) {
            super(c);
            this.gapX = gapX;
            this.gapY = gapY;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws) - getPaddingLeft() - getPaddingRight(), x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + v.getMeasuredWidth() > w) {
                    x = 0;
                    y += line + gapY;
                    line = 0;
                }
                x += v.getMeasuredWidth() + gapX;
                line = Math.max(line, v.getMeasuredHeight());
            }
            setMeasuredDimension(MeasureSpec.getSize(ws), y + line + getPaddingTop() + getPaddingBottom());
        }

        @Override
        protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int w = r - l - getPaddingRight(), x = getPaddingLeft(), y = getPaddingTop(), line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int vw = v.getMeasuredWidth(), vh = v.getMeasuredHeight();
                if (x > getPaddingLeft() && x + vw > w) {
                    x = getPaddingLeft();
                    y += line + gapY;
                    line = 0;
                }
                v.layout(x, y, x + vw, y + vh);
                x += vw + gapX;
                line = Math.max(line, vh);
            }
        }
    }

    /** Equal columns; every row is as tall as its tallest cell. */
    public static final class Grid extends ViewGroup {
        private final int cols, gapX, gapY;

        public Grid(Context c, int cols, int gapX, int gapY) {
            super(c);
            this.cols = cols;
            this.gapX = gapX;
            this.gapY = gapY;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), cell = (w - gapX * (cols - 1)) / cols, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                if (i % cols == 0 && i > 0) {
                    y += line + gapY;
                    line = 0;
                }
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                line = Math.max(line, v.getMeasuredHeight());
            }
            setMeasuredDimension(w, y + line);
        }

        @Override
        protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int cell = (r - l - gapX * (cols - 1)) / cols, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                if (i % cols == 0 && i > 0) {
                    y += line + gapY;
                    line = 0;
                }
                View v = getChildAt(i);
                int x = (i % cols) * (cell + gapX);
                v.layout(x, y, x + cell, y + v.getMeasuredHeight());
                line = Math.max(line, v.getMeasuredHeight());
            }
        }
    }
}
