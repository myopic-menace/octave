package com.ev.octave;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gets to know the songs, once each and only on the phone. The words in their files are read as soon as the songs are there, which is quick.
 * Listening to them ({@link Pulse}) takes about a second for each, so that waits until the phone charges, or until somebody asks for it.
 * Belongs to the main thread; the work has threads of its own.
 */
final class Learn {
    interface Listener { void learned(); }

    private static Learn one;
    private static final int JOB = 1;
    private final Context c;
    private final Known known;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reading = Executors.newSingleThreadExecutor(), listening = Executors.newSingleThreadExecutor();
    private final Set<Listener> listeners = new HashSet<Listener>();
    private Library library;
    /** Songs nobody has listened to, the ones he plays first. */
    private List<Track> left = new ArrayList<Track>();
    /** Why it listens now: somebody asked, or the phone charges. */
    private boolean asked, charging;
    private volatile boolean go;
    private boolean busy;
    private long told;
    /** The genre by song number. */
    private Map<Long, String> kinds = new HashMap<Long, String>();

    static Learn get(Context c) {
        if (one == null) one = new Learn(c.getApplicationContext());
        return one;
    }

    private Learn(Context c) { this.c = c; known = Known.get(c); }

    void listen(Listener l) { listeners.add(l); }
    void unlisten(Listener l) { listeners.remove(l); }
    private void tell() { for (Listener l : new ArrayList<Listener>(listeners)) l.learned(); }

    int left() { return left.size(); }
    boolean busy() { return go && busy; }
    Map<Long, String> kinds() { return kinds; }

    /** The songs on the phone, whenever they were read again. */
    void library(final Library l) {
        if (l == null || l == library) return;
        library = l;
        Store s = Store.get(c);
        final List<String> first = new ArrayList<String>(s.favorites());
        first.addAll(s.played(true));
        reading.execute(new Runnable() { @Override public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            final List<Track> todo = new ArrayList<Track>();
            for (Track t : new java.util.LinkedHashSet<Track>(both(l.find(first), l.newest()))) if (!known.heard(t)) todo.add(t);
            final Map<Long, String> k = new HashMap<Long, String>();
            Map<Long, Long> changed = new HashMap<Long, Long>();
            Map<Long, String> paths = new HashMap<Long, String>();
            look(k, changed, paths);
            main.post(new Runnable() { @Override public void run() {
                if (library != l) return;
                left = todo;
                kinds = k;
                if (!todo.isEmpty()) plan();
                step();
                tell();
            } });
            words(l, changed, paths);
        } });
    }

    private static List<Track> both(List<Track> a, List<Track> b) { List<Track> out = new ArrayList<Track>(a); out.addAll(b); return out; }

    private void look(Map<Long, String> kinds, Map<Long, Long> changed, Map<Long, String> paths) {
        String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.GENRE, MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.DATA};
        try (Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, null, null, null)) {
            while (q != null && q.moveToNext()) {
                if (!q.isNull(1)) kinds.put(q.getLong(0), q.getString(1));
                changed.put(q.getLong(0), q.getLong(2));
                if (!q.isNull(3)) paths.put(q.getLong(0), q.getString(3));
            }
        } catch (RuntimeException e) { Log.w("Octave", "Could not read the genres", e); }
    }

    /** Reads the words of every song whose file is new or changed. */
    private void words(Library l, Map<Long, Long> changed, Map<Long, String> paths) {
        for (Track t : l.tracks) {
            if (library != l || FileJob.now != null) return; // it starts again with the songs as they are then
            Long at = changed.get(t.id);
            if (at == null) continue;
            File f = paths.get(t.id) == null ? null : new File(paths.get(t.id));
            File beside = f == null ? null : Lyrics.beside(f);
            long stamp = at * 31 + (beside == null ? 0 : beside.lastModified() / 1000);
            if (known.read(t, stamp)) continue;
            try { known.setWords(t, stamp, PlayerService.words(c, t, f)); }
            catch (RuntimeException e) { Log.w("Octave", "Could not keep the words", e); return; }
        }
    }

    // ---------- Listening ----------

    /** On until everything is known, or Octave ends. */
    void ask(boolean on) { asked = on; step(); tell(); }
    boolean asked() { return asked; }

    private void step() {
        go = (asked || charging) && !left.isEmpty();
        if (left.isEmpty()) { asked = false; if (job != null) { job.ended(); job = null; charging = false; } }
        if (!go || busy) return;
        final Track t = left.get(0);
        busy = true;
        listening.execute(new Runnable() { @Override public void run() {
            final Levels.Found f = known.heard(t) ? null : Levels.measure(c, t);
            main.post(new Runnable() { @Override public void run() {
                busy = false;
                if (f != null) heard(t, f);
                left.remove(t); // one that can't be read now is tried again next time
                long now = android.os.SystemClock.elapsedRealtime();
                step();
                if (now - told > 1000 || left.isEmpty()) { told = now; tell(); }
            } });
        } });
    }

    /** Everything one listen found out goes where it belongs. */
    void heard(Track t, Levels.Found f) {
        Store s = Store.get(c);
        if (s.level(t) == null) s.setLevel(t, f.lufs);
        if (!s.hasSpectrum(t)) s.setSpectrum(t, f.music);
        known.setFeel(t, f.feel);
        if (left.remove(t) && !busy) tell();
    }

    /** Tonight, or whenever the phone is next on its charger. */
    private void plan() {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s == null || job != null || s.getPendingJob(JOB) != null) return;
        try { s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Night.class)).setRequiresCharging(true).build()); }
        catch (RuntimeException e) { Log.w("Octave", "Could not plan to listen", e); }
    }

    private Night job;

    /** Android starts this while the phone charges, and stops it when it is unplugged or after some minutes; then it starts again later. */
    public static final class Night extends JobService {
        private JobParameters what;
        void ended() { jobFinished(what, false); }

        @Override public boolean onStartJob(JobParameters p) {
            what = p;
            final Learn l = Learn.get(this);
            l.job = this;
            l.charging = true;
            if (l.library != null) { l.step(); return l.job != null; }
            final Night me = this;
            l.reading.execute(new Runnable() { @Override public void run() {
                final Library songs = Library.load(me);
                l.main.post(new Runnable() { @Override public void run() {
                    if (l.job != me) return;
                    if (songs == null) { l.job = null; l.charging = false; ended(); } else l.library(songs);
                } });
            } });
            return true;
        }

        @Override public boolean onStopJob(JobParameters p) {
            Learn l = Learn.get(this);
            if (l.job != this) return false;
            l.job = null;
            l.charging = false;
            l.step();
            return !l.left.isEmpty() || l.library == null;
        }
    }
}
