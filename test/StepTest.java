package com.ev.octave;

import java.util.*;

/** Run: tools/checks/plain.sh */
public class StepTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static Feel feel(double tempo, double clear) { return new Feel(tempo, clear, 3, new double[Feel.BANDS], new double[Feel.BANDS]); }
    static Track song(int id, String artist) { return new Track(id, "Song " + id, artist, "Album", artist, id, 200000, 1, 1, 2000, 0, "Music/", id + ".mp3"); }

    public static void main(String[] a) {
        is(Step.speed(feel(120, 0.6), 120) == 1, "exact");
        is(Math.abs(Step.speed(feel(116, 0.6), 120) - 120 / 116.0) < 1e-9, "a little faster");
        is(Step.speed(feel(60, 0.6), 120) == 1 && Step.speed(feel(180, 0.6), 90) == 1, "every other step, and two beats a step");
        is(Step.speed(feel(100, 0.6), 120) == 0 && Step.speed(feel(120, 0.2), 120) == 0 && Step.speed(null, 120) == 0, "doesn't fit");
        is(Step.fits(feel(114, 0.6), 120, true) && !Step.fits(feel(114, 0.6), 120, false), "only with its speed changed");
        for (int pace = Step.LEAST; pace <= Step.MOST; pace++) for (double t = 50; t <= 210; t += 0.7) {
            double s = Step.speed(feel(t, 1), pace);
            is(s == 0 || s >= 1 / (1 + Step.STRETCH) - 1e-9 && s <= 1 + Step.STRETCH + 1e-9, "never too far");
        }

        final Map<Long, Feel> known = new HashMap<Long, Feel>();
        List<Track> all = new ArrayList<Track>();
        for (int i = 0; i < 60; i++) { all.add(song(i, "Artist " + i % 6)); if (i % 10 != 9) known.put((long) i, feel(i < 40 ? 118 : 90, 0.6)); }
        List<Track> got = Step.songs(all, new Step.Know() { @Override public Feel feel(Track t) { return known.get(t.id); } }, 120, true, Collections.<String>emptyList(), new Random(1));
        is(got.size() == 36 && new HashSet<Track>(got).size() == 36, "all that fit, once: " + got.size());
        for (int i = 1; i < 25; i++) is(!got.get(i).artist.equals(got.get(i - 1).artist), "artists take turns");

        for (int pace : new int[]{75, 92, 110, 118, 134, 165, 178}) for (int kind = 0; kind < 3; kind++) {
            int found = walk(pace, kind, new Random(pace + kind));
            is(Math.abs(found - pace) <= 1, "walking at " + pace + " kind " + kind + " came out as " + found);
        }
        is(walk(0, 0, new Random(3)) == 0, "lying still");
        Random r = new Random(9);
        for (int k = 0; k < 20; k++) { // fumbling with the phone
            Step.Walk w = new Step.Walk();
            double x = 0;
            for (int i = 0; i < 500; i++) { x = 0.9 * x + r.nextGaussian(); w.add(i * 20000000L, (float) x, 0, 9.8f); }
            is(w.pace(8) == 0, "no steps in it");
        }

        List<Long> taps = new ArrayList<Long>();
        is(Step.tapped(taps) == 0, "no taps");
        for (int i = 0; i < 8; i++) taps.add(i * 500L + (i % 2) * 20);
        is(Math.abs(Step.tapped(taps) - 120) <= 1, "tapped");
        taps.set(4, taps.get(4) + 5); taps.remove(5);
        is(Math.abs(Step.tapped(taps) - 120) <= 3, "one was missed");
        is(Step.tapped(Arrays.asList(0L, 100L, 900L, 1000L, 2400L)) == 0, "uneven");
        is(Step.tapped(Arrays.asList(5L, 5L, 5L, 5L)) == 0, "all at once");
        System.out.println("Step checks passed");
    }

    /** kind 0: in the hand, 1: in a pocket, where one leg counts more, 2: a sensor with uneven times. */
    static int walk(int pace, int kind, Random r) {
        Step.Walk w = new Step.Walk();
        double t = 0;
        while (t < 10) {
            double step = t * pace / 60, x = pace == 0 ? 0 : 2.5 * Math.cos(2 * Math.PI * step) + 0.8 * Math.cos(4 * Math.PI * step + 1);
            if (kind == 1 && pace > 0) x = x * ((long) Math.floor(step + 0.5) % 2 == 0 ? 1.3 : 0.8) + 0.9 * Math.cos(Math.PI * step + 0.4);
            w.add((long) (t * 1e9), (float) (0.1 * r.nextGaussian()), 0, (float) (9.8 + x + (pace == 0 ? 0.05 : 0.35) * r.nextGaussian()));
            t += kind == 2 ? 0.012 + 0.016 * r.nextDouble() : 0.02;
        }
        return w.pace(8);
    }
}
