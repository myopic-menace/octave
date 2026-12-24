package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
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
 * Finds artwork and details online, only after a tap on Search. {@link Verses} is the other part that uses the internet. It
 * asks MusicBrainz for each song by title and artist, at most once a second as MusicBrainz wants it, and the Cover Art
 * Archive for the front of the album. Nothing else is sent. {@link Match} decides, {@link FileJob#fill} writes.
 */
final class Lookup {
    /** What would go into one song. values: numbered as in {@link Tags}, null leaves what is there. */
    static final class Found {
        final Track t;
        final Match.Song was;
        final String[] values;
        final File art;
        Found(Track t, Match.Song was, String[] values, File art) { this.t = t; this.was = was; this.values = values; this.art = art; }
        boolean any() { if (art != null) return true; for (String v : values) if (v != null) return true; return false; }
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
        Found picked() { return pick < 0 ? null : new Found(t, was, Match.values(was, guesses.get(pick), true), was.art ? null : covers.get(pick)); }
    }

    interface Listener { void lookedUp(); }
    /** What came back: 200 with its content, another number without, or an IOException when there is no connection. */
    static final class Answer { final int code; final byte[] body; Answer(int code, byte[] body) { this.code = code; this.body = body; } }
    interface Net { Answer get(String url, String agent) throws IOException; }

    /** Between two questions to MusicBrainz, in milliseconds. */
    static long gap = 1100;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static long asked;

    // Everything here is read and changed on the main thread only.
    final List<Found> sure = new ArrayList<Found>();
    final List<Unsure> unsure = new ArrayList<Unsure>();
    int done, total;
    boolean running = true;
    /** Why it ended early; null when it didn't. */
    String trouble;

    private final Context c;
    private final Listener listener;
    private volatile boolean stop;
    private final String agent;
    private final Map<String, File> covers = new HashMap<String, File>();

    Lookup(Context c, List<Track> songs, Listener l) {
        this.c = c.getApplicationContext();
        listener = l;
        agent = agent(c);
        total = songs.size();
        final List<Track> all = new ArrayList<Track>(songs);
        WORK.execute(new Runnable() { @Override public void run() {
            String t = null;
            try { search(all); }
            catch (IOException e) { Log.w("Octave", "Search ended", e); t = e instanceof Busy ? "MusicBrainz is busy. Try again in a little while." : "No connection. Try again when you are online."; }
            catch (RuntimeException e) { Log.w("Octave", "Search ended", e); t = "The search ended early."; }
            final String why = stop ? null : t;
            MAIN.post(new Runnable() { @Override public void run() { trouble = why; running = false; if (!stop) listener.lookedUp(); } });
        } });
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

    /** What was found so far stays. */
    void stop() { stop = true; running = false; }

    private static final class Busy extends IOException { Busy() { super("busy"); } }

    // ---------- Song by song ----------

    private static final class Job { Track t; Match.Song s; boolean lacks, seen; }

    private void search(List<Track> songs) throws IOException {
        Map<Long, String> paths = paths(c);
        SharedPreferences seen = c.getSharedPreferences("looked", Context.MODE_PRIVATE);
        List<Job> jobs = new ArrayList<Job>();
        for (Track t : songs) {
            if (stop) return;
            String p = paths.get(t.id);
            Job j = new Job();
            j.t = t;
            j.s = p == null ? null : song(t, new File(p));
            if (j.s == null) continue;
            j.lacks = j.s.lacks();
            j.seen = seen.contains(t.key);
            jobs.add(j);
        }
        // first the songs that lack something, and what was never looked up before what was, so stopping early costs the least
        Collections.sort(jobs, new Comparator<Job>() { @Override public int compare(Job a, Job b) { int x = Boolean.compare(a.seen, b.seen); return x != 0 ? x : Boolean.compare(b.lacks, a.lacks); } });
        report(0, songs.size() - jobs.size(), null, null);
        for (Job j : jobs) {
            if (stop) return;
            Match.Result r = Match.choose(j.s, ask(j.s));
            Found f = null;
            Unsure u = null;
            if (r.sure != null) {
                f = new Found(j.t, j.s, Match.values(j.s, r.sure, false), j.s.art ? null : cover(r.sure.group));
                if (!f.any()) f = null;
            } else if (!r.guesses.isEmpty()) {
                List<File> pictures = new ArrayList<File>();
                for (Match.Hit h : r.guesses) pictures.add(cover(h.group));
                u = new Unsure(j.t, j.s, r.guesses, pictures);
            }
            seen.edit().putBoolean(j.t.key, true).apply();
            report(1, 0, f, u);
        }
    }

    private void report(final int more, final int fewer, final Found f, final Unsure u) {
        MAIN.post(new Runnable() { @Override public void run() {
            if (stop) return;
            done += more;
            total -= fewer;
            if (f != null) sure.add(f);
            if (u != null) unsure.add(u);
            listener.lookedUp();
        } });
    }

    /** What the file itself says. Android fills gaps in with names of folders and files, which are no use here. Null for files Octave can't write into. */
    private static Match.Song song(Track t, File f) {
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
            s.art = Tags.pictured(f) || FileJob.folderPicture(f) != Tags.KEEP;
            return s;
        } catch (IOException e) { return null; }
    }
    private static String text(String s) { return s == null || s.trim().isEmpty() || s.trim().equals("0") || s.trim().equalsIgnoreCase("<unknown>") ? null : s.trim(); }

    // ---------- MusicBrainz ----------

    private List<Match.Hit> ask(Match.Song s) throws IOException {
        String title = Match.alone(s.title), who = s.artist == null ? null : Match.alone(s.artist);
        List<Match.Hit> hits = find("recording:" + phrase(title) + (who == null ? "" : " AND artist:" + phrase(who)));
        if (who == null) return hits;
        for (Match.Hit h : hits) if (Match.like(title, Match.alone(h.title)) >= 0.85f) return hits;
        String t = words(title), a = words(who); // maybe a name is not spelled quite right
        return t.isEmpty() || a.isEmpty() ? hits : find("recording:(" + t + ") AND artist:(" + a + ")");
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
            if (a.code == 200) return read(new String(a.body, "UTF-8"));
            if (a.code == 400) return new ArrayList<Match.Hit>(); // a title it can't make sense of
            if (i == 3) throw new Busy();
            pause(gap * 3 << i);
        }
    }

    private void pause(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    static List<Match.Hit> read(String json) throws IOException {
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
        } catch (JSONException e) { throw new IOException("not what MusicBrainz sends", e); }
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

    // ---------- Cover Art Archive ----------

    /** The front of an album as a file, asked for once; null when there is none. */
    private File cover(String group) throws IOException {
        if (covers.containsKey(group)) return covers.get(group);
        File f = null;
        if (!stop && group.matches("[0-9a-f-]{36}")) {
            Answer a = net.get("https://coverartarchive.org/release-group/" + group + "/front-500", agent);
            boolean picture = a.code == 200 && a.body.length > 100 && (a.body[0] == (byte) 0xFF && a.body[1] == (byte) 0xD8 || a.body[0] == (byte) 0x89 && a.body[1] == 'P');
            if (picture) {
                File dir = new File(c.getCacheDir(), "found");
                dir.mkdirs();
                f = new File(dir, group);
                FileOutputStream o = new FileOutputStream(f);
                try { o.write(a.body); } finally { o.close(); }
            }
        }
        if (!stop) covers.put(group, f);
        return f;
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
