package com.ev.octave;

import android.content.Context;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Android Auto shows: Playlists, Songs, Albums and Artists, with Shuffle on top of every list of songs.
 * A list longer than {@link #MOST} is cut into parts, by letter where it is in order, so that every song can be reached.
 * A song's id is the list it is in, a bar and the song, so the rest of that list plays after it.
 */
final class CarMenu {
    static final String PLAYLISTS = "playlists", SONGS = "songs", ALBUMS = "albums", ARTISTS = "artists";
    private static final String AUTO = "auto:", LIST = "list:", ALBUM = "album:", ARTIST = "artist:", SHUFFLE = "shuffle";
    static final String FAVORITES = AUTO + 0;
    /** A list that is too long: the first and the last place, then the list's own id. */
    private static final String PART = "part:";
    /** As many as one list in the car gets. */
    private static final int MOST = 500;
    /** Android Auto's names for how it draws a list: rows, or a grid of covers. */
    private static final String BROWSE_AS = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", PLAY_AS = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT";
    private static final int ROWS = 1, GRID = 2;

    static final class Pick {
        final List<Track> songs;
        /** -1 starts anywhere, shuffled. */
        final int start;
        Pick(List<Track> songs, int start) { this.songs = songs; this.start = start; }
    }

    private final Context c;
    private final Library library;
    private final Store store;
    CarMenu(Context c, Library library, Store store) { this.c = c; this.library = library; this.store = store; }

    static String id(String list, long song) { return list + "|" + song; }

    static Bundle styles() {
        Bundle b = new Bundle();
        b.putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true);
        b.putInt(BROWSE_AS, ROWS);
        b.putInt(PLAY_AS, ROWS);
        return b;
    }

    /** The songs of a list, or null when there is no such list. */
    private List<Track> songs(String list) {
        if (library == null) return null;
        try {
            if (list.equals(SONGS)) return library.tracks;
            if (list.startsWith(AUTO)) return store.auto(library, Integer.parseInt(list.substring(AUTO.length())));
            if (list.startsWith(LIST)) {
                Store.Playlist p = store.playlist(Long.parseLong(list.substring(LIST.length())));
                return p == null ? null : library.find(p.keys);
            }
        } catch (NumberFormatException e) { return null; }
        boolean album = list.startsWith(ALBUM);
        if (!album && !list.startsWith(ARTIST)) return null;
        String id = list.substring((album ? ALBUM : ARTIST).length());
        Groups.Group g = library.group(album ? Groups.ALBUM : Groups.ARTIST, id);
        return g == null ? null : g.songs();
    }

    /** What Shuffle all plays: with all songs on show, not the albums and folders that are left out. */
    private List<Track> shuffled(String list, List<Track> all) { return list.equals(SONGS) ? store.apart.mix(library, all) : all; }

    Pick pick(String id) {
        int bar = id == null ? -1 : id.lastIndexOf('|');
        if (bar < 0) return null;
        List<Track> all = songs(id.substring(0, bar));
        if (all == null || all.isEmpty()) return null;
        String song = id.substring(bar + 1);
        if (song.equals(SHUFFLE)) return new Pick(shuffled(id.substring(0, bar), all), -1);
        for (int i = 0; i < all.size(); i++) if (song.equals(String.valueOf(all.get(i).id))) return new Pick(all, i);
        return null;
    }

    List<MediaBrowser.MediaItem> children(String parent) {
        int from = 0, to = Integer.MAX_VALUE;
        boolean part = parent.startsWith(PART);
        if (part) {
            String[] p = parent.split(":", 4);
            try { from = Integer.parseInt(p[1]); to = Integer.parseInt(p[2]); parent = p[3]; }
            catch (RuntimeException e) { return new ArrayList<MediaBrowser.MediaItem>(); }
        }
        List<MediaBrowser.MediaItem> out = new ArrayList<MediaBrowser.MediaItem>();
        if (parent.equals(PlayerService.ROOT)) {
            folder(out, PLAYLISTS, "Playlists", null, icon(R.drawable.ic_list), ROWS);
            folder(out, SONGS, "Songs", null, icon(R.drawable.ic_note), ROWS);
            folder(out, ALBUMS, "Albums", null, icon(R.drawable.ic_disc), GRID);
            folder(out, ARTISTS, "Artists", null, icon(R.drawable.ic_person), ROWS);
        } else if (library == null) {
            return out;
        } else if (parent.equals(PLAYLISTS)) {
            for (int i : new int[]{0, 3}) list(out, AUTO + i, Store.AUTO[i], store.auto(library, i)); // favorites and what was on last, in reach at the wheel
            for (Store.Playlist p : store.playlists()) list(out, LIST + p.id, p.name, library.find(p.keys));
            for (int i : new int[]{1, 2}) list(out, AUTO + i, Store.AUTO[i], store.auto(library, i));
        } else if (parent.equals(ALBUMS) || parent.equals(ARTISTS)) {
            boolean album = parent.equals(ALBUMS);
            List<Groups.Group> all = library.groups(album ? Groups.ALBUM : Groups.ARTIST);
            if (!part && all.size() > MOST) {
                List<String> names = new ArrayList<String>(all.size());
                for (Groups.Group g : all) names.add(g.name);
                parts(out, parent, names, true, album ? "album" : "artist", album ? GRID : ROWS);
                return out;
            }
            for (Groups.Group g : cut(all, from, to)) {
                folder(out, (album ? ALBUM : ARTIST) + g.id, g.name, g.sub, CoverProvider.uri(g.tracks.get(0).id), ROWS);
            }
        } else {
            List<Track> all = songs(parent);
            if (all == null || all.isEmpty()) return out;
            if (all.size() > 1 && !part) out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(parent + "|" + SHUFFLE).setTitle("Shuffle all")
                .setSubtitle(Groups.count(shuffled(parent, all).size(), "song")).setIconUri(icon(R.drawable.ic_shuffle)).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            if (!part && all.size() > MOST) {
                List<String> names = new ArrayList<String>(all.size());
                for (Track t : all) names.add(t.title);
                parts(out, parent, names, parent.equals(SONGS), "song", ROWS);
                return out;
            }
            for (Track t : cut(all, from, to)) {
                out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(id(parent, t.id)).setTitle(t.title).setSubtitle(t.artist)
                    .setIconUri(CoverProvider.uri(t.id)).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            }
        }
        return out;
    }

    /** The songs may have changed since the car was told about the parts. */
    private static <T> List<T> cut(List<T> all, int from, int to) {
        to = Math.min(all.size(), to);
        from = Math.max(0, from);
        return from >= to ? new ArrayList<T>() : all.subList(from, to);
    }

    /** "A to C", "D to F"; "S" twice, with the names it goes from and to, when one letter alone is too long; "1 to 500" for lists in another order. */
    private void parts(List<MediaBrowser.MediaItem> out, String list, List<String> names, boolean sorted, String thing, int inside) {
        int n = names.size();
        for (int from = 0, to; from < n; from = to) {
            to = Math.min(n, from + MOST);
            boolean split = false;
            if (sorted && to < n) {
                int back = to;
                while (back > from && letter(names.get(back - 1)).equals(letter(names.get(to)))) back--;
                if (back > from) to = back;
            }
            String a = letter(names.get(from)), b = letter(names.get(to - 1)), name = !sorted ? Groups.number(from + 1) + " to " + Groups.number(to) : a.equals(b) ? a : a + " to " + b;
            if (sorted && a.equals(b)) split = from > 0 && letter(names.get(from - 1)).equals(a) || to < n && letter(names.get(to)).equals(a);
            folder(out, PART + from + ":" + to + ":" + list, name, split ? names.get(from) + " to " + names.get(to - 1) : Groups.count(to - from, thing),
                icon(list.equals(ARTISTS) ? R.drawable.ic_person : list.equals(ALBUMS) ? R.drawable.ic_disc : R.drawable.ic_note), inside);
        }
    }

    private static String letter(String name) {
        String s = Groups.plain(name);
        int c = s.isEmpty() ? '#' : s.codePointAt(0);
        return Character.isLetter(c) ? new String(Character.toChars(Character.toUpperCase(c))) : "#";
    }

    // ---------- "Play Night Ferry" ----------

    /**
     * What was asked for out loud, best guess first. An album plays in its own order. The assistant sometimes says in x whether an
     * artist, an album or a playlist was meant. Null when any music will do: "some music".
     */
    List<Track> spoken(String words, Bundle x) {
        single = false;
        List<Track> t = asked(words, x);
        if (!t.isEmpty() || library == null) return t;
        // "songs by Marlow Quay", "some Marlow Quay", "the album Night Ferry", "Marlow Quay radio"
        String less = Groups.plain(words.trim()).replaceAll("^(?:please )?(?:play )?(?:me )?(?:(?:some|all|the|my|any) )*(?:(?:songs?|music|tracks?|albums?|artists?|playlists?|something|anything|everything)(?: (?:by|from|of|called|named))? )?(?:the (?=\\S+ (?:radio|playlist|album)$))?", "").replaceAll(" (?:radio|mix|playlist|album|songs?|music|please)$", "").trim();
        if (less.matches("(?:songs?|music|tracks?|something|anything|everything)?")) return null;
        return less.equals(Groups.plain(words.trim())) ? t : asked(less, x);
    }

    /** After {@link #spoken}: a song was meant, and not an album, an artist or a playlist. */
    boolean single;

    private List<Track> asked(String words, Bundle x) {
        List<Track> none = new ArrayList<Track>();
        if (library == null) return none;
        String w = Groups.plain(words.trim()), focus = said(x, MediaStore.EXTRA_MEDIA_FOCUS), artist = said(x, MediaStore.EXTRA_MEDIA_ARTIST), album = said(x, MediaStore.EXTRA_MEDIA_ALBUM);
        if (focus.equals(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE) && !artist.isEmpty()) {
            List<Track> t = group(Groups.ARTIST, artist, "");
            if (!t.isEmpty()) return t;
        }
        if (focus.equals(MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE) && !album.isEmpty()) {
            List<Track> t = group(Groups.ALBUM, album, artist);
            if (!t.isEmpty()) return t;
        }
        for (Store.Playlist p : store.playlists()) if (Groups.plain(p.name).equals(w)) {
            List<Track> t = library.find(p.keys);
            if (!t.isEmpty()) return t;
        }
        for (int i = 0; i < Store.AUTO.length; i++) if (Groups.plain(Store.AUTO[i]).equals(w)) {
            List<Track> t = store.auto(library, i);
            if (!t.isEmpty()) return t;
        }
        List<Track> found = Groups.search(library.tracks, w);
        if (!found.isEmpty() && found.get(0).plainTitle().equals(w)) { single = true; return found; }
        List<Track> whole = group(Groups.ALBUM, w, "");
        if (whole.isEmpty()) whole = group(Groups.ARTIST, w, "");
        int by = w.lastIndexOf(" by ");
        if (whole.isEmpty() && found.isEmpty() && by > 0) { // "Harbour Lights by Marlow Quay"
            String what = w.substring(0, by).trim(), who = w.substring(by + 4).trim();
            found = Groups.search(library.tracks, what + " " + who);
            if (found.isEmpty() || !found.get(0).plainTitle().equals(what)) whole = group(Groups.ALBUM, what, who);
        }
        if (!whole.isEmpty() || found.isEmpty()) return whole;
        // all from one album whose name has the words: in the album's own order
        String bare = Groups.bare(w).trim();
        boolean one = !bare.isEmpty() && found.get(0).bareAlbum().contains(bare);
        for (Track t : found) one &= t.albumId == found.get(0).albumId;
        Groups.Group g = one ? library.group(Groups.ALBUM, Groups.idOf(Groups.ALBUM, found.get(0))) : null;
        single = g == null;
        return g == null ? found : g.tracks;
    }

    /** One name, however it was tagged: without "the" in front or behind, and an album without "(Deluxe Edition)" and such. */
    private static String same(int kind, String name) {
        String n = Groups.bare(Groups.plain(kind == Groups.ALBUM ? Match.edition(name) : name)).trim();
        return n.startsWith("the ") ? n.substring(4) : n.endsWith(" the") ? n.substring(0, n.length() - 4) : n;
    }

    /** What was asked for. Some only name the parts: a song, an album, an artist or a playlist. */
    static String words(String query, Bundle x) {
        if (query != null && !query.trim().isEmpty()) return query.trim();
        String what = said(x, MediaStore.EXTRA_MEDIA_TITLE), who = said(x, MediaStore.EXTRA_MEDIA_ARTIST);
        if (what.isEmpty()) what = said(x, MediaStore.EXTRA_MEDIA_ALBUM);
        if (what.isEmpty()) what = said(x, MediaStore.EXTRA_MEDIA_PLAYLIST);
        return what.isEmpty() ? who : who.isEmpty() ? what : what + " by " + who;
    }

    private static String said(Bundle x, String key) {
        String s = x == null ? null : x.getString(key);
        return s == null ? "" : s.trim();
    }

    /** The songs of the album or artist with exactly this name; an album by someone, if that was said. */
    private List<Track> group(int kind, String name, String by) {
        String n = Groups.plain(name), who = Groups.plain(by);
        for (Groups.Group g : library.groups(kind)) {
            if (kind == Groups.ARTIST || !g.plain.equals(n)) continue;
            boolean theirs = who.isEmpty();
            for (Track t : g.tracks) theirs = theirs || t.plainArtist().contains(who) || Groups.plain(t.albumArtist).contains(who);
            if (theirs) return g.tracks;
        }
        // the same name written another way, and the songs with a guest
        String loose = same(kind, name);
        List<Track> out = new ArrayList<Track>(), guests = new ArrayList<Track>();
        if (loose.isEmpty()) return out;
        for (Groups.Group g : library.groups(kind)) {
            if (kind == Groups.ALBUM) {
                if (!same(kind, g.name).equals(loose)) continue;
                boolean theirs = who.isEmpty();
                for (Track t : g.tracks) theirs = theirs || t.plainArtist().contains(who) || Groups.plain(t.albumArtist).contains(who);
                if (theirs) return g.tracks;
            } else if (same(kind, g.name).equals(loose)) { out.addAll(g.tracks); guests.addAll(g.others); }
        }
        if (kind == Groups.ALBUM) return out;
        // songs with a guest, or by two together: after their own, and alone when both names were said
        Map<String, Integer> names = new HashMap<String, Integer>();
        List<Track> both = new ArrayList<Track>();
        Set<Track> had = new HashSet<Track>(out);
        had.addAll(guests);
        for (Track t : library.tracks) {
            if (had.contains(t) || t.twin != null) continue;
            Integer fits = names.get(t.artist);
            if (fits == null) {
                fits = same(kind, t.artist).equals(loose) ? 2 : 0;
                if (fits == 0) for (String one : t.artist.split("(?i)\\s*(?:[,;/&+(]|\\b(?:feat|ft|featuring|with|and|x|vs)\\b\\.?)\\s*")) if (same(kind, one).equals(loose)) fits = 1;
                names.put(t.artist, fits);
            }
            if (fits == 2) both.add(t); else if (fits == 1) guests.add(t);
        }
        if (out.isEmpty()) return both;
        out.addAll(both);
        out.addAll(guests);
        return out;
    }

    private void list(List<MediaBrowser.MediaItem> out, String id, String name, List<Track> songs) {
        if (!songs.isEmpty()) folder(out, id, name, Groups.count(songs.size(), "song"), CoverProvider.uri(songs.get(0).id), ROWS);
    }

    private void folder(List<MediaBrowser.MediaItem> out, String id, String name, String sub, Uri icon, int inside) {
        Bundle x = new Bundle();
        x.putInt(BROWSE_AS, inside);
        x.putInt(PLAY_AS, ROWS);
        out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(name).setSubtitle(sub).setIconUri(icon).setExtras(x).build(), MediaBrowser.MediaItem.FLAG_BROWSABLE));
    }

    private Uri icon(int res) { return Uri.parse("android.resource://" + c.getPackageName() + "/" + res); }
}
