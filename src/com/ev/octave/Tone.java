package com.ev.octave;

/** The equalizer's five sliders and its ready-made sounds, in decibels. Pure Java, tested by test/ToneTest.java. */
final class Tone {
    private Tone() {}

    /** What each slider stands for, in hertz: the five bands most phones have. */
    static final int[] HERTZ = {60, 230, 910, 3600, 14000};
    static final String[] LABELS = {"60", "230", "910", "3.6k", "14k"};
    static final int MOST = 10;
    static final String[] NAMES = {"Flat", "Warm", "Bass", "Voice", "Bright"};
    static final int[][] SOUNDS = {{0, 0, 0, 0, 0}, {4, 3, 0, -1, -3}, {8, 5, 0, 0, 1}, {-4, 0, 5, 4, -1}, {-2, -1, 0, 4, 7}};

    /** The ready-made sound with these levels, or -1. */
    static int named(int[] levels) {
        for (int i = 0; i < SOUNDS.length; i++) if (java.util.Arrays.equals(SOUNDS[i], levels)) return i;
        return -1;
    }

    /** The level at any pitch, on straight lines between the sliders as the ear hears pitch. For phones with other bands. */
    static double at(int[] levels, double hertz) {
        if (hertz <= HERTZ[0]) return levels[0];
        for (int i = 1; i < HERTZ.length; i++) if (hertz <= HERTZ[i]) {
            double t = Math.log(hertz / HERTZ[i - 1]) / Math.log((double) HERTZ[i] / HERTZ[i - 1]);
            return levels[i - 1] + (levels[i] - levels[i - 1]) * t;
        }
        return levels[levels.length - 1];
    }

    /** How far the loudest slider goes up. The music is turned down by as much, so that it can't distort. */
    static int boost(int[] levels) { int most = 0; for (int l : levels) most = Math.max(most, l); return most; }

    static String write(int[] levels) { StringBuilder s = new StringBuilder(); for (int l : levels) s.append(s.length() > 0 ? "," : "").append(l); return s.toString(); }

    static int[] read(String s) {
        int[] out = new int[HERTZ.length];
        String[] each = s == null ? new String[0] : s.split(",");
        if (each.length != out.length) return out;
        try { for (int i = 0; i < out.length; i++) out[i] = Math.max(-MOST, Math.min(MOST, Integer.parseInt(each[i].trim()))); }
        catch (NumberFormatException e) { return new int[HERTZ.length]; }
        return out;
    }
}
