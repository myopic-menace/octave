package com.ev.octave;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which songs are there more than once, and which copy sounds best. Careful on purpose, because the others are deleted:
 * copies have the same title, artist and length. A live version or a remix is not one, and neither is the same song on
 * another album, as Everett picked it. Pure Java, tested by test/TwinsTest.java.
 */
final class Twins {
    private Twins() {}

    /** One copy and what its file says. */
    static final class Copy {
        final Track t;
        /** As it is written in the song; null when it doesn't say. Android puts the name of the folder there instead. */
        String album;
        long size;
        /** The kind of sound: "FLAC", "ALAC", "MP3". */
        String kind = "";
        boolean lossless, art, words, holds;
        /** For lossless files; 0 when it is not known. */
        int bits, rate;
        /** For the others. */
        int kbps;
        Copy(Track t) { this.t = t; kind = t.type; }

        /** "24-bit, 96 kHz" or "320 kbps"; empty when it is not known. */
        String quality() {
            if (!lossless) return kbps > 0 ? kbps + " kbps" : "";
            String r = rate <= 0 ? "" : (rate % 1000 == 0 ? String.valueOf(rate / 1000) : String.valueOf(rate / 100 / 10f)) + " kHz";
            return bits <= 0 ? r : r.isEmpty() ? bits + "-bit" : bits + "-bit, " + r;
        }
        String name() { String q = quality(); return kind.isEmpty() ? q : q.isEmpty() ? kind : kind + ", " + q; }
        private long sound() { return lossless ? 1000000L + (long) (bits <= 0 ? 16 : bits) * (rate <= 0 ? 44100 : rate) : (kbps + 4) / 8; } // a file's own numbers can be off by a little
        private int extras() { return (art ? 1 : 0) + (words ? 1 : 0) + (album != null ? 1 : 0); }
    }

    /** Seconds of silence at the end differ from one program to the next. */
    private static final long APART_MS = 2000;

    /** Songs that may be copies of each other, going by what Android knows. Quick, also with thousands of songs. */
    static List<List<Track>> alike(List<Track> all) {
        Map<String, List<Track>> by = new LinkedHashMap<String, List<Track>>();
        for (Track t : all) {
            if (!Names.ours(t)) continue;
            String[] n = Names.name(t);
            String who = t.artist.equals(Track.NO_ARTIST) ? n[1] : t.artist;
            String key = Match.letters(Match.alone(n[0])) + "|" + (who == null ? "" : Match.letters(Match.alone(who)));
            List<Track> l = by.get(key);
            if (l == null) by.put(key, l = new ArrayList<Track>());
            l.add(t);
        }
        List<List<Track>> out = new ArrayList<List<Track>>();
        for (List<Track> l : by.values()) {
            if (l.size() < 2) continue;
            Collections.sort(l, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Long.compare(a.durationMs, b.durationMs); } });
            List<Track> now = null;
            for (Track t : l) {
                if (now == null || t.durationMs - now.get(0).durationMs > APART_MS) { now = new ArrayList<Track>(); out.add(now); }
                now.add(t);
            }
        }
        for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).size() < 2) out.remove(i);
        return out;
    }

    /** Takes apart what lies on different albums, and puts the best sound first. */
    static List<List<Copy>> copies(List<Copy> alike) {
        List<Copy> in = new ArrayList<Copy>(alike);
        Collections.sort(in, new Comparator<Copy>() { @Override public int compare(Copy a, Copy b) { return says(b) - says(a); } private int says(Copy c) { return (c.album != null ? 2 : 0) + (c.t.number > 0 ? 1 : 0); } });
        List<List<Copy>> out = new ArrayList<List<Copy>>();
        for (Copy c : in) {
            List<Copy> home = null;
            for (List<Copy> l : out) { boolean all = true; for (Copy x : l) all &= same(c, x); if (all && home == null) home = l; }
            if (home == null) out.add(home = new ArrayList<Copy>());
            home.add(c);
        }
        for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).size() < 2) out.remove(i); else Collections.sort(out.get(i), BEST);
        return out;
    }

    private static boolean same(Copy a, Copy b) {
        boolean unsigned = Names.name(a.t)[1] == null && a.t.artist.equals(Track.NO_ARTIST);
        if (unsigned && a.size != b.size) return false; // "Track 1" by nobody can be anything
        if (a.album == null || b.album == null) return true;
        if (!Match.letters(a.album).equals(Match.letters(b.album))) return false;
        return a.t.number == 0 || b.t.number == 0 || a.t.number == b.t.number && (a.t.disc == 0 || b.t.disc == 0 || a.t.disc == b.t.disc);
    }

    /** Lossless before the rest, then the higher number, then the one with more to it. */
    private static final Comparator<Copy> BEST = new Comparator<Copy>() { @Override public int compare(Copy a, Copy b) {
        int c = Long.compare(b.sound(), a.sound());
        if (c == 0) c = b.extras() - a.extras();
        if (c == 0) c = Boolean.compare(b.holds, a.holds);
        if (c == 0) c = Long.compare(a.t.addedSec, b.t.addedSec);
        return c != 0 ? c : a.t.key.compareTo(b.t.key);
    } };
}
