package com.ev.octave;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Songs that another app opened with Octave or shared to it. One that is in the library is simply that song. Any other is
 * copied into Octave's own folder first, because Android takes the right to read it back as soon as the screen is gone, and
 * stays there for as long as it is in the queue. Its number is below zero, which no song in Android's list has.
 */
final class Opened {
    private Opened() {}

    /** Far from what {@link Covers#key} makes of the numbers of other songs. */
    private static final long FIRST = -(1L << 60);
    private static final int LONGEST_LIST = 4 << 20;

    private static final Map<Long, Track> SONGS = new ConcurrentHashMap<Long, Track>();
    private static File dir;

    static boolean is(long id) { return id <= FIRST; }
    static Track get(long id) { return SONGS.get(id); }
    static Set<Long> ids() { return new HashSet<Long>(SONGS.keySet()); }

    /** Where its copy is. */
    static Uri uri(long id) { return Uri.fromFile(new File(dir, String.valueOf(-id))); }

    private static SharedPreferences saved(Context c) { return c.getSharedPreferences("opened", Context.MODE_PRIVATE); }

    /** What was opened before, for a queue that is taken back. Does something only the first time. */
    static synchronized void load(Context c) {
        if (dir != null) return;
        File d = new File(c.getNoBackupFilesDir(), "opened");
        d.mkdirs();
        SharedPreferences.Editor e = saved(c).edit();
        for (Map.Entry<String, ?> x : saved(c).getAll().entrySet()) if (!x.getKey().equals("next")) try {
            long id = Long.parseLong(x.getKey());
            if (!new File(d, String.valueOf(-id)).exists()) { e.remove(x.getKey()); continue; }
            JSONObject o = new JSONObject(String.valueOf(x.getValue()));
            SONGS.put(id, song(id, o.getString("title"), o.getString("artist"), o.getString("album"), o.getLong("ms"), o.getString("file")));
        } catch (NumberFormatException bad) { e.remove(x.getKey()); } catch (JSONException bad) { e.remove(x.getKey()); }
        File[] all = d.listFiles();
        if (all != null) for (File f : all) if (!SONGS.containsKey(id(f))) f.delete(); // a copy that was never finished
        e.apply();
        dir = d;
    }

    private static long id(File f) { try { return -Long.parseLong(f.getName()); } catch (NumberFormatException e) { return 0; } }

    private static Track song(long id, String title, String artist, String album, long ms, String file) {
        return new Track(id, title, artist, album, artist, id, ms, 0, 0, 0, 0, "opened:" + -id + "/", file);
    }

    /** Never the same number twice: a cover is remembered by it. */
    private static synchronized long next(Context c) {
        long id = saved(c).getLong("next", FIRST);
        saved(c).edit().putLong("next", id - 1).apply();
        return id;
    }

    /** From now on these can play. Main thread. */
    static void keep(Context c, List<Track> songs) {
        SharedPreferences.Editor e = saved(c).edit();
        for (Track t : songs) if (is(t.id)) try {
            SONGS.put(t.id, t);
            e.putString(String.valueOf(t.id), new JSONObject().put("title", t.title).put("artist", t.artist).put("album", t.album).put("ms", t.durationMs).put("file", Names.fileOf(t)).toString());
        } catch (JSONException x) { throw new IllegalStateException(x); }
        e.apply();
    }

    /** Deletes the copies that are not in the queue any more. */
    static void forget(Context c, Collection<PlayQueue.Item> queue) {
        Set<Long> gone = ids();
        for (PlayQueue.Item it : queue) gone.remove(it.trackId);
        if (gone.isEmpty()) return;
        SharedPreferences.Editor e = saved(c).edit();
        for (long id : gone) { SONGS.remove(id); e.remove(String.valueOf(id)); }
        e.apply();
        drop(gone);
    }

    private static void drop(Collection<Long> ids) { for (long id : ids) if (is(id)) new File(dir, String.valueOf(-id)).delete(); }

    /** Not wanted after all: something else was opened meanwhile. */
    static void drop(Handed h) { List<Long> l = new ArrayList<Long>(); for (Track t : h.songs) l.add(t.id); drop(l); }

    // ---------- Reading what another app hands over ----------

    static final class Handed {
        final List<Track> songs = new ArrayList<Track>();
        /** What to tell the person; null when everything is there. */
        String said;
    }

    /** Off the main thread. mime is what the other app said they are, if it did. */
    static Handed read(Context c, List<Uri> files, String mime, Library library) {
        load(c);
        Handed h = new Handed();
        int failed = 0;
        String name = null;
        for (Uri u : files) {
            Info i = null;
            try {
                if (u == null || own(c, u)) throw new IOException("Not a song");
                i = info(c, u, files.size() == 1 ? mime : null);
                if (PlayList.is(i.mime, i.name)) list(c, u, i, library, h);
                else {
                    Track t = known(c, u, i, library);
                    h.songs.add(t != null ? t : copy(c, u, i));
                }
            } catch (IOException e) { Log.w("Octave", "Could not open a file", e); failed++; }
            catch (RuntimeException e) { Log.w("Octave", "Could not open a file", e); failed++; } // the other app's own errors, or no right to read it
            if (i != null && name == null) name = i.name;
        }
        if (failed > 0) h.said = files.size() == 1 ? "Could not open " + (name == null ? "this file" : name) : "Could not open " + failed + " of " + files.size() + " files";
        return h;
    }

