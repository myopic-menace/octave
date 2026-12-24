package com.ev.octave;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;

/**
 * A search through many songs, for artwork ({@link Lookup}) or lyrics ({@link Verses}). It belongs to no page: it goes on
 * when the page is closed or another app is open ({@link Steady}), waits when the connection is gone for a while, and
 * writes down what it finds, so that nothing is lost when Android ends Octave.
 */
abstract class Search {
    interface Listener { void lookedUp(); }
    /** The service said that it has too much to do. */
    static final class Busy extends IOException { Busy() { super("busy"); } }

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** How long to wait at first when there is no connection, in milliseconds; each time twice as long, up to a minute. */
    static long patience = 4000;
    private static final int TRIES = 8;

    // Read and changed on the main thread only.
    /** total: -1 until they are counted. */
    int done, total = -1;
    boolean running = true;
    /** No connection right now; it tries again by itself. */
    boolean waiting;
    /** Why it ended early; null when it didn't. */
    String trouble;
    Listener listener;
    /** Songs whose tick was taken away. */
    final Set<String> skip = new HashSet<String>();

    final Context c;
    volatile boolean stop;
    private final String page;
    /** Something came back at least once, so there is a connection worth waiting for. */
    volatile boolean reached;
    private FileOutputStream log;

    Search(Context c, String page) { this.c = c.getApplicationContext(); this.page = page; }

    /** Off the main thread. */
    abstract void search() throws IOException;
    /** One line of what was written down. */
    abstract void read(JSONObject o, Library l) throws JSONException;
    abstract int found();
    abstract String busy();
    abstract String title();

    // ---------- Going ----------

    void begin(java.util.concurrent.ExecutorService work) {
        try { log = new FileOutputStream(file(c, page)); } catch (IOException e) { Log.w("Octave", "Can't write down what is found", e); }
        Steady.on(c, this, title(), page, new Runnable() { @Override public void run() { stop(); } });
        work.execute(new Runnable() { @Override public void run() {
            String t = null;
            try { search(); }
            catch (IOException e) { Log.w("Octave", "Search ended", e); t = e instanceof Busy ? busy() : "No connection. Try again when you are online."; }
            catch (RuntimeException e) { Log.w("Octave", "Search ended", e); t = "The search ended early."; }
            final String why = stop ? null : t;
            MAIN.post(new Runnable() { @Override public void run() { trouble = why; over(); } });
        } });
    }

    private void over() {
        if (!running) return;
        running = waiting = false;
        note("{\"end\":" + (trouble == null ? "\"\"" : JSONObject.quote(trouble)) + ",\"done\":" + done + "}");
        if (log != null) try { log.close(); } catch (IOException e) { /* it is all there */ }
        log = null;
        Steady.off(c, this, stop ? null : trouble != null && found() == 0 ? trouble : found() == 0 ? "Nothing found" : "Found for " + Groups.count(found(), "song") + ". Tap to look and save.");
        tell();
    }

    /** What was found so far stays. */
    void stop() { stop = true; over(); }

    void tell() {
        if (running) Steady.say(this, waiting ? "Waiting for a connection" : total < 0 ? "Looking through your songs" : done + " of " + total + ", " + found() + " found", done, total);
        if (listener != null) listener.lookedUp();
    }

    interface Step { void run() throws IOException; }
    /** Does one song. When the connection goes away on the road it waits and does the same song again. */
    void patiently(Step s) throws IOException {
        for (int k = 0; ; k++) {
            try { s.run(); if (k > 0) waiting(false); return; }
            catch (IOException e) {
                if (stop) return;
                if (!reached || k == TRIES - 1) throw e;
                Log.w("Octave", "Trying again", e);
                waiting(true);
                pause(Math.min(patience << k, patience * 15));
                if (stop) return;
            }
        }
    }
    private void waiting(final boolean on) { MAIN.post(new Runnable() { @Override public void run() { if (running) { waiting = on; tell(); } } }); }

    void pause(long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        for (long left = ms; left > 0 && !stop; left = end - SystemClock.elapsedRealtime()) try { Thread.sleep(Math.min(left, 250)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
    }

    // ---------- Written down ----------

    private static File file(Context c, String page) { return new File(c.getNoBackupFilesDir(), "found-" + page + ".txt"); }

    /** Main thread. A line at a time, so that at most the last one is lost. */
    void note(String line) {
        if (log != null) try { log.write((line + "\n").getBytes("UTF-8")); } catch (IOException e) { Log.w("Octave", "Can't write down what is found", e); }
    }

    /** Fills this one with what an earlier search wrote down. False when there is nothing. */
    boolean remember(Library l) {
        running = false;
        File f = file(c, page);
        if (!f.exists()) return false;
        trouble = "The search was cut short.";
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            try {
                for (String s = r.readLine(); s != null; s = r.readLine()) {
                    JSONObject o = new JSONObject(s);
                    if (!o.has("end")) { read(o, l); done++; continue; }
                    trouble = o.getString("end").isEmpty() ? null : o.getString("end");
                    done = o.getInt("done");
                }
            } finally { r.close(); }
        } catch (IOException e) { Log.w("Octave", "Could not read what was found", e); }
        catch (JSONException e) { /* the phone went off while the last line was written */ }
        total = done;
        if (found() > 0) return true;
        f.delete();
        return false;
    }

    /** It was saved, or turned down. */
    void forget() { file(c, page).delete(); }

    static JSONObject put(JSONObject o, String name, String value) throws JSONException { return value == null ? o : o.put(name, value); }
    static String get(JSONObject o, String name) { return o.has(name) ? o.optString(name) : null; }
}
