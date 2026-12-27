package com.dhruv.lyricmotion;

import android.graphics.Bitmap;

/** What is playing right now (from the media session). */
public final class TrackInfo {
    public final String title;
    public final String artist;
    public final String album;
    public final long durationMs;
    public final Bitmap art;
    public final String pkg;
    public final String genre;

    public TrackInfo(String title, String artist, String album, long durationMs, Bitmap art, String pkg) {
        this(title, artist, album, durationMs, art, pkg, "");
    }

    public TrackInfo(String title, String artist, String album, long durationMs, Bitmap art, String pkg, String genre) {
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.album = album == null ? "" : album;
        this.durationMs = durationMs;
        this.art = art;
        this.pkg = pkg == null ? "" : pkg;
        this.genre = genre == null ? "" : genre;
    }

    public String key() {
        return (artist + "|" + title).toLowerCase(java.util.Locale.ROOT);
    }

    public TrackInfo withArt(Bitmap newArt) {
        return new TrackInfo(title, artist, album, durationMs, newArt, pkg, genre);
    }
}
