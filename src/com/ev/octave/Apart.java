package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Albums, folders and single songs that Shuffle all leaves out, such as film music. They stay in the library and play as ever when they are opened.
 * A folder counts with everything in it, so new songs there are left out too. Main thread only; {@link Store#apart} is the one there is.
 */
final class Apart {
    private final SharedPreferences p;
    /** Android's numbers of the albums, and the paths of the folders. */
    private final Set<String> albums, folders;
    /** The songs of those albums, by {@link Track#key}: an album gets another number when its name or artist is changed, its songs stay. */
    private final Set<String> songs;
    /** Songs that were left out one by one, by {@link Track#key}. */
    private final Set<String> alone;
    /** What {@link #look} found, for these songs. */
    private Library from;
    private Set<Long> out;
    private Map<Long, Groups.Group> with;

    Apart(Context c) {
        p = c.getSharedPreferences("apart", Context.MODE_PRIVATE);
        albums = read("albums");
        folders = read("folders");
        songs = read("songs");
        alone = read("alone");
    }

    private Set<String> read(String name) { return new HashSet<String>(p.getStringSet(name, new HashSet<String>())); }

    private void save() {
        p.edit().putStringSet("albums", new HashSet<String>(albums)).putStringSet("folders", new HashSet<String>(folders)).putStringSet("songs", new HashSet<String>(songs)).putStringSet("alone", new HashSet<String>(alone)).apply();
        from = null;
    }

    /** Artists are not offered, nor the folders that hold all music. */
    static boolean can(Groups.Group g) { return g.kind == Groups.ALBUM || g.kind == Groups.FOLDER && !g.id.equals(Groups.ROOT) && !g.id.equalsIgnoreCase(Groups.MUSIC); }

    /** This one was left out itself, not only the folder around it. */
    boolean has(Groups.Group g) {
        if (g.kind == Groups.FOLDER) return folders.contains(g.id);
        if (g.kind != Groups.ALBUM) return false;
        if (albums.contains(g.id)) return true;
        List<Track> all = g.all();
        int known = 0;
        for (Track t : all) {
            if (albums.contains(String.valueOf(t.ownAlbum()))) return true; // left out before it became one with its other editions
            if (songs.contains(t.key)) known++;
        }
        return known * 2 > all.size(); // one song that went to another album doesn't take that one along
    }

    /** An album or a folder that comes back brings all its songs, also those that were left out one by one. */
    void set(Groups.Group g, boolean on) {
        Set<String> s = g.kind == Groups.FOLDER ? folders : albums;
        if (on) s.add(g.id); else s.remove(g.id);
        if (g.kind == Groups.ALBUM) for (Track t : g.all()) {
            if (on) songs.add(t.key); else { songs.remove(t.key); albums.remove(String.valueOf(t.ownAlbum())); }
        }
        if (!on) for (Track t : g.all()) alone.remove(t.key);
        save();
    }

    /** This song was left out itself, not only its album or folder. */
    boolean has(Track t) { return alone.contains(t.key); }

    void set(List<Track> some, boolean on) {
        for (Track t : some) if (on) alone.add(t.key); else alone.remove(t.key);
        save();
    }

    /** The songs that were left out one by one, but for those whose album or folder is left out anyway. */
    List<Track> alone(Library l) {
        List<Track> all = new ArrayList<Track>();
        if (l == null || alone.isEmpty()) return all;
        for (Track t : l.tracks) if (has(t) && with(l, t) == null) all.add(t);
        return all;
    }

    /** The album or folder this song is left out with; null when there is none. */
    Groups.Group with(Library l, Track t) { look(l); return with.get(t.id); }

    /** The albums and folders that were left out and are on the phone now. */
    List<Groups.Group> groups(Library l) {
        List<Groups.Group> all = new ArrayList<Groups.Group>();
        if (l == null) return all;
        if (!albums.isEmpty() || !songs.isEmpty()) for (Groups.Group g : l.groups(Groups.ALBUM)) if (has(g)) all.add(g);
        if (!folders.isEmpty()) for (Groups.Group g : l.groups(Groups.FOLDER)) if (has(g)) all.add(g);
        return all;
    }

    /** The numbers of the songs that are left out. Not to be changed. */
    Set<Long> out(Library l) { look(l); return out; }

    private void look(Library l) {
        if (l == from && out != null) return;
        Map<Long, Groups.Group> in = new HashMap<Long, Groups.Group>();
        boolean learned = false;
        for (Groups.Group g : groups(l)) {
            if (g.kind == Groups.ALBUM) learned |= albums.add(g.id);
            for (Track t : g.all()) {
                if (!in.containsKey(t.id)) in.put(t.id, g);
                if (g.kind == Groups.ALBUM) learned |= songs.add(t.key);
            }
        }
        if (learned) save();
        with = in;
        out = new HashSet<Long>(in.keySet());
        if (l != null && !alone.isEmpty()) for (Track t : l.tracks) if (has(t)) out.add(t.id);
        from = l;
    }

    /** These songs without the ones that are left out. All of them when none would be left, so that the button always plays something. */
    List<Track> mix(Library l, List<Track> all) {
        Set<Long> no = out(l);
        if (no.isEmpty()) return all;
        List<Track> in = new ArrayList<Track>(all.size());
        for (Track t : all) if (!no.contains(t.id)) in.add(t);
        return in.isEmpty() ? all : in;
    }

    /** A folder around it is left out, and so all of it is. */
    boolean covers(Groups.Group g) {
        if (folders.isEmpty()) return false;
        for (Track t : g.all()) if (!inside(g.kind == Groups.FOLDER ? g.id : t.folder, g.kind == Groups.FOLDER)) return false;
        return true;
    }

    /** deeper: the folder itself doesn't count. */
    private boolean inside(String path, boolean deeper) {
        for (String f : folders) if (path.startsWith(f) && !(deeper && path.equals(f))) return true;
        return false;
    }

    /** The folders, for tidying up: a song that is in one of them stays in it. */
    Collection<String> folders() { return new ArrayList<String>(folders); }

    // ---------- Octave changed files itself ----------

    /** Songs that were renamed or moved, or are gone; as {@link Store#moved} gets them. */
    void moved(List<String[]> some) {
        boolean any = false;
        for (String[] s : some) {
            if (songs.remove(s[0])) {
                any = true;
                if (s.length == 3 && s[1] != null) songs.add(s[1]);
            }
            if (alone.remove(s[0])) {
                any = true;
                if (s[1] != null) alone.add(s[1]); // also the copy that stays
            }
        }
        if (any) save();
    }
}
