package com.dhruv.lyricmotion;

import android.app.Activity;
import android.content.SharedPreferences;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.Look;
import com.dhruv.lyricmotion.core.LyricLine;
import com.dhruv.lyricmotion.core.Palette;
import com.dhruv.lyricmotion.core.Vibe;

/** What the control deck needs from the stage behind it. */
interface DeckHost {
    Activity activity();

    SharedPreferences prefs();

    LookStore store();

    LyricsRepository repo();

    /** the playing song, or null */
    TrackInfo song();

    LyricLine[] lines();

    /** one line on what was found: "Word by word · LRCLIB" */
    String lyricsNote();

    Palette palette();

    /** the song's mood before a look is applied to it */
    Vibe mood();

    float position();

    boolean playing();

    void play();

    void skip(int dir);

    /** move within the song, in seconds */
    void jump(float by);

    BeatGrid beat();

    /** the look on the stage; edit it, then call show() while dragging and commit() when done */
    Look look();

    void show();

    void commit();

    void reloadLyrics();

    /** The lyrics chosen by hand are gone: go back to what was found before. */
    void manualDropped();

    void syncChanged();

    void beatChanged();

    /** something in the App tab changed */
    void settingsChanged();

    void skinChanged();

    void startDemo();

    /** Ask GitHub for a newer release; manual is true when the user pressed the row. */
    void checkUpdates(boolean manual);

    /** Build the App page again, so a row shows the choice that was just made. */
    void refreshApp();

    void closeDeck();
}
