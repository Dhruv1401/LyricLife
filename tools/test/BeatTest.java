import com.dhruv.lyricmotion.core.BeatGrid;
import com.dhruv.lyricmotion.core.BeatTracker;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/**
 * Beat checks on the JVM: does the tracker find the beat of music it can only see through Android's
 * Visualizer, and does it stay quiet when there is none?
 *
 * Everything heard here is synthesised: drums, bass, chords and a voice that ignores the grid. The
 * Capture class reproduces what AOSP's EffectVisualizer hands out: 8-bit mono, optionally scaled per
 * mixer buffer, read by polling at an uneven 62 Hz. This says nothing about real recordings or real
 * phones; it says the tracker is not fooled by the parts we can imitate.
 */
public class BeatTest {
    static int failures;

    static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    // ------------------------------------------------------------------ synthetic music

    static final int HZ = 48000;

    static final int ROCK = 0, HOUSE = 1, BALLAD = 2, TRAP = 3, DNB = 4, POP = 5;

    /** One bar in sixteenths: kick, snare, hat strength 0..9. */
    static final String[][] PATTERN = {
            {"9000000090900000", "0000900000009000", "4020402040204020"},
            {"9000900090009000", "0000700000007000", "0040004000400041"},
            {"9000000000700000", "0000700000007000", "3010301030103010"},
            {"9000000900900000", "0000000090000000", "4242424442424244"},
            {"9000000000900000", "0000900000009000", "4040404040404040"},
            {"9000900090009000", "0000800000008000", "2030203020302030"},
    };

    static class Song {
        float[] pcm;
        double bpm, first;
    }

    static Song song(int pattern, double bpm, double secs, long seed, boolean voice, double gain) {
        Random r = new Random(seed);
        Song s = new Song();
        s.bpm = bpm;
        s.first = 0.2 + r.nextDouble() * 0.6;
        s.pcm = new float[(int) (secs * HZ)];
        double step = 60.0 / bpm / 4;
        int bars = (int) ((secs - s.first) / (16 * step)) + 1;
        double[] roots = {55, 49, 65.4, 43.65};
        for (int bar = 0; bar < bars; bar++) {
            double root = roots[bar % 4];
            for (int k = 0; k < 16; k++) {
                double t = s.first + (bar * 16 + k) * step + r.nextGaussian() * 0.003;
                kick(s.pcm, t, (PATTERN[pattern][0].charAt(k) - '0') / 9.0 * 0.85, r);
                snare(s.pcm, t, (PATTERN[pattern][1].charAt(k) - '0') / 9.0 * 0.6, r);
                hat(s.pcm, t, (PATTERN[pattern][2].charAt(k) - '0') / 9.0 * 0.30, r);
                if (k % 4 == 0 || (k % 2 == 0 && r.nextDouble() < 0.4)) {
                    tone(s.pcm, t, step * 1.8, root * (k == 10 ? 1.5 : 1), 0.22, 0.012, 3, 0);
                }
            }
            for (int c = 0; c < 3; c++) {
                tone(s.pcm, s.first + bar * 16 * step, 16 * step, root * 4 * new double[]{1, 1.25, 1.5}[c], 0.05, 0.05, 4, 0);
            }
        }
        if (voice) voice(s.pcm, 0.24, 2.6, r);
        scale(s.pcm, 0.95 * gain);
        return s;
    }

    /** Sung or spoken syllables: harmonic tones with vibrato, starting whenever they like. */
    static void voice(float[] pcm, double amp, double perSec, Random r) {
        double t = 0.3, secs = pcm.length / (double) HZ;
        while (t < secs) {
            double len = 0.10 + r.nextDouble() * 0.30;
            tone(pcm, t, len, 140 + r.nextDouble() * 260, amp * (0.5 + 0.5 * r.nextDouble()), 0.02, 10, 0.012);
            if (r.nextDouble() < 0.4) noise(pcm, t - 0.04, 0.05, amp * 0.5, r);
            t += len + (-Math.log(1 - r.nextDouble()) / perSec) * 0.6;
            if (r.nextDouble() < 0.12) t += 0.6 + r.nextDouble();
        }
    }

