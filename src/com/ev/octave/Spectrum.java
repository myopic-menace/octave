package com.ev.octave;

/**
 * How strong each pitch of a song sounds to the ear, in thirds of an octave. With it Octave knows how much louder
 * a sound makes this very song, so that two sounds can be compared at the same loudness. Pure Java, tested by test/ToneTest.java.
 */
final class Spectrum {
    private static final int BANDS = 30, SIZE = 4096, EVERY = 4 * SIZE;
    private final int rate, channels;
    private final double[] piece = new double[SIZE], power = new double[SIZE / 2];
    private double frame;
    private int channel, at;

    Spectrum(int rate, int channels) { this.rate = rate; this.channels = channels; }

    static double hertz(int band) { return 20 * Math.pow(2, band / 3.0); }

    /** The next sample, from -1 to 1; the channels take turns. One piece in four is looked at. */
    void add(double x) {
        frame += x;
        if (++channel < channels) return;
        if (at < SIZE) piece[at] = frame / channels * (0.5 - 0.5 * Math.cos(2 * Math.PI * at / SIZE));
        channel = 0;
        frame = 0;
        if (++at == SIZE) look();
        if (at == EVERY) at = 0;
    }

    private void look() {
        double[] re = piece.clone(), im = new double[SIZE];
        for (int i = 1, j = 0; i < SIZE; i++) {
            int b = SIZE >> 1;
            for (; (j & b) != 0; b >>= 1) j ^= b;
            j ^= b;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
        }
        for (int l = 2; l <= SIZE; l <<= 1) for (int k = 0; k < l / 2; k++) {
            double c = Math.cos(-2 * Math.PI * k / l), s = Math.sin(-2 * Math.PI * k / l);
            for (int u = k; u < SIZE; u += l) {
                int v = u + l / 2;
                double x = re[v] * c - im[v] * s, y = re[v] * s + im[v] * c;
                re[v] = re[u] - x; im[v] = im[u] - y; re[u] += x; im[u] += y;
            }
        }
        for (int i = 1; i < power.length; i++) power[i] += re[i] * re[i] + im[i] * im[i];
    }

    /** Null for silence. */
    double[] value() {
        double[] out = new double[BANDS];
        double all = 0;
        for (int i = 1; i < power.length; i++) {
            double f = (double) i * rate / SIZE;
            int b = (int) Math.round(3 * Math.log(f / 20) / Math.log(2));
            if (b < 0 || b >= BANDS) continue;
            out[b] += power[i] * ear(f);
            all += out[b];
        }
        return all > 0 ? out : null;
    }

    /** The ear's weighting of ITU-R BS.1770, as power. */
    static double ear(double f) { return Math.pow(10, 0.4 / (1 + Math.pow(1500 / f, 4))) / (1 + Math.pow(38 / f, 4)); }

    /** To keep one with every song: a byte for each band, in halves of a decibel below the strongest. */
    static byte[] pack(double[] music) {
        double most = 0;
        for (double m : music) most = Math.max(most, m);
        byte[] out = new byte[music.length];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Math.min(127, Math.round(-20 * Math.log10(Math.max(1e-9, music[i] / most))));
        return out;
    }

    static double[] unpack(byte[] packed) {
        double[] out = new double[packed.length];
        for (int i = 0; i < out.length; i++) out[i] = Math.pow(10, -packed[i] / 20.0);
        return out;
    }

    /** What music usually looks like, for a song that was not looked at yet. */
    static final double[] USUAL = new double[BANDS];
    static { for (int i = 0; i < BANDS; i++) { double f = hertz(i); USUAL[i] = ear(f) * Math.pow(10, -0.3 * Math.max(0, Math.log(f / 200) / Math.log(2)) * 0.8); } }

    /** How many decibels louder a sound makes this music. */
    static double louder(int[] levels, double[] music) { return louder(Tone.plus(levels, null), music); }
    static double louder(double[] levels, double[] music) {
        double was = 0, is = 0;
        for (int i = 0; i < BANDS; i++) { was += music[i]; is += music[i] * Math.pow(10, Tone.at(levels, hertz(i)) / 10); }
        return 10 * Math.log10(is / was);
    }
}
