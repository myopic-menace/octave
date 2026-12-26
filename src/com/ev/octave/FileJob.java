package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Changes music files, one job at a time and off the main thread: deletes, renames, moves, writes what {@link Tags}
 * can. Never writes over another file. Afterwards Android looks at the files again, and favorites, playlists, plays and
 * the queue follow each song to its new place. The last changes are written down, so that they can be undone.
 */
final class FileJob {
    /** main thread. changed: songs that were done; failed: songs that could not be; untitled: renamed, but the title inside stayed. */
    interface Done { void done(int changed, int failed, int untitled); }
    interface Watcher { void moved(int done, int total); }

    /** Not null while something is being changed; the player doesn't read the songs again until it is over. */
    static volatile FileJob now;
    /** The one player there is, if any. Main thread. */
    static PlayerService player;

    private static final String TAG = "Octave";
    static final String LOG = "tidy.log";
    /** One song's lyrics, saved from the player. They have an undo of their own, so that they don't end the one of Optimize library. */
    static final String WORDS_LOG = "words.log";
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context c;
    volatile int total;
    volatile int done;
    Watcher watcher;
    private int failed, untitled;
    /** What Android knew about each file before, by its path. */
    private Map<String, long[]> before = new HashMap<String, long[]>();
    private final List<String[]> toTell = new ArrayList<String[]>();
    /** Old path, new path, old key, new key. */
    private final List<String[]> moves = new ArrayList<String[]>();
    private final Set<String> touched = new LinkedHashSet<String>();
    private final Set<File> left = new LinkedHashSet<File>();

    /** What is done for each song goes along with it. Opened off the main thread. */
    private Checked checked;

    private FileJob(Context c, int total) { this.c = c.getApplicationContext(); this.total = total; }

    /** Android's "all files" switch: without it every change would need a question of its own, and folders could not be deleted at all. */
    static boolean allowed() { return Environment.isExternalStorageManager(); }

    // ---------- Jobs ----------

    static boolean delete(Context c, final List<Track> songs, Done end) {
        return new FileJob(c, songs.size()).start(end, new Work() { @Override public void run(FileJob j) {
            Map<Long, String> paths = j.paths();
            for (Track t : songs) {
                String p = paths.get(t.id);
                File f = p == null ? null : new File(p);
                if (f != null && (f.delete() || !f.exists())) { alone(f); j.touched.add(p); j.gone(t.key); } else j.failed++;
                j.step();
            }
        } });
    }

    /** All that changes in one song. Each part can be null. */
    static final class Item {
        final Track t;
        final Lookup.Found found;
        final Verses.Found words;
        final Names.Change name;
        Item(Track t, Lookup.Found found, Verses.Found words, Names.Change name) { this.t = t; this.found = found; this.words = words; this.name = name; }
    }

    /** no: what was turned down, to be remembered. */
    static boolean optimize(Context c, final List<Item> all, final List<Checked.Mark> no, Done end) {
        return new FileJob(c, all.size()).start(end, new Work() { @Override public void run(FileJob j) throws IOException {
            Map<Long, String> paths = j.paths();
            j.checked.mark(no, paths);
            FileOutputStream log = new FileOutputStream(new File(j.c.getFilesDir(), LOG));
            try {
                for (Item x : all) {
                    String p = paths.get(x.t.id);
                    if (p == null || !j.change(x, new File(p), log)) j.failed++;
                    j.step();
                }
            } finally { log.close(); }
            j.sweep();
        } });
    }

    /** What the log calls each of the {@link Tags}. */
    private static final String[] NAMES = {"title", "artist", "album", "albumArtist", "year", "number", "words", "disc"};

    private static byte[] bytes(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        java.io.DataInputStream in = new java.io.DataInputStream(new FileInputStream(f));
        try { in.readFully(b); } finally { in.close(); }
        return b;
    }

