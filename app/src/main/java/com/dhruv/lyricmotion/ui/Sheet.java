package com.dhruv.lyricmotion.ui;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A small panel from the bottom edge, in the app's own skin, instead of the system dialog. */
public final class Sheet {
    public final Dialog dialog;
    public final LinearLayout body;
    private final Kit k;
    private final LinearLayout buttons;

    public Sheet(Kit kit, String title, String note) {
        k = kit;
        dialog = new Dialog(kit.c, android.R.style.Theme_Material_NoActionBar);
        LinearLayout box = kit.column();
        float r = kit.s.px(kit.s.expressive ? 32 : 18);
        box.setBackground(new Shape(kit.s.expressive ? kit.s.card : kit.s.bg, 0f).corners(r, r, 0f, 0f)
                .stroke(kit.s.expressive ? 0 : kit.s.line, kit.s.expressive ? 0f : kit.s.px(1)));
        box.setPadding(kit.dp(20), kit.dp(22), kit.dp(20), kit.dp(20));
        TextView t = kit.text(title, 20, kit.s.title(), kit.s.text);
        box.addView(t);
        if (note != null) {
            TextView n = kit.note(note);
            n.setPadding(0, kit.dp(6), 0, 0);
            box.addView(n);
        }
        body = kit.column();
        ScrollView sv = new ScrollView(kit.c);
        sv.setFillViewport(false);
        sv.addView(body);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = kit.dp(14);
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        box.addView(sv, lp);
        buttons = kit.rowBox();
        buttons.setGravity(Gravity.END);
        box.addView(buttons, kit.wide(14));

        final int widest = kit.dp(560);
        FrameLayout root = new FrameLayout(kit.c) {
            @Override
            protected void onMeasure(int w, int h) {
                // the phone may be turned while the sheet is open
                box.getLayoutParams().width = Math.min(MeasureSpec.getSize(w), widest);
                super.onMeasure(w, h);
            }
        };
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        box.setClickable(true);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        fl.topMargin = kit.dp(48);
        root.addView(box, fl);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.45f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        final float from = kit.s.px(80);
        box.setTranslationY(from);
        final LinearLayout moving = box;
        final Spring in = new Spring(from, Spring.NORMAL, new Spring.Sink() {
            @Override
            public void at(float v) {
                moving.setTranslationY(Math.max(0f, v));
            }
        });
        dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface d) {
                in.to(0f);
            }
        });
    }

    /** Adds a button at the bottom; it closes the sheet after running. */
    public Sheet button(int kind, String label, final Runnable r) {
        Press b = k.button(kind, 0, label, new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
                if (r != null) r.run();
            }
        });
        LinearLayout.LayoutParams lp = Kit.wrap();
        if (buttons.getChildCount() > 0) lp.leftMargin = k.dp(8);
        buttons.addView(b, lp);
        return this;
    }

    /** Pins a wide view under the scrolling part, so the main action never scrolls out of sight. */
    public Sheet foot(View v) {
        buttons.addView(v, Kit.fill(1f));
        return this;
    }

    public void show() {
        dialog.show();
    }
}
