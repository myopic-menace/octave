package com.ev.octave;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What songs should be called and where they should go, as Everett picked it in the file lab on 23 December 2026:
 * "Artist - Title", extra words out, Every Word with a capital, out of subfolders, and a number for a name that is taken.
 * Only works it out; {@link FileJob} does it. Pure Java, tested by test/NamesTest.java.
 */
final class Names {
    private Names() {}

    /** What would happen to one song. */
    static final class Change {
        final Track t;
        /** Written into the song; null leaves what is there. */
        String title, artist;
        /** What only the old name or folder said, and the song itself has to say from now on. */
        String number, album, disc;
        String folder, file;
        /** The wanted name belonged to another song. */
        boolean taken;
        Change(Track t) { this.t = t; folder = t.folder; file = fileOf(t); }
        boolean any() { return title != null || artist != null || number != null || !(folder + file).equals(t.key); }
    }

    static String fileOf(Track t) { return t.key.substring(t.folder.length()); }
    private static String base(String file) { int dot = file.lastIndexOf('.'); return dot < 1 || file.length() - dot > 6 ? file : file.substring(0, dot); }

    /** "Music/HQ/Live/" as "HQ / Live". */
    static String place(String folder) {
        String s = folder.length() > 6 && folder.regionMatches(true, 0, "Music/", 0, 6) ? folder.substring(6) : folder;
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.isEmpty() ? "Phone storage" : s.replace("/", " / ");
    }

    /** Other apps' own folders. What is in them is theirs to name. */
    static boolean ours(Track t) { return !t.folder.startsWith("Android/"); }

    // ---------- Titles ----------