    static boolean undo(Context c, Done end) { return undo(c, LOG, end); }
    static boolean undo(Context c, final String file, Done end) {
        return new FileJob(c, 0).start(end, new Work() { @Override public void run(FileJob j) {
            List<JSONObject> log = log(j.c, file);
            // a song can have more lines, for what was written into it and for its new place: the last one does it all
            Map<String, JSONObject> songs = new java.util.LinkedHashMap<String, JSONObject>(), also = new HashMap<String, JSONObject>();
            for (int i = log.size() - 1; i >= 0; i--) {
                JSONObject n = log.get(i);
                String from = n.optString("from");
                if (!songs.containsKey(from)) songs.put(from, n); else if (!also.containsKey(from) && n.optString("to").equals(from)) also.put(from, n);
            }
            j.total = songs.size();
            for (Map.Entry<String, JSONObject> e : songs.entrySet()) {
                // where the move didn't come about, the line before it is all there is to undo
                JSONObject n = e.getValue(), first = also.get(e.getKey());
                if (first != null && !new File(n.optString("to")).exists()) n = first;
                if (!j.back(n)) j.failed++;
                j.step();
            }
            new File(j.c.getFilesDir(), file).delete();
            j.sweep();
        } });
    }

    /** Saves the lyrics of one song, from the player, inside it or next to it. */
    static boolean words(Context c, final Verses.Found x, Done end) {
        return new FileJob(c, 1).start(end, new Work() { @Override public void run(FileJob j) throws IOException {
            String p = j.paths().get(x.t.id);
            FileOutputStream log = new FileOutputStream(new File(j.c.getFilesDir(), WORDS_LOG));
            try { if (p == null || !new File(p).exists() || !j.words(x.t, x.text, new File(p), log)) j.failed++; } finally { log.close(); }
            j.step();
        } });
    }

    private boolean words(Track t, String text, File f, FileOutputStream log) {
        int parts = checked.parts(t.key, Checked.stamp(f)) | Checked.WORDS;
        try {
            keys.put(f.getPath(), t.key);
            if (Tags.can(t.type)) try {
                String old = Tags.read(f)[Tags.WORDS];
                write(log, new JSONObject().put("from", f.getPath()).put("fromKey", t.key).put("to", f.getPath()).put("toKey", t.key).put(NAMES[Tags.WORDS], old == null ? JSONObject.NULL : old));
                touched.add(f.getPath());
                words(f, text);
                checked.changed(t.key, Checked.stamp(f), parts);
                return true;
            } catch (IOException e) { Log.w(TAG, "No room for words in " + f.getName(), e); }
            File next = Lyrics.beside(f);
            String old = next.exists() ? Lyrics.written(next) : null;
            write(log, new JSONObject().put("from", f.getPath()).put("fromKey", t.key).put("to", f.getPath()).put("toKey", t.key).put("beside", old == null ? JSONObject.NULL : old));
            text(next, MINE + "\n" + text + "\n");
            checked.changed(t.key, Checked.stamp(f), parts);
            return true;
        } catch (IOException e) { Log.w(TAG, "Could not save the words of " + f.getName(), e); return false; }
        catch (JSONException e) { return false; }
    }

    private static void words(File f, String text) throws IOException {
        boolean[] which = new boolean[Tags.FIELDS];
        String[] values = new String[Tags.FIELDS];
        which[Tags.WORDS] = true;
        values[Tags.WORDS] = text;
        Tags.write(f, which, values, Tags.KEEP);
    }

    /** Stands on top of the small files that Octave wrote itself, in the way such files name their maker. */
    private static final String MINE = "[re:Octave]";

