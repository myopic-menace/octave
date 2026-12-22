package com.ev.octave;

import android.content.Context;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/**
 * What Android Auto shows: Playlists, Songs, Albums and Artists, with Shuffle on top of every list of songs.
 * A song's id is the list it is in, a bar and the song, so the rest of that list plays after it.
 */
final class CarMenu {
    static final String PLAYLISTS = "playlists", SONGS = "songs", ALBUMS = "albums", ARTISTS = "artists";
    private static final String AUTO = "auto:", LIST = "list:", ALBUM = "album:", ARTIST = "artist:", SHUFFLE = "shuffle";
    /** One answer has to fit in 1 MB. */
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
        for (Groups.Group g : Groups.by(album ? Groups.ALBUM : Groups.ARTIST, library.tracks)) if (g.id.equals(id)) return g.tracks;
        return null;
    }

    Pick pick(String id) {
        int bar = id == null ? -1 : id.lastIndexOf('|');
        if (bar < 0) return null;
        List<Track> all = songs(id.substring(0, bar));
        if (all == null || all.isEmpty()) return null;
        String song = id.substring(bar + 1);
        if (song.equals(SHUFFLE)) return new Pick(all, -1);
        for (int i = 0; i < all.size(); i++) if (song.equals(String.valueOf(all.get(i).id))) return new Pick(all, i);
        return null;
    }

    List<MediaBrowser.MediaItem> children(String parent) {
        List<MediaBrowser.MediaItem> out = new ArrayList<MediaBrowser.MediaItem>();
        if (parent.equals(PlayerService.ROOT)) {
            folder(out, PLAYLISTS, "Playlists", null, icon(R.drawable.ic_list), ROWS);
            folder(out, SONGS, "Songs", null, icon(R.drawable.ic_note), ROWS);
            folder(out, ALBUMS, "Albums", null, icon(R.drawable.ic_disc), GRID);
            folder(out, ARTISTS, "Artists", null, icon(R.drawable.ic_person), ROWS);
        } else if (library == null) {
            return out;
        } else if (parent.equals(PLAYLISTS)) {
            for (Store.Playlist p : store.playlists()) list(out, LIST + p.id, p.name, library.find(p.keys));
            for (int i = 0; i < Store.AUTO.length; i++) list(out, AUTO + i, Store.AUTO[i], store.auto(library, i));
        } else if (parent.equals(ALBUMS) || parent.equals(ARTISTS)) {
            boolean album = parent.equals(ALBUMS);
            for (Groups.Group g : Groups.by(album ? Groups.ALBUM : Groups.ARTIST, library.tracks)) {
                if (out.size() == MOST) break;
                folder(out, (album ? ALBUM : ARTIST) + g.id, g.name, g.sub, CoverProvider.uri(g.tracks.get(0).id), ROWS);
            }
        } else {
            List<Track> all = songs(parent);
            if (all == null || all.isEmpty()) return out;
            if (all.size() > 1) out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(parent + "|" + SHUFFLE).setTitle("Shuffle all")
                .setSubtitle(Groups.count(all.size(), "song")).setIconUri(icon(R.drawable.ic_shuffle)).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            for (Track t : all.subList(0, Math.min(all.size(), MOST))) {
                out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(id(parent, t.id)).setTitle(t.title).setSubtitle(t.artist)
                    .setIconUri(CoverProvider.uri(t.id)).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            }
        }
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
