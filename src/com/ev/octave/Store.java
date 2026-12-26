package com.ev.octave;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Favorites, playlists and what has been played. Songs are kept by {@link Track#key}. Kept in memory, written straight through; main thread only. */
final class Store extends SQLiteOpenHelper {
    static final class Playlist {
        final long id;
        String name;
        final List<String> keys = new ArrayList<String>();
        Playlist(long id, String name) { this.id = id; this.name = name; }
    }

    private static Store one;
    private final Context context;
    /** Song key to {times played, when last played}. */
    private final Map<String, long[]> plays = new HashMap<String, long[]>();
    /** What {@link #played} found, until the next play. */
    private List<String> most, latest;
    /** Newest first. */
    private final List<String> favorites = new ArrayList<String>();
    /** How loud a song is, by {@link #levelKey}. */
    private final Map<String, Double> levels = new HashMap<String, Double>();
    /** How strong its pitches are, packed by {@link Spectrum#pack}; empty when that can't be found out. */
    private final Map<String, byte[]> spectra = new HashMap<String, byte[]>();
    /** The sounds that stay with a song: for each pair of headphones (empty for the phone itself), by song key. */
    private final Map<String, Map<String, int[]>> sounds = new HashMap<String, Map<String, int[]>>();
    /** Where a long file was left, in milliseconds. */
    private final Map<String, Long> places = new HashMap<String, Long>();
    private final List<Playlist> lists = new ArrayList<Playlist>();
    /** What Shuffle all leaves out. */
    final Apart apart;

    static Store get(Context c) {
        if (one == null) one = new Store(c.getApplicationContext());
        return one;
    }

    private Store(Context c) {
        super(c, "octave.db", null, 5);
        context = c;
        apart = new Apart(c);
        SQLiteDatabase db = getWritableDatabase();
        Cursor q = db.rawQuery("SELECT song, times, last FROM plays", null);
        while (q.moveToNext()) plays.put(q.getString(0), new long[]{q.getLong(1), q.getLong(2)});
        q.close();
        q = db.rawQuery("SELECT song, lufs FROM levels", null);
        while (q.moveToNext()) if (!q.isNull(1)) levels.put(q.getString(0), q.getDouble(1)); // the others get another try
        q.close();
        q = db.rawQuery("SELECT song, bands FROM spectra", null);
        while (q.moveToNext()) spectra.put(q.getString(0), q.getBlob(1));
        q.close();
        q = db.rawQuery("SELECT song, pair, levels FROM sounds", null);
        while (q.moveToNext()) soundsOn(q.getString(1)).put(q.getString(0), Tone.read(q.getString(2)));
        q.close();
        q = db.rawQuery("SELECT song, at FROM places", null);
        while (q.moveToNext()) places.put(q.getString(0), q.getLong(1));
        q.close();
        q = db.rawQuery("SELECT song FROM favorites ORDER BY id DESC", null);
        while (q.moveToNext()) favorites.add(q.getString(0));
        q.close();
        Map<Long, Playlist> byId = new HashMap<Long, Playlist>();
        q = db.rawQuery("SELECT id, name FROM playlists ORDER BY id", null);
        while (q.moveToNext()) {
            Playlist p = new Playlist(q.getLong(0), q.getString(1));
            lists.add(p);
            byId.put(p.id, p);
        }
        q.close();
        q = db.rawQuery("SELECT playlist, song FROM entries ORDER BY id", null);
        while (q.moveToNext()) { Playlist p = byId.get(q.getLong(0)); if (p != null) p.keys.add(q.getString(1)); }
        q.close();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE plays(song TEXT PRIMARY KEY, times INTEGER NOT NULL, last INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE favorites(id INTEGER PRIMARY KEY AUTOINCREMENT, song TEXT UNIQUE NOT NULL)");
        db.execSQL("CREATE TABLE playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)");
        db.execSQL("CREATE TABLE entries(id INTEGER PRIMARY KEY AUTOINCREMENT, playlist INTEGER NOT NULL, song TEXT NOT NULL)");
        onUpgrade(db, 1, 5);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) db.execSQL("CREATE TABLE levels(song TEXT PRIMARY KEY, lufs REAL)");
        if (from < 3) db.execSQL("CREATE TABLE spectra(song TEXT PRIMARY KEY, bands BLOB NOT NULL)");
        if (from < 5) db.execSQL("CREATE TABLE places(song TEXT PRIMARY KEY, at INTEGER NOT NULL)");
        if (from < 4) db.execSQL("CREATE TABLE sounds(song TEXT NOT NULL, pair TEXT NOT NULL, levels TEXT NOT NULL, PRIMARY KEY(song, pair))");
    }

    void played(String key) {
        long[] p = plays.get(key);
        p = new long[]{p == null ? 1 : p[0] + 1, System.currentTimeMillis()};
        plays.put(key, p);
        most = latest = null;
        ContentValues v = new ContentValues();
        v.put("song", key);
        v.put("times", p[0]);
        v.put("last", p[1]);
        getWritableDatabase().replace("plays", null, v);
    }

    /** Song keys, the most played (or the most recent) first. */
    List<String> played(final boolean mostFirst) {
        List<String> known = mostFirst ? most : latest;
        if (known != null) return known;
        List<String> out = new ArrayList<String>(plays.keySet());
        Collections.sort(out, new Comparator<String>() { @Override public int compare(String a, String b) {
            long[] x = plays.get(a), y = plays.get(b);
            int c = mostFirst ? Long.compare(y[0], x[0]) : 0;
            return c != 0 ? c : Long.compare(y[1], x[1]);
        } });
        if (mostFirst) most = out; else latest = out;
        return out;
    }

    /** A file that is replaced by another version of the song is measured again. */
    private static String levelKey(Track t) { return t.key + "|" + t.durationMs; }

    /** In LUFS. Null when it was not measured yet, NaN when it can't be. */
    Double level(Track t) { return levels.get(levelKey(t)); }

    void setLevel(Track t, double lufs) {
        levels.put(levelKey(t), lufs);
        if (t.opened()) return; // here for a moment only
        ContentValues v = new ContentValues();
        v.put("song", levelKey(t));
        if (Double.isNaN(lufs)) v.putNull("lufs"); else v.put("lufs", lufs);
        getWritableDatabase().replace("levels", null, v);
    }

    /** Songs that were renamed or moved: old key, new key, length in milliseconds. A new key of null means the song was deleted; a fourth value, that it was a copy of the other, which gets what was its own. */
    void moved(List<String[]> songs) {
        Known.get(context).moved(songs);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String[] s : songs) if (s.length > 3) merged(db, s[0], s[1]); else if (s[1] == null) forgotten(db, s[0]); else moved(db, s[0], s[1], s[2]);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        most = latest = null;
        apart.moved(songs);
    }

    private void moved(SQLiteDatabase db, String from, String to, String ms) {
        if (from.equals(to)) return;
        forgotten(db, to); // what is left of a song that had this place before
        for (String table : new String[]{"plays", "favorites", "entries", "sounds", "places"}) rename(db, table, from, to);
        carry(plays, from, to);
        carry(places, from, to);
        int i = favorites.indexOf(from);
        if (i >= 0) favorites.set(i, to);
        for (Playlist p : lists) Collections.replaceAll(p.keys, from, to);
        for (Map<String, int[]> m : sounds.values()) carry(m, from, to);
        String a = from + "|" + ms, b = to + "|" + ms;
        for (String table : new String[]{"levels", "spectra"}) { db.delete(table, "song = ?", new String[]{b}); rename(db, table, a, b); }
        carry(levels, a, b);
        carry(spectra, a, b);
    }

    /** Favorites, playlists, plays and sounds of a copy go to the song that stays, which keeps its own where it has them. */
    private void merged(SQLiteDatabase db, String from, String to) {
        if (from.equals(to)) return;
        long[] p = plays.get(from), q = plays.get(to);
        if (p != null) {
            long[] both = {p[0] + (q == null ? 0 : q[0]), Math.max(p[1], q == null ? 0 : q[1])};
            plays.put(to, both);
            ContentValues v = new ContentValues();
            v.put("song", to);
            v.put("times", both[0]);
            v.put("last", both[1]);
            db.replace("plays", null, v);
        }
        int i = favorites.indexOf(from);
        if (i >= 0 && !favorites.contains(to)) { favorites.set(i, to); rename(db, "favorites", from, to); }
        for (Playlist l : lists) if (l.keys.contains(from) && !l.keys.contains(to)) {
            Collections.replaceAll(l.keys, from, to);
            ContentValues v = new ContentValues();
            v.put("song", to);
            db.update("entries", v, "song = ? AND playlist = " + l.id, new String[]{from});
        }
        for (Map.Entry<String, Map<String, int[]>> e : sounds.entrySet()) if (e.getValue().containsKey(from) && !e.getValue().containsKey(to)) {
            carry(e.getValue(), from, to);
            ContentValues v = new ContentValues();
            v.put("song", to);
            db.update("sounds", v, "song = ? AND pair = ?", new String[]{from, e.getKey()});
        }
        forgotten(db, from);
    }

    private static void rename(SQLiteDatabase db, String table, String from, String to) {
        ContentValues v = new ContentValues();
        v.put("song", to);
        db.update(table, v, "song = ?", new String[]{from});
    }
    private static <T> void carry(Map<String, T> m, String from, String to) { T t = m.remove(from); if (t != null) m.put(to, t); }

    private void forgotten(SQLiteDatabase db, String key) {
        for (String table : new String[]{"plays", "favorites", "entries", "sounds", "places"}) db.delete(table, "song = ?", new String[]{key});
        plays.remove(key);
        places.remove(key);
        favorites.remove(key);
        for (Playlist p : lists) p.keys.removeAll(Collections.singleton(key));
        for (Map<String, int[]> m : sounds.values()) m.remove(key);
    }

    boolean hasSpectrum(Track t) { return spectra.containsKey(levelKey(t)); }

    /** Null when it is not known. */
    double[] spectrum(Track t) {
        byte[] b = spectra.get(levelKey(t));
        return b == null || b.length == 0 ? null : Spectrum.unpack(b);
    }

    /** null when there is none; that gets another try at the next start. */
    void setSpectrum(Track t, double[] music) {
        byte[] b = music == null ? new byte[0] : Spectrum.pack(music);
        spectra.put(levelKey(t), b);
        if (music == null || t.opened()) return;
        ContentValues v = new ContentValues();
        v.put("song", levelKey(t));
        v.put("bands", b);
        getWritableDatabase().replace("spectra", null, v);
    }

    long place(String key) { Long at = places.get(key); return at == null ? 0 : at; }

    /** 0 forgets it. */
    void setPlace(String key, long at) {
        if (at == place(key)) return;
        if (at <= 0) { places.remove(key); getWritableDatabase().delete("places", "song = ?", new String[]{key}); return; }
        places.put(key, at);
        ContentValues v = new ContentValues();
        v.put("song", key);
        v.put("at", at);
        getWritableDatabase().replace("places", null, v);
    }

    private Map<String, int[]> soundsOn(String pair) {
        Map<String, int[]> m = sounds.get(pair == null ? "" : pair);
        if (m == null) sounds.put(pair == null ? "" : pair, m = new HashMap<String, int[]>());
        return m;
    }

    boolean hasSounds(String pair) { return !soundsOn(pair).isEmpty(); }

    /** The song's own sound on this pair of headphones, or null. */
    int[] sound(String song, String pair) { return soundsOn(pair).get(song); }

    /** levels = null: the song goes back to the usual sound. */
    void setSound(String song, String pair, int[] levels) {
        SQLiteDatabase db = getWritableDatabase();
        if (levels == null) {
            soundsOn(pair).remove(song);
            db.delete("sounds", "song = ? AND pair = ?", new String[]{song, pair == null ? "" : pair});
            return;
        }
        soundsOn(pair).put(song, levels.clone());
        ContentValues v = new ContentValues();
        v.put("song", song);
        v.put("pair", pair == null ? "" : pair);
        v.put("levels", Tone.write(levels));
        db.replace("sounds", null, v);
    }

    static final String[] AUTO = {"Favorites", "Recently added", "Most played", "Recently played"};

    /** The playlists that fill themselves, numbered as in {@link #AUTO}. */
    List<Track> auto(Library l, int which) {
        if (l == null) return new ArrayList<Track>();
        List<Track> t = which == 0 ? l.find(favorites()) : which == 1 ? l.newest() : l.find(played(which == 2));
        return which == 0 || t.size() <= 100 ? t : new ArrayList<Track>(t.subList(0, 100));
    }

    Playlist playlist(long id) { for (Playlist p : lists) if (p.id == id) return p; return null; }

    List<String> favorites() { return Collections.unmodifiableList(favorites); }
    boolean favorite(String key) { return favorites.contains(key); }

    void setFavorite(String key, boolean on) {
        if (on == favorite(key)) return;
        if (on) {
            favorites.add(0, key);
            ContentValues v = new ContentValues();
            v.put("song", key);
            getWritableDatabase().insert("favorites", null, v);
        } else {
            favorites.remove(key);
            getWritableDatabase().delete("favorites", "song=?", new String[]{key});
        }
    }

    List<Playlist> playlists() { return Collections.unmodifiableList(lists); }

    Playlist create(String name) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        Playlist p = new Playlist(getWritableDatabase().insertOrThrow("playlists", null, v), name);
        lists.add(p);
        return p;
    }

    void rename(Playlist p, String name) {
        p.name = name;
        ContentValues v = new ContentValues();
        v.put("name", name);
        getWritableDatabase().update("playlists", v, "id=" + p.id, null);
    }

    void delete(Playlist p) {
        lists.remove(p);
        SQLiteDatabase db = getWritableDatabase();
        db.delete("entries", "playlist=" + p.id, null);
        db.delete("playlists", "id=" + p.id, null);
    }

    void setSongs(Playlist p, List<String> keys) {
        List<String> now = new ArrayList<String>(keys);
        p.keys.clear();
        p.keys.addAll(now);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("entries", "playlist=" + p.id, null);
            insert(db, p, now);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** At the end. What is there already isn't written again, which took seconds for a long playlist. */
    void add(Playlist p, List<String> keys) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            insert(db, p, keys);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        p.keys.addAll(keys);
    }

    private static void insert(SQLiteDatabase db, Playlist p, List<String> keys) {
        for (String k : keys) {
            ContentValues v = new ContentValues();
            v.put("playlist", p.id);
            v.put("song", k);
            db.insertOrThrow("entries", null, v);
        }
    }
}
