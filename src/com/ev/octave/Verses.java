package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds missing lyrics at LRCLIB, with times where it has them. For the playing song when Lyrics is opened and the song
 * has none, as Everett picked it, and for many songs after a tap on Search. It sends title, artist, album and length,
 * and nothing else. {@link Match#words} decides whether they belong to the song, {@link FileJob#words} saves them.
 */
final class Verses {
    /** What would be saved for one song. */
    static final class Found {
        final Track t;
        final String text, first;
        /** plain: the song has words without times now, which these take the place of. */
        final boolean timed, plain;
        Found(Track t, String text, String first, boolean timed, boolean plain) { this.t = t; this.text = text; this.first = first; this.timed = timed; this.plain = plain; }
    }

    interface Listener { void lookedUp(); }
    /** found: null when there are none; trouble: why it could not look, otherwise null. */
    interface Answer { void answer(Found found, String trouble); }

    /** Between two songs, in milliseconds, to go easy on a free service. */
    static long gap = 250;
    private static final long AGAIN_MS = 30L * 24 * 3600 * 1000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(), ONE = Executors.newSingleThreadExecutor();

    // Everything here is read and changed on the main thread only.
    final List<Found> found = new ArrayList<Found>();
    /** total: songs without lyrics, or -1 until they are counted. */
    int done, total = -1;
    boolean running = true;
    String trouble;

    private final Context c;
    private final Listener listener;
    private volatile boolean stop;

    Verses(Context c, List<Track> songs, Listener l) {
        this.c = c.getApplicationContext();
        listener = l;
        final List<Track> all = new ArrayList<Track>(songs);
        WORK.execute(new Runnable() { @Override public void run() {
            String t = null;
            try { search(all); } catch (IOException e) { t = why(e); } catch (RuntimeException e) { Log.w("Octave", "Search ended", e); t = "The search ended early."; }
            final String why = stop ? null : t;
            MAIN.post(new Runnable() { @Override public void run() { trouble = why; running = false; if (!stop) listener.lookedUp(); } });
        } });
    }

    /** What was found so far stays. */
    void stop() { stop = true; running = false; }

    private static final class Busy extends IOException { Busy() { super("busy"); } }
    private static String why(IOException e) { Log.w("Octave", "Search ended", e); return e instanceof Busy ? "LRCLIB is busy. Try again in a little while." : "No connection. Try again when you are online."; }

    // ---------- What was not found before ----------

    private static SharedPreferences none(Context c) { return c.getSharedPreferences("nowords", Context.MODE_PRIVATE); }
    /** Whether to look by itself. Not again for a month after nothing was found, or after what was found was turned down. */
    static boolean worth(Context c, Track t) { return Math.abs(System.currentTimeMillis() - none(c).getLong(t.key, 0)) > AGAIN_MS; }
    static void without(Context c, Track t) { none(c).edit().putLong(t.key, System.currentTimeMillis()).apply(); }

    // ---------- One song ----------

    /** Main thread, and so is the answer. */
    static void one(Context any, final Track t, final Answer then) {
        final Context c = any.getApplicationContext();
        ONE.execute(new Runnable() { @Override public void run() {
            Found f = null;
            String s = null;
            try { f = ask(t, false, Lookup.agent(c)); } catch (IOException e) { s = why(e); } catch (RuntimeException e) { Log.w("Octave", "Search ended", e); s = "Something went wrong."; }
            final Found found = f;
            final String trouble = s;
            MAIN.post(new Runnable() { @Override public void run() {
                if (found == null && trouble == null) without(c, t);
                then.answer(found, trouble);
            } });
        } });
    }

    // ---------- Many songs ----------

    private void search(List<Track> songs) throws IOException {
        Map<Long, String> paths = Lookup.paths(c);
        final List<Track> want = new ArrayList<Track>();
        final List<Long> plain = new ArrayList<Long>();
        for (Track t : songs) {
            if (stop) return;
            String p = paths.get(t.id);
            if (p == null || who(t) == null) continue;
            Lyrics l = Lyrics.of(new File(p));
            if (l != null && l.timed) continue;
            if (l != null) plain.add(t.id);
            want.add(t);
        }
        final java.util.Set<Long> had = new java.util.HashSet<Long>(plain);
        final Map<String, ?> none = none(c).getAll();
        // those that were not found last time come last, and so do those that have some words already
        Collections.sort(want, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return rank(a) - rank(b); } private int rank(Track t) { return (none.containsKey(t.key) ? 2 : 0) + (had.contains(t.id) ? 1 : 0); } });
        MAIN.post(new Runnable() { @Override public void run() { if (!stop) { total = want.size(); listener.lookedUp(); } } });
        String agent = Lookup.agent(c);
        for (final Track t : want) {
            if (stop) return;
            long began = SystemClock.elapsedRealtime();
            final Found f = ask(t, had.contains(t.id), agent);
            if (stop) return;
            if (f == null) without(c, t);
            MAIN.post(new Runnable() { @Override public void run() {
                if (stop) return;
                done++;
                if (f != null) found.add(f);
                listener.lookedUp();
            } });
            pause(gap - (SystemClock.elapsedRealtime() - began));
        }
    }

    /** Who the song is by; null when neither the song nor the name of its file says. */
    private static String who(Track t) { return t.artist.equals(Track.NO_ARTIST) ? Names.name(t)[1] : t.artist; }

    /** plain: the song has words already, so only timed ones are of use. */
    private static Found ask(Track t, boolean plain, String agent) throws IOException {
        String title = Names.name(t)[0], who = who(t), album = t.album.equals("Unknown album") ? null : t.album;
        if (who == null) return null;
        String song = "?track_name=" + code(title) + "&artist_name=" + code(who);
        List<Match.Verse> all = new ArrayList<Match.Verse>();
        if (t.durationMs > 0) all.addAll(get("get" + song + (album == null ? "" : "&album_name=" + code(album)) + "&duration=" + Math.round(t.durationMs / 1000f), agent));
        String[] w = Match.words(title, who, album, t.durationMs, all);
        if (w == null || w[1] == null) { // not under this very name, or without times; another entry may have them
            all.addAll(get("search" + song, agent));
            w = Match.words(title, who, album, t.durationMs, all);
        }
        Lyrics l = w == null ? null : Lyrics.of(w[0]);
        return l == null || plain && !l.timed ? null : new Found(t, w[0], l.first(), l.timed, plain);
    }

    private static String code(String s) throws IOException { return URLEncoder.encode(s, "UTF-8"); }

    private static List<Match.Verse> get(String what, String agent) throws IOException {
        for (int i = 0; ; i++) {
            Lookup.Answer a = Lookup.net.get("https://lrclib.net/api/" + what, agent);
            if (a.code == 200) return read(new String(a.body, "UTF-8"));
            if (a.code == 404 || a.code == 400) return new ArrayList<Match.Verse>();
            if (i == 2) throw new Busy();
            pause(gap * 8 << i);
        }
    }

    private static void pause(long ms) { if (ms > 0) try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    /** One entry, or a list of them. */
    static List<Match.Verse> read(String json) throws IOException {
        List<Match.Verse> out = new ArrayList<Match.Verse>();
        try {
            JSONArray all = json.trim().startsWith("[") ? new JSONArray(json) : new JSONArray().put(new JSONObject(json));
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                Match.Verse v = new Match.Verse();
                v.title = text(o, "trackName", "");
                v.artist = text(o, "artistName", "");
                v.album = text(o, "albumName", "");
                v.ms = Math.round(o.optDouble("duration", 0) * 1000);
                v.timed = text(o, "syncedLyrics", null);
                v.plain = text(o, "plainLyrics", null);
                out.add(v);
            }
        } catch (JSONException e) { throw new IOException("not what LRCLIB sends", e); }
        return out;
    }
    private static String text(JSONObject o, String name, String none) {
        String s = o.isNull(name) ? "" : o.optString(name).replace("\r\n", "\n").replace("\0", "").trim();
        return s.isEmpty() ? none : s;
    }
}
