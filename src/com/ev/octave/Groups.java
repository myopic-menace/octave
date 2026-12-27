package com.ev.octave;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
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
        private String bare;
        String sub = "";
        final List<Track> tracks = new ArrayList<Track>();
        /** Other files with a song that is in {@link #tracks} already, from another edition of the album. */
        final List<Track> also = new ArrayList<Track>();
        /** For an artist: songs by others that they are a guest on. */
        final List<Track> others = new ArrayList<Track>();
        /** What its page plays: its own songs, then those with others. */
        List<Track> songs() {
            if (others.isEmpty()) return tracks;
            List<Track> l = new ArrayList<Track>(tracks);
            l.addAll(others);
            return l;
        }
        /** For a folder: the folders directly in it, how many there are to any depth, and how many songs lie in it directly. */
        final List<Group> inside = new ArrayList<Group>();
        int folders, own;
        Group(int kind, String id, String name) { this.kind = kind; this.id = id; this.name = name; plain = plain(name); }
        /** Every file of it. */
        List<Track> all() {
            if (also.isEmpty()) return tracks;
            List<Track> l = new ArrayList<Track>(tracks);
            l.addAll(also);
            return l;
        }
        /** The songs with this one among them, in the place of its twin; null when it isn't here. */
        List<Track> with(Track t) {
            if (tracks.contains(t)) return tracks;
            int at = t.twin == null ? -1 : tracks.indexOf(t.twin);
            if (at < 0) return null;
            List<Track> l = new ArrayList<Track>(tracks);
            l.set(at, t);
            return l;
        }
        String bare() { if (bare == null) bare = Groups.bare(plain); return bare; }
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");
    /** Lower case without accents, so "bjork" finds "Björk". Used to compare and to find, never to save. */
    static String plain(String s) {
        boolean simple = true;
        for (int i = 0; i < s.length() && simple; i++) simple = s.charAt(i) < 128;
        if (simple) return s.toLowerCase(Locale.ROOT);
        String low = MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(low.length());
        for (int i = 0; i < low.length(); i++) out.append(typed(low.charAt(i)));
        return out.toString();
    }

    /** What {@link #plain} gives, without punctuation, so "dont" finds "Don't" and "rem" finds "R.E.M.". Only to find. */
    static String bare(String plain) {
        StringBuilder out = null;
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            boolean keep = Character.isLetterOrDigit(c) || Character.isSurrogate(c) || Character.isWhitespace(c);
            if (!keep && out == null) out = new StringBuilder(plain.length()).append(plain, 0, i);
            if (keep && out != null) out.append(c);
        }
        return out == null ? plain : out.toString();
    }

    /** Without the lone signs between them, as in "Night Ferry - Marlow Quay", unless there is nothing else. */
    private static String[] words(String all) {
        List<String> out = new ArrayList<String>();
        for (String w : all.split("\\s+")) if (!bare(w).isEmpty()) out.add(w);
        return out.isEmpty() ? all.split("\\s+") : out.toArray(new String[0]);
    }

    /** The word, or what is left of it without punctuation, is in the name. */
    private static boolean in(String word, String bareWord, String plain, String bare) {
        return plain.contains(word) || !bareWord.isEmpty() && bare.contains(bareWord);
    }

    private static String[] bare(String[] words) {
        String[] out = new String[words.length];
        for (int i = 0; i < words.length; i++) out[i] = bare(words[i]);
        return out;
    }

    /** Curly quotes, long dashes and letters a keyboard may not have, as people type them: "don't" finds "Don’t". */
    private static String typed(char c) {
        switch (c) {
            case '‘': case '’': case 'ʼ': case '′': case '´': return "'";
            case '“': case '”': case '„': case '″': return "\"";
            case '‐': case '‑': case '‒': case '–': case '—': case '−': return "-";
            case '\u00A0': return " ";
            case 'ø': return "o";
            case 'æ': return "ae";
            case 'œ': return "oe";
            case 'ß': return "ss";
            case 'ł': return "l";
            case 'đ': case 'ð': return "d";
            case 'þ': return "th";
            case 'ı': return "i";
            default: return String.valueOf(c);
        }
    }

    /** Compares names, already {@link #plain}, the way a person sorts them: "Chapter 2" comes before "Chapter 10". */
    static int natural(String a, String b) {
        int i = 0, j = 0, n = a.length(), m = b.length();
        while (i < n && j < m) {
            char x = a.charAt(i), y = b.charAt(j);
            if (digit(x) && digit(y)) {
                int from = i, at = j;
                while (from < n && a.charAt(from) == '0') from++;
                while (at < m && b.charAt(at) == '0') at++;
                int end = from, stop = at;
                while (end < n && digit(a.charAt(end))) end++;
                while (stop < m && digit(b.charAt(stop))) stop++;
                if (end - from != stop - at) return end - from - (stop - at);
                for (; from < end; from++, at++) if (a.charAt(from) != b.charAt(at)) return a.charAt(from) - b.charAt(at);
                i = end;
                j = stop;
                continue;
            }
            if (x != y) return x - y;
            i++;
            j++;
        }
        if (n - i != m - j) return n - i - (m - j);
        return a.compareTo(b); // "01" and "1"
    }
    private static boolean digit(char c) { return c >= '0' && c <= '9'; }

    /** "8 minutes", "1 hour 12 minutes", "30 hours". */
    static String minutes(long ms) {
        int min = (int) Math.max(1, ms / 60000), h = min / 60;
        return h == 0 ? count(min, "minute") : count(h, "hour") + (min % 60 == 0 ? "" : " " + count(min % 60, "minute"));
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

    private static final java.util.regex.Pattern DISC = java.util.regex.Pattern.compile("(?:.*[\\s(\\[_.-])?(?:cd|disc|disk)[\\s_.#-]*(\\d{1,2})\\b.*", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** 2 for a folder called "CD2" or "Live (Disc 2)", 0 for others. */
    static int discOf(String folder) {
        java.util.regex.Matcher m = DISC.matcher(folderName(folder));
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }

    /**
     * Android takes an album of two discs in folders of their own for two albums, when no album artist is given, and goes
     * on doing so when they lie in one folder later. Here they are one again.
     */
    static List<Track> joined(List<Track> tracks) {
        Map<String, Integer> discs = new HashMap<String, Integer>();
        Map<String, Long> first = new HashMap<String, Long>();
        Map<Long, Long> to = new HashMap<Long, Long>(); // from an album's number to a lower one that it is the same as
        boolean any = false;
        for (Track t : tracks) {
            Integer d = discs.get(t.folder);
            if (d == null) discs.put(t.folder, d = parent(t.folder) == null ? 0 : discOf(t.folder));
            if (t.album.equals("Unknown album") || t.album.equals(folderName(t.folder))) continue;
            any |= d > 0;
            String at = d > 0 ? parent(t.folder) + '\0' + t.plainAlbum() : t.folder + '\0' + t.plainAlbum() + '\0' + plain(Match.alone(t.albumArtist)) + '\0' + t.year;
            Long had = first.get(at);
            if (had == null) { first.put(at, t.albumId); continue; }
            long a = least(to, had), b = least(to, t.albumId);
            if (a != b) to.put(Math.max(a, b), Math.min(a, b));
        }
        if (!any && to.isEmpty()) return tracks;
        List<Track> out = new ArrayList<Track>(tracks.size());
        for (Track t : tracks) {
            int d = t.album.equals("Unknown album") || t.album.equals(folderName(t.folder)) ? 0 : discs.get(t.folder), disc = t.disc > 0 ? t.disc : d;
            long id = least(to, t.albumId);
            out.add(id == t.albumId && disc == t.disc ? t : t.on(id, disc));
        }
        return out;
    }
    private static long least(Map<Long, Long> to, long id) { for (Long n = to.get(id); n != null; n = to.get(id)) id = n; return id; }

    static List<Group> by(int kind, Collection<Track> tracks) {
        if (kind == FOLDER) return folders(tracks);
        Map<String, Group> map = new LinkedHashMap<String, Group>();
        for (Track t : tracks) {
            String id = idOf(kind, t);
            Group g = map.get(id);
            if (g == null) map.put(id, g = new Group(kind, id, kind == ALBUM ? t.shown == null ? t.album : t.shown : t.main()));
            // an artist keeps a copy whose better one is by somebody else
            (t.twin != null && idOf(kind, t.twin).equals(id) ? g.also : g.tracks).add(t);
        }
        if (kind == ARTIST) for (Track t : tracks) if (t.guests != null) for (String who : t.guests) {
            Group g = map.get(who);
            if (g != null && !(t.twin != null && t.twin.guests != null && t.twin.guests.contains(who))) g.others.add(t);
        }
        List<Group> out = new ArrayList<Group>(map.values());
        for (Group g : out) finish(g);
        return byName(out);
    }

    private static List<Group> byName(List<Group> groups) {
        Collections.sort(groups, new Comparator<Group>() { @Override public int compare(Group a, Group b) { return natural(a.plain, b.plain); } });
        return groups;
    }

    /** Every folder on the way to a song, with the songs in it and in all the folders inside it: its own first, then folder by folder. */
    private static List<Group> folders(Collection<Track> tracks) {
        Map<String, List<Track>> own = new LinkedHashMap<String, List<Track>>();
        for (Track t : tracks) {
            List<Track> l = own.get(t.folder);
            if (l == null) own.put(t.folder, l = new ArrayList<Track>());
            l.add(t);
        }
        // A slash sorts before everything else, so a folder comes right before what is in it.
        final Map<String, String> plain = new HashMap<String, String>();
        for (String p : own.keySet()) plain.put(p, plain(p).replace('/', '\0'));
        List<String> paths = new ArrayList<String>(own.keySet());
        Collections.sort(paths, new Comparator<String>() { @Override public int compare(String a, String b) {
            int c = natural(plain.get(a), plain.get(b));
            return c != 0 ? c : a.compareTo(b);
        } });
        Map<String, Group> all = new LinkedHashMap<String, Group>();
        for (String path : paths) {
            List<Track> here = ordered(own.get(path));
            Group below = null; // the folder one step down, while it is new
            int made = 0;
            for (String p = path; p != null; p = parent(p)) {
                Group g = all.get(p);
                boolean fresh = g == null;
                if (fresh) all.put(p, g = new Group(FOLDER, p, folderName(p)));
                g.tracks.addAll(here);
                g.folders += made;
                if (below != null) g.inside.add(below);
                below = fresh ? g : null;
                if (fresh) made++;
            }
            all.get(path).own = here.size();
        }
        List<Group> out = new ArrayList<Group>(all.values());
        for (Group g : out) finish(g);
        return byName(out);
    }

    /** The songs that lie in one folder: an album by its numbers, files that start with a number by that, and a mixed folder by title. */
    private static List<Track> ordered(List<Track> here) {
        if (here.size() < 2) return here;
        boolean album = true, counted = true;
        for (Track t : here) {
            album &= t.albumId == here.get(0).albumId;
            counted &= t.number > 0 || digit(t.file().charAt(0));
        }
        if (album) Collections.sort(here, NUMBERED); else if (counted) Collections.sort(here, new Comparator<Track>() { @Override public int compare(Track a, Track b) {
            boolean x = digit(a.file().charAt(0)), y = digit(b.file().charAt(0));
            return x && y ? natural(a.plainFile(), b.plainFile()) : x != y ? (x ? -1 : 1) : natural(a.plainTitle(), b.plainTitle());
        } });
        return here;
    }

    /** As on the record: disc, then number; songs without one by the name of their file, which often starts with it. */
    static final Comparator<Track> NUMBERED = new Comparator<Track>() { @Override public int compare(Track a, Track b) {
        int c = a.albumId == b.albumId ? Integer.compare(a.place, b.place) : 0;
        if (c == 0) c = Integer.compare(a.disc, b.disc);
        if (c == 0) c = Integer.compare(a.number, b.number);
        if (c == 0) c = a.number == 0 ? natural(a.plainFile(), b.plainFile()) : natural(a.plainTitle(), b.plainTitle());
        return c;
    } };

    /**
     * The folders a list starts with, from all of them: what is in the Music folder, and the phone's other folders.
     * Music itself, and the top of the storage, are there only when songs lie directly in them.
     */
    static List<Group> topFolders(List<Group> all) {
        List<Group> out = new ArrayList<Group>();
        for (Group g : all) {
            boolean music = g.id.equalsIgnoreCase(MUSIC), top = parent(g.id) == null;
            if (music) out.addAll(g.inside);
            if (music || top ? g.own > 0 : ROOT.equals(parent(g.id))) out.add(g);
        }
        return byName(out);
    }

    static final String MUSIC = "Music/";
    /** What Android calls the top of the phone's storage. */
    static final String ROOT = "/";

    /** "Music/" for "Music/HQ/", "/" for "Music/", and null for the top. */
    private static String parent(String path) {
        if (path.length() < 2) return null;
        int slash = path.lastIndexOf('/', path.length() - 2);
        return slash < 1 ? ROOT : path.substring(0, slash + 1);
    }

    static String idOf(int kind, Track t) {
        return kind == ALBUM ? String.valueOf(t.albumId) : kind == ARTIST ? t.plainMain() : t.folder;
    }

    private static void finish(Group g) {
        if (g.kind == FOLDER) { g.sub = (g.folders == 0 ? "" : count(g.folders, "folder") + ", ") + count(g.tracks.size(), "song"); return; }
        final boolean artist = g.kind == ARTIST;
        Comparator<Track> order = new Comparator<Track>() { @Override public int compare(Track a, Track b) {
            int c = artist ? natural(a.plainShown(), b.plainShown()) : 0;
            if (c == 0) c = Long.compare(a.albumId, b.albumId);
            return c != 0 ? c : NUMBERED.compare(a, b);
        } };
        Collections.sort(g.tracks, order);
        Collections.sort(g.others, order);
        if (artist) {
            Set<Long> albums = new LinkedHashSet<Long>();
            for (Track t : g.tracks) albums.add(t.albumId);
            g.sub = count(albums.size(), "album") + ", " + count(g.tracks.size(), "song");
        } else {
            // guests don't make an album one by various artists, nor does a single song by somebody else
            Map<String, Integer> who = new LinkedHashMap<String, Integer>();
            Map<String, String> said = new HashMap<String, String>();
            for (Track t : g.tracks) { String n = Match.alone(t.albumArtist), p = plain(n); Integer k = who.get(p); who.put(p, k == null ? 1 : k + 1); if (!said.containsKey(p)) said.put(p, n); }
            g.sub = "Various artists";
            for (Map.Entry<String, Integer> e : who.entrySet()) if (e.getValue() * 2 > g.tracks.size() && !(who.size() > 1 && g.tracks.size() < 3)) g.sub = said.get(e.getKey());
        }
    }

    static String folderName(String path) {
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        p = p.substring(p.lastIndexOf('/') + 1);
        return p.isEmpty() ? "Phone storage" : p;
    }

    /** How well a word fits a name: 0 as a whole word, 1 as the start of one, 2 in the middle, 3 not at all. */
    private static int fit(String word, String name) {
        int best = 3;
        if (word.isEmpty()) return best;
        for (int i = name.indexOf(word); i >= 0 && best > 0; i = name.indexOf(word, i + 1)) {
            boolean start = i == 0 || !Character.isLetterOrDigit(name.charAt(i - 1)) || !Character.isLetterOrDigit(word.charAt(0)), end = i + word.length() == name.length() || !Character.isLetterOrDigit(name.charAt(i + word.length()));
            best = Math.min(best, !start ? 2 : end ? 0 : 1);
        }
        return best;
    }
    private static int fit(String word, String bareWord, String plain, String bare) { return Math.min(fit(word, plain), fit(bareWord, bare)); }

    /** "the beatles" also finds what is only called "Beatles". */
    private static String less(String all) { return all.startsWith("the ") && all.length() > 6 ? all.substring(4).trim() : null; }

    /** Every word has to be somewhere in the title, artist or album. Titles that start with the words come first, then whole words, then the starts of words, then the rest. */
    static List<Track> search(Collection<Track> tracks, String words) {
        final String all = plain(words.trim());
        List<Track> out = find(tracks, all);
        return out.isEmpty() && less(all) != null ? find(tracks, less(all)) : out;
    }

    private static List<Track> find(Collection<Track> tracks, String all) {
        List<Track> first = new ArrayList<Track>();
        List<List<Track>> ranks = new ArrayList<List<Track>>();
        for (int i = 0; i < 6; i++) ranks.add(new ArrayList<Track>());
        if (all.isEmpty()) return first;
        String[] each = words(all), less = bare(each);
        String start = bare(all).trim();
        for (Track t : tracks) {
            String title = t.plainTitle(), artist = t.plainArtist(), album = t.plainAlbum();
            boolean hit = true;
            for (int i = 0; i < each.length && hit; i++) {
                hit = in(each[i], less[i], title, t.bareTitle()) || in(each[i], less[i], artist, t.bareArtist()) || in(each[i], less[i], album, t.bareAlbum());
            }
            if (!hit) continue;
            int rank = 0;
            if (title.equals(all) || !start.isEmpty() && t.bareTitle().trim().equals(start)) rank = 0;
            else if (title.startsWith(all) || !start.isEmpty() && t.bareTitle().trim().startsWith(start)) rank = 1;
            else {
                int own = 0, any = 0; // the word that fits worst, in the title alone and anywhere
                for (int i = 0; i < each.length; i++) {
                    int in = fit(each[i], less[i], title, t.bareTitle());
                    own = Math.max(own, in);
                    if (in > 0) in = Math.min(in, Math.min(fit(each[i], less[i], artist, t.bareArtist()), fit(each[i], less[i], album, t.bareAlbum())));
                    any = Math.max(any, in);
                }
                rank = own <= 1 ? 2 + own : any <= 1 ? 4 : 5;
            }
            ranks.get(rank).add(t);
        }
        for (List<Track> l : ranks) first.addAll(l);
        return first;
    }

    /** Groups whose own name holds every word: the very name first, then names that start with the words, and those with the most songs. */
    static List<Group> named(List<Group> groups, String words) {
        String all = plain(words.trim());
        List<Group> out = holding(groups, all);
        return out.isEmpty() && less(all) != null ? holding(groups, less(all)) : out;
    }

    /** Every word is in this name. */
    static boolean holds(String name, String words) {
        String all = plain(words.trim()), p = plain(name), b = bare(p);
        if (all.isEmpty()) return false;
        for (String w : words(all)) if (!in(w, bare(w), p, b)) return false;
        return true;
    }

    private static List<Group> holding(List<Group> groups, String all) {
        List<Group> out = new ArrayList<Group>();
        if (all.isEmpty()) return out;
        String[] each = words(all), less = bare(each);
        for (Group g : groups) {
            boolean hit = true;
            for (int i = 0; i < each.length && hit; i++) hit = in(each[i], less[i], g.plain, g.bare());
            if (hit) out.add(g);
        }
        if (out.size() < 2) return out;
        final String start = bare(all).trim();
        final Map<Group, Integer> rank = new HashMap<Group, Integer>();
        for (Group g : out) {
            String name = g.bare().trim(), short_ = name.startsWith("the ") ? name.substring(4) : name;
            int worst = 0;
            for (int i = 0; i < each.length; i++) worst = Math.max(worst, fit(each[i], less[i], g.plain, g.bare()));
            rank.put(g, start.isEmpty() ? 0 : name.equals(start) || short_.equals(start) ? 0 : (name.startsWith(start) || short_.startsWith(start)) && worst == 0 ? 1 : 2 + worst);
        }
        Collections.sort(out, new Comparator<Group>() { @Override public int compare(Group a, Group b) {
            int c = rank.get(a) - rank.get(b);
            return c != 0 ? c : b.tracks.size() - a.tracks.size();
        } });
        return out;
    }

    /** The albums of these songs, each once, in the order the songs come. */
    static List<Group> albumsOf(List<Track> tracks, List<Group> albums, int most) {
        Map<String, Group> byId = new LinkedHashMap<String, Group>();
        for (Group g : albums) byId.put(g.id, g);
        Set<Group> out = new LinkedHashSet<Group>();
        for (Track t : tracks) {
            Group g = t.album.equals("Unknown album") ? null : byId.get(idOf(ALBUM, t));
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
        Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return natural(a.plainTitle(), b.plainTitle()); } });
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
