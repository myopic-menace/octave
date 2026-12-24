package com.ev.octave;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What {@link Learn} found out about the songs: what they sound like and the words that are sung in them. All of it can be
 * found out again, so it has a file of its own that isn't backed up, away from favorites and playlists in {@link Store}. Any thread.
 */
final class Known extends SQLiteOpenHelper implements Step.Know {
    private static Known one;
    /** Song and length to {@link Feel#pack}; empty for a file this phone can't decode. */
    private final Map<String, byte[]> feels = new ConcurrentHashMap<String, byte[]>();
    /** Songs whose words were looked for, and which state their file had then. */
    private final Map<String, Long> read = new ConcurrentHashMap<String, Long>();

    static synchronized Known get(Context c) {
        if (one == null) one = new Known(c.getApplicationContext());
        return one;
    }

    private Known(Context c) {
        super(c, new File(c.getNoBackupFilesDir(), "known.db").getPath(), null, 1);
        SQLiteDatabase db = getWritableDatabase();
        Cursor q = db.rawQuery("SELECT song, data FROM feel", null);
        while (q.moveToNext()) feels.put(q.getString(0), q.getBlob(1));
        q.close();
        q = db.rawQuery("SELECT song, stamp FROM words", null);
        while (q.moveToNext()) read.put(q.getString(0), q.getLong(1));
        q.close();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE feel(song TEXT PRIMARY KEY, data BLOB NOT NULL)");
        db.execSQL("CREATE TABLE words(song TEXT PRIMARY KEY, stamp INTEGER NOT NULL, text TEXT, bare TEXT)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    /** A file that is replaced by another version of the song is listened to again. */
    private static String key(Track t) { return t.key + "|" + t.durationMs; }

    boolean heard(Track t) { return feels.containsKey(key(t)); }
    @Override public Feel feel(Track t) { return t == null ? null : Feel.unpack(feels.get(key(t))); }

    /** null when this phone can't decode the song. */
    void setFeel(Track t, Feel f) {
        byte[] b = f == null ? new byte[0] : f.pack();
        feels.put(key(t), b);
        if (t.opened()) return; // here for a moment only
        ContentValues v = new ContentValues();
        v.put("song", key(t));
        v.put("data", b);
        getWritableDatabase().replace("feel", null, v);
    }

    /** Whether the words of this song were read when its file was in this state. */
    boolean read(Track t, long stamp) { Long s = read.get(t.key); return s != null && s == stamp; }

    /** null for a song without words. */
    void setWords(Track t, long stamp, Lyrics l) {
        ContentValues v = new ContentValues();
        v.put("song", t.key);
        v.put("stamp", stamp);
        if (l != null) { v.put("text", l.text()); v.put("bare", Sung.bare(l)); }
        getWritableDatabase().replace("words", null, v);
        read.put(t.key, stamp);
    }

    int songsWithWords() {
        Cursor q = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM words WHERE text IS NOT NULL", null);
        try { return q.moveToFirst() ? q.getInt(0) : 0; } finally { q.close(); }
    }

    /** Song keys and their words, where these are sung. looked is from {@link Sung#look}. */
    List<String[]> sung(String looked, int most) {
        List<String[]> out = new ArrayList<String[]>();
        Cursor q = getReadableDatabase().rawQuery("SELECT song, text FROM words WHERE instr(bare, ?) > 0 LIMIT " + most, new String[]{looked});
        while (q.moveToNext()) out.add(new String[]{q.getString(0), q.getString(1)});
        q.close();
        return out;
    }

    /** As {@link Store#moved}: what is known goes along with a song that was renamed. The words are read again, since the file was written into. */
    void moved(List<String[]> songs) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String[] s : songs) {
                db.delete("words", "song = ?", new String[]{s[0]});
                read.remove(s[0]);
                if (s[1] == null || s.length > 3 || s[1].equals(s[0])) continue;
                byte[] b = feels.remove(s[0] + "|" + s[2]);
                if (b == null) continue;
                feels.put(s[1] + "|" + s[2], b);
                db.delete("feel", "song = ?", new String[]{s[0] + "|" + s[2]});
                ContentValues v = new ContentValues();
                v.put("song", s[1] + "|" + s[2]);
                v.put("data", b);
                db.replace("feel", null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