    static void kick(float[] p, double t, double a, Random r) {
        if (a <= 0) return;
        int i0 = (int) (t * HZ);
        double ph = 0;
        for (int i = 0; i < HZ * 0.22; i++) {
            if (i0 + i < 0 || i0 + i >= p.length) continue;
            double s = i / (double) HZ;
            ph += 2 * Math.PI * (52 + 110 * Math.exp(-s * 38)) / HZ;
            p[i0 + i] += (float) (a * Math.sin(ph) * Math.exp(-s * 17) + a * 0.12 * r.nextGaussian() * Math.exp(-s * 500));
        }
    }

    static void snare(float[] p, double t, double a, Random r) {
        if (a <= 0) return;
        int i0 = (int) (t * HZ);
        for (int i = 0; i < HZ * 0.18; i++) {
            if (i0 + i < 0 || i0 + i >= p.length) continue;
            double s = i / (double) HZ;
            p[i0 + i] += (float) (a * (0.35 * r.nextGaussian() * Math.exp(-s * 24) + 0.6 * Math.sin(2 * Math.PI * 190 * s) * Math.exp(-s * 30)));
        }
    }

    static void hat(float[] p, double t, double a, Random r) {
        if (a <= 0) return;
        int i0 = (int) (t * HZ);
        double last = 0;
        for (int i = 0; i < HZ * 0.06; i++) {
            if (i0 + i < 0 || i0 + i >= p.length) continue;
            double n = r.nextGaussian();
            p[i0 + i] += (float) (a * (n - last) * 0.5 * Math.exp(-i / (double) HZ * 70));
            last = n;
        }
    }

    static void noise(float[] p, double t, double len, double a, Random r) {
        int i0 = (int) (t * HZ), n = (int) (len * HZ);
        for (int i = 0; i < n; i++) {
            if (i0 + i < 0 || i0 + i >= p.length) continue;
            p[i0 + i] += (float) (a * 0.5 * r.nextGaussian() * Math.sin(Math.PI * i / n));
        }
    }

