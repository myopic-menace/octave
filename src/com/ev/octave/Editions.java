package com.ev.octave;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Albums that are there more than once become one: the album and its deluxe edition, a remaster, a soundtrack that is
 * called one in one place only, and copies whose tags or folders differ. A song that is on several shows once, as the
 * file that sounds best. Live, acoustic and remix albums are other recordings and stay apart. Only what Octave shows
 * changes, never a file, and the person can take an album apart again. Everett asked for it on 26 December 2026.
 * Pure Java, tested by test/EditionsTest.java.
 */
final class Editions {
    /** The songs, with the number of the album they are shown in. */
    final List<Track> tracks;
    /** By the number of an album, both of one that was put together and of the parts of one that was taken apart. */
    private final Map<Long, Same> known = new HashMap<Long, Same>();

    /** Albums that belong together. */
    static final class Same {
        /** Stays the same when Android numbers its albums anew. */
        String key;
        /** Android's numbers of them all. */
        final Set<Long> ids = new TreeSet<Long>();
        /** What they are called, each name once, the shortest first. */
        final Set<String> names = new TreeSet<String>(new Comparator<String>() { @Override public int compare(String a, String b) { return a.length() != b.length() ? a.length() - b.length() : a.compareTo(b); } });
        /** The person wants to see them one by one. */
        boolean split;
    }

    private Editions(List<Track> tracks) { this.tracks = tracks; }

    /** Null when there is only one of this album. */
    Same of(Groups.Group g) { return g.kind == Groups.ALBUM ? known.get(Long.valueOf(g.id)) : null; }

    // ---------- Names ----------

    /** What is left of an album's name without the words for its edition, and what those said. */
    static final class Name {
        String base;
        /** "Deluxe Edition" and the like. */
        boolean edition, soundtrack;
        /** From "Album (Disc 2)"; 0 without. */
        int disc;
        /** From "Album (2014)"; 0 without. */
        int year;
        boolean plain() { return !edition && !soundtrack && disc == 0 && year == 0; }
    }

    /** Words for another recording. What has one of them is never taken for an edition. */
    private static final Pattern OTHER = Pattern.compile("\\b(?:live|acoustic|unplugged|remix(?:es|ed)?|mix(?:es|ed)?|mixtape|instrumentals?|karaoke|demos?|sessions?|orchestra\\w*|symphon\\w*|piano|strings?|covers?|taylor'?s|re-?record\\w*|sped|slowed|a ?cappella|commentary|stripped|dub|outtakes|b-?sides|rarities|tribute|lullab\\w*|vol(?:ume)?|part|pt|chapter|book|act|season|series \\d+|episodes?|single|ep|broadway|cast)\\b");
    private static final Pattern EDITION = Pattern.compile("\\b(?:edition|re-?master(?:ed)?|re-?issue|deluxe|expanded|anniversary|explicit|bonus|collector'?s)\\b|\\b(?:standard|album|japan(?:ese)?|international|u\\.?s\\.?|u\\.?k\\.?|itunes|extended|original|digital|clean|complete|special|limited) version\\b|^(?:flac|mp3|hi-?res|lossless|320 ?kbps|320|24 ?-?bit.*)$");
    private static final Pattern SOUNDTRACK = Pattern.compile("\\b(?:soundtrack|motion picture|(?:original|film|movie) score|(?:music|songs|score) from)\\b|^(?:o\\.?s\\.?t\\.?|score)$");
    private static final Pattern DISC = Pattern.compile("^(?:cd|disc|disk) ?#?(\\d{1,2})$"), YEAR = Pattern.compile("^((?:19|20)\\d\\d)$");