    private static final String WORDS = "(?:official|lyrics?|audio|video|music|visuali[sz]er|hq|hd|uhd|4k|\\d{3,4}p|\\d{2,4} ?kbps|high|quality|full|with|on screen|clip|version oficial|m/?v|free|download|copy|remaster(?:ed)? in 4k)";
    /** One of these has to be there; "(Full Version)" or "(With Strings)" says something about the song. */
    private static final String SIGN = "(?:official|lyrics?|audio|video|visuali[sz]er|hq|hd|uhd|4k|\\d{3,4}p|\\d{2,4} ?kbps|high quality|m/?v|free download)";
    private static final Pattern BRACKET = Pattern.compile("\\s*[(\\[{](?=[^)\\]}]*\\b" + SIGN + "\\b)\\s*" + WORDS + "(?:[ ,/|-]+" + WORDS + ")*\\s*[)\\]}]", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAIL = Pattern.compile("\\s*(?: [-–|] |\\|)\\s*official(?:[ ]+(?:music|lyrics?|audio|video|visuali[sz]er|hd|hq|4k))+\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SITE = Pattern.compile("\\s*[(\\[{]?\\s*\\b(?:https?://)?(?:www\\.)[a-z0-9-]+(?:\\.[a-z0-9-]+)+\\S*\\s*[)\\]}]?", Pattern.CASE_INSENSITIVE);
    /** "03. ", "03 - ", "03) " and "03 ", but not "99 Luftballons" or "7 Rings". */
    private static final Pattern LEAD = Pattern.compile("^(?:(\\d{1,3})\\s*[.)]\\s+|(\\d{1,3})\\s+[-–]\\s+|(0\\d{1,2})[\\s.-]+|(\\d{1,2}-\\d{2})\\s+)(?=\\S)");
    private static final Pattern GAPS = Pattern.compile("\\s+");
    private static final Pattern COPY = Pattern.compile("\\s*\\(\\d\\)$");
    private static final Pattern ROMAN = Pattern.compile("(?:II|III|IV|VI|VII|VIII|IX|XI|XII|XIII)");

    /** Takes out what says something about the file and not about the song. Never leaves nothing. */
    static String plain(String s) {
        String was = s;
        s = GAPS.matcher(s.replace("%20", " ").replace('_', ' ')).replaceAll(" ").trim();
        String t = SITE.matcher(s).replaceAll("");
        t = TAIL.matcher(BRACKET.matcher(t).replaceAll("")).replaceAll("");
        t = GAPS.matcher(t).replaceAll(" ").trim();
        return !t.isEmpty() ? t : s.isEmpty() ? was : s;
    }

    /** Every Word With a Capital. Words that already mix them, such as "McCartney", "iPhone" and "DNA", stay as they are. */
    static String capitals(String s) {
        String[] words = s.split(" ");
        boolean shouted = s.equals(s.toUpperCase(Locale.ROOT)) && !s.equals(s.toLowerCase(Locale.ROOT)) && (words.length > 1 || letters(s) > 4);
        StringBuilder out = new StringBuilder(s.length());
        for (String w : words) {
            if (out.length() > 0) out.append(' ');
            if (shouted && !ROMAN.matcher(w).matches()) w = w.toLowerCase(Locale.ROOT);
            out.append(w.equals(w.toLowerCase(Locale.ROOT)) ? capital(w) : w);
        }
        return out.toString();
    }

    private static int letters(String s) { int n = 0; for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) n++; return n; }

    private static String capital(String w) {
        String bare = w.replaceAll("^[(\\[]|\\.$", "");
        if (bare.equals("feat") || bare.equals("ft")) return w;
        StringBuilder b = new StringBuilder(w);
        boolean start = true;
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (start && Character.isLetter(c)) b.setCharAt(i, Character.toTitleCase(c));
            if (Character.isLetterOrDigit(c)) start = false; else if (c == '-' || c == '/' || c == '(') start = true;
        }
        return b.toString();
    }

    /** The clean title and, where the song doesn't say who it is by but its file name does, the artist; otherwise null there. */
    static String[] name(Track t) {
        String own = t.title.equals(fileOf(t)) ? base(t.title) : t.title; // no title inside: its file name stands in
        String title = plain(own), artist = null;
        boolean fromFile = Groups.plain(own).equals(Groups.plain(base(fileOf(t)))), unknown = t.artist.equals(Track.NO_ARTIST);
        if (fromFile) title = COPY.matcher(title).replaceAll("");
        Matcher m = LEAD.matcher(title);
        if (m.find() && (fromFile || number(m) == t.number && t.number > 0)) title = title.substring(m.end());
        String[] part = title.split(" [-–] ");
        int from = 0;
        if (part.length > 1 && !unknown && Groups.plain(part[0].trim()).equals(t.plainArtist())) from = 1;
        else if (part.length > 1 && unknown && fromFile && !part[0].trim().matches("\\d+")) { artist = capitals(part[0].trim()); from = 1; }
        if (from == 1) for (int i = 1; i < part.length - 1; i++) if (part[i].trim().matches("\\d{1,3}")) from = i + 1; // "Artist - Album - 04 - Title"
        if (from > 0) {
            StringBuilder b = new StringBuilder();
            for (int i = from; i < part.length; i++) b.append(i > from ? " - " : "").append(part[i].trim());
            title = b.toString();
            m = LEAD.matcher(title);
            if (m.find() && m.group(3) != null) title = title.substring(m.end());
        }
        title = title.trim();
        return new String[]{title.isEmpty() ? t.title : capitals(title), artist};
    }

    private static int number(Matcher m) {
        for (int i = 1; i <= 3; i++) if (m.group(i) != null) return Integer.parseInt(m.group(i));
        return -1;
    }

    /** The place on the album that only the name of the file tells, "02 - Dreams.mp3" or "Artist - Album - 02 - Dreams.mp3"; 0 for none, -1 for one with a disc, which can't be kept. */
    static int numbered(Track t) {
        if (t.number > 0) return 0;
        String[] part = plain(base(fileOf(t))).split(" [-–] ");
        for (int i = 1; i < part.length - 1; i++) if (part[i].trim().matches("\\d{1,3}")) return Integer.parseInt(part[i].trim());
        Matcher m = LEAD.matcher(plain(base(fileOf(t))));
        return !m.find() ? 0 : m.group(4) != null ? -1 : number(m);
    }

    // ---------- Files ----------

    /** A name every storage takes: no signs that mean something else there, no dot in front, not too long. */
    static String safe(String s) {
        s = s.replaceAll("\\s*:\\s+", " - ").replaceAll("[/\\\\:|]", "-").replace("\"", "'").replaceAll("[*?<>\\p{Cntrl}]", "").replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^\\.+", "").replaceAll("[. ]+$", "");
        while (s.getBytes(StandardCharsets.UTF_8).length > 180) s = s.substring(0, s.offsetByCodePoints(s.length(), -1)).trim();
        return s;
    }

    /** The folder a list starts with: "Music/HQ/" for "Music/HQ/Live/", "Download/" for "Download/New/". */
    static String main(String folder) {
        int slash = folder.indexOf('/');
        if (slash < 1) return folder;
        if (folder.regionMatches(true, 0, "Music/", 0, 6)) { slash = folder.indexOf('/', 6); if (slash < 0) return folder; }
        return folder.substring(0, slash + 1);
    }

    /**
     * What tidying up does to these songs, one change for each in the same order. into: the folder that was picked, or
     * null for all music, where each song goes to its {@link #main main folder}. skip: songs to leave alone.
     * stay: folders that mean something to the person ({@link Apart}); their songs come out of the folders inside them, but not out of them.
     */
    static List<Change> plan(List<Track> songs, Collection<Track> all, boolean names, boolean moves, String into, Collection<Long> skip, Collection<String> stay) {
        Map<String, Long> owner = new HashMap<String, Long>();
        for (Track t : all) owner.put(low(t.key), t.id);
        List<Change> out = new ArrayList<Change>(songs.size());
        for (Track t : songs) {
            Change c = new Change(t);
            out.add(c);
            if (skip.contains(t.id)) continue;
            String file = c.file, ext = file.substring(base(file).length());
            int number = names ? numbered(t) : 0;
            // where the place on the album can't be written into the song, its name and folder have to keep telling it
            if (number < 0 || number > 0 && !Tags.can(t.type)) continue;
            if (names) {
                String[] n = name(t);
                if (number > 0) c.number = String.valueOf(number);
                String who = n[1] != null ? n[1] : t.artist.equals(Track.NO_ARTIST) ? null : t.artist;
                String b = safe(who == null ? n[0] : who + " - " + n[0]);
                String said = Groups.plain(plain(base(file))), now = Groups.plain(n[0]);
                boolean less = who == null && said.endsWith(" - " + now) && !LEAD.matcher(said).find(); // "Artist - Album - 05 - Title" stays when the song itself says none of it
                if (!b.isEmpty() && !less) file = b + ext;
                if (Tags.can(t.type)) {
                    if (!n[0].equals(t.title)) c.title = n[0];
                    c.artist = n[1];
                }
            }
            if (moves) {
                c.folder = into == null ? main(t.folder) : into;
                String own = null;
                for (String f : stay) if (t.folder.startsWith(f) && f.startsWith(c.folder) && (own == null || f.length() < own.length())) own = f;
                if (own != null) c.folder = own;
            }
            int disc = c.folder.equals(t.folder) ? 0 : Groups.discOf(t.folder);
            if (disc > 0) { if (!Tags.can(t.type)) c.folder = t.folder; else c.disc = String.valueOf(disc); } // so that the second CD still comes after the first
            // Android takes the folder for the album of a song that names none, and that is over once it lies somewhere else
            if (!c.folder.equals(t.folder) && !t.folder.equals(main(t.folder)) && Tags.can(t.type) && t.album.equals(Groups.folderName(t.folder))) c.album = t.album;
            String b = base(file);
            c.file = file;
            for (int i = 2; !free(owner, c.folder + c.file, t.id); i++) { c.taken = true; c.file = b + " (" + i + ")" + ext; }
            owner.put(low(c.folder + c.file), t.id);
        }
        return out;
    }

    /** The phone's storage takes "a.mp3" and "A.mp3" for the same file. */
    private static String low(String key) { return key.toLowerCase(Locale.ROOT); }
    private static boolean free(Map<String, Long> owner, String key, long id) { Long o = owner.get(low(key)); return o == null || o == id; }
}
