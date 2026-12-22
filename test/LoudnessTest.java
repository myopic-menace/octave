package com.ev.octave;

/** Run: javac -d /tmp/lt src/com/ev/octave/Loudness.java test/LoudnessTest.java && java -cp /tmp/lt com.ev.octave.LoudnessTest */
public class LoudnessTest {
    static double tone(int rate, int channels, int sounding, double level, double quietSeconds) {
        Loudness l = new Loudness(rate, channels);
        for (int i = 0; i < rate * 10; i++) for (int c = 0; c < channels; c++) l.add(c < sounding ? level * Math.sin(2 * Math.PI * 997 * i / rate) : 0);
        for (int i = 0; i < rate * quietSeconds * channels; i++) l.add(0);
        return l.value();
    }
    static void near(double want, double got, String what) { if (!(Math.abs(want - got) < 0.1)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    public static void main(String[] a) {
        for (int rate : new int[]{44100, 48000, 96000}) {
            near(-3.01, tone(rate, 2, 1, 1, 0), "the standard's own check at " + rate);
            near(0, tone(rate, 2, 2, 1, 0), "both channels at " + rate);
            near(-20, tone(rate, 2, 2, 0.1, 0), "ten times softer at " + rate);
        }
        near(-20, tone(44100, 2, 2, 0.1, 30), "silence does not count");
        if (!Double.isNaN(tone(44100, 2, 0, 1, 0))) throw new AssertionError("silence has no loudness");
        near(1, Loudness.volume(-20), "quiet songs stay as they are");
        near(0.5012, Loudness.volume(-10), "six decibels down");
        near(1, Loudness.volume(Double.NaN), "unknown stays as it is");
        System.out.println("Loudness checks passed");
    }
}
