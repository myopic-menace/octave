package com.ev.octave;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Finds songs like another one, by how they sound ({@link Feel}) and by what their files say. Pure Java, tested by test/AlikeTest.java. */
final class Alike {
    private Alike() {}

    /** What a song that nobody has listened to yet counts as: a little further than most. */
    private static final double UNKNOWN = 0.6;

    /**
     * The songs most like this one, nearest first. kinds: the genre by song number, where the file has one. liked: song keys.
     * A little chance is in it, so that the same song doesn't always bring the same ones. without: songs not to give, by number.
     */
    static List<Track> songs(Track to, List<Track> all, Step.Know know, Map<Long, String> kinds, Collection<String> liked, Set<Long> without, int many, Random random) {
        final Map<Track, Double> far = new HashMap<Track, Double>();
        Set<String> hearts = new HashSet<String>(liked), names = new HashSet<String>();
        Feel mine = know.feel(to);
        Set<String> kind = kinds(kinds.get(to.id));
        names.add(name(to));
        List<Track> near = new ArrayList<Track>();
        for (Track t : all) {
            if (t.id == to.id || without.contains(t.id) || t.durationMs < 60000 || t.durationMs > Math.max(12 * 60000, 2 * to.durationMs)) continue;
            Feel f = know.feel(t);
            double d = mine == null || f == null ? UNKNOWN : mine.far(f);
            Set<String> k = kinds(kinds.get(t.id));
            if (!kind.isEmpty() && !k.isEmpty()) d += Collections.disjoint(kind, k) ? 0.12 : -0.18;
            if (artist(t).equals(artist(to)) && !to.artist.equals(Track.NO_ARTIST)) d -= 0.15;
            if (to.year > 0 && t.year > 0) d += 0.12 * Math.min(1, Math.abs(t.year - to.year) / 25.0);
            if (hearts.contains(t.key)) d -= 0.03;
            far.put(t, d + 0.06 * random.nextDouble());
            near.add(t);
        }
        Collections.sort(near, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Double.compare(far.get(a), far.get(b)); } });
        List<Track> out = new ArrayList<Track>();
        Map<String, Integer> count = new HashMap<String, Integer>();
        int most = Math.max(2, many / 6);
        for (int round = 0; round < 2 && out.size() < many; round++) for (Track t : near) { // the second time for small libraries, where a few artists have it all
            if (out.size() >= many) break;
            Integer had = count.get(artist(t));
            if (round == 0 && had != null && had >= most) continue;
            if (!names.add(name(t))) continue; // the same song on another album
            count.put(artist(t), had == null ? 1 : had + 1);
            out.add(t);
        }
        return apart(out, 3);
    }

    /** The same songs, where possible with others between two of the same artist. Each moves as little as that takes. */
    static List<Track> apart(List<Track> songs, int between) {
        List<Track> left = new java.util.LinkedList<Track>(songs), out = new ArrayList<Track>(songs.size());
        java.util.LinkedList<String> last = new java.util.LinkedList<String>();
        while (!left.isEmpty()) {
            Track next = null;
            int looked = 0;
            for (java.util.Iterator<Track> i = left.iterator(); i.hasNext() && looked++ < 40; ) {
                Track t = i.next();
                if (last.contains(artist(t))) continue;
                next = t;
                i.remove();
                break;
            }
            if (next == null) next = left.remove(0);
            out.add(next);
            last.add(artist(next));
            if (last.size() > between) last.removeFirst();
        }
        return out;
    }

    private static String artist(Track t) { return Groups.bare(Groups.plain(Match.alone(t.artist))); }
    private static String name(Track t) { return Groups.bare(Groups.plain(Match.alone(t.title))) + "\n" + artist(t); }

    /** "Indie Rock; Dream Pop" is two kinds. What says nothing is left out. */
    static Set<String> kinds(String s) {
        Set<String> out = new HashSet<String>();
        if (s == null) return out;
        for (String k : s.split("[;,/|\\u0000]")) {
            String p = Groups.bare(Groups.plain(k.trim())).replace(" ", "");
            if (!p.isEmpty() && !p.equals("other") && !p.equals("unknown") && !p.equals("music") && !p.equals("genre")) out.add(p);
        }
        return out;
    }
}
