package com.ev.octave;

import java.util.Arrays;

/** Run: javac -d /tmp/tt src/com/ev/octave/Tone.java test/ToneTest.java && java -cp /tmp/tt com.ev.octave.ToneTest */
public class ToneTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void main(String[] a) {
        int[] warm = Tone.SOUNDS[1];
        for (int i = 0; i < 5; i++) is(Math.abs(Tone.at(warm, Tone.HERTZ[i]) - warm[i]) < 1e-9, "a slider's own pitch gets its level");
        is(Tone.at(warm, 20) == 4 && Tone.at(warm, 20000) == -3, "beyond the ends");
        double mid = Tone.at(warm, Math.sqrt(230.0 * 910));
        is(Math.abs(mid - 1.5) < 1e-9, "halfway between two sliders: " + mid);
        for (int i = 0; i < Tone.SOUNDS.length; i++) { is(Tone.named(Tone.SOUNDS[i]) == i, "name " + i); is(Arrays.equals(Tone.read(Tone.write(Tone.SOUNDS[i])), Tone.SOUNDS[i]), "saved " + i); }
        is(Tone.named(new int[]{1, 0, 0, 0, 0}) == -1, "one of your own");
        is(Arrays.equals(Tone.read("1,2,x,4,5"), new int[5]) && Arrays.equals(Tone.read(null), new int[5]) && Arrays.equals(Tone.read("1,2"), new int[5]), "damaged");
        is(Tone.read("99,0,0,0,-99")[0] == 10 && Tone.read("99,0,0,0,-99")[4] == -10, "limits");
        is(Tone.boost(Tone.SOUNDS[2]) == 8 && Tone.boost(new int[]{-3, -3, -3, -3, -3}) == 0, "boost");
        System.out.println("Tone checks passed");
    }
}
