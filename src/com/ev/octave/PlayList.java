package com.ev.octave;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Playlist files (M3U, M3U8 and PLS) and which songs of this phone they mean. Such a list names files, often from another
 * computer, so the end of a path counts more than its start. Pure Java, tested by test/PlayListTest.java.
 */
final class PlayList {
    private PlayList() {}

    static final class Entry {
        final String path;
        /** "Marlow Quay - Harbour Lights", or null. */
        final String title;
        Entry(String path, String title) { this.path = path; this.title = title; }
    }

    /** By its kind, or by the end of its name where another app only says that it is a file. */
    static boolean is(String mime, String name) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT), n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return m.contains("mpegurl") || m.contains("scpls") || m.contains("pls+xml") || n.endsWith(".m3u") || n.endsWith(".m3u8") || n.endsWith(".pls");
    }

    /** UTF-8, or what Windows wrote before that. */
    static String text(byte[] b) {
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString(); }
        catch (CharacterCodingException e) { return new String(b, Charset.forName("windows-1252")); }
    }

    static List<Entry> read(String text) {
        List<Entry> out = new ArrayList<Entry>();
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        String[] lines = text.split("[\r\n]+");
        boolean pls = false;
        for (String l : lines) if (!l.trim().isEmpty()) { pls = l.trim().equalsIgnoreCase("[playlist]"); break; }
        if (pls) {
            Map<Integer, String> files = new TreeMap<Integer, String>(), titles = new HashMap<Integer, String>();
            for (String l : lines) {
                int is = l.indexOf('=');
                if (is < 0) continue;
                String k = l.substring(0, is).trim().toLowerCase(Locale.ROOT), v = l.substring(is + 1).trim();
                boolean file = k.startsWith("file");
                if (v.isEmpty() || !file && !k.startsWith("title")) continue;
                try { (file ? files : titles).put(Integer.parseInt(k.substring(file ? 4 : 5)), v); } catch (NumberFormatException e) { /* not a song */ }
            }
            for (Map.Entry<Integer, String> f : files.entrySet()) out.add(new Entry(f.getValue(), titles.get(f.getKey())));
            return out;
        }
        String title = null;
        for (String l : lines) {
            l = l.trim();
            if (l.startsWith("#")) {
                int comma = l.indexOf(',');
                if (l.regionMatches(true, 0, "#EXTINF:", 0, 8) && comma > 0) title = l.substring(comma + 1).trim();
            } else if (!l.isEmpty()) {
                out.add(new Entry(l, title));
                title = null;
            }
        }
        return out;
    }

    /** The songs, in the list's order; what isn't on this phone is left out. dir is the folder the list is in, null when it isn't known. */
    static List<Track> songs(List<Entry> list, String dir, List<Track> library) {
        Map<String, List<Track>> byFile = new HashMap<String, List<Track>>(), byTitle = new HashMap<String, List<Track>>();
        for (Track t : library) {
            put(byFile, low(t.key.substring(t.key.lastIndexOf('/') + 1)), t);
            put(byTitle, t.plainTitle(), t);
        }
        List<Track> out = new ArrayList<Track>();
        for (Entry e : list) {
            Track t = byPath(e, e.path, dir, byFile);
            if (t == null && e.path.indexOf('%') >= 0) t = byPath(e, decoded(e.path), dir, byFile);
            if (t == null && e.title != null) t = named(e.title, byTitle);
            if (t != null) out.add(t);
        }
        return out;
    }

    private static void put(Map<String, List<Track>> m, String k, Track t) {
        List<Track> l = m.get(k);
        if (l == null) m.put(k, l = new ArrayList<Track>());
        l.add(t);
    }

    /** The song whose place agrees with most of the path, from its end. Two that agree as much are told apart by the title, or left alone. */
    private static Track byPath(Entry e, String path, String dir, Map<String, List<Track>> byFile) {
        if (path.matches("(?i)(https?|rtsp|mms)://.*")) return null;
        path = path.replace('\\', '/').replaceFirst("(?i)^file://", "");
        boolean whole = path.startsWith("/") || path.matches("^[A-Za-z]:.*");
        List<String> want = parts(whole || dir == null ? path : dir + "/" + path);
        if (want.isEmpty()) return null;
        List<Track> all = byFile.get(want.get(want.size() - 1));
        if (all == null) return null;
        Track best = null;
        int most = 0;
        boolean tie = false;
        for (Track t : all) {
            List<String> has = parts(t.key);
            int n = 0;
            while (n < has.size() && n < want.size() && has.get(has.size() - 1 - n).equals(want.get(want.size() - 1 - n))) n++;
            if (n > most) { best = t; most = n; tie = false; } else if (n == most) tie = true;
        }
        if (!tie) return best;
        for (Track t : all) if (e.title != null && !t.plainTitle().isEmpty() && Groups.plain(e.title).endsWith(t.plainTitle())) return t;
        return null;
    }

    /** "Artist - Title", when both are the song's. */
    private static Track named(String s, Map<String, List<Track>> byTitle) {
        for (int at = s.indexOf(" - "); at > 0; at = s.indexOf(" - ", at + 1)) {
            List<Track> all = byTitle.get(Groups.plain(s.substring(at + 3).trim()));
            if (all != null) for (Track t : all) if (t.plainArtist().equals(Groups.plain(s.substring(0, at).trim()))) return t;
        }
        return null;
    }

    private static List<String> parts(String path) {
        List<String> out = new ArrayList<String>();
        for (String p : path.split("/")) {
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..")) { if (!out.isEmpty()) out.remove(out.size() - 1); } else out.add(low(p));
        }
        return out;
    }

    /** The same letters can be written in two ways, and a Mac writes them in the other one. */
    private static String low(String s) { return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT); }

    private static String decoded(String s) {
        try { return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); }
        catch (java.io.UnsupportedEncodingException e) { return s; }
        catch (IllegalArgumentException e) { return s; } // a real percent sign
    }
}
