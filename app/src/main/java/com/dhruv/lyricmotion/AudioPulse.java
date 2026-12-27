package com.dhruv.lyricmotion;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;

import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.BeatTracker;

/**
 * Listens to what the phone is playing (Visualizer on the output mix) and passes short snapshots to
 * {@link BeatTracker}. Nothing is stored or sent. Some phones and players give no sound here; then
 * hasSignal() stays false and there is simply no beat.
 */
public final class AudioPulse {
    /** Snapshots overlap at this pace, so no drum hit falls between two of them. */
    private static final long STEP_MS = 10;
    private static final long SILENT_MS = 4000;

    private final BeatTracker tracker = new BeatTracker();
    private volatile Thread worker;
    private volatile long heardAt;

    // where the song is, told by the main thread and extended here
    private final Object lock = new Object();
    private double songSec;
    private long songAt;
    private boolean moving;

    /** Needs RECORD_AUDIO; returns false (never throws) when unavailable. */
    public boolean start(Context ctx) {
        if (worker != null) return true;
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
        final Visualizer v;
        try {
            v = new Visualizer(0);
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            return false;       // the phone does not allow it
        }
        try {
            v.setCaptureSize(Math.min(1024, Visualizer.getCaptureSizeRange()[1]));
            v.setEnabled(true);
        } catch (RuntimeException e) {
            v.release();
            return false;
        }
        Thread t = new Thread("audio-pulse") {
            @Override
            public void run() {
                listen(v);
            }
        };
        t.setPriority(Thread.NORM_PRIORITY + 1);
        worker = t;
        t.start();
        return true;
    }

    private void listen(Visualizer v) {
        try {
            byte[] wave = new byte[v.getCaptureSize()];
            float hz = v.getSamplingRate() / 1000f;         // Android reports milliHertz
            while (worker == Thread.currentThread()) {
                if (v.getWaveForm(wave) == Visualizer.SUCCESS) {
                    long now = SystemClock.elapsedRealtime();
                    if (loud(wave)) heardAt = now;
                    double at;
                    synchronized (lock) {
                        at = songSec + (moving ? (now - songAt) / 1000.0 : 0);
                    }
                    tracker.feed(wave, wave.length, hz, at);
                }
                Thread.sleep(STEP_MS);
            }
        } catch (InterruptedException e) {
            // stopped
        } catch (RuntimeException e) {
            android.util.Log.w("LyricMotion", "listening ended", e);
        } finally {
            try {
                v.setEnabled(false);
            } catch (RuntimeException e) {
                // the audio service went away; release() below is all that is left to do
            }
            v.release();
            if (worker == Thread.currentThread()) worker = null;
        }
    }

    private static boolean loud(byte[] wave) {
        for (byte b : wave) if (Math.abs((b & 0xFF) - 128) > 2) return true;
        return false;
    }

    public void stop() {
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    /** Call often from the main thread: the song's position now, and whether it is running. */
    public void songTime(double sec, boolean running) {
        synchronized (lock) {
            songSec = sec;
            songAt = SystemClock.elapsedRealtime();
            moving = running;
        }
    }

    /** Another song: what was learned about the last one no longer holds. */
    public void newSong() {
        tracker.reset();
    }

    public boolean isRunning() {
        return worker != null;
    }

    /** Sound arrived in the last few seconds. */
    public boolean hasSignal() {
        return isRunning() && heardAt > 0 && SystemClock.elapsedRealtime() - heardAt < SILENT_MS;
    }

    public BeatGrid grid() {
        return isRunning() ? tracker.grid() : BeatGrid.NONE;
    }

    public float bass() {
        return tracker.bass();
    }

    public float mid() {
        return tracker.mid();
    }

    public float high() {
        return tracker.high();
    }
}
