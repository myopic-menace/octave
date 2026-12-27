package com.ev.octave;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The equalizer's ten sliders, its ready-made sounds and the person's own, in decibels. Pure Java, tested by test/ToneTest.java. */
final class Tone {
    private Tone() {}

    /** What each slider stands for, in hertz: one for every octave. */
    static final int[] HERTZ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final String[] LABELS = {"31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
    static final int MOST = 10;
    /** The five sliders until 0.9.3. Sounds saved with them are carried over. */
    private static final int[] FIVE = {60, 230, 910, 3600, 14000};
    /** Even is last because only the headphones it was made for offer it: see {@link #offers}. */
    static final String[] NAMES = {"Flat", "Warm", "Bass", "Voice", "Bright", "Dreamy", "Punchy", "Airy", "Even"};
    static final int EVEN = 8;
    static final int[][] SOUNDS = {new int[10], widen(4, 3, 0, -1, -3), widen(8, 5, 0, 0, 1), widen(-4, 0, 5, 4, -1), widen(-2, -1, 0, 4, 7),
        /* For bedroom pop, for rock with thick guitars, and for detail: as Everett picked them by ear in the lab of 24 December 2026. */
        {1, 3, 2, 0, -1, -1, -1, -2, 2, 5}, {0, 3, 4, 2, -1, 0, 2, 3, 1, 0}, {-1, -1, -1, -2, 0, 1, 2, 2, 3, 4},
        /* The WH-1000XM6 brought halfway to a neutral sound, as Everett picked it: the average of two published measurements, by Kuulokenurkka and Super Review, from AutoEq (MIT). */
        {-3, -3, -3, -1, 0, 1, -1, 0, 1, 0}};

    private static int[] widen(int... five) {
        int[] ten = new int[HERTZ.length];
        for (int i = 0; i < ten.length; i++) ten[i] = (int) Math.round(at(five, HERTZ[i]));
        return ten;
    }

    /** Whether a ready-made sound belongs on what the music comes out of, as {@link Output#name} says it. */
    static boolean offers(int sound, String output) { return sound != EVEN || output != null && output.toUpperCase(java.util.Locale.ROOT).contains("WH-1000XM6"); }

    /** The ready-made sound with these levels, or -1. */
    static int named(int[] levels) {
        for (int i = 0; i < SOUNDS.length; i++) if (Arrays.equals(SOUNDS[i], levels)) return i;
        return -1;
    }

    /** The level at any pitch, on straight lines between the sliders as the ear hears pitch. */
    static double at(int[] levels, double hertz) { return at(plus(levels, null), hertz); }
    static double at(double[] levels, double hertz) {
        int[] on = levels.length == FIVE.length ? FIVE : HERTZ;
        if (hertz <= on[0]) return levels[0];
        for (int i = 1; i < on.length; i++) if (hertz <= on[i]) {
            double t = Math.log(hertz / on[i - 1]) / Math.log((double) on[i] / on[i - 1]);
            return levels[i - 1] + (levels[i] - levels[i - 1]) * t;
        }
        return levels[levels.length - 1];
    }

    /** How far the loudest slider goes up. The music is turned down by as much, so that it can't distort. */
    static double boost(double[] levels) { double most = 0; for (double l : levels) most = Math.max(most, l); return most; }

    /** A whole sound turned up or down: 100 percent is as it is, 0 is flat, 200 twice as much, as far as the sliders go. */
    static double[] strong(int[] levels, int percent) {
        double[] out = new double[levels.length];
        for (int i = 0; i < out.length; i++) out[i] = Math.max(-MOST, Math.min(MOST, levels[i] * percent / 100.0));
        return out;
    }

    /** The same in whole decibels, for the sliders to stand on. */
    static int[] whole(int[] levels, int percent) {
        double[] s = strong(levels, percent);
        int[] out = new int[s.length];
        for (int i = 0; i < out.length; i++) out[i] = (int) Math.round(s[i]);
        return out;
    }

    static double[] plus(int[] levels, double[] change) { return plus(strong(levels, 100), change); }

    /** A sound with a song's own small change on top; change may be null. */
    static double[] plus(double[] levels, double[] change) {
        double[] out = new double[levels.length];
        for (int i = 0; i < out.length; i++) out[i] = levels[i] + (change == null ? 0 : change[i]);
        return out;
    }

    static int boost(int[] levels) { int most = 0; for (int l : levels) most = Math.max(most, l); return most; }

    /** The equalizer inside headphones: as many sliders at the same pitches, but only this many steps up or down. */
    static final int KEPT = 6;

    /** A sound as headphones can keep it. One that goes further is made softer as a whole, so that its shape stays. */
    static int[] fit(double[] levels) {
        double most = 0;
        for (double l : levels) most = Math.max(most, Math.abs(l));
        int[] out = new int[levels.length];
        for (int i = 0; i < out.length; i++) out[i] = (int) Math.round(most > KEPT ? levels[i] * KEPT / most : levels[i]);
        return out;
    }

    static boolean fits(double[] levels) { for (double l : levels) if (Math.abs(l) > KEPT) return false; return true; }
    static boolean flat(int[] levels) { for (int l : levels) if (l != 0) return false; return true; }

    static String write(int[] levels) { StringBuilder s = new StringBuilder(); for (int l : levels) s.append(s.length() > 0 ? "," : "").append(l); return s.toString(); }

    static int[] read(String s) {
        String[] each = s == null ? new String[0] : s.split(",");
        if (each.length != HERTZ.length && each.length != FIVE.length) return new int[HERTZ.length];
        int[] out = new int[each.length];
        try { for (int i = 0; i < out.length; i++) out[i] = Math.max(-MOST, Math.min(MOST, Integer.parseInt(each[i].trim()))); }
        catch (NumberFormatException e) { return new int[HERTZ.length]; }
        return out.length == HERTZ.length ? out : widen(out);
    }

    // ---------- The person's own sounds ----------

    static final class Mine {
        final String name;
        final int[] levels;
        Mine(String name, int[] levels) { this.name = name; this.levels = levels; }
    }

    static String clean(String name) { return name.replaceAll("\\s+", " ").trim(); }

    static String writeAll(List<Mine> all) {
        StringBuilder s = new StringBuilder();
        for (Mine m : all) s.append(write(m.levels)).append('\t').append(m.name).append('\n');
        return s.toString();
    }

    static List<Mine> readAll(String s) {
        List<Mine> all = new ArrayList<Mine>();
        if (s != null) for (String l : s.split("\n")) {
            int tab = l.indexOf('\t');
            if (tab <= 0 || tab == l.length() - 1) continue;
            String name = l.substring(tab + 1);
            all.add(new Mine(taken(name) ? name + " (mine)" : name, read(l.substring(0, tab)))); // saved before Octave had one of that name
        }
        return all;
    }

    /** What a sound is called: ready-made, one of the person's own, or null. */
    static String name(int[] levels, List<Mine> mine) {
        int n = named(levels);
        if (n >= 0) return NAMES[n];
        for (Mine m : mine) if (Arrays.equals(m.levels, levels)) return m.name;
        return null;
    }

    static boolean taken(String name) { for (String n : NAMES) if (n.equalsIgnoreCase(name)) return true; return false; }
}
