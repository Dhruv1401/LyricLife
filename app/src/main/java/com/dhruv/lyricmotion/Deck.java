package com.dhruv.lyricmotion;

import android.content.Context;
import android.graphics.Rect;
import android.net.Uri;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.ui.Icon;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.PlayKey;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Shape;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Spring;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * The control deck. The running stage shrinks into a card at the top and the controls sit under
 * it, so every change is seen on the real song, at the real shape of the screen, while it plays.
 *
 * Four pages, split by what they affect: Looks (whole looks), Tune (every control of the current
 * look), Song (this song's lyrics, timing and beat) and App (everything else).
 */
final class Deck extends FrameLayout {
    static final int LOOKS = 0, TUNE = 1, SONG = 2, APP = 3;
    private static final String[] NAMES = {"Looks", "Tune", "Song", "App"};
    private static final int[] ICONS = {R.drawable.ic_looks, R.drawable.ic_tune, R.drawable.ic_lyrics, R.drawable.ic_app};

    /** One page of the deck. */
    abstract static class Page {
        final Deck d;
        final Kit k;
        final Skin s;
        final DeckHost h;

        Page(Deck deck) {
            d = deck;
            k = deck.k;
            s = deck.s;
            h = deck.host;
        }

        abstract View build();

        /** the look on the stage was replaced by something other than this page */
        void lookReplaced() {
        }

        void songChanged() {
        }

        /** called about 20 times a second while the page is visible */
        void tick() {
        }

        boolean onFile(int code, Uri uri) {
            return false;
        }
    }

    final Kit k;
    final Skin s;
    final DeckHost host;
    final Thumbs thumbs;
    private final Page[] pages = new Page[4];
    private final View[] built = new View[4];
    private final Tab[] tabs = new Tab[4];
    private final FrameLayout content;
    private final View slot;
    private final LinearLayout info;
    private final TextView big, small;
    private final Press undo, scope;
    private final LinearLayout lookTools, songTools;
    private final PlayKey playKey;
    private final Spring enter;
    private final ArrayDeque<Look> past = new ArrayDeque<>();
    private Look settled;
    /** The deck that took this one's place when the screen turned; an open sheet may still answer here. */
    private Deck heir;
    private int tab = -1;
    private final boolean wide;

    Deck(Context c, Skin skin, DeckHost h, Thumbs th, boolean wide, Rect safe, int screenW, int screenH) {
        super(c);
        s = skin;
        k = new Kit(c, s);
        host = h;
        thumbs = th;
        this.wide = wide;
        settled = h.look().copy();
        setBackgroundColor(s.bg);
        setClickable(true);

        // the empty place the stage shrinks into, in the shape of the screen
        slot = new View(c);
        float ratio = screenW / (float) Math.max(1, screenH);
        int slotH, slotW;
        if (wide) {
            slotW = Math.round(screenW * 0.38f);
            slotH = Math.round(slotW / ratio);
        } else {
            // never shorter than the name and tools beside it, which grow with the system text size
            int needs = k.dp(156 + 36 * c.getResources().getConfiguration().fontScale);
            slotH = Math.max(needs, Math.min(k.dp(256), Math.round(screenH * 0.27f)));
            slotW = Math.round(slotH * ratio);
        }

        // ---- beside the stage: which look, for which songs, and the tools that act on all of it
        info = k.column();
        LinearLayout top = k.rowBox();
        small = k.oneLine(k.text("", 13, s.body(), s.sub));
        top.addView(small, Kit.fill(1f));
        top.addView(k.iconButton(R.drawable.ic_close, "Close", new Runnable() {
            @Override
            public void run() {
                host.closeDeck();
            }
        }), new LinearLayout.LayoutParams(k.dp(48), k.dp(48)));
        info.addView(top, Kit.wide());
        big = k.text("", s.expressive ? 26 : 22, s.title(), s.text);
        big.setMaxLines(!wide && slotH < k.dp(236) ? 1 : 2);
        big.setEllipsize(android.text.TextUtils.TruncateAt.END);
        big.setLineSpacing(0f, 0.95f);
        info.addView(big, Kit.wide());
        View air = new View(c);
        info.addView(air, new LinearLayout.LayoutParams(1, 0, 1f));
        scope = new Press(s, c, Press.TONAL).icon(R.drawable.ic_link, 18).label("", 13).pad(14, 0);
        scope.corners(s.chipR, s.chipR, s.chipR, s.chipR);
        scope.setMinimumHeight(k.dp(44));
        scope.tap(new Runnable() {
            @Override
            public void run() {
                flipScope();
            }
        });
        info.addView(scope, Kit.wrap());
        LinearLayout tools = k.rowBox();
        lookTools = tools;
        undo = tool(R.drawable.ic_undo, "Undo", new Runnable() {
            @Override
            public void run() {
                undo();
            }
        });
        tools.addView(undo);
        tools.addView(compare());
        tools.addView(tool(R.drawable.ic_dice, "Surprise me", new Runnable() {
            @Override
            public void run() {
                replace(Look.surprise(new Random()));
            }
        }));
        tools.addView(tool(R.drawable.ic_save, "Save this look", new Runnable() {
            @Override
            public void run() {
                saveLook();
            }
        }));
        info.addView(tools, k.wide(8));

        // on the Song page the same place holds the transport: timing is set by hearing a line again
        songTools = k.rowBox();
        songTools.addView(tool(R.drawable.ic_back5, "Back five seconds", new Runnable() {
            @Override
            public void run() {
                host.jump(-5f);
            }
        }));
        playKey = new PlayKey(s, c, 56, true);
        playKey.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                host.play();
            }
        });
        LinearLayout.LayoutParams pl = Kit.wrap();
        pl.rightMargin = k.dp(6);
        songTools.addView(playKey, pl);
        songTools.addView(tool(R.drawable.ic_next, "Next song", new Runnable() {
            @Override
            public void run() {
                host.skip(1);
            }
        }));
        info.addView(songTools, k.wide(8));

        // ---- pages and tabs
        content = new FrameLayout(c);
        LinearLayout nav = k.rowBox();
        nav.setBackgroundColor(s.expressive ? s.card : s.bg);
        nav.setPadding(k.dp(8), k.dp(s.expressive ? 8 : 4), k.dp(8), k.dp(s.expressive ? 10 : 6) + safe.bottom);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            tabs[i] = new Tab(c, NAMES[i], ICONS[i]);
            tabs[i].setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    select(idx, true);
                }
            });
            nav.addView(tabs[i], Kit.fill(1f));
        }
        pages[LOOKS] = new LooksPage(this);
        pages[TUNE] = new TunePage(this);
        pages[SONG] = new SongPage(this);
        pages[APP] = new AppPage(this);

        LinearLayout root = new LinearLayout(c);
        LinearLayout head = new LinearLayout(c);
        head.addView(slot, new LinearLayout.LayoutParams(slotW, slotH));
        if (wide) {
            root.setOrientation(LinearLayout.HORIZONTAL);
            head.setOrientation(LinearLayout.VERTICAL);
            head.setPadding(k.dp(16) + safe.left, k.dp(16) + safe.top, k.dp(8), k.dp(12) + safe.bottom);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(slotW, 0, 1f);
            il.topMargin = k.dp(4);
            head.addView(info, il);
            root.addView(head, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
            LinearLayout right = k.column();
            right.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
            if (!s.expressive) right.addView(rule(), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1));
            right.addView(nav, Kit.wide());
            right.setPadding(0, safe.top, safe.right, 0);
            root.addView(right, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        } else {
            root.setOrientation(LinearLayout.VERTICAL);
            head.setPadding(k.dp(16), k.dp(12) + safe.top, k.dp(8), k.dp(12));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, slotH, 1f);
            il.leftMargin = k.dp(16);
            head.addView(info, il);
            root.addView(head, Kit.wide());
            root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
            if (!s.expressive) root.addView(rule(), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1));
            root.addView(nav, Kit.wide());
        }
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        enter = new Spring(1f, s.expressive ? Spring.NORMAL : Spring.FADE, new Spring.Sink() {
            @Override
            public void at(float v) {
                content.setAlpha(Math.max(0f, Math.min(1f, v)));
                content.setTranslationY((1f - v) * s.px(18));
            }
        });
        header();
    }

    private View rule() {
        View v = new View(getContext());
        v.setBackgroundColor(s.line);
        return v;
    }

    private Press tool(int icon, String name, Runnable r) {
        Press b = new Press(s, getContext(), Press.TONAL).icon(icon, 20).named(name).tap(r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, k.dp(48), 1f);
        lp.rightMargin = k.dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    /** Held down, it shows the stage as it was before the last change. */
    private Press compare() {
        final Look[] shown = new Look[1];
        final boolean[] touched = new boolean[1];
        final Press b = tool(R.drawable.ic_compare, "Compare with before", new Runnable() {
            @Override
            public void run() {
                // TalkBack and keyboards cannot hold: one press shows it for a moment
                if (!touched[0] && !past.isEmpty() && shown[0] == null) {
                    shown[0] = host.look().copy();
                    copyInto(past.peek(), host.look());
                    host.show();
                    postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            copyInto(shown[0], host.look());
                            shown[0] = null;
                            host.show();
                        }
                    }, 1500);
                }
                touched[0] = false;
            }
        });
        b.setOnTouchListener(new OnTouchListener() {
            private Look mine;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) touched[0] = true;
                if (a == MotionEvent.ACTION_DOWN && !past.isEmpty()) {
                    mine = host.look().copy();
                    copyInto(past.peek(), host.look());
                    host.show();
                } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && mine != null) {
                    copyInto(mine, host.look());
                    mine = null;
                    host.show();
                } else if (a == MotionEvent.ACTION_DOWN) toast("Nothing changed yet");
                return false;
            }
        });
        return b;
    }

    static void copyInto(Look from, Look to) {
        to.name = from.name;
        to.author = from.author;
        to.mode = from.mode;
        to.entrance = from.entrance;
        to.font = from.font;
        to.textCase = from.textCase;
        for (Look.Knob n : Look.KNOBS) to.num(n.key, from.num(n.key));
        for (String f : Look.FLAGS) to.flag(f, from.flag(f));
        to.backdrop = from.backdrop;
        to.c0 = from.c0;
        to.c1 = from.c1;
        to.c2 = from.c2;
    }

    // ------------------------------------------------------------------ changing the look

    /** A control was let go: remember the state before it, save, refresh the header. */
    void settle() {
        Look now = host.look();
        if (!now.sameAs(settled)) {
            past.push(settled);
            while (past.size() > 40) past.removeLast();
            settled = now.copy();
        }
        host.commit();
        header();
    }

    void replace(Look l) {
        if (heir != null) {
            heir.replace(l);
            return;
        }
        copyInto(l, host.look());
        settle();
        for (Page p : pages) p.lookReplaced();
    }

    private void undo() {
        if (past.isEmpty()) {
            toast("Nothing to undo");
            return;
        }
        Look l = past.pop();
        copyInto(l, host.look());
        settled = l.copy();
        host.commit();
        header();
        for (Page p : pages) p.lookReplaced();
    }

    private void flipScope() {
        TrackInfo t = host.song();
        if (t == null) {
            toast("Play a song to give it its own look");
            return;
        }
        boolean own = host.store().hasOwn(t.key());
        if (own) {
            host.store().setOwn(t.key(), null);
            copyInto(host.store().current(null), host.look());
            settled = host.look().copy();
            past.clear();
            host.show();
            for (Page p : pages) p.lookReplaced();
            toast("Back to the look for every song");
        } else {
            host.store().setOwn(t.key(), host.look());
            toast("Changes now apply to this song only");
        }
        header();
    }

    void saveLook() {
        final Look l = host.look().copy();
        final Sheet sh = new Sheet(k, "Save this look", "It appears under Looks, in the player and can be shared as a file.");
        final android.widget.EditText et = field(host.store().isMine(l.name) || builtIn(l.name) ? host.store().free(l.name.equals("Director") ? "My look" : l.name) : l.name, "Name");
        sh.body.addView(et, Kit.wide());
        sh.button(Press.PLAIN, "Cancel", null).button(Press.FILLED, "Save", new Runnable() {
            @Override
            public void run() {
                String n = et.getText().toString().replaceAll("\\s+", " ").trim();
                if (n.isEmpty()) n = "My look";
                if (n.length() > 40) n = n.substring(0, 40);
                l.name = host.store().free(n);
                l.author = "";
                host.store().keep(l);
                host.look().name = l.name;
                settled.name = l.name;
                host.commit();
                header();
                (heir == null ? Deck.this : heir).pages[LOOKS].lookReplaced();
                toast(Tr.f("Saved \u201C%s\u201D", l.name));
            }
        });
        sh.show();
    }

    static boolean builtIn(String name) {
        for (Look b : Look.builtIns()) if (b.name.equals(name)) return true;
        return false;
    }

    /** A text field that belongs to the skin. */
    android.widget.EditText field(String text, String hint) {
        android.widget.EditText et = new android.widget.EditText(getContext());
        et.setSingleLine(true);
        et.setText(text);
        et.setHint(hint);
        et.setTextColor(s.text);
        et.setHintTextColor(s.faint);
        et.setTextSize(16);
        et.setTypeface(s.body());
        et.setBackground(new Shape(s.high, s.px(s.expressive ? 16 : 10)));
        et.setPadding(k.dp(16), k.dp(14), k.dp(16), k.dp(14));
        et.setSelection(et.getText().length());
        return et;
    }

    // ------------------------------------------------------------------ header

    /** The look's name, plus "edited" when it no longer matches the saved one. */
    void header() {
        if (heir != null) {
            heir.header();
            return;
        }
        Look l = host.look();
        Look same = null;
        for (Look b : Look.builtIns()) if (b.name.equals(l.name)) same = b;
        for (Look b : host.store().mine()) if (b.name.equals(l.name)) same = b;
        boolean edited = same != null && !same.sameAs(l);
        TrackInfo t = host.song();
        boolean onSong = tab == SONG;
        String title = t == null ? "Nothing playing" : t.title;
        big.setText(onSong ? title : l.name);
        small.setText(onSong ? (t == null ? "" : t.artist) : Tr.t(edited ? "Edited" : "Look"));
        scope.setVisibility(onSong ? GONE : VISIBLE);
        lookTools.setVisibility(onSong ? GONE : VISIBLE);
        songTools.setVisibility(onSong && t != null ? VISIBLE : GONE);
        playKey.setPlaying(host.playing(), playKey.isLaidOut());
        boolean own = t != null && host.store().hasOwn(t.key());
        scope.label(own ? "Only this song" : "For every song", 13).on(own, true);
        scope.named(own ? "This look is for this song only. Tap to follow the general look" : "This look is for every song. Tap to give this song its own");
        undo.setEnabled(!past.isEmpty());
    }

    /** Takes over the undo history and the place on the page when the screen was built again. */
    void inherit(Deck old) {
        old.heir = this;
        past.addAll(old.past);
        settled = old.settled;
        final android.widget.ScrollView was = scroller(old.built[tab]), now = scroller(built[tab]);
        final int y = was == null ? 0 : was.getScrollY();
        if (now != null && y > 0) now.post(new Runnable() {
            @Override
            public void run() {
                now.scrollTo(0, y);
            }
        });
        header();
    }

    void songChanged() {
        settled = host.look().copy();
        past.clear();
        header();
        for (Page p : pages) p.songChanged();
    }

    void tick() {
        playKey.setPlaying(host.playing(), true);
        if (tab >= 0) pages[tab].tick();
    }

    // ------------------------------------------------------------------ pages

    void select(int i, boolean animate) {
        if (i < 0) i = tab < 0 ? LOOKS : tab;
        if (i == tab) return;
        tab = i;
        for (int n = 0; n < 4; n++) tabs[n].on(n == i, animate);
        header();
        if (built[i] == null || i == TUNE && ((TunePage) pages[TUNE]).isStale()) built[i] = pages[i].build();
        content.removeAllViews();
        content.addView(built[i], new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (animate) {
            enter.snap(0f);
            enter.to(1f);
        }
    }

    int tab() {
        return tab;
    }

    /** Builds a page again in place, keeping how far it was scrolled. */
    void rebuild(int i) {
        if (heir != null) {
            heir.rebuild(i);
            return;
        }
        if (built[i] == null) return;
        android.widget.ScrollView old = scroller(built[i]);
        final int y = old == null ? 0 : old.getScrollY();
        built[i] = pages[i].build();
        if (tab != i) return;
        content.removeAllViews();
        content.addView(built[i], new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        final android.widget.ScrollView now = scroller(built[i]);
        if (now != null && y > 0) now.post(new Runnable() {
            @Override
            public void run() {
                now.scrollTo(0, y);
            }
        });
    }

    private static android.widget.ScrollView scroller(View v) {
        if (v instanceof android.widget.ScrollView) return (android.widget.ScrollView) v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                android.widget.ScrollView f = scroller(((ViewGroup) v).getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /** A scrolling column with the page's margins. */
    LinearLayout scroll(android.widget.ScrollView sv) {
        LinearLayout col = k.column();
        col.setPadding(k.dp(16), k.dp(4), k.dp(16), k.dp(40));
        col.setClipToPadding(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return col;
    }

    boolean onFile(int code, Uri uri) {
        for (Page p : pages) if (p.onFile(code, uri)) return true;
        return false;
    }

    LooksPage looks() {
        return (LooksPage) pages[LOOKS];
    }

    AppPage appPage() {
        return (AppPage) pages[APP];
    }

    SongPage songPage() {
        return (SongPage) pages[SONG];
    }

    void toast(String m) {
        Toast.makeText(getContext(), Tr.t(m), Toast.LENGTH_SHORT).show();
    }

    /** Where the stage goes, in this view's coordinates. False until the deck has been laid out. */
    boolean slotRect(Rect out) {
        if (slot.getWidth() == 0) return false;
        out.set(0, 0, slot.getWidth(), slot.getHeight());
        offsetDescendantRectToMyCoords(slot, out);
        return true;
    }

    float slotRadius() {
        return s.px(s.expressive ? 22 : 12);
    }

    /** One destination of the bar at the bottom. */
    private final class Tab extends LinearLayout {
        private final Shape pill = new Shape(0, 0f);
        private final Icon icon;
        private final TextView label;
        private final Spring sel;
        private boolean on;

        Tab(Context c, String name, int res) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setMinimumHeight(k.dp(s.expressive ? 58 : 50));
            setClickable(true);
            setFocusable(true);
            setContentDescription(Tr.t(name));
            icon = new Icon(c, res, k.dp(22), s.sub);
            icon.setBackground(pill);
            addView(icon, new LayoutParams(k.dp(s.expressive ? 60 : 40), k.dp(s.expressive ? 32 : 26)));
            label = k.text(name, 12, s.label(), s.sub);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams lp = Kit.wrap();
            lp.topMargin = k.dp(s.expressive ? 4 : 2);
            addView(label, lp);
            sel = new Spring(0f, s.expressive ? Spring.LIVELY : Spring.FADE, new Spring.Sink() {
                @Override
                public void at(float v) {
                    float q = Math.max(0f, Math.min(1f, v));
                    if (s.expressive) {
                        pill.radius(s.px(16)).fill(Skin.alpha(s.soft, q));
                        icon.setScaleX(0.86f + 0.14f * Math.max(0f, v));
                    }
                    icon.tint(com.dhruv.lyricmotion.core.Palette.mix(s.sub, s.expressive ? s.onSoft : s.accent, q));
                    label.setTextColor(com.dhruv.lyricmotion.core.Palette.mix(s.sub, s.expressive ? s.text : s.accent, q));
                }
            });
        }

        void on(boolean v, boolean animate) {
            on = v;
            if (animate) sel.to(v ? 1f : 0f);
            else sel.snap(v ? 1f : 0f);
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return "android.widget.TabWidget";
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setSelected(on);
        }
    }
}
