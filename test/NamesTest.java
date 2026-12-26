package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/gt src/com/ev/octave/{Track,Groups,Names,Tags}.java test/NamesTest.java && java -cp /tmp/gt com.ev.octave.NamesTest */
public class NamesTest {
    static int checks; static long id; static final Set<String> none = Collections.emptySet();
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static Track t(String title, String artist, int n, String folder, String file) { return new Track(++id, title, artist, "", artist, 1, 200000, 1, n, 2020, id, folder, file); }
    /** A song that says what it is. */
    static void title(String from, String to) { eq(to, Names.name(t(from, "Ines Vale", 3, "Music/", "x.mp3"))[0], from); }
    /** One that says nothing: Android takes the file's name for the title. */
    static void file(String name, String artist, String title) { String[] n = Names.name(t(name, Track.NO_ARTIST, 0, "Music/", name + ".mp3")); eq(title, n[0], name); eq(artist, n[1], name); }
    static String plan(List<Track> l, boolean names, boolean moves, String into) { StringBuilder b = new StringBuilder(); for (Names.Change c : Names.plan(l, l, names, moves, into, new HashSet<Long>(), none)) b.append(c.folder).append(c.file).append(c.title == null ? "" : "=" + c.title).append('|'); return b.toString(); }

    static String keeps(Track t, List<Track> l) { Names.Change c = Names.plan(Arrays.asList(t), l, true, true, null, new HashSet<Long>(), new ArrayList<String>()).get(0); return c.folder + c.file + " number " + c.number + " album " + c.album; }
    static Track in(String album, String title, String artist, int n, String folder, String file) { return new Track(++id, title, artist, album, artist, 1, 200000, 0, n, 2020, id, folder, file); }
    /** What only the name or the folder told about a song is written into it before they change. */
    static void kept() {
        List<Track> none = new ArrayList<Track>();
        eq("Music/HQ/Dreams.mp3 number 2 album Rumours", keeps(in("Rumours", "02 - Dreams", Track.NO_ARTIST, 0, "Music/HQ/Rumours/", "02 - Dreams.mp3"), none), "nothing inside");
        for (String[] w : new String[][]{{"Music/HQ/Live/CD2/", "Dreams.mp3", "2", "Music/HQ/"}, {"Music/HQ/Live/CD2/", "Dreams.wav", null, "Music/HQ/Live/CD2/"}, {"Music/HQ/Live/", "Dreams.mp3", null, "Music/HQ/"}}) { Track cd = in("Live", "Dreams", "Mac", 2, w[0], w[1]); Names.Change c = Names.plan(Arrays.asList(cd), none, true, true, null, new HashSet<Long>(), new ArrayList<String>()).get(0); eq(w[2], c.disc, "which CD " + w[1]); eq(w[3], c.folder, "where to " + w[1]); }
        eq("Music/HQ/Mac - Dreams.mp3 number 2 album Rumours", keeps(in("Rumours", "Dreams", "Mac", 0, "Music/HQ/Rumours/", "02 Dreams.mp3"), none), "only the title and artist inside");
        eq("Music/HQ/Mac - Dreams.mp3 number null album null", keeps(in("Rumours (1977)", "Dreams", "Mac", 2, "Music/HQ/Rumours/", "02 Dreams.mp3"), none), "it says both itself");
        eq("Music/HQ/Mac - Dreams.mp3 number 4 album null", keeps(in("HQ", "Mac - Rumours - 04 - Dreams", Track.NO_ARTIST, 0, "Music/HQ/", "Mac - Rumours - 04 - Dreams.mp3"), none), "stays in the folder it is in");
        eq("Music/HQ/Rumours/02 - Dreams.wav number null album null", keeps(in("Rumours", "02 - Dreams", Track.NO_ARTIST, 0, "Music/HQ/Rumours/", "02 - Dreams.wav"), none), "a file that can't hold it stays as it is");
        eq("Music/HQ/Rumours/1-02 Dreams.mp3 number null album null", keeps(in("Rumours", "1-02 Dreams", Track.NO_ARTIST, 0, "Music/HQ/Rumours/", "1-02 Dreams.mp3"), none), "so does one with a disc");
        eq("Music/HQ/99 Luftballons.mp3 number null album null", keeps(in("x", "99 luftballons", Track.NO_ARTIST, 0, "Music/HQ/", "99 luftballons.mp3"), none), "part of the title");
        eq("Music/HQ/Queen - Greatest Hits - 05 - Song.mp3 number 5 album null", keeps(in("x", "Greatest Hits - 05 - Song", Track.NO_ARTIST, 0, "Music/HQ/", "Queen - Greatest Hits - 05 - Song.mp3"), none), "never less than it said before");
    }

