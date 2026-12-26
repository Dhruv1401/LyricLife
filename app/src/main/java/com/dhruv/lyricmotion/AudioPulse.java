package com.dhruv.lyricmotion;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;

/**
 * Real-time audio energy from the device's output mix (Visualizer on session 0), in three
 * smoothed bands: bass (20-120 Hz), mids/vocals (300-2500 Hz) and highs (4-10 kHz).
 * Fast attack, exponential decay. Everything is wrapped: on an OEM that blocks session 0 the
 * start() returns false and the app falls back to its tempo engine.
 */
public final class AudioPulse {
    private Visualizer vis;
    private volatile float bass, mid, high;
    private volatile boolean running;

    /** Needs RECORD_AUDIO; returns false (never throws) when unavailable. */
    public boolean start(Context ctx) {
        if (running) return true;
        try {
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            Visualizer v = new Visualizer(0);
            int[] range = Visualizer.getCaptureSizeRange();
            int size = Math.min(Math.max(128, range[0]), range[1]);
            v.setCaptureSize(size);
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {
                }

                @Override
                public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
                    update(fft, samplingRate);
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            v.setEnabled(true);
            vis = v;
            running = true;
            return true;
        } catch (Throwable e) {
            stop();
            return false;
        }
    }

    public void stop() {
        try {
            if (vis != null) {
                vis.setEnabled(false);
                vis.release();
            }
        } catch (Throwable ignored) {
        }
        vis = null;
        running = false;
        bass = mid = high = 0f;
    }

    public boolean isRunning() {
        return running;
    }

    public float bass() {
        return bass;
    }

    public float mid() {
        return mid;
    }

    public float high() {
        return high;
    }

    private void update(byte[] fft, int samplingRate) {
        if (fft == null || fft.length < 16) return;
        int bins = fft.length / 2;
        float binHz = (samplingRate > 0 ? samplingRate : 44100f) / 2f / Math.max(1, bins);
        float b = band(fft, binHz, 20f, 120f);
        float m = band(fft, binHz, 300f, 2500f);
        float h = band(fft, binHz, 4000f, 10000f);
        bass = b > bass ? bass + (b - bass) * 0.60f : bass * 0.88f;   // fast attack, slow decay
        mid = m > mid ? mid + (m - mid) * 0.55f : mid * 0.90f;
        high = h > high ? high + (h - high) * 0.50f : high * 0.86f;
    }

    private static float band(byte[] fft, float binHz, float lo, float hi) {
        int bins = fft.length / 2;
        int i0 = Math.max(1, (int) (lo / binHz));
        int i1 = Math.min(bins - 1, (int) (hi / binHz));
        if (i1 < i0) return 0f;
        float sum = 0f;
        int n = 0;
        for (int i = i0; i <= i1; i++) {
            float re = fft[2 * i];
            float im = fft[2 * i + 1];
            sum += (float) Math.sqrt(re * re + im * im);
            n++;
        }
        return Math.min(1f, (sum / Math.max(1, n)) / 70f);
    }
}