    /** Whole or not at all. */
    private static void text(File f, String s) throws IOException {
        File next = new File(f.getParentFile(), ".octave-" + Integer.toHexString(f.getName().hashCode()) + ".tmp");
        try {
            FileOutputStream o = new FileOutputStream(next);
            try { o.write(s.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
            if (!next.renameTo(f)) throw new IOException("could not take its place");
        } finally { next.delete(); }
    }

    /** Takes the words along that Octave wrote next to a song which is gone, unless another song with this name still needs them. */
    private static void alone(File song) {
        File w = Lyrics.beside(song);
        try { if (!w.exists() || !Lyrics.written(w).startsWith(MINE)) return; } catch (IOException e) { return; }
        String[] all = song.getParentFile().list();
        if (all == null) return;
        String base = w.getName().substring(0, w.getName().length() - 3);
        for (String n : all) if (!n.equals(w.getName()) && n.startsWith(base) && n.lastIndexOf('.') == base.length() - 1) return;
        w.delete();
    }

    /** One song that is kept, and its copies that go. */
    static final class Twin {
        final Track keep;
        final List<Track> go;
        Twin(Track keep, List<Track> go) { this.keep = keep; this.go = go; }
    }

    /** Deletes copies. What only they had goes into the song that stays first, and what is kept about them goes to it too. */
    static boolean copies(Context c, final List<Twin> all, Done end) {
        int n = 0;
        for (Twin t : all) n += t.go.size();
        return new FileJob(c, n).start(end, new Work() { @Override public void run(FileJob j) {
            Map<Long, String> paths = j.paths();
            for (Twin x : all) {
                String k = paths.get(x.keep.id);
                File keep = k == null ? null : new File(k);
                List<Track> go = new ArrayList<Track>();
                for (Track t : x.go) if (own(t, paths)) go.add(t); // artwork that is in a song before one that only lies in its folder
                for (Track t : x.go) if (!go.contains(t)) go.add(t);
                for (Track t : go) {
                    String p = paths.get(t.id);
                    File f = p == null ? null : new File(p);
                    // never the last one: the song that stays has to be there, and be another file
                    if (f == null || keep == null || keep.length() == 0 || p.equals(k) || !j.pass(f, keep, x.keep, t) || !f.delete()) j.failed++;
                    else {
                        alone(f);
                        j.touched.add(p);
                        j.same.put(p, k);
                        j.checked.forget(t.key);
                        j.toTell.add(new String[]{t.key, x.keep.key, null, "copy"});
                    }
                    j.step();
                }
            }
        } });
    }
    private static boolean own(Track t, Map<Long, String> paths) { try { return paths.containsKey(t.id) && Tags.can(t.type) && Tags.pictured(new File(paths.get(t.id))); } catch (IOException e) { return false; } }
    /** Copies that are gone, and the song that took their place. */
    private final Map<String, String> same = new HashMap<String, String>();

    /** Gives a song what only its copy has: artwork, words, album and so on. False when it could not be written, and then the copy stays. */
    private boolean pass(File from, File to, Track song, Track copy) {
        try {
            Lyrics has = Lyrics.of(to), more = Lyrics.of(from);
            boolean words = more != null && (has == null || more.timed && !has.timed), can = Tags.can(song.type);
            boolean[] which = new boolean[Tags.FIELDS];
            String[] values = new String[Tags.FIELDS];
            byte[] art = Tags.KEEP;
            boolean any = false;
            if (can) {
                String[] mine = Tags.read(to), its = Tags.can(copy.type) ? Tags.read(from) : new String[Tags.FIELDS];
                for (int i = 0; i < Tags.FIELDS; i++) if (i != Tags.WORDS && mine[i] == null && its[i] != null) { any = which[i] = true; values[i] = its[i]; }
                if (words) { any = which[Tags.WORDS] = true; values[Tags.WORDS] = more.text(); }
                if (!Tags.pictured(to) && folderPicture(to) == Tags.KEEP) {
                    byte[] b = Tags.can(copy.type) ? Tags.picture(from) : null;
                    if (b == null) b = folderPicture(from);
                    if (b != Tags.KEEP) { any = true; art = b; }
                }
            } else if (words) text(Lyrics.beside(to), MINE + "\n" + more.text() + "\n");
            if (!any) return true;
            keys.put(to.getPath(), song.key);
            touched.add(to.getPath());
            int parts = checked.parts(song.key, Checked.stamp(to));
            Tags.write(to, which, values, art);
            checked.changed(song.key, Checked.stamp(to), parts);
            return true;
        } catch (IOException e) { Log.w(TAG, "Could not bring along what " + from.getName() + " has", e); return false; }
    }

    /** There are changes to undo. */
    static boolean undoable(Context c) { return now == null && new File(c.getFilesDir(), LOG).length() > 0; }

    static List<JSONObject> log(Context c, String file) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        File f = new File(c.getFilesDir(), file);
        if (!f.exists()) return out;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            try { for (String l = r.readLine(); l != null; l = r.readLine()) out.add(new JSONObject(l)); } finally { r.close(); }
        } catch (IOException e) { Log.w(TAG, "Could not read what was changed", e); }
        catch (JSONException e) { /* the phone went off while the last line was written */ }
        return out;
    }

    private interface Work { void run(FileJob j) throws IOException; }