    public static void main(String[] a) {
        title("harbour lights (Official Video)", "Harbour Lights"); title("kite_string [320kbps]", "Kite String"); title("FIRST FROST (Lyrics)", "First Frost");
        title("last boat home (HQ)", "Last Boat Home"); title("Tide [Official Music Video] [HD]", "Tide"); title("Tide (Official Lyric Video 4K)", "Tide"); title("Tide - Official Video", "Tide"); title("Tide | Official Audio", "Tide");
        title("Tide (Live)", "Tide (Live)"); title("Tide (with Strings)", "Tide (With Strings)"); title("Tide (Radio Edit)", "Tide (Radio Edit)"); title("Tide (2019 Remaster)", "Tide (2019 Remaster)"); title("Video Killed It", "Video Killed It"); title("(Official)", "(Official)");
        title("Tide (feat. juno park)", "Tide (feat. Juno Park)"); title("Tide (Full Version)", "Tide (Full Version)"); title("Music", "Music"); title("tide www.songs.example.com", "Tide");
        title("DNA", "DNA"); title("iPhone at McDonald’s", "iPhone At McDonald’s"); title("PART II", "Part II"); title("don't stop", "Don't Stop"); title("twenty-one", "Twenty-One"); title("élan", "Élan"); title("風の歌", "風の歌"); title("99 Luftballons", "99 Luftballons"); title("7 rings", "7 Rings"); title("U.S.A.", "U.S.A."); title("2nd to none", "2nd To None");
        title("Ines Vale - Tide", "Tide"); title("03. Tide", "Tide"); title("03 Tide", "Tide"); title("Tide - Reprise", "Tide - Reprise"); title("1999 - Live", "1999 - Live"); title("12. Tide", "12. Tide");
        file("Marlow Quay - 04 - tidewater", "Marlow Quay", "Tidewater"); file("Marlow Quay - Night Ferry - 04 - tidewater", "Marlow Quay", "Tidewater"); file("01_harbour_lights_(Official_Video)", null, "Harbour Lights"); file("99 Luftballons", null, "99 Luftballons");
        file("04 - tidewater", null, "Tidewater"); file("04 - marlow quay - tidewater", "Marlow Quay", "Tidewater"); file("tidewater (1)", null, "Tidewater"); file("1-04 tidewater", null, "Tidewater"); file("02 low pressure", null, "Low Pressure"); file("112 - Tide", null, "Tide");
        eq("AC-DC - Who's 'It'", Names.safe("AC/DC: Who's \"It\"?"), "signs"); eq("Hidden", Names.safe("...Hidden. "), "dots"); eq(180, Names.safe(new String(new char[400]).replace('\0', 'x')).length(), "long"); eq(true, Names.safe(new String(new char[200]).replace("\0", "😀")).endsWith("😀"), "no half signs");
        eq("Music/HQ/", Names.main("Music/HQ/Live/One/"), "main"); eq("Music/", Names.main("Music/"), "main"); eq("Music/HQ/", Names.main("Music/HQ/"), "main"); eq("Download/", Names.main("Download/a/b/"), "main"); eq("/", Names.main("/"), "main");

        List<Track> l = Arrays.asList(t("kite string", "Ines", 0, "Music/HQ/A/", "1.mp3"), t("Kite String", "Ines", 0, "Music/HQ/B/C/", "KITE.MP3"), t("Kite String", "Ines", 0, "Music/HQ/", "Ines - Kite String (2).mp3"), t("Tide", "Ines", 0, "Music/HQ/", "Ines - Tide.wav"));
        eq("Music/HQ/Ines - Kite String.mp3=Kite String|Music/HQ/Ines - Kite String (3).MP3|Music/HQ/Ines - Kite String (2).mp3|Music/HQ/Ines - Tide.wav|", plan(l, true, true, null), "numbers, whatever the capitals");
        eq("Music/HQ/1.mp3|Music/HQ/KITE.MP3|Music/HQ/Ines - Kite String (2).mp3|Music/HQ/Ines - Tide.wav|", plan(l, false, true, "Music/HQ/"), "only moved");
        eq("Music/HQ/A/Ines - Kite String.mp3=Kite String|Music/HQ/B/C/Ines - Kite String.MP3|Music/HQ/Ines - Kite String.mp3|Music/HQ/Ines - Tide.wav|", plan(l, true, false, null), "only names: each folder on its own");
        List<Names.Change> c = Names.plan(l, l, true, true, null, new HashSet<Long>(Arrays.asList(l.get(0).id)), none);
        eq(false, c.get(0).any(), "skipped"); eq("Ines - Kite String.MP3", c.get(1).file, "its name is free then"); eq(true, c.get(1).any(), "changes"); eq(false, c.get(3).any(), "fine already"); eq("WAV", l.get(3).type, "kind");
        kept();
        List<Names.Change> kept = Names.plan(l, l, false, true, null, new HashSet<Long>(), Arrays.asList("Music/HQ/B/", "Music/HQ/B/C/", "Music/H/"));
        eq("Music/HQ/", kept.get(0).folder, "out of a subfolder"); eq("Music/HQ/B/", kept.get(1).folder, "but not out of one that is left out of Shuffle all");
        // tidying up twice changes nothing the second time
        String[][] raw = {{"harbour_lights (HQ)", "Hollis: Wren?"}, {"FIRST FROST", "Ines"}, {"03 low pressure", Track.NO_ARTIST}, {"Ines - 04 - tide", Track.NO_ARTIST}, {"...", "Ines"}, {"first frost", "Ines"}, {"What / Ever", "AC/DC"}};
        List<Track> one = new ArrayList<Track>(), two = new ArrayList<Track>();
        for (int i = 0; i < raw.length; i++) one.add(t(raw[i][0], raw[i][1], 0, "Music/HQ/" + i + "/", raw[i][0].replace('/', '-') + ".mp3"));
        for (Names.Change x : Names.plan(one, one, true, true, null, new HashSet<Long>(), none)) two.add(new Track(x.t.id, x.title == null ? x.t.title : x.title, x.artist == null ? x.t.artist : x.artist, "", "", 1, 1, 0, 0, 0, 0, x.folder, x.file));
        for (Names.Change x : Names.plan(two, two, true, true, null, new HashSet<Long>(), none)) eq(false, x.any(), "again: " + x.t.key + " to " + x.file + " " + x.title);
        System.out.println("NamesTest: " + checks + " checks passed");
    }
}
