package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/gt src/com/ev/octave/{Track,Groups,Names,Match,Twins}.java test/TwinsTest.java && java -cp /tmp/gt com.ev.octave.TwinsTest */
public class TwinsTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static long id;
    static Track t(String title, String artist, int ms, int number, String key) {
        int slash = key.lastIndexOf('/') + 1;
        return new Track(++id, title, artist, "x", artist, 1, ms, 1, number, 2020, id, key.substring(0, slash), key.substring(slash));
    }
    static Twins.Copy c(Track t, String album, boolean lossless, int a, int b) { Twins.Copy c = new Twins.Copy(t); c.album = album; c.lossless = lossless; if (lossless) { c.bits = a; c.rate = b; } else c.kbps = a; c.size = 1000; c.holds = true; return c; }
    static int alike(Track... t) { return Twins.alike(Arrays.asList(t)).size(); }
    static String sets(Twins.Copy... all) { StringBuilder s = new StringBuilder(); for (List<Twins.Copy> l : Twins.copies(Arrays.asList(all))) { for (Twins.Copy c : l) s.append(c.t.key.replaceAll(".*/", "")).append(' '); s.append("| "); } return s.toString().trim(); }

    public static void main(String[] a) {
        Track one = t("Kite String", "Ines Vale", 200000, 4, "Music/HQ/one.flac"), two = t("kite_string (Official Audio)", "Ines Vale", 201500, 0, "Download/two.mp3");
        eq(1, alike(one, two), "the same but for extra words"); eq(1, alike(one, t("Ines Vale - Kite String (2)", Track.NO_ARTIST, 200000, 0, "Download/Ines Vale - Kite String (2).mp3")), "named by its file");
        eq(0, alike(one, t("Kite String (Live)", "Ines Vale", 200000, 4, "Music/l.mp3")), "live"); eq(0, alike(one, t("Kite String (Night Remix)", "Ines Vale", 200000, 4, "Music/r.mp3")), "a remix");
        eq(0, alike(one, t("Kite String", "Bo", 200000, 4, "Music/b.mp3")), "by someone else"); eq(0, alike(one, t("Kite String", "Ines Vale", 203000, 4, "Music/s.mp3")), "another length"); eq(0, alike(one, t("Kite String", "Ines Vale", 200000, 4, "Android/media/x/s.mp3")), "another app's");
        eq("one.flac two.mp3 |", sets(c(two, null, false, 320, 0), c(one, "Lanterns", true, 16, 44100)), "lossless first");
        Track three = t("Kite String", "Ines Vale", 200000, 4, "Music/three.mp3"), four = t("Kite String", "Ines Vale", 200000, 4, "Music/four.flac");
        eq("four.flac one.flac three.mp3 two.mp3 |", sets(c(one, "Lanterns", true, 16, 44100), c(two, null, false, 192, 0), c(three, "LANTERNS", false, 320, 0), c(four, "Lanterns", true, 24, 96000)), "then the higher number");
        eq("", sets(c(one, "Lanterns", true, 16, 44100), c(three, "Best Of", false, 320, 0)), "on two albums"); eq("", sets(c(one, "Lanterns", true, 16, 44100), c(three, "Lanterns (Deluxe Edition)", false, 320, 0)), "two editions");
        eq("one.flac two.mp3 |", sets(c(one, "Lanterns", true, 16, 44100), c(three, "Best Of", false, 320, 0), c(two, null, false, 320, 0)), "a stray one goes with the first, and the albums stay whole");
        eq("", sets(c(one, "Lanterns", true, 16, 44100), c(t("Kite String", "Ines Vale", 200000, 9, "Music/n.mp3"), "Lanterns", false, 320, 0)), "twice on one album");
        Twins.Copy art = c(three, "Lanterns", false, 321, 0), none = c(t("Kite String", "Ines Vale", 200000, 4, "A/a.mp3"), "Lanterns", false, 320, 0); art.art = true;
        eq("three.mp3 a.mp3 |", sets(none, art), "more to it when the sound is the same");
        Track u = t("Track 1", Track.NO_ARTIST, 200000, 0, "A/Track 1.mp3"), v = t("Track 1", Track.NO_ARTIST, 200000, 0, "B/Track 1.mp3"); Twins.Copy cu = c(u, null, false, 320, 0), cv = c(v, null, false, 320, 0);
        eq("Track 1.mp3 Track 1.mp3 |", sets(cu, cv), "by nobody, the same size"); cv.size = 999; eq("", sets(cu, cv), "by nobody, another size");
        eq("FLAC, 24-bit, 96 kHz", c(four, null, true, 24, 96000).name(), "name"); eq("FLAC, 16-bit, 44.1 kHz", c(one, null, true, 16, 44100).name(), "name"); eq("MP3, 320 kbps", c(three, null, false, 320, 0).name(), "name"); eq("MP3", c(three, null, false, 0, 0).name(), "name");
        List<Track> many = new ArrayList<Track>(); for (int i = 0; i < 12000; i++) many.add(t("Song " + i, "Artist " + i % 300, 200000 + i, 1, "Music/" + i + ".mp3"));
        long began = System.nanoTime(); eq(0, Twins.alike(many).size(), "none among many"); System.out.println("12,000 songs: " + (System.nanoTime() - began) / 1000000 + " ms");
        System.out.println("TwinsTest: " + checks + " checks passed");
    }
}
