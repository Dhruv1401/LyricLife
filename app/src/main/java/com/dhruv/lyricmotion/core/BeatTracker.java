package com.dhruv.lyricmotion.core;

/**
 * Listens to short, overlapping snapshots of the music and works out where its beat falls, in song
 * time. Also keeps three smoothed, self-levelling band levels for things that react to loudness.
 *
 * How it works: every snapshot becomes eight log-spaced band levels; the positive change between
 * snapshots (weighted toward the bass) is laid on a 100 Hz curve of "something started here". Twice
 * a second the curve is compared with itself to find the tempo and folded over one beat to find the
 * phase.
 *
 * Whether to believe the result is decided by prediction, not by how good the fit looks: a grid is
 * frozen, the next beat is waited for, and only onsets that arrive where the grid said they would
 * raise the confidence. Speech, rain and pads can always be fitted with some tempo; they cannot be
 * predicted by it.
 *
 * Feed it from one thread. grid(), bass(), mid() and high() can be read from any thread. Feeding
 * allocates nothing except a new BeatGrid at most once per beat, half way between two beats so that
 * a correction does not make a beat land twice.
 */
public final class BeatTracker {
    public static final float MIN_BPM = 62f, MAX_BPM = 190f;

    // ---- spectrum
    private static final int FFT = 1024;
    private static final float[] EDGES = {35f, 100f, 200f, 400f, 800f, 1600f, 3200f, 6400f, 14000f};
    private static final int BANDS = EDGES.length - 1;
    /** Kick, bass and cymbals carry the beat; the voice lives in the middle and mostly does not. */
    private static final float[] WEIGHT = {0.60f, 0.50f, 0.40f, 0.28f, 0.28f, 0.50f, 0.56f, 0.50f};
    /** How strongly quiet parts of a band count next to its peak. */
    private static final double LOG_GAIN = 8.0;
    private static final double LOG_NORM = 1.0 / Math.log1p(LOG_GAIN);
    /** Noise removed from a band, and the least its peak may be, in units of the rounding noise. */
    private static final float NOISE_CUT = 1.5f, NOISE_FLOOR = 8f;
    /** Rounding to 8 bits adds this much noise; at low volume it is as loud as the music. */
    private static final double STEP_NOISE = 1.0 / 128 / Math.sqrt(12);
    private static final double PEAK_MEMORY = 10.0;

    // ---- onset curve
    private static final int RATE = 100;
    private static final int RING = 1024;                 // power of two, longer than WINDOW
    private static final int WINDOW = 1000;
    private static final int FIRST_WINDOW = 400;
    /** After a seek the tempo of the song is already known, so less evidence is enough. */
    private static final int RESUME_WINDOW = 250;
    private static final int MEDIAN = 100;
    private static final float THRESHOLD = 1.3f;
    /** A longer gap than this between snapshots hides onsets, so no change is read across it. */
    private static final double MAX_STEP = 0.12;
    /** A jump longer than this is a seek: the past no longer describes what comes next. */
    private static final double SEEK = 0.6;
    /** Part of the window that has to fill before a hit shows in the curve. */
    private static final double WINDOW_DELAY = 0.35;

    // ---- tempo
    private static final int TICK = RATE / 2;
    private static final int CANDIDATES = 226;            // about 0.5% apart
    private static final int MAX_LAG = 400;
    private static final int FOLD = 48;
    private static final int NEARBY = 33;
    // ---- belief: what speech, noise, pads and random drum hits reach by luck, and what music reaches
    private static final float HIT_CHANCE = 0.55f, HIT_SURE = 0.72f;          // over the last 8 beats
    private static final float RECORD_CHANCE = 0.53f, RECORD_SURE = 0.62f;    // over the last 30 beats

    private static final double[] RELATED = {0.5, 2.0, 2.0 / 3.0, 1.5};
    private static final double SAME_TEMPO = 0.035;

