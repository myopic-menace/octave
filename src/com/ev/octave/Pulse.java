package com.ev.octave;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds out what a song is like, its beat above all.
 * It listens for moments where notes and drums start, and for the distance at which they come back. Pure Java, tested by test/PulseTest.java.
 */
final class Pulse {
    private static final int SIZE = 512, HOP = 128, BANDS = Feel.BANDS;
    private static final double SLOWEST = 50, FASTEST = 210;

    private final int channels, every;
    /** Looks at the music in one second. */
    private final double looks;
    private final double[] last = new double[SIZE], window = new double[SIZE], cos = new double[SIZE / 2], sin = new double[SIZE / 2];
    private final int[] band = new int[SIZE / 2];
    private double sum;
    private int taken, at, fresh;
    private double[] before, beforeThat;
    /** For each piece of the song, how much starts at each look. */
    private final List<double[]> pieces = new ArrayList<double[]>();
    private double[] piece = new double[1024];
    private int length;
    /** Decibels in each band, added up, and their squares. */
    private final double[] loud = new double[BANDS], squares = new double[BANDS];
    private int heard;

    Pulse(int rate, int channels) {
        this.channels = channels;
        int step = Math.max(1, Math.round(rate / 11025f));
        every = step * channels;
        double r = (double) rate / step;
        looks = r / HOP;
        for (int i = 0; i < SIZE; i++) window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / SIZE);
        for (int i = 0; i < SIZE / 2; i++) {
            cos[i] = Math.cos(-2 * Math.PI * i / SIZE);
            sin[i] = Math.sin(-2 * Math.PI * i / SIZE);
            double f = i * r / SIZE;
            band[i] = f < 30 || f > 5200 ? -1 : (int) Math.min(BANDS - 1, BANDS * mel(f) / mel(5200));
        }
    }

    private static double mel(double hertz) { return Math.log(1 + hertz / 700); }

    /** The next sample, from -1 to 1; the channels take turns. */
    void add(double x) {
        sum += x;
        if (++taken < every) return;
        last[at] = sum / every;
        at = (at + 1) % SIZE;
        sum = 0;
        taken = 0;
        if (++fresh < SIZE) return;
        fresh = SIZE - HOP;
        look();
    }

    /** What comes next is from another place in the song. */
    void cut() {
        if (length > 2 * looks) pieces.add(java.util.Arrays.copyOf(piece, length));
        length = 0;
        fresh = 0;
        taken = 0;
        sum = 0;
        before = beforeThat = null;
    }

    private void look() {
        double[] re = new double[SIZE], im = new double[SIZE], now = new double[BANDS];
        for (int i = 0; i < SIZE; i++) re[i] = last[(at + i) % SIZE] * window[i];
        for (int i = 1, j = 0; i < SIZE; i++) {
            int b = SIZE >> 1;
            for (; (j & b) != 0; b >>= 1) j ^= b;
            j ^= b;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
        }
        for (int l = 2; l <= SIZE; l <<= 1) for (int k = 0, s = SIZE / l; k < l / 2; k++) for (int u = k; u < SIZE; u += l) {
            int v = u + l / 2;
            double x = re[v] * cos[k * s] - im[v] * sin[k * s], y = re[v] * sin[k * s] + im[v] * cos[k * s];
            re[v] = re[u] - x; im[v] = im[u] - y; re[u] += x; im[u] += y;
        }
        for (int i = 1; i < SIZE / 2; i++) if (band[i] >= 0) now[band[i]] += re[i] * re[i] + im[i] * im[i];
        double starts = 0, whole = 0;
        for (double d : now) whole += d;
        if (whole > 1e-4) { // silence says nothing
            heard++;
            for (int i = 0; i < BANDS; i++) { double d = 10 * Math.log10(now[i] + 1e-6); loud[i] += d; squares[i] += d * d; }
        }
        for (int i = 0; i < BANDS; i++) {
            now[i] = Math.log(1 + 100 * Math.sqrt(now[i]));
            if (beforeThat != null) starts += Math.max(0, now[i] - beforeThat[i]);
        }
        beforeThat = before;
        before = now;
        if (length == piece.length) piece = java.util.Arrays.copyOf(piece, 2 * length);
        piece[length++] = starts;
    }

    /** Null when there was too little to listen to. */
    Feel value() {
        cut();
        int far = (int) Math.ceil(4 * 60 / SLOWEST * looks) + 2;
        double[] back = new double[far];
        double all = 0, starts = 0, seconds = 0;
        for (double[] p : pieces) {
            double[] x = peaks(p);
            for (double d : x) all += d * d;
            for (int i = 1; i + 1 < x.length; i++) if (x[i] > 2 && x[i] >= x[i - 1] && x[i] > x[i + 1]) starts++;
            seconds += x.length / looks;
            for (int lag = 1; lag < far && lag < x.length * 3 / 4; lag++) {
                double s = 0;
                for (int i = lag; i < x.length; i++) s += x[i] * x[i - lag];
                back[lag] += s * x.length / (x.length - lag);
            }
        }
        if (seconds == 0 || heard == 0) return null;
        double[] tone = new double[BANDS], moves = new double[BANDS];
        double middle = 0;
        for (int i = 0; i < BANDS; i++) { tone[i] = loud[i] / heard; middle += tone[i] / BANDS; moves[i] = Math.sqrt(Math.max(0, squares[i] / heard - tone[i] * tone[i])); }
        for (int i = 0; i < BANDS; i++) tone[i] -= middle;
        if (all == 0) return new Feel(0, 0, 0, tone, moves);
        for (int i = 0; i < far; i++) back[i] /= all;
        double best = -1e9, tempo = 0;
        for (double t = SLOWEST; t <= FASTEST; t *= 1.004) {
            double octaves = Math.log(t / 120) / Math.log(2) / 0.9, s = comb(back, 60 * looks / t) * Math.exp(-octaves * octaves / 2);
            if (s > best) { best = s; tempo = t; }
        }
        double about = tempo;
        best = -1e9;
        for (double t = about * 0.98; t <= about * 1.02; t *= 1.0005) {
            double p = 60 * looks / t, s = value(back, p) + 2 * value(back, 2 * p) + 3 * value(back, 3 * p) + 4 * value(back, 4 * p);
            if (s > best) { best = s; tempo = t; }
        }
        double clear = Math.max(0, Math.min(1, comb(back, 60 * looks / tempo)));
        return new Feel(tempo, clear, starts / seconds, tone, moves);
    }

    /** What stands out from the second around it, against how much usually does. */
    private double[] peaks(double[] p) {
        int near = (int) Math.round(looks / 2);
        double[] out = new double[p.length];
        double sum = 0, square = 0;
        for (int i = 0; i < p.length; i++) {
            double around = 0;
            int from = Math.max(0, i - near), to = Math.min(p.length, i + near + 1);
            for (int k = from; k < to; k++) around += p[k];
            out[i] = Math.max(0, p[i] - around / (to - from));
            square += out[i] * out[i];
        }
        double usual = Math.sqrt(square / p.length);
        if (usual > 1e-6) for (int i = 0; i < out.length; i++) out[i] = Math.min(4, out[i] / usual);
        return out;
    }

    /** How well this distance fits. In nearly all music beats go in pairs and split in two, so half of it, twice and four times have to fit as well. */
    private static double comb(double[] back, double period) {
        return (0.5 * value(back, period / 2) + 1.5 * value(back, period) + 1.5 * value(back, 2 * period) + value(back, 4 * period)) / 4.5;
    }

    private static double value(double[] a, double at) {
        int i = (int) at;
        return i + 1 >= a.length ? 0 : a[i] + (a[i + 1] - a[i]) * (at - i);
    }
}
