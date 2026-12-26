package com.ev.octave;

import java.util.*;

/** javac -d /tmp/gt src/com/ev/octave/{Track,Groups,Names,Tags,Match}.java test/MatchTest.java && java -cp /tmp/gt com.ev.octave.MatchTest */
public class MatchTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static Match.Song song(String title, String artist, String album, long s, boolean art) { Match.Song x = new Match.Song(); x.title = x.tag = title; x.artist = artist; x.album = album; x.ms = s * 1000; x.art = art; return x; }
    static Match.Hit hit(String title, String artist, String album, String date, int number, long s, int rank) {
        Match.Hit h = new Match.Hit(); h.title = title; h.artist = artist; h.first = Match.alone(artist); h.album = album; h.group = album; h.date = date; h.number = number; h.ms = s * 1000; h.rank = rank; return h;
    }
    static Match.Result choose(Match.Song s, Match.Hit... h) { return Match.choose(s, Arrays.asList(h)); }

    static Match.Verse verse(String t, String a, String al, int sec, String timed, String plain) { Match.Verse v = new Match.Verse(); v.title = t; v.artist = a; v.album = al; v.ms = sec * 1000L; v.timed = timed; v.plain = plain; return v; }
    static String[] words(int sec, Match.Verse... v) { return Match.words("Kite String", "Ines Vale", "Lanterns", sec * 1000L, Arrays.asList(v)); }

    static Match.Sleeve sleeve(String t, String a, String al, int sec) { Match.Sleeve v = new Match.Sleeve(); v.title = t; v.artist = a; v.album = al; v.ms = sec * 1000L; v.url = al; return v; }

    public static void main(String[] a) {
        List<Match.Sleeve> shelf = Arrays.asList(sleeve("Kite String", "Ines Vale", "Lanterns (Deluxe Edition)", 200), sleeve("Kite String", "Ines Vale", "Lanterns", 200), sleeve("Kite String", "Ines Vale", "Live in Oslo", 260), sleeve("Kite String", "Somebody Else", "Paper", 200));
        eq("Lanterns", Match.cover("Ines Vale", "Lanterns", "Kite String", 200000, shelf), "the very album first");
        eq("Lanterns (Deluxe Edition)", Match.cover("Ines Vale", "Lanterns", "Kite String", 200000, shelf.subList(0, 1)), "another edition will do");
        eq(null, Match.cover("Ines Vale", "Harbour", "Kite String", 200000, shelf), "not another album"); eq(null, Match.cover("Nobody", "Lanterns", "Kite String", 200000, shelf), "not another artist");
        eq("Live in Oslo", Match.cover("Ines Vale", null, "Kite String", 259000, shelf), "by length without an album"); eq(null, Match.cover("Ines Vale", null, "Kite String", 230000, shelf), "neither length");
        eq(1f, Match.like("Rock & Roll!", "rock and roll"), "signs"); eq(0f, Match.like("Part 1", "Part 2"), "numbers"); eq(1f, Match.like("Don't", "Don’t"), "quotes"); eq(1f, Match.like("???", "???"), "only signs"); eq(0f, Match.like("???", "Love"), "signs and a word");
        eq(true, Match.like("Harbor Lights", "Harbour Lights") > 0.85f, "a slip"); eq(true, Match.like("Love", "Live") < 0.85f, "short words have to be the same");
        eq("Song", Match.alone("Song (feat. Ana)"), "guests"); eq("Song", Match.alone("Song ft. Ana"), "guests"); eq("Lift", Match.alone("Lift"), "not a guest"); eq("Left Alone", Match.alone("Left Alone"), "not a guest");
        eq("Album", Match.edition("Album (Deluxe Edition)"), "edition"); eq("Album", Match.edition("Album [2011 Remaster]"), "edition"); eq("Album (Live)", Match.edition("Album (Live)"), "live is another one");

        // a missing cover, album, year and number: the album of its own, not the compilation, and the first year
        Match.Hit best = hit("Kite String", "Ines Vale", "Lanterns", "2015-02-01", 4, 201, 0);
        Match.Result r = choose(song("Kite String", "Ines Vale", null, 200, false), hit("Kite String", "Ines Vale", "Now 40", "2012", 9, 200, 12), best, hit("Kite String", "Ines Vale", "Lanterns", "2014-05-02", 4, 201, 5));
        eq(best, r.sure, "the album"); eq(Arrays.asList(null, null, "Lanterns", null, "2014", "4", null, null), Arrays.asList(Match.values(song("Kite String", "Ines Vale", null, 200, false), best, false)), "filled in");

        Match.Song h = song("Kite String", "Ines Vale", null, 200, false); h.hint = "Early Songs"; Match.Hit early = hit("Kite String", "Ines Vale", "Early Songs", "2019", 7, 200, 6);
        eq(early, choose(h, best, early).sure, "the folder is named after the album");

        // the album it says it is on wins, and nothing that is there is replaced
        Match.Song s = song("Kite String", "Ines Vale", "Now 40 (Deluxe Edition)", 200, false); s.year = "2013"; s.number = "2";
        r = choose(s, best, hit("Kite String", "Ines Vale", "Now 40", "2012", 9, 200, 12));
        eq("Now 40", r.sure.album, "its own album"); eq(Arrays.asList(null, null, null, null, null, null, null, null), Arrays.asList(Match.values(s, r.sure, false)), "nothing to change");

        // an album MusicBrainz doesn't have for it: a question, and only when the cover is missing
        r = choose(song("Kite String", "Ines Vale", "My Mix", 200, false), best, best, hit("Kite String", "Ines Vale", "Now 40", "2012", 9, 200, 12));
        eq(null, r.sure, "not sure"); eq(2, r.guesses.size(), "each album once"); eq(best, r.guesses.get(0), "the likely one first");
        eq(0, choose(song("Kite String", "Ines Vale", "My Mix", 200, true), best).guesses.size(), "no question without a need");

        // wrong names
        s = song("Kite Strng", "Ines Vale", "Lanterns", 200, true); r = choose(s, best);
        eq("Kite String", Match.values(s, r.sure, false)[0], "a slip in the title"); eq(null, Match.values(s, r.sure, false)[1], "the artist was right");
        eq(null, choose(song("Kite Strng", "Ines Vale", "Lanterns", 230, true), best).sure, "a slip and another length");
        eq(null, choose(song("Kite String", "Ines Vale", "Lanterns", 260, true), best).sure, "far too long");
        s = song("Joga", "Bjork", "Homogenic", 305, true); r = choose(s, hit("Jóga", "Björk", "Homogenic", "1997", 2, 305, 0));
        eq("Björk", Match.values(s, r.sure, false)[1], "accents"); eq(null, Match.values(s, r.sure, false)[0], "the same letters stay");
        s = song("Harbour Lights", "Hollis & Wren", "Glass Orchard", 200, true); s.tag = "harbour lights (Official Video)"; r = choose(s, hit("Harbour Lights", "Hollis and Wren", "Glass Orchard", "2020", 1, 200, 0));
        eq("Harbour Lights", Match.values(s, r.sure, false)[0], "extra words"); eq(null, Match.values(s, r.sure, false)[1], "& or and is a matter of taste");
        s = song("Low Tide (feat. Ana)", "Juno Park", "Slow", 200, true); r = choose(s, hit("Low Tide", "Juno Park feat. Ana", "Slow", "2020", 1, 200, 0));
        eq(null, Match.values(s, r.sure, false)[0], "guests stay in the title"); eq(null, Match.values(s, r.sure, false)[1], "and out of the artist");
        eq(null, choose(song("Part 1", "Ines Vale", null, 200, false), hit("Part 2", "Ines Vale", "Lanterns", "2015", 2, 200, 0)).sure, "another part");
        eq(null, choose(song("Kite String (Live)", "Ines Vale", null, 200, false), best).sure, "a live one is not the album's");

        // no artist: always a question, and the person's word counts
        s = song("Kite String", null, null, 200, false); r = choose(s, best, hit("Kite String", "Someone Else", "Other", "2001", 1, 320, 0));
        eq(null, r.sure, "nobody named"); eq(1, r.guesses.size(), "only the one with this length");
        eq(Arrays.asList(null, "Ines Vale", "Lanterns", null, "2014", "4", null, null), Arrays.asList(Match.values(s, r.guesses.get(0), true)), "picked");
        s = song("Kite String", "Ines Vale", "My Mix", 200, false); s.year = "2001"; s.number = "7";
        eq(Arrays.asList(null, null, "Lanterns", null, "2014", "4", null, null), Arrays.asList(Match.values(s, best, true)), "a picked album brings its year and number");

        // lyrics
        Match.Verse live = verse("Kite String (Live)", "Ines Vale", "Live", 200, "[00:01.00]Live", "Live"), right = verse("Kite String", "Ines Vale", "Lanterns", 201, "[00:01.00]One\n[00:03.00]Two", "One\nTwo"), slow = verse("Kite String", "Ines Vale", "Lanterns", 209, "[00:05.00]One", "One"), bare = verse("Kite String - 2015 Remastered", "Ines Vale & Bo", "", 200, null, "Bare");
        eq(right.timed, words(200, slow, live, bare, right)[0], "the length has to fit for the times"); eq("", words(200, right)[1], "timed");
        eq("Bare", words(200, live, slow, bare)[0], "plain, and the nearest"); eq(null, words(200, bare)[1], "plain");
        eq("One\nTwo", words(190, verse("Kite String", "Ines Vale", "", 201, "[00:01.00]One\n[00:03.00] Two", null))[0], "times of another recording go");
        eq(null, words(200, live), "a live one is another song"); eq(null, words(200, verse("Kite String", "Someone Else", "", 200, null, "No")), "by someone else"); eq(null, words(200, verse("Kite String", "Ines Vale", "", 260, null, "No")), "a much longer one"); eq(null, words(200), "nothing");
        // a remaster is the same song, an edition may count otherwise
        eq("Enter Night", Match.song("Enter Night (Remastered)"), "remastered"); eq("Enter Night", Match.song("Enter Night - 2011 Remaster"), "behind a dash"); eq("Enter Night", Match.song("Enter Night (Album Version)"), "album version"); eq("Enter Night (Live)", Match.song("Enter Night (Live)"), "live is another");
        s = song("Kite String (Remastered)", "Ines Vale", "Lanterns", 200, false); r = choose(s, best); eq(best, r.sure, "found all the same"); eq(null, Match.values(s, r.sure, false)[0], "the title stays");
        Match.Hit first = hit("Kite String", "Ines Vale", "Lanterns", "1993", 2, 200, 0), radio = hit("Kite String", "Ines Vale", "Lanterns", "2009", 13, 200, 0); first.group = radio.group = "g1"; r = choose(song("Kite String", "Ines Vale", "Lanterns", 200, false), radio, first);
        eq(2, r.sure.number, "the first edition counts"); eq("1993", r.sure.year(), "and its year"); Match.Hit more = hit("Kite String", "Ines Vale", "Lanterns", "2012", 14, 200, 0), other = hit("Kite String", "Ines Vale", "Lanterns", "2013", 15, 200, 0); more.group = other.group = "g1";
        first.number = 2; radio.number = 13; r = choose(song("Kite String", "Ines Vale", "Lanterns", 200, false), radio, first, more, other); eq(0, r.sure.number, "nobody agrees");
        Match.Hit again = hit("Kite String", "Ines Vale", "Lanterns", "2011", 1, 200, 0); again.since = "1981-02-12"; eq("1981", choose(song("Kite String", "Ines Vale", "Lanterns", 200, false), again).sure.year(), "a new edition of an old one");
        // the song came out long before every edition that was found; the album is as old as the song, and nobody knows its place on the first one
        Match.Hit late = hit("Kite String", "Ines Vale", "Lanterns", "2021", 1, 200, 0), old = hit("Kite String", "Ines Vale", "Hits", "1998", 5, 201, 6); late.since = "2021"; old.since = "1991-07-29";
        r = choose(song("Kite String", "Ines Vale", null, 200, false), old, late); eq("Lanterns", r.sure.album, "its own album before the best of"); eq("1991", r.sure.year(), "as old as its first recording"); eq(0, r.sure.number, "one late edition alone");
        Match.Hit album = hit("Kite String", "Ines Vale", "Lanterns", "1997-09-22", 2, 200, 0); album.since = "1996-12"; r = choose(song("Kite String", "Ines Vale", null, 200, false), album); eq("1997", r.sure.year(), "a single came the year before"); eq(2, r.sure.number, "and its place stays");
        // a first line that isn't sung
        eq("[00:03.00]Two", words(200, verse("Kite String", "Ines Vale", "", 200, "[00:00.10] ☆Ines Vale - Kite String☆\n[00:03.00]Two", null))[0], "title and artist"); eq("Two", words(200, verse("Kite String", "Ines Vale", "", 200, null, "Kite String by Ines Vale\n\nTwo"))[0], "the other way around");
        eq("Kite string\nTwo", words(200, verse("Kite String", "Ines Vale", "", 200, null, "Kite string\nTwo"))[0], "the title alone may be sung");
        eq("Fifth", Match.alone("Fifth"), "f at the start"); eq("Song", Match.alone("Song [Featuring Ana]"), "in brackets"); eq("Name", Match.alone("Name Feat. B & C"), "capital");
        // several songs with one question: whose answer it is
        eq(true, Match.within("Don't Stop", "Don’t Stop (Live)"), "other marks"); eq(true, Match.within("Low Pressure", "low-pressure"), "a hyphen"); eq(false, Match.within("Kite String", "Kite Strings"), "whole words only"); eq(false, Match.within("Lamplighter", "Low Pressure"), "another song"); eq(true, Match.within("!!!", "!!!"), "only signs");
        System.out.println("MatchTest: " + checks + " checks passed");
    }
}
