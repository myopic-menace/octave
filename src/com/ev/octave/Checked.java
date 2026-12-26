package com.ev.octave;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONObject;

import java.io.File;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What Optimize library is done with, for each song and each part, so that the next run leaves it out. Done is a part that
 * was saved or turned down, one where nothing was found, and one that the song had already; never one that got no answer. It
 * counts as long as the file is the same: {@link FileJob} brings it along when Octave itself changes or moves a song, and a
 * file that something else changed is looked up again. From any thread, but the first use reads from the disk.
 */
final class Checked extends SQLiteOpenHelper {
    static final int ART = 1 << Optimize.ART, DETAILS = 1 << Optimize.DETAILS, WORDS = 1 << Optimize.WORDS;

    /** One thing to remember. */
    static final class Mark {
        final Track t;
        final int parts;
        /** A new name that was turned down, from {@link #name}; null when there was none. */
        final String no;
        Mark(Track t, int parts, String no) { this.t = t; this.parts = parts; this.no = no; }
    }

    private static final class Row {
        String stamp, no;
        int parts;
        Row(String stamp, int parts, String no) { this.stamp = stamp; this.parts = parts; this.no = no; }
    }

    /** Tests start with none. */
    static Checked one;
    private final Context c;
    /** By {@link Track#key}. */
    private final Map<String, Row> rows = new HashMap<String, Row>();

    static synchronized Checked get(Context c) { if (one == null) one = new Checked(c.getApplicationContext()); return one; }

    private Checked(Context c) {
        super(c, "checked.db", null, 1);
        this.c = c;
        Cursor q = getWritableDatabase().rawQuery("SELECT song, stamp, parts, no FROM checked", null);
        try { while (q.moveToNext()) rows.put(q.getString(0), new Row(q.getString(1), q.getInt(2), q.getString(3))); } finally { q.close(); }
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    /** Starts with what 0.19.3 and before knew, so that not everything is asked for once more. Their stamp is empty: any file will do, once. */
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE checked(song TEXT PRIMARY KEY, stamp TEXT NOT NULL, parts INTEGER NOT NULL, no TEXT)");
        Map<String, Integer> old = new HashMap<String, Integer>();
        // artwork is left out: a cover that just didn't come was not told from one that isn't there
        for (String k : c.getSharedPreferences("looked", Context.MODE_PRIVATE).getAll().keySet()) add(old, k, DETAILS);
        for (String k : c.getSharedPreferences("nowords", Context.MODE_PRIVATE).getAll().keySet()) add(old, k, WORDS);
        for (JSONObject o : FileJob.log(c, FileJob.LOG)) {
            String from = o.optString("fromKey"), to = o.optString("toKey");
            Integer was = old.get(from);
            if (was != null) add(old, to, was);
            if (o.has("picture")) add(old, to, ART);
            if (o.has("words") || o.has("beside")) add(old, to, WORDS);
        }
        for (Map.Entry<String, Integer> e : old.entrySet()) write(db, e.getKey(), new Row("", e.getValue(), null));
    }
    private static void add(Map<String, Integer> to, String key, int parts) { Integer was = to.get(key); to.put(key, was == null ? parts : was | parts); }

    private static void write(SQLiteDatabase db, String key, Row r) {
        ContentValues v = new ContentValues();
        v.put("song", key);
        v.put("stamp", r.stamp);
        v.put("parts", r.parts);
        v.put("no", r.no);
        db.replace("checked", null, v);
    }

    /** Changes when the file does, but not when it is only moved. Null when it isn't there. */
    static String stamp(File f) { long n = f.length(); return n == 0 ? null : n + "|" + f.lastModified(); }
    /** What the song would be called, whether the new title comes from its own name or from what was found. */
    static String name(Names.Change n) { return n.folder + n.file + "|" + (n.title == null ? n.t.title : n.title) + "|" + (n.artist == null ? n.t.artist : n.artist); }

    private Row row(String key, String stamp) {
        Row r = rows.get(key);
        if (r == null || stamp == null) return null;
        if (r.stamp.isEmpty()) { r.stamp = stamp; write(getWritableDatabase(), key, r); }
        return r.stamp.equals(stamp) ? r : null;
    }

    /** The parts that are done for the file as it is now. */
    synchronized int parts(String key, String stamp) { Row r = row(key, stamp); return r == null ? 0 : r.parts; }

    /** More parts are done. */
    synchronized void mark(String key, String stamp, int parts) { mark(key, stamp, parts, null); }
    private void mark(String key, String stamp, int parts, String no) {
        if (stamp == null || parts == 0 && no == null) return;
        Row r = row(key, stamp);
        if (r != null && (r.parts | parts) == r.parts && no == null) return;
        if (r == null) rows.put(key, r = new Row(stamp, 0, null));
        r.parts |= parts;
        if (no != null) r.no = no;
        write(getWritableDatabase(), key, r);
    }

    /** Many at once. stamps: of each file. */
    synchronized void mark(Map<String, String> stamps, int parts) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Map.Entry<String, String> e : stamps.entrySet()) mark(e.getKey(), e.getValue(), parts);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    /** Many at once, for the files as they are now. paths: from {@link Lookup#paths}. */
    synchronized void mark(List<Mark> all, Map<Long, String> paths) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Mark m : all) { String p = paths.get(m.t.id); if (p != null) mark(m.t.key, stamp(new File(p)), m.parts, m.no); }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    /** Octave changed the file: this is what is done now, whatever was before. */
    synchronized void changed(String key, String stamp, int parts) {
        Row r = rows.get(key);
        if (stamp == null || r == null && parts == 0) return;
        rows.put(key, r = new Row(stamp, parts, r == null ? null : r.no));
        write(getWritableDatabase(), key, r);
    }

    synchronized void moved(String from, String to) {
        if (from.equals(to)) return;
        forget(to); // a song that had this place before
        Row r = rows.get(from);
        if (r == null) return;
        forget(from);
        rows.put(to, r);
        write(getWritableDatabase(), to, r);
    }

    synchronized void forget(String key) { if (rows.remove(key) != null) getWritableDatabase().delete("checked", "song = ?", new String[]{key}); }

    /** The new names that were turned down, by song. */
    synchronized Map<String, String> names() {
        Map<String, String> out = new HashMap<String, String>();
        for (Map.Entry<String, Row> e : rows.entrySet()) if (e.getValue().no != null) out.put(e.getKey(), e.getValue().no);
        return out;
    }

    /** What is done for each of these songs. Looks at every file, so off the main thread. */
    static Map<String, Integer> all(Context c, Collection<Track> songs) {
        Checked k = get(c);
        Map<Long, String> paths = Lookup.paths(c);
        Map<String, Integer> out = new HashMap<String, Integer>();
        for (Track t : songs) { String p = paths.get(t.id); if (p != null) { int n = k.parts(t.key, stamp(new File(p))); if (n != 0) out.put(t.key, n); } }
        return out;
    }

    /** Which parts can be looked up for this song at all. */
    static int can(Track t) { return (Tags.can(t.type) ? ART | DETAILS : 0) | (Verses.who(t) != null ? WORDS : 0); }
}
