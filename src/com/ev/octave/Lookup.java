package com.ev.octave;

import android.content.Context;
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
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds artwork and details online, only after a tap on Start in {@link OptimizePage}. {@link Verses} is the other part that uses the internet. It
 * asks MusicBrainz by title, artist and album, at most once a second as MusicBrainz wants it and so for several songs with
 * each question, and meanwhile the Cover Art Archive for the fronts of the albums. Where that has none or doesn't answer,
 * it asks Deezer for the same album. Nothing else is sent. {@link Match} decides, {@link FileJob#optimize} writes.
 */
final class Lookup extends Search {
    /** What would go into one song. values: numbered as in {@link Tags}, null leaves what is there. */
    static final class Found {
        final Track t;
        final Match.Song was;
        final String[] values;
        final File art;
        /** What is done for the song once this is saved or turned down, as in {@link Checked}. */
        final int parts;
        Found(Track t, Match.Song was, String[] values, File art, int parts) { this.t = t; this.was = was; this.values = values; this.art = art; this.parts = parts; }
        boolean details() { for (String v : values) if (v != null) return true; return false; }
        boolean any() { return art != null || details(); }
    }

    /** A song that could be one of several. */
    static final class Unsure {
        final Track t;
        final Match.Song was;
        final List<Match.Hit> guesses;
        final List<File> covers;
        /** Whether it is about the details too, and what is done for the song once it is answered. */
        final boolean details;
        final int parts;
        /** -1: none of them. */
        int pick = -1;
        Unsure(Track t, Match.Song was, List<Match.Hit> guesses, List<File> covers, boolean details, int parts) { this.t = t; this.was = was; this.guesses = guesses; this.covers = covers; this.details = details; this.parts = parts; }
        Found picked() { return pick < 0 ? null : new Found(t, was, details ? Match.values(was, guesses.get(pick), true) : new String[Tags.FIELDS], was.art ? null : covers.get(pick), parts); }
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
    private final Map<String, File> covers = Collections.synchronizedMap(new HashMap<String, File>());
    private final File pictures;

    /** What it is for. */
    private final boolean art, details;
    /** Also what is done already. */
    private boolean again;

    private Lookup(Context c, boolean art, boolean details) { super(c, "find"); this.art = art; this.details = details; agent = agent(c); pictures = new File(this.c.getNoBackupFilesDir(), "found"); }

    static Lookup start(Context c, List<Track> songs, boolean art, boolean details, boolean again, Listener l) {
        Lookup n = new Lookup(c, art, details);
        n.again = again;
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
    @Override String service() { return "MusicBrainz"; }
    @Override int found() { return sure.size() + unsure.size(); }
    @Override String busy() { return "MusicBrainz is busy. Try again in a little while."; }

    /** Songs can have been moved or deleted since. */
    void renew(Library l) {
        for (int i = sure.size() - 1; i >= 0; i--) { Found f = sure.get(i); Track t = l.find(f.t.key); if (t == null) sure.remove(i); else if (t != f.t) sure.set(i, new Found(t, f.was, f.values, f.art, f.parts)); }
        for (int i = unsure.size() - 1; i >= 0; i--) { Unsure u = unsure.get(i); Track t = l.find(u.t.key); if (t == null) unsure.remove(i); else if (t != u.t) { Unsure n = new Unsure(t, u.was, u.guesses, u.covers, u.details, u.parts); n.pick = u.pick; unsure.set(i, n); } }
    }

    // ---------- Written down ----------

    private static String line(Track t, Found f, Unsure u) {
        try {
            JSONObject o = new JSONObject().put("song", t.key).put("was", write(f != null ? f.was : u.was)).put("parts", f != null ? f.parts : u.parts);
            if (f != null) {
                if (f.art != null) o.put("art", f.art.getName());
                JSONArray v = new JSONArray();
                for (String s : f.values) v.put(s == null ? JSONObject.NULL : s);
                return o.put("values", v).toString();
            }
            JSONArray g = new JSONArray();
            for (int i = 0; i < u.guesses.size(); i++) g.put(put(write(u.guesses.get(i)), "art", u.covers.get(i) == null ? null : u.covers.get(i).getName()));
            return o.put("guesses", g).put("details", u.details).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    private static final String[] SONG = {"title", "tag", "artist", "album", "year", "number", "hint"}, HIT = {"title", "artist", "first", "album", "group", "date"};
    private static JSONObject write(Match.Song s) throws JSONException {
        String[] v = {s.title, s.tag, s.artist, s.album, s.year, s.number, s.hint};
        JSONObject o = new JSONObject().put("ms", s.ms).put("art", s.art).put("unsigned", s.unsigned).put("group", s.group);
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
        s.group = o.optBoolean("group");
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
        int parts = o.optInt("parts", (art ? Checked.ART : 0) | (details ? Checked.DETAILS : 0)); // 0.19.3 didn't write it down
        if (v != null) {
            String[] values = new String[Tags.FIELDS];
            for (int i = 0; i < values.length && i < v.length(); i++) values[i] = v.isNull(i) ? null : v.getString(i);
            Found f = new Found(t, was, values, picture(o), parts);
            if (f.any()) sure.add(f);
        } else if (g != null) {
            List<Match.Hit> hits = new ArrayList<Match.Hit>();
            List<File> art = new ArrayList<File>();
            for (int i = 0; i < g.length(); i++) { hits.add(hit(g.getJSONObject(i))); art.add(picture(g.getJSONObject(i))); }
            unsure.add(new Unsure(t, was, hits, art, o.optBoolean("details", details), parts));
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

    private static final class Job {
        Track t;
        Match.Song s;
        /** What is still to be done, as in {@link Checked}, and the file it is about. */
        int parts;
        String stamp;
        /** dark: nobody answered about its cover; odd: what came back made no sense. Then it isn't done. */
        boolean lacks, seen, dark, odd;
        boolean details() { return (parts & Checked.DETAILS) != 0; }
        int done(boolean art) { return odd ? 0 : dark && !art ? parts & ~Checked.ART : parts; }
        final List<Match.Hit> hits = new ArrayList<Match.Hit>();
    }

    @Override void search() throws IOException {
        Map<Long, String> paths = paths(c);
        Checked checked = Checked.get(c);
        Map<String, String> has = new HashMap<String, String>(), broken = new HashMap<String, String>();
        Map<String, Folder> folders = new HashMap<String, Folder>();
        for (Track t : songs) { Folder d = folders.get(t.folder); if (d == null) folders.put(t.folder, d = new Folder()); d.albums.add(t.albumId); d.artists.add(Match.letters(Match.alone(t.artist))); }
        List<Job> jobs = new ArrayList<Job>();
        for (Track t : songs) {
            if (stop) break;
            String p = paths.get(t.id);
            if (p == null || !Tags.can(t.type)) continue;
            Job j = new Job();
            j.t = t;
            j.stamp = Checked.stamp(new File(p));
            int was = checked.parts(t.key, j.stamp);
            j.parts = ((art ? Checked.ART : 0) | (details ? Checked.DETAILS : 0)) & (again ? -1 : ~was);
            if (j.parts == 0) continue;
            j.s = song(t, new File(p), folders.get(t.folder).album());
            if (j.s == null) { broken.put(t.key, j.stamp); continue; }
            if ((j.parts & Checked.ART) == 0) j.s.art = true; // it is not about that now
            else if (j.s.art) has.put(t.key, j.stamp);
            if (!j.details() && j.s.art) continue;
            j.lacks = j.s.lacks();
            j.seen = was != 0;
            jobs.add(j);
        }
        checked.mark(has, Checked.ART);
        checked.mark(broken, Checked.ART | Checked.DETAILS); // as long as the file is the same it can't be read
        if (stop) return;
        // first the songs without artwork, then those that lack something else, and what was never looked up before what was, so stopping early costs the least
        Collections.sort(jobs, new Comparator<Job>() { @Override public int compare(Job a, Job b) {
            int x = Boolean.compare(a.seen, b.seen);
            if (x == 0) x = Boolean.compare(a.s.art, b.s.art);
            return x != 0 ? x : Boolean.compare(b.lacks, a.lacks);
        } });
        report(0, songs.size() - jobs.size(), null, null, false);
        try {
            jobs = sleeves(jobs);
            all(jobs);
        } catch (IOException e) { lost = true; throw e; }
        finally { settle(); }
    }

    /** A picture that lies in a folder belongs to its songs only when they are all from one album. */
    private static final class Folder {
        final java.util.Set<Long> albums = new java.util.HashSet<Long>();
        final java.util.Set<String> artists = new java.util.HashSet<String>();
        boolean album() { return albums.size() == 1 && artists.size() <= 3; }
    }

    // ---------- Covers, several at a time ----------

    private static final int AT_ONCE = 6, WAITING = 24;
    private final ExecutorService hands = Executors.newFixedThreadPool(AT_ONCE);
    /** Songs whose covers are still to come. Not too many, or stopping would lose what was found for them. */
    private final java.util.concurrent.Semaphore room = new java.util.concurrent.Semaphore(WAITING);
    /** The connection didn't come back. */
    private volatile boolean lost;

    private void soon(final Runnable r) {
        room.acquireUninterruptibly();
        hands.execute(new Runnable() { @Override public void run() {
            try { if (!stop) r.run(); } catch (RuntimeException e) { Log.w("Octave", "Left one song out", e); } finally { room.release(); }
        } });
    }
    /** Until every cover came. */
    private void settle() { room.acquireUninterruptibly(WAITING); room.release(WAITING); hands.shutdown(); }

    /** Where only artwork is wanted: Deezer knows most albums and answers at once. Gives back the other songs, and those that it doesn't have. */
    private List<Job> sleeves(List<Job> jobs) {
        final Set<Job> rest = Collections.synchronizedSet(new java.util.HashSet<Job>());
        for (final Job j : jobs) {
            if (stop) break;
            if (j.details() || j.s.artist == null || j.s.album == null) { rest.add(j); continue; }
            soon(new Runnable() { @Override public void run() {
                File f = !reached && away > 3 ? null : shop(j, null);
                if (f == null) rest.add(j); else report(j, new Found(j.t, j.s, new String[Tags.FIELDS], f, j.parts), null, false);
            } });
        }
        room.acquireUninterruptibly(WAITING);
        room.release(WAITING);
        List<Job> out = new ArrayList<Job>();
        for (Job j : jobs) if (rest.contains(j)) out.add(j);
        return out;
    }

    /** MusicBrainz has said what it knows about this song. */
    private void known(final Job j, final Match.Result r) {
        soon(new Runnable() { @Override public void run() {
            Found f = null;
            Unsure u = null;
            String[] nothing = new String[Tags.FIELDS];
            j.dark = false;
            if (r.sure != null) { File art = j.s.art ? null : cover(j, r.sure); f = new Found(j.t, j.s, j.details() ? Match.values(j.s, r.sure, false) : nothing, art, j.done(art != null)); }
            else {
                File art = j.s.art ? null : shop(j, null); // MusicBrainz isn't sure, but the album itself may be on Deezer
                if (art != null) f = new Found(j.t, j.s, nothing, art, j.done(true));
                else if (!r.guesses.isEmpty()) {
                    List<File> pictures = new ArrayList<File>();
                    for (Match.Hit h : r.guesses) pictures.add(cover(j, h));
                    boolean any = j.details();
                    for (File p : pictures) any |= p != null;
                    if (any) u = new Unsure(j.t, j.s, r.guesses, pictures, j.details(), j.done(false));
                }
            }
            if (f != null && !f.any()) f = null;
            report(j, f, u, !j.s.art && u == null && (f == null || f.art == null));
        } });
    }

    private void report(Job j, Found f, Unsure u, boolean none) {
        if (stop) return;
        if (f == null && u == null) Checked.get(c).mark(j.t.key, j.stamp, j.done(false)); // what was found is done when it is saved or turned down
        report(1, 0, f, u, none);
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
            s.group = Tags.several(f, Tags.ARTIST);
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

    /** The questions for a song, one after the other until it is found: with its album, without it, and with room for slips. */
    private static final int ALBUM = 0, ALONE = 1, SLIPS = 2, TITLE = 3;
    /** How many songs go into one question, how much comes back at most, and how long a question may get. */
    private static final int MOST = 16, PAGE = 100, LONGEST = 4000;

    /**
     * Several songs with one question, because only one a second is allowed. An answer counts for a song only when all of it
     * came back, or when it settles the song anyway, so each one is judged by at least as much as if it had been asked alone.
     */
    private void all(List<Job> jobs) throws IOException {
        final List<java.util.ArrayDeque<Job>> lines = new ArrayList<java.util.ArrayDeque<Job>>();
        for (int i = 0; i < 4; i++) lines.add(new java.util.ArrayDeque<Job>());
        for (Job j : jobs) lines.get(j.s.artist == null ? TITLE : j.s.album != null ? ALBUM : ALONE).add(j); // a well-known song is there hundreds of times, so its album comes along
        final float[] each = {5, 30, 40, PAGE}; // how much comes back for one song, learned on the way
        while (!stop) {
            int k = -1;
            for (int i = SLIPS; i >= 0 && k < 0; i--) if (lines.get(i).size() >= fit(each[i])) k = i;
            for (int i = 0; i < 4 && k < 0; i++) if (!lines.get(i).isEmpty()) k = i;
            if (k < 0) return;
            final int kind = k;
            final java.util.ArrayDeque<Job> line = lines.get(k);
            final List<Job> some = new ArrayList<Job>();
            final StringBuilder q = new StringBuilder();
            for (int n = fit(each[k]); some.size() < n && !line.isEmpty(); ) {
                String one = query(line.peek().s, kind);
                if (!some.isEmpty() && URLEncoder.encode(q + one, "UTF-8").length() > LONGEST) break;
                some.add(line.poll());
                q.append(q.length() > 0 ? " OR " : "").append(one);
            }
            final List<Match.Hit> hits = new ArrayList<Match.Hit>();
            patiently(new Step() { @Override public void run() throws IOException { hits.clear(); hits.addAll(find(some.size() == 1 ? q.substring(1, q.length() - 1) : q.toString(), some.size() > 1)); } });
            if (stop) return;
            each[k] = (each[k] + Math.min(PAGE, (float) counted / some.size())) / 2;
            boolean whole = counted <= PAGE || some.size() == 1;
            for (int i = some.size() - 1; i >= 0; i--) {
                Job j = some.get(i);
                j.odd |= odd && some.size() == 1;
                List<Match.Hit> its = new ArrayList<Match.Hit>(j.hits);
                for (Match.Hit h : hits) if (some.size() == 1 || kind == SLIPS || Match.within(Match.song(j.s.title), h.title)) its.add(h);
                Match.Result r = Match.choose(j.s, its);
                if (!whole && (r.sure == null || j.s.album == null)) { line.addFirst(j); continue; } // again, with fewer others
                if (r.sure != null || kind == SLIPS || kind == TITLE) { known(j, r); continue; }
                j.hits.clear();
                j.hits.addAll(its);
                boolean there = words(Match.song(j.s.title)).isEmpty() || words(Match.alone(j.s.artist)).isEmpty();
                for (Match.Hit h : its) there |= Match.like(Match.song(j.s.title), Match.song(h.title)) >= 0.85f;
                if (kind == ALBUM) lines.get(ALONE).add(j); else if (there) known(j, r); else lines.get(SLIPS).add(j); // maybe a name is not spelled quite right
            }
            if (!whole) each[k] = Math.max(each[k], PAGE * 1.4f / some.size()); // half as many at most
        }
    }
    private static int fit(float each) { return Math.max(1, Math.min(MOST, (int) (PAGE * 0.7f / Math.max(1, each)))); }

    private static String query(Match.Song s, int kind) {
        String title = Match.song(s.title);
        if (kind == TITLE) return "(recording:" + phrase(title) + about(s.ms, 5000) + ")";
        String who = Match.alone(s.artist);
        if (kind == SLIPS) return "(recording:(" + words(title) + ") AND artist:(" + words(who) + "))";
        return "(recording:" + phrase(title) + " AND artist:" + phrase(who) + (kind == ALBUM ? " AND release:" + phrase(Match.edition(s.album)) : "") + about(s.ms, 10000) + ")";
    }

    /** Only recordings that are about as long: a well-known song is there hundreds of times, and the album it came from would be far down. */
    private static String about(long ms, long more) { return ms <= 0 ? "" : " AND dur:[" + Math.max(0, ms - more) + " TO " + (ms + more) + "]"; }

    /** How much there was for the last question; more than came back when it was too much. */
    private int counted;
    /** The last answer was not in the shape of MusicBrainz, as from a hotel's sign-in page. */
    private boolean odd;

    private static String phrase(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    private static String words(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty() && !w.equals("and")) b.append(b.length() > 0 ? " AND " : "").append(w).append(w.length() > 3 ? "~" : "");
        return b.toString();
    }

    /** several: when it is too much for MusicBrainz, it can be asked in smaller parts. */
    private List<Match.Hit> find(String query, boolean several) throws IOException {
        for (int i = 0; ; i++) {
            long wait = asked + gap - SystemClock.elapsedRealtime();
            if (asked > 0 && wait > 0) pause(Math.min(wait, gap));
            asked = SystemClock.elapsedRealtime();
            if (stop) return new ArrayList<Match.Hit>();
            counted = 0;
            odd = false;
            Answer a;
            try { a = net.get("https://musicbrainz.org/ws/2/recording?fmt=json&limit=" + PAGE + "&query=" + URLEncoder.encode(query, "UTF-8"), agent); }
            catch (java.net.SocketTimeoutException e) {
                if (!several || !reached) throw e;
                if (i == 0) continue; // the same once more: it is mostly there by then, and smaller questions don't come back sooner from one that is busy
                a = new Answer(413, new byte[0]);
            }
            reached = true;
            if (a.code == 200) {
                String json = new String(a.body, "UTF-8");
                java.util.regex.Matcher m = COUNT.matcher(json.length() > 300 ? json.substring(0, 300) : json);
                odd = !m.find();
                counted = odd ? PAGE + 1 : Integer.parseInt(m.group(1)); // then nothing is taken for complete
                return read(json);
            }
            if (a.code == 400 || a.code == 413 || a.code == 414) { counted = several ? PAGE + 1 : 0; return new ArrayList<Match.Hit>(); } // a title it can't make sense of
            if (i == 15) throw new Busy(); // it refuses more than half when all its visitors together are too many, and takes the same a second later; waiting longer doesn't help
        }
    }

    private static final java.util.regex.Pattern COUNT = java.util.regex.Pattern.compile("\"count\"\\s*:\\s*(\\d{1,8})");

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
                    h.since = r.optString("first-release-date");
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
    private volatile int silent;
    private final Map<String, Object> locks = new java.util.concurrent.ConcurrentHashMap<String, Object>();
    /** Songs of one album come at the same time, and one of them asks for all. */
    private Object lock(String name) {
        synchronized (locks) { Object o = locks.get(name); if (o == null) locks.put(name, o = new Object()); return o; }
    }

    /** The front of an album as a file, asked for once; null when there is none. A picture that doesn't come never ends the search. */
    private File cover(Job j, Match.Hit h) { synchronized (lock(h.group)) {
        if (covers.containsKey(h.group)) return covers.get(h.group);
        File f = null;
        boolean known = h.group.matches("[0-9a-f-]{36}"), answered = !known, was = j.dark;
        if (known) for (int i = 0; i < 2 && !answered && silent < 12 && !stop; i++) {
            if (i > 0) pause(gap);
            try {
                Answer a = net.get("https://coverartarchive.org/release-group/" + h.group + "/front-500", agent);
                answered = a.code == 200 || a.code == 404 || a.code == 400;
                if (a.code == 200) f = save(h.group, a.body);
            } catch (IOException e) { Log.w("Octave", "No answer about a cover", e); }
            silent = answered ? 0 : silent + 1;
        }
        j.dark = false;
        if (f == null && !stop) f = shop(j, h);
        if (!stop && (answered && !j.dark || f != null)) covers.put(h.group, f);
        j.dark = was || f == null && (j.dark || !answered);
        return f;
    } }

    private File save(String name, byte[] b) throws IOException {
        if (b.length <= 100 || !(b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 || b[0] == (byte) 0x89 && b[1] == 'P')) return null;
        pictures.mkdirs();
        File f = new File(pictures, name);
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(b); } finally { o.close(); }
        return f;
    }

    /** The same from Deezer, which needs no account for this. h: what MusicBrainz says it is, or null when it isn't sure. */
    private File shop(Job j, Match.Hit h) {
        Match.Song s = j.s;
        String who = s.artist != null ? Match.alone(s.artist) : h == null ? null : h.first, album = h != null && !h.album.isEmpty() ? h.album : s.album;
        if (who == null || stop) return null;
        String name = "d" + Integer.toHexString((Match.letters(who) + "|" + (album == null ? "|" + Match.letters(s.title) : Match.letters(album))).hashCode());
        synchronized (lock(name)) {
            if (covers.containsKey(name)) return covers.get(name);
            String q = "artist:" + plain(who) + (album == null ? " track:" + plain(Match.alone(s.title)) : " album:" + plain(Match.edition(album)));
            for (int i = 0, gone = 0; i < 2 && away < 12 && !stop; i++) {
                if (i > 0) pause(gap * 4);
                try {
                    turn();
                    Answer a = net.get("https://api.deezer.com/search?limit=50&q=" + URLEncoder.encode(q, "UTF-8"), agent);
                    reached = true;
                    away = 0;
                    JSONObject o = a.code == 200 ? new JSONObject(new String(a.body, "UTF-8")) : new JSONObject();
                    JSONArray all = o.optJSONArray("data");
                    if (all == null) continue; // it has too much to do just now
                    String url = Match.cover(who, album, s.title, s.ms, shelf(all));
                    File f = null;
                    if (url != null) { Answer p = net.get(url, agent); if (p.code != 200) continue; f = save(name, p.body); }
                    covers.put(name, f);
                    return f;
                } catch (IOException e) {
                    Log.w("Octave", "No answer about a cover", e);
                    away++;
                    if (!reached) break; // no connection at all
                    boolean waited = false;
                    while (cut && !lost && !stop) { pause(250); waited = true; } // nobody answers just now
                    if (waited && gone++ < 5) { silent = away = 0; i--; }
                } catch (JSONException e) { Log.w("Octave", "Not what Deezer sends", e); }
            }
            j.dark = true;
            return null;
        }
    }

    /** How often in a row Deezer didn't answer. */
    private volatile int away;
    private static long deezer;
    /** Deezer allows fifty questions in five seconds. */
    private void turn() {
        long wait;
        synchronized (Lookup.class) {
            long now = SystemClock.elapsedRealtime(), at = deezer > now + 5000 ? now : Math.max(now, deezer + Math.min(gap, 110)); // never more than a few are waiting, so more than that is a clock that was set back
            deezer = at;
            wait = at - now;
        }
        if (wait > 0) pause(wait);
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
            // never disconnected: the next question to the same service then goes out at once, without greeting it again
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(url.contains("//lrclib.net/") || url.contains("//musicbrainz.org/") ? 30000 : 15000);
            h.setInstanceFollowRedirects(false);
            h.setRequestProperty("User-Agent", agent);
            int code = h.getResponseCode();
            String on = h.getHeaderField("Location");
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) try {
                byte[] b = new byte[16384];
                for (int n = in.read(b); n >= 0; n = in.read(b)) { out.write(b, 0, n); if (out.size() > 8 << 20) return new Answer(413, new byte[0]); }
            } finally { in.close(); }
            if (code >= 300 && code < 400 && on != null) { url = new URL(new URL(url), on).toString().replaceFirst("^http:", "https:"); continue; }
            return new Answer(code, code == 200 ? out.toByteArray() : new byte[0]);
        }
        return new Answer(310, new byte[0]);
    } };
}
