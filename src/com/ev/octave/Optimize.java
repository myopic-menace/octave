package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One run of Optimize library: which parts are on, the searches one after the other, and what they found until it is
 * saved. It belongs to no page, so it goes on when another app is open ({@link Steady}), and is there again after Android
 * ended Octave. Main thread only.
 */
final class Optimize {
    static final int ART = 0, DETAILS = 1, WORDS = 2, NAMES = 3, PARTS = 4;

    /** The run that is going on, or whose finds were not saved yet. */
    static Optimize now;

    final boolean[] on;
    /** The folder it is about, with all that is inside; null for all music. */
    final String folder;
    /** Also songs and parts that are done already ({@link Checked}). */
    final boolean again;
    /** Null where they are not wanted, or not started yet. */
    Lookup look;
    Verses words;
    boolean running;
    /** Songs whose tick was taken away, by their key. */
    final Set<String> skip = new HashSet<String>();
    Runnable listener;

    private final Context c;
    private List<Track> songs = new ArrayList<Track>();
    private boolean stopped;
    private final Search.Listener heard = new Search.Listener() { @Override public void lookedUp() { step(); } };

    private Optimize(Context c, boolean[] on, String folder, boolean again) { this.c = c.getApplicationContext(); this.on = on; this.folder = folder; this.again = again; }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("optimize", Context.MODE_PRIVATE); }

    static void start(Context c, List<Track> songs, boolean[] on, String folder, boolean again) {
        if (now != null) now.forget();
        Search.clean(c);
        Optimize o = now = new Optimize(c, on.clone(), folder, again);
        o.songs = new ArrayList<Track>(songs);
        StringBuilder b = new StringBuilder();
        for (boolean x : on) b.append(x ? '1' : '0');
        prefs(c).edit().putString("parts", b.toString()).putString("folder", folder).putBoolean("again", again).apply();
        o.running = true;
        if (o.online()) Steady.on(c, o, "Optimize library", "optimize", new Runnable() { @Override public void run() { if (now != null) now.stop(); } });
        o.step();
    }

    /** What an earlier run found and nobody saved, also after Octave was closed; null when there is nothing. */
    static Optimize last(Context c, Library l) {
        if (now == null) {
            String p = prefs(c).getString("parts", "");
            if (p.length() != PARTS) return null;
            boolean[] on = new boolean[PARTS];
            for (int i = 0; i < PARTS; i++) on[i] = p.charAt(i) == '1';
            Optimize o = new Optimize(c, on, prefs(c).getString("folder", null), prefs(c).getBoolean("again", false));
            if (on[ART] || on[DETAILS]) o.look = Lookup.last(c, on[ART], on[DETAILS], l);
            if (on[WORDS]) o.words = Verses.last(c, l);
            if (o.look == null && o.words == null) { prefs(c).edit().clear().apply(); return null; }
            now = o;
        }
        if (!now.running) now.renew(l);
        return now;
    }

    void renew(Library l) { if (look != null) look.renew(l); if (words != null) words.renew(l); }

    private boolean online() { return on[ART] || on[DETAILS] || on[WORDS]; }

    /** One after the other: both services are free, and the songs' files are read only once at a time. */
    private void step() {
        if (!running) return;
        if ((on[ART] || on[DETAILS]) && look == null) look = Lookup.start(c, songs, on[ART], on[DETAILS], again, heard);
        else if (look != null && look.running) { /* wait for it */ }
        else if (on[WORDS] && words == null && !stopped) words = Verses.start(c, songs, again, heard);
        else if (words != null && words.running) { /* wait for it */ }
        else { over(); return; }
        Search s = search();
        Steady.say(this, s.waiting ? "Waiting for a connection" : (s == look ? on[ART] ? "Artwork" : "Details" : "Lyrics") + (s.total < 0 ? "" : ", " + s.done + " of " + s.total + " songs"), s.done, s.total);
        if (listener != null) listener.run();
    }

    /** The search that is going on; null when none is. */
    Search search() { return look != null && look.running ? look : words != null && words.running ? words : null; }

    private void over() {
        running = false;
        songs = new ArrayList<Track>();
        String t = trouble();
        Steady.off(c, this, stopped ? null : found() > 0 ? "Ready. Tap to look at the changes." : t != null ? t : "Ready. Nothing new was found.");
        if (listener != null) listener.run();
    }

    /** What was found so far stays. */
    void stop() {
        if (!running) return;
        stopped = true;
        Search s = search();
        if (s != null) s.stop(); // which tells, and that ends it
        if (running) over();
    }

    int found() { return (look == null ? 0 : look.found()) + (words == null ? 0 : words.found()); }

    /** Why something could not be looked up; null when all went well. */
    String trouble() {
        String a = look == null ? null : look.trouble, b = words == null ? null : words.trouble;
        return a == null ? b : b == null || a.equals(b) ? a : a + "\n" + b;
    }

    /** What is turned down by saving only these, or none at all. shown: everything that could have been saved. */
    List<Checked.Mark> turnedDown(List<FileJob.Item> shown, List<FileJob.Item> saved) {
        Set<String> kept = new HashSet<String>();
        for (FileJob.Item x : saved) kept.add(x.t.key);
        List<Checked.Mark> out = new ArrayList<Checked.Mark>();
        if (look != null) {
            for (Lookup.Found f : look.sure) if (!kept.contains(f.t.key)) out.add(new Checked.Mark(f.t, f.parts, null));
            for (Lookup.Unsure u : look.unsure) { Lookup.Found f = u.picked(); if (f == null || !f.any() || !kept.contains(u.t.key)) out.add(new Checked.Mark(u.t, u.parts, null)); }
        }
        if (words != null) for (Verses.Found f : words.found) if (!kept.contains(f.t.key)) out.add(new Checked.Mark(f.t, Checked.WORDS, null));
        for (FileJob.Item x : shown) if (x.name != null && !kept.contains(x.t.key)) out.add(new Checked.Mark(x.t, 0, Checked.name(x.name)));
        return out;
    }

    /** It was saved, or turned down. */
    void forget() {
        stop();
        listener = null;
        if (look != null) look.forget();
        if (words != null) words.forget();
        prefs(c).edit().clear().apply();
        now = null;
    }

    // ---------- What it comes to ----------

    /** Everything that would change, song by song in the order of their folders. no: new names that were turned down before, by song. Off the main thread, on copies of the lists. */
    static List<FileJob.Item> items(List<Track> songs, List<Track> all, List<Lookup.Found> found, List<Verses.Found> words, boolean names, String folder, Set<String> skip, Map<String, String> no, java.util.Collection<String> stay) {
        java.util.Map<String, Lookup.Found> f = new java.util.HashMap<String, Lookup.Found>();
        java.util.Map<String, Verses.Found> w = new java.util.HashMap<String, Verses.Found>();
        for (Lookup.Found x : found) f.put(x.t.key, x);
        for (Verses.Found x : words) w.put(x.t.key, x);
        List<Track> to = new ArrayList<Track>(songs.size());
        Set<Long> off = new HashSet<Long>();
        for (Track t : songs) {
            Lookup.Found x = f.get(t.key);
            String title = x == null ? null : x.values[Tags.TITLE], artist = x == null ? null : x.values[Tags.ARTIST];
            // the file is named after what the song will say, not after what it says now
            to.add(title == null && artist == null ? t : new Track(t.id, title == null ? t.title : title, artist == null ? t.artist : artist, t.album, t.albumArtist, t.albumId, t.durationMs, t.disc, t.number, t.year, t.addedSec, t.folder, Names.fileOf(t)));
            if (skip.contains(t.key)) off.add(t.id);
        }
        Set<Long> before = new HashSet<Long>();
        if (names && !no.isEmpty()) for (Names.Change n : Names.plan(to, all, true, true, folder, before, stay)) if (n.any() && Checked.name(n).equals(no.get(n.t.key))) before.add(n.t.id);
        off.addAll(before);
        List<Names.Change> real = names ? Names.plan(to, all, true, true, folder, off, stay) : null;
        // a song without its tick still shows what would change
        List<Names.Change> want = !names || off.isEmpty() ? real : Names.plan(to, all, true, true, folder, before, stay);
        List<FileJob.Item> out = new ArrayList<FileJob.Item>();
        for (int i = 0; i < songs.size(); i++) {
            Track t = songs.get(i);
            Names.Change n = !names ? null : off.contains(t.id) ? want.get(i) : real.get(i);
            if (n != null && !n.any()) n = null;
            if (n != null || f.containsKey(t.key) || w.containsKey(t.key)) out.add(new FileJob.Item(t, f.get(t.key), w.get(t.key), n));
        }
        return out;
    }
}
