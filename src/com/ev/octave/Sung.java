package com.ev.octave;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds a song by a line that is sung in it. Tested by test/SungTest.java. */
final class Sung {
    private Sung() {}

    /** Where the words are in a song. */
    static final class Place {
        /** The line, or as much of the next one as was asked for too. */
        final String line;
        /** When it is sung; -1 where the words have no times. */
        final long ms;
        Place(String line, long ms) { this.line = line; this.ms = ms; }
    }

    private static String bare(String s) { return Groups.bare(Groups.plain(s)).trim().replaceAll("\\s+", " "); }

    /** All the words in a row, so that a search can run on over the end of a line. */
    static String bare(Lyrics l) {
        StringBuilder b = new StringBuilder(" ");
        for (Lyrics.Line x : l.lines) { String s = bare(x.text); if (!s.isEmpty()) b.append(s).append(' '); }
        return b.toString();
    }

    /** What to look for in {@link #bare(Lyrics)}; null when it is too short to say anything. It has to start with a whole word; the last one may be half typed. */
    static String look(String typed) {
        String s = bare(typed);
        boolean letters = true; // a few signs say more in Japanese than in English
        for (int i = 0; i < s.length(); i++) letters &= s.charAt(i) < 0x2E80;
        return s.length() < (letters ? 4 : 2) ? null : " " + s;
    }

    static Place find(Lyrics l, String look) {
        if (l == null || look == null) return null;
        int at = bare(l).indexOf(look);
        if (at < 0) return null;
        int end = at + look.length(), from = 0;
        String line = null;
        long ms = -1;
        for (Lyrics.Line x : l.lines) {
            String s = bare(x.text);
            if (s.isEmpty()) continue;
            int to = from + s.length() + 1; // with the space before it
            if (line == null && at < to) { line = x.text; ms = x.ms; }
            else if (line != null && from < end - 1) line += " / " + x.text;
            if (line != null && end <= to) break;
            from = to;
        }
        return line == null ? null : new Place(line, ms);
    }

    /** A song in which the words are sung. */
    static final class Hit {
        final Track song;
        final String line;
        final long ms;
        Hit(Track song, Place p) { this.song = song; line = p.line; ms = p.ms; }
    }
    static final int MOST = 20;
    /** The songs on this phone. */
    interface Songs { /** null when it is gone. */ Track find(String key); }

    /** From songs and their words, as {@link Known} keeps them: the ones on this phone that aren't in named, those he likes and plays most first. */
    static List<Hit> search(List<String[]> kept, String look, Songs l, Collection<Track> named, List<String> first) {
        final Map<String, Integer> place = new HashMap<String, Integer>();
        for (String k : first) if (!place.containsKey(k)) place.put(k, place.size());
        Set<Track> had = new HashSet<Track>(named);
        final List<Track> songs = new ArrayList<Track>();
        Map<Track, String> words = new HashMap<Track, String>();
        for (String[] k : kept) {
            Track t = l.find(k[0]);
            if (t != null && !had.contains(t)) { songs.add(t); words.put(t, k[1]); }
        }
        Collections.sort(songs, new Comparator<Track>() { @Override public int compare(Track a, Track b) {
            Integer x = place.get(a.key), y = place.get(b.key);
            int c = Integer.compare(x == null ? Integer.MAX_VALUE : x, y == null ? Integer.MAX_VALUE : y);
            return c != 0 ? c : a.plainTitle().compareTo(b.plainTitle());
        } });
        List<Hit> out = new ArrayList<Hit>();
        for (Track t : songs) {
            Place p = find(Lyrics.of(words.get(t)), look);
            if (p != null) out.add(new Hit(t, p));
            if (out.size() == MOST) break;
        }
        return out;
    }
}