    private final float[] window = new float[FFT];
    private int windowLen;
    private float windowGain;
    private final float[] cos = new float[FFT / 2], sin = new float[FFT / 2];
    private final int[] rev = new int[FFT];
    private final float[] re = new float[FFT], im = new float[FFT];

    private final float[] bandPeak = new float[BANDS];
    private final float[] prev = new float[BANDS];
    private boolean havePrev;
    private double lastT;
    private boolean started;

    private final float[] raw = new float[RING];
    private final float[] onset = new float[RING];
    private final float[] sorted = new float[MEDIAN];
    private int sortedLen;
    private long bin, firstBin;

    private final float[] line = new float[WINDOW];
    private final float[] acf = new float[MAX_LAG + 2];
    private final float[] fold = new float[FOLD];
    private final double[] inStep = new double[NEARBY];

    // the grid under test: beat number beatNo is expected at beatT
    private boolean locked;
    private double period, beatT;
    private long beatNo;
    private float hit, record, periodicity;
    private double provenSec;
    private int phaseMiss, tempoMiss;
    private double candidate;
    private int agree;
    private double remembered;

    private final float[] levelPeak = new float[3], levelMean = new float[3];
    private volatile float bass, mid, high;
    private volatile BeatGrid grid = BeatGrid.NONE;

    public BeatTracker() {
        for (int i = 0; i < FFT / 2; i++) {
            cos[i] = (float) Math.cos(2.0 * Math.PI * i / FFT);
            sin[i] = (float) Math.sin(2.0 * Math.PI * i / FFT);
        }
        int bits = Integer.numberOfTrailingZeros(FFT);
        for (int i = 0; i < FFT; i++) rev[i] = Integer.reverse(i) >>> (32 - bits);
    }

    // ------------------------------------------------------------------ public

    /** The beat in song time, or BeatGrid.NONE while no beat has proven itself. */
    public BeatGrid grid() {
        return grid;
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

    /** Forget everything: another song. (A seek inside a song is noticed from the time.) */
    public synchronized void reset() {
        restart();
        remembered = 0;
        for (int i = 0; i < BANDS; i++) bandPeak[i] = 0f;
        for (int i = 0; i < 3; i++) levelPeak[i] = levelMean[i] = 0f;
        bass = mid = high = 0f;
    }

    /**
     * @param wave    unsigned 8-bit mono samples as Android's Visualizer returns them (128 = zero)
     * @param n       number of samples; the newest is wave[n - 1]
     * @param hz      sampling rate in Hz
     * @param timeSec song time of the newest sample. When it stands still only the levels move.
     */
    public synchronized void feed(byte[] wave, int n, float hz, double timeSec) {
        int m = Math.min(n, FFT);
        if (m < 64 || hz < 4000f) return;
        prepareWindow(m);
        int from = n - m;
        float mean = 0f;
        for (int i = 0; i < m; i++) mean += (wave[from + i] & 0xFF) - 128;
        mean /= m;
        for (int i = 0; i < m; i++) {
            re[rev[i]] = ((wave[from + i] & 0xFF) - 128 - mean) * window[i] / 128f;
        }
        analyseFrame(m, hz, timeSec);
    }

    /** The same for samples in -1..1. */
    public synchronized void feed(float[] wave, int n, float hz, double timeSec) {
        int m = Math.min(n, FFT);
        if (m < 64 || hz < 4000f) return;
        prepareWindow(m);
        int from = n - m;
        float mean = 0f;
        for (int i = 0; i < m; i++) mean += wave[from + i];
        mean /= m;
        for (int i = 0; i < m; i++) re[rev[i]] = (wave[from + i] - mean) * window[i];
        analyseFrame(m, hz, timeSec);
    }

    // ------------------------------------------------------------------ one snapshot

    private void prepareWindow(int m) {
        if (m != windowLen) {
            float sum = 0f;
            for (int i = 0; i < m; i++) {
                window[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * (i + 0.5) / m));
                sum += window[i];
            }
            windowLen = m;
            windowGain = 2f / sum;                        // a full-scale sine measures 1
        }
        for (int i = m; i < FFT; i++) re[rev[i]] = 0f;
        for (int i = 0; i < FFT; i++) im[i] = 0f;
    }

