package com.ev.octave;

import java.util.ArrayList;
import java.util.List;

/** How loud music sounds, in LUFS, measured as in ITU-R BS.1770: weighted like the ear, quiet parts left out. Pure Java, tested by test/LoudnessTest.java. */
final class Loudness {
    /** Songs louder than this are turned down to it. Quieter ones play as they are, because turning them up could distort. */
    static final double TARGET = -16;

    private final int channels, block;
    private final double[] shelf, pass;
    /** For each channel, the last two inputs and outputs of both filters. */
    private final double[][] was;
    private final List<Double> blocks = new ArrayList<Double>();
    private double sum;
    private int channel, frames;

    Loudness(int rate, int channels) {
        this.channels = channels;
        block = rate * 2 / 5;
        was = new double[channels][8];
        double k = Math.tan(Math.PI * 1681.974450955533 / rate), q = 0.7071752369554196, vh = Math.pow(10, 3.999843853973347 / 20), vb = Math.pow(vh, 0.4996667741545416), a = 1 + k / q + k * k;
        shelf = new double[]{(vh + vb * k / q + k * k) / a, 2 * (k * k - vh) / a, (vh - vb * k / q + k * k) / a, 2 * (k * k - 1) / a, (1 - k / q + k * k) / a};
        k = Math.tan(Math.PI * 38.13547087602444 / rate);
        q = 0.5003270373238773;
        a = 1 + k / q + k * k;
        pass = new double[]{1, -2, 1, 2 * (k * k - 1) / a, (1 - k / q + k * k) / a};
    }

    /** The next sample, from -1 to 1; the channels take turns. */
    void add(double x) {
        double[] w = was[channel];
        double y = shelf[0] * x + shelf[1] * w[0] + shelf[2] * w[1] - shelf[3] * w[2] - shelf[4] * w[3];
        w[1] = w[0]; w[0] = x; w[3] = w[2]; w[2] = y;
        double z = pass[0] * y + pass[1] * w[4] + pass[2] * w[5] - pass[3] * w[6] - pass[4] * w[7];
        w[5] = w[4]; w[4] = y; w[7] = w[6]; w[6] = z;
        sum += z * z;
        if (++channel < channels) return;
        channel = 0;
        if (++frames < block) return;
        blocks.add(sum / block);
        sum = 0;
        frames = 0;
    }

    private static double lufs(double power) { return -0.691 + 10 * Math.log10(power); }

    private double mean(double above) {
        double all = 0;
        int n = 0;
        for (double b : blocks) if (b > 0 && lufs(b) > above) { all += b; n++; }
        return n == 0 ? 0 : all / n;
    }

    /** NaN for silence. */
    double value() {
        double loud = mean(-70);
        if (loud == 0) return Double.NaN;
        return lufs(mean(lufs(loud) - 10));
    }

    /** What to multiply a song this loud by; never more than 1. */
    static float volume(double lufs) { return lufs > TARGET ? (float) Math.pow(10, (TARGET - lufs) / 20) : 1f; }
}