    static void tone(float[] p, double t, double len, double f, double a, double attack, int harmonics, double vibrato) {
        int i0 = (int) (t * HZ), n = (int) (len * HZ);
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double s = i / (double) HZ;
            ph += 2 * Math.PI * f * (1 + vibrato * Math.sin(2 * Math.PI * 5.3 * s)) / HZ;
            if (i0 + i < 0 || i0 + i >= p.length) continue;
            double env = Math.min(1, s / attack) * Math.min(1, (len - s) / 0.03);
            double v = 0;
            for (int h = 1; h <= harmonics; h++) v += Math.sin(ph * h) / h;
            p[i0 + i] += (float) (a * env * v * 0.7);
        }
    }

    static void scale(float[] p, double g) {
        for (int i = 0; i < p.length; i++) p[i] = (float) Math.tanh(p[i] * g / Math.max(1, g) * Math.max(1, g));
    }

    // ------------------------------------------------------------------ the Visualizer, imitated

    static class Capture {
        final byte[] heard;
        final Random r;
        /** 0 = the effect knows its latency and moves with the clock; else it moves in whole buffers */
        int blockSamples;

        Capture(float[] pcm, boolean normalised, double volume, long seed) {
            r = new Random(seed);
            heard = new byte[pcm.length];
            int buffer = HZ / 50;
            for (int b = 0; b < pcm.length; b += buffer) {
                int e = Math.min(pcm.length, b + buffer);
                float max = 0f;
                for (int i = b; i < e; i++) max = Math.max(max, Math.abs(pcm[i]));
                float g = normalised ? (max > 0 ? 0.99f / max : 1f) : (float) volume;
                for (int i = b; i < e; i++) {
                    heard[i] = (byte) (Math.max(0, Math.min(255, (int) Math.floor(128 + 128 * pcm[i] * g))));
                }
            }
        }

        void read(double t, byte[] out) {
            int end = (int) (t * HZ);
            if (blockSamples > 0) end = end / blockSamples * blockSamples;
            for (int i = 0; i < out.length; i++) {
                int k = end - out.length + i;
                out[i] = k >= 0 && k < heard.length ? heard[k] : (byte) 128;
            }
        }
    }

    static class Report {
        double bpm, tempoError, phaseMs, lock = -1, maxConf, confident;
        boolean octave;
        double worstMs;
        int reversals;
    }

    /** Poll a recording like AudioPulse does and compare what the tracker says with the truth. */
    static Report run(BeatTracker bt, Capture c, double secs, double offset, double bpm, double first, double pollMs) {
        Report rep = new Report();
        byte[] w = new byte[1024];
        double[] errs = new double[(int) (secs * 1000 / pollMs) + 10];
        int n = 0, frames = 0;
        double conf = 0;
        long lastIndex = Long.MIN_VALUE;
        BeatGrid lastGrid = null;
        double t = 0.05;
        while (t < secs) {
            c.read(t, w);
            bt.feed(w, w.length, HZ, t + offset);
            BeatGrid g = bt.grid();
            float song = (float) (t + offset);
            if (g.confidence > 0.5f && rep.lock < 0) rep.lock = t;
            rep.maxConf = Math.max(rep.maxConf, g.confidence);
            frames++;
            if (g.confidence > 0.3f) conf++;
            if (g.known()) {
                long ix = g.index(song);
                if (lastGrid != null && ix < lastIndex) rep.reversals++;
                lastIndex = ix;
                lastGrid = g;
            }
            if (bpm > 0 && g.confidence > 0.5f && t > 12) {
                // the nearest true beat to the beat the grid is on
                double beat = g.anchorSec + Math.rint(g.beats(song)) * 60.0 / g.bpm - offset;
                // a grid at double tempo is judged against the half beats, and reported as such
                double felt = g.bpm > bpm * 1.5 ? bpm * 2 : bpm;
                double d = (beat - first) * felt / 60.0;
                errs[n++] = Math.abs(d - Math.rint(d)) * 60000.0 / felt;
            }
            t += pollMs / 1000.0 * (1 + (c.r.nextDouble() - 0.5) * 0.4);
            if (c.r.nextDouble() < 0.01) t += 0.03;       // the thread was not scheduled in time
        }
        rep.confident = conf / frames;
        BeatGrid g = bt.grid();
        rep.bpm = g.bpm;
        if (n > 0) {
            Arrays.sort(errs, 0, n);
            rep.phaseMs = errs[n / 2];
            rep.worstMs = errs[(int) (n * 0.95)];
        } else rep.phaseMs = Double.NaN;
        if (bpm > 0 && g.known()) {
            double e1 = Math.abs(g.bpm / bpm - 1), e2 = Math.abs(g.bpm / bpm / 2 - 1), e3 = Math.abs(g.bpm / bpm * 2 - 1);
            rep.tempoError = Math.min(e1, Math.min(e2, e3));
            rep.octave = rep.tempoError < 0.02 && e1 > 0.1;
        } else rep.tempoError = 1;
        return rep;
    }

    static String row(String name, Report r) {
        return String.format(Locale.US, "%-34s %7.2f %7.2f%% %s %7.1f %7.1f %6.1f %6.2f %5.0f%%", name, r.bpm,
                r.tempoError * 100, r.octave ? "oct" : "   ", r.phaseMs, r.worstMs, r.lock, r.maxConf, r.confident * 100);
    }

    static final String HEAD = String.format("%-34s %7s %8s %3s %7s %7s %6s %6s %6s", "input", "bpm", "err", "", "med ms", "p95 ms",
            "lock s", "conf", "sure");

    public static void main(String[] args) {
        long t0 = System.nanoTime();
        boolean dev = args.length > 0;
        double[] bpms = {74, 96, 120, 128, 150, 174};
        int[] pats = {BALLAD, ROCK, POP, HOUSE, TRAP, DNB};
        System.out.println(HEAD);
        int seeds = dev ? 3 : 1;
        for (int mode = 0; mode < (dev ? 5 : 1); mode++) {
            if (dev && args.length > 1 && !args[1].contains("" + mode)) continue;
            for (int i = 0; i < 6; i++) for (int sd = 0; sd < seeds; sd++) {
                Song s = song(pats[i], bpms[i], 32, 100 + i * 10 + sd, true, 1.0);
                Capture c = new Capture(s.pcm, mode == 1, mode == 2 ? 0.05 : mode == 4 ? 0.02 : 0.8, 5 + i);
                if (mode == 3) c.blockSamples = HZ / 50;
                Report r = run(new BeatTracker(), c, 32, 31.7, s.bpm, s.first, 16.5);
                System.out.println(row(new String[]{"as-played", "normalised", "volume 5%", "20ms blocks", "volume 2%"}[mode] + " " + (int) s.bpm + " bpm s" + sd, r) + (r.reversals > 0 ? " rev " + r.reversals : ""));
            }
        }
        System.out.printf("%.1f s%n", (System.nanoTime() - t0) / 1e9);
        System.exit(failures > 0 ? 1 : 0);
    }
}
