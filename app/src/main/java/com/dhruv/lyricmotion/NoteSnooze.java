package com.dhruv.lyricmotion;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The notification was swiped away, or "Hide for 2 h" was pressed: stay quiet for two hours. */
public final class NoteSnooze extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null) return;
        c.getSharedPreferences("lyricmotion", Context.MODE_PRIVATE).edit()
                .putLong("lineNoteSnooze", com.dhruv.lyricmotion.core.NoteText.snoozeUntil(System.currentTimeMillis())).apply();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(LineNote.ID);
    }
}