    /** Main thread. False when another job is still going on. */
    private boolean start(final Done end, final Work work) {
        if (now != null) return false;
        now = this;
        if (total == 0 || total > 5) Steady.on(c, this, "Changing songs", null, null); // an undo doesn't know yet how many
        WORK.execute(new Runnable() { @Override public void run() {
            Map<Long, Long> ids = new HashMap<Long, Long>();
            try {
                before = known();
                checked = Checked.get(c);
                work.run(FileJob.this);
            } catch (IOException e) { Log.w(TAG, "Stopped", e); failed = total - done + failed; }
            catch (RuntimeException e) { Log.w(TAG, "Stopped", e); failed = total - done + failed; }
            tell(true);
            try { ids = lookAgain(); } catch (RuntimeException e) { Log.w(TAG, "Could not look again", e); }
            final Map<Long, Long> renumbered = ids;
            final int good = Math.max(0, total - failed);
            MAIN.post(new Runnable() { @Override public void run() {
                now = null;
                Steady.off(c, FileJob.this, "Done with " + Groups.count(good, "song"));
                if (player != null) player.filesChanged(renumbered); else PlayerService.renumberSaved(c, renumbered);
                end.done(good, failed, untitled);
            } });
        } });
        return true;
    }

    private void step() {
        done++;
        tell(false);
        MAIN.post(new Runnable() { @Override public void run() { Steady.say(FileJob.this, done + " of " + total, done, total); if (watcher != null && now == FileJob.this) watcher.moved(done, total); } });
    }

    /** Brings what is kept about the songs along, a few at a time. */
    private void tell(boolean all) {
        if (toTell.isEmpty() || !all && toTell.size() < 25) return;
        final List<String[]> some = new ArrayList<String[]>(toTell);
        toTell.clear();
        MAIN.post(new Runnable() { @Override public void run() { Store.get(c).moved(some); } });
    }

    private void gone(String key) { checked.forget(key); toTell.add(new String[]{key, null, null}); }

    // ---------- One song ----------

    /** Everything goes into the song at once, and then the song to its new place. Each step is written down before it is done. */
    private boolean change(Item x, File was, FileOutputStream log) {
        Names.Change n = x.name;
        String root = root(was, x.t.key), folder = n == null ? x.t.folder : n.folder;
        if (!was.exists() || n != null && root == null) return false;
        try {
            keys.put(was.getPath(), x.t.key);
            JSONObject note = new JSONObject().put("from", was.getPath()).put("fromKey", x.t.key).put("to", was.getPath()).put("toKey", x.t.key);
            boolean can = Tags.can(x.t.type), done = false, words = x.words != null, good = true;
            int parts = checked.parts(x.t.key, Checked.stamp(was));
            String[] values = x.found == null ? new String[Tags.FIELDS] : x.found.values.clone();
            if (n != null && n.title != null) values[Tags.TITLE] = n.title;
            if (n != null && n.artist != null) values[Tags.ARTIST] = n.artist;
            if (n != null && n.number != null && values[Tags.NUMBER] == null) values[Tags.NUMBER] = n.number;
            if (n != null && n.album != null && values[Tags.ALBUM] == null) values[Tags.ALBUM] = n.album;
            boolean apart = n != null && n.disc != null && can && Tags.read(was)[Tags.DISC] == null;
            if (apart) values[Tags.DISC] = n.disc;
            byte[] art = !can ? Tags.KEEP : x.found != null && x.found.art != null && !Tags.pictured(was) ? bytes(x.found.art) : folder.equals(x.t.folder) ? Tags.KEEP : folderPicture(was);
            if (can && words) {
                values[Tags.WORDS] = x.words.text;
                done = fill(was, values, art, note, log);
                values[Tags.WORDS] = null;
                words = !done; // no room for them inside: they go next to the song
            }
            if (can && !done && !fill(was, values, art, note, log)) { good = false; if (n != null && (n.number != null || n.album != null || apart)) return false; if (values[Tags.TITLE] != null) untitled++; } // its name has to keep telling what could not be written
            if (x.found != null && good) parts |= x.found.parts;
            if (words) {
                File next = Lyrics.beside(was);
                String old = next.exists() ? Lyrics.written(next) : null;
                write(log, note.put("beside", old == null ? JSONObject.NULL : old));
                text(next, MINE + "\n" + x.words.text + "\n");
                good = true;
            }
            checked.changed(x.t.key, Checked.stamp(was), x.words != null ? parts | Checked.WORDS : parts);
            File to = n == null ? was : new File(root + "/" + n.folder, n.file);
            if (to.getPath().equals(was.getPath())) return good;
            to = freeOf(was, to);
            String key = n.folder + to.getName();
            write(log, note.put("to", to.getPath()).put("toKey", key));
            move(was, to);
            follow(was, to, x.t.key, key);
            return true;
        } catch (IOException e) { Log.w(TAG, "Could not change " + was.getName(), e); return false; }
        catch (JSONException e) { return false; }
    }

