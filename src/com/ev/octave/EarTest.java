package com.ev.octave;

import java.util.Random;

/**
 * Tune by ear: two sounds at a time, and the one that is picked is where the next round starts. First five rounds with
 * a wide stroke each, then as many times ten as wanted, one for every slider. Pure Java, tested by test/ToneTest.java.
 */
final class EarTest {
    /** The five wide strokes, from the lowest slider to the highest. */
    private static final int[][] WIDE = {{3, 3, 2, 0, 0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0, 0, 1, 3, 3}, {0, 0, 0, 0, 1, 3, 2, 0, 0, 0}, {0, 0, 1, 3, 2, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0, 2, 3, 1, 0}};
    static final String[] LISTEN = {"the bass", "the sparkle at the top", "the voices", "the warmth", "the detail"};
    /** One slider at a time, those the ear hears best first. */
    private static final int[] ORDER = {5, 7, 3, 8, 1, 6, 4, 2, 9, 0};
    private static final String[] LISTEN_TEN = {"the deepest bass", "the bass drum", "the bass line", "the warmth", "the body of voices", "the middle of voices", "how near voices are", "how clear words are", "the cymbals", "the air at the top"};
    /** What is played may go further than a slider can, because the difference can be made bigger. */
    private static final int LIMIT = 12;

    final int[] from;
    int[] now;
    /** 0 for the wide strokes; each time ten more rounds are asked for it goes up. */
    int stage;
    int round, picked;
    boolean done;
    /** How many times bigger the difference is played than it is. */
    int bigger = 1;
    private boolean flip;
    private final Random random;

    EarTest(int[] from, Random random) { this.from = from.clone(); now = from.clone(); this.random = random; flip = random.nextBoolean(); }

    int rounds() { return stage == 0 ? WIDE.length : ORDER.length; }
    String listen() { return stage == 0 ? LISTEN[round] : LISTEN_TEN[ORDER[round]]; }

    private int[] stroke(int side, int times, int most) {
        int up = (side == 0) != flip ? 1 : -1;
        int[] out = now.clone();
        if (stage == 0) for (int i = 0; i < out.length; i++) out[i] += up * times * WIDE[round][i];
        else out[ORDER[round]] += up * times * (stage == 1 ? 2 : 1);
        for (int i = 0; i < out.length; i++) out[i] = Math.max(-most, Math.min(most, out[i]));
        return out;
    }

    /** What to play for A (0) or B (1). */
    int[] sound(int side) { return stroke(side, bigger, LIMIT); }

    /** A (0), B (1), or -1 when they sound alike. However big the difference was played, the sound takes the small step. */
    void pick(int side) {
        if (done) return;
        if (side >= 0) { now = stroke(side, 1, Tone.MOST); picked++; }
        if (++round == rounds()) done = true;
        flip = random.nextBoolean();
    }

    /** Ten more rounds from here, in smaller steps. */
    void more() { stage++; round = 0; done = false; }

    /** What changed, in words. */
    String says() {
        String[] names = {"bass", "warmth", "voice", "detail", "sparkle"};
        int[][] in = {{0, 1, 2}, {3, 4}, {5}, {6, 7}, {8, 9}};
        String more = "", less = "";
        for (int i = 0; i < in.length; i++) {
            double d = 0;
            for (int b : in[i]) d += now[b] - from[b];
            d /= in[i].length;
            if (d >= 0.75) more += "\t" + names[i]; else if (d <= -0.75) less += "\t" + names[i];
        }
        if (more.isEmpty() && less.isEmpty()) return java.util.Arrays.equals(now, from) ? "Nothing has changed." : "Very close to where you started.";
        return (more.isEmpty() ? "Less " + list(less) : "More " + list(more) + (less.isEmpty() ? "" : ", less " + list(less))) + " than before.";
    }

    private static String list(String tabbed) {
        String[] w = tabbed.substring(1).split("\t");
        StringBuilder s = new StringBuilder(w[0]);
        for (int i = 1; i < w.length; i++) s.append(i == w.length - 1 ? " and " : ", ").append(w[i]);
        return s.toString();
    }
}
