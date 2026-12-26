package com.ev.octave;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The songs Android knows about on this phone. Immutable once loaded; load() must run off the main thread. */
public final class Library implements Sung.Songs {
    /** Shorter files are ringtones, voice clips and app sounds. */
    static final long SHORTEST_MS = 20000;
    /** Unless they are a numbered song of an album: an intro, or a word between two songs. */
    static final long SHORTEST_NUMBERED_MS = 2000;

    /** When songs were added that Android takes for new since Octave wrote into them. By {@link Track#key}. */
    static final String ADDED = "added";

    public final List<Track> tracks;
    private final Map<Long, Track> byId = new HashMap<Long, Track>();
    private final Map<String, Track> byKey = new HashMap<String, Track>();

    /** Sums up everything that was read, so that a second look at the same songs can be told from a change. */
    private long stamp;
    private final List<List<Groups.Group>> groups = new ArrayList<List<Groups.Group>>(Collections.nCopies(3, (List<Groups.Group>) null));
    private List<Groups.Group> topFolders;
    private Editions editions;
    private List<Track> newest;

    Library(List<Track> tracks) {
        this.tracks = Collections.unmodifiableList(tracks);
        for (Track t : tracks) { byId.put(t.id, t); byKey.put(t.key, t); }
    }

    boolean same(Library other) { return other != null && other.stamp == stamp && other.tracks.size() == tracks.size(); }
    /** The albums, artists or folders, put together once. Not to be changed. */
    synchronized List<Groups.Group> groups(int kind) {
        if (groups.get(kind) == null) groups.set(kind, Collections.unmodifiableList(Groups.by(kind, tracks)));
        return groups.get(kind);
    }
    /** The folders the list starts with; the others are inside these. */
    synchronized List<Groups.Group> topFolders() {
        if (topFolders == null) topFolders = Collections.unmodifiableList(Groups.topFolders(groups(Groups.FOLDER)));
        return topFolders;
    }
    /** The album, artist or folder with this id; null when it is gone. */
    Groups.Group group(int kind, String id) {
        for (Groups.Group g : groups(kind)) if (g.id.equals(id)) return g;
        return null;
    }
    synchronized List<Track> newest() {
        if (newest == null) newest = Collections.unmodifiableList(Groups.newestFirst(tracks));
        return newest;
    }

    /** The album this song is on; more by its artist when there is no more of it; else only the song. */
    List<Track> around(Track t) {
        if (!t.album.equals("Unknown album")) { Groups.Group g = group(Groups.ALBUM, Groups.idOf(Groups.ALBUM, t)); List<Track> on = g == null || g.tracks.size() < 2 ? null : g.with(t); if (on != null) return on; }
        Groups.Group g = t.artist.equals(Track.NO_ARTIST) ? null : group(Groups.ARTIST, Groups.idOf(Groups.ARTIST, t));
        List<Track> by = g == null ? null : g.with(t);
        return by != null ? by : Collections.singletonList(t);
    }

    /** The editions this album was put together from, or belongs to when it was taken apart; null for others. */
    Editions.Same editions(Groups.Group g) { return editions == null ? null : editions.of(g); }

    public Track get(long id) { return byId.get(id); }
    public Track find(String key) { return byKey.get(key); }
    /** The songs behind these keys, in the same order, leaving out any that are gone. */
    public List<Track> find(java.util.Collection<String> keys) {
        List<Track> out = new ArrayList<Track>();
        for (String k : keys) { Track t = byKey.get(k); if (t != null) out.add(t); }
        return out;
    }
    public java.util.Set<Long> ids() { return byId.keySet(); }

    public static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    public static boolean allowed(Context c) {
        return c.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    public static Uri uri(long id) {
        return Opened.is(id) ? Opened.uri(id) : ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }

    /** Null when the songs could not be read, which is different from a phone with no songs. */
    public static Library load(final Context c) {
        if (!allowed(c)) return null;
        String[] cols = {
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_MODIFIED
        };
        List<Track> out = new ArrayList<Track>();
        Map<String, ?> added = c.getSharedPreferences(ADDED, Context.MODE_PRIVATE).getAll();
        long stamp = 1;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " + MediaStore.Audio.Media.DURATION + ">=?",
                new String[]{String.valueOf(SHORTEST_NUMBERED_MS)}, MediaStore.Audio.Media._ID);
            if (q == null) return null;
            while (q.moveToNext()) {
                if (q.getLong(6) < SHORTEST_MS && !(q.getInt(7) % 1000 > 0 && !Track.clean(q.getString(3), "").isEmpty() && !q.getString(3).equals(Groups.folderName(String.valueOf(q.getString(10)))))) continue;
                for (int i = 0; i < cols.length; i++) stamp = stamp * 1000003 + java.util.Objects.hashCode(q.getString(i));
                String artist = Track.clean(q.getString(2), Track.NO_ARTIST);
                int number = q.getInt(7); // disc * 1000 + track
                String folder = q.getString(10), album = Track.clean(q.getString(3), "Unknown album");
                // for a song without one Android writes the folder's name, and "Music" or "Download" is no album
                if (number % 1000 == 0 && folder != null && folder.indexOf('/') == folder.length() - 1 && album.equals(Groups.folderName(folder))) album = "Unknown album";
                Object since = added.isEmpty() ? null : added.get((folder == null ? "" : folder) + q.getString(11));
                out.add(new Track(q.getLong(0), Track.clean(q.getString(1), Track.clean(q.getString(11), "Untitled")), artist,
                    album, Track.clean(q.getString(4), artist), q.getLong(5),
                    q.getLong(6), number / 1000, number % 1000, q.getInt(8), since instanceof Long ? Math.min((Long) since, q.getLong(9)) : q.getLong(9), folder == null ? "" : folder, String.valueOf(q.getString(11))));
            }
        } catch (RuntimeException e) { // the storage can be missing or locked while the phone starts
            android.util.Log.w("Octave", "Could not read the songs", e);
            return null;
        } finally {
            if (q != null) q.close();
        }
        Set<String> split = split(c);
        Editions e = Editions.of(Groups.joined(out), split, new Editions.Rates() { @Override public Map<Long, Integer> kbps() { return rates(c); } });
        Singers.of(e.tracks);
        Library l = new Library(Groups.byTitle(e.tracks));
        l.editions = e;
        l.stamp = stamp * 1000003 + split.hashCode();
        l.groups(Groups.ALBUM); // here, because with thousands of songs it would hold up the screen
        l.groups(Groups.ARTIST);
        l.topFolders();
        l.newest();
        for (Track t : l.tracks) t.plainAlbum();
        return l;
    }

    private static Map<Long, Integer> rates(Context c) {
        Map<Long, Integer> out = new HashMap<Long, Integer>();
        try (Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.BITRATE}, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null)) {
            while (q != null && q.moveToNext()) out.put(q.getLong(0), q.getInt(1) / 1000);
        } catch (RuntimeException e) { android.util.Log.w("Octave", "No bit rates", e); } // the kind of file still says something
        return out;
    }

    /** The albums the person took apart, by {@link Editions.Same#key}. */
    private static Set<String> split(Context c) { return new HashSet<String>(c.getSharedPreferences("editions", Context.MODE_PRIVATE).getStringSet("split", new HashSet<String>())); }
    /** Counts from the next time the songs are read. */
    static void split(Context c, String key, boolean on) {
        Set<String> all = split(c);
        if (on) all.add(key); else all.remove(key);
        c.getSharedPreferences("editions", Context.MODE_PRIVATE).edit().putStringSet("split", all).apply();
    }
}
