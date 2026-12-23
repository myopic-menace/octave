package com.ev.octave;

/**
 * The small change a song gets by itself: a little of what it lacks, a little off what stands out. The person's own sound
 * stays as it is; this is added to it. Pure Java, tested by test/ToneTest.java.
 *
 * What music usually looks like is from Pestana, Ma, Reiss, Barbosa and Black, "Spectral Characteristics of Popular
 * Commercial Recordings 1950-2010" (AES 135): a fall of about 5 dB an octave from 100 to 4000 Hz, faster above, and a cut
 * below 60 Hz. Kinds of music differ by several decibels, so only what goes beyond that is touched, and only by a part.
 */
final class Smart {
    private Smart() {}

    /** Decibels a song may differ before anything happens, the part of the rest that is made up for, and the most it can be. */
    private static final double FREE = 2.5, PART = 0.5, MOST = 3;
    /** How much faster or slower than usual, in decibels an octave, a kind of music may fall. */
    private static final double KIND = 0.8;
    /** A pitch this far below the usual isn't thin, it is not there: a flute has no bass to turn up. */
    private static final double FAINT = 12, GONE = 20;

    /** The usual strength of a third of an octave, before the ear's weighting. A third gets 3 dB an octave more than the paper's even steps in hertz. */
    private static double usual(double hertz) {
        double o = Math.log(hertz / 100) / Math.log(2), db = -2 * Math.max(0, Math.min(o, OVER)) - 5 * Math.max(0, o - OVER);
        return db - 8 * Math.max(0, Math.log(60 / hertz) / Math.log(2));
    }
    private static final double OVER = Math.log(40) / Math.log(2);

    /** Decibels for each of the ten sliders, in halves. music is what {@link Spectrum#value} found, or null. */
    static double[] change(double[] music) {
        int n = Tone.HERTZ.length;
        double[] out = new double[n];
        if (music == null) return out;
        double[] off = new double[n];
        for (int i = 0; i < n; i++) {
            double is = 0, was = 0;
            for (int b = 0; b < music.length; b++) if (Math.abs(Math.log(Spectrum.hertz(b) / Tone.HERTZ[i]) / Math.log(2)) < 0.5) {
                is += music[b];
                was += Spectrum.ear(Spectrum.hertz(b)) * Math.pow(10, usual(Spectrum.hertz(b)) / 10);
            }
            off[i] = 10 * Math.log10(Math.max(1e-12, is / was));
        }
        // jazz falls faster than dance music, and is meant to: that much of a slope is let be
        // (the middle of the slopes between any two bands, so that a hole or a peak doesn't count as one)
        double[] slopes = new double[(n - 2) * (n - 3) / 2];
        int at = 0;
        for (int i = 1; i < n - 1; i++) for (int k = i + 1; k < n - 1; k++) slopes[at++] = (off[k] - off[i]) / (k - i);
        double slope = middle(slopes);
        slope = Math.max(-KIND, Math.min(KIND, slope));
        for (int i = 0; i < n; i++) off[i] -= (i - 4.5) * slope;
        // the middle of what is there, from 62 to 8000 Hz, is where the song stands
        double stands = middle(java.util.Arrays.copyOfRange(off, 1, n - 1));
        double[] want = new double[n];
        for (int i = 0; i < n; i++) {
            double d = off[i] - stands, far = Math.max(0, Math.abs(d) - FREE);
            want[i] = -Math.signum(d) * far * PART;
            if (d < -FAINT) want[i] *= Math.max(0, (GONE + d) / (GONE - FAINT));
        }
        for (int i = 0; i < n; i++) {
            double v = (want[Math.max(0, i - 1)] + 2 * want[i] + want[Math.min(n - 1, i + 1)]) / 4, most = i == 0 || i == n - 1 ? MOST / 2 : MOST;
            if (want[i] == 0 && off[i] - stands < -GONE) v = Math.min(0, v); // nothing there to turn up
            out[i] = Math.round(2 * Math.max(-most, Math.min(most, v))) / 2.0;
        }
        return out;
    }

    private static double middle(double[] all) { java.util.Arrays.sort(all); int n = all.length; return (all[n / 2] + all[(n - 1) / 2]) / 2; }

    /**
     * How much less of a volume step the ear hears at each slider's pitch than at 1000 Hz: ISO 226:2003, where a step
     * at the ear is 0.25 / alpha of one at 1000 Hz. Only the bass, up to 250 Hz.
     */
    private static final double[] QUIET = {1 - 0.25 / 0.480, 1 - 0.25 / 0.409, 1 - 0.25 / 0.349, 1 - 0.25 / 0.301};
    /** Decibels below the top of the volume where the ear starts to miss the bass, and the most that is given back. */
    private static final double LOUD = 12, FULL = 6;

    /** What the bass gets back when the volume is this many decibels below its top; null for nothing. */
    static double[] quiet(double down) {
        double by = Math.max(0, down - LOUD);
        double[] out = new double[Tone.HERTZ.length];
        for (int i = 0; i < QUIET.length; i++) out[i] = Math.round(2 * Math.min(FULL * QUIET[i] / QUIET[0], by * QUIET[i])) / 2.0;
        return nothing(out) ? null : out;
    }

    static double[] both(double[] a, double[] b) {
        if (a == null || b == null) return a == null ? b : a;
        double[] out = a.clone();
        for (int i = 0; i < out.length; i++) out[i] += b[i];
        return out;
    }

    static boolean nothing(double[] change) { for (double d : change) if (d != 0) return false; return true; }

    /** What was done to this song, in words. */
    static String says(double[] change) {
        String[] names = {"bass", "warmth", "voice", "detail", "sparkle"};
        int[][] in = {{0, 1, 2}, {3, 4}, {5}, {6, 7}, {8, 9}};
        String more = "", less = "";
        for (double least = 1.2; least > 0.4 && more.isEmpty() && less.isEmpty(); least -= 0.7) for (int i = 0; i < in.length; i++) {
            double d = 0;
            for (int b : in[i]) d += change[b] / in[i].length;
            if (d >= least) more += "\t" + names[i]; else if (d <= -least) less += "\t" + names[i];
        }
        if (more.isEmpty() && less.isEmpty()) return nothing(change) ? "This song is fine as it is" : "This song: a very small change";
        return "This song: " + (more.isEmpty() ? "less " + EarTest.list(less) : "more " + EarTest.list(more) + (less.isEmpty() ? "" : ", less " + EarTest.list(less)));
    }
}