    private void analyseFrame(int m, float hz, double t) {
        fft();
        double nominal = m / (double) hz;
        double dt = t - lastT;
        boolean moving = started && dt > 1e-4 && dt <= SEEK;
        double span = moving ? dt : nominal;

        levels(hz, span);

        // how much louder did each band get since the last snapshot?
        float binHz = hz / FFT;
        float forget = (float) Math.exp(-span / PEAK_MEMORY);
        float flux = 0f;
        for (int b = 0; b < BANDS; b++) {
            float a = band(binHz, EDGES[b], EDGES[b + 1]);
            bandPeak[b] = Math.max(a, bandPeak[b] * forget);
            float full = Math.max(NOISE_FLOOR * noise(binHz, EDGES[b], EDGES[b + 1]), bandPeak[b]);
            float v = (float) (Math.log1p(LOG_GAIN * a / full) * LOG_NORM);
            if (v > prev[b]) flux += WEIGHT[b] * (v - prev[b]);
            prev[b] = v;
        }
        boolean comparable = havePrev;
        havePrev = true;

        if (!started) {
            begin(t);
            return;
        }
        if (dt > SEEK || dt < -SEEK / 2) {
            restart();
            havePrev = true;
            begin(t);
            return;
        }
        if (dt <= 1e-4) return;                           // paused, or the player corrected its clock
        double shift = WINDOW_DELAY * nominal;
        if (comparable && dt <= MAX_STEP) deposit(flux, lastT - shift, t - shift);
        advance(t - shift);
        lastT = t;
    }

    private void begin(double t) {
        started = true;
        lastT = t;
        bin = (long) Math.floor(t * RATE) - 2;
        firstBin = bin;
        for (int i = 0; i < RING; i++) raw[i] = onset[i] = 0f;
        sortedLen = 0;
    }

    private void restart() {
        if (locked && grid.confidence > 0.3f) remembered = period;
        started = false;
        havePrev = false;
        locked = false;
        agree = 0;
        hit = 0.5f;
        grid = BeatGrid.NONE;
    }

    private void fft() {
        for (int len = 2; len <= FFT; len <<= 1) {
            int half = len >> 1, step = FFT / len;
            for (int i = 0; i < FFT; i += len) {
                for (int j = 0, k = 0; j < half; j++, k += step) {
                    int a = i + j, b = a + half;
                    float wr = cos[k], wi = -sin[k];
                    float xr = re[b] * wr - im[b] * wi, xi = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - xr;
                    im[b] = im[a] - xi;
                    re[a] += xr;
                    im[a] += xi;
                }
            }
        }
    }

    /** Amplitude of a frequency range, 0..about 1, with the capture's rounding noise taken out. */
    private float band(float binHz, float lo, float hi) {
        int k0 = Math.max(1, Math.round(lo / binHz));
        int k1 = Math.min(FFT / 2 - 1, Math.max(k0, Math.round(hi / binHz) - 1));
        float sum = 0f;
        for (int k = k0; k <= k1; k++) sum += re[k] * re[k] + im[k] * im[k];
        float n = NOISE_CUT * noise(binHz, lo, hi);
        return (float) Math.sqrt(Math.max(0f, sum * windowGain * windowGain - n * n));
    }

    /** What the capture's own rounding noise can amount to in a frequency range. */
    private float noise(float binHz, float lo, float hi) {
        double bins = Math.max(1.0, (Math.min(hi, binHz * FFT / 2) - lo) / binHz);
        return (float) (STEP_NOISE * Math.sqrt(6.0 * bins / windowLen));
    }

