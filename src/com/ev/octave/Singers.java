package com.ev.octave;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who a song belongs to, and who only sings along. "Marlow Quay feat. Ines Vale" is a song by Marlow Quay, and so is
 * "Marlow Quay & Ines Vale" when Marlow Quay has songs of their own; a band such as "Hollis & Wren" stays whole. Only
 * for show: what the files say is never touched. Pure Java, tested by test/SingersTest.java.
 */
final class Singers {
    private Singers() {}

    private static final Pattern GUEST = Pattern.compile("(?i)(?:[(\\[]\\s*|\\s)(?:feat\\.?|ft\\.?|featuring)\\s+([^)\\]]*)"), WITH = Pattern.compile("(?i)[(\\[]\\s*with\\s+([^)\\]]*)"), BY = Pattern.compile("(?i)[(\\[]\\s*(?:feat|ft|with)");
    /** Between two names. "And" can be in the name of a band, so it counts only among guests. */
    private static final Pattern BETWEEN = Pattern.compile("(?i)\\s*[,;/&+]\\s*|\\s+(?:x|vs\\.?|with)\\s+"), AMONG = Pattern.compile("(?i)\\s*[,;/&+]\\s*|\\s+(?:x|vs\\.?|with|and)\\s+");

    /** Names every song's artist and guests ({@link Track#main}). */
    static void of(Collection<Track> tracks) {
        Map<String, String> own = new HashMap<String, String>(); // everybody who has a song as the only name on it, as they write it
        Map<String, String> alone = new HashMap<String, String>();
        for (Track t : tracks) {
            String n = alone.get(t.artist);
            if (n == null) alone.put(t.artist, n = Match.alone(t.artist));
            String p = Groups.plain(n);
            if (!own.containsKey(p) || n.equals(t.artist)) own.put(p, n);
        }
        own.remove(Groups.plain(Track.NO_ARTIST));
        Map<String, String[]> done = new HashMap<String, String[]>();
        for (Track t : tracks) {
            String key = t.artist + '\0' + t.albumArtist;
            String[] who = done.get(key);
            if (who == null) done.put(key, who = split(t.artist, alone.get(t.artist), Match.alone(t.albumArtist), own));
            t.main = who[0];
            t.with = who[1];
            String more = who[2], said = BY.matcher(t.title).find() || !Match.alone(t.title).equals(t.title) ? guests(t.title) : null;
            if (said != null) more = more == null ? said : more + ", " + said;
            t.guests = more == null ? null : names(more, own, Groups.plain(t.main));
        }
    }

    /** The artist, the others in one line or null, and every name that may have a page of their own. */
    private static String[] split(String artist, String alone, String albumArtist, Map<String, String> own) {
        String main = first(alone, albumArtist, own), rest = null;
        if (!main.equals(alone)) {
            int at = Groups.plain(alone).startsWith(Groups.plain(main)) ? 0 : alone.length() - main.length();
            rest = at == 0 ? trim(alone.substring(main.length())) : trim(alone.substring(0, at));
        }
        String guests = alone.equals(artist) ? null : guests(artist);
        String all = rest == null || rest.isEmpty() ? guests : guests == null ? rest : rest + ", " + guests;
        // two names that stay together, one of them with songs of their own: those songs are at the end of that one's page
        Matcher m = BETWEEN.matcher(main);
        String known = !m.find() || band(main.substring(m.end()), own) ? all : all == null ? main : main + ", " + all;
        return new String[]{main, all, known};
    }

    private static String first(String name, String albumArtist, Map<String, String> own) {
        String album = Groups.plain(albumArtist);
        List<int[]> cuts = new ArrayList<int[]>();
        Matcher m = BETWEEN.matcher(name);
        while (m.find()) if (m.start() > 0 && m.end() < name.length()) cuts.add(new int[]{m.start(), m.end()});
        for (int i = cuts.size() - 1; i >= 0; i--) { // the longest first, so that a duo with a guest stays a duo
            String a = name.substring(0, cuts.get(i)[0]), b = name.substring(cuts.get(i)[1]), p = Groups.plain(a);
            if (p.equals(album) || own.containsKey(p) && !band(b, own)) return first(a, albumArtist, own);
        }
        // a guest named first, on somebody else's album
        for (int[] c : cuts) if (Groups.plain(name.substring(c[1])).equals(album)) return name.substring(c[1]);
        return name;
    }

    /** "Name & the Others" and "Name, the Something" are one, unless the others have songs of their own. */
    private static boolean band(String rest, Map<String, String> own) { return Groups.plain(rest).startsWith("the ") && !own.containsKey(Groups.plain(rest)); }

    private static String trim(String s) { return s.replaceAll("(?i)^\\s*(?:[,;/&+]|(?:x|vs\\.?|with)\\s)\\s*|\\s*(?:[,;/&+]|\\s(?:x|vs\\.?|with))\\s*$", "").trim(); }

    /** The names after "feat.", also from a title; null when there are none. */
    private static String guests(String s) {
        Matcher m = GUEST.matcher(s);
        if (!m.find()) { m = WITH.matcher(s); if (!m.find()) return null; }
        String g = m.group(1);
        int dash = g.indexOf(" - ");
        g = (dash < 0 ? g : g.substring(0, dash)).trim();
        return g.isEmpty() ? null : g;
    }

    /** Those of them who have songs of their own, as {@link Groups#idOf} writes them. A name that could be two is the longer one. */
    private static List<String> names(String all, Map<String, String> own, String main) {
        List<Integer> from = new ArrayList<Integer>(), to = new ArrayList<Integer>();
        Matcher m = AMONG.matcher(all);
        int at = 0;
        while (m.find()) { if (m.start() > at) { from.add(at); to.add(m.start()); } at = m.end(); }
        if (at < all.length()) { from.add(at); to.add(all.length()); }
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < from.size(); i++) for (int j = Math.min(from.size() - 1, i + 5); j >= i; j--) {
            String p = Groups.plain(all.substring(from.get(i), to.get(j)).trim());
            if (!own.containsKey(p) || p.equals(main) && j > i) continue;
            if (!p.equals(main) && !out.contains(p)) out.add(p);
            i = j;
            break;
        }
        return out.isEmpty() ? null : out;
    }
}
