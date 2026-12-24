package com.ev.octave;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Run: javac -d /tmp/tt src/com/ev/octave/{Tone,Spectrum,EarTest,Smart}.java test/ToneTest.java && java -cp /tmp/tt com.ev.octave.ToneTest */
public class ToneTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        levels();
        ownSounds();
        loudness();
        byEar();
        everySong();
        System.out.println("Tone checks passed");
    }

    static void levels() {
        int[] warm = Tone.SOUNDS[1];
        for (int i = 0; i < 10; i++) is(Math.abs(Tone.at(warm, Tone.HERTZ[i]) - warm[i]) < 1e-9, "a slider's own pitch gets its level");
        is(Tone.at(warm, 20) == warm[0] && Tone.at(warm, 20000) == warm[9], "beyond the ends");
        int[] one = {0, 0, 0, 0, 4, 2, 0, 0, 0, 0};
        is(Math.abs(Tone.at(one, Math.sqrt(500.0 * 1000)) - 3) < 1e-9, "halfway between two sliders");
        for (int i = 0; i < Tone.SOUNDS.length; i++) {
            is(Tone.named(Tone.SOUNDS[i]) == i, "name " + i);
            is(Arrays.equals(Tone.read(Tone.write(Tone.SOUNDS[i])), Tone.SOUNDS[i]), "saved " + i);
            is(Tone.SOUNDS[i].length == 10, "ten levels " + i);
        }
        for (int i = 0; i < 10; i++) is(Tone.strong(warm, 50)[i] == warm[i] / 2.0 && Tone.strong(warm, 100)[i] == warm[i] && Tone.strong(warm, 0)[i] == 0, "strength");
        is(Tone.strong(Tone.SOUNDS[2], 200)[0] == 10 && Tone.whole(new int[]{3, -3, 5}, 50)[2] == 3, "strength has the sliders' limits");
        is(Tone.named(one) == -1, "one of your own");
        for (String bad : new String[]{"1,2,x,4,5", null, "1,2", "", "1,2,3,4,5,6,7,8,9,x"}) is(Arrays.equals(Tone.read(bad), new int[10]), "damaged: " + bad);
        int[] far = Tone.read("99,0,0,0,0,0,0,0,0,-99");
        is(far[0] == 10 && far[9] == -10, "limits");
        is(Tone.boost(Tone.SOUNDS[2]) == 8 && Tone.boost(new int[]{-3, -3}) == 0, "boost");
        // saved with the five sliders of 0.9.3
        is(Tone.named(Tone.read("4,3,0,-1,-3")) == 1 && Tone.named(Tone.read("0,0,0,0,0")) == 0 && Tone.named(Tone.read("-2,-1,0,4,7")) == 4, "the old ready-made sounds keep their names");
        int[] old = {-6, 2, 5, -3, 8}, now = Tone.read("-6,2,5,-3,8");
        for (int i = 0; i < 10; i++) is(Math.abs(now[i] - Tone.at(old, Tone.HERTZ[i])) <= 0.5, "an old sound of your own stays the same at " + Tone.LABELS[i]);
        is(Tone.offers(Tone.EVEN, "WH-1000XM6") && Tone.offers(Tone.EVEN, "Sony wh-1000xm6") && !Tone.offers(Tone.EVEN, "Bose QC Ultra Earbuds") && !Tone.offers(Tone.EVEN, null) && Tone.offers(1, null), "Even is for the Sony");
    }

    static void ownSounds() {
        int[] x = {1, 2, 3, 4, 5, -1, -2, -3, -4, -5};
        List<Tone.Mine> all = Tone.readAll("");
        all.add(new Tone.Mine(Tone.clean("  Late \t night\n"), x));
        all.add(new Tone.Mine("Größe, 2", Tone.SOUNDS[1]));
        List<Tone.Mine> back = Tone.readAll(Tone.writeAll(all));
        is(back.size() == 2 && back.get(0).name.equals("Late night") && Arrays.equals(back.get(0).levels, x) && back.get(1).name.equals("Größe, 2"), "saved and read");
        is("Late night".equals(Tone.name(x, back)) && "Warm".equals(Tone.name(Tone.SOUNDS[1], back)) && Tone.name(new int[]{9, 0, 0, 0, 0, 0, 0, 0, 0, 0}, back) == null, "names");
        is(Tone.readAll("1,2,3,4,5,-1,-2,-3,-4,-5\tdreamy\n").get(0).name.equals("dreamy (mine)"), "saved before Octave had that name");
        is(Tone.taken("warm") && !Tone.taken("Late night") && Tone.readAll(null).isEmpty() && Tone.readAll("rubbish\n").isEmpty(), "taken, damaged");
    }

    static void loudness() {
        Spectrum s = new Spectrum(48000, 2);
        for (int i = 0; i < 48000 * 4; i++) { double v = 0.3 * Math.sin(2 * Math.PI * 1000 * i / 48000); s.add(v); s.add(v); }
        double[] tone = s.value();
        is(Math.abs(Spectrum.louder(new int[]{0, 0, 0, 0, 0, 6, 0, 0, 0, 0}, tone) - 6) < 0.3, "a tone at 1 kHz follows its slider");
        is(Math.abs(Spectrum.louder(new int[]{9, 9, 9, 0, 0, 0, 0, 0, 0, 9}, tone)) < 0.05, "and not the others");
        int[] all = new int[10];
        Arrays.fill(all, 4);
        is(Math.abs(Spectrum.louder(all, Spectrum.USUAL) - 4) < 1e-9, "all sliders alike");
        is(new Spectrum(44100, 1).value() == null, "silence");
        for (int[] x : Tone.SOUNDS) is(Spectrum.louder(x, Spectrum.USUAL) <= Tone.boost(x) + 1e-9, "never louder than the highest slider");
    }

    /** Music that falls this many decibels an octave (in even steps of hertz) from 100 Hz, faster above 4 kHz, with some bands louder or softer. */
    static double[] song(double fall, double... octaves) {
        double[] m = new double[30];
        for (int b = 0; b < 30; b++) {
            double f = Spectrum.hertz(b), o = Math.log(f / 100) / Math.log(2), top = Math.log(40) / Math.log(2);
            double db = (3 - fall) * Math.max(0, Math.min(o, top)) - 5 * Math.max(0, o - top) - 8 * Math.max(0, Math.log(60 / f) / Math.log(2));
            int i = (int) Math.max(0, Math.min(9, Math.round(Math.log(f / 31.25) / Math.log(2))));
            if (octaves.length > 0) db += octaves[i];
            m[b] = Spectrum.ear(f) * Math.pow(10, db / 10);
        }
        return m;
    }

    static void everySong() {
        double[] usual = Smart.change(song(5));
        is(Smart.nothing(usual), "a usual song stays as it is: " + Arrays.toString(usual));
        is(Smart.nothing(Smart.change(null)), "not known yet");
        // from electronic to jazz: the slopes of the paper's table 2 times 6 dB, less the 0.6 that the faster fall at the top adds there
        for (double fall : new double[]{3.9, 4.3, 5.1, 5.3, 5.6, 6.5, 7.2}) for (double d : Smart.change(song(fall))) is(Math.abs(d) <= 1.5, "a kind of music keeps its sound: " + fall + " " + Arrays.toString(Smart.change(song(fall))));
        double[] thin = Smart.change(song(5, -9, -9, -9, 0, 0, 0, 0, 0, 0, 0)), harsh = Smart.change(song(5, 0, 0, 0, 0, 0, 0, 9, 9, 0, 0)), muddy = Smart.change(song(5, 0, 0, 0, 9, 9, 0, 0, 0, 0, 0)), dull = Smart.change(song(5, 0, 0, 0, 0, 0, 0, 0, -9, -9, -9)), boomy = Smart.change(song(5, 10, 10, 10, 0, 0, 0, 0, 0, 0, 0));
        System.out.println("thin " + Arrays.toString(thin) + " " + Smart.says(thin) + "\nharsh " + Arrays.toString(harsh) + " " + Smart.says(harsh) + "\nmuddy " + Arrays.toString(muddy) + " " + Smart.says(muddy) + "\ndull " + Arrays.toString(dull) + " " + Smart.says(dull) + "\nboomy " + Arrays.toString(boomy) + " " + Smart.says(boomy));
        is(thin[1] >= 1.5 && thin[5] == 0 && Smart.says(thin).contains("more bass"), "thin");
        is(harsh[6] <= -1.5 && harsh[1] == 0 && Smart.says(harsh).contains("less detail"), "harsh");
        is(muddy[3] <= -1.5 && Smart.says(muddy).contains("less warmth"), "muddy");
        is(dull[8] >= 1.5 && Smart.says(dull).contains("sparkle"), "dull");
        is(boomy[1] <= -1.5 && Smart.says(boomy).contains("less bass"), "boomy");
        double[] flute = Smart.change(song(5, -50, -50, -45, -40, 0, 3, 0, -2, -6, -25));
        System.out.println("flute " + Arrays.toString(flute));
        is(flute[0] <= 0 && flute[1] <= 0 && flute[2] <= 0 && flute[9] <= 0, "what isn't there is not turned up");
        Random r = new Random(5);
        for (int n = 0; n < 2000; n++) {
            double[] o = new double[10];
            for (int i = 0; i < 10; i++) o[i] = r.nextGaussian() * 6;
            double[] m = song(4 + 4 * r.nextDouble(), o), c = Smart.change(m), again = Smart.change(Spectrum.unpack(Spectrum.pack(m)));
            for (int i = 0; i < 10; i++) { is(Math.abs(c[i]) <= 3, "small"); is(Math.abs(c[i] - again[i]) <= 1, "nearly the same once saved " + Arrays.toString(c) + Arrays.toString(again)); }
            double[] louder = m.clone();
            for (int i = 0; i < 30; i++) louder[i] *= 40;
            is(Arrays.equals(c, Smart.change(louder)), "loudness plays no part");
        }
        is(Smart.quiet(0) == null && Smart.quiet(12) == null, "loud enough");
        double was = 0;
        for (double down = 12; down < 90; down++) {
            double[] q = Smart.quiet(down);
            if (q == null) continue;
            is(q[0] >= was && q[0] <= 6 && q[0] >= q[1] && q[1] >= q[2] && q[2] >= q[3] && q[4] == 0 && q[9] == 0, "more the quieter, only bass " + Arrays.toString(q));
            was = q[0];
        }
        is(was == 6 && Smart.quiet(22)[1] == 4, "quiet " + Arrays.toString(Smart.quiet(22)));
        double[] silent = new double[30];
        silent[17] = 1;
        for (double d : Smart.change(silent)) is(d <= 0 && !Double.isNaN(d), "a single tone");
    }

    static void byEar() {
        for (int seed = 0; seed < 200; seed++) {
            Random r = new Random(seed);
            int[] from = new int[10];
            for (int i = 0; i < 10; i++) from[i] = r.nextInt(21) - 10;
            EarTest t = new EarTest(from, r);
            t.bigger = 1 + seed % 3;
            for (int stage = 0; stage < 3; stage++) {
                for (int n = t.rounds(); n > 0; n--) {
                    is(!t.done && !t.listen().isEmpty(), "rounds");
                    int[] x = t.sound(0), y = t.sound(1), was = t.now;
                    is(!Arrays.equals(x, y), "two different sounds");
                    int pick = r.nextInt(3) - 1;
                    t.pick(pick);
                    if (pick < 0) is(Arrays.equals(was, t.now), "can't tell changes nothing");
                    else for (int i = 0; i < 10; i++) {
                        is(Math.abs(t.now[i]) <= Tone.MOST && Math.abs(t.now[i] - was[i]) <= 3, "a small step within the sliders");
                        is(((pick == 0 ? x : y)[i] - was[i]) * (t.now[i] - was[i]) >= 0, "towards what was picked");
                    }
                }
                is(t.done && t.says().length() > 5, "five, then ten");
                if (stage < 2) t.more();
            }
        }
        // someone who always wants more bass and less at the top gets it
        EarTest t = new EarTest(new int[10], new Random(1));
        while (!t.done) { int[] x = t.sound(0), y = t.sound(1); t.pick(x[0] > y[0] || x[9] < y[9] ? 0 : x[0] < y[0] || x[9] > y[9] ? 1 : -1); }
        is(t.now[0] == 3 && t.now[9] == -3 && t.says().equals("More bass, less sparkle than before."), t.says());
        t = new EarTest(new int[10], new Random(1));
        while (!t.done) t.pick(-1);
        is(t.says().equals("Nothing has changed."), "nothing");
    }
}