    /** False when it could not be written, and then nothing changed. */
    private boolean fill(File f, String[] values, byte[] art, JSONObject note, FileOutputStream log) throws JSONException {
        boolean[] which = new boolean[Tags.FIELDS];
        boolean any = art != Tags.KEEP;
        for (int i = 0; i < Tags.FIELDS; i++) any |= which[i] = values[i] != null;
        if (!any) return true;
        try {
            String[] old = Tags.read(f);
            for (int i = 0; i < Tags.FIELDS; i++) if (which[i]) note.put(NAMES[i], old[i] == null ? JSONObject.NULL : old[i]);
            if (art != Tags.KEEP) note.put("picture", true);
            write(log, note);
            touched.add(f.getPath());
            Tags.write(f, which, values, art);
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Could not write into " + f.getName(), e);
            for (String s : NAMES) note.remove(s);
            note.remove("picture");
            return false;
        }
    }

    private static void write(FileOutputStream log, JSONObject note) throws IOException { log.write((note + "\n").getBytes("UTF-8")); }

    /** One line of the log back to how it was. A song that was deleted or renamed since is left alone. */
    private boolean back(JSONObject n) {
        File at = new File(n.optString("to")), was = new File(n.optString("from"));
        if (!at.exists()) return false;
        int parts = checked.parts(n.optString("toKey"), Checked.stamp(at)), undone = n.has("picture") ? Checked.ART : 0;
        for (int i = 0; i < Tags.FIELDS; i++) if (n.has(NAMES[i])) undone |= i == Tags.WORDS ? Checked.WORDS : Checked.DETAILS;
        if (n.has("beside")) undone |= Checked.WORDS;
        try {
            if (!at.getPath().equals(was.getPath())) {
                if (was.exists() && !sameButCapitals(at, was)) return false;
                move(at, was);
                follow(at, was, n.optString("toKey"), n.optString("fromKey"));
            }
            keys.put(was.getPath(), n.optString("fromKey"));
            boolean[] which = new boolean[Tags.FIELDS];
            String[] values = new String[Tags.FIELDS];
            boolean any = n.has("picture");
            for (int i = 0; i < Tags.FIELDS; i++) if (n.has(NAMES[i])) { any = which[i] = true; values[i] = n.isNull(NAMES[i]) ? null : n.optString(NAMES[i]); }
            if (n.has("beside")) {
                File w = Lyrics.beside(was);
                if (n.isNull("beside")) w.delete(); else text(w, n.optString("beside"));
            }
            if (any) {
                touched.add(was.getPath());
                Tags.write(was, which, values, n.has("picture") ? null : Tags.KEEP);
            }
            checked.changed(n.optString("fromKey"), Checked.stamp(was), parts & ~undone); // it can be found again
            return true;
        } catch (IOException e) { Log.w(TAG, "Could not undo " + at.getName(), e); return false; }
    }

    private void follow(File from, File to, String oldKey, String newKey) {
        touched.add(from.getPath());
        touched.add(to.getPath());
        left.add(from.getParentFile());
        checked.moved(oldKey, newKey);
        moves.add(new String[]{from.getPath(), to.getPath(), oldKey, newKey});
        long[] b = before.get(from.getPath());
        toTell.add(new String[]{oldKey, newKey, b == null ? null : String.valueOf(b[2])});
        File words = Lyrics.beside(from), there = Lyrics.beside(to); // the words of a song, for players that read them from a file
        if (words.exists() && !there.exists()) words.renameTo(there);
    }

    /** Where Android's storage starts for this file, whether it is the phone's own or a card. */
    private static String root(File f, String key) {
        String p = f.getPath(), k = key.startsWith("/") ? key : "/" + key;
        return p.endsWith(k) ? p.substring(0, p.length() - k.length()) : null;
    }

    private static boolean sameButCapitals(File a, File b) { return a.getPath().equalsIgnoreCase(b.getPath()); }

    /** This name, or the next one with a number when something else has it by now. */
    private static File freeOf(File from, File to) {
        String n = to.getName();
        int dot = n.lastIndexOf('.');
        String base = dot < 1 ? n : n.substring(0, dot), ext = dot < 1 ? "" : n.substring(dot);
        for (int i = 2; to.exists() && !sameButCapitals(from, to); i++) to = new File(to.getParentFile(), base + " (" + i + ")" + ext);
        return to;
    }