    private static final Pattern BRACKET = Pattern.compile("\\s*[(\\[{]([^()\\[\\]{}]*)[)\\]}]");
    /** After a dash, a colon or a comma; the last one first. */
    private static final Pattern TAIL = Pattern.compile("^(.*\\S)\\s*(?:\\s[-–—]\\s|[:,;]\\s)\\s*(\\S.*)$");
    /** Words behind the name with nothing in between, so only the ones that leave no doubt. */
    private static final Pattern BEHIND = Pattern.compile("(?i)^(.*?[^\\s\\-–—:,;])[\\s\\-–—:,;]+((?:the )?(?:(?:super|\\d+(?:st|nd|rd|th)|special|limited|bonus|track|expanded|collector'?s|anniversary|deluxe|remastered|digital) )*(?:deluxe|expanded|special|limited|collector'?s|anniversary|bonus|remastered) (?:edition|version)|(?:the )?original (?:motion picture |movie |film |game |video game |television |tv )?(?:soundtrack|score)|(?:the )?(?:motion picture|movie) soundtrack|ost|(?:cd|disc|disk) ?\\d{1,2})$");

    static Name name(String album) {
        Name n = new Name();
        String s = album.trim();
        for (boolean more = true; more; ) {
            more = false;
            Matcher m = BRACKET.matcher(s);
            while (!more && m.find()) if (m.start() > 0 && takes(n, m.group(1))) { s = (s.substring(0, m.start()) + s.substring(m.end())).trim(); more = true; }
            if (more) continue;
            m = TAIL.matcher(s);
            if (m.matches() && takes(n, m.group(2))) { s = m.group(1); more = true; continue; }
            m = BEHIND.matcher(s);
            if (m.matches() && takes(n, m.group(2))) { s = m.group(1); more = true; }
        }
        if (s.equalsIgnoreCase("the")) { n = new Name(); s = album.trim(); } // an album called "The Deluxe Edition"
        n.base = s;
        return n;
    }

    private static boolean takes(Name n, String words) {
        String w = Groups.plain(words).trim();
        if (w.isEmpty() || OTHER.matcher(w).find()) return false;
        Matcher m = DISC.matcher(w);
        if (m.matches()) { n.disc = Integer.parseInt(m.group(1)); return true; }
        m = YEAR.matcher(w);
        if (m.matches()) { n.year = Integer.parseInt(m.group(1)); return true; }
        boolean sound = SOUNDTRACK.matcher(w).find(), edition = EDITION.matcher(w).find();
        n.soundtrack |= sound;
        n.edition |= edition;
        return sound || edition;
    }

    // ---------- What belongs together ----------

    /** One album as Android has it. */
    private static final class Part {
        final long id;
        final Name name;
        final List<Track> songs = new ArrayList<Track>();
        String[] titles;
        /** Who most of it is by; null for various artists or nobody. */
        String by;
        Part(long id, Name name) { this.id = id; this.name = name; }
        String title(int i) {
            if (titles == null) titles = new String[songs.size()];
            return titles[i] == null ? titles[i] = Match.letters(Match.song(songs.get(i).title)) : titles[i];
        }
    }

    private static final Pattern MANY = Pattern.compile("(?i)^(?:various(?: artists?)?|va|v\\.a\\.|soundtrack|original soundtrack|ost)$"), AND = Pattern.compile("(?i)\\s*(?:[,;/&+]|\\b(?:and|with|x|feat|ft)\\b\\.?)\\s*");
    private static String by(String artist) { String s = Match.alone(artist).trim(); return s.isEmpty() || s.equals(Track.NO_ARTIST) || MANY.matcher(s).matches() ? null : Groups.plain(s); }
    /** "Hans Zimmer" for "Hans Zimmer & Lisa Gerrard". */
    private static String first(String by) { String s = AND.split(by, 2)[0]; return s.length() < 3 ? by : s; }

    private static String most(List<Track> songs) {
        Map<String, Integer> many = new HashMap<String, Integer>();
        String best = null;
        int top = 0;
        for (Track t : songs) {
            String b = by(t.albumArtist);
            if (b == null) continue;
            Integer had = many.get(b);
            int now = had == null ? 1 : had + 1;
            many.put(b, now);
            if (now > top) { top = now; best = b; }
        }
        return top * 2 > songs.size() ? best : null;
    }

    /** The same song on two editions. A remaster can be a few seconds longer or shorter. */
    private static boolean twins(Part a, int i, Part b, int k) {
        long x = a.songs.get(i).durationMs, y = b.songs.get(k).durationMs;
        return (x == 0 || y == 0 || Math.abs(x - y) <= 10000) && a.title(i).equals(b.title(k));
    }