    private void levels(float hz, double dt) {
        float binHz = hz / FFT;
        bass = level(0, binHz, 35f, 160f, bass, dt);
        mid = level(1, binHz, 300f, 2500f, mid, dt);
        high = level(2, binHz, 4000f, 12000f, high, dt);
    }

    /**
     * Loudness against the band's own recent peak, with its running average taken out, so a quiet
     * master, a loud one and one squashed flat by a limiter all swing over the same 0..1.
     */
    private float level(int i, float binHz, float lo, float hi, float now, double dt) {
        float a = band(binHz, lo, hi);
        levelPeak[i] = Math.max(a, levelPeak[i] * (float) Math.exp(-dt / 8.0));
        float v = a / Math.max(NOISE_FLOOR * noise(binHz, lo, hi), levelPeak[i]);
        levelMean[i] += (v - levelMean[i]) * (float) (1.0 - Math.exp(-dt / 2.0));
        float base = 0.6f * levelMean[i];
        float target = Math.max(0f, (v - base) / (1f - base));
        double tau = target > now ? 0.012 : 0.16;
        float next = now + (target - now) * (float) (1.0 - Math.exp(-dt / tau));
        return next < 0.002f ? 0f : Math.min(1f, next);
    }

    // ------------------------------------------------------------------ the onset curve

    /** Spread a change over the time it happened in, so uneven polling does not shape the curve. */
    private void deposit(float amount, double t0, double t1) {
        double a = t0 * RATE, b = t1 * RATE, per = amount / (b - a);
        for (long k = Math.max(bin, (long) Math.floor(a)); k <= (long) Math.floor(b); k++) {
            double overlap = Math.min(b, k + 1.0) - Math.max(a, (double) k);
            if (overlap > 0) raw[(int) (k & (RING - 1))] += (float) (per * overlap);
        }
    }

    private void advance(double t) {
        long now = (long) Math.floor(t * RATE);
        while (bin < now) {
            complete(bin);
            bin++;
            // the slot a few steps ahead still holds a value from ten seconds ago
            raw[(int) ((bin + MAX_AHEAD) & (RING - 1))] = 0f;
        }
    }

    private static final int MAX_AHEAD = 2 + (int) (MAX_STEP * RATE);

    private void complete(long b) {
        float v = raw[(int) (b & (RING - 1))];
        if (sortedLen == MEDIAN) removeSorted(raw[(int) ((b - MEDIAN) & (RING - 1))]);
        insertSorted(v);
        float median = sorted[sortedLen >> 1];
        onset[(int) (b & (RING - 1))] = Math.max(0f, v - THRESHOLD * median - 0.004f);
        if (locked && b / (double) RATE >= beatT + 0.5 * period) judgeBeat();
        if (b % TICK == 0) findTempo(b);
    }

    private void insertSorted(float v) {
        int i = sortedLen++;
        while (i > 0 && sorted[i - 1] > v) {
            sorted[i] = sorted[i - 1];
            i--;
        }
        sorted[i] = v;
    }

    private void removeSorted(float v) {
        int i = 0;
        while (i < sortedLen - 1 && sorted[i] != v) i++;
        sortedLen--;
        for (; i < sortedLen; i++) sorted[i] = sorted[i + 1];
    }

    // ------------------------------------------------------------------ belief

    /**
     * The beat just passed was predicted before it was heard. Did the music start something there,
     * rather than anywhere else in that beat? Then nudge the grid toward what was heard.
     */
    private void judgeBeat() {
        double tol = tolerance(period);
        long newest = bin;
        float on = mass(beatT, 0, tol, newest), off = mass(beatT, tol, 0.5 * period, newest);
        // silence says nothing either way
        float score = on + off > 0.02f ? share(on, off, period, tol) : 0.5f;
        hit += (score - hit) * 0.12f;
        record += (score - record) * 0.03f;
        beatT += 0.12 * lean(beatT, 0.2 * period, newest);
        provenSec += period;
        beatT += period;
        beatNo++;
        publish();
    }

