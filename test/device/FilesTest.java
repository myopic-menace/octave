package com.ev.octave;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

/** Deletes, renames and moves real files in a folder that stands in for the phone's storage, from the screens on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class, FilesTest.Storage.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FilesTest {
    @Implements(android.os.Environment.class)
    public static class Storage extends ShadowEnvironment {
        static boolean allowed;
        @Implementation protected static boolean isExternalStorageManager() { return allowed; }
    }

    /** Opens the app and takes the pictures. */
    private final ScreensTest s = new ScreensTest();
    private MainActivity a;
    private void idle(long ms) { s.idle(ms); }
    private void shot(String name) throws Exception { s.shot(name); }
    private static View words(View v, String w) { return ScreensTest.words(v, w); }
    @After public void after() throws Exception { s.after(); }

    static File root;
    /** What Android's list knows: by path, the number, when it was added, title and artist. It only learns of files when told to look. */
    static final Map<String, Object[]> KNOWN = new TreeMap<String, Object[]>();
    static long next;

    public static class Phone extends PlayerServiceTest.Songs {
        @Override public Cursor query(Uri u, String[] cols, String w, String[] a, String s) {
            MatrixCursor c = new MatrixCursor(cols);
            for (Map.Entry<String, Object[]> e : KNOWN.entrySet()) {
                File f = new File(e.getKey());
                Object[] k = e.getValue(), row = new Object[cols.length];
                for (int i = 0; i < cols.length; i++) {
                    String n = cols[i];
                    row[i] = n.equals("_id") ? k[0] : n.equals(MediaStore.Audio.Media.DATA) ? e.getKey() : n.equals(MediaStore.Audio.Media.DATE_ADDED) ? k[1] : n.equals("title") ? k[2] : n.equals("artist") ? k[3]
                        : n.equals("album") ? "Glass Orchard" : n.equals("album_id") ? 3L : n.equals("duration") ? 200000L : n.equals(MediaStore.Audio.Media.RELATIVE_PATH) ? f.getParent().substring(root.getPath().length() + 1) + "/"
                        : n.equals(MediaStore.Audio.Media.DISPLAY_NAME) ? f.getName() : n.equals(MediaStore.Audio.Media.DATE_MODIFIED) ? k[1] : null;
                }
                c.addRow(row);
            }
            return c;
        }
    }

    static void look(Collection<String> paths) {
        for (String p : paths) {
            File f = new File(p);
            if (!f.exists()) { KNOWN.remove(p); continue; }
            String title = f.getName(), artist = "<unknown>";
            try { String[] t = Tags.read(f); if (t[0] != null) title = t[0]; if (t[1] != null) artist = t[1]; } catch (IOException e) { /* no tags */ }
            Object[] was = KNOWN.get(p);
            KNOWN.put(p, new Object[]{was == null ? ++next : was[0], was == null ? 1000 + next : was[1], title, artist});
        }
    }

    static File song(String path, String title, String artist) throws IOException {
        File f = new File(root, path);
        f.getParentFile().mkdirs();
        byte[] b = new byte[417 * 6];
        for (int i = 0; i < 6; i++) { b[i * 417] = (byte) 0xFF; b[i * 417 + 1] = (byte) 0xFB; b[i * 417 + 2] = (byte) 0x90; b[i * 417 + 40] = (byte) path.hashCode(); }
        Files.write(f.toPath(), b);
        if (title != null) Tags.write(f, new boolean[]{true, true, false, false, false, false}, new String[]{title, artist, null, null, null, null}, Tags.KEEP);
        look(Collections.singleton(f.getPath()));
        return f;
    }

    static void gather(File d, List<String> out) { for (File f : d.listFiles()) if (f.isDirectory()) { out.add(f.getPath().substring(root.getPath().length() + 1) + "/"); gather(f, out); } else out.add(f.getPath().substring(root.getPath().length() + 1)); }
    static List<String> all() { List<String> l = new ArrayList<String>(); gather(root, l); Collections.sort(l); return l; }

    @Before public void storage() throws Exception {
        root = Files.createTempDirectory("storage").toFile();
        KNOWN.clear(); next = 0; FileJob.now = null;
        FileJob.scanner = new FileJob.Scanner() { @Override public void scan(Context c, Collection<String> paths) { look(paths); } };
        song("Music/HQ/Glass Orchard/01_harbour_lights_(Official_Video).mp3", "harbour lights (Official Video)", "Hollis and Wren");
        song("Music/HQ/Glass Orchard/02_low_pressure.mp3", "low_pressure", "Hollis and Wren");
        song("Music/HQ/Glass Orchard/03_kite_string_[320kbps].mp3", "kite string [320kbps]", "Hollis and Wren");
        song("Music/HQ/Live/Night one/kite string.mp3", "kite string", "Hollis and Wren");
        song("Music/HQ/Live/Night one/FIRST FROST (Lyrics).mp3", "FIRST FROST (Lyrics)", "Ines Vale");
        song("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3", null, null);
        song("Music/HQ/Teodor Lind - Windfall.mp3", "Windfall", "Teodor Lind");
        byte[] art = new byte[500]; art[0] = (byte) 0xFF; art[1] = (byte) 0xD8;
        Files.write(new File(root, "Music/HQ/Glass Orchard/cover.jpg").toPath(), art);
    }

    void begin() {
        s.open(true, false);
        a = s.a;
        Robolectric.setupContentProvider(Phone.class, "media");
        a.player.reload(); idle(1500);
        Assert.assertEquals(7, a.player.library().tracks.size());
        allow(true);
    }
    static void allow(boolean on) { Storage.allowed = on; }
    /** Until the job is over and the songs were read again. */
    void finish() { for (int i = 0; i < 100 && FileJob.now != null; i++) idle(20); Assert.assertNull(FileJob.now); idle(600); }
    Track titled(String t) { for (Track x : a.player.library().tracks) if (x.title.equals(t)) return x; throw new AssertionError(t + " in " + a.player.library().tracks); }
    Track at(String key) { Track t = a.player.library().find(key); Assert.assertNotNull(key, t); return t; }
    void tap(View in, String word) { View v = words(in, word); Assert.assertNotNull(word, v); while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); idle(900); }

    @Test public void tidyAndBack() throws Exception {
        begin();
        List<String> was = all();
        Track kite = at("Music/HQ/Live/Night one/kite string.mp3"), low = titled("low_pressure"), wind = titled("Windfall");
        long added = kite.addedSec;
        Store.Playlist p = a.store.create("Mine");
        a.store.setSongs(p, Arrays.asList(kite.key, low.key, wind.key));
        a.store.setFavorite(kite.key, true);
        a.store.played(low.key); a.store.played(low.key);
        a.playAll(Arrays.asList(low, kite, wind), 1, false); idle(500);
        a.player.pause(false); // the turning record makes the test's clock run, and the note would be gone
        Menus.settings(a); idle(500);
        Assert.assertNull(words(Sheet.current.panel, "Undo the last tidy up"));
        tap(Sheet.current.panel, "Tidy up music"); idle(500);
        Assert.assertTrue(a.front() instanceof TidyPage);
        shot("tidy");
        Assert.assertNotNull(words(a.front(), "6 songs to change, 1 fine already"));
        allow(false);
        tap(a.front(), "Change 6 songs");
        Assert.assertEquals("nothing happens before Android's switch", was, all());
        shot("tidy-ask");
        Sheet.dismissCurrent(); idle(900);
        allow(true);
        tap(a.front(), "Change 6 songs"); finish();
        shot("tidy-note");
        Assert.assertEquals(Arrays.asList("Music/", "Music/HQ/", "Music/HQ/Glass Orchard/", "Music/HQ/Glass Orchard/cover.jpg", "Music/HQ/Hollis and Wren - Harbour Lights.mp3", "Music/HQ/Hollis and Wren - Kite String (2).mp3",
            "Music/HQ/Hollis and Wren - Kite String.mp3", "Music/HQ/Hollis and Wren - Low Pressure.mp3", "Music/HQ/Ines Vale - First Frost.mp3", "Music/HQ/Juno Park - Lamplighter.mp3", "Music/HQ/Teodor Lind - Windfall.mp3"), all());
        Assert.assertEquals("Harbour Lights", Tags.read(new File(root, "Music/HQ/Hollis and Wren - Harbour Lights.mp3"))[0]);
        Assert.assertTrue("the folder's picture came along", Tags.pictured(new File(root, "Music/HQ/Hollis and Wren - Harbour Lights.mp3")));
        Assert.assertEquals("Juno Park", Tags.read(new File(root, "Music/HQ/Juno Park - Lamplighter.mp3"))[1]);
        Track kite2 = at("Music/HQ/Hollis and Wren - Kite String (2).mp3");
        Assert.assertNotEquals("Android gave it a new number", kite.id, kite2.id);
        Assert.assertEquals("still the same song", kite2.id, a.player.current().id);
        Assert.assertEquals(3, a.player.queue.size());
        Assert.assertEquals("not a new song", added, kite2.addedSec);
        Assert.assertTrue(a.store.favorite(kite2.key));
        Assert.assertEquals(Arrays.asList(kite2.key, "Music/HQ/Hollis and Wren - Low Pressure.mp3", wind.key), p.keys);
        Assert.assertEquals("Low Pressure", a.songsOf(2).get(0).title);
        // the same after the store was read from the disk again
        java.lang.reflect.Constructor<Store> make = Store.class.getDeclaredConstructor(Context.class); make.setAccessible(true);
        Store again = make.newInstance(a);
        Assert.assertEquals(p.keys, again.playlists().get(0).keys);
        again.close();
        tap(a.screen, "Undo"); finish();
        Assert.assertEquals(was, all());
        Track back = at(kite.key);
        Assert.assertEquals("kite string", back.title); Assert.assertEquals(added, back.addedSec);
        Assert.assertEquals(back.id, a.player.current().id); Assert.assertTrue(a.store.favorite(kite.key));
        Assert.assertEquals(Arrays.asList(kite.key, low.key, wind.key), p.keys);
        Assert.assertFalse(Tags.pictured(new File(root, low.key))); Assert.assertNull(Tags.read(new File(root, "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3"))[1]);
        Assert.assertFalse(FileJob.undoable(a));
    }

    @Test public void skipOneAndUndoFromSettings() throws Exception {
        begin();
        List<String> was = all();
        a.openTidy(); idle(900);
        tap(a.front(), "HQ / Hollis and Wren - Low Pressure.mp3");
        shot("tidy-skip");
        tap(a.front(), "Change 5 songs"); finish();
        Assert.assertTrue(new File(root, "Music/HQ/Glass Orchard/02_low_pressure.mp3").exists());
        idle(12000);
        Assert.assertNull("the note is gone", words(a.screen, "Undo"));
        // one of them is deleted before the undo; the others still go back
        Assert.assertTrue(new File(root, "Music/HQ/Ines Vale - First Frost.mp3").delete());
        Menus.settings(a); idle(500);
        tap(Sheet.current.panel, "Undo the last tidy up"); finish();
        was.remove("Music/HQ/Live/Night one/FIRST FROST (Lyrics).mp3");
        Assert.assertEquals(was, all());
    }

    @Test public void onlyOneFolderAndOnlyNames() throws Exception {
        begin();
        a.openTidy(); idle(900);
        tap(a.front(), "All music"); shot("tidy-where");
        tap(Sheet.current.panel, "HQ / Live");
        tap(a.front(), "Out of subfolders");
        shot("tidy-names");
        tap(a.front(), "Change 2 songs"); finish();
        Assert.assertTrue(new File(root, "Music/HQ/Live/Night one/Hollis and Wren - Kite String.mp3").exists());
        Assert.assertTrue(new File(root, "Music/HQ/Glass Orchard/02_low_pressure.mp3").exists());
    }

    @Test public void neverWritesOver() throws Exception {
        File other = new File(root, "Music/HQ/Hollis and Wren - Low Pressure.mp3");
        Files.write(other.toPath(), new byte[]{1, 2, 3}); // Android doesn't know this one
        begin();
        a.openTidy(); idle(900);
        tap(a.front(), "Change 6 songs"); finish();
        Assert.assertEquals(3, other.length());
        Assert.assertTrue(new File(root, "Music/HQ/Hollis and Wren - Low Pressure (2).mp3").exists());
        Assert.assertEquals("Low Pressure", at("Music/HQ/Hollis and Wren - Low Pressure (2).mp3").title);
    }

    // ---------- Find artwork ----------

    static final List<String> ASKED = Collections.synchronizedList(new ArrayList<String>());
    static byte[] cover(String name) throws IOException {
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(ScreensTest.COVERS + "/cover-" + name + ".png");
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o); return o.toByteArray();
    }
    /** In the shape of MusicBrainz's own example. */
    static String recording(String title, String who, long ms, String... albums) {
        StringBuilder r = new StringBuilder("{\"id\":\"026fa041-3917-4c73-9079-ed16e36f20f8\",\"score\":\"100\",\"title\":\"" + title + "\",\"length\":" + ms + ",\"artist-credit\":[{\"artist\":{\"id\":\"6f1a58bf-9b1b-49cf-a44a-6cefad7ae04f\",\"name\":\"" + who + "\",\"sort-name\":\"x\"}}],\"releases\":[");
        for (int i = 0; i < albums.length; i++) { String[] a = albums[i].split("[|]"); r.append(i > 0 ? "," : "").append("{\"id\":\"x\",\"title\":\"" + a[0] + "\",\"status\":\"Official\",\"date\":\"" + a[1] + "\",\"release-group\":{\"id\":\"" + group(a[0]) + "\",\"primary-type\":\"Album\"},\"track-count\":12,\"media\":[{\"position\":1,\"format\":\"CD\",\"track\":[{\"id\":\"y\",\"number\":\"" + a[2] + "\",\"title\":\"" + title + "\"}]}]}"); }
        return r + "]}";
    }
    static String group(String album) { return String.format("%08x-0000-4000-8000-000000000000", album.hashCode()); }

    static void net(final boolean online) {
        ASKED.clear(); Lookup.gap = 5;
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException {
            String u = java.net.URLDecoder.decode(url, "UTF-8");
            ASKED.add(u);
            if (!online) throw new java.net.UnknownHostException("musicbrainz.org");
            if (u.startsWith("https://coverartarchive.org/release-group/")) {
                for (String[] c : new String[][]{{"Slow Weather", "slow"}, {"Glass Orchard", "orch"}, {"Paper Lanterns", "lant"}}) if (u.contains(group(c[0]))) return new Lookup.Answer(200, cover(c[1]));
                return new Lookup.Answer(404, new byte[0]);
            }
            if (ASKED.size() == 1) return new Lookup.Answer(503, new byte[0]); // busy once
            String r = u.contains("\"Lamplighter\"") ? recording("Lamplighter", "Juno Park", 201000, "Slow Weather|2021-03-05|6")
                : u.contains("\"Kite String\"") ? recording("Kite String", "Hollis and Wren", 203000, "Glass Orchard|2020|3", "Paper Lanterns|2019-01-01|11", "Night Ferry|2018|2")
                : u.contains("\"Harbour Lights\"") ? recording("Harbour Lights", "Hollis and Wren", 199000, "Glass Orchard|2020-06-01|1") : "";
            return new Lookup.Answer(200, ("{\"created\":\"2016-01-01\",\"count\":1,\"offset\":0,\"recordings\":[" + r + "]}").getBytes("UTF-8"));
        } };
    }

    @Test public void findArtwork() throws Exception {
        File kite = new File(root, "Music/HQ/Live/Night one/kite string.mp3"), lamp = new File(root, "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3"), harbour = new File(root, "Music/HQ/Glass Orchard/01_harbour_lights_(Official_Video).mp3");
        Tags.write(kite, new boolean[]{false, false, true, false, false, false}, new String[]{null, null, "My Mix", null, null, null}, Tags.KEEP);
        begin(); net(true);
        byte[][] was = {Files.readAllBytes(kite.toPath()), Files.readAllBytes(lamp.toPath())};
        String[][] tags = {Tags.read(kite), Tags.read(lamp), Tags.read(harbour)};
        List<String> files = all();
        Track playing = at("Music/HQ/Live/Night one/kite string.mp3");
        a.playAll(Arrays.asList(playing), 0, false); idle(300); a.player.pause(false);
        Menus.settings(a); idle(400);
        tap(Sheet.current.panel, "Find artwork"); shot("find-ask");
        Assert.assertEquals("nothing goes out before the tap", 0, ASKED.size());
        tap(a.front(), "Search");
        for (int i = 0; i < 200 && words(a.front(), "Stop") != null; i++) idle(20);
        shot("find");
        for (String u : ASKED) Assert.assertTrue(u, u.startsWith("https://musicbrainz.org/ws/2/recording?") || u.startsWith("https://coverartarchive.org/release-group/"));
        Assert.assertNotNull("songs without a cover, with a cover in their folder, and with extra words", words(a.front(), "Sure"));
        Assert.assertNotNull("an album that MusicBrainz doesn't know: a question", words(a.front(), "Which one is it?"));
        tap(a.front(), "Paper Lanterns"); shot("find-picked");
        View go = ScreensTest.find(a.front(), WorkPage.class).go;
        System.out.println("LOG " + ((TextView) go).getText() + " " + ASKED);
        go.performClick(); idle(500); finish(); shot("find-note");
        Assert.assertEquals("no file has another name", files, all());
        Assert.assertEquals(Arrays.asList("kite string", "Hollis and Wren", "Paper Lanterns", null, "2019", "11"), Arrays.asList(Tags.read(kite)));
        Assert.assertTrue(Tags.pictured(kite)); Assert.assertTrue(Tags.pictured(lamp));
        Assert.assertEquals("Slow Weather", Tags.read(lamp)[2]); Assert.assertEquals("Juno Park", Tags.read(lamp)[1]);
        Assert.assertFalse("its folder has a picture already", Tags.pictured(harbour)); Assert.assertEquals("Harbour Lights", Tags.read(harbour)[0]);
        Assert.assertEquals("My Mix is gone from the song only", 1, a.player.queue.size());
        tap(a.screen, "Undo"); finish();
        Assert.assertArrayEquals(tags[0], Tags.read(kite)); Assert.assertArrayEquals(tags[1], Tags.read(lamp)); Assert.assertArrayEquals(tags[2], Tags.read(harbour));
        Assert.assertFalse(Tags.pictured(kite)); Assert.assertFalse(Tags.pictured(lamp));
    }

    @Test public void findOffline() throws Exception {
        begin(); net(false);
        a.openFind(); idle(900);
        tap(a.front(), "Search"); for (int i = 0; i < 100 && words(a.front(), "Stop") != null; i++) idle(20);
        shot("find-offline");
        Assert.assertEquals(1, ASKED.size());
        net(true); tap(a.front(), "Try again"); a.back(); idle(500); // leaving ends the search
        int n = ASKED.size(); idle(1000); Assert.assertTrue(ASKED.size() <= n + 1);
    }

    @Test public void deleteSeveral() throws Exception {
        begin();
        Track low = titled("low_pressure"), kite = titled("kite string"), wind = titled("Windfall");
        a.store.setFavorite(low.key, true);
        a.playAll(Arrays.asList(low, kite, wind), 0, false); idle(500);
        s.tab(1); tap(a.front(), "Songs");
        shot("songs-select");
        tap(a.front(), "low_pressure");
        Assert.assertFalse(a.picks.on());
        ListView l = ScreensTest.find(a.front(), ListView.class);
        View row = words(l, "low_pressure"); while (!row.isLongClickable()) row = (View) row.getParent();
        row.performLongClick(); idle(600);
        tap(l, "kite string");
        shot("songs-picked");
        Assert.assertEquals(2, a.picks.songs().size());
        a.back(); Assert.assertFalse("back stops picking", a.picks.on());
        tap(l, "Select"); tap(l, "low_pressure"); tap(l, "kite string"); tap(l, "Windfall"); tap(l, "Windfall");
        tap(a.picks, "Delete");
        shot("songs-delete");
        Assert.assertNotNull(words(Sheet.current.panel, "Delete 2 songs?"));
        tap(Sheet.current.panel, "Delete"); finish();
        Assert.assertFalse(new File(root, low.key).exists()); Assert.assertFalse(new File(root, kite.key).exists());
        Assert.assertEquals(5, a.player.library().tracks.size());
        Assert.assertEquals("the music goes on with what is left", "Windfall", a.player.current().title);
        Assert.assertFalse(a.store.favorite(low.key));
        shot("songs-deleted");
        Menus.song(a, a.player.current(), null, -1); shot("song-menu");
        tap(Sheet.current.panel, "Delete from this phone");
        Assert.assertNotNull(words(Sheet.current.panel, "Delete “Windfall”?"));
        tap(Sheet.current.panel, "Cancel");
        Assert.assertTrue(new File(root, wind.key).exists());
        Menus.settings(a); shot("settings-tidy");
        Sheet.dismissCurrent(); idle(900);
        a.open(a.player.library().topFolders().get(0)); shot("folder-select");
        tap(a.front(), "Select"); shot("folder-picked");
        a.back(); a.back();
        a.open(a.player.library().groups(Groups.ALBUM).get(0)); shot("album-select");
    }
}
