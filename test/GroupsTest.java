package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/gt src/com/ev/octave/{Track,Groups}.java test/GroupsTest.java && java -cp /tmp/gt com.ev.octave.GroupsTest */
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
        eq(Arrays.asList(5L, 6L, 1L, 2L, 3L), Groups.ids(folder(f, "Music/").tracks), "a folder's own songs, then its subfolder's"); eq("1 folder, 5 songs", folder(f, "Music/").sub, "all of them counted");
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
        System.out.println("GroupsTest: " + checks + " checks passed");
    }
}
