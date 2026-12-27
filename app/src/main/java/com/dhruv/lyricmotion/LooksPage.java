package com.dhruv.lyricmotion;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.ui.Icon;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Shape;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.ArrayList;
import java.util.List;

/** Whole looks: the ones that ship, the ones the user saved, and ways to bring in and pass on more. */
final class LooksPage extends Deck.Page {
    static final int REQ_IMPORT = 61, REQ_SAVE = 62;

    private final List<Look> shown = new ArrayList<>();
    private final List<Thumbs.Pic> pics = new ArrayList<>();
    /** The look on its way to a file; Android may end the app while the picker is open. */
    private static final String SAVING = "pendingSave";

    LooksPage(Deck d) {
        super(d);
    }

    @Override
    View build() {
        shown.clear();
        pics.clear();
        ScrollView sv = new ScrollView(k.c);
        LinearLayout col = d.scroll(sv);
        TextView t = k.heading("Made for you to start from");
        t.setPadding(k.dp(4), k.dp(8), k.dp(4), k.dp(10));
        col.addView(t);
        List<Look> given = Look.builtIns();
        given.addAll(more());
        col.addView(grid(given, false), Kit.wide());

        List<Look> mine = h.store().mine();
        col.addView(k.heading("Yours"));
        Kit.Grid g = grid(mine, true);
        g.addView(tile(R.drawable.ic_add, "Save current", new Runnable() {
            @Override
            public void run() {
                d.saveLook();
            }
        }));
        g.addView(tile(R.drawable.ic_file, "Import", new Runnable() {
            @Override
            public void run() {
                importMenu();
            }
        }));
        col.addView(g, Kit.wide());
        return sv;
    }

    private List<Look> more;

    /** The files in assets/looks: one look each, added by contributors (docs/MAKING_LOOKS.md). */
    private List<Look> more() {
        if (more != null) return more;
        more = new ArrayList<>();
        try {
            android.content.res.AssetManager am = k.c.getAssets();
            for (String f : am.list("looks")) {
                try (java.io.InputStream in = am.open("looks/" + f)) {
                    Look l = Look.fromJson(Files.read(in, 64 * 1024));
                    if (l != null) more.add(l);
                }
            }
        } catch (java.io.IOException e) {
            android.util.Log.w("LyricMotion", "looks", e);
        }
        return more;
    }

    private int cols() {
        float w = k.c.getResources().getDisplayMetrics().widthPixels / s.px(1);
        if (w > 700) w *= 0.6f;
        return Math.max(2, Math.min(5, (int) ((w - 32 + 10) / 118f)));
    }

    private Kit.Grid grid(List<Look> looks, boolean own) {
        Kit.Grid g = new Kit.Grid(k.c, cols(), k.dp(10), k.dp(14));
        for (Look l : looks) g.addView(card(l, own));
        return g;
    }

