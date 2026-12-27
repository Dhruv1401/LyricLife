package com.dhruv.lyricmotion.ui;

import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.Palette;

/**
 * Every button, chip and tab in the app. It has a real pressed state (the corners tighten, or in
 * Studio the button gives a little), a real selected state, a ripple, a haptic tick, a 48 dp
 * target and a name for TalkBack. One class, so they all behave the same.
 */
public final class Press extends LinearLayout {
    public static final int FILLED = 0, TONAL = 1, SOFT = 2, PLAIN = 3;

    private final Skin s;
    private final Shape shape;
    private final Spring morph, tone;
    private Icon icon;
    private TextView label;
    private int kind;
    private boolean on;
    private boolean toggle;
    private float pressed, chosen;
    // resting corners (dp -> px), so a button can sit inside a connected group
    private float tl, tr, br, bl;
    private float roundWhenOn = -1f;

    public Press(Skin skin, android.content.Context c, int kind) {
        super(c);
        s = skin;
        this.kind = kind;
        setGravity(Gravity.CENTER);
        setClickable(true);
        setFocusable(true);
        setMinimumHeight(s.dp(48));
        shape = new Shape(0, 0f);
        corners(s.buttonR, s.buttonR, s.buttonR, s.buttonR);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Skin.alpha(s.text, 0.14f)), shape, new Shape(0xFFFFFFFF, s.px(s.buttonR))));
        morph = new Spring(0f, s.expressive ? Spring.FAST : Spring.FADE, new Spring.Sink() {
            @Override
            public void at(float v) {
                pressed = v;
                apply();
            }
        });
        tone = new Spring(0f, s.expressive ? Spring.NORMAL : Spring.FADE, new Spring.Sink() {
            @Override
            public void at(float v) {
                chosen = v;
                apply();
            }
        });
        apply();
    }

    public Press corners(float tl, float tr, float br, float bl) {
        this.tl = s.px(tl);
        this.tr = s.px(tr);
        this.br = s.px(br);
        this.bl = s.px(bl);
        apply();
        return this;
    }

    /** In a connected group the selected button opens into a full pill. */
    public Press roundWhenOn(float dp) {
        roundWhenOn = s.px(dp);
        return this;
    }

    public Press icon(int res, float sizeDp) {
        icon = new Icon(getContext(), res, s.dp(sizeDp), s.text);
        addView(icon, 0, new LayoutParams(s.dp(sizeDp), s.dp(sizeDp)));
        apply();
        return this;
    }

    public Press label(String text, float sp) {
        if (label == null) {
            label = new TextView(getContext());
            label.setTypeface(s.label());
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setIncludeFontPadding(false);
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (icon != null && getOrientation() == HORIZONTAL) lp.leftMargin = s.dp(8);
            addView(label, lp);
        }
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        label.setText(Tr.t(text));
        apply();
        return this;
    }

    public Press face(android.graphics.Typeface t) {
        if (label != null) label.setTypeface(t);
        return this;
    }

    public Press named(String description) {
        setContentDescription(Tr.t(description));
        return this;
    }

    public Press pad(float h, float v) {
        setPadding(s.dp(h), s.dp(v), s.dp(h), s.dp(v));
        return this;
    }

    public Press tap(final Runnable r) {
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                r.run();
            }
        });
        return this;
    }

    public TextView labelView() {
        return label;
    }

    public Icon iconView() {
        return icon;
    }

    /** Selected state; animated unless the view is being built. */
    public Press on(boolean v, boolean animate) {
        toggle = true;
        on = v;
        if (animate) tone.to(v ? 1f : 0f);
        else tone.snap(v ? 1f : 0f);
        return this;
    }

    public boolean isOn() {
        return on;
    }

    private void apply() {
        if (shape == null) return;
        int restFill, restInk, onFill = s.accent, onInk = s.onAccent;
        switch (kind) {
            case FILLED:
                restFill = s.accent;
                restInk = s.onAccent;
                break;
            case TONAL:
                restFill = s.high;
                restInk = s.text;
                break;
            case SOFT:
                restFill = s.soft;
                restInk = s.onSoft;
                break;
            default:
                restFill = Skin.alpha(s.high, 0f);
                restInk = s.sub;
                onFill = s.soft;
                onInk = s.onSoft;
        }
        float k = clamp(chosen);
        shape.fill(blend(restFill, onFill, k));
        int ink = Palette.mix(restInk, onInk, k);
        if (!isEnabled()) ink = Skin.alpha(ink, 0.38f);
        if (icon != null) icon.tint(ink);
        if (label != null) label.setTextColor(ink);
        float pr = s.px(s.pressR), full = roundWhenOn >= 0f ? roundWhenOn : -1f;
        float p = clamp(pressed);
        shape.corners(corner(tl, full, k, pr, p), corner(tr, full, k, pr, p), corner(br, full, k, pr, p), corner(bl, full, k, pr, p));
        if (!s.expressive) {
            float g = 1f - 0.03f * p;
            setScaleX(g);
            setScaleY(g);
        }
    }

    private static float corner(float rest, float full, float k, float press, float p) {
        float r = full >= 0f ? rest + (full - rest) * k : rest;
        return r + (Math.min(r, press) - r) * p;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }

    private static int blend(int a, int b, float t) {
        int al = Math.round((a >>> 24) * (1f - t) + (b >>> 24) * t);
        return (Palette.mix(a, b, (a >>> 24) == 0 ? 1f : t) & 0xFFFFFF) | (al << 24);
    }

    @Override
    public void setEnabled(boolean e) {
        super.setEnabled(e);
        apply();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN && isEnabled()) morph.to(1f);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) morph.to(0f);
        return super.onTouchEvent(e);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (toggle) info.setSelected(on);
        if (getContentDescription() == null && label != null) info.setText(label.getText());
    }
}
