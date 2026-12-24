package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/gt src/com/ev/octave/{Track,Groups,PlayList}.java test/PlayListTest.java && java -cp /tmp/gt com.ev.octave.PlayListTest */
public class PlayListTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static long id;
    static Track t(String title, String artist, String key) {
        int slash = key.lastIndexOf('/') + 1;
        return new Track(++id, title, artist, "x", artist, 1, 200000, 1, 1, 2020, id, key.substring(0, slash), key.substring(slash));
    }
    static final List<Track> LIB = Arrays.asList(t("Kite String", "Ines Vale", "Music/HQ/Lanterns/01.flac"), t("Night Ferry", "Marlow Quay", "Music/HQ/Harbour/01.flac"),
        t("Café Lights", "Marlow Quay", "Music/Café Lights.mp3"), t("100% Rain", "Bo", "Music/100% Rain.mp3"));
    static String songs(String text, String dir) { StringBuilder s = new StringBuilder(); for (Track t : PlayList.songs(PlayList.read(text), dir, LIB)) s.append(t.id); return s.toString(); }

    public static void main(String[] a) throws Exception {
        eq(true, PlayList.is("audio/x-mpegurl", null), "by kind"); eq(true, PlayList.is("application/octet-stream", "Trip.M3U8"), "by name"); eq(true, PlayList.is("audio/x-scpls", "x"), "pls"); eq(false, PlayList.is("audio/mpeg", "Trip.mp3"), "a song"); eq(false, PlayList.is(null, null), "nothing known");
        eq("12", songs("/storage/emulated/0/Music/HQ/Lanterns/01.flac\n/storage/emulated/0/Music/HQ/Harbour/01.flac", null), "whole paths");
        eq("21", songs("\uFEFF#EXTM3U\r\n#EXTINF:200,Marlow Quay - Night Ferry\r\nD:\\Songs\\Harbour\\01.flac\r\n\r\nLanterns\\01.flac\r\n", null), "from Windows");
        eq("12", songs("01.flac\n../harbour/01.FLAC\n", "/storage/emulated/0/Music/HQ/Lanterns"), "beside the list");
        eq("", songs("01.flac", null), "two with this name, and nothing to tell them apart"); eq("1", songs("#EXTINF:200,Ines Vale - Kite String\n01.flac", null), "told apart by the title");
        eq("33", songs("Cafe\u0301 Lights.mp3\nCaf%C3%A9%20Lights.mp3", null), "accents, two ways"); eq("4", songs("100% Rain.mp3", null), "a real percent sign");
        eq("3", songs("#EXTINF:200,Marlow Quay - Café Lights\nsomewhere/else.ogg", null), "another file of the same song"); eq("", songs("#EXTINF:200,Bo - Café Lights\nsomewhere/else.ogg", null), "by someone else");
        eq("", songs("#EXTM3U\nhttps://radio.example/01.flac\n", null), "a link");
        eq("31", songs("[playlist]\nFile2=Lanterns/01.flac\nTitle2=Kite String\nFile1=file:///sdcard/Music/Caf%C3%A9%20Lights.mp3\nNumberOfEntries=2\nVersion=2", null), "pls, in its own order");
        eq("Café", PlayList.text("Café".getBytes("windows-1252")), "old Windows letters"); eq("Café", PlayList.text("Café".getBytes("UTF-8")), "UTF-8"); eq(0, PlayList.read("").size(), "empty"); eq(0, PlayList.read("#EXTM3U\n").size(), "only a head");
        System.out.println("PlayListTest: " + checks + " checks passed");
    }
}
