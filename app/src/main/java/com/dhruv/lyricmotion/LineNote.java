package com.dhruv.lyricmotion;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.widget.RemoteViews;

/**
 * One quiet notification that carries the line being sung. Two looks: plain text, or a now-playing
 * card with the cover, the song's colour and a progress bar. It never makes a sound and never brings
 * a head-up card. Swiping it away (or "Hide for 2 h") keeps it quiet for two hours.
 */
final class LineNote {
    static final String CHANNEL = "line";
    static final int ID = 7101;
    static final int STYLE_PLAIN = 0, STYLE_CARD = 1;

    private final Context ctx;
    private final NotificationManager nm;
    private String last = "";

    LineNote(Context c) {
        ctx = c.getApplicationContext();
        nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Line on screen", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
    }

    /**
     * Shows the line. card: the drawn card — song colours, the look's lyric face, a pill progress
     * line — instead of plain text. permille is 0..1000 or -1 when there is no length.
     */
    void show(String title, String line, String trans, Bitmap art, int permille, boolean card,
              int[] accents, Typeface display, Typeface meta, String fontKey) {
        if (nm == null) return;
        String t = title == null ? "" : title;
        String l = line == null ? "" : line.trim();
        String tr = trans == null ? "" : trans.trim();
        if (tr.equalsIgnoreCase(l)) tr = "";
        String body = l.isEmpty() ? tr : (tr.isEmpty() ? l : l + "\n" + tr);
        if (body.isEmpty()) {
            hide();
            return;
        }
        int step = card && permille >= 0 ? permille / 10 : -1;
        String key = t + "\u0000" + body + "\u0000" + (card ? 1 : 0) + "\u0000" + step + "\u0000"
                + (art == null ? 0 : System.identityHashCode(art)) + "\u0000"
                + (accents == null ? 0 : accents[0] ^ accents[1] ^ accents[2]) + "\u0000" + fontKey;
        if (key.equals(last)) return;
        last = key;

        PendingIntent open = PendingIntent.getActivity(ctx, 0,
                new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent snooze = PendingIntent.getBroadcast(ctx, 1, new Intent(ctx, NoteSnooze.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_lyrics)
                .setContentIntent(open)
                .setDeleteIntent(snooze)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setPriority(Notification.PRIORITY_LOW)
                .setSortKey("zz-line")
                .setContentTitle(l.isEmpty() ? tr : l)
                .setSubText(t);
        if (!l.isEmpty() && !tr.isEmpty()) b.setContentText(tr);
        if (card && accents != null && accents.length >= 3) {
            int w = Math.max(320, ctx.getResources().getDisplayMetrics().widthPixels - dp(12));
            RemoteViews small = new RemoteViews(ctx.getPackageName(), R.layout.line_note_card);
            small.setImageViewBitmap(R.id.line_note_image,
                    NoteCard.render(ctx, w, false, accents, art, t, l, tr, display, meta, permille));
            RemoteViews big = new RemoteViews(ctx.getPackageName(), R.layout.line_note_card);
            big.setImageViewBitmap(R.id.line_note_image,
                    NoteCard.render(ctx, w, true, accents, art, t, l, tr, display, meta, permille));
            b.setCustomContentView(small);
            b.setCustomBigContentView(big);
        }
        // plain text: the title is the line and the text is the translation; no BigTextStyle, because
        // the collapsed row would show the same line twice (once as the title, once as the big text)
        try {
            nm.notify(ID, b.build());
        } catch (SecurityException e) {
            last = "";      // no permission: stay quiet rather than crash
        }
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    void hide() {
        last = "";
        if (nm != null) nm.cancel(ID);
    }
}
