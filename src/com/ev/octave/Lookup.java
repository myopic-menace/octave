package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds artwork and details online, only after a tap on Start in {@link OptimizePage}. {@link Verses} is the other part that uses the internet. It
 * asks MusicBrainz for each song by title, artist and album, at most once a second as MusicBrainz wants it, and the Cover Art
 * Archive for the front of the album. Where that has none or doesn't answer, it asks Deezer for the same album. Nothing
 * else is sent. {@link Match} decides, {@link FileJob#optimize} writes.
 */
final class Lookup extends Search {
    /** What would go into one song. values: numbered as in {@link Tags}, null leaves what is there. */
    static final class Found {
        final Track t;
        final Match.Song was;
        final String[] values;
        final File art;
        Found(Track t, Match.Song was, String[] values, File art) { this.t = t; this.was = was; this.values = values; this.art = art; }
        boolean details() { for (String v : values) if (v != null) return true; return false; }
        boolean any() { return art != null || details(); }
    }

    /** A song that could be one of several. */
    static final class Unsure {
        final Track t;
        final Match.Song was;
        final List<Match.Hit> guesses;
        final List<File> covers;
        /** -1: none of them. */
        int pick = -1;
        Unsure(Track t, Match.Song was, List<Match.Hit> guesses, List<File> covers) { this.t = t; this.was = was; this.guesses = guesses; this.covers = covers; }
        Found picked(boolean details) { return pick < 0 ? null : new Found(t, was, details ? Match.values(was, guesses.get(pick), true) : new String[Tags.FIELDS], was.art ? null : covers.get(pick)); }
    }

    /** What came back: 200 with its content, another number without, or an IOException when there is no connection. */
    static final class Answer { final int code; final byte[] body; Answer(int code, byte[] body) { this.code = code; this.body = body; } }
    interface Net { Answer get(String url, String agent) throws IOException; }

    /** Between two questions to MusicBrainz, in milliseconds. */
    static long gap = 1100;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static long asked;
    // Read and changed on the main thread only.
    final List<Found> sure = new ArrayList<Found>();
    final List<Unsure> unsure = new ArrayList<Unsure>();
    /** Songs that still have no artwork. */
    int bare;

    private final List<Track> songs = new ArrayList<Track>();
    private final String agent;
    private final Map<String, File> covers = new HashMap<String, File>();
    private final File pictures;

    /** What it is for. */
    private final boolean art, details;

    private Lookup(Context c, boolean art, boolean details) { super(c, "find"); this.art = art; this.details = details; agent = agent(c); pictures = new File(this.c.getNoBackupFilesDir(), "found"); }

    static Lookup start(Context c, List<Track> songs, boolean art, boolean details, Listener l) {
        Lookup n = new Lookup(c, art, details);
        n.empty(); // of a search before
        n.total = songs.size();
        n.songs.addAll(songs);
        n.listener = l;
        n.begin(WORK);
        return n;
    }

    /** What an earlier search wrote down; null when there is nothing. */
    static Lookup last(Context c, boolean art, boolean details, Library l) { Lookup n = new Lookup(c, art, details); return n.remember(l) ? n : null; }

    @Override void forget() { stop(); super.forget(); empty(); }
    private void empty() { File[] all = pictures.listFiles(); if (all != null) for (File f : all) f.delete(); }
    @Override int found() { return sure.size() + unsure.size(); }
    @Override String busy() { return "MusicBrainz is busy. Try again in a little while."; }

    /** Songs can have been moved or deleted since. */
    void renew(Library l) {
        for (int i = sure.size() - 1; i >= 0; i--) { Found f = sure.get(i); Track t = l.find(f.t.key); if (t == null) sure.remove(i); else if (t != f.t) sure.set(i, new Found(t, f.was, f.values, f.art)); }
        for (int i = unsure.size() - 1; i >= 0; i--) { Unsure u = unsure.get(i); Track t = l.find(u.t.key); if (t == null) unsure.remove(i); else if (t != u.t) { Unsure n = new Unsure(t, u.was, u.guesses, u.covers); n.pick = u.pick; unsure.set(i, n); } }
    }

    // ---------- Written down ----------

    private static String line(Track t, Found f, Unsure u) {
        try {
            JSONObject o = new JSONObject().put("song", t.key).put("was", write(f != null ? f.was : u.was));
            if (f != null) {
                if (f.art != null) o.put("art", f.art.getName());
                JSONArray v = new JSONArray();
                for (String s : f.values) v.put(s == null ? JSONObject.NULL : s);
                return o.put("values", v).toString();
            }
            JSONArray g = new JSONArray();
            for (int i = 0; i < u.guesses.size(); i++) g.put(put(write(u.guesses.get(i)), "art", u.covers.get(i) == null ? null : u.covers.get(i).getName()));
            return o.put("guesses", g).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    private static final String[] SONG = {"title", "tag", "artist", "album", "year", "number", "hint"}, HIT = {"title", "artist", "first", "album", "group", "date"};
    private static JSONObject write(Match.Song s) throws JSONException {
        String[] v = {s.title, s.tag, s.artist, s.album, s.year, s.number, s.hint};
        JSONObject o = new JSONObject().put("ms", s.ms).put("art", s.art).put("unsigned", s.unsigned);
        for (int i = 0; i < v.length; i++) put(o, SONG[i], v[i]);
        return o;
    }
    private static Match.Song song(JSONObject o) {
        Match.Song s = new Match.Song();
        s.title = get(o, SONG[0]);
        s.tag = get(o, SONG[1]);
        s.artist = get(o, SONG[2]);
        s.album = get(o, SONG[3]);
        s.year = get(o, SONG[4]);
        s.number = get(o, SONG[5]);
        s.hint = get(o, SONG[6]);
        s.ms = o.optLong("ms");
        s.art = o.optBoolean("art");
        s.unsigned = o.optBoolean("unsigned");
        return s;
    }
    private static JSONObject write(Match.Hit h) throws JSONException {
        String[] v = {h.title, h.artist, h.first, h.album, h.group, h.date};
        JSONObject o = new JSONObject().put("ms", h.ms).put("number", h.number);
        for (int i = 0; i < v.length; i++) o.put(HIT[i], v[i]);
        return o;
    }
    private static Match.Hit hit(JSONObject o) {
        Match.Hit h = new Match.Hit();
        h.title = o.optString(HIT[0]);
        h.artist = o.optString(HIT[1]);
        h.first = o.optString(HIT[2]);
        h.album = o.optString(HIT[3]);
        h.group = o.optString(HIT[4]);
        h.date = o.optString(HIT[5]);
        h.ms = o.optLong("ms");
        h.number = o.optInt("number");
        return h;
    }
    private File picture(JSONObject o) { File f = o.has("art") ? new File(pictures, o.optString("art")) : null; return f != null && f.exists() ? f : null; }

    @Override void read(JSONObject o, Library l) throws JSONException {
        Track t = l.find(o.getString("song"));
        if (t == null) return;
        Match.Song was = song(o.getJSONObject("was"));
        JSONArray v = o.optJSONArray("values"), g = o.optJSONArray("guesses");
        if (v != null) {
            String[] values = new String[Tags.FIELDS];
            for (int i = 0; i < values.length && i < v.length(); i++) values[i] = v.isNull(i) ? null : v.getString(i);
            Found f = new Found(t, was, values, picture(o));
            if (f.any()) sure.add(f);
        } else if (g != null) {
            List<Match.Hit> hits = new ArrayList<Match.Hit>();
            List<File> art = new ArrayList<File>();
            for (int i = 0; i < g.length(); i++) { hits.add(hit(g.getJSONObject(i))); art.add(picture(g.getJSONObject(i))); }
            unsure.add(new Unsure(t, was, hits, art));
        }
    }

    /** How Octave introduces itself, which both services ask for. */
    static String agent(Context c) {
        String v = "";
        try { v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (android.content.pm.PackageManager.NameNotFoundException e) { /* always there */ }
        return "Octave/" + v + " (music player for Android)";
    }

    /** Where the songs are, by Android's number. */
    static Map<Long, String> paths(Context c) {
        Map<Long, String> paths = new HashMap<Long, String>();
        Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA}, null, null, null);
        if (q != null) try { while (q.moveToNext()) if (q.getString(1) != null) paths.put(q.getLong(0), q.getString(1)); } finally { q.close(); }
        return paths;
    }

    // ---------- Song by song ----------

    private static final class Job { Track t; Match.Song s; boolean lacks, seen; }

    @Override void search() throws IOException {
        Map<Long, String> paths = paths(c);
        SharedPreferences seen = c.getSharedPreferences("looked", Context.MODE_PRIVATE);
        Map<String, Folder> folders = new HashMap<String, Folder>();
        for (Track t : songs) { Folder d = folders.get(t.folder); if (d == null) folders.put(t.folder, d = new Folder()); d.albums.add(t.albumId); d.artists.add(Match.letters(Match.alone(t.artist))); }
        List<Job> jobs = new ArrayList<Job>();
        for (Track t : songs) {
            if (stop) return;
            String p = paths.get(t.id);
            Job j = new Job();
            j.t = t;
            j.s = p == null ? null : song(t, new File(p), folders.get(t.folder).album());
            if (j.s == null) continue;
            if (!art) j.s.art = true; // it is not about that now
            if (!details && j.s.art) continue;
            j.lacks = j.s.lacks();
            j.seen = seen.contains(t.key);
            jobs.add(j);
        }
        // first the songs without artwork, then those that lack something else, and what was never looked up before what was, so stopping early costs the least
        Collections.sort(jobs, new Comparator<Job>() { @Override public int compare(Job a, Job b) {
            int x = Boolean.compare(a.seen, b.seen);
            if (x == 0) x = Boolean.compare(a.s.art, b.s.art);
            return x != 0 ? x : Boolean.compare(b.lacks, a.lacks);
        } });
        report(0, songs.size() - jobs.size(), null, null, false);
        for (final Job j : jobs) {
            if (stop) return;
            patiently(new Step() { @Override public void run() throws IOException { look(j); } });
            if (stop) return;
            seen.edit().putBoolean(j.t.key, true).apply();
        }
    }

    /** A picture that lies in a folder belongs to its songs only when they are all from one album. */
    private static final class Folder {
        final java.util.Set<Long> albums = new java.util.HashSet<Long>();
        final java.util.Set<String> artists = new java.util.HashSet<String>();
        boolean album() { return albums.size() == 1 && artists.size() <= 3; }
    }

    private void look(Job j) throws IOException {
        Match.Result r = ask(j.s);
        if (stop) return;
        Found f = null;
        Unsure u = null;
        String[] nothing = new String[Tags.FIELDS];
        if (r.sure != null) f = new Found(j.t, j.s, details ? Match.values(j.s, r.sure, false) : nothing, j.s.art ? null : cover(j.s, r.sure));
        else {
            File art = j.s.art ? null : shop(j.s, null); // MusicBrainz isn't sure, but the album itself may be on Deezer
            if (art != null) f = new Found(j.t, j.s, nothing, art);
            else if (!r.guesses.isEmpty()) {
                List<File> pictures = new ArrayList<File>();
                for (Match.Hit h : r.guesses) pictures.add(cover(j.s, h));
                boolean any = details;
                for (File p : pictures) any |= p != null;
                if (any) u = new Unsure(j.t, j.s, r.guesses, pictures);
            }
        }
        if (f != null && !f.any()) f = null;
        report(1, 0, f, u, !j.s.art && u == null && (f == null || f.art == null));
    }

    private void report(final int more, final int fewer, final Found f, final Unsure u, final boolean none) {
        MAIN.post(new Runnable() { @Override public void run() {
            if (stop || !running) return;
            done += more;
            total -= fewer;
            if (none) bare++;
            if (f != null) sure.add(f);
            if (u != null) unsure.add(u);
            if (f != null || u != null) note(line(f != null ? f.t : u.t, f, u));
            tell();
        } });
    }

    /** What the file itself says. Android fills gaps in with names of folders and files, which are no use here. Null for files Octave can't write into. */
    private static Match.Song song(Track t, File f, boolean album) {
        if (!Tags.can(t.type)) return null;
        try {
            String[] tag = Tags.read(f);
            Match.Song s = new Match.Song();
            String[] name = Names.name(t);
            s.title = name[0];
            s.tag = text(tag[Tags.TITLE]);
            s.artist = text(tag[Tags.ARTIST]) != null ? tag[Tags.ARTIST].trim() : name[1];
            s.unsigned = s.artist != null && text(tag[Tags.ARTIST]) == null;
            s.album = text(tag[Tags.ALBUM]);
            s.hint = Groups.folderName(t.folder);
            s.year = text(tag[Tags.YEAR]);
            s.number = text(tag[Tags.NUMBER]);
            s.ms = t.durationMs;
            s.art = Tags.pictured(f) || album && FileJob.folderPicture(f) != Tags.KEEP;
            return s;
        } catch (IOException e) { return null; }
    }
    private static String text(String s) { return s == null || s.trim().isEmpty() || s.trim().equals("0") || s.trim().equalsIgnoreCase("<unknown>") ? null : s.trim(); }

    // ---------- MusicBrainz ----------

    private Match.Result ask(Match.Song s) throws IOException {
        String title = Match.alone(s.title), who = s.artist == null ? null : Match.alone(s.artist);
        String song = "recording:" + phrase(title) + (who == null ? "" : " AND artist:" + phrase(who));
        List<Match.Hit> hits = new ArrayList<Match.Hit>();
        if (who != null && s.album != null) { // a well-known song is there hundreds of times, and only the first fifty come back
            hits.addAll(find(song + " AND release:" + phrase(Match.edition(s.album))));
            Match.Result r = Match.choose(s, hits);
            if (r.sure != null || stop) return r;
        }
        hits.addAll(find(song));
        if (who == null) return Match.choose(s, hits);
        for (Match.Hit h : hits) if (Match.like(title, Match.alone(h.title)) >= 0.85f) return Match.choose(s, hits);
        String t = words(title), a = words(who); // maybe a name is not spelled quite right
        if (!t.isEmpty() && !a.isEmpty()) hits.addAll(find("recording:(" + t + ") AND artist:(" + a + ")"));
        return Match.choose(s, hits);
    }

    private static String phrase(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    private static String words(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty() && !w.equals("and")) b.append(b.length() > 0 ? " AND " : "").append(w).append(w.length() > 3 ? "~" : "");
        return b.toString();
    }

    private List<Match.Hit> find(String query) throws IOException {
        for (int i = 0; ; i++) {
            long wait = asked + gap - SystemClock.elapsedRealtime();
            if (asked > 0 && wait > 0) pause(Math.min(wait, gap));
            asked = SystemClock.elapsedRealtime();
            if (stop) return new ArrayList<Match.Hit>();
            Answer a = net.get("https://musicbrainz.org/ws/2/recording?fmt=json&limit=50&query=" + URLEncoder.encode(query, "UTF-8"), agent);
            reached = true;
            if (a.code == 200) return read(new String(a.body, "UTF-8"));
            if (a.code == 400) return new ArrayList<Match.Hit>(); // a title it can't make sense of
            if (i == 3) throw new Busy();
            pause(gap * 3 << i);
        }
    }

    static List<Match.Hit> read(String json) {
        List<Match.Hit> out = new ArrayList<Match.Hit>();
        try {
            JSONArray all = new JSONObject(json).optJSONArray("recordings");
            for (int i = 0; all != null && i < all.length(); i++) {
                JSONObject r = all.getJSONObject(i);
                JSONArray releases = r.optJSONArray("releases");
                String who = credit(r.optJSONArray("artist-credit"), true), first = credit(r.optJSONArray("artist-credit"), false);
                for (int k = 0; releases != null && k < releases.length(); k++) {
                    JSONObject e = releases.getJSONObject(k), g = e.optJSONObject("release-group");
                    if (g == null || g.optString("id").isEmpty()) continue;
                    Match.Hit h = new Match.Hit();
                    h.title = r.optString("title");
                    h.artist = who;
                    h.first = first;
                    h.ms = r.optLong("length");
                    h.album = e.optString("title");
                    h.group = g.optString("id");
                    h.date = e.optString("date");
                    String type = g.optString("primary-type");
                    JSONArray more = g.optJSONArray("secondary-types");
                    h.rank = (type.equals("Album") ? 0 : type.equals("EP") ? 1 : type.equals("Single") ? 2 : 3) + (e.optString("status", "Official").equals("Official") ? 0 : 5)
                        + (more != null && more.length() > 0 ? 6 : 0) + (credit(e.optJSONArray("artist-credit"), true).equals("Various Artists") ? 6 : 0);
                    JSONArray media = e.optJSONArray("media");
                    JSONArray track = media == null || media.length() == 0 ? null : media.getJSONObject(0).optJSONArray("track");
                    if (track != null && track.length() > 0) {
                        String n = track.getJSONObject(0).optString("number");
                        h.number = n.matches("\\d{1,3}") ? Integer.parseInt(n) : media.getJSONObject(0).optInt("track-offset", -1) + 1; // "A2" on a record
                    }
                    out.add(h);
                }
            }
        } catch (JSONException e) { Log.w("Octave", "Not what MusicBrainz sends", e); } // then this song stays as it is
        return out;
    }

    /** "One feat. Two", or only "One". */
    private static String credit(JSONArray a, boolean all) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; a != null && i < (all ? a.length() : 1); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            JSONObject who = o.optJSONObject("artist");
            String name = o.optString("name");
            b.append(name.isEmpty() && who != null ? who.optString("name") : name);
            if (all) b.append(o.optString("joinphrase"));
        }
        return b.toString();
    }

    // ---------- Artwork ----------

    /** How often in a row the archive didn't answer. Its pictures lie at the Internet Archive, which is down now and then. */
    private int silent;

    /** The front of an album as a file, asked for once; null when there is none. A picture that doesn't come never ends the search. */
    private File cover(Match.Song s, Match.Hit h) {
        if (covers.containsKey(h.group)) return covers.get(h.group);
        File f = null;
        boolean answered = false;
        if (h.group.matches("[0-9a-f-]{36}")) for (int i = 0; i < 2 && !answered && silent < 6 && !stop; i++) {
            if (i > 0) pause(gap);
            try {
                Answer a = net.get("https://coverartarchive.org/release-group/" + h.group + "/front-500", agent);
                answered = a.code == 200 || a.code == 404 || a.code == 400;
                if (a.code == 200) f = save(h.group, a.body);
            } catch (IOException e) { Log.w("Octave", "No answer about a cover", e); }
            silent = answered ? 0 : silent + 1;
        }
        if (f == null && !stop) f = shop(s, h);
        if (!stop && (answered || f != null)) covers.put(h.group, f);
        return f;
    }

    private File save(String name, byte[] b) throws IOException {
        if (b.length <= 100 || !(b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 || b[0] == (byte) 0x89 && b[1] == 'P')) return null;
        pictures.mkdirs();
        File f = new File(pictures, name);
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(b); } finally { o.close(); }
        return f;
    }

    /** The same from Deezer, which needs no account for this. h: what MusicBrainz says it is, or null when it isn't sure. */
    private File shop(Match.Song s, Match.Hit h) {
        String who = s.artist != null ? Match.alone(s.artist) : h == null ? null : h.first, album = h != null && !h.album.isEmpty() ? h.album : s.album;
        if (who == null || stop) return null;
        String name = "d" + Integer.toHexString((Match.letters(who) + "|" + (album == null ? "|" + Match.letters(s.title) : Match.letters(album))).hashCode());
        if (covers.containsKey(name)) return covers.get(name);
        String q = "artist:" + plain(who) + (album == null ? " track:" + plain(Match.alone(s.title)) : " album:" + plain(Match.edition(album)));
        for (int i = 0; i < 2 && !stop; i++) {
            if (i > 0) pause(gap * 4);
            try {
                Answer a = net.get("https://api.deezer.com/search?limit=50&q=" + URLEncoder.encode(q, "UTF-8"), agent);
                JSONObject o = a.code == 200 ? new JSONObject(new String(a.body, "UTF-8")) : new JSONObject();
                JSONArray all = o.optJSONArray("data");
                if (all == null) continue; // it has too much to do just now
                String url = Match.cover(who, album, s.title, s.ms, shelf(all));
                File f = null;
                if (url != null) { Answer p = net.get(url, agent); if (p.code != 200) continue; f = save(name, p.body); }
                covers.put(name, f);
                return f;
            } catch (IOException e) { Log.w("Octave", "No answer about a cover", e); }
            catch (JSONException e) { Log.w("Octave", "Not what Deezer sends", e); }
        }
        return null;
    }
    private static String plain(String s) { return "\"" + s.replace('"', ' ') + "\""; }

    static List<Match.Sleeve> shelf(JSONArray all) {
        List<Match.Sleeve> out = new ArrayList<Match.Sleeve>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject t = all.optJSONObject(i), a = t == null ? null : t.optJSONObject("album"), w = t == null ? null : t.optJSONObject("artist");
            if (a == null || w == null) continue;
            Match.Sleeve v = new Match.Sleeve();
            v.title = t.optString("title");
            v.ms = t.optLong("duration") * 1000;
            v.artist = w.optString("name");
            v.album = a.optString("title");
            v.url = a.optString("cover_big");
            if (v.url.startsWith("https://") && !v.url.contains("/cover//")) out.add(v); // two strokes: Deezer has no picture either
        }
        return out;
    }

    /** Tests bring their own. */
    static Net net = new Net() { @Override public Answer get(String url, String agent) throws IOException {
        for (int hops = 0; hops < 6; hops++) { // the Cover Art Archive sends on to the Internet Archive
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            try {
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setInstanceFollowRedirects(false);
                h.setRequestProperty("User-Agent", agent);
                int code = h.getResponseCode();
                String on = h.getHeaderField("Location");
                if (code >= 300 && code < 400 && on != null) { url = new URL(new URL(url), on).toString().replaceFirst("^http:", "https:"); continue; }
                if (code != 200) return new Answer(code, new byte[0]);
                InputStream in = h.getInputStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n = in.read(b); n >= 0; n = in.read(b)) { out.write(b, 0, n); if (out.size() > 8 << 20) return new Answer(413, new byte[0]); }
                return new Answer(200, out.toByteArray());
            } finally { h.disconnect(); }
        }
        return new Answer(310, new byte[0]);
    } };
}
