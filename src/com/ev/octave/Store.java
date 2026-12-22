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
    /** Song key to {times played, when last played}. */
    private final Map<String, long[]> plays = new HashMap<String, long[]>();
    /** Newest first. */
    private final List<String> favorites = new ArrayList<String>();
    private final List<Playlist> lists = new ArrayList<Playlist>();

    static Store get(Context c) {
        if (one == null) one = new Store(c.getApplicationContext());
        return one;
    }

    private Store(Context c) {
        super(c, "octave.db", null, 1);
        SQLiteDatabase db = getWritableDatabase();
        Cursor q = db.rawQuery("SELECT song, times, last FROM plays", null);
        while (q.moveToNext()) plays.put(q.getString(0), new long[]{q.getLong(1), q.getLong(2)});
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
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    void played(String key) {
        long[] p = plays.get(key);
        p = new long[]{p == null ? 1 : p[0] + 1, System.currentTimeMillis()};
        plays.put(key, p);
        ContentValues v = new ContentValues();
        v.put("song", key);
        v.put("times", p[0]);
        v.put("last", p[1]);
        getWritableDatabase().replace("plays", null, v);
    }

    /** Song keys, the most played (or the most recent) first. */
    List<String> played(final boolean mostFirst) {
        List<String> out = new ArrayList<String>(plays.keySet());
        Collections.sort(out, new Comparator<String>() { @Override public int compare(String a, String b) {
            long[] x = plays.get(a), y = plays.get(b);
            int c = mostFirst ? Long.compare(y[0], x[0]) : 0;
            return c != 0 ? c : Long.compare(y[1], x[1]);
        } });
        return out;
    }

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
            for (String k : now) {
                ContentValues v = new ContentValues();
                v.put("playlist", p.id);
                v.put("song", k);
                db.insertOrThrow("entries", null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void add(Playlist p, String key) {
        List<String> all = new ArrayList<String>(p.keys);
        all.add(key);
        setSongs(p, all);
    }
}
