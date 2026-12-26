package com.ev.octave;

import java.util.Random;

/** Run: javac -d /tmp/tt src/com/ev/octave/{Pulse,Feel}.java test/PulseTest.java && java -cp /tmp/tt com.ev.octave.PulseTest */
public class PulseTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        for (int rate : new int[]{44100, 48000, 96000, 22050}) for (double tempo : new double[]{72, 97.3, 120, 128, 174}) {
            Feel f = drums(rate, 2, tempo, 0.02);
            double off = Math.log(f.tempo / tempo) / Math.log(2);
            is(f.beat() && Math.abs(off - Math.rint(off)) < 0.01, tempo + " at " + rate + " came out as " + f.tempo + ", " + f.clear);
        }
        Feel noise = drums(44100, 1, 0, 0.3);
        is(!noise.beat(), "noise has no beat: " + noise.clear);
        Pulse silent = new Pulse(44100, 2);
        for (int i = 0; i < 44100 * 12; i++) silent.add(0);
        is(silent.value() == null, "silence");
        is(new Pulse(44100, 2).value() == null, "nothing at all");
        Feel f = drums(44100, 2, 120, 0.02), g = Feel.unpack(f.pack());
        is(Math.abs(f.tempo - g.tempo) < 0.01 && f.beat() == g.beat() && f.far(g) < 0.03, "kept and read again");
        is(Feel.unpack(null) == null && Feel.unpack(new byte[3]) == null && Feel.unpack(new byte[54]) == null, "damaged");
        is(f.far(f) == 0 && Math.abs(f.far(noise) - noise.far(f)) < 1e-9 && f.far(noise) > f.far(drums(44100, 2, 124, 0.02)), "near and far");
        System.out.println("Pulse checks passed");
    }

    /** A kick on each beat, a snare on every other and hats between, in six pieces from different places. */
    static Feel drums(int rate, int channels, double tempo, double hiss) {
        Random r = new Random(5);
        Pulse p = new Pulse(rate, channels);
        for (int piece = 0; piece < 6; piece++) {
            double from = piece * 31.7;
            for (int i = 0; i < rate * 6; i++) {
                double t = from + (double) i / rate, x = hiss * r.nextGaussian();
                if (tempo > 0) {
                    double b = t * tempo / 60, in = (b - Math.floor(b)) * 60 / tempo, half = (2 * b - Math.floor(2 * b)) * 30 / tempo;
                    x += 0.6 * Math.exp(-in * 18) * Math.sin(2 * Math.PI * 60 * in);
                    if ((long) Math.floor(b) % 2 == 1) x += 0.3 * Math.exp(-in * 25) * r.nextGaussian();
                    x += 0.08 * Math.exp(-half * 60) * r.nextGaussian();
                }
                for (int c = 0; c < channels; c++) p.add(x);
            }
            p.cut();
        }
        return p.value();
    }
}
