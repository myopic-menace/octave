package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds missing lyrics at LRCLIB, with times where it has them. For the playing song when Lyrics is opened and the song
 * has none, as Everett picked it, and for many songs after a tap on Search. It sends title, artist, album and length,
 * and nothing else. {@link Match#words} decides whether they belong to the song, {@link FileJob#words} saves them.
 */
final class Verses extends Search {
    /** What would be saved for one song. */
    static final class Found {
        final Track t;
        final String text, first;
        /** plain: the song has words without times now, which these take the place of. */
        final boolean timed, plain;
        Found(Track t, String text, String first, boolean timed, boolean plain) { this.t = t; this.text = text; this.first = first; this.timed = timed; this.plain = plain; }
    }

    /** found: null when there are none; trouble: why it could not look, otherwise null. */
    interface Answer { void answer(Found found, String trouble); }

    /** Between two songs, in milliseconds, to go easy on a free service. */
    static long gap = 250;
    /** So many songs at the same time; it asks for no more restraint than that. */
    private static final int AT_ONCE = 3;
    private static final long AGAIN_MS = 30L * 24 * 3600 * 1000;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(), ONE = Executors.newSingleThreadExecutor();

    // Read and changed on the main thread only.
    final List<Found> found = new ArrayList<Found>();
    private final List<Track> songs = new ArrayList<Track>();
    /** Also what is done already. */
    private boolean again;

    private Verses(Context c) { super(c, "verses"); }

    static Verses start(Context c, List<Track> songs, boolean again, Listener l) {
        Verses n = new Verses(c);
        n.again = again;
        n.songs.addAll(songs);
        n.listener = l;
        n.begin(WORK);
        return n;
    }

    /** What an earlier search wrote down; null when there is nothing. */
    static Verses last(Context c, Library l) { Verses n = new Verses(c); return n.remember(l) ? n : null; }

    /** Songs can have been moved or deleted since. */
    void renew(Library l) {
        for (int i = found.size() - 1; i >= 0; i--) {
            Found f = found.get(i);
            Track t = l.find(f.t.key);
            if (t == null) found.remove(i); else if (t != f.t) found.set(i, new Found(t, f.text, f.first, f.timed, f.plain));
        }
    }

    @Override String service() { return "LRCLIB"; }
    @Override void forget() { stop(); super.forget(); }
    @Override int found() { return found.size(); }
    @Override String busy() { return "LRCLIB is busy. Try again in a little while."; }
    @Override void read(JSONObject o, Library l) throws JSONException {
        Track t = l.find(o.getString("song"));
        if (t != null) found.add(new Found(t, o.getString("text"), o.getString("first"), o.getBoolean("timed"), o.getBoolean("plain")));
    }
    private static String line(Found f) {
        try { return new JSONObject().put("song", f.t.key).put("text", f.text).put("first", f.first).put("timed", f.timed).put("plain", f.plain).toString(); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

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

    @Override void search() throws IOException {
        Map<Long, String> paths = Lookup.paths(c);
        final List<Track> want = new ArrayList<Track>();
        final List<Long> plain = new ArrayList<Long>();
        final Checked checked = Checked.get(c);
        final Map<String, String> stamps = new java.util.HashMap<String, String>();
        Map<String, String> has = new java.util.HashMap<String, String>();
        for (Track t : songs) {
            if (stop) break;
            String p = paths.get(t.id);
            if (p == null || who(t) == null) continue;
            String stamp = Checked.stamp(new File(p));
            if (!again && (checked.parts(t.key, stamp) & Checked.WORDS) != 0) continue;
            Lyrics l = Lyrics.of(new File(p));
            if (l != null && l.timed) { has.put(t.key, stamp); continue; }
            if (l != null) plain.add(t.id);
            stamps.put(t.key, stamp);
            want.add(t);
        }
        checked.mark(has, Checked.WORDS);
        if (stop) return;
        final java.util.Set<Long> had = new java.util.HashSet<Long>(plain);
        final Map<String, ?> none = none(c).getAll();
        // those that were not found last time come last, and so do those that have some words already
        Collections.sort(want, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return rank(a) - rank(b); } private int rank(Track t) { return (none.containsKey(t.key) ? 2 : 0) + (had.contains(t.id) ? 1 : 0); } });
        MAIN.post(new Runnable() { @Override public void run() { if (running) { total = want.size(); tell(); } } });
        final String agent = Lookup.agent(c);
        final java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicReference<IOException> lost = new java.util.concurrent.atomic.AtomicReference<IOException>();
        final CountDownLatch over = new CountDownLatch(AT_ONCE);
        for (int k = 0; k < AT_ONCE; k++) new Thread("lyrics") { @Override public void run() {
            try {
                for (int i = next.getAndIncrement(); i < want.size() && !stop && lost.get() == null; i = next.getAndIncrement()) one(want.get(i));
            } catch (IOException e) { lost.compareAndSet(null, e); }
            catch (RuntimeException e) { Log.w("Octave", "Search ended", e); lost.compareAndSet(null, new IOException(e)); }
            finally { over.countDown(); }
        }
        private void one(final Track t) throws IOException {
            long began = SystemClock.elapsedRealtime();
            patiently(new Step() { @Override public void run() throws IOException {
                if (lost.get() != null) return;
                final Found f = ask(t, had.contains(t.id), agent);
                reached = true;
                if (stop) return;
                if (f == null) { without(c, t); checked.mark(t.key, stamps.get(t.key), Checked.WORDS); }
                MAIN.post(new Runnable() { @Override public void run() {
                    if (!running) return;
                    done++;
                    if (f != null) { found.add(f); note(line(f)); }
                    tell();
                } });
            } });
            pause(gap - (SystemClock.elapsedRealtime() - began));
        } }.start();
        try { over.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (lost.get() != null) throw lost.get();
    }

    /** Who the song is by; null when neither the song nor the name of its file says. */
    static String who(Track t) { return t.artist.equals(Track.NO_ARTIST) ? Names.name(t)[1] : t.artist; }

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
            String said = a.code == 200 ? new String(a.body, "UTF-8") : "";
            if (said.trim().startsWith("[") || said.trim().startsWith("{")) return read(said); // and not some other page
            if (a.code == 404 || a.code == 400) return new ArrayList<Match.Verse>();
            if (i == 2) throw new Busy();
            rest(gap * 8 << i);
        }
    }

    private static void rest(long ms) { if (ms > 0) try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    /** One entry, or a list of them. */
    static List<Match.Verse> read(String json) {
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
        } catch (JSONException e) { Log.w("Octave", "Not what LRCLIB sends", e); }
        return out;
    }
    private static String text(JSONObject o, String name, String none) {
        String s = o.isNull(name) ? "" : o.optString(name).replace("\r\n", "\n").replace("\0", "").trim();
        return s.isEmpty() ? none : s;
    }
}