    /** Another app may not have Octave read Octave's own files. */
    private static boolean own(Context c, Uri u) throws IOException {
        if ("content".equals(u.getScheme())) return "com.ev.octave.covers".equals(u.getAuthority());
        if (!"file".equals(u.getScheme()) || u.getPath() == null) return true;
        String p = new File(u.getPath()).getCanonicalPath();
        return p.startsWith(c.getDataDir().getCanonicalPath() + "/") || p.startsWith("/data/") || p.startsWith("/proc/");
    }

    private static final class Info { String name, mime; long size = -1; }

    private static Info info(Context c, Uri u, String mime) {
        Info i = new Info();
        i.mime = c.getContentResolver().getType(u);
        if (i.mime == null || i.mime.endsWith("octet-stream") || i.mime.endsWith("/*")) i.mime = mime == null || mime.endsWith("/*") ? i.mime : mime;
        if ("file".equals(u.getScheme())) { File f = new File(u.getPath()); i.name = f.getName(); i.size = f.length(); return i; }
        try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (q != null && q.moveToFirst()) {
                int n = q.getColumnIndex(OpenableColumns.DISPLAY_NAME), s = q.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0) i.name = q.getString(n);
                if (s >= 0 && !q.isNull(s)) i.size = q.getLong(s);
            }
        } catch (RuntimeException e) { Log.w("Octave", "No name for a file", e); } // it can often be read all the same
        if (i.name == null || i.name.trim().isEmpty()) i.name = u.getLastPathSegment();
        if (i.name != null) i.name = i.name.substring(i.name.lastIndexOf('/') + 1);
        return i;
    }

    /** The same file in the library, with its cover, favorite and sound; null when it isn't there. */
    private static Track known(Context c, Uri u, Info i, Library library) {
        if (library == null) return null;
        if (MediaStore.AUTHORITY.equals(u.getAuthority()) && u.getPath() != null && u.getPath().contains("/audio/media/")) try {
            Track t = library.get(ContentUris.parseId(u));
            if (t != null) return t;
        } catch (NumberFormatException e) { /* not one song */ }
        if (i.name == null || i.size <= 0) return null;
        try (Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Audio.Media._ID},
            MediaStore.Audio.Media.DISPLAY_NAME + "=? AND " + MediaStore.Audio.Media.SIZE + "=?", new String[]{i.name, String.valueOf(i.size)}, null)) {
            while (q != null && q.moveToNext()) { Track t = library.get(q.getLong(0)); if (t != null) return t; }
        } catch (RuntimeException e) { Log.w("Octave", "Could not look for the song", e); }
        return null;
    }

    private static Track copy(Context c, Uri u, Info i) throws IOException {
        long id = next(c);
        File f = new File(dir, String.valueOf(-id));
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(f)) {
                if (in == null) throw new IOException("Nothing to read");
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            if (f.length() == 0) throw new IOException("Empty");
            return tags(id, f, file(i));
        } catch (IOException e) { f.delete(); throw e; }
        catch (RuntimeException e) { f.delete(); throw e; }
    }

    /** Its name, with the ending that says what it is. */
    private static String file(Info i) {
        String s = i.name == null || i.name.trim().isEmpty() ? "Audio file" : i.name.trim();
        if (s.matches(".*\\.[A-Za-z0-9]{2,5}")) return s;
        String end = i.mime == null ? null : android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(i.mime);
        return end == null ? s : s + "." + end;
    }

    private static Track tags(long id, File f, String file) throws IOException {
        int dot = file.lastIndexOf('.');
        String title = dot > 0 ? file.substring(0, dot) : file, artist = Track.NO_ARTIST, album = "Unknown album";
        long ms = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            title = Track.clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), title);
            artist = Track.clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST), artist);
            album = Track.clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), album);
            String s = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (s != null) ms = Long.parseLong(s);
        } catch (RuntimeException e) { Log.w("Octave", "No details in a file", e); } // the player still tries, and says so if it can't
        finally { r.release(); }
        return song(id, title, artist, album, ms, file);
    }

    // ---------- Playlist files ----------

    private static void list(Context c, Uri u, Info i, Library library, Handed h) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        String dir = null;
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(u, "r")) {
            if (f != null) dir = new File(android.system.Os.readlink("/proc/self/fd/" + f.getFd())).getParent();
        } catch (IOException e) { /* only the stream, then */ } catch (android.system.ErrnoException e) { /* its folder stays unknown */ }
        catch (RuntimeException e) { /* the same */ }
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) throw new IOException("Nothing to read");
            byte[] b = new byte[1 << 14];
            for (int n; (n = in.read(b)) > 0; ) { all.write(b, 0, n); if (all.size() > LONGEST_LIST) throw new IOException("Too long for a playlist"); }
        }
        List<PlayList.Entry> entries = PlayList.read(PlayList.text(all.toByteArray()));
        String name = i.name == null ? "this playlist" : i.name;
        if (library == null) { h.said = "Octave needs permission to read your music"; return; }
        List<Track> found = PlayList.songs(entries, dir, library.tracks);
        h.songs.addAll(found);
        if (found.isEmpty()) h.said = entries.isEmpty() ? name + " is empty" : "None of the songs in " + name + " are on this phone";
        else if (found.size() < entries.size()) h.said = found.size() + " of " + Groups.count(entries.size(), "song") + " are on this phone";
    }
}
