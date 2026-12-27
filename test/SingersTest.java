package com.ev.octave;

import java.util.*;

/** Run by tools/checks/plain.sh. */
public class SingersTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static final List<Track> all = new ArrayList<Track>();
    static Track add(String artist, String title, String by) {
        long id = all.size() + 1;
        Track t = new Track(id, title, artist, "Album " + by, by, by.hashCode(), 200000, 0, (int) id, 2020, id, "Music/", id + ".mp3");
        all.add(t);
        return t;
    }
    static Track add(String artist) { return add(artist, "Song", artist); }
    /** "Name own+others|" for each row of the Artists list. */
    static String rows() {
        Singers.of(all);
        StringBuilder s = new StringBuilder();
        int n = 0;
        for (Groups.Group g : Groups.by(Groups.ARTIST, all)) { s.append(g.name).append(' ').append(g.tracks.size()).append(g.others.isEmpty() ? "" : "+" + g.others.size()).append('|'); n += g.tracks.size(); for (Track t : g.others) eq(false, g.tracks.contains(t), "once on a page"); eq(false, g.tracks.isEmpty(), "a row without songs"); }
        eq(all.size(), n, "every song is in one row");
        return s.toString();
    }
    static void rows(String want, String... artists) { all.clear(); for (String a : artists) add(a); eq(want, rows(), Arrays.toString(artists)); }

    public static void main(String[] args) {
        rows("Marlow Quay 4|", "Marlow Quay", "Marlow Quay feat. Ines Vale", "Marlow Quay ft. Odile Renn", "Marlow Quay (featuring Ines Vale)");
        eq("with Ines Vale", "with " + all.get(1).with, "under the song"); eq("Ines Vale", all.get(3).with, "in brackets"); eq(null, all.get(0).with, "alone"); eq(null, all.get(1).guests, "a guest with no songs of their own has no page");
        rows("Ines Vale 1+2|Marlow Quay 3|", "Marlow Quay", "Marlow Quay feat. Ines Vale", "Marlow Quay feat. Odile Renn & Ines Vale", "Ines Vale");
        eq("Odile Renn & Ines Vale", all.get(2).with, "two guests");
        rows("Hollis & Wren 2|Hollis and Wren 1|", "Hollis & Wren", "Hollis & Wren", "Hollis and Wren");
        rows("Hollis 1|Hollis and Wren 1|", "Hollis", "Hollis and Wren");
        rows("Juno Park 2|Marlow Quay 1+1|", "Juno Park", "Juno Park & Marlow Quay", "Marlow Quay"); eq("Marlow Quay", all.get(1).with, "after an and sign");
        rows("Juno Park 3|", "Juno Park", "Juno Park, Marlow Quay", "Juno Park; Marlow Quay");
        rows("Juno Park 2|", "Juno Park", "juno park x Marlow Quay");
        rows("Beyoncé 2|", "Beyoncé", "Beyonce feat. Ana");
        rows("Drake 1+1|Future & Drake 1|", "Drake", "Future & Drake");
        rows("Tyler 1|Tyler, The Creator 2|", "Tyler", "Tyler, The Creator", "Tyler, The Creator feat. Ana"); eq("Ana", all.get(2).with, "a comma in the name");
        rows("Lena 2|The Weeknd 1+1|", "Lena", "Lena & The Weeknd", "The Weeknd");
        rows("Earth, Wind & Fire 2|Fire 1+2|", "Earth, Wind & Fire", "Earth, Wind & Fire feat. Ana", "Fire");
        rows("AC/DC 1|Alex Vs Bo 1|Little Mix 1|Malcolm X 1|MGMT 1|", "AC/DC", "Malcolm X", "MGMT", "Little Mix", "Alex Vs Bo");
        rows("Craft 1|Daft Punk 1|Left Shift 1|", "Craft", "Daft Punk", "Left Shift");
        rows("Bo & Cy 1|Unknown artist 1|", Track.NO_ARTIST, "Bo & Cy"); rows("Unknown artist 1|Unknown artist & Bo 1|", Track.NO_ARTIST, "Unknown artist & Bo");
        rows("& 1|, 1|feat. 1|", "&", ",", "feat.");
        rows("A 4|", "A", "A & B", "A & B & C", "A & B feat. D");
        eq("B & C", all.get(2).with, "all who are with them"); eq("B, D", all.get(3).with, "both ways");

        all.clear(); add("Ed & Khalid", "Song", "Ed"); eq("Ed 1|", rows(), "the album says whose it is"); eq("Khalid", all.get(0).with, "the other");
        all.clear(); add("Khalid & Ed", "Song", "Ed"); add("Khalid"); eq("Khalid 2|", rows(), "the first with songs of their own");
        all.clear(); add("Khalid & Ed", "Song", "Ed"); eq("Ed 1|", rows(), "a guest named first"); eq("Khalid", all.get(0).with, "that guest");
        all.clear(); add("Marlow Quay", "Tide (feat. Ines Vale)", "Marlow Quay"); add("Ines Vale"); add("Marlow Quay", "Tide (with Ines Vale) [Live]", "Marlow Quay"); add("Marlow Quay", "Dance with Ines Vale", "Marlow Quay"); add("Marlow Quay", "Tide ft. Ines Vale - Live", "Marlow Quay");
        eq("Ines Vale 1+3|Marlow Quay 4|", rows(), "a guest in the title"); eq(null, all.get(0).with, "it is said already");
        all.clear(); add("Marlow Quay feat. Ines Vale", "Tide (feat. Ines Vale)", "Marlow Quay"); add("Ines Vale"); eq("Ines Vale 1+1|Marlow Quay 1|", rows(), "said twice, there once");
        all.clear(); add("Marlow Quay feat. Hollis & Wren"); add("Hollis & Wren"); add("Wren"); eq("Hollis & Wren 1+1|Marlow Quay 1|Wren 1+1|", rows(), "a band as the guest");

        String[] names = {"A", "B", "C & D", "The E", "F, G", "Unknown artist", "É"}, between = {" & ", ", ", " feat. ", " x ", " / ", ";", " and ", " (ft. ", " with "};
        Random r = new Random(5);
        for (int i = 0; i < 400; i++) { all.clear(); for (int n = r.nextInt(12) + 1; n > 0; n--) { String s = names[r.nextInt(names.length)]; for (int k = r.nextInt(4); k > 0; k--) s += between[r.nextInt(between.length)] + names[r.nextInt(names.length)]; add(s, r.nextBoolean() ? "Song" : "Song (feat. " + names[r.nextInt(names.length)] + ")", names[r.nextInt(names.length)]); } rows(); for (Track t : all) eq(false, t.main.isEmpty(), "a name"); }

        all.clear(); for (int i = 0; i < 9000; i++) add("Artist " + i % 700 + (i % 5 == 0 ? " feat. Artist " + i % 300 : i % 7 == 0 ? " & Artist " + i % 90 : ""), i % 9 == 0 ? "Song (feat. Artist 7)" : "Song " + i, "Artist " + i % 700);
        long at = System.nanoTime(); Singers.of(all); long ms = (System.nanoTime() - at) / 1000000;
        eq(true, ms < 1500, "9,000 songs in " + ms + " ms"); eq(700, Groups.by(Groups.ARTIST, all).size(), "one row for each");
        System.out.println("SingersTest: " + checks + " checks passed, 9,000 songs in " + ms + " ms");
    }
}
