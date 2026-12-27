package com.dhruv.lyricmotion;

import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.Backdrop;
import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.ui.Dial;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Shape;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every control of the look on the stage. The sliders and switches come from the tables in Look,
 * so a control added there appears here, in saved files and in shared looks without more work.
 */
final class TunePage extends Deck.Page {
    private static final String[] PARTS = {"Layout", "Type", "Motion", "Light", "Background", "Song", "Extras"};
    private static final int[] GROUNDS = {-1, Backdrop.LIQUID, Backdrop.ART, Backdrop.FLAT, Backdrop.LINES, Backdrop.INK};
    private static final int[] MORE_GROUNDS = {Backdrop.MESH, Backdrop.GLASS, Backdrop.LIGHT, Backdrop.PLASMA, Backdrop.SATIN};

    private final Map<String, View> marks = new HashMap<>();
    private final List<Runnable> pictures = new ArrayList<>();
    private ScrollView sv;
    private Press[] jump;
    private boolean allModes, allGrounds, stale, picturesDue;
    private static final Map<String, Typeface> FACES = new HashMap<>();

    TunePage(Deck d) {
        super(d);
    }

    @Override
    View build() {
        marks.clear();
        pictures.clear();
        stale = false;
        final LinearLayout page = k.column();
        page.addView(jumpRow(), Kit.wide());
        sv = new ScrollView(k.c);
        LinearLayout col = d.scroll(sv);
        layoutPart(col);
        typePart(col);
        motionPart(col);
        mark(col, "Light");
        Kit.Group light = k.group();
        knobs(light, "light");
        col.addView(light, Kit.wide());
        backgroundPart(col);
        songPart(col);
        extrasPart(col);
        page.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                int at = 0;
                for (int i = 0; i < PARTS.length; i++) if (marks.get(PARTS[i]).getTop() <= y + k.dp(60)) at = i;
                if (!v.canScrollVertically(1)) at = PARTS.length - 1;
                for (int i = 0; i < jump.length; i++) if (jump[i].isOn() != (i == at)) jump[i].on(i == at, true);
                if (jump[at].getParent() instanceof View) {
                    HorizontalScrollView hs = (HorizontalScrollView) ((View) jump[at].getParent()).getParent();
                    int l = jump[at].getLeft() - k.dp(40), r = jump[at].getRight() + k.dp(40);
                    if (l < hs.getScrollX()) hs.smoothScrollTo(Math.max(0, l), 0);
                    else if (r > hs.getScrollX() + hs.getWidth()) hs.smoothScrollTo(r - hs.getWidth(), 0);
                }
            }
        });
        return page;
    }

    private View jumpRow() {
        HorizontalScrollView hs = strip();
        LinearLayout row = k.rowBox();
        row.setPadding(k.dp(16), k.dp(2), k.dp(16), k.dp(8));
        jump = new Press[PARTS.length];
        for (int i = 0; i < PARTS.length; i++) {
            final String name = PARTS[i];
            jump[i] = new Press(s, k.c, Press.PLAIN).label(name, 13.5f).pad(14, 0).on(i == 0, false);
            jump[i].corners(s.chipR, s.chipR, s.chipR, s.chipR);
            jump[i].setMinimumHeight(k.dp(44));
            jump[i].tap(new Runnable() {
                @Override
                public void run() {
                    sv.smoothScrollTo(0, Math.max(0, marks.get(name).getTop() - k.dp(4)));
                }
            });
            row.addView(jump[i]);
        }
        hs.addView(row);
        return hs;
    }

    private HorizontalScrollView strip() {
        HorizontalScrollView hs = new HorizontalScrollView(k.c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        return hs;
    }

    private void mark(LinearLayout col, String name) {
        TextView t = k.heading(name);
        if (marks.isEmpty()) t.setPadding(k.dp(4), k.dp(6), k.dp(4), k.dp(8));
        marks.put(name, t);
        col.addView(t);
    }

    // ------------------------------------------------------------------ layout

    private void layoutPart(LinearLayout col) {
        mark(col, "Layout");
        final List<String[]> all = new ArrayList<>(java.util.Arrays.asList(Modes.MAIN));
        boolean more = allModes || Modes.archived(h.look().mode);
        if (more) all.addAll(java.util.Arrays.asList(Modes.ARCHIVE));
        String[] names = new String[all.size() + (more ? 0 : 1)];
        int sel = 0;
        for (int i = 0; i < all.size(); i++) {
            names[i] = all.get(i)[1];
            if (all.get(i)[0].equals(h.look().mode)) sel = i;
        }
        if (!more) names[all.size()] = "Older";
        final TextView note = k.note("");
        if (sel < all.size()) note.setText(Tr.t(all.get(sel)[2]));
        pictures(col, names, sel, more ? -1 : all.size(), new Paint1() {
            @Override
            public Look at(int i) {
                Look l = h.look().copy();
                l.mode = all.get(i)[0];
                return l;
            }
        }, new Kit.Pick() {
            @Override
            public void at(int i) {
                if (i >= all.size()) {
                    allModes = true;
                    d.rebuild(Deck.TUNE);
                    return;
                }
                h.look().mode = all.get(i)[0];
                note.setText(Tr.t(all.get(i)[2]));
                changed();
            }
        });
        note.setPadding(k.dp(4), k.dp(8), 0, 0);
        col.addView(note);
    }

    private interface Paint1 {
        Look at(int i);
    }

    /** A strip of small pictures, each the current look with one thing different. */
    private void pictures(LinearLayout col, String[] names, int sel, int plainFrom, final Paint1 look, final Kit.Pick pick) {
        final HorizontalScrollView hs = strip();
        hs.setPadding(k.dp(16), 0, k.dp(16), 0);
        LinearLayout row = k.rowBox();
        row.setGravity(Gravity.TOP);
        final Thumbs.Pic[] pics = new Thumbs.Pic[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            LinearLayout cell = k.column();
            final Thumbs.Pic pic = new Thumbs.Pic(s, k.c, s.expressive ? 18 : 10);
            pics[i] = pic;
            pic.chosen(i == sel, false);
            if (plainFrom < 0 || i < plainFrom) {
                Runnable ask = new Runnable() {
                    @Override
                    public void run() {
                        if (pic.getWidth() > 0) d.thumbs.request(look.at(idx), h.palette(), h.mood(), pic.getWidth() * 3 / 4, pic.getHeight() * 3 / 4, pic);
                    }
                };
                pic.whenSized(ask);
                pictures.add(ask);
            }
            cell.addView(pic, new LinearLayout.LayoutParams(k.dp(84), k.dp(112)));
            final TextView n = k.oneLine(k.text(names[i], 12.5f, s.label(), i == sel ? s.text : s.sub));
            n.setGravity(Gravity.CENTER);
            n.setPadding(0, k.dp(6), 0, 0);
            cell.addView(n, new LinearLayout.LayoutParams(k.dp(84), LinearLayout.LayoutParams.WRAP_CONTENT));
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setContentDescription(Tr.t(names[i]));
            pic.setTag(n);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    for (int q = 0; q < pics.length; q++) {
                        if (pics[q].isChosen() != (q == idx)) pics[q].chosen(q == idx, true);
                        ((TextView) pics[q].getTag()).setTextColor(q == idx ? s.text : s.sub);
                    }
                    pick.at(idx);
                }
            });
            LinearLayout.LayoutParams lp = Kit.wrap();
            if (i > 0) lp.leftMargin = k.dp(8);
            row.addView(cell, lp);
        }
        hs.addView(row);
        LinearLayout.LayoutParams lp = Kit.wide();
        lp.leftMargin = lp.rightMargin = -k.dp(16);
        col.addView(hs, lp);
        final int target = sel;
        hs.post(new Runnable() {
            @Override
            public void run() {
                View cell = (View) pics[Math.min(target, pics.length - 1)].getParent();
                hs.scrollTo(Math.max(0, cell.getLeft() - k.dp(60)), 0);
            }
        });
    }

    // ------------------------------------------------------------------ type

    private void typePart(LinearLayout col) {
        mark(col, "Type");
        final List<String[]> fonts = Look.allFonts();
        final int count = fonts.size();
        String[] names = new String[count + 1];
        int sel = 0;
        for (int i = 0; i < count; i++) {
            names[i] = fonts.get(i)[1];
            if (fonts.get(i)[0].equals(h.look().font)) sel = i;
        }
        names[count] = "Import a font\u2026";
        Kit.Flow f = k.chips(names, sel, new Kit.Pick() {
            @Override
            public void at(int i) {
                if (i == count) {
                    pickFont();
                    return;
                }
                h.look().font = fonts.get(i)[0];
                changed();
            }
        });
        for (int i = 1; i < f.getChildCount(); i++) {
            Press b = (Press) f.getChildAt(i);
            if (i < count) b.face(face(fonts.get(i)[2]));
            b.labelView().setTextSize(16);
        }
        col.addView(f, Kit.wide());
        String[] cases = {"By layout", "As written", "UPPER", "lower"};
        col.addView(k.segments(cases, null, index(Look.CASES, h.look().textCase), new Kit.Pick() {
            @Override
            public void at(int i) {
                h.look().textCase = Look.CASES[i];
                changed();
            }
        }), k.wide(12));
        Kit.Group g = k.group();
        knobs(g, "type");
        col.addView(g, k.wide(12));
    }

    static final int REQ_FONT = 52;

    /** Pick a .ttf or .otf from the phone; it is copied into the app and added to the list. */
    private void pickFont() {
        try {
            h.activity().startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                    .setType("*/*"), REQ_FONT);
        } catch (Exception e) {
            d.toast("This phone has no file picker");
        }
    }

    @Override
    boolean onFile(int code, android.net.Uri uri) {
        if (code != REQ_FONT) return false;
        String id = FontStore.add(k.c, h.prefs(), uri, uri.getLastPathSegment());
        if (id == null) {
            d.toast("That file is not a font");
            return true;
        }
        h.look().font = id;
        changed();
        d.toast("Font added");
        d.rebuild(Deck.TUNE);
        return true;
    }

    private Typeface face(String path) {
        Typeface t = FACES.get(path);
        if (t == null) {
            t = Faces.get(k.c, path);
            if (t == null) t = s.label();
            FACES.put(path, t);
        }
        return t;
    }

    private static int index(String[] all, String v) {
        for (int i = 0; i < all.length; i++) if (all[i].equals(v)) return i;
        return 0;
    }

    // ------------------------------------------------------------------ motion

    private void motionPart(LinearLayout col) {
        mark(col, "Motion");
        String[] names = {"By layout", "Rise", "Slam", "Slice", "Whip", "Glitch", "Echo"};
        TextView n = k.text("How words arrive", 13, s.body(), s.sub);
        n.setPadding(k.dp(4), 0, 0, k.dp(6));
        col.addView(n);
        col.addView(k.chips(names, index(Look.ENTRANCES, h.look().entrance), new Kit.Pick() {
            @Override
            public void at(int i) {
                h.look().entrance = Look.ENTRANCES[i];
                changed();
            }
        }), Kit.wide());
        Kit.Group g = k.group();
        knobs(g, "motion");
        g.row(flag("acts", "Words that act", "Now and then a word does what it means: fall falls, dil beats"));
        g.row(flag("fx", "Impact effects", "Trails, colour split and shake on strong words"));
        g.row(flag("links", "Curves", "Lines that join words in free layouts"));
        col.addView(g, k.wide(12));
    }

    private void knobs(Kit.Group g, String group) {
        for (final Look.Knob n : Look.KNOBS) {
            if (!n.group.equals(group)) continue;
            g.row(k.slider(n.label, n.note, n.min, n.max, n.def, h.look().num(n.key), Kit.PERCENT, new Dial.OnMove() {
                @Override
                public void at(float v, boolean done) {
                    h.look().num(n.key, v);
                    if (done) changed();
                    else h.show();
                }
            }));
        }
    }

    private View flag(final String key, String title, String note) {
        return k.toggle(title, note, h.look().flag(key), new Kit.Turn() {
            @Override
            public void to(boolean on) {
                h.look().flag(key, on);
                changed();
            }
        });
    }

    // ------------------------------------------------------------------ the song at the dials

    private static final String[] FOLLOWS = {"Nothing", "Beat", "Words", "Held notes", "Chorus", "The whole song"};

    private void songPart(LinearLayout col) {
        mark(col, "Song");
        TextView n = k.text("Another layout when the chorus comes back", 13, s.body(), s.sub);
        n.setPadding(k.dp(4), 0, 0, k.dp(6));
        col.addView(n);
        final String[] ids = {"", "impact", "poster", "solo", "stairs", "wave", "spine", "cinema", "depth", "scatter"};
        String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) names[i] = i == 0 ? "Same as the verse" : Modes.name(ids[i]);
        col.addView(k.chips(names, index(ids, h.look().chorus), new Kit.Pick() {
            @Override
            public void at(int i) {
                h.look().chorus = ids[i];
                changed();
            }
        }), Kit.wide());
        n = k.note("Works with every layout that sets one line at a time. Director, Sing, Chat and Vine plan the whole song themselves.");
        n.setPadding(k.dp(4), k.dp(8), k.dp(4), k.dp(8));
        col.addView(n);
        Kit.Group g = k.group();
        for (int i = 0; i < Look.DRIVEN.length; i++) {
            final int idx = i;
            final Look.Knob knob = Look.knob(Look.DRIVEN[i]);
            final LinearLayout[] row = new LinearLayout[1];
            final TextView value = k.text(FOLLOWS[h.look().drive[i]], 14, s.label(), h.look().drive[i] == 0 ? s.sub : s.accent);
            row[0] = k.action(0, Tr.f("%s follows", Tr.t(knob.label)), null, value, new Runnable() {
                @Override
                public void run() {
                    final Sheet sh = new Sheet(k, Tr.f("%s follows", Tr.t(knob.label)), "The dial rises from where you set it and falls back again.");
                    Kit.Group c = k.group();
                    for (int j = 0; j < FOLLOWS.length; j++) {
                        final int to = j;
                        c.row(k.action(0, FOLLOWS[j], null, h.look().drive[idx] == j ? new com.dhruv.lyricmotion.ui.Icon(k.c, R.drawable.ic_check, k.dp(22), s.accent) : null, new Runnable() {
                            @Override
                            public void run() {
                                h.look().drive[idx] = to;
                                value.setText(Tr.t(FOLLOWS[to]));
                                value.setTextColor(to == 0 ? s.sub : s.accent);
                                changed();
                                sh.dialog.dismiss();
                            }
                        }));
                    }
                    sh.body.addView(c, Kit.wide());
                    sh.show();
                }
            });
            g.row(row[0]);
        }
        col.addView(g, k.wide(4));
    }

    // ------------------------------------------------------------------ background

    private void backgroundPart(LinearLayout col) {
        mark(col, "Background");
        boolean more = allGrounds;
        for (int id : MORE_GROUNDS) if (id == h.look().backdrop) more = true;
        final int[] ids = java.util.Arrays.copyOf(GROUNDS, GROUNDS.length + (more ? MORE_GROUNDS.length : 0));
        if (more) System.arraycopy(MORE_GROUNDS, 0, ids, GROUNDS.length, MORE_GROUNDS.length);
        String[] names = new String[ids.length + (more ? 0 : 1)];
        int sel = 0;
        for (int i = 0; i < ids.length; i++) {
            names[i] = ids[i] < 0 ? "By mood" : Backdrop.NAMES[ids[i]];
            if (ids[i] == h.look().backdrop) sel = i;
        }
        if (!more) names[ids.length] = "Older";
        pictures(col, names, sel, more ? -1 : ids.length, new Paint1() {
            @Override
            public Look at(int i) {
                Look l = h.look().copy();
                l.backdrop = ids[i];
                return l;
            }
        }, new Kit.Pick() {
            @Override
            public void at(int i) {
                if (i >= ids.length) {
                    allGrounds = true;
                    d.rebuild(Deck.TUNE);
                    return;
                }
                h.look().backdrop = ids[i];
                changed();
            }
        });

        final LinearLayout wells = k.column();
        col.addView(k.segments(new String[]{"Colours from the cover", "My own"}, null, h.look().customColors ? 1 : 0, new Kit.Pick() {
            @Override
            public void at(int i) {
                h.look().customColors = i == 1;
                wells.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
                changed();
            }
        }), k.wide(14));
        fillWells(wells);
        wells.setVisibility(h.look().customColors ? View.VISIBLE : View.GONE);
        col.addView(wells, Kit.wide());
        Kit.Group g = k.group();
        knobs(g, "background");
        col.addView(g, k.wide(12));
    }

    private int well(int i) {
        return i == 0 ? h.look().c0 : i == 1 ? h.look().c1 : h.look().c2;
    }

    private void setWell(int i, int c) {
        if (i == 0) h.look().c0 = c;
        else if (i == 1) h.look().c1 = c;
        else h.look().c2 = c;
    }

    private void fillWells(final LinearLayout box) {
        box.removeAllViews();
        LinearLayout row = k.rowBox();
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            View w = new View(k.c);
            w.setBackground(new Shape(well(i), s.px(s.expressive ? 18 : 8)).stroke(com.dhruv.lyricmotion.ui.Skin.alpha(s.text, 0.16f), s.px(1)));
            w.setClickable(true);
            w.setContentDescription(Tr.f("Colour %s", i + 1));
            w.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickColour(idx, box);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, k.dp(56), 1f);
            if (i > 0) lp.leftMargin = k.dp(8);
            row.addView(w, lp);
        }
        box.addView(row, k.wide(12));
        HorizontalScrollView hs = strip();
        LinearLayout ps = k.rowBox();
        for (int i = 0; i < Backdrop.PRESET_NAMES.length; i++) {
            final int[] c = Backdrop.PRESETS[i];
            Press b = k.chip(Backdrop.PRESET_NAMES[i]);
            b.tap(new Runnable() {
                @Override
                public void run() {
                    for (int q = 0; q < 3; q++) setWell(q, c[q] | 0xFF000000);
                    fillWells(box);
                    changed();
                }
            });
            android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{c[0] | 0xFF000000, c[1] | 0xFF000000, c[2] | 0xFF000000});
            dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dot.setSize(k.dp(18), k.dp(18));
            b.labelView().setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null);
            b.labelView().setCompoundDrawablePadding(k.dp(8));
            LinearLayout.LayoutParams lp = Kit.wrap();
            if (i > 0) lp.leftMargin = k.dp(8);
            ps.addView(b, lp);
        }
        hs.addView(ps);
        box.addView(hs, k.wide(8));
    }

    /** Hue, strength and light as sliders, plus the exact value for people who have one. */
    private void pickColour(final int idx, final LinearLayout wells) {
        final int before = well(idx);
        final Sheet sh = new Sheet(k, Tr.f("Colour %s", idx + 1), null);
        final float[] hsl = Palette.toHsl(before);
        final View show = new View(k.c);
        final Shape sw = new Shape(before, s.px(s.expressive ? 22 : 10));
        show.setBackground(sw);
        sh.body.addView(show, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, k.dp(72)));
        final android.widget.EditText hex = d.field(hex(before), "#RRGGBB");
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final boolean[] typing = {false};
        final Kit.Group g = k.group();
        String[] names = {"Hue", "Strength", "Light"};
        final Dial[] dials = new Dial[3];
        for (int i = 0; i < 3; i++) {
            final int q = i;
            View row = k.slider(names[i], null, 0f, 1f, hsl[i], hsl[i], i == 0 ? new Kit.Format() {
                @Override
                public String of(float v) {
                    return Math.round(v * 360f) + "\u00B0";
                }
            } : Kit.PERCENT, new Dial.OnMove() {
                @Override
                public void at(float v, boolean done) {
                    hsl[q] = v;
                    int c = Palette.fromHsl(hsl[0], hsl[1], hsl[2]);
                    sw.fill(c);
                    if (!typing[0]) hex.setText(hex(c));
                    setWell(idx, c);
                    h.show();
                }
            });
            g.row(row);
            dials[i] = (Dial) ((LinearLayout) row).getChildAt(1);
        }
        sh.body.addView(g, k.wide(12));
        sh.body.addView(hex, k.wide(12));
        hex.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                String v = e.toString().trim();
                if (!hex.hasFocus() || !v.matches("#?[0-9A-Fa-f]{6}")) return;
                int c = 0xFF000000 | Integer.parseInt(v.replace("#", ""), 16);
                if (c == well(idx)) return;
                typing[0] = true;
                float[] n = Palette.toHsl(c);
                for (int i = 0; i < 3; i++) {
                    hsl[i] = n[i];
                    dials[i].set(n[i]);
                }
                sw.fill(c);
                setWell(idx, c);
                h.show();
                typing[0] = false;
            }
        });
        final boolean[] keep = {false};
        sh.button(Press.PLAIN, "Cancel", null).button(Press.FILLED, "Use", new Runnable() {
            @Override
            public void run() {
                keep[0] = true;
                fillWells(wells);
                changed();
            }
        });
        sh.dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface x) {
                if (keep[0]) return;
                setWell(idx, before);
                h.show();
            }
        });
        sh.show();
    }

    private static String hex(int c) {
        return String.format(java.util.Locale.US, "#%06X", c & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ extras

    private void extrasPart(LinearLayout col) {
        mark(col, "Extras");
        Kit.Group g = k.group();
        g.row(flag("cover", "Cover art", "A small cover on the stage"));
        g.row(flag("vinyl", "Turning record", "The cover sits on a record that turns while it plays"));
        g.row(flag("caption", "Subtitle", "The whole line, small, under the layout"));
        col.addView(g, Kit.wide());
        Press b = k.button(Press.TONAL, R.drawable.ic_undo, "Put every control back to normal", new Runnable() {
            @Override
            public void run() {
                Look l = new Look();
                l.name = h.look().name;
                l.mode = h.look().mode;
                d.replace(l);
            }
        });
        col.addView(b, k.wide(20));
    }

    // ------------------------------------------------------------------ keeping up

    private void changed() {
        d.settle();
        d.looks().lookReplaced();
        // the small pictures show the current look; refresh them once the hand has rested
        if (!picturesDue && sv != null) {
            picturesDue = true;
            sv.postDelayed(new Runnable() {
                @Override
                public void run() {
                    picturesDue = false;
                    for (Runnable r : pictures) r.run();
                }
            }, 500);
        }
    }

    @Override
    void lookReplaced() {
        if (d.tab() == Deck.TUNE) d.rebuild(Deck.TUNE);
        else stale = true;
    }

    @Override
    void songChanged() {
        lookReplaced();
    }

    boolean isStale() {
        return stale;
    }
}
