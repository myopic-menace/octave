package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/gt src/com/ev/octave/{Track,Groups,Match,Names,Tags}.java test/GroupsTest.java && java -cp /tmp/gt com.ev.octave.GroupsTest */
public class GroupsTest {
    static int checks;
    static void eq(Object want, Object got, String what) {
        checks++;
        if (!want.equals(got)) throw new AssertionError(what + ": wanted " + want + ", got " + got);
    }
    static Track t(long id, String title, String artist, String album, long albumId, int disc, int n, String folder) {
        return new Track(id, title, artist, album, artist, albumId, 200000, disc, n, 2020, id, folder, id + ".mp3");
    }
    static String names(List<Groups.Group> g) { StringBuilder s = new StringBuilder(); for (Groups.Group x : g) s.append(x.name).append('|'); return s.toString(); }
    static Groups.Group folder(List<Groups.Group> all, String id) { for (Groups.Group g : all) if (g.id.equals(id)) return g; return null; }
    static void folders(List<Track> small) {
        List<Groups.Group> f = Groups.by(Groups.FOLDER, small);
        eq(Arrays.asList(5L, 6L, 3L, 2L, 1L), Groups.ids(folder(f, "Music/").tracks), "a folder's own songs, then its subfolder's, in the order of the album"); eq("1 folder, 5 songs", folder(f, "Music/").sub, "all of them counted");
        eq(6, folder(f, "/").tracks.size(), "the top holds everything when it has a song of its own"); eq(3, folder(f, "Music/Rock/").tracks.size(), "a folder with nothing inside it");
        eq("Music|Phone storage|Rock|", names(Groups.topFolders(f)), "Music and the top are in the list when songs lie right in them");
        // HQ has no songs of its own, and a name that starts the same is not inside it
        f = Groups.by(Groups.FOLDER, Arrays.asList(t(1, "A", "x", "", 1, 0, 0, "Music/HQ/Zed/"), t(2, "B", "x", "", 1, 0, 0, "Music/HQ 2/"), t(3, "C", "x", "", 1, 0, 0, "Music/HQ/Élan/CD1/"),
            t(4, "D", "x", "", 1, 0, 0, "Music/HQ/Élan/CD2/"), t(5, "E", "x", "", 1, 0, 0, "Music/HQ/abc/"), t(6, "F", "x", "", 1, 0, 0, "Android/media/app/Audio/")));
        eq("Android|HQ|HQ 2|", names(Groups.topFolders(f)), "the list starts with what is in Music, and the other folders");
        eq("abc|Élan|Zed|", names(folder(f, "Music/HQ/").inside), "one level at a time"); eq("CD1|CD2|", names(folder(f, "Music/HQ/Élan/").inside), "the level below");
        eq("5 folders, 4 songs", folder(f, "Music/HQ/").sub, "folders to any depth"); eq("app|", names(folder(f, "Android/media/").inside), "a folder with one inside"); eq(3, folder(f, "Android/").folders, "three deep");
        eq(Arrays.asList(5L, 3L, 4L, 1L), Groups.ids(folder(f, "Music/HQ/").tracks), "folder by folder, to any depth");
        eq(Arrays.asList(5L, 3L, 4L, 1L, 2L), Groups.ids(folder(f, "Music/").tracks), "each song once"); eq(0, Groups.by(Groups.FOLDER, new ArrayList<Track>()).size(), "no songs, no folders");
    }
    /** An album of two CDs in folders of their own is one album, by disc and number. */
    static void discs() {
        eq(2, Groups.discOf("Music/Live/CD2/"), "CD2"); eq(1, Groups.discOf("Music/Live/Disc 1/"), "Disc 1"); eq(2, Groups.discOf("Music/Live (Disc 2)/"), "in brackets"); eq(3, Groups.discOf("Music/Live - cd 03 - Encore/"), "with more behind"); eq(0, Groups.discOf("Music/ACDC 2/"), "a band"); eq(0, Groups.discOf("Music/Discovery 1/"), "a word"); eq(0, Groups.discOf("Music/CDs/"), "no number");
        List<Track> t = new ArrayList<Track>();
        for (int d = 1; d < 3; d++) for (int i = 1; i < 4; i++) t.add(f(d * 10 + i, "S" + d + i, "Band", "Live at the Pier", d, i, "Music/Live at the Pier/CD" + d + "/0" + i + ".mp3"));
        for (int d = 1; d < 3; d++) t.add(f(90 + d, "Other " + d, "Band", "CD" + d, 40 + d, 1, "Music/Odds/CD" + d + "/x.mp3"));
        t.add(f(99, "Best", "Else", "Live at the Pier", 9, 1, "Music/Else/a.mp3"));
        List<Groups.Group> al = Groups.by(Groups.ALBUM, Groups.joined(t));
        eq("CD1|CD2|Live at the Pier|Live at the Pier|", names(al), "one album out of two, folders without tags stay"); eq(Arrays.asList(11L, 12L, 13L, 21L, 22L, 23L), Groups.ids(al.get(2).tracks.size() == 6 ? al.get(2).tracks : al.get(3).tracks), "disc after disc");
        List<Track> flat = new ArrayList<Track>(); // the same two after they were tidied into one folder, and a best of by somebody else beside it
        for (int d = 1; d < 3; d++) for (int i = 1; i < 4; i++) { Track x = f(d * 10 + i, "S" + d + i, i == 3 ? "Band feat. Ana" : "Band", "Hits", 6 - d, i, "Music/HQ/" + d + i + ".mp3"); flat.add(x.on(x.albumId, d)); }
        flat.add(f(50, "Else", "Else", "Hits", 9, 1, "Music/HQ/else.mp3")); flat.add(f(51, "Far", "Band", "Hits", 5, 9, "Music/Far/far.mp3"));
        al = Groups.by(Groups.ALBUM, Groups.joined(flat)); eq(2, al.size(), "two albums called Hits"); Groups.Group whole = al.get(0).tracks.size() > 1 ? al.get(0) : al.get(1);
        eq(Arrays.asList(51L, 11L, 12L, 13L, 21L, 22L, 23L), Groups.ids(whole.tracks), "one album in one folder, and the song elsewhere that Android had in it stays");
        List<Track> one = t.subList(8, 9); eq(true, Groups.joined(one) == one, "nothing to do");
    }
    static Track f(long id, String title, String artist, String album, long albumId, int n, String key) { int i = key.lastIndexOf('/') + 1; return new Track(id, title, artist, album, artist, albumId, 200000, 0, n, 2020, id, key.substring(0, i), key.substring(i)); }
    static String titles(List<Track> t) { StringBuilder s = new StringBuilder(); for (Track x : t) s.append(x.title).append('|'); return s.toString(); }
    /** Songs stand in the order a person expects. */
    static void order() {
        String[] want = {"", "01", "1", "2", "10", "a", "a 02", "a 2", "a 10", "a 10 b", "a 11", "b"};
        for (int i = 0; i < want.length; i++) for (int k = 0; k < want.length; k++) eq(Integer.signum(i - k), Integer.signum(Groups.natural(want[i], want[k])), want[i] + " and " + want[k]);
        String[] song = {"Second Hand News", "Dreams", "Never Going Back Again", "Don't Stop"}; List<Track> t = new ArrayList<Track>();
        for (int i = 0; i < 4; i++) t.add(f(i, song[i], "Fleetwood Mac", "Rumours", 7, i + 1, "Music/HQ/Rumours/" + song[i] + ".mp3"));
        for (int i = 1; i <= 12; i++) t.add(f(100 + i, "Chapter " + i, "Unknown artist", "Book", 8, 0, "Music/HQ/Book/Chapter " + i + ".mp3"));
        t.add(f(200, "Zulu", "x", "A", 9, 1, "Download/01 Zulu.mp3")); t.add(f(201, "Alpha", "y", "B", 10, 1, "Download/10 Alpha.mp3")); t.add(f(202, "Mike", "z", "C", 11, 4, "Download/2 Mike.mp3"));
        t.add(f(300, "Zulu", "x", "A", 9, 1, "Mixed/z.mp3")); t.add(f(301, "Alpha", "y", "B", 10, 2, "Mixed/a.mp3")); t.add(f(302, "Mike", "z", "C", 11, 0, "Mixed/x.mp3"));
        t.add(f(400, "B side", "x", "CD 10", 12, 1, "Music/Set/CD 10/b.mp3")); t.add(f(401, "A side", "x", "CD 2", 13, 1, "Music/Set/CD 2/a.mp3"));
        t = Groups.byTitle(t); List<Groups.Group> g = Groups.by(Groups.FOLDER, t);
        eq("Second Hand News|Dreams|Never Going Back Again|Don't Stop|", titles(folder(g, "Music/HQ/Rumours/").tracks), "an album in a folder plays as on the record");
        eq("Chapter 1|Chapter 2|Chapter 3|Chapter 4|Chapter 5|Chapter 6|Chapter 7|Chapter 8|Chapter 9|Chapter 10|Chapter 11|Chapter 12|", titles(folder(g, "Music/HQ/Book/").tracks), "chapters without a number inside");
        eq("Zulu|Mike|Alpha|", titles(folder(g, "Download/").tracks), "by the number in front of the file names"); eq("Alpha|Mike|Zulu|", titles(folder(g, "Mixed/").tracks), "a mixed folder by title");
        eq("A side|B side|", titles(folder(g, "Music/Set/").tracks), "CD 2 before CD 10"); eq(16, folder(g, "Music/HQ/").tracks.size(), "all of them");
        eq("Chapter 1|Chapter 2|", titles(Groups.search(t, "chapter").subList(0, 2)), "in a search too");
        eq("8 minutes", Groups.minutes(8 * 60000L + 5), "minutes"); eq("1 minute", Groups.minutes(0), "never none"); eq("1 hour 12 minutes", Groups.minutes(72 * 60000L), "an hour"); eq("30 hours", Groups.minutes(1800 * 60000L), "whole hours"); eq("2 hours 1 minute", Groups.minutes(121 * 60000L), "two");
    }
    static void ranks() {
        List<Track> t = new ArrayList<Track>(); long id = 0;
        for (String a : new String[]{"21 Savage & Drake", "A$AP Rocky feat. Drake", "DJ Khaled feat. Drake", "Drake feat. Rihanna", "Drakes Bay", "Nick Drake", "Nick Drake", "Nick Drake"}) t.add(f(++id, "Song " + id, a, "Al " + id, id, 1, "Music/" + id + ".mp3"));
        for (int i = 0; i < 9; i++) t.add(f(++id, "Song " + id, "Drake", "Views", 50, i + 1, "Music/v" + i + ".mp3"));
        List<Groups.Group> g = Groups.by(Groups.ARTIST, Groups.byTitle(t));
        eq("Drake|Drake feat. Rihanna|Nick Drake|", names(Groups.named(g, "drake").subList(0, 3)), "the name itself comes first"); eq("Drakes Bay|", names(Groups.named(g, "drake").subList(6, 7)), "and part of a word last");
        t.clear(); for (String n : new String[]{"Chapter 1", "Start Me Up", "State of the Art", "Article", "The Artist", "Art"}) t.add(f(++id, n, "x", "y", 1, 1, "Music/" + n + ".mp3"));
        eq("Art|Article|State of the Art|The Artist|Start Me Up|", titles(Groups.search(Groups.byTitle(t), "art")).replace("Chapter 1|", ""), "whole words before the start of words before the middle");
        t.add(f(++id, "Help", "Beatles", "y", 1, 1, "Music/h.mp3")); eq("Help|", titles(Groups.search(t, "the beatles")), "with the that nobody wrote"); eq("Beatles|", names(Groups.named(Groups.by(Groups.ARTIST, t), "The Beatles")), "the artist too");
        t.clear(); for (int i = 0; i < 6; i++) t.add(new Track(++id, "S" + i, i == 3 ? "Drake feat. Rihanna" : i == 4 ? "Drake ft. Future" : "Drake", "Views", i == 3 ? "Drake feat. Rihanna" : i == 4 ? "Drake ft. Future" : "Drake", 5, 1, 0, i, 0, 0, "Music/", i + ".mp3"));
        eq("Drake", Groups.by(Groups.ALBUM, t).get(0).sub, "guests don't make various artists"); t.add(new Track(++id, "S9", "Someone", "Views", "Someone", 5, 1, 0, 9, 0, 0, "Music/", "9.mp3")); eq("Drake", Groups.by(Groups.ALBUM, t).get(0).sub, "nor one other song");
        eq(true, Groups.holds("Chill evening", "even chi"), "a playlist by its words"); eq(false, Groups.holds("Chill", "x"), "or not");
    }
    public static void main(String[] a) {
        Locale.setDefault(Locale.US);
        List<Track> all = Arrays.asList(
            t(1, "Zebra", "Björk", "Émile", 10, 2, 1, "Music/Rock/"), t(2, "Apple", "Björk", "Émile", 10, 1, 2, "Music/Rock/"),
            t(3, "Moon", "björk", "Émile", 10, 1, 1, "Music/Rock/"), t(4, "Apple Tree", "Xi", "Apples", 11, 0, 0, "/"), t(5, "Moon River", "Ann", "Mix", 12, 0, 1, "Music/"), t(6, "Sun", "Bo", "Mix", 12, 0, 2, "Music/"));
        List<Groups.Group> al = Groups.by(Groups.ALBUM, all);
        eq("Apples|Émile|Mix|", names(al), "accents sort with their letter");
        eq(Arrays.asList(3L, 2L, 1L), Groups.ids(al.get(1).tracks), "disc, then number");
        eq("Various artists", al.get(2).sub, "mixed album");
        List<Groups.Group> ar = Groups.by(Groups.ARTIST, all);
        eq("Ann|Björk|Bo|Xi|", names(ar), "one artist whatever the capitals"); eq("1 album, 3 songs", ar.get(1).sub, "artist line");
        eq("Music|Phone storage|Rock|", names(Groups.by(Groups.FOLDER, all)), "folders");
        folders(all);
        eq(Arrays.asList(1L, 2L, 3L), Groups.ids(Groups.search(all, "bjork")), "search without accents");
        eq(Arrays.asList(2L, 4L), Groups.ids(Groups.search(all, " Apple ")), "titles first");
        eq(Arrays.asList(5L), Groups.ids(Groups.search(all, "ann moon")), "words from different places"); eq(0, Groups.search(all, "  ").size(), "no words");
        eq("Émile|", names(Groups.named(al, "emi")), "albums by name");
        eq("Mix|Émile|", names(Groups.albumsOf(Arrays.asList(all.get(5), all.get(4), all.get(0), all.get(3)), al, 2)), "albums in playing order");
        eq(6L, Groups.newestFirst(all).get(0).id, "newest"); eq("3:05", Groups.time(185999), "time"); eq("1:02:09", Groups.time(3729000), "long time"); eq("1 song", Groups.count(1, "song"), "one"); eq("1,284 songs", Groups.count(1284, "song"), "many");
        List<Track> kinds = new ArrayList<Track>();
        for (String f : new String[]{"a.mp3", "b.flac", "c.FLAC", "d.oga", "no ending", "Vol. 2 of something"}) kinds.add(new Track(kinds.size(), f, "", "", "", 0, 1, 0, 0, 0, 0, "", f));
        eq(Arrays.asList("FLAC", "MP3", "OGG"), Groups.types(kinds), "kinds of files, most common first");
        eq(Arrays.asList(1L, 2L), Groups.ids(Groups.ofType(kinds, "FLAC")), "only FLAC"); eq(6, Groups.ofType(kinds, null).size(), "all kinds"); eq(6, Groups.ofType(kinds, "WMA").size(), "none of that kind left");
        kinds.clear(); for (String n : new String[]{"Zoo", "élan", "Eagle", "apple", "Über"}) kinds.add(new Track(kinds.size(), n, "", "", "", 0, 1, 0, 0, 0, 0, "", n));
        eq(Arrays.asList(3L, 2L, 1L, 4L, 0L), Groups.ids(Groups.byTitle(kinds)), "accents where people look for them");
        kinds.clear(); for (String n : new String[]{"Don’t Stop", "Don't Go", "Twenty–One", "“Heroes”"}) kinds.add(new Track(kinds.size(), n, n.startsWith("Don’") ? "Guns N’ Roses" : n.startsWith("Don") ? "Guns N' Roses" : "MØ", "", "", 0, 1, 0, 0, 0, 0, "", n));
        eq(Arrays.asList(0L, 1L), Groups.ids(Groups.search(kinds, "don't")), "curly and straight are the same"); eq(2, Groups.search(kinds, "don’t").size(), "either way round");
        eq(Arrays.asList(2L), Groups.ids(Groups.search(kinds, "twenty-one")), "long dashes"); eq(1, Groups.search(kinds, "\"heroes\"").size(), "quotes"); eq(2, Groups.search(kinds, "mo").size(), "letters a keyboard may not have");
        eq(2, Groups.by(Groups.ARTIST, kinds).size(), "one artist, however the apostrophe was typed");
        kinds.clear(); for (String n : new String[]{"Losing It", "Don’t Stop", "Back in Black", "Mr. Brightside", "...Baby"}) kinds.add(new Track(kinds.size(), n, n.startsWith("L") ? "R.E.M." : n.startsWith("Back") ? "AC/DC" : "Someone", n.startsWith("...") ? "!!!" : "", "", 0, 1, 0, 0, 0, 0, "", n));
        eq(Arrays.asList(1L), Groups.ids(Groups.search(kinds, "dont stop")), "no apostrophe"); eq(Arrays.asList(0L), Groups.ids(Groups.search(kinds, "rem")), "no dots"); eq(Arrays.asList(2L), Groups.ids(Groups.search(kinds, "acdc")), "no slash");
        eq(Arrays.asList(2L), Groups.ids(Groups.search(kinds, "ac/dc")), "with the slash"); eq(Arrays.asList(3L), Groups.ids(Groups.search(kinds, "mr brightside")), "no dot in the middle"); eq(Arrays.asList(2L, 4L, 3L), Groups.ids(Groups.search(kinds, "b")), "a title that starts with dots");
        eq(Arrays.asList(1L), Groups.ids(Groups.search(kinds, "Someone - Don't Stop")), "a dash between artist and title"); eq(Arrays.asList(4L), Groups.ids(Groups.search(kinds, "!!!")), "nothing but signs"); eq(0, Groups.search(kinds, "?").size(), "signs that are nowhere");
        eq("AC/DC|", names(Groups.named(Groups.by(Groups.ARTIST, kinds), "acdc")), "an artist without the slash");
        order(); ranks(); discs();
        System.out.println("GroupsTest: " + checks + " checks passed");
    }
}
