package com.ev.octave;

/** One song on the phone. Plain data, so everything that sorts or queues songs can be tested on a computer. */
public final class Track {
    public final long id, albumId, durationMs, addedSec;
    /** Where the file is. Unlike the id it survives Android rebuilding its list, so favorites and playlists use it. */
    public final String key;
    public final String title, artist, album, albumArtist, folder;
    public final int disc, number, year;
    /** The kind of file, by the end of its name: "FLAC", "MP3"; empty when the name has none. */
    public final String type;

    public Track(long id, String title, String artist, String album, String albumArtist, long albumId,
                 long durationMs, int disc, int number, int year, long addedSec, String folder, String file) {
        this.id = id;
        this.key = folder + file;
        this.type = type(file);
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.albumArtist = albumArtist;
        this.albumId = albumId;
        ownAlbum = albumId;
        this.durationMs = durationMs;
        this.disc = disc;
        this.number = number;
        this.year = year;
        this.addedSec = addedSec;
        this.folder = folder;
    }

    /** The same song, on another album number and disc. */
    Track on(long album, int disc) { return new Track(id, title, artist, this.album, albumArtist, album, durationMs, disc, number, year, addedSec, folder, file()); }

    /** The number that Android gives the album this song says it is on; another one when {@link Editions} has put several together. */
    long ownAlbum() { return ownAlbum; }
    private long ownAlbum;
    /** Set by {@link Editions} for an album that is several in one: its name, the song's place on it, and the better copy that is shown in place of this one, or null. */
    String shown;
    int place;
    Track twin;
    Track in(long album, int disc, String shown, int place, Track twin) {
        Track t = on(album, disc);
        t.ownAlbum = ownAlbum;
        t.shown = shown;
        t.place = place;
        t.twin = twin;
        return t;
    }
    String plainShown() { return shown == null ? plainAlbum() : Groups.plain(shown); }

    /** Set by {@link Singers}: the artist without guests, the guests as a line, and those of them who have songs of their own. */
    String main, with;
    java.util.List<String> guests;
    String main() { return main == null ? artist : main; }
    private String plainMain;
    String plainMain() { if (plainMain == null) plainMain = main == null || main.equals(artist) ? plainArtist() : Groups.plain(main); return plainMain; }

    /** The name of its file. */
    String file() { String f = key.substring(folder.length()); return f.isEmpty() ? " " : f; }
    private String plainFile;
    String plainFile() { if (plainFile == null) plainFile = Groups.plain(file()); return plainFile; }

    /** Shown for a song that doesn't say who it is by. */
    static final String NO_ARTIST = "Unknown artist";

    /** Another app opened it; it isn't in the library, so it has no album, playlists or favorites ({@link Opened}). */
    public boolean opened() { return id < 0; }

    private String plainTitle, plainArtist, plainAlbum;
    /** The names as {@link Groups#plain} writes them, worked out once: a search compares every song at every letter. */
    String plainTitle() { if (plainTitle == null) plainTitle = Groups.plain(title); return plainTitle; }
    String plainArtist() { if (plainArtist == null) plainArtist = Groups.plain(artist); return plainArtist; }
    String plainAlbum() { if (plainAlbum == null) plainAlbum = Groups.plain(album); return plainAlbum; }

    private String bareTitle, bareArtist, bareAlbum;
    /** The same without punctuation, for a search. */
    String bareTitle() { if (bareTitle == null) bareTitle = Groups.bare(plainTitle()); return bareTitle; }
    String bareArtist() { if (bareArtist == null) bareArtist = Groups.bare(plainArtist()); return bareArtist; }
    String bareAlbum() { if (bareAlbum == null) bareAlbum = Groups.bare(plainAlbum()); return bareAlbum; }

    private static String type(String file) {
        int dot = file.lastIndexOf('.');
        String s = dot < 0 || file.length() - dot > 6 ? "" : file.substring(dot + 1).toUpperCase(java.util.Locale.ROOT);
        return s.equals("OGA") ? "OGG" : s.equals("AIF") ? "AIFF" : s.equals("WAVE") ? "WAV" : s;
    }

    /** Android writes "<unknown>" where a file has no tag. */
    public static String clean(String tag, String fallback) {
        String s = tag == null ? "" : tag.trim();
        return s.isEmpty() || s.equals("<unknown>") ? fallback : s;
    }
}
