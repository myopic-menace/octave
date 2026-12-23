package com.ev.octave;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Songs gathered into albums, artists and folders, and searched. Pure Java, tested by test/GroupsTest.java. */
final class Groups {
    private Groups() {}

    static final int ALBUM = 0, ARTIST = 1, FOLDER = 2;

    static final class Group {
        final int kind;
        final String id, name, plain;
        String sub = "";
        final List<Track> tracks = new ArrayList<Track>();
        Group(int kind, String id, String name) { this.kind = kind; this.id = id; this.name = name; plain = plain(name); }
    }

    /** Lower case without accents, so "bjork" finds "Björk". */
    static String plain(String s) {
        boolean simple = true;
        for (int i = 0; i < s.length() && simple; i++) simple = s.charAt(i) < 128;
        if (simple) return s.toLowerCase(Locale.ROOT);
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    static String number(int n) { return String.format(Locale.getDefault(), "%,d", n); }
    static String count(int n, String thing) { return number(n) + " " + thing + (n == 1 ? "" : "s"); }

    /** The kinds of files among these songs, the most common first. */
    static List<String> types(Collection<Track> tracks) {
        final Map<String, Integer> many = new java.util.TreeMap<String, Integer>();
        for (Track t : tracks) if (!t.type.isEmpty()) { Integer n = many.get(t.type); many.put(t.type, n == null ? 1 : n + 1); }
        List<String> out = new ArrayList<String>(many.keySet());
        Collections.sort(out, new Comparator<String>() { @Override public int compare(String a, String b) { return many.get(b) - many.get(a); } });
        return out;
    }

    /** The songs of one kind of file. All of them when type is null, or when none is left of that kind. */
    static List<Track> ofType(List<Track> tracks, String type) {
        if (type == null) return tracks;
        List<Track> out = new ArrayList<Track>();
        for (Track t : tracks) if (t.type.equals(type)) out.add(t);
        return out.isEmpty() ? tracks : out;
    }

    static List<Group> by(int kind, Collection<Track> tracks) {
        Map<String, Group> map = new LinkedHashMap<String, Group>();
        for (Track t : tracks) {
            String id = idOf(kind, t);
            Group g = map.get(id);
            if (g == null) map.put(id, g = new Group(kind, id, kind == ALBUM ? t.album : kind == ARTIST ? t.artist : folderName(t.folder)));
            g.tracks.add(t);
        }
        List<Group> out = new ArrayList<Group>(map.values());
        for (Group g : out) finish(g);
        Collections.sort(out, new Comparator<Group>() { @Override public int compare(Group a, Group b) { return a.plain.compareTo(b.plain); } });
        return out;
    }

    static String idOf(int kind, Track t) {
        return kind == ALBUM ? String.valueOf(t.albumId) : kind == ARTIST ? t.plainArtist() : t.folder;
    }

    private static void finish(Group g) {
        if (g.kind == FOLDER) { g.sub = count(g.tracks.size(), "song"); return; }
        final boolean artist = g.kind == ARTIST;
        Collections.sort(g.tracks, new Comparator<Track>() { @Override public int compare(Track a, Track b) {
            int c = artist ? a.album.compareToIgnoreCase(b.album) : 0;
            if (c == 0) c = Integer.compare(a.disc, b.disc);
            if (c == 0) c = Integer.compare(a.number, b.number);
            return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
        } });
        if (artist) {
            Set<Long> albums = new LinkedHashSet<Long>();
            for (Track t : g.tracks) albums.add(t.albumId);
            g.sub = count(albums.size(), "album") + ", " + count(g.tracks.size(), "song");
        } else {
            Set<String> who = new LinkedHashSet<String>();
            for (Track t : g.tracks) who.add(t.albumArtist);
            g.sub = who.size() == 1 ? who.iterator().next() : "Various artists";
        }
    }

    static String folderName(String path) {
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        p = p.substring(p.lastIndexOf('/') + 1);
        return p.isEmpty() ? "Phone storage" : p;
    }

    /** Every word has to be somewhere in the title, artist or album. Titles that start with the words come first. */
    static List<Track> search(Collection<Track> tracks, String words) {
        final String all = plain(words.trim());
        List<Track> first = new ArrayList<Track>(), rest = new ArrayList<Track>();
        if (all.isEmpty()) return first;
        String[] each = all.split("\\s+");
        for (Track t : tracks) {
            String title = t.plainTitle(), artist = t.plainArtist(), album = t.plainAlbum();
            boolean hit = true;
            for (String w : each) hit = hit && (title.contains(w) || artist.contains(w) || album.contains(w));
            if (hit) (title.startsWith(all) ? first : rest).add(t);
        }
        first.addAll(rest);
        return first;
    }

    /** Groups whose own name holds every word. */
    static List<Group> named(List<Group> groups, String words) {
        List<Group> out = new ArrayList<Group>();
        String all = plain(words.trim());
        if (all.isEmpty()) return out;
        String[] each = all.split("\\s+");
        for (Group g : groups) {
            boolean hit = true;
            for (String w : each) hit = hit && g.plain.contains(w);
            if (hit) out.add(g);
        }
        return out;
    }

    /** The albums of these songs, each once, in the order the songs come. */
    static List<Group> albumsOf(List<Track> tracks, List<Group> albums, int most) {
        Map<String, Group> byId = new LinkedHashMap<String, Group>();
        for (Group g : albums) byId.put(g.id, g);
        Set<Group> out = new LinkedHashSet<Group>();
        for (Track t : tracks) {
            Group g = byId.get(idOf(ALBUM, t));
            if (g != null) out.add(g);
            if (out.size() == most) break;
        }
        return new ArrayList<Group>(out);
    }

    static List<Long> ids(List<Track> tracks) {
        List<Long> out = new ArrayList<Long>(tracks.size());
        for (Track t : tracks) out.add(t.id);
        return out;
    }

    /** By title, with accents and capitals where people look for them. */
    static List<Track> byTitle(Collection<Track> tracks) {
        List<Track> out = new ArrayList<Track>(tracks);
        Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return a.plainTitle().compareTo(b.plainTitle()); } });
        return out;
    }

    static List<Track> newestFirst(Collection<Track> tracks) {
        List<Track> out = new ArrayList<Track>(tracks);
        Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Long.compare(b.addedSec, a.addedSec); } });
        return out;
    }

    /** 3:58, or 1:02:09. */
    static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s < 3600 ? String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60) : String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }
}
