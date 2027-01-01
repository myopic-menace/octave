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
    final ScreensTest s = new ScreensTest();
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
            String one = u.getLastPathSegment();
            for (Map.Entry<String, Object[]> e : KNOWN.entrySet()) {
                if (one.matches("\\d+") && !one.equals(String.valueOf(e.getValue()[0]))) continue;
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
        @Override public android.os.ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
            for (Map.Entry<String, Object[]> e : KNOWN.entrySet()) if (u.getLastPathSegment().equals(String.valueOf(e.getValue()[0]))) return android.os.ParcelFileDescriptor.open(new File(e.getKey()), android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            throw new FileNotFoundException(u.toString());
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
        KNOWN.clear(); next = 0; FileJob.now = null; Optimize.now = null; Checked.one = null; Search.patience = 20; ASKED.clear(); archive = true; cut = 0;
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

    void begin() { begin(7); }
    void begin(int songs) {
        s.open(true, false);
        a = s.a;
        Robolectric.setupContentProvider(Phone.class, "media");
        a.player.reload(); idle(1500);
        Assert.assertEquals(songs, a.player.library().tracks.size());
        allow(true);
    }
    static void allow(boolean on) { Storage.allowed = on; }
    /** Until the job is over and the songs were read again. */
    void finish() { for (int i = 0; i < 100 && FileJob.now != null; i++) idle(20); Assert.assertNull(FileJob.now); idle(600); }
    Track titled(String t) { for (Track x : a.player.library().tracks) if (x.title.equals(t)) return x; throw new AssertionError(t + " in " + a.player.library().tracks); }
    Track at(String key) { Track t = a.player.library().find(key); Assert.assertNotNull(key, t); return t; }
    void tap(View in, String word) { if (Sheet.current != null && in == Sheet.current.panel) ScreensTest.unfold(word); View v = words(in, word); final ListView l = v != null ? null : ScreensTest.find(in, ListView.class); for (int i = 0; l != null && v == null && i < l.getCount(); i++) { l.setSelection(i); idle(100); v = words(in, word); } Assert.assertNotNull(word, v); while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); idle(900); if (l != null) { l.setSelection(0); idle(100); } }

    /** The circle before a song in the list of changes. */
    void leave(String song) { View v = null; ListView l = list(); for (int i = 0; v == null && i < l.getCount(); i++) { l.setSelection(i); idle(100); v = ScreensTest.said(a.front(), "Change " + song); } Assert.assertNotNull(song, v); v.performClick(); idle(900); l.setSelection(0); idle(100); }

    /** Optimize library with only these parts on, up to the list of what would change. */
    void optimize(String... parts) {
        a.openOptimize(); idle(900);
        for (String p : new String[]{"Artwork", "Details", "Lyrics", "Names and folders"}) if (!Arrays.asList(parts).contains(p)) tap(a.front(), p);
        tap(a.front(), "Start"); searched();
    }
    void searched() { for (int i = 0; i < 800 && (words(a.front(), "Stop") != null || words(a.front(), "Looking through your songs") != null); i++) idle(20); idle(400); }
    void go() { ScreensTest.find(a.front(), WorkPage.class).go.performClick(); idle(500); }
    void save(int songs) { Assert.assertNotNull("Save " + songs, words(a.front(), "Save " + Groups.count(songs, "song"))); go(); }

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
        Assert.assertNull(words(Sheet.current.panel, "Undo the last changes")); shot("settings");
        for (String gone : new String[]{"Tidy up music", "Find artwork", "Find lyrics", "Find duplicates"}) Assert.assertNull(words(Sheet.current.panel, gone));
        tap(Sheet.current.panel, "Optimize library"); idle(500);
        Assert.assertTrue(a.front() instanceof OptimizePage); shot("optimize");
        a.back(); idle(500);
        optimize("Names and folders"); shot("tidy");
        Assert.assertNotNull(words(a.front(), "6 songs get better"));
        Assert.assertEquals("names need no internet", 0, ASKED.size());
        allow(false);
        save(6);
        Assert.assertEquals("nothing happens before Android's switch", was, all());
        shot("tidy-ask");
        Sheet.dismissCurrent(); idle(900);
        allow(true);
        save(6); finish(); idle(600);
        shot("tidy-saved");
        Assert.assertNotNull("the two called Kite String", words(a.front(), "1 song has copies"));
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
        tap(a.front(), "Undo"); finish();
        Assert.assertEquals(was, all());
        Track back = at(kite.key);
        Assert.assertEquals("kite string", back.title); Assert.assertEquals(added, back.addedSec);
        Assert.assertEquals(back.id, a.player.current().id); Assert.assertTrue(a.store.favorite(kite.key));
        Assert.assertEquals(Arrays.asList(kite.key, low.key, wind.key), p.keys);
        Assert.assertFalse(Tags.pictured(new File(root, low.key))); Assert.assertNull(Tags.read(new File(root, "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3"))[1]);
        Assert.assertFalse(FileJob.undoable(a));
    }

    /** Two CDs that end up in one folder say in the song which of them it was. */
    @Test public void twoDiscs() throws Exception {
        song("Music/HQ/Twice/CD1/Ana Reed - Opening.mp3", "Opening", "Ana Reed"); song("Music/HQ/Twice/CD2/Ana Reed - Closing.mp3", "Closing", "Ana Reed");
        begin(9); List<String> was = all(); optimize("Names and folders"); save(8); finish();
        Assert.assertEquals("1", Tags.read(new File(root, "Music/HQ/Ana Reed - Opening.mp3"))[Tags.DISC]); Assert.assertEquals("2", Tags.read(new File(root, "Music/HQ/Ana Reed - Closing.mp3"))[Tags.DISC]);
        Assert.assertNull(Tags.read(new File(root, "Music/HQ/Teodor Lind - Windfall.mp3"))[Tags.DISC]);
        tap(a.front(), "Undo"); finish(); Assert.assertEquals(was, all());
        Assert.assertNull("as it was", Tags.read(new File(root, "Music/HQ/Twice/CD2/Ana Reed - Closing.mp3"))[Tags.DISC]);
    }

    @Test public void skipOneAndUndoFromSettings() throws Exception {
        begin();
        List<String> was = all();
        optimize("Names and folders");
        tap(a.front(), "Low Pressure"); idle(400); shot("tidy-open"); Assert.assertNotNull("opening it leaves it in", words(a.front(), "Save 6 songs"));
        leave("Low Pressure"); idle(400);
        shot("tidy-skip");
        save(5); finish();
        Assert.assertTrue(new File(root, "Music/HQ/Glass Orchard/02_low_pressure.mp3").exists());
        a.back(); idle(600);
        // one of them is deleted before the undo; the others still go back
        Assert.assertTrue(new File(root, "Music/HQ/Ines Vale - First Frost.mp3").delete());
        Menus.settings(a); idle(500);
        tap(Sheet.current.panel, "Undo the last changes"); finish();
        was.remove("Music/HQ/Live/Night one/FIRST FROST (Lyrics).mp3");
        Assert.assertEquals(was, all());
    }

    @Test public void onlyOneFolder() throws Exception {
        begin();
        a.openOptimize(); idle(900);
        tap(a.front(), "All music"); shot("optimize-where");
        tap(Sheet.current.panel, "HQ / Live");
        for (String p : new String[]{"Artwork", "Details", "Lyrics"}) tap(a.front(), p);
        shot("optimize-names");
        tap(a.front(), "Start"); searched();
        save(2); finish();
        Assert.assertTrue(new File(root, "Music/HQ/Live/Hollis and Wren - Kite String.mp3").exists());
        Assert.assertTrue(new File(root, "Music/HQ/Glass Orchard/02_low_pressure.mp3").exists());
    }

    @Test public void allOffIsDone() throws Exception {
        begin();
        a.openOptimize(); idle(900);
        for (String p : new String[]{"Artwork", "Details", "Lyrics", "Names and folders"}) tap(a.front(), p);
        shot("optimize-off");
        tap(a.front(), "Done"); idle(400);
        Assert.assertNull(Optimize.now); Assert.assertFalse(a.front() instanceof OptimizePage);
    }

    @Test public void neverWritesOver() throws Exception {
        File other = new File(root, "Music/HQ/Hollis and Wren - Low Pressure.mp3");
        Files.write(other.toPath(), new byte[]{1, 2, 3}); // Android doesn't know this one
        begin();
        optimize("Names and folders"); save(6); finish();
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

    /** archive: the Internet Archive answers; cut: after so many questions the connection is gone for the next three. */
    static boolean archive = true;
    static int cut;
    static File file(String path) { return new File(root, path); }

    /** What went wrong in 0.17: one picture that didn't come ended the whole search. */
    @Test public void artworkWhenTheArchiveIsDown() throws Exception {
        begin(); net(true); archive = false;
        optimize("Artwork", "Details"); shot("find-archive-down");
        Lookup l = Optimize.now.look;
        Assert.assertNull(l.trouble); Assert.assertEquals(l.total, l.done);
        Assert.assertTrue("some are without", l.bare > 0);
        go(); finish();
        Assert.assertTrue("from Deezer", Tags.pictured(file("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3")));
        Assert.assertNull("saved, so there is nothing to come back to", Optimize.now);
    }

    @Test public void searchWaitsForTheConnection() throws Exception {
        begin(); net(true); cut = 4;
        optimize("Artwork", "Details");
        Assert.assertTrue(ASKED.size() > 7);
        Assert.assertNull(Optimize.now.look.trouble);
        Assert.assertEquals(Optimize.now.look.total, Optimize.now.look.done);
    }

    void over() { for (int k = 0; k < 800 && Optimize.now.running; k++) idle(20); Assert.assertFalse(Optimize.now.running); }

    @Test public void searchGoesOnWithoutThePage() throws Exception {
        begin(); net(true);
        a.openOptimize(); idle(900);
        ShadowApplication app = Shadows.shadowOf(RuntimeEnvironment.getApplication());
        while (app.getNextStartedService() != null) { /* the player */ }
        tap(a.front(), "Names and folders"); tap(a.front(), "Start");
        Intent i = app.getNextStartedService();
        Assert.assertEquals(Steady.class.getName(), i.getComponent().getClassName());
        a.back(); idle(300);
        Assert.assertFalse(a.front() instanceof OptimizePage);
        over();
        Assert.assertNotNull("the second part began without the page too", Optimize.now.words);
        int found = Optimize.now.found();
        Assert.assertTrue(found > 1);
        a.openOptimize(); searched(); shot("find-back");
        View go = ScreensTest.find(a.front(), WorkPage.class).go; String said = ((TextView) go).getText().toString();
        Assert.assertTrue(said, said.toLowerCase().startsWith("save "));
        a.back(); idle(500);
        Optimize.now = null; // Android ended Octave
        a.openOptimize(); searched(); shot("find-remembered");
        Assert.assertEquals(found, Optimize.now.found()); Assert.assertNull(Optimize.now.trouble());
        Assert.assertFalse(Optimize.now.on[Optimize.NAMES]);
        go(); finish();
        Assert.assertTrue(Tags.pictured(file("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3")));
        a.back(); idle(500); a.openOptimize(); idle(900);
        Assert.assertNotNull("a new one", words(a.front(), "Start"));
    }

    @Test public void stopKeepsWhatWasFound() throws Exception {
        begin(); net(true);
        a.openOptimize(); idle(900); tap(a.front(), "Names and folders"); 
        View go = ScreensTest.find(a.front(), WorkPage.class).go; go.performClick(); // Start
        for (int k = 0; k < 800 && Optimize.now.found() == 0; k++) idle(5);
        shot("optimize-work");
        if (Optimize.now.running) go.performClick();
        searched();
        Assert.assertFalse(Optimize.now.running); Assert.assertNull(Optimize.now.trouble());
        int n = ASKED.size(); idle(500); Assert.assertTrue("no more questions", ASKED.size() <= n + 1);
        shot("optimize-stopped");
    }

    @Test public void staysAliveWithANote() throws Exception {
        begin(); lrclib(true);
        a.openOptimize(); idle(900); for (String p : new String[]{"Artwork", "Details", "Names and folders"}) tap(a.front(), p);
        tap(a.front(), "Start");
        org.robolectric.android.controller.ServiceController<Steady> s = Robolectric.buildService(Steady.class, new Intent()).create().startCommand(0, 1);
        if (Optimize.now.running) Assert.assertNotNull(Shadows.shadowOf(s.get()).getLastForegroundNotification());
        over();
        Assert.assertTrue("over with the search", Shadows.shadowOf(s.get()).isStoppedBySelf());
        int n = Optimize.now.found();
        a.back(); idle(500); Optimize.now = null;
        a.setIntent(new Intent().putExtra(Steady.PAGE, "optimize")); a.refresh(); searched(); // a tap on the note
        Assert.assertTrue(a.front() instanceof OptimizePage); Assert.assertEquals(n, Optimize.now.found());
        Object who = new Object(); final boolean[] stopped = {false};
        Steady.on(a, who, "x", null, new Runnable() { @Override public void run() { stopped[0] = true; } });
        s = Robolectric.buildService(Steady.class, new Intent().setAction("com.ev.octave.STOP_WORK")).create().startCommand(0, 1);
        Assert.assertTrue(stopped[0]);
        Steady.off(a, who, null);
        Assert.assertTrue(Shadows.shadowOf(s.get()).isStoppedBySelf());
    }

    /** What is said last shows, also when nothing follows it, and the note that it is ready goes once its page is open. */
    @Test public void lastWordOnTheNote() throws Exception {
        begin();
        Object who = new Object(); android.app.NotificationManager notes = a.getSystemService(android.app.NotificationManager.class);
        Steady.on(a, who, "Lyrics", "optimize", null);
        Robolectric.buildService(Steady.class, new Intent()).create().startCommand(0, 1);
        idle(2000); Steady.say(who, "5 of 9", 5, 9); Steady.say(who, "Waiting for a connection", 5, 9); idle(1500);
        Assert.assertEquals("Waiting for a connection", String.valueOf(Shadows.shadowOf(notes).getNotification(Steady.NOTE).extras.getCharSequence("android.text")));
        Steady.seen = false; Steady.off(a, who, "Ready. Tap to look at the changes."); Steady.seen = true;
        Assert.assertNotNull(Shadows.shadowOf(notes).getNotification(Steady.ENDED));
        a.openOptimize(); idle(300);
        Assert.assertNull(Shadows.shadowOf(notes).getNotification(Steady.ENDED));
    }

    /** Only words beside a song were saved, so the songs themselves are the same as before. */
    @Test public void copiesAfterOnlyWords() throws Exception {
        for (String k : new ArrayList<String>(KNOWN.keySet())) { new File(k).delete(); KNOWN.remove(k); }
        File wind = new File(root, "Music/HQ/Teodor Lind - Windfall.wav"), copy = new File(root, "Music/HQ/Live/Teodor Lind - Windfall.wav");
        for (File f : new File[]{wind, copy}) { f.getParentFile().mkdirs(); Files.write(f.toPath(), "RIFFxxxxWAVEfmt ".getBytes()); look(Collections.singleton(f.getPath())); }
        begin(2); lrclib(true);
        optimize("Lyrics"); save(2); finish(); idle(2500);
        Assert.assertTrue(Lyrics.of(wind).timed);
        Assert.assertNull("counted", words(a.front(), "Looking for copies")); Assert.assertNotNull(words(a.front(), "Look at copies")); shot("optimize-only-words");
    }

    static void net(final boolean online) {
        ASKED.clear(); Lookup.gap = 5;
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException {
            String u = java.net.URLDecoder.decode(url, "UTF-8");
            ASKED.add(u);
            if (!online || cut > 0 && ASKED.size() > cut && ASKED.size() <= cut + 3) throw new java.net.UnknownHostException("musicbrainz.org");
            if (u.startsWith("https://api.deezer.com/")) return new Lookup.Answer(200, ("{\"data\":[" + (u.contains("album:\"Slow Weather\"") ? "{\"id\":3135556,\"title\":\"Lamplighter\",\"title_short\":\"Lamplighter\",\"duration\":201,\"artist\":{\"id\":27,\"name\":\"Juno Park\"},\"album\":{\"id\":302127,\"title\":\"Slow Weather\",\"cover_big\":\"https://cdn-images.dzcdn.net/images/cover/ab/500x500-000000-80-0-0.jpg\"},\"type\":\"track\"}" : "") + "],\"total\":1}").getBytes("UTF-8"));
            if (u.startsWith("https://cdn-images.dzcdn.net/")) return new Lookup.Answer(200, cover("slow"));
            if (!archive && u.startsWith("https://coverartarchive.org/")) throw new java.net.SocketTimeoutException("archive.org");
            if (u.startsWith("https://coverartarchive.org/release-group/")) {
                for (String[] c : new String[][]{{"Slow Weather", "slow"}, {"Glass Orchard", "orch"}, {"Paper Lanterns", "lant"}}) if (u.contains(group(c[0]))) return new Lookup.Answer(200, cover(c[1]));
                return new Lookup.Answer(404, new byte[0]);
            }
            if (ASKED.size() < 13) return new Lookup.Answer(503, new byte[0]); // busy for a while, as it often is
            List<String> r = new ArrayList<String>(); // one question can be about several songs
            if (u.contains("\"Lamplighter\"")) r.add(recording("Lamplighter", "Juno Park", 201000, "Slow Weather|2021-03-05|6"));
            if (u.contains("\"Kite String\"")) r.add(recording("Kite String", "Hollis and Wren", 203000, "Glass Orchard|2020|3", "Paper Lanterns|2019-01-01|11", "Night Ferry|2018|2"));
            if (u.contains("\"Harbour Lights\"")) r.add(recording("Harbour Lights", "Hollis and Wren", 199000, "Glass Orchard|2020-06-01|1"));
            return new Lookup.Answer(200, ("{\"created\":\"2016-01-01\",\"count\":1,\"offset\":0,\"recordings\":[" + android.text.TextUtils.join(",", r) + "]}").getBytes("UTF-8"));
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
        a.openOptimize(); idle(900);
        Assert.assertEquals("nothing goes out before the tap", 0, ASKED.size());
        a.back(); idle(400);
        optimize("Artwork", "Details"); shot("find");
        for (String u : ASKED) Assert.assertTrue(u, u.startsWith("https://musicbrainz.org/ws/2/recording?") || u.startsWith("https://coverartarchive.org/release-group/") || u.startsWith("https://api.deezer.com/search?"));
        Assert.assertTrue("only recordings about as long", ASKED.get(0).contains(" AND dur:["));
        Assert.assertNotNull("an album that MusicBrainz doesn't know: a question", words(a.front(), "Which one is it?"));
        tap(a.front(), "Paper Lanterns"); idle(600); shot("find-picked");
        View go = ScreensTest.find(a.front(), WorkPage.class).go;
        System.out.println("LOG " + ((TextView) go).getText() + " " + ASKED);
        go.performClick(); idle(500); finish(); shot("find-saved");
        Assert.assertEquals("no file has another name", files, all());
        Assert.assertEquals(Arrays.asList("kite string", "Hollis and Wren", "Paper Lanterns", null, "2019", "11", null, null), Arrays.asList(Tags.read(kite)));
        Assert.assertTrue(Tags.pictured(kite)); Assert.assertTrue(Tags.pictured(lamp));
        Assert.assertEquals("Slow Weather", Tags.read(lamp)[2]); Assert.assertEquals("Juno Park", Tags.read(lamp)[1]);
        Assert.assertFalse("its folder has a picture already", Tags.pictured(harbour)); Assert.assertEquals("Harbour Lights", Tags.read(harbour)[0]);
        Assert.assertEquals("My Mix is gone from the song only", 1, a.player.queue.size());
        tap(a.front(), "Undo"); finish();
        Assert.assertArrayEquals(tags[0], Tags.read(kite)); Assert.assertArrayEquals(tags[1], Tags.read(lamp)); Assert.assertArrayEquals(tags[2], Tags.read(harbour));
        Assert.assertFalse(Tags.pictured(kite)); Assert.assertFalse(Tags.pictured(lamp));
    }

    /** Many songs with one question, and still each one judged as if it had been asked alone. */
    @Test public void manySongsWithOneQuestion() throws Exception {
        final Map<String, List<String>> of = new TreeMap<String, List<String>>();
        for (int al = 0; al < 6; al++) for (int n = 1; n <= 10; n++) {
            String title = "Song " + (char) ('A' + al) + " Number " + n;
            File f = song("Music/HQ/Set/" + al + "-" + n + ".mp3", title, "Marlow Quay");
            boolean named = al < 4; // the others don't say which album they are from
            if (named) Tags.write(f, new boolean[]{false, false, true, false, false, false, false}, new String[]{null, null, "Album " + al, null, null, null, null}, Tags.KEEP);
            // where no album is named, there are too many answers for sixteen songs at once
            List<String> all = new ArrayList<String>();
            for (int k = 0; k < (named ? 1 : 24); k++) all.add(recording(title, "Marlow Quay", 290000, "Live " + k + "|1999|3"));
            all.add(recording(title, "Marlow Quay", 200000, "Album " + al + "|2001|" + n)); // the right one last, so that a cut answer lacks it
            of.put(title, all);
        }
        begin(67); net(true); final Lookup.Net rest = Lookup.net;
        final int[] most = {0, 0}, brains = {0};
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException {
            String u = java.net.URLDecoder.decode(url, "UTF-8");
            if (!u.startsWith("https://musicbrainz.org/")) {
                synchronized (most) { most[0] = Math.max(most[0], ++most[1]); }
                try { Thread.sleep(5); return u.contains("coverartarchive") ? new Lookup.Answer(200, cover("slow")) : rest.get(url, agent); } catch (InterruptedException e) { throw new IOException(e); } finally { synchronized (most) { most[1]--; } }
            }
            if (++brains[0] == 3) throw new java.net.SocketTimeoutException("too much at once");
            if (brains[0] == 5) return new Lookup.Answer(414, new byte[0]);
            Assert.assertTrue(url.length() < 4300);
            List<String> hits = new ArrayList<String>();
            for (Map.Entry<String, List<String>> e : of.entrySet()) if (u.contains("\"" + e.getKey() + "\"")) hits.addAll(e.getValue());
            int n = hits.size();
            if (n > 100) hits = hits.subList(0, 100);
            return new Lookup.Answer(200, ("{\"created\":\"2016-01-01\",\"count\":" + n + ",\"offset\":0,\"recordings\":[" + android.text.TextUtils.join(",", hits) + "]}").getBytes("UTF-8"));
        } };
        optimize("Artwork", "Details");
        System.out.println("LOG " + brains[0] + " questions for " + Optimize.now.look.done + " songs, " + most[0] + " covers at once");
        Assert.assertEquals(67, Optimize.now.look.done);
        Assert.assertTrue("" + brains[0], brains[0] < 30);
        int right = 0;
        for (Lookup.Found f : Optimize.now.look.sure) if (f.t.key.contains("/Set/")) {
            String[] k = f.t.key.replaceAll(".*/|[.]mp3", "").split("-");
            Assert.assertEquals(k[1], f.values[Tags.NUMBER]); Assert.assertEquals("2001", f.values[Tags.YEAR]);
            Assert.assertEquals(Integer.parseInt(k[0]) < 4 ? null : "Album " + k[0], f.values[Tags.ALBUM]);
            Assert.assertNotNull(f.art); right++;
        }
        Assert.assertEquals(60, right);
    }

    /** With an album to go by, artwork alone needs no word from MusicBrainz. */
    @Test public void onlyArtworkComesFromDeezerFirst() throws Exception {
        File lamp = file("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3");
        Tags.write(lamp, new boolean[]{true, true, true, false, false, false, false}, new String[]{"Lamplighter", "Juno Park", "Slow Weather", null, null, null, null}, Tags.KEEP); look(Collections.singleton(lamp.getPath()));
        begin(); net(true);
        optimize("Artwork");
        for (String u : new ArrayList<String>(ASKED)) Assert.assertFalse(u, u.contains("musicbrainz") && u.contains("amplighter"));
        boolean there = false;
        for (Lookup.Found f : Optimize.now.look.sure) { Assert.assertFalse(f.details()); there |= f.t.title.equals("Lamplighter") && f.art != null; }
        Assert.assertTrue(there);
    }

    @Test public void findOffline() throws Exception {
        begin(); net(false);
        optimize("Artwork", "Details"); shot("find-offline");
        Assert.assertEquals(1, ASKED.size());
        net(true); tap(a.front(), "Try again"); searched();
        Assert.assertTrue(Optimize.now.found() > 0);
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
        tap(l, "By title"); idle(900); tap(Sheet.current.panel, "Select songs"); idle(900); tap(l, "low_pressure"); tap(l, "kite string"); tap(l, "Windfall"); tap(l, "Windfall");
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
        ScreensTest.said(a.front(), "Folder options").performClick(); idle(900); tap(Sheet.current.panel, "Select songs"); idle(900); shot("folder-picked");
        a.back(); a.back();
        a.open(a.player.library().groups(Groups.ALBUM).get(0)); shot("album-select");
    }

    // ---------- Lyrics ----------

    static final String TIMED = "[00:01.00]The ferry turns its lamps on one by one\n[00:06.50]And the harbour answers slow\n[00:12.00]Somebody waves from the last of the sun";
    static String verse(String title, String who, double sec, String timed, String plain) throws Exception {
        return new org.json.JSONObject().put("id", 3396226).put("trackName", title).put("artistName", who).put("albumName", "Slow Weather").put("duration", sec).put("instrumental", false)
            .put("plainLyrics", plain == null ? org.json.JSONObject.NULL : plain).put("syncedLyrics", timed == null ? org.json.JSONObject.NULL : timed).toString();
    }
    /** In the shape LRCLIB describes: one entry, 404 when there is none under this very name, and a list for a search. */
    static void lrclib(final boolean online) {
        ASKED.clear(); Verses.gap = 5;
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException {
            String u = java.net.URLDecoder.decode(url, "UTF-8");
            ASKED.add(u);
            if (!online) throw new java.net.UnknownHostException("lrclib.net");
            boolean get = u.startsWith("https://lrclib.net/api/get?");
            try {
                String r = u.contains("=Lamplighter&artist_name=Juno Park") ? verse("Lamplighter", "Juno Park", 200.6, TIMED, "x") : u.contains("=Low Pressure&") && !get ? "[" + verse("Low Pressure", "Hollis & Wren", 204, null, "Clouds come down\nto the kitchen floor") + "]"
                    : u.contains("=Windfall&") ? verse("Windfall", "Teodor Lind", 199, TIMED, null) : u.contains("=First Frost&") ? verse("First Frost", "Ines Vale", 201, TIMED, null) : get ? null : "[]";
                return r == null ? new Lookup.Answer(404, new byte[0]) : new Lookup.Answer(200, (u.contains("/search") && !r.startsWith("[") ? "[" + r + "]" : r).getBytes("UTF-8"));
            } catch (IOException e) { throw e; } catch (Exception e) { throw new AssertionError(e); }
        } };
    }
    void press(String said) { View v = described(a.screen.getRootView(), said); Assert.assertNotNull(said, v); v.performClick(); idle(500); }
    static View described(View v, String w) {
        if (v.isShown() && w.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { View x = described(((ViewGroup) v).getChildAt(i), w); if (x != null) return x; }
        return null;
    }
    View top() { return a.screen.getRootView(); }

    @Test public void lyricsInThePlayer() throws Exception {
        File lamp = new File(root, "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3"), tidy = new File(RuntimeEnvironment.getApplication().getFilesDir(), "tidy.log");
        begin(); lrclib(true);
        Files.write(tidy.toPath(), "{}\n".getBytes());
        Track t = at("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3");
        a.playAll(Arrays.asList(t, titled("low_pressure"), titled("Windfall")), 0, false); idle(300); a.player.pause(false);
        a.openPlayer(); idle(900);
        Assert.assertEquals("nothing goes out before Lyrics is opened", 0, ASKED.size());
        press("Lyrics"); shot("lyrics-found");
        System.out.println("LOG " + ASKED);
        Assert.assertEquals(Arrays.asList("https://lrclib.net/api/get?track_name=Lamplighter&artist_name=Juno Park&album_name=Glass Orchard&duration=200"), ASKED);
        Assert.assertNotNull(words(top(), "And the harbour answers slow"));
        Assert.assertNull("not saved before the tap", Tags.read(lamp)[Tags.WORDS]);
        tap(top(), "Not these"); shot("lyrics-none");
        Assert.assertNotNull(words(top(), "This song has no lyrics."));
        a.player.next(); a.player.pause(false); idle(600); shot("lyrics-plain");
        Assert.assertNotNull(words(top(), "to the kitchen floor"));
        a.player.previous(); a.player.pause(false); int n = ASKED.size(); idle(600);
        Assert.assertEquals("turned down once, not looked up by itself again", n, ASKED.size());
        tap(top(), "Find lyrics"); Assert.assertEquals(n + 1, ASKED.size());
        tap(top(), "Save"); finish(); shot("lyrics-saved");
        Assert.assertEquals(TIMED, Tags.read(lamp)[Tags.WORDS]);
        Assert.assertNotNull(words(top(), "Lyrics saved in the song")); Assert.assertNull(words(top(), "Not these"));
        Assert.assertEquals("the undo of a tidy up is still there", 3, tidy.length());
        Assert.assertEquals(t.key, a.player.current().key); Assert.assertEquals(3, a.player.queue.size());
        tap(top(), "Undo"); finish(); shot("lyrics-undone");
        Assert.assertNull(Tags.read(lamp)[Tags.WORDS]);
        Assert.assertNotNull(words(top(), "This song has no lyrics."));
        lrclib(false); tap(top(), "Find lyrics");
        Assert.assertNotNull(words(top(), "No connection. Try again when you are online.")); shot("lyrics-offline");
    }

    @Test public void lyricsForAll() throws Exception {
        File wind = new File(root, "Music/HQ/Teodor Lind - Windfall.wav"), frost = new File(root, "Music/HQ/Live/Night one/FIRST FROST (Lyrics).mp3"), low = new File(root, "Music/HQ/Glass Orchard/02_low_pressure.mp3"), lamp = new File(root, "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3");
        new File(root, "Music/HQ/Teodor Lind - Windfall.mp3").delete(); KNOWN.remove(new File(root, "Music/HQ/Teodor Lind - Windfall.mp3").getPath());
        Files.write(wind.toPath(), "RIFFxxxxWAVEfmt ".getBytes()); look(Collections.singleton(wind.getPath()));
        boolean[] w = new boolean[Tags.FIELDS]; String[] v = new String[Tags.FIELDS]; w[Tags.WORDS] = true;
        v[Tags.WORDS] = "Plain one"; Tags.write(frost, w, v, Tags.KEEP);
        v[Tags.WORDS] = TIMED; Tags.write(new File(root, "Music/HQ/Glass Orchard/01_harbour_lights_(Official_Video).mp3"), w, v, Tags.KEEP);
        begin(); lrclib(true);
        optimize("Lyrics"); shot("verses");
        for (String u : ASKED) { Assert.assertFalse("it has timed ones", u.contains("Harbour")); Assert.assertTrue(u, u.startsWith("https://lrclib.net/api/")); }
        Assert.assertNotNull(words(a.front(), "4 songs get better"));
        tap(a.front(), "FIRST FROST (Lyrics)");
        Assert.assertNotNull(words(a.front(), "Now plain. The ferry turns its lamps on one by one"));
        leave("low_pressure"); shot("verses-skip");
        save(3); finish(); shot("verses-saved");
        Assert.assertEquals(TIMED, Tags.read(frost)[Tags.WORDS]); Assert.assertEquals(TIMED, Tags.read(lamp)[Tags.WORDS]); Assert.assertNull(Tags.read(low)[Tags.WORDS]);
        File next = new File(root, "Music/HQ/Teodor Lind - Windfall.lrc");
        Assert.assertEquals("[re:Octave]\n" + TIMED + "\n", new String(Files.readAllBytes(next.toPath()), "UTF-8")); Assert.assertTrue(Lyrics.of(wind).timed);
        Assert.assertEquals("RIFFxxxxWAVEfmt ", new String(Files.readAllBytes(wind.toPath())));
        a.back(); idle(500);
        a.playAll(Arrays.asList(titled("Teodor Lind - Windfall.wav")), 0, false); a.player.pause(false); a.openPlayer(); a.lyrics = true; a.refresh(); idle(600);
        Assert.assertNotNull("read from beside the song", words(top(), "And the harbour answers slow"));
        a.back(); idle(600); int n = ASKED.size();
        Menus.settings(a); idle(300); tap(Sheet.current.panel, "Undo the last changes"); finish();
        Assert.assertEquals("Plain one", Tags.read(frost)[Tags.WORDS]); Assert.assertNull(Tags.read(lamp)[Tags.WORDS]); Assert.assertFalse(next.exists()); Assert.assertEquals(n, ASKED.size());
        for (String f : FilesTest.files()) Assert.assertFalse(f, f.contains(".tmp"));
    }
    static List<String> files() { List<String> l = new ArrayList<String>(); gather(root, l); return l; }

    /** Both services at once, and every part on. */
    @Test public void everythingAtOnce() throws Exception {
        File lamp = file("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3"), kite = file("Music/HQ/Live/Night one/kite string.mp3");
        Files.write(file("Music/HQ/Slow Weather/Teodor Lind - salt road (Official Audio).wav").toPath(), "RIFFxxxxWAVEfmt ".getBytes()); look(Collections.singleton(file("Music/HQ/Slow Weather/Teodor Lind - salt road (Official Audio).wav").getPath()));
        begin(8);
        List<String> was = all(); String[] tags = Tags.read(lamp);
        lrclib(true); final Lookup.Net words = Lookup.net; net(true); final Lookup.Net rest = Lookup.net;
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException {
            if (url.contains("lrclib.net") && java.net.URLDecoder.decode(url, "UTF-8").contains("alt Road")) return new Lookup.Answer(200, one(url));
            return (url.contains("lrclib.net") ? words : rest).get(url, agent);
        } };
        optimize("Artwork", "Details", "Lyrics", "Names and folders"); shot("optimize-review");
        list().setSelection(4); idle(400); shot("optimize-review-2"); list().setSelection(0); idle(200);
        Assert.assertEquals("nothing changed yet", was, all());
        go(); finish(); shot("optimize-saved");
        File done = file("Music/HQ/Juno Park - Lamplighter.mp3"), wav = file("Music/HQ/Teodor Lind - Salt Road.wav");
        Assert.assertEquals(Arrays.asList("Lamplighter", "Juno Park", "Slow Weather", null, "2021", "6", TIMED, null), Arrays.asList(Tags.read(done)));
        Assert.assertArrayEquals(cover("slow"), Tags.picture(done));
        Assert.assertTrue(wav.exists()); Assert.assertTrue("its words went along", Lyrics.of(wav).timed);
        Assert.assertFalse(lamp.exists()); Assert.assertFalse(kite.exists());
        for (String f : files()) Assert.assertFalse(f, f.contains(".tmp"));
        tap(a.front(), "Undo"); finish();
        Assert.assertEquals("one Undo for all of it", was, all());
        Assert.assertArrayEquals(tags, Tags.read(lamp)); Assert.assertFalse(Tags.pictured(lamp));
        Assert.assertFalse(FileJob.undoable(a));
    }
    private static byte[] one(String url) throws IOException { try { String v = verse("Salt Road", "Teodor Lind", 200, TIMED, null); return (url.contains("/search") ? "[" + v + "]" : v).getBytes("UTF-8"); } catch (IOException e) { throw e; } catch (Exception e) { throw new AssertionError(e); } }
    private ListView list() { return ScreensTest.find(a.front(), WorkPage.class).list; }

    // ---------- What is done already ----------

    /** Both services, and "Salt Road", which only LRCLIB knows. */
    void both() {
        lrclib(true); final Lookup.Net words = Lookup.net; net(true); final Lookup.Net rest = Lookup.net;
        Lookup.net = new Lookup.Net() { @Override public Lookup.Answer get(String url, String agent) throws IOException { return (url.contains("lrclib.net") ? words : rest).get(url, agent); } };
    }
    static final String[] EVERY = {"Artwork", "Details", "Lyrics", "Names and folders"};
    int asked(String what) { int n = 0; for (String u : new ArrayList<String>(ASKED)) if (u.contains(what)) n++; return n; }
    /** The questions of another run. */
    int again() { a.back(); idle(500); if (a.front() instanceof OptimizePage) { a.back(); idle(500); } ASKED.clear(); optimize(EVERY); return ASKED.size(); }

    @Test public void nextRunLeavesOutWhatIsDone() throws Exception {
        begin(); both(); ASKED.add("so that nobody is busy");
        optimize(EVERY); go(); finish(); shot("done-saved");
        Assert.assertEquals("saved under another name, turned down as unsure, or not found: all of it is done", 0, again());
        Assert.assertNotNull(words(a.front(), "Nothing to change. Your songs have all there is."));
        go(); idle(500);
        // a song that is new, and one that another app changed
        song("Music/HQ/New/Marlow Quay - Slack Tide.mp3", "Slack Tide", "Marlow Quay");
        File low = file("Music/HQ/Hollis and Wren - Low Pressure.mp3");
        Tags.write(low, new boolean[]{false, false, false, false, true, false, false}, new String[]{null, null, null, null, "2011", null, null}, Tags.KEEP); Assert.assertTrue(low.setLastModified(low.lastModified() + 5000)); look(Collections.singleton(low.getPath()));
        a.player.reload(); idle(1500);
        a.openOptimize(); idle(900); shot("optimize-done"); Assert.assertNotNull(words(a.front(), "6 done"));
        Assert.assertTrue(again() > 0);
        Assert.assertTrue(asked("Slack Tide") > 0); Assert.assertTrue(asked("Low Pressure") > 0);
        for (String u : new String[]{"Windfall", "Harbour", "Lamplighter", "Kite", "Frost"}) Assert.assertEquals(u, 0, asked(u));
        // Android ended Octave
        go(); if (FileJob.now != null) finish(); idle(500); Checked.one.close(); Checked.one = null;
        Assert.assertEquals(0, again());
        go(); idle(500);
        a.openOptimize(); idle(900); tap(a.front(), "Check all songs again"); shot("optimize-again"); ASKED.clear();
        tap(a.front(), "Start"); searched();
        Assert.assertTrue(asked("Windfall") > 0);
    }

    @Test public void turnedDownStaysTurnedDown() throws Exception {
        begin(); both(); ASKED.add("so that nobody is busy");
        optimize(EVERY);
        Assert.assertFalse(Optimize.now.words.found.isEmpty());
        for (FileJob.Item x : Optimize.items(a.player.library().tracks, a.player.library().tracks, Optimize.now.look.sure, Optimize.now.words.found, true, null, new HashSet<String>(), new HashMap<String, String>(), new ArrayList<String>())) Optimize.now.skip.add(x.t.key);
        tap(a.front(), "Low Pressure"); tap(a.front(), "Low Pressure"); // works out the list anew
        List<String> was = all();
        go(); idle(500); Assert.assertEquals(was, all());
        Assert.assertEquals(0, again());
        Assert.assertNotNull("the new names too", words(a.front(), "Nothing to change. Your songs have all there is."));
        go(); a.back(); idle(500); // the copies come last
        a.openOptimize(); idle(900); tap(a.front(), "Check all songs again"); tap(a.front(), "Start"); searched();
        Assert.assertNull(words(a.front(), "Nothing to change. Your songs have all there is."));
    }

    @Test public void noAnswerIsNotDone() throws Exception {
        begin(); both(); archive = false; ASKED.add("so that nobody is busy");
        File kite = file("Music/HQ/Live/Night one/kite string.mp3"), lamp = file("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3");
        Lookup.net = new Lookup.Net() { final Lookup.Net rest = Lookup.net; @Override public Lookup.Answer get(String url, String agent) throws IOException {
            if (url.contains("deezer")) { ASKED.add(url); return new Lookup.Answer(500, new byte[0]); }
            return rest.get(url, agent);
        } };
        optimize("Artwork", "Details"); go(); finish();
        Assert.assertEquals("Slow Weather", Tags.read(lamp)[Tags.ALBUM]); Assert.assertFalse(Tags.pictured(lamp));
        Checked k = Checked.get(a);
        Assert.assertEquals(Checked.DETAILS, k.parts("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3", Checked.stamp(lamp)));
        archive = true; both(); ASKED.add("so that nobody is busy"); a.back(); idle(500);
        optimize("Artwork", "Details"); go(); finish();
        Assert.assertTrue("it came with the next run", Tags.pictured(lamp));
        Assert.assertEquals(Checked.ART | Checked.DETAILS, k.parts("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3", Checked.stamp(lamp)));
        a.undoTidy(); finish();
        Assert.assertFalse(Tags.pictured(lamp)); Assert.assertEquals("undone, so it can be found again", 0, k.parts("Music/HQ/Slow Weather/Juno Park - lamplighter.mp3", Checked.stamp(lamp)) & Checked.ART);
    }

    @Test public void knowsWhatOlderVersionsDid() throws Exception {
        String lamp = "Music/HQ/Slow Weather/Juno Park - lamplighter.mp3", wind = "Music/HQ/Teodor Lind - Windfall.mp3", low = "Music/HQ/Glass Orchard/02_low_pressure.mp3";
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("looked", 0).edit().putBoolean("Download/w.mp3", true).putBoolean(low, true).commit();
        c.getSharedPreferences("nowords", 0).edit().putLong(low, 5).commit();
        Files.write(new File(c.getFilesDir(), "tidy.log").toPath(), ("{\"from\":\"a\",\"fromKey\":\"Download/w.mp3\",\"to\":\"b\",\"toKey\":\"" + wind + "\",\"picture\":true,\"words\":null}\n").getBytes());
        begin();
        Checked k = Checked.get(c);
        Assert.assertEquals(Checked.ART | Checked.DETAILS | Checked.WORDS, k.parts(wind, Checked.stamp(file(wind))));
        Assert.assertEquals(Checked.DETAILS | Checked.WORDS, k.parts(low, Checked.stamp(file(low))));
        Assert.assertEquals(0, k.parts(lamp, Checked.stamp(file(lamp))));
        Assert.assertTrue(file(low).setLastModified(1000000));
        Assert.assertEquals("changed since", 0, k.parts(low, Checked.stamp(file(low))));
    }

    // ---------- Duplicates ----------

    @Test public void copies() throws Exception {
        final File big = song("Music/HQ/Slow Weather/Kite String.mp3", "Kite String", "Hollis and Wren"), live = new File(root, "Music/HQ/Live/Night one/kite string.mp3"), third = new File(root, "Music/HQ/Glass Orchard/03_kite_string_[320kbps].mp3");
        song("Music/HQ/Live/Kite String (Live).mp3", "Kite String (Live)", "Hollis and Wren");
        File other = song("Download/Windfall.mp3", "Windfall", "Teodor Lind"), wind = new File(root, "Music/HQ/Teodor Lind - Windfall.mp3");
        boolean[] w = new boolean[Tags.FIELDS]; String[] v = new String[Tags.FIELDS]; w[Tags.WORDS] = w[Tags.ALBUM] = w[Tags.YEAR] = true; v[Tags.WORDS] = TIMED; v[Tags.ALBUM] = "Lanterns"; v[Tags.YEAR] = "2019";
        Tags.write(live, w, v, cover("lant"));
        Files.write(new File(root, "Music/HQ/Live/Night one/kite string.lrc").toPath(), "[re:Octave]\nold".getBytes());
        CopiesPage.sound = new CopiesPage.Sound() { @Override public void read(Twins.Copy c, File f) { if (f.equals(big)) { c.kind = "FLAC"; c.lossless = true; c.bits = 24; c.rate = 96000; } else c.kbps = f.getName().contains("03_") ? 320 : f.getPath().contains("Download") ? 320 : 192; } };
        begin(10);
        Track keep = at("Music/HQ/Slow Weather/Kite String.mp3"), l = at("Music/HQ/Live/Night one/kite string.mp3"), t3 = at("Music/HQ/Glass Orchard/03_kite_string_[320kbps].mp3"), low = titled("low_pressure"), windT = at("Music/HQ/Teodor Lind - Windfall.mp3");
        Store.Playlist p = a.store.create("Mine"), q = a.store.create("Both");
        a.store.setSongs(p, Arrays.asList(low.key, l.key)); a.store.setSongs(q, Arrays.asList(keep.key, low.key, t3.key));
        a.store.setFavorite(t3.key, true); a.store.played(l.key); a.store.played(l.key); a.store.played(keep.key); a.store.setSound(l.key, null, new int[10]);
        a.playAll(Arrays.asList(low, l), 1, false); idle(300);
        a.showCopies(); idle(900); shot("copies");
        Assert.assertNotNull("nothing is marked by itself", words(a.front(), "Done"));
        tap(a.front(), "HQ / Slow Weather"); tap(a.front(), "Download");
        Assert.assertNotNull(words(a.front(), "2 songs with copies. Tap the one to keep."));
        Assert.assertNull("a live version is another song", words(a.front(), "Kite String (Live)"));
        View play = described(a.front(), "Play this copy"); Assert.assertTrue(a.player.playing()); play.performClick(); idle(400);
        Assert.assertFalse("the music makes room", a.player.playing()); Assert.assertNotNull(described(a.front(), "Pause")); shot("copies-play");
        s.app.sendBroadcast(new Intent(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)); idle(300); Assert.assertNull("the headphones came out", described(a.front(), "Pause")); described(a.front(), "Play this copy").performClick(); idle(400); Assert.assertNotNull(described(a.front(), "Pause"));
        a.player.play(); idle(300); Assert.assertNull("and the copy for the music", described(a.front(), "Pause")); a.player.pause(false); idle(200);
        List<String> was = all1();
        tap(a.front(), "Delete 3 copies"); shot("copies-ask");
        Assert.assertEquals("nothing is gone before the answer", was, all1());
        String ask = text(Sheet.current.panel); Assert.assertTrue(ask, ask.contains("HQ / Live / Night one / kite string.mp3") && ask.contains("03_kite_string_[320kbps].mp3") && ask.contains("MP3, 192 kbps") && !ask.contains("Slow Weather"));
        tap(Sheet.current.panel, "Cancel");
        tap(a.front(), "HQ"); shot("copies-other"); // the copy in HQ instead of the one in Download
        tap(a.front(), "Delete 3 copies"); tap(Sheet.current.panel, "Delete"); finish(); shot("copies-done");
        Assert.assertTrue(big.exists()); Assert.assertFalse(live.exists()); Assert.assertFalse(third.exists()); Assert.assertTrue(wind.exists()); Assert.assertFalse(other.exists());
        Assert.assertFalse("Octave's own words file goes along", new File(root, "Music/HQ/Live/Night one/kite string.lrc").exists());
        Assert.assertEquals(Arrays.asList("Kite String", "Hollis and Wren", "Lanterns", null, "2019", null, TIMED, null), Arrays.asList(Tags.read(big)));
        Assert.assertArrayEquals("its artwork too", cover("lant"), Tags.picture(big));
        Assert.assertEquals(Arrays.asList(low.key, keep.key), p.keys); Assert.assertEquals("not twice", Arrays.asList(keep.key, low.key), q.keys);
        Assert.assertTrue(a.store.favorite(keep.key)); Assert.assertFalse(a.store.favorite(t3.key)); Assert.assertEquals("three plays", keep.key, a.store.played(true).get(0)); Assert.assertNotNull(a.store.sound(keep.key, null));
        java.lang.reflect.Constructor<Store> make = Store.class.getDeclaredConstructor(Context.class); make.setAccessible(true); Store again = make.newInstance(a);
        Assert.assertEquals(p.keys, again.playlists().get(0).keys); Assert.assertEquals(q.keys, again.playlists().get(1).keys); Assert.assertEquals(a.store.favorites(), again.favorites()); Assert.assertEquals(a.store.played(true), again.played(true)); again.close();
        Assert.assertEquals("the queue goes on with the one that stayed", keep.key, a.player.current().key); Assert.assertEquals(2, a.player.queue.size());
        a.showCopies(); idle(600); Assert.assertNotNull(words(a.front(), "Every song is here once."));
    }

    @Test public void keepBothIsRemembered() throws Exception {
        song("Download/Windfall.mp3", "Windfall", "Teodor Lind");
        new File(root, "Music/HQ/Glass Orchard/03_kite_string_[320kbps].mp3").delete(); KNOWN.remove(new File(root, "Music/HQ/Glass Orchard/03_kite_string_[320kbps].mp3").getPath());
        begin(7); a.showCopies(); idle(600);
        Assert.assertEquals(1, CopiesPage.count(a, a.player.library().tracks));
        Assert.assertNull("nothing is marked by itself", words(a.front(), "Delete 1 copy")); tap(a.front(), "Download"); Assert.assertNotNull(words(a.front(), "Delete 1 copy")); tap(a.front(), "Keep both"); shot("copies-both");
        Assert.assertNull(words(a.front(), "Delete 1 copy")); tap(a.front(), "Done");
        Assert.assertEquals("not brought up again", 0, CopiesPage.count(a, a.player.library().tracks));
        a.showCopies(); idle(600); Assert.assertNull(words(a.front(), "Delete 1 copy"));
        tap(a.front(), "HQ"); Assert.assertNotNull(words(a.front(), "Delete 1 copy"));
    }

    /** Settings says what came of looking for new music. */
    @Test public void looksForNew() throws Exception {
        begin(7); for (int i = 0; i < 3; i++) {
            if (i == 1) song("Music/HQ/New One.mp3", "New One", "Ines Vale"); if (i == 2) { File f = new File(root, "Music/HQ/New One.mp3"); f.delete(); look(Collections.singleton(f.getPath())); }
            Menus.settings(a); idle(900); tap(Sheet.current.panel, "Look for new music"); String said = "";
            for (int k = 0; k < 30; k++) { Thread.sleep(20); idle(100); View t = a.findViewById(android.R.id.content).findViewWithTag("sk-toast"); if (t != null && !said.contains(text(t))) said += text(t); }
            Assert.assertTrue(said, said.contains(i == 0 ? "Nothing new, 7 songs" : i == 1 ? "1 new song" : "1 song is gone"));
        }
    }
    static List<String> all1() { List<String> l = files(); Collections.sort(l); return l; }
    static String text(View v) { if (v instanceof TextView) return ((TextView) v).getText() + "\n"; StringBuilder b = new StringBuilder(); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(text(((ViewGroup) v).getChildAt(i))); return b.toString(); }
}
