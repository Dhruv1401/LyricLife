package com.dhruv.lyricmotion;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * One quiet, ongoing notification that carries the line being sung, so the words are in the shade
 * and on the lock screen without a player in the way. It never makes a sound and never brings a
 * head-up card: the channel is low importance and the notification is silent.
 */
final class LineNote {
    private static final String CHANNEL = "line";
    private static final int ID = 7101;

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

    /** Shows the line; does nothing when nothing changed. Empty text hides the notification. */
    void show(String title, String body) {
        if (nm == null) return;
        String t = title == null ? "" : title;
        String b = body == null ? "" : body;
        if (b.trim().isEmpty()) {
            hide();
            return;
        }
        String key = t + "\u0000" + b;
        if (key.equals(last)) return;
        last = key;
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_lyrics)
                .setContentTitle(b)
                .setSubText(t)
                .setStyle(new Notification.BigTextStyle().bigText(b))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setContentIntent(pi)
                .build();
        try {
            nm.notify(ID, n);
        } catch (SecurityException e) {
            last = "";      // no permission: stay quiet rather than crash
        }
    }

    void hide() {
        last = "";
        if (nm != null) nm.cancel(ID);
    }
}