    private static boolean same(Part a, Part b) {
        if (a.name.year > 0 && b.name.year > 0 && a.name.year != b.name.year) return false;
        int shared = 0, clash = 0, less = Math.min(a.songs.size(), b.songs.size());
        Set<Integer> numbers = new HashSet<Integer>();
        for (Track t : a.songs) if (t.number > 0) numbers.add(slot(disc(a, t), t.number));
        for (Track t : b.songs) if (t.number > 0 && numbers.contains(slot(disc(b, t), t.number))) clash++;
        for (int i = 0; i < a.songs.size(); i++) for (int k = 0; k < b.songs.size(); k++) if (twins(a, i, b, k)) { shared++; break; }
        // the same places taken by other songs: two albums that only share a name, such as a film's songs and its score
        if (clash - shared >= 3 && shared * 2 < clash) return false;
        if (a.by != null && b.by != null && (a.by.equals(b.by) || first(a.by).equals(first(b.by)))) return true;
        if (shared >= 2 && shared * 2 >= less) return true; // the artist is written in another way
        Set<String> who = new HashSet<String>();
        for (Track t : a.songs) { String s = by(t.artist); if (s != null) who.add(first(s)); }
        int also = 0;
        for (Track t : b.songs) { String s = by(t.artist); if (s != null && who.contains(first(s))) also++; }
        boolean film = a.name.soundtrack || b.name.soundtrack;
        if (a.by != null && b.by != null && !film) return false;
        if (also * 2 >= less && (film || a.by == null && b.by == null && year(a) > 0 && year(a) == year(b))) return true;
        // a soundtrack by many, that Android has in pieces because each song names somebody else
        return film && clash == 0 && year(a) > 0 && year(a) == year(b);
    }

    private static int year(Part p) { for (Track t : p.songs) if (t.year > 0) return t.year; return p.name.year; }
    private static int disc(Part p, Track t) { return Math.max(1, p.name.disc > 0 && t.disc < 2 ? p.name.disc : t.disc); }
    private static int slot(int disc, int number) { return disc * 10000 + number; }

    /** How much sound there is in a second of a song, by its number, where Android says. Only asked for when two files have the same song. */
    interface Rates { Map<Long, Integer> kbps(); }

    /** split: the keys of what the person took apart. */
    static Editions of(List<Track> tracks, Set<String> split, Rates rates) {
        Map<Long, Integer> kbps = null;
        Map<Long, Part> parts = new LinkedHashMap<Long, Part>();
        Map<String, List<Part>> alike = new LinkedHashMap<String, List<Part>>();
        for (Track t : tracks) {
            if (t.album.equals("Unknown album") || t.number == 0 && t.album.equals(Groups.folderName(t.folder))) continue;
            Part p = parts.get(t.albumId);
            if (p == null) {
                parts.put(t.albumId, p = new Part(t.albumId, name(t.album)));
                String base = Match.letters(p.name.base);
                List<Part> l = alike.get(base);
                if (l == null) alike.put(base, l = new ArrayList<Part>(1));
                l.add(p);
            }
            p.songs.add(t);
        }
        Map<Long, Track> changed = new HashMap<Long, Track>();
        Map<Long, Same> known = new HashMap<Long, Same>();
        for (Map.Entry<String, List<Part>> e : alike.entrySet()) {
            List<Part> l = e.getValue();
            if (l.size() < 2) continue;
            for (Part p : l) p.by = most(p.songs);
            Collections.sort(l, LARGEST);
            while (l.size() > 1) {
                List<Part> one = new ArrayList<Part>();
                one.add(l.remove(0));
                for (int i = 0; i < one.size(); i++) for (Iterator<Part> it = l.iterator(); it.hasNext(); ) { Part p = it.next(); if (same(one.get(i), p)) { one.add(p); it.remove(); } }
                if (one.size() < 2) continue;
                Same s = new Same();
                String by = null;
                for (Part p : one) {
                    s.ids.add(p.id);
                    s.names.add(p.songs.get(0).album);
                    if (p.by != null && (by == null || first(p.by).compareTo(by) < 0)) by = first(p.by);
                }
                s.key = e.getKey() + "|" + (by == null ? "" : Match.letters(by));
                s.split = split.contains(s.key);
                for (long id : s.ids) known.put(id, s);
                if (!s.split) join(one, s, kbps == null ? kbps = rates.kbps() : kbps, changed);
            }
        }
        List<Track> all = tracks;
        if (!changed.isEmpty()) {
            all = new ArrayList<Track>(tracks.size());
            for (Track t : tracks) { Track c = changed.get(t.id); all.add(c == null ? t : c); }
        }
        Editions out = new Editions(all);
        out.known.putAll(known);
        return out;
    }

