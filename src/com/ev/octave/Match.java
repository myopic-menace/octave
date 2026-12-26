package com.ev.octave;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a song in MusicBrainz is the one on the phone, and what it would fill in or put right. Careful on purpose: a
 * song is only sure when title, artist and length agree, and its album too where it has one. Pure Java, tested by
 * test/MatchTest.java.
 */
final class Match {
    private Match() {}

    /** One recording on one release, as MusicBrainz has it. */
    static final class Hit {
        /** artist: everyone, as they are written together; first: the first of them. */
        String title = "", artist = "", first = "", album = "", group = "", date = "", since = ""; // since: the first time this recording came out, on whatever
        long ms;
        int number;
        /** Lower is the more likely home of a song: an album of its own before a compilation. */
        int rank;
        String year() { return date.length() >= 4 ? date.substring(0, 4) : ""; }
    }

    /** What the song says about itself; null where it says nothing. */
    static final class Song {
        /** title: already cleaned by {@link Names}; tag: as it is written in the song. */
        String title, tag, artist, album, year, number;
        long ms;
        boolean art;
        /** The artist is only in the name of the file. */
        boolean unsigned;
        /** It names several artists, each on its own; {@link #artist} is the first. Writing one would lose the others. */
        boolean group;
        /** Its folder, which is often named after the album. Null when that says nothing. */
        String hint;
        boolean lacks() { return !art || artist == null || unsigned || album == null || year == null || number == null; }
    }

    static final class Result {
        /** Null when none is sure. */
        Hit sure;
        /** Up to three that it may be, each from another album; only when none is sure and the song lacks something that matters. */
        final List<Hit> guesses = new ArrayList<Hit>();
    }

    // ---------- Comparing ----------

