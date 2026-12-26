package com.dhruv.lyricmotion;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Does no work itself: it only exists so the app can appear in "Notification access" and be
 * allowed to read the active media session. Its one extra job is a fallback album-art source:
 * the large icon of the player's notification.
 */
public class NowPlayingListener extends NotificationListenerService {
    private static volatile NowPlayingListener instance;

    @Override
    public void onListenerConnected() {
        instance = this;
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** Largest notification icon bitmap posted by the given package, or null. */
    public static Bitmap artFor(String pkg) {
        NowPlayingListener s = instance;
        if (s == null || pkg == null) return null;
        try {
            StatusBarNotification[] list = s.getActiveNotifications();
            if (list == null) return null;
            for (StatusBarNotification n : list) {
                if (!pkg.equals(n.getPackageName())) continue;
                Notification notif = n.getNotification();
                if (notif == null || notif.getLargeIcon() == null) continue;
                Drawable d = notif.getLargeIcon().loadDrawable(s);
                if (d == null) continue;
                if (d instanceof BitmapDrawable) return ((BitmapDrawable) d).getBitmap();
                int dw = Math.max(1, d.getIntrinsicWidth());
                int dh = Math.max(1, d.getIntrinsicHeight());
                Bitmap bmp = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, dw, dh);
                d.draw(c);
                return bmp;
            }
        } catch (Throwable ignored) {
            // access revoked or notification gone: caller falls back to no artwork
        }
        return null;
    }
}