    private static void move(File from, File to) throws IOException {
        File dir = to.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("no folder " + dir);
        if (sameButCapitals(from, to)) { // the storage takes them for the same name and would do nothing
            File between = new File(dir, ".octave-" + to.getName());
            if (!from.renameTo(between)) throw new IOException("could not rename");
            if (!between.renameTo(to)) { between.renameTo(from); throw new IOException("could not rename"); }
        } else if (to.exists() || !from.renameTo(to)) throw new IOException("could not move");
    }

    /** Songs without a picture of their own show the one that lies in their folder. It goes into the song before it leaves. */
    static byte[] folderPicture(File song) {
        try {
            File[] all = song.getParentFile().listFiles();
            if (all == null || Tags.pictured(song)) return Tags.KEEP;
            for (File f : all) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (!n.matches("(cover|folder|front|albumart.*)\\.(jpe?g|png)") || f.length() < 100 || f.length() > 4 << 20) continue;
                byte[] b = bytes(f);
                if (b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 || b[0] == (byte) 0x89 && b[1] == 'P') return b;
            }
        } catch (IOException e) { /* then it stays without */ }
        return Tags.KEEP;
    }

    /** Folders that are empty now go away, but never one at the top, such as Music. */
    private void sweep() {
        for (File d : left) {
            while (d != null && d.isDirectory()) {
                String root = null;
                for (String[] m : moves) { root = root(new File(m[0]), m[2]); if (root != null && d.getPath().startsWith(root + "/")) break; root = null; }
                if (root == null || d.getPath().substring(root.length() + 1).indexOf('/') < 0) break;
                String[] in = d.list();
                if (in == null || in.length > 0 || !d.delete()) break;
                d = d.getParentFile();
            }
        }
    }

    // ---------- What Android knows ----------

    /** By path: Android's number for the song, when it was added, and how long it is. */
    private Map<String, long[]> known() {
        Map<String, long[]> out = new HashMap<String, long[]>();
        Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION}, null, null, null);
        if (q == null) return out;
        try { while (q.moveToNext()) if (q.getString(1) != null) out.put(q.getString(1), new long[]{q.getLong(0), q.getLong(2), q.getLong(3)}); } finally { q.close(); }
        return out;
    }

    private Map<Long, String> paths() {
        Map<Long, String> out = new HashMap<Long, String>();
        for (Map.Entry<String, long[]> e : before.entrySet()) out.put(e.getValue()[0], e.getKey());
        return out;
    }

    /** Has Android read the files again, and gives the songs that got a new number: old to new. */
    private Map<Long, Long> lookAgain() {
        Map<Long, Long> out = new HashMap<Long, Long>();
        if (touched.isEmpty()) return out;
        scanner.scan(c, touched);
        Map<String, long[]> after = known();
        SharedPreferences added = c.getSharedPreferences(Library.ADDED, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = added.edit();
        Map<String, String[]> came = new HashMap<String, String[]>();
        for (String[] m : moves) came.put(m[1], m);
        for (String p : touched) {
            String[] m = came.get(p);
            long[] a = after.get(same.containsKey(p) ? same.get(p) : p), b = before.get(m == null ? p : m[0]);
            if (a == null || b == null) continue;
            if (a[0] != b[0]) out.put(b[0], a[0]);
            if (same.containsKey(p)) continue; // in the queue the song that stayed takes its place
            String key = m == null ? keys.get(p) : m[3];
            if (m != null) { long kept = added.getLong(m[2], 0); e.remove(m[2]); if (kept > 0) { e.putLong(key, kept); continue; } }
            if (a[1] != b[1] && key != null && !added.contains(key)) e.putLong(key, b[1]); // it is not a new song
        }
        e.apply();
        return out;
    }
    /** The keys of songs that were written into but stayed where they are. */
    private final Map<String, String> keys = new HashMap<String, String>();

    interface Scanner { void scan(Context c, Collection<String> paths); }
    /** Tests bring their own. */
    static Scanner scanner = new Scanner() { @Override public void scan(Context c, Collection<String> paths) {
        final CountDownLatch all = new CountDownLatch(paths.size());
        MediaScannerConnection.scanFile(c, paths.toArray(new String[0]), null, new MediaScannerConnection.OnScanCompletedListener() { @Override public void onScanCompleted(String p, Uri u) { all.countDown(); } });
        try { all.await(30 + paths.size() / 5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    } };
}