    private void publish() {
        float belief = Math.max(ramp(hit, HIT_CHANCE, HIT_SURE), ramp(record, RECORD_CHANCE, RECORD_SURE));
        float c = belief * ramp(periodicity, 0.08f, 0.25f) * ramp((float) provenSec, 1.5f, 5f);
        if (c < 0.05f) {
            grid = BeatGrid.NONE;
            return;
        }
        // counting from beat zero keeps the beat index running while tempo and phase are corrected
        grid = new BeatGrid((float) (60.0 / period), (float) (beatT - beatNo * period), c, BeatGrid.SRC_AUDIO);
    }

    private static float ramp(float x, float lo, float hi) {
        float u = Math.max(0f, Math.min(1f, (x - lo) / (hi - lo)));
        return u * u * (3f - 2f * u);
    }

    // ------------------------------------------------------------------ tempo and phase

    private void findTempo(long newest) {
        int len = (int) Math.min(WINDOW, newest - firstBin);
        boolean resuming = remembered > 0 && len < FIRST_WINDOW;
        if (len < (resuming ? RESUME_WINDOW : FIRST_WINDOW)) return;

        float mean = 0f;
        for (int i = 0; i < len; i++) {
            line[i] = onset[(int) ((newest - len + 1 + i) & (RING - 1))];
            mean += line[i];
        }
        mean /= len;
        if (mean < 0.001f) {
            agree = 0;
            return;
        }
        float energy = 0f;
        for (int i = 0; i < len; i++) {
            line[i] -= mean;
            energy += line[i] * line[i];
        }
        int maxLag = Math.min(MAX_LAG, len * 2 / 3);
        for (int lag = RATE * 60 / (int) MAX_BPM - 2; lag <= maxLag; lag++) {
            float s = 0f;
            for (int i = lag; i < len; i++) s += line[i] * line[i - lag];
            acf[lag] = s / energy * len / (len - lag);
        }

        double best = 0, bestScore = 0;
        if (resuming) {
            best = remembered;
            bestScore = comb(remembered, maxLag);
        } else {
            for (int c = 0; c < CANDIDATES; c++) {
                double bpm = MIN_BPM * Math.pow(MAX_BPM / (double) MIN_BPM, c / (double) (CANDIDATES - 1));
                double score = comb(60.0 / bpm, maxLag) * plausible(bpm);
                if (score > bestScore) {
                    bestScore = score;
                    best = 60.0 / bpm;
                }
            }
        }
        if (bestScore < 0.04) {
            agree = 0;
            periodicity *= 0.8f;
            return;
        }
        double p = refine(best, len);
        double when = phase(p, newest, len);
        if (!resuming) {
            // a rhythm also repeats at related tempos: take the one people would tap
            double keep = p, fit = evenness(p, when, newest, len) * Math.sqrt(plausible(60.0 / p));
            for (double ratio : RELATED) {
                double q = keep * ratio;
                if (60.0 / q < MIN_BPM || 60.0 / q > MAX_BPM) continue;
                double w = phase(q, newest, len);
                double f = evenness(q, w, newest, len) * Math.sqrt(plausible(60.0 / q));
                if (f > fit) {
                    fit = f;
                    p = q;
                    when = w;
                }
            }
        }
        float strength = (float) comb(p, maxLag);

        if (!locked) {
            agree = Math.abs(p / candidate - 1) < SAME_TEMPO ? agree + 1 : 1;
            candidate = p;
            if (agree >= (resuming ? 1 : 3)) {
                periodicity = strength;
                lock(p, when, newest);
            }
            return;
        }
        if (Math.abs(p / period - 1) < SAME_TEMPO) {
            tempoMiss = 0;
            periodicity += (strength - periodicity) * 0.3f;
            // turn the period about the beat being waited for, so only the future moves
            period += 0.3 * (p - period);
            double d = wrap(when - beatT, period);
            if (Math.abs(d) < 0.18 * period) {
                phaseMiss = 0;
                beatT += 0.25 * d;
            } else if (++phaseMiss >= 5) {
                beatT += d;
                hit = Math.min(hit, 0.5f);
                phaseMiss = 0;
            }
        } else {
            double mine = comb(period, maxLag) * plausible(60.0 / period);
            periodicity += ((float) comb(period, maxLag) - periodicity) * 0.3f;
            agree = Math.abs(p / candidate - 1) < SAME_TEMPO ? agree + 1 : 1;
            candidate = p;
            // a grid that has earned trust is only given up for a clearly better one
            boolean trusted = grid.confidence > 0.1f;
            tempoMiss = bestScore > (trusted ? 1.12 : 1.0) * mine ? tempoMiss + 1 : Math.max(0, tempoMiss - 1);
            if (tempoMiss >= (trusted ? 6 : 3) && agree >= (trusted ? 4 : 3)) {
                periodicity = strength;
                lock(p, when, newest);
            }
        }
    }

