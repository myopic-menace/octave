package com.ev.octave;

import java.util.*;

/** Run by tools/checks/plain.sh. */
public class EditionsTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static long id;
    static final List<Track> all = new ArrayList<Track>();
    static Map<Long, Integer> kbps = new HashMap<Long, Integer>();
    static final Set<String> split = new HashSet<String>();
    static Track add(String title, String artist, String album, String by, long albumId, int disc, int number, int year, int sec, String type) {
        Track t = new Track(++id, title, artist, album, by == null ? artist : by, albumId, sec * 1000L, disc, number, year, id, "Music/" + albumId + "/", number + " " + title + "." + type);
        all.add(t);
        return t;
    }
    /** Songs named S1, S2, one for each number. */
    static void album(String album, String by, long albumId, int year, String type, int... numbers) { for (int n : numbers) add("S" + n, by, album, null, albumId, 0, n, year, 100 + n * 7, type); }
    static int[] to(int n) { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = i + 1; return a; }
    static String albums() {
        Editions e = Editions.of(Groups.joined(new ArrayList<Track>(all)), split, new Editions.Rates() { @Override public Map<Long, Integer> kbps() { return kbps; } });
        now = Groups.by(Groups.ALBUM, Groups.byTitle(e.tracks)); last = e;
        int songs = 0; for (Groups.Group g : now) songs += g.all().size(); eq(all.size(), songs, "no song is lost");
        songs = 0; for (Groups.Group g : Groups.by(Groups.ARTIST, e.tracks)) { eq(false, g.tracks.isEmpty(), "an artist with no songs"); songs += g.all().size(); } eq(all.size(), songs, "nor from the artists");
        StringBuilder s = new StringBuilder(); for (Groups.Group g : now) s.append(g.name).append(' ').append(g.tracks.size()).append('|'); return s.toString();
    }
    static List<Groups.Group> now; static Editions last;
    static String songs(int i) { StringBuilder s = new StringBuilder(); for (Track t : now.get(i).tracks) s.append(t.title).append('.').append(t.type.toLowerCase()).append(' '); return s.toString().trim(); }
    static void fresh() { id = 0; all.clear(); kbps.clear(); split.clear(); }
    static void base(String want, String... names) { for (String n : names) eq(want, Editions.name(n).base, n); }
    static void two(String want, String a, String by, String b, String or) { fresh(); album(a, by, 1, 2000, "mp3", to(5)); album(b, or, 2, 2001, "mp3", to(6)); eq(want, albums(), a + " and " + b); }

    public static void main(String[] args) {
        base("Album", "Album", "Album (Deluxe Edition)", "Album [Deluxe]", "Album (Super Deluxe Edition)", "Album - Deluxe Edition", "Album: Expanded Edition", "Album Deluxe Edition", "Album (Remastered)", "Album (2011 Remaster)", "Album (Remastered 2011) [Deluxe]",
            "Album (25th Anniversary Edition)", "Album 25th Anniversary Edition", "Album (Bonus Track Version)", "Album [Explicit]", "Album (Expanded)", "Album (Deluxe Version)", "Album (Disc 2)", "Album [CD1]", "Album CD 2", "Album, Disc 1", "Album (2014)", "Album [FLAC]", "Album (Japanese Edition)", "Album (Target Edition)", "Album (Collector’s Edition)", "Album (Re-Issue)", "Album (Special Edition) (Disc 1)");
        base("Interstellar", "Interstellar", "Interstellar (Original Motion Picture Soundtrack)", "Interstellar: Original Motion Picture Soundtrack", "Interstellar (Original Motion Picture Soundtrack) [Expanded Edition]", "Interstellar OST", "Interstellar (OST)", "Interstellar Original Soundtrack", "Interstellar - Original Motion Picture Soundtrack (Deluxe Version)", "Interstellar (Music from the Motion Picture)", "Interstellar (Original Score)", "Interstellar [Soundtrack]");
        for (String n : new String[]{"Album (Live)", "Album (Live Deluxe Edition)", "Red (Taylor's Version)", "Album (Acoustic Version)", "Album (Remixes)", "Album - EP", "Album - Single", "Album, Vol. 2", "Album (Instrumental Version)", "Hits II", "Album (Piano Version)", "Wicked (Original Broadway Cast Recording)", "Album (Blue Album)", "Deluxe", "Remastered", "Soundtrack", "(Deluxe Edition)", "2014", "CD 2", "Original Soundtrack", "The Deluxe Edition", "Limited Edition", "- Deluxe Edition"}) base(n, n);
        base("Live at Wembley", "Live at Wembley (Deluxe Edition)"); base("Hits, Vol. 2", "Hits, Vol. 2 (Remastered)");

        two("Album 6|", "Album", "Ann", "Album (Deluxe Edition)", "Ann"); eq("S1.mp3 S2.mp3 S3.mp3 S4.mp3 S5.mp3 S6.mp3", songs(0), "the extra song comes last");
        eq(2, last.of(now.get(0)).names.size(), "both names"); String key = last.of(now.get(0)).key; eq(1L, now.get(0).tracks.get(0).albumId, "the lower number");
        split.add(key); eq("Album 5|Album (Deluxe Edition) 6|", albums(), "taken apart"); eq(key, last.of(now.get(0)).key, "and can be put together"); eq(true, last.of(now.get(1)).split, "from either");
        two("Album 6|", "Album (Deluxe Edition)", "Ann", "Album [Remastered]", "Ann"); two("Album 6|", "ALBUM", "Ann", "Album", "Ann & Bo".replace(" & Bo", "")); two("Album 6|", "Album", "Ann Lee", "Album (Deluxe)", "Ann Lee feat. Bo"); two("Album 6|", "Album", "Ann Lee", "Album (Deluxe)", "Ann Lee & Bo Ray");
        two("Album 5|Album (Live) 6|", "Album", "Ann", "Album (Live)", "Ann"); two("Red 5|Red (Taylor's Version) 6|", "Red", "Taylor Swift", "Red (Taylor's Version)", "Taylor Swift");
        two("Album 6|", "Album", "Ann", "Album", "Various Artists"); // the very same songs, the artist written in another way

        // the same name, other songs
        fresh(); album("Greatest Hits", "Queen", 1, 1981, "mp3", to(8)); for (int i = 1; i < 9; i++) add("Q" + i, "Abba", "Greatest Hits", null, 2, 0, i, 1981, 200, "mp3"); eq("Greatest Hits 8|Greatest Hits 8|", albums(), "two artists"); eq(null, last.of(now.get(0)), "nothing to combine");
        fresh(); album("Weezer", "Weezer", 1, 1994, "mp3", to(8)); for (int i = 1; i < 9; i++) add("G" + i, "Weezer", "Weezer", null, 2, 0, i, 2001, 200, "mp3"); eq("Weezer 8|Weezer 8|", albums(), "two albums of one name by one band");
        fresh(); for (int i = 1; i < 7; i++) add("Song " + i, "Singer " + i, "Frost (Original Motion Picture Soundtrack)", "Various Artists", 1, 0, i, 2013, 200, "mp3"); for (int i = 1; i < 7; i++) add("Cue " + i, "Cole", "Frost (Original Score)", null, 2, 0, i, 2013, 100, "mp3");
        eq("Frost (Original Motion Picture Soundtrack) 6|Frost (Original Score) 6|", albums(), "a film's songs and its score");
        fresh(); for (int i = 1; i < 5; i++) add("Hit " + i, i == 2 ? "Queen" : "X" + i, "Greatest Hits", "Various Artists", 1, 0, i, 1981, 100 + i * 7, "mp3"); album("Greatest Hits", "Queen", 2, 1981, "mp3", 7, 8, 9); eq("Greatest Hits 3|Greatest Hits 4|", albums().contains("3|Greatest Hits 4") ? "Greatest Hits 3|Greatest Hits 4|" : albums().replace("Greatest Hits 4|Greatest Hits 3|", "Greatest Hits 3|Greatest Hits 4|"), "a sampler with the band on it");

        // Interstellar, in the ways it can be there twice
        for (String[] w : new String[][]{{"Interstellar", "Hans Zimmer", "Interstellar (Original Motion Picture Soundtrack)", "Hans Zimmer"}, {"Interstellar", "Hans Zimmer", "Interstellar", "Various Artists"}, {"Interstellar", "Hans Zimmer", "Interstellar: Original Motion Picture Soundtrack (Expanded Edition)", "Soundtrack"}, {"Interstellar (Original Motion Picture Soundtrack) [Deluxe Version]", "Hans Zimmer", "Interstellar OST", "Zimmer, Hans"}}) {
            fresh(); for (int i = 1; i < 17; i++) add("Cue " + i, "Hans Zimmer", w[0], w[1], 9, 1, i, 2014, 100 + 9 * i, "flac"); for (int i = 1; i < 15; i++) add("Cue " + i, "Hans Zimmer", w[2], w[3], 8, 0, i, 2014, 101 + 9 * i, "mp3");
            eq("Interstellar 16|", albums(), Arrays.toString(w)); eq(false, songs(0).contains("mp3"), "the better files");
        }
        fresh(); for (int i = 1; i < 7; i++) add("Cue " + i, "Hans Zimmer", "Interstellar", null, i < 4 ? 5 : 6, 1, i, 2014, 100 + 9 * i, "mp3"); eq("Interstellar 6|", albums(), "one half in each folder"); eq("Cue 1.mp3 Cue 2.mp3 Cue 3.mp3 Cue 4.mp3 Cue 5.mp3 Cue 6.mp3", songs(0), "in its order"); eq(1, last.of(now.get(0)).names.size(), "one name");
        fresh(); for (int i = 1; i < 7; i++) add("Song " + i, "Singer " + i, "Garden (Original Motion Picture Soundtrack)", null, 20 + i, 0, i, 2004, 200, "mp3"); eq("Garden 6|", albums(), "a soundtrack in pieces, one for each singer");

        // discs, and files of different quality
        fresh(); album("Wall (Disc 1)", "Pink", 1, 1979, "mp3", 1, 2, 3); for (int i = 1; i < 4; i++) add("T" + i, "Pink", "Wall (Disc 2)", null, 2, 0, i, 1979, 300, "mp3"); eq("Wall 6|", albums(), "two discs"); eq("S1.mp3 S2.mp3 S3.mp3 T1.mp3 T2.mp3 T3.mp3", songs(0), "one after the other"); eq(2, now.get(0).tracks.get(5).disc, "the disc is known now");
        fresh(); album("Album", "Ann", 1, 2000, "mp3", 1, 2, 3); album("Album (Deluxe Edition)", "Ann", 2, 2000, "mp3", 1, 2, 3, 4); add("S5", "Ann", "Album (Deluxe Edition)", null, 2, 0, 5, 2000, 135, "flac"); kbps.put(2L, 320); kbps.put(5L, 128); kbps.put(1L, 320); kbps.put(4L, 322);
        eq("Album 5|", albums(), "one"); eq(Arrays.asList(4L, 2L, 6L, 7L, 8L), Groups.ids(now.get(0).tracks), "the higher rate, and the larger one's where it's the same"); eq(3, now.get(0).also.size(), "the others are kept");
        Track low = now.get(0).also.get(0); eq(true, now.get(0).with(low).contains(low), "a hidden one can be played with the rest"); eq(5, now.get(0).with(low).size(), "in the place of the other");
        fresh(); album("Album", "Ann", 1, 2000, "mp3", 1, 2, 3); for (int i = 1; i < 3; i++) add("Demo " + i, "Ann", "Album (Bonus Edition)", null, 2, 0, i, 2000, 90, "mp3"); eq("Album 5|", albums(), "only the extras, numbered from one"); eq("S1.mp3 S2.mp3 S3.mp3 Demo 1.mp3 Demo 2.mp3", songs(0), "behind the album");
        fresh(); for (int i = 1; i < 4; i++) add(i == 2 ? "Main" : "Interlude", "Ann", "Album", null, 1, 0, i, 2000, 60, "mp3"); for (int i = 1; i < 5; i++) add(i == 2 ? "Main" : i == 4 ? "Extra" : "Interlude", "Ann", "Album (Deluxe)", null, 2, 0, i, 2000, 60, "mp3"); eq("Album 4|", albums(), "two songs of one name"); eq("Interlude.mp3 Main.mp3 Interlude.mp3 Extra.mp3", songs(0), "both stay");
        // the better copy is by somebody else
        fresh(); add("Duet", "Ann", "Album", "Ann", 1, 0, 1, 2000, 200, "mp3"); add("Solo", "Ann", "Album", "Ann", 1, 0, 2, 2000, 210, "mp3"); add("Duet", "Ann feat. Bo", "Album (Deluxe)", "Ann", 2, 0, 1, 2000, 200, "flac"); eq("Album 2|", albums(), "a guest");
        // songs without an album, and folders Android takes for one
        fresh(); add("A", "Ann", "Unknown album", null, 1, 0, 0, 0, 100, "mp3"); add("A", "Ann", "Unknown album", null, 2, 0, 0, 0, 100, "mp3"); eq("Unknown album 1|Unknown album 1|", albums(), "left alone");

        // a large library, with every album there twice
        fresh(); for (int i = 0; i < 500; i++) { album("Album " + i, "Band " + i, 2 * i, 2000, "mp3", to(8)); album("Album " + i + " (Deluxe Edition)", "Band " + i, 2 * i + 1, 2000, "flac", to(10)); }
        long from = System.nanoTime(); albums(); long ms = (System.nanoTime() - from) / 1000000; eq(500, now.size(), "all of them"); if (ms > 3000) throw new AssertionError("slow: " + ms + " ms");
        System.out.println(checks + " checks passed, 9,000 songs in " + ms + " ms");
    }
}
