package com.ev.octave;

import java.util.*;

/** Run: tools/checks/plain.sh */
public class AlikeTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static Track song(int id, String title, String artist, int year, int minutes) { return new Track(id, title, artist, "Album " + artist, artist, id, minutes * 60000, 1, 1, year, 0, "Music/", id + ".mp3"); }

    public static void main(String[] a) {
        final Map<Long, Feel> known = new HashMap<Long, Feel>();
        Map<Long, String> kinds = new HashMap<Long, String>();
        List<Track> all = new ArrayList<Track>();
        Random r = new Random(2);
        for (int i = 0; i < 300; i++) { // three worlds of sound, twenty artists in each
            int w = i % 3;
            all.add(song(i, "Song " + i, "Artist " + i % 60, 1980 + 15 * w, 4));
            double[] tone = new double[Feel.BANDS], moves = new double[Feel.BANDS];
            for (int b = 0; b < tone.length; b++) { tone[b] = 8 * Math.sin(b * (w + 1) / 4.0) + 2 * r.nextGaussian(); moves[b] = 3 + 2 * w + 0.5 * r.nextGaussian(); }
            if (i % 5 != 4) known.put((long) i, new Feel(80 + 25 * w + 5 * r.nextDouble(), 0.6, 2 + w, tone, moves));
        }
        Step.Know know = new Step.Know() { @Override public Feel feel(Track t) { return known.get(t.id); } };
        Track to = all.get(1);
        List<Track> got = Alike.songs(to, all, know, kinds, Collections.<String>emptyList(), new HashSet<Long>(), 40, new Random(4));
        int same = 0;
        for (Track t : got) if (t.id % 3 == 1) same++;
        is(got.size() == 40 && same >= 38, "songs that sound like it: " + same);
        is(!got.contains(to) && new HashSet<Track>(got).size() == 40, "each once, and not itself");
        for (int i = 3; i < 30; i++) for (int k = 1; k <= 3; k++) is(!got.get(i).artist.equals(got.get(i - k).artist), "artists take turns");
        is(!got.equals(Alike.songs(to, all, know, kinds, Collections.<String>emptyList(), new HashSet<Long>(), 40, new Random(5))), "not the same each time");

        // nothing is known about the sound yet: what the files say has to do
        known.clear();
        for (Track t : all) kinds.put(t.id, new String[]{"Rock", "Jazz; Swing", "Hip-Hop"}[(int) (t.id % 3)]);
        same = 0;
        for (Track t : Alike.songs(to, all, know, kinds, Collections.<String>emptyList(), new HashSet<Long>(), 40, new Random(4))) if (t.id % 3 == 1) same++;
        is(same == 40, "by genre: " + same);

        List<Track> few = Arrays.asList(to, song(500, "Song 1", "Artist 1 feat. Somebody", 2000, 4), song(501, "Other", "Artist 1", 2000, 4), song(502, "Jingle", "X", 2000, 0), song(503, "Two hour mix", "Y", 2000, 120), song(504, "New", "Z", 2000, 4));
        got = Alike.songs(to, few, know, kinds, Collections.<String>emptyList(), new HashSet<Long>(Collections.singleton(504L)), 40, new Random(4));
        is(got.size() == 1 && got.get(0).id == 501, "no copies, jingles, long mixes or songs that were there already: " + got.size());
        is(Alike.songs(to, Collections.singletonList(to), know, kinds, Collections.<String>emptyList(), new HashSet<Long>(), 40, new Random(4)).isEmpty(), "the only song");
        is(Alike.kinds("Indie Rock/Dream Pop;Other").equals(new HashSet<String>(Arrays.asList("indierock", "dreampop"))) && Alike.kinds(null).isEmpty(), "kinds");
        System.out.println("Alike checks passed");
    }
}