    private void lock(double p, double when, long newest) {
        locked = true;
        period = p;
        double now = newest / (double) RATE;
        beatT = when + Math.ceil((now - 0.5 * p - when) / p) * p;
        beatNo++;
        hit = record = 0.5f;
        provenSec = 0;
        phaseMiss = tempoMiss = agree = 0;
    }

    /**
     * How well the curve repeats after one, two, three... beats, over several bars: a wrong tempo
     * may fit a beat or two, but it never lands on the bar.
     */
    private double comb(double p, int maxLag) {
        double sum = 0, step = p * RATE;
        int n = 0;
        for (double lag = step; lag < maxLag - 1; lag += step) {
            int i = (int) lag;
            double f = lag - i;
            sum += acf[i] * (1 - f) + acf[i + 1] * f;
            n++;
        }
        return n == 0 ? 0 : Math.max(0, sum / n);
    }

    /** Half and double tempo fit equally well; people tap between 80 and 160. */
    private static double plausible(double bpm) {
        double octaves = Math.log(bpm / 116.0) / Math.log(2);
        return Math.exp(-0.5 * octaves * octaves / (0.72 * 0.72));
    }

    /** Sharpen a tempo by asking which nearby one keeps the whole curve in step from end to end. */
    private double refine(double p, int len) {
        int top = 0;
        for (int s = 0; s < NEARBY; s++) {
            inStep[s] = inStep(p * nearby(s), len);
            if (inStep[s] > inStep[top]) top = s;
        }
        double sub = 0;
        if (top > 0 && top < NEARBY - 1) {
            double l = inStep[top - 1], r = inStep[top + 1], curve = l - 2 * inStep[top] + r;
            if (curve < 0) sub = 0.5 * (l - r) / curve;
        }
        return p * nearby(top + sub);
    }

    private static double nearby(double s) {
        return 1 + (s - NEARBY / 2) * 0.0025;
    }

    /** Power of the curve at a tempo and its first three overtones. */
    private double inStep(double p, int len) {
        double power = 0;
        for (int h = 1; h <= 4; h++) {
            double step = 2 * Math.PI * h / (p * RATE);
            double cr = Math.cos(step), ci = Math.sin(step), wr = 1, wi = 0, sr = 0, si = 0;
            for (int i = 0; i < len; i++) {
                sr += line[i] * wr;
                si += line[i] * wi;
                double t = wr * cr - wi * ci;
                wi = wr * ci + wi * cr;
                wr = t;
            }
            power += sr * sr + si * si;
        }
        return power;
    }

