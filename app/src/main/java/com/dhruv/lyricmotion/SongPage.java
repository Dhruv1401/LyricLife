package com.dhruv.lyricmotion;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.TapTempo;
import com.dhruv.lyricmotion.ui.Kit;
import com.dhruv.lyricmotion.ui.Press;
import com.dhruv.lyricmotion.ui.Sheet;
import com.dhruv.lyricmotion.ui.Skin;
import com.dhruv.lyricmotion.ui.Spring;
import com.dhruv.lyricmotion.ui.Tr;

import java.util.List;

/** Everything about the song that is playing: its lyrics, their timing and its beat. */
final class SongPage extends Deck.Page {
    static final int REQ_LRC = 51;
    private static final float REACTION = 0.12f;     // a tap comes this long after the ear hears it

    private TextView status, syncValue, bpm, bpmNote;
    private Press nextLine;
    private BeatDot dot;
    private int target = -1;
    private final TapTempo taps = new TapTempo();
    private BeatGrid shownBeat;

    SongPage(Deck d) {
        super(d);
    }

    @Override
    View build() {
        ScrollView sv = new ScrollView(k.c);
        LinearLayout col = d.scroll(sv);
        final TrackInfo t = h.song();
        if (t == null) {
            empty(col);
            return sv;
        }

        status = k.oneLine(k.text(h.lyricsNote(), 14, s.label(), s.accent));
        status.setPadding(k.dp(4), k.dp(8), k.dp(4), 0);
        col.addView(status, Kit.wide());

        // ---- lyrics
        TextView lh = k.heading("Lyrics");
        lh.setPadding(k.dp(4), k.dp(12), k.dp(4), k.dp(8));
        col.addView(lh);
        Kit.Group g = k.group();
        g.row(k.action(R.drawable.ic_search, "Search for better lyrics", "Pick the right version from the results", null, new Runnable() {
            @Override
            public void run() {
                openSearch();
            }
        }));
        g.row(k.action(R.drawable.ic_file, "Open a lyrics file", ".lrc, .ttml or plain text", null, new Runnable() {
            @Override
            public void run() {
                pickFile();
            }
        }));
        g.row(k.action(R.drawable.ic_paste, "Paste lyrics", "With or without timings", null, new Runnable() {
            @Override
            public void run() {
                paste();
            }
        }));
        if (h.lines().length > 1) g.row(k.action(R.drawable.ic_tune, "Time the lines yourself", "Press once as each line begins. For songs nobody has timed yet", null, new Runnable() {
            @Override
            public void run() {
                tapLines(t);
            }
        }));
        if (h.repo().hasManual(t)) g.row(k.action(R.drawable.ic_undo, "Use automatic lyrics", "Forget the ones you chose for this song", null, new Runnable() {
            @Override
            public void run() {
                h.repo().clearManual(t);
                h.manualDropped();
                d.rebuild(Deck.SONG);
            }
        }));
        g.row(k.action(R.drawable.ic_refresh, "Look again", "Ask every source once more", null, new Runnable() {
            @Override
            public void run() {
                h.reloadLyrics();
            }
        }));
        col.addView(g, Kit.wide());

        // ---- timing
        col.addView(k.heading("Timing"));
        LinearLayout box = card();
        LinearLayout row = k.rowBox();
        row.addView(step("Earlier", -0.1f), Kit.fill(1f));
        syncValue = k.text("", 20, s.title(), s.text);
        syncValue.setGravity(Gravity.CENTER);
        syncValue.setFontFeatureSettings("tnum");
        syncValue.setMinHeight(k.dp(48));
        syncValue.setContentDescription(Tr.t("Reset timing"));
        syncValue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setSync(0f);
            }
        });
        row.addView(syncValue, Kit.fill(1.2f));
        row.addView(step("Later", 0.1f), Kit.fill(1f));
        box.addView(row, Kit.wide());
        TextView n = k.note("Words appear before they are sung? Press Later. After? Press Earlier. Or press this as the line begins:");
        n.setPadding(k.dp(2), k.dp(12), k.dp(2), k.dp(10));
        box.addView(n);
        nextLine = new Press(s, k.c, Press.SOFT).label("\u2026", 14.5f).pad(16, 0);
        nextLine.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                // the moment of touching is what counts, not the moment of letting go
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touched = true;
                    lineStartsNow();
                }
                return false;
            }
        });
        nextLine.tap(new Runnable() {
            @Override
            public void run() {
                if (!touched) lineStartsNow();      // from TalkBack or a keyboard
                touched = false;
            }
        });
        box.addView(nextLine, Kit.wide());
        col.addView(box, Kit.wide());
        readSync();

        // ---- beat
        col.addView(k.heading("Beat"));
        LinearLayout beat = card();
        LinearLayout br = k.rowBox();
        dot = new BeatDot(s, k.c);
        br.addView(dot, new LinearLayout.LayoutParams(k.dp(44), k.dp(44)));
        LinearLayout bt = k.column();
        bpm = k.text("", 20, s.title(), s.text);
        bpm.setFontFeatureSettings("tnum");
        bpmNote = k.note("");
        bt.addView(bpm);
        bt.addView(bpmNote);
        LinearLayout.LayoutParams bl = Kit.fill(1f);
        bl.leftMargin = k.dp(12);
        br.addView(bt, bl);
        beat.addView(br, Kit.wide());
        final Press pad = new Press(s, k.c, Press.TONAL).label("Tap along with the beat", 15);
        pad.setMinimumHeight(k.dp(84));
        pad.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touched = true;
                    tap(pad);
                }
                return false;
            }
        });
        pad.tap(new Runnable() {
            @Override
            public void run() {
                if (!touched) tap(pad);
                touched = false;
            }
        });
        beat.addView(pad, k.wide(12));
        LinearLayout tools = k.rowBox();
        tools.addView(k.button(Press.PLAIN, 0, "Half", new Runnable() {
            @Override
            public void run() {
                scaleBeat(0.5f);
            }
        }), Kit.fill(1f));
        tools.addView(k.button(Press.PLAIN, 0, "Double", new Runnable() {
            @Override
            public void run() {
                scaleBeat(2f);
            }
        }), Kit.fill(1f));
        tools.addView(k.button(Press.PLAIN, 0, "Automatic", new Runnable() {
            @Override
            public void run() {
                taps.reset();
                pad.label("Tap along with the beat", 15);
                h.store().setBeat(key(), null);
                h.beatChanged();
                readBeat();
            }
        }), Kit.fill(1.2f));
        beat.addView(tools, k.wide(4));
        col.addView(beat, Kit.wide());
        shownBeat = null;
        readBeat();
        return sv;
    }

    private LinearLayout card() {
        LinearLayout b = k.column();
        b.setBackground(s.expressive ? new com.dhruv.lyricmotion.ui.Shape(s.card, s.px(s.cardR))
                : new com.dhruv.lyricmotion.ui.Shape(s.card, s.px(s.cardR)).stroke(s.line, Math.max(1f, s.px(0.75f))));
        b.setPadding(k.dp(14), k.dp(14), k.dp(14), k.dp(14));
        return b;
    }

    private void empty(LinearLayout col) {
        status = null;
        nextLine = null;
        dot = null;
        TextView t = k.text("Nothing is playing", 20, s.title(), s.text);
        t.setPadding(k.dp(4), k.dp(20), k.dp(4), k.dp(6));
        col.addView(t);
        TextView n = k.note("Start a song in any music app. Its lyrics, timing and beat can then be corrected here, and the corrections are remembered.");
        n.setPadding(k.dp(4), 0, k.dp(4), k.dp(16));
        col.addView(n);
        col.addView(k.button(Press.FILLED, R.drawable.ic_play, "Play the demo song", new Runnable() {
            @Override
            public void run() {
                h.startDemo();
            }
        }), Kit.wrap());
    }

    private String key() {
        return h.song() == null ? null : h.song().key();
    }

    @Override
    void songChanged() {
        target = -1;
        taps.reset();
        d.rebuild(Deck.SONG);
    }

    void lyricsChanged() {
        target = -1;
        d.rebuild(Deck.SONG);
    }

    // ------------------------------------------------------------------ timing

    private boolean touched;

    private String syncKey() {
        return "sync_" + key().hashCode();
    }

    private float sync() {
        return key() == null ? 0f : h.prefs().getFloat(syncKey(), 0f);
    }

    /** What the headphones add: heard later than the player says. */
    private float latency() {
        return h.prefs().getFloat("latency", 0f);
    }

    private Press step(String name, final float by) {
        Press b = new Press(s, k.c, Press.TONAL).label(name, 14);
        b.tap(new Runnable() {
            @Override
            public void run() {
                setSync(sync() + by);
            }
        });
        return b;
    }

    private void setSync(float v) {
        if (key() == null) return;
        v = Math.round(Math.max(-15f, Math.min(15f, v)) * 100f) / 100f;
        h.prefs().edit().putFloat(syncKey(), v).apply();
        h.syncChanged();
        readSync();
    }

    private void readSync() {
        float v = sync();
        syncValue.setText(Math.abs(v) < 0.005f ? Tr.t("In time") : Tr.f(v > 0 ? "%s s later" : "%s s earlier", String.format(java.util.Locale.US, "%.2f", Math.abs(v))));
        syncValue.setTextSize(Math.abs(v) < 0.005f ? 18 : 15);
        syncValue.setTextColor(Math.abs(v) < 0.005f ? s.sub : s.accent);
    }

    /** The next line that has not begun yet, for the "press as it begins" button. */
    private void aim() {
        LyricLine[] ls = h.lines();
        float t = h.position() - latency() - sync();
        int i = 0;
        while (i < ls.length && ls[i].start < t - 0.35f) i++;
        if (i == target) return;
        target = i;
        nextLine.label(i < ls.length ? "\u201C" + ls[i].text + "\u201D" : "No more lines", 14.5f);
        nextLine.setEnabled(i < ls.length);
    }

    private void lineStartsNow() {
        LyricLine[] ls = h.lines();
        if (target < 0 || target >= ls.length || !h.playing()) {
            if (!h.playing()) d.toast("Start the song first");
            return;
        }
        nextLine.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        setSync(h.position() - latency() - REACTION - ls[target].start);
    }

    // ------------------------------------------------------------------ beat

    private void tap(Press pad) {
        if (!h.playing()) {
            d.toast("Start the song first, then tap along");
            return;
        }
        taps.tap(h.position() - latency());
        BeatGrid g = taps.grid();
        if (g.known()) {
            h.store().setBeat(key(), g);
            h.beatChanged();
            pad.label("Keep going to make it more exact", 15);
        } else pad.label(Tr.f("Tap %s more", 4 - Math.min(3, taps.count())), 15);
        readBeat();
    }

    private void scaleBeat(float by) {
        BeatGrid g = h.beat();
        if (!g.known()) return;
        float v = g.bpm * by;
        if (v < 40f || v > 240f) return;
        h.store().setBeat(key(), new BeatGrid(v, g.anchorSec, 1f, BeatGrid.SRC_TAP));
        h.beatChanged();
        readBeat();
    }

    private void readBeat() {
        BeatGrid g = h.beat();
        if (shownBeat != null && g.source == shownBeat.source && g.known() == shownBeat.known() && Math.abs(g.bpm - shownBeat.bpm) < 0.4f) return;
        shownBeat = g;
        if (!g.known()) {
            bpm.setText(Tr.t("No steady beat known"));
            bpmNote.setText(Tr.t("The words set the pace. Tap along to add the beat."));
        } else {
            bpm.setText(Math.round(g.bpm) + " BPM");
            bpmNote.setText(Tr.t(g.source == BeatGrid.SRC_TAP ? "From your taps, for this song"
                    : g.source == BeatGrid.SRC_AUDIO ? "Heard in the music" : "Worked out from the lyrics"));
        }
    }

    @Override
    void tick() {
        if (status == null || h.song() == null) return;
        String n = h.lyricsNote();
        if (!n.contentEquals(status.getText())) status.setText(n);
        aim();
        readBeat();
        dot.at(h.beat(), h.position(), h.playing());
    }

    /** A dot that lands on every beat, so a wrong tempo can be seen at once. */
    private static final class BeatDot extends View {
        private final Skin s;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Spring hit;
        private long last = Long.MIN_VALUE;
        private boolean known;

        BeatDot(Skin skin, android.content.Context c) {
            super(c);
            s = skin;
            hit = new Spring(0f, new float[]{180f, 1f}, new Spring.Sink() {
                @Override
                public void at(float v) {
                    invalidate();
                }
            });
        }

        void at(BeatGrid g, float sec, boolean playing) {
            if (known != g.known()) {
                known = g.known();
                invalidate();
            }
            if (!known || !playing) return;
            long i = g.index(sec);
            if (i != last) {
                last = i;
                hit.snap(1f);
                hit.to(0f);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), k = Math.max(0f, hit.value());
            p.setColor(s.high);
            c.drawCircle(w / 2f, w / 2f, w / 2f, p);
            p.setColor(known ? s.accent : s.faint);
            c.drawCircle(w / 2f, w / 2f, w * (0.13f + 0.20f * k), p);
        }
    }

    // ------------------------------------------------------------------ bringing lyrics in

    void openSearch() {
        final TrackInfo t = h.song();
        if (t == null) {
            d.toast("Play a song first");
            return;
        }
        final Sheet sh = new Sheet(k, "Search lyrics", null);
        final android.widget.EditText et = d.field((t.title + " " + t.artist).trim(), "Song and artist");
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout row = k.rowBox();
        row.addView(et, Kit.fill(1f));
        final LinearLayout results = k.column();
        final int[] turn = {0};
        final Runnable go = new Runnable() {
            @Override
            public void run() {
                String q = et.getText().toString().trim();
                if (q.isEmpty()) return;
                results.removeAllViews();
                TextView w = k.note("Searching\u2026");
                w.setPadding(k.dp(4), k.dp(16), 0, k.dp(16));
                results.addView(w);
                final int mine = ++turn[0];
                h.repo().search(q, new LyricsRepository.SearchCallback() {
                    @Override
                    public void onResults(List<LyricsRepository.Match> m) {
                        // the sheet or the whole screen may be gone by the time the answer comes
                        if (mine != turn[0] || !sh.dialog.isShowing()) return;
                        show(results, m, t, sh);
                    }
                });
            }
        };
        Press b = new Press(s, k.c, Press.FILLED).icon(R.drawable.ic_search, 22).named("Search").tap(go);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(k.dp(56), k.dp(52));
        lp.leftMargin = k.dp(8);
        row.addView(b, lp);
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int a, android.view.KeyEvent e) {
                go.run();
                return true;
            }
        });
        sh.body.addView(row, Kit.wide());
        sh.body.addView(results, k.wide(12));
        sh.show();
        go.run();
    }

    private void show(LinearLayout box, List<LyricsRepository.Match> all, final TrackInfo t, final Sheet sh) {
        box.removeAllViews();
        if (all.isEmpty()) {
            TextView n = k.note("Nothing found. Try only the song title, or check your connection.");
            n.setPadding(k.dp(4), k.dp(16), 0, k.dp(16));
            box.addView(n);
            return;
        }
        Kit.Group g = k.group();
        for (final LyricsRepository.Match m : all) {
            String kind = Tr.t(m.wordTimed ? "Word by word" : m.synced ? "Line by line" : "No timing");
            String len = m.durationSec > 0 ? "  \u00B7  " + (int) (m.durationSec / 60) + ":" + String.format(java.util.Locale.US, "%02d", (int) (m.durationSec % 60)) : "";
            g.row(k.action(0, m.title, m.artist + "\n" + kind + len, null, new Runnable() {
                @Override
                public void run() {
                    LyricsRepository.Result r = h.repo().pin(t, m);
                    sh.dialog.dismiss();
                    used(t, r);
                }
            }));
        }
        box.addView(g, Kit.wide());
    }

    private void used(TrackInfo t, LyricsRepository.Result r) {
        if (r == null) {
            d.toast("There are no usable lines in that");
            return;
        }
        if (h.song() == null || !h.song().key().equals(t.key())) {       // the music moved on meanwhile
            d.toast(Tr.f("Saved for \u201C%s\u201D", t.title));
            return;
        }
        h.reloadLyrics();
        d.toast(r.synced ? "Using these lyrics" : "Using these lyrics. They have no timing, so it is estimated");
    }

    /** The song a file is being picked for; the screen may be built again while the picker is open. */
    private static TrackInfo pickedFor;

    private void pickFile() {
        pickedFor = h.song();
        try {
            h.activity().startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_LRC);
        } catch (Exception e) {
            d.toast("This phone has no file picker");
        }
    }

    private void paste() {
        final TrackInfo t = h.song();
        final Sheet sh = new Sheet(k, "Paste lyrics", "Lines like [00:12.34] keep their timing. Without them the timing is estimated.");
        final android.widget.EditText et = d.field("", "[00:12.34] First line");
        et.setSingleLine(false);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(6);
        et.setMaxLines(12);
        et.setGravity(Gravity.TOP);
        sh.body.addView(et, Kit.wide());
        sh.button(Press.PLAIN, "Cancel", null).button(Press.FILLED, "Use", new Runnable() {
            @Override
            public void run() {
                if (!et.getText().toString().trim().isEmpty()) used(t, h.repo().saveManual(t, et.getText().toString()));
            }
        });
        sh.show();
    }

    /** Plain lyrics become timed ones: the song plays, and each press marks the beginning of a line. */
    private void tapLines(final TrackInfo t) {
        final java.util.ArrayList<LyricLine> ls = new java.util.ArrayList<>();
        for (LyricLine l : h.lines()) if (!l.text.trim().isEmpty()) ls.add(l);
        final float[] at = new float[ls.size()];
        final int[] i = {0};
        final Sheet sh = new Sheet(k, "Time the lines yourself", "Start the song from the beginning, then press as each line is sung.");
        final TextView done = k.text("", 14, s.body(), s.faint), now = k.text("", 24, s.title(), s.text), then = k.text("", 15, s.body(), s.sub);
        now.setPadding(0, k.dp(6), 0, k.dp(6));
        now.setMinLines(2);
        sh.body.addView(done);
        sh.body.addView(now);
        sh.body.addView(then);
        final Press pad = new Press(s, k.c, Press.FILLED).label("This line begins", 16);
        pad.setMinimumHeight(k.dp(96));
        final Runnable read = new Runnable() {
            @Override
            public void run() {
                boolean end = i[0] >= ls.size();
                done.setText(i[0] == 0 ? " " : ls.get(i[0] - 1).text);
                now.setText(end ? Tr.t("That was the last line") : ls.get(i[0]).text);
                then.setText(i[0] + 1 < ls.size() ? ls.get(i[0] + 1).text : " ");
                pad.label(end ? "Save the timing" : "This line begins", 16);
            }
        };
        final Runnable save = new Runnable() {
            @Override
            public void run() {
                StringBuilder b = new StringBuilder();
                for (int q = 0; q < i[0]; q++) {
                    int cs = Math.max(0, Math.round(at[q] * 100f));
                    b.append(String.format(java.util.Locale.ROOT, "[%02d:%02d.%02d]", cs / 6000, cs / 100 % 60, cs % 100)).append(ls.get(q).text).append('\n');
                }
                sh.dialog.dismiss();
                h.prefs().edit().remove("sync_" + t.key().hashCode()).apply();
                h.syncChanged();
                used(t, h.repo().saveManual(t, b.toString()));
            }
        };
        pad.tap(new Runnable() {
            @Override
            public void run() {
                if (i[0] >= ls.size()) {
                    save.run();
                    return;
                }
                if (!h.playing()) {
                    d.toast("Start the song first");
                    return;
                }
                float x = h.position() - latency() - REACTION;
                if (i[0] > 0 && x <= at[i[0] - 1]) x = at[i[0] - 1] + 0.05f;
                at[i[0]++] = x;
                read.run();
            }
        });
        sh.body.addView(pad, k.wide(14));
        LinearLayout row = k.rowBox();
        row.addView(k.button(Press.PLAIN, R.drawable.ic_undo, "One back", new Runnable() {
            @Override
            public void run() {
                if (i[0] > 0) i[0]--;
                read.run();
            }
        }), Kit.fill(1f));
        row.addView(k.button(Press.PLAIN, 0, "From the beginning", new Runnable() {
            @Override
            public void run() {
                i[0] = 0;
                h.jump(-h.position());
                if (!h.playing()) h.play();
                read.run();
            }
        }), Kit.fill(1.4f));
        sh.body.addView(row, k.wide(6));
        read.run();
        sh.show();
    }

    @Override
    boolean onFile(int code, Uri uri) {
        if (code != REQ_LRC) return false;
        TrackInfo t = pickedFor != null ? pickedFor : h.song();
        pickedFor = null;
        byte[] text = Files.bytes(h.activity(), uri, 1024 * 1024);
        if (t == null || text == null) d.toast("Could not read that file");
        else used(t, h.repo().saveManual(t, text));
        return true;
    }
}
