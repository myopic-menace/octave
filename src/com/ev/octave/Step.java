package com.ev.octave;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Music in step: which songs fit a walk, how much faster or slower they have to play to fit it exactly, and how fast
 * somebody walks. Pure Java, tested by test/StepTest.java.
 */
final class Step {
    private Step() {}

    /** Steps a minute that can be set. */
    static final int LEAST = 60, MOST = 200, USUAL = 115;
    /** How much faster or slower a song may play. Its pitch stays, and few people notice this much. */
    static final double STRETCH = 0.08;
    /** How far a song may be off when it isn't to be changed. */
    private static final double NEAR = 0.03;

    /**
     * How fast a song has to play so that its beat falls on the steps: on each one, on every other one, or two on each.
     * 0 when it doesn't fit, or has no clear beat.
     */
    static double speed(Feel f, int pace) {
        if (f == null || !f.beat() || pace <= 0) return 0;
        double best = 0;
        for (double beats : new double[]{1, 0.5, 2}) {
            double s = pace * beats / f.tempo;
            if (Math.abs(Math.log(s)) <= Math.log(1 + STRETCH) && (best == 0 || Math.abs(Math.log(s)) < Math.abs(Math.log(best)))) best = s;
        }
        return best;
    }

    /** Whether it fits, with its speed changed (exact) or left alone. */
    static boolean fits(Feel f, int pace, boolean exact) {
        double s = speed(f, pace);
        return s > 0 && (exact || Math.abs(Math.log(s)) <= Math.log(1 + NEAR));
    }

    interface Know { /** Null for a song that nobody has listened to yet. */ Feel feel(Track t); }

    /** The songs for a walk, another order each time: those that hardly need changing and those he likes tend to come first, and one artist's songs don't follow each other. */
    static List<Track> songs(List<Track> all, Know know, int pace, boolean exact, java.util.Collection<String> liked, Random random) {
        final java.util.Map<Track, Double> order = new java.util.HashMap<Track, Double>();
        java.util.Set<String> hearts = new java.util.HashSet<String>(liked);
        List<Track> out = new ArrayList<Track>();
        for (Track t : all) {
            Feel f = know.feel(t);
            if (t.durationMs < 60000 || !fits(f, pace, exact)) continue;
            order.put(t, 4 * Math.abs(Math.log(speed(f, pace))) - 0.3 * f.clear - (hearts.contains(t.key) ? 0.25 : 0) + random.nextDouble());
            out.add(t);
        }
        Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Double.compare(order.get(a), order.get(b)); } });
        return Alike.apart(out, 2);
    }

    // ---------- How fast somebody walks ----------

    /** The phone's shaking while it is carried. Add what its sensor says, then ask. */
    static final class Walk {
        private static final double RATE = 50;
        private final List<double[]> felt = new ArrayList<double[]>();
        private long first = -1;

        /** at in nanoseconds; x, y and z in meters per second squared. */
        void add(long at, float x, float y, float z) {
            if (first < 0) first = at;
            felt.add(new double[]{(at - first) / 1e9, Math.sqrt(x * x + y * y + z * z)});
        }

        double seconds() { return felt.isEmpty() ? 0 : felt.get(felt.size() - 1)[0]; }

        /** Steps a minute over the last seconds, or 0 when nobody is walking. */
        int pace(double last) {
            double end = seconds(), from = Math.max(0, end - last);
            int n = (int) ((end - from) * RATE);
            if (n < 4 * RATE) return 0;
            double[] x = new double[n];
            double sum = 0;
            for (int i = 0, k = 0; i < n; i++) { // the sensor keeps no even time
                double t = from + i / RATE;
                while (k + 1 < felt.size() - 1 && felt.get(k + 1)[0] <= t) k++;
                double[] a = felt.get(k), b = felt.get(Math.min(k + 1, felt.size() - 1));
                x[i] = b[0] <= a[0] ? a[1] : a[1] + (b[1] - a[1]) * Math.max(0, Math.min(1, (t - a[0]) / (b[0] - a[0])));
                sum += x[i];
            }
            double all = 0;
            for (int i = 0; i < n; i++) { x[i] -= sum / n; all += x[i] * x[i]; }
            if (Math.sqrt(all / n) < 0.4) return 0; // lying still, or on a table that shakes a little
            int shortest = (int) (RATE * 60 / 210), longest = (int) (RATE * 60 / LEAST) + 2;
            double[] back = new double[2 * longest + 2];
            for (int lag = shortest / 2; lag < back.length && lag < n / 2; lag++) {
                for (int i = lag; i < n; i++) back[lag] += x[i] * x[i - lag];
                back[lag] *= n / (all * (n - lag));
            }
            int best = 0;
            for (int lag = shortest; lag <= longest; lag++) if (back[lag] > back[lag - 1] && back[lag] >= back[lag + 1] && (best == 0 || back[lag] > back[best])) best = lag;
            if (best == 0 || back[best] < 0.45) return 0;
            // In a pocket, one leg shakes the phone more than the other, so two steps look more alike than one.
            for (int lag = Math.max(shortest, best / 2 - 2); lag <= best / 2 + 2; lag++) if (back[lag] > back[lag - 1] && back[lag] >= back[lag + 1] && back[lag] > 0.35 * back[best]) { best = lag; break; }
            // Finer than the sensor's steps in time: where it comes back the second time says it twice as well.
            int twice = 2 * best;
            for (int lag = 2 * best - 2; lag <= 2 * best + 2; lag++) if (lag < back.length - 1 && back[lag] > back[twice]) twice = lag;
            double a = back[twice - 1], b = back[twice], c = twice + 1 < back.length ? back[twice + 1] : a, bend = a - 2 * b + c;
            double lag = (twice + (bend < 0 ? Math.max(-0.5, Math.min(0.5, 0.5 * (a - c) / bend)) : 0)) / 2;
            return (int) Math.round(60 * RATE / lag);
        }
    }

    /** Taps in time with the steps. times in milliseconds; 0 until there are four of them, or when they are too uneven. */
    static int tapped(List<Long> times) {
        int n = times.size();
        if (n < 4) return 0;
        List<Long> gaps = new ArrayList<Long>();
        for (int i = Math.max(1, n - 12); i < n; i++) gaps.add(times.get(i) - times.get(i - 1));
        Collections.sort(gaps);
        double middle = gaps.get(gaps.size() / 2), sum = 0;
        int even = 0;
        for (long g : gaps) if (Math.abs(g - middle) < 0.25 * middle) { sum += g; even++; }
        if (middle <= 0 || even * 3 < gaps.size() * 2) return 0;
        int pace = (int) Math.round(60000 * even / sum);
        return pace < LEAST || pace > MOST ? 0 : pace;
    }
}