    /** Fold the curve over one beat; the tallest place is the beat. Returns a beat time. */
    private double phase(double p, long newest, int len) {
        for (int j = 0; j < FOLD; j++) fold[j] = 0f;
        double now = (newest + 0.5) / RATE;
        double wide = Math.max(1.5, 0.035 / p * FOLD);
        for (int i = 0; i < len; i++) {
            float v = onset[(int) ((newest - i) & (RING - 1))];
            if (v <= 0f) continue;
            double age = i / (double) RATE;
            double pos = -age / p;
            pos = (pos - Math.floor(pos)) * FOLD;
            float w = v * (float) Math.exp(-age / 6.0);
            int c = (int) pos;
            int reach = (int) Math.ceil(wide);
            for (int j = c - reach; j <= c + reach + 1; j++) {
                double k = 1 - Math.abs(j - pos) / wide;
                if (k > 0) fold[((j % FOLD) + FOLD) % FOLD] += w * (float) k;
            }
        }
        int top = 0;
        for (int j = 1; j < FOLD; j++) if (fold[j] > fold[top]) top = j;
        float l = fold[(top + FOLD - 1) % FOLD], m = fold[top], r = fold[(top + 1) % FOLD];
        float curve = l - 2 * m + r;
        double sub = curve < 0 ? 0.5 * (l - r) / curve : 0;
        return now + (top + sub) / FOLD * p;
    }

    /**
     * How evenly a grid explains the curve: strong starts on every beat, little in between. A beat
     * with only a hi-hat on it counts for less, which is what tells 74 BPM from 148.
     */
    private double evenness(double p, double when, long newest, int len) {
        double tol = tolerance(p), now = (newest + 1) / (double) RATE;
        double last = when + Math.floor((now - 0.5 * p - when) / p) * p;
        int beats = (int) ((len / (double) RATE - p) / p);
        if (beats < 3) return 0;
        double all = 0, sum = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < beats; k++) {
                float on = mass(last - k * p, 0, tol, newest);
                if (pass == 0) {
                    all += on;
                    continue;
                }
                float off = mass(last - k * p, tol, 0.5 * p, newest);
                if (on <= 0f) continue;
                sum += share(on, off, p, tol) * Math.min(1.0, on / (0.6 * all / beats));
            }
        }
        return sum / beats;
    }

    /** Onsets between two distances from a beat, on both sides of it. */
    private float mass(double at, double from, double to, long newest) {
        long b0 = Math.max(newest - WINDOW + 1, (long) Math.floor((at - to) * RATE));
        long b1 = Math.min(newest, (long) Math.floor((at + to) * RATE));
        float sum = 0f;
        for (long b = b0; b <= b1; b++) {
            double d = Math.abs((b + 0.5) / RATE - at);
            if (d >= from && d < to) sum += onset[(int) (b & (RING - 1))];
        }
        return sum;
    }

    /** How early or late the onsets around a beat are on average, in seconds. */
    private double lean(double at, double reach, long newest) {
        long b0 = Math.max(newest - WINDOW + 1, (long) Math.floor((at - reach) * RATE));
        long b1 = Math.min(newest, (long) Math.floor((at + reach) * RATE));
        double sum = 0, moment = 0;
        for (long b = b0; b <= b1; b++) {
            double d = (b + 0.5) / RATE - at;
            if (Math.abs(d) >= reach) continue;
            float v = onset[(int) (b & (RING - 1))];
            sum += v;
            moment += v * d;
        }
        return sum > 0.02 ? moment / sum : 0;
    }

    /** 1 when everything started on the beat, 0.5 when it started anywhere, 0 when only between. */
    private static float share(float on, float off, double p, double tol) {
        double a = on / (2 * tol), c = off / (p - 2 * tol);
        return (float) (a / (a + c));
    }

    private static double tolerance(double p) {
        return Math.min(0.055, 0.15 * p);
    }

    private static double wrap(double d, double p) {
        return d - Math.rint(d / p) * p;
    }
}