    /** The one with the most songs first; it gives the order. Then the one without more words to its name. */
    private static final Comparator<Part> LARGEST = new Comparator<Part>() { @Override public int compare(Part a, Part b) {
        int c = b.songs.size() - a.songs.size();
        if (c == 0) c = Boolean.compare(b.name.plain(), a.name.plain());
        return c != 0 ? c : Long.compare(a.id, b.id);
    } };

    /** A place on the album and the files that have its song, one from each part. */
    private static final class Place {
        int disc, number;
        final List<Part> from = new ArrayList<Part>();
        final List<Integer> at = new ArrayList<Integer>();
        Track song(int i) { return from.get(i).songs.get(at.get(i)); }
    }

    private static void join(List<Part> parts, Same s, Map<Long, Integer> kbps, Map<Long, Track> changed) {
        List<Place> places = new ArrayList<Place>();
        Set<Integer> taken = new HashSet<Integer>();
        String name = null;
        for (int n = 0; n < parts.size(); n++) {
            Part p = parts.get(n);
            if (name == null && p.name.plain()) name = p.name.base;
            Collections.sort(p.songs, Groups.NUMBERED);
            p.titles = null;
            for (int i = 0; i < p.songs.size(); i++) {
                Track t = p.songs.get(i);
                Place home = null;
                for (Place x : places) {
                    if (x.from.contains(p)) continue; // two songs of one name on one album are two songs
                    if (twins(x.from.get(0), x.at.get(0), p, i) && (home == null || x.number == t.number)) home = x;
                }
                if (home == null) {
                    places.add(home = new Place());
                    home.disc = disc(p, t);
                    home.number = t.number;
                    // where another song is already, or without a number, it goes behind the rest
                    if (n > 0 && (t.number == 0 || taken.contains(slot(home.disc, home.number)))) { home.disc = 1000 + n; home.number = i + 1; }
                    taken.add(slot(home.disc, home.number));
                }
                home.from.add(p);
                home.at.add(i);
            }
        }
        if (name == null) name = parts.get(0).name.base;
        Collections.sort(places, new Comparator<Place>() { @Override public int compare(Place a, Place b) { int c = Integer.compare(a.disc, b.disc); return c != 0 ? c : Integer.compare(a.number, b.number); } });
        long id = s.ids.iterator().next();
        for (int n = 0; n < places.size(); n++) {
            Place x = places.get(n);
            int best = 0;
            for (int i = 1; i < x.from.size(); i++) if (sound(x.song(i), kbps) > sound(x.song(best), kbps)) best = i;
            Track shown = x.song(best).in(id, x.disc < 1000 ? x.disc : x.song(best).disc, name, n + 1, null);
            changed.put(shown.id, shown);
            for (int i = 0; i < x.from.size(); i++) if (i != best) { Track t = x.song(i).in(id, x.disc < 1000 ? x.disc : x.song(i).disc, name, n + 1, shown); changed.put(t.id, t); }
        }
    }

    /** Lossless before the rest, then the higher number. */
    private static long sound(Track t, Map<Long, Integer> kbps) {
        Integer k = kbps.get(t.id);
        int rate = k == null ? 0 : k;
        boolean whole = t.type.equals("FLAC") || t.type.equals("WAV") || t.type.equals("AIFF") || t.type.equals("ALAC") || t.type.equals("APE") || t.type.equals("M4A") && rate > 400;
        return (whole ? 1000000L : 0) + rate / 8; // a file's own numbers can be off by a little
    }
}