    /** Only letters and digits, plain and small: "Rock & Roll!" and "rock and roll" are the same. */
    static String letters(String s) {
        s = Groups.plain(s.replace("&", " and "));
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) b.append(s.charAt(i));
        return b.length() > 0 ? b.toString() : s.trim();
    }

    /** Without the guests: "Song (feat. Name)" and "Song ft. Name" are "Song". */
    static String alone(String s) {
        boolean may = false; // looked at for every song when Octave opens, and nearly none has a guest
        for (int i = 1; i < s.length() && !may; i++) may = (s.charAt(i) == 'f' || s.charAt(i) == 'F') && !Character.isLetterOrDigit(s.charAt(i - 1));
        if (!may) return s;
        String t = GUESTS.matcher(GUEST.matcher(s).replaceAll("")).replaceAll("").trim();
        return t.isEmpty() ? s : t;
    }
    private static final Pattern GUEST = Pattern.compile("(?i)\\s*[(\\[]\\s*(?:feat\\.?|ft\\.?|featuring)\\s[^)\\]]*[)\\]]"), GUESTS = Pattern.compile("(?i)\\s+(?:feat\\.?|ft\\.?|featuring)\\s.*$");

    /** "Album (Deluxe Edition)" and "Album [2011 Remaster]" are the same album as "Album". */
    static String edition(String s) {
        String t = SINGLE.matcher(EDITION.matcher(s).replaceAll("")).replaceAll("").trim();
        return t.isEmpty() ? s : t;
    }
    private static final Pattern EDITION = Pattern.compile("(?i)\\s*[(\\[][^)\\]]*\\b(?:edition|version|remaster(?:ed)?|deluxe|expanded|bonus|anniversary|explicit|ep|single)\\b[^)\\]]*[)\\]]"), SINGLE = Pattern.compile("(?i)\\s+-\\s+(?:single|ep)$");

    /** 1 for the same letters, less for each one that differs; 0 where the numbers in them differ, as in "Part 1" and "Part 2". */
    static float like(String a, String b) {
        a = letters(a);
        b = letters(b);
        if (a.equals(b)) return 1;
        if (!digits(a).equals(digits(b))) return 0;
        int n = a.length(), m = b.length();
        if (n == 0 || m == 0) return 0;
        int[] row = new int[m + 1];
        for (int j = 0; j <= m; j++) row[j] = j;
        for (int i = 1; i <= n; i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j <= m; j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = up;
            }
        }
        return 1 - (float) row[m] / Math.max(n, m);
    }

    /** Whether these words stand in there next to each other, as MusicBrainz looks for them. */
    static boolean within(String words, String s) { return letters(words).equals(letters(s)) || spaced(s).contains(spaced(words)); }
    private static String digits(String s) { StringBuilder b = new StringBuilder(); for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= '0' && s.charAt(i) <= '9') b.append(s.charAt(i)); return b.toString(); }
    private static String spaced(String s) { return " " + Groups.plain(s.replace("&", " and ")).replaceAll("['’]", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " "; }

    private static float title(Song s, Hit h) { return Math.max(like(s.title, h.title), Math.max(like(alone(s.title), alone(h.title)), like(song(s.title), song(h.title)))); }
    private static float artist(Song s, Hit h) { return s.artist == null ? 0 : Math.max(like(s.artist, h.artist), Math.max(like(s.artist, h.first), like(alone(s.artist), h.first))); }
    private static boolean album(Song s, Hit h) { return like(edition(s.album), edition(h.album)) >= 0.85f; }
    private static long apart(Song s, Hit h) { return h.ms == 0 || s.ms == 0 ? 6000 : Math.abs(s.ms - h.ms); }

    // ---------- Choosing ----------

    static Result choose(final Song s, List<Hit> hits) {
        Result r = new Result();
        List<Hit> sure = new ArrayList<Hit>(), maybe = new ArrayList<Hit>();
        for (Hit h : hits) {
            float t = title(s, h), who = artist(s, h);
            long d = apart(s, h);
            boolean same = t == 1 && who == 1 && d <= 10000;
            // a slip of the keyboard in one of the two, when everything else fits closely
            boolean close = (t == 1 || who == 1) && t >= 0.85f && who >= 0.85f && h.ms > 0 && d <= 4000;
            if (same || close) sure.add(h);
            if (s.artist == null ? t == 1 && d <= 5000 : t >= 0.6f && who >= 0.6f && d <= 30000) maybe.add(h);
        }
        final Comparator<Hit> best = new Comparator<Hit>() { @Override public int compare(Hit a, Hit b) {
            int c = Float.compare(title(s, b) + artist(s, b), title(s, a) + artist(s, a));
            if (c == 0) c = Boolean.compare(apart(s, a) > 10000, apart(s, b) > 10000);
            if (c == 0 && s.album == null && s.hint != null) c = Boolean.compare(like(edition(s.hint), edition(b.album)) == 1, like(edition(s.hint), edition(a.album)) == 1);
            if (c == 0) c = a.rank - b.rank;
            if (c == 0) c = (a.date.isEmpty() ? "9" : a.date).compareTo(b.date.isEmpty() ? "9" : b.date);
            return c;
        } };
        Collections.sort(sure, best);
        Collections.sort(maybe, best);
        for (Hit h : sure) if (r.sure == null && (s.album == null || album(s, h))) r.sure = h;
        if (r.sure != null) {
            for (Hit h : hits) if (h.group.equals(r.sure.group) && !h.date.isEmpty() && (r.sure.date.isEmpty() || h.date.compareTo(r.sure.date) < 0)) r.sure.date = h.date; // the album's first year, not that of a later pressing
            // on an album of its own the song is as old as its first recording, whatever edition was found. A year between them is the single that came before
            String since = "";
            for (Hit h : hits) if (h.since.length() >= 4 && title(s, h) == 1 && artist(s, h) == 1 && apart(s, h) <= 10000 && (since.isEmpty() || h.since.compareTo(since) < 0)) since = h.since;
            boolean late = r.sure.rank < 6 && !since.isEmpty() && r.sure.date.length() >= 4 && years(r.sure.date) - years(since) > 1;
            r.sure.number = number(s, r.sure, hits, late);
            if (late) r.sure.date = since;
            return r;
        }
        if (s.art && s.artist != null && s.album != null) return r; // nothing that would be worth a question
        for (Hit h : maybe) {
            boolean there = false;
            for (Hit g : r.guesses) there |= g.group.equals(h.group);
            if (!there && r.guesses.size() < 3) r.guesses.add(h);
        }
        return r;
    }

    private static int years(String date) { try { return Integer.parseInt(date.substring(0, 4)); } catch (NumberFormatException e) { return 0; } }

    /** Editions of an album can have the song in other places: the first one counts, and where most of the others don't agree, none does. */
    private static int number(Song s, Hit sure, List<Hit> hits, boolean late) {
        int all = 0, agree = 0, first = sure.number;
        String date = null;
        for (Hit h : hits) if (h.group.equals(sure.group) && h.number > 0 && title(s, h) == title(s, sure) && apart(s, h) <= 10000 && !h.date.isEmpty() && (date == null || h.date.compareTo(date) < 0)) { date = h.date; first = h.number; }
        for (Hit h : hits) if (h.group.equals(sure.group) && h.number > 0 && title(s, h) == title(s, sure) && apart(s, h) <= 10000) { all++; if (h.number == first) agree++; }
        return agree * 2 >= all && !(late && agree < 3) ? first : 0; // a late edition alone may have moved it
    }

    // ---------- Artwork from Deezer ----------

    /** A song at Deezer, and where the picture of its album is. */
    static final class Sleeve { String title = "", artist = "", album = "", url = ""; long ms; }

    /** The picture that belongs to this album; where the album isn't known, to a song that agrees in everything else. Null when none is sure. */
    static String cover(String artist, String album, String title, long ms, List<Sleeve> all) {
        String url = null;
        float best = 0;
        for (Sleeve v : all) {
            if (!by(artist, v.artist)) continue;
            float n;
            if (album != null) n = like(edition(album), edition(v.album)) + (like(album, v.album) == 1 ? 1 : 0);
            else n = ms > 0 && v.ms > 0 && Math.abs(ms - v.ms) <= 4000 && like(song(title), song(v.title)) == 1 ? 1 : 0;
            if (n >= 0.85f && n > best) { best = n; url = v.url; }
        }
        return url;
    }

    // ---------- Lyrics ----------

    /** One entry of LRCLIB; timed and plain are null where it has none. */
    static final class Verse {
        String title = "", artist = "", album = "", timed, plain;
        long ms;
    }

    private static final Pattern REMASTER = Pattern.compile("(?i)\\s*(?:[(\\[][^)\\]]*\\b(?:remaster(?:ed)?|album version|explicit)\\b[^)\\]]*[)\\]]|\\s-\\s[^-]*\\bremaster(?:ed)?\\b.*$)");
    /** Only the name: no guests, no word about a remaster. */
    static String song(String s) { String t = REMASTER.matcher(alone(s)).replaceAll("").trim(); return t.isEmpty() ? s : t; }
    private static boolean by(String a, String b) {
        if (Math.max(like(a, b), like(alone(a), alone(b))) >= 0.85f) return true;
        a = letters(a);
        b = letters(b);
        return Math.min(a.length(), b.length()) > 3 && (a.startsWith(b) || b.startsWith(a)); // "One" and "One & Two"
    }

    /**
     * The words that belong to this song: {text, "" where they have times}, or null. Times have to fit the recording, so
     * they are only taken when the length is nearly the same; the words alone may come from a slightly longer one.
     */
    static String[] words(String title, String artist, String album, long ms, List<Verse> all) {
        Verse timed = null, plain = null;
        long near = 0, close = 0;
        for (Verse v : all) {
            if (like(song(title), song(v.title)) < 0.85f || !by(artist, v.artist)) continue;
            long d = ms == 0 || v.ms == 0 ? 10000 : Math.abs(ms - v.ms);
            long rank = d * 2 + (album != null && like(edition(album), edition(v.album)) >= 0.85f ? 0 : 1); // the same album when two are as near
            if (v.timed != null && d <= 2500 && (timed == null || rank < near)) { timed = v; near = rank; }
            if ((v.plain != null || v.timed != null) && d <= 15000 && (plain == null || rank < close)) { plain = v; close = rank; }
        }
        if (timed != null) return new String[]{headless(timed.timed, title, artist), ""};
        if (plain == null) return null;
        return new String[]{headless(plain.plain != null ? plain.plain : plain.timed.replaceAll("(?m)^(?:\\[[\\d:.]+\\]\\s*)+", ""), title, artist), null};
    }

    /** Without a first line that only says what the song is called and who sings it. */
    private static String headless(String text, String title, String artist) {
        int end = text.indexOf('\n');
        if (end < 0) return text;
        String line = letters(STAMPS.matcher(text.substring(0, end)).replaceAll("")), t = letters(song(title)), a = letters(alone(artist));
        return line.equals(a + t) || line.equals(t + a) || line.equals(t + "by" + a) ? text.substring(end + 1).replaceFirst("^\\n+", "") : text;
    }
    private static final Pattern STAMPS = Pattern.compile("[\\[<][\\d:.]+[\\]>]");

    // ---------- What changes ----------

    /** What to write into the song, numbered as in {@link Tags}; null leaves what is there. picked: the person said that it is this one. */
    static String[] values(Song s, Hit h, boolean picked) {
        String[] v = new String[Tags.FIELDS];
        String title = Names.capitals(quotes(h.title));
        float t = title(s, h), who = artist(s, h);
        if (s.title.equals(alone(s.title)) && t < 1) v[Tags.TITLE] = title;
        else if (s.tag == null || !s.tag.equalsIgnoreCase(s.title)) v[Tags.TITLE] = s.title; // it is the right one, but for the "Official Video"
        if (s.artist == null) v[Tags.ARTIST] = quotes(h.artist);
        else if (who < 1 || s.unsigned) v[Tags.ARTIST] = quotes(like(s.artist, h.first) >= like(s.artist, h.artist) ? h.first : h.artist);
        else v[Tags.ARTIST] = like(s.artist, h.first) == 1 ? spelling(s.artist, h.first) : like(s.artist, h.artist) == 1 ? spelling(s.artist, h.artist) : null;
        if (s.group) v[Tags.ARTIST] = null;
        if (!h.album.isEmpty()) {
            if (s.album == null || picked && !album(s, h)) v[Tags.ALBUM] = quotes(h.album);
            else if (album(s, h)) v[Tags.ALBUM] = like(edition(s.album), edition(h.album)) == 1 ? like(s.album, h.album) == 1 ? spelling(s.album, h.album) : null : quotes(h.album);
        }
        boolean other = v[Tags.ALBUM] != null && s.album != null && !album(s, h); // year and number belong to the album
        if ((s.year == null || other) && !h.year().isEmpty()) v[Tags.YEAR] = h.year();
        if ((s.number == null || other) && h.number > 0) v[Tags.NUMBER] = String.valueOf(h.number);
        return v;
    }

    /** The right spelling where only accents are missing, or capitals altogether; otherwise null. Punctuation is a matter of taste. */
    private static String spelling(String was, String right) {
        right = quotes(right);
        if (was.equalsIgnoreCase(right)) return !was.equals(right) && was.equals(was.toLowerCase(Locale.ROOT)) ? right : null;
        return Groups.plain(quotes(was)).equals(Groups.plain(right)) ? right : null;
    }

    /** MusicBrainz writes curly quotes and long hyphens; players and keyboards mostly don't. */
    static String quotes(String s) { return s.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace('‐', '-').replace('‑', '-'); }
}