    private View card(final Look l, final boolean own) {
        LinearLayout c = k.column();
        final Thumbs.Pic pic = new Thumbs.Pic(s, k.c, s.expressive ? 22 : 12);
        pic.chosen(l.sameAs(h.look()), false);
        pic.whenSized(new Runnable() {
            @Override
            public void run() {
                d.thumbs.request(l, h.palette(), h.mood(), pic.getWidth() * 3 / 4, pic.getHeight() * 3 / 4, pic);
            }
        });
        shown.add(l);
        pics.add(pic);
        FrameLayout f = new FrameLayout(k.c);
        f.addView(pic, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, k.dp(152)));
        c.addView(f, Kit.wide());
        LinearLayout row = k.rowBox();
        TextView n = k.oneLine(k.text(l.name, 13, s.label(), s.text));
        n.setPadding(k.dp(6), 0, 0, 0);
        n.setGravity(Gravity.CENTER_VERTICAL);
        n.setMinHeight(k.dp(own ? 40 : 28));
        row.addView(n, Kit.fill(1f));
        if (own) {
            Press more = k.iconButton(R.drawable.ic_more, Tr.f("More for %s", l.name), new Runnable() {
                @Override
                public void run() {
                    menu(l);
                }
            });
            more.setMinimumWidth(k.dp(36));
            more.setMinimumHeight(k.dp(40));
            row.addView(more, new LinearLayout.LayoutParams(k.dp(36), k.dp(40)));
        }
        c.addView(row, Kit.wide());
        c.setClickable(true);
        c.setFocusable(true);
        c.setContentDescription(Tr.f("Look: %s", l.name));
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                d.replace(l);
            }
        });
        if (!own) c.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                menu(l);
                return true;
            }
        });
        return c;
    }

    private View tile(int icon, String name, final Runnable r) {
        LinearLayout c = k.column();
        LinearLayout box = k.column();
        box.setGravity(Gravity.CENTER);
        box.setBackground(new Shape(s.card, s.px(s.expressive ? 22 : 12)).stroke(s.line, s.px(1)));
        box.addView(new Icon(k.c, icon, k.dp(26), s.accent), new LinearLayout.LayoutParams(k.dp(26), k.dp(26)));
        c.addView(box, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, k.dp(152)));
        TextView n = k.text(name, 13, s.label(), s.sub);
        n.setPadding(k.dp(6), k.dp(6), 0, 0);
        c.addView(n);
        c.setClickable(true);
        c.setFocusable(true);
        c.setContentDescription(Tr.t(name));
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                r.run();
            }
        });
        return c;
    }

    @Override
    void lookReplaced() {
        // the collection may have changed too, but rebuilding a grid for a tap would flash
        if (h.store().mine().size() + Look.builtIns().size() + more().size() != shown.size()) {
            d.rebuild(Deck.LOOKS);
            return;
        }
        for (int i = 0; i < pics.size(); i++) pics.get(i).chosen(shown.get(i).sameAs(h.look()), true);
    }

    @Override
    void songChanged() {
        d.rebuild(Deck.LOOKS);
    }

    // ------------------------------------------------------------------ sharing

    private void menu(final Look l) {
        final boolean mine = h.store().isMine(l.name);
        final Sheet sh = new Sheet(k, l.name, l.author.isEmpty() ? null : Tr.f("By %s", l.author));
        Kit.Group g = k.group();
        g.row(item(sh, R.drawable.ic_share, "Share as text", "Paste it into a chat, a comment or a pull request", new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, l.toJson());
                launch(Intent.createChooser(i, Tr.f("Share %s", l.name)), -1);
            }
        }));
        g.row(item(sh, R.drawable.ic_file, "Save as a file", null, new Runnable() {
            @Override
            public void run() {
                h.prefs().edit().putString(SAVING, l.toJson()).apply();
                launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, l.name.toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9]+", "-") + ".look.json"), REQ_SAVE);
            }
        }));
        if (mine) g.row(item(sh, R.drawable.ic_trash, "Delete", null, new Runnable() {
            @Override
            public void run() {
                h.store().remove(l.name);
                d.rebuild(Deck.LOOKS);
                d.toast(Tr.f("Deleted \u201C%s\u201D", l.name));
            }
        }));
        sh.body.addView(g);
        sh.show();
    }

    private View item(final Sheet sh, int icon, String t, String n, final Runnable r) {
        return k.action(icon, t, n, null, new Runnable() {
            @Override
            public void run() {
                sh.dialog.dismiss();
                r.run();
            }
        });
    }

    private void importMenu() {
        final Sheet sh = new Sheet(k, "Bring in a look", "A look is a small text file. It only changes how the stage appears.");
        final android.widget.EditText et = d.field("", "Paste a look here");
        et.setSingleLine(false);
        et.setMinLines(4);
        et.setMaxLines(8);
        et.setGravity(Gravity.TOP);
        sh.body.addView(et, Kit.wide());
        sh.button(Press.TONAL, "Open a file", new Runnable() {
            @Override
            public void run() {
                launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT);
            }
        }).button(Press.FILLED, "Add", new Runnable() {
            @Override
            public void run() {
                take(et.getText().toString());
            }
        });
        sh.show();
    }

    private void take(String text) {
        Look l = Look.fromJson(text);
        if (l == null) {
            d.toast("That is not a LyricMotion look");
            return;
        }
        l.name = h.store().free(l.name);
        h.store().keep(l);
        d.replace(l);
        d.rebuild(Deck.LOOKS);
        d.toast(Tr.f("Added \u201C%s\u201D", l.name));
    }

    private void launch(Intent i, int code) {
        try {
            if (code < 0) h.activity().startActivity(i);
            else h.activity().startActivityForResult(i, code);
        } catch (Exception e) {
            d.toast("No app on this phone can do that");
        }
    }

    @Override
    boolean onFile(int code, Uri uri) {
        if (code == REQ_IMPORT) {
            String t = Files.read(h.activity(), uri, 64 * 1024);
            take(t == null ? "" : t);
            return true;
        }
        if (code == REQ_SAVE) {
            String saving = h.prefs().getString(SAVING, null);
            d.toast(saving != null && Files.write(h.activity(), uri, saving) ? "Saved" : "Could not write that file");
            h.prefs().edit().remove(SAVING).apply();
            return true;
        }
        return false;
    }
}
