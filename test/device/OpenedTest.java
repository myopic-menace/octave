package com.ev.octave;

import android.Manifest;
import android.app.Application;
import android.content.*;
import android.database.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.View;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Files, playlists and requests that come from other apps, against the real window and player. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class, PlayerServiceTest.Session.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OpenedTest {
    private final ScreensTest s = new ScreensTest();
    private MainActivity a;
    private Application app;
    private void open(boolean allowed) { s.open(allowed, false); a = s.a; app = s.app; Robolectric.setupContentProvider(Library2.class, "media"); Library2.same = -1; lend(); }
    /** A turning record makes the clock run fast, and a short message is then over at once. */
    static void motion(float f) throws Exception { android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, f); }
    private void idle(long ms) { s.idle(ms); }
    private void shot(String name) throws Exception { s.shot(name); }
    private void play(int... ids) { s.play(ids); }
    private static View words(View v, String w) { return ScreensTest.words(v, w); }
    @After public void after() throws Exception { motion(1); s.after(); }

    /** The library, which can also be asked for a file by its name and size. */
    public static class Library2 extends ScreensTest.Songs {
        static long same;
        @Override public Cursor query(Uri u, String[] c, String w, String[] a, String o) {
            if (w == null || !w.startsWith("_display_name=?")) return super.query(u, c, w, a, o);
            MatrixCursor m = new MatrixCursor(c);
            if (same > 0) m.addRow(new Object[]{same});
            return m;
        }
    }

    /** Another app that lends its files. */
    public static class Other extends ContentProvider {
        static Map<String, byte[]> files = new HashMap<String, byte[]>();
        static boolean closed;
        public boolean onCreate() { return true; }
        public String getType(Uri u) { String s = u.getLastPathSegment(); return s.endsWith("wav") ? "audio/x-wav" : s.endsWith("m3u") ? "audio/x-mpegurl" : "application/octet-stream"; }
        public Cursor query(Uri u, String[] c, String w, String[] a, String s) {
            byte[] b = files.get(u.getLastPathSegment());
            MatrixCursor m = new MatrixCursor(new String[]{"_display_name", "_size"});
            m.addRow(new Object[]{u.getLastPathSegment(), b == null ? null : (Object) b.length});
            return m;
        }
        @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
            byte[] b = files.get(u.getLastPathSegment());
            if (closed) throw new SecurityException("no right to read it");
            if (b == null) throw new FileNotFoundException("gone");
            try { File f = File.createTempFile("other", ""); try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); }
            catch (IOException e) { throw new FileNotFoundException(e.toString()); }
        }
        public Uri insert(Uri u, ContentValues v) { return null; }
        public int delete(Uri u, String w, String[] a) { return 0; }
        public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
    }

    /** Robolectric doesn't ask a provider for a stream by itself. */
    void put(final String name, final byte[] b) {
        Other.files.put(name, b);
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(other(name), new java.util.function.Supplier<InputStream>() { @Override public InputStream get() {
            if (Other.closed) throw new SecurityException("no right to read it");
            return new ByteArrayInputStream(b);
        } });
    }

    static Uri other(String name) { return Uri.parse("content://other.app/files/" + Uri.encode(name)); }

    void lend() {
        Robolectric.setupContentProvider(Other.class, "other.app");
        Other.closed = false;
        Other.files.clear();
        put("rain on tin.wav", new byte[5000]);
        put("second.wav", new byte[6000]);
    }

    Intent view(Uri u, String type) { return new Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); }
    void send(Intent i) { a.onNewIntent(i); idle(1500); for (int k = 0; k < 200 && reading(); k++) idle(20); idle(1500); }
    /** The files are read on a thread of its own, which takes as long as the computer needs. */
    static boolean reading() { for (Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) for (StackTraceElement e : t.getValue()) if (t.getKey() != Thread.currentThread() && e.getClassName().startsWith("com.ev.octave.Opened")) return true; return false; }
    Track now() { return a.player.current(); }
    File[] copies() { return new File(app.getNoBackupFilesDir(), "opened").listFiles(); }
    boolean says(String s) { return words(a.host, s) != null || words(a.getWindow().getDecorView(), s) != null; }

    @Before public void fresh() throws Exception { // both outlive a test
        java.lang.reflect.Field f = Opened.class.getDeclaredField("dir"); f.setAccessible(true); f.set(null, null);
        f = Opened.class.getDeclaredField("SONGS"); f.setAccessible(true); ((Map<?, ?>) f.get(null)).clear();
    }

    @Test public void aFileFromAnotherApp() throws Exception {
        open(true);
        send(view(other("rain on tin.wav"), "audio/x-wav"));
        assertEquals("rain on tin", now().title); assertEquals("WAV", now().type); assertTrue(now().opened());
        assertTrue(a.player.playing()); assertEquals(1, a.player.queue.size());
        assertTrue("the full player is open", a.front() instanceof PlayerPage);
        assertEquals("rain on tin", PlayerServiceTest.Session.song.getString(MediaMetadata.METADATA_KEY_TITLE));
        shot("opened-player");
        assertTrue("nothing about albums in its menu", menu("Play next") && !menu("Delete from this phone"));
        idle(60000);
        assertTrue("not counted as a song of the library", a.store.played(false).isEmpty());
        a.player.reload(); idle(500);
        assertEquals("still there after the songs are read again", "rain on tin", now().title);
        a.back(); idle(500); shot("opened-home");
    }

    boolean menu(String s) { Menus.song(a, now(), null, -1); idle(800); boolean b = words(a.host, s) != null; Sheet.dismissCurrent(); idle(800); return b; }

    @Test public void severalSharedPlayInOrder() throws Exception {
        open(true);
        send(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Uri>(Arrays.asList(other("second.wav"), other("missing.wav"), other("rain on tin.wav")))));
        assertEquals(2, a.player.queue.size()); assertEquals("second", now().title);
        assertEquals(2, copies().length);
        send(new Intent(Intent.ACTION_SEND).setType("audio/x-wav").putExtra(Intent.EXTRA_STREAM, other("rain on tin.wav")));
        assertEquals("rain on tin", now().title); assertEquals("copies that are not in the queue are gone", 1, copies().length);
        play(1, 2);
        a.player.reload(); idle(500);
        assertEquals(2, a.player.queue.size()); assertEquals("and the last one too", 0, copies().length);
    }

    @Test public void oneFromTheLibraryIsThatSong() throws Exception {
        open(true);
        send(view(Library.uri(3), "audio/flac"));
        assertEquals(3, now().id); assertFalse(now().opened()); assertEquals(0, copies().length);
        Library2.same = 5;
        send(view(other("rain on tin.wav"), "audio/x-wav"));
        assertEquals("the same name and size", 5, now().id); assertEquals(0, copies().length);
    }

    @Test public void afterARestart() throws Exception {
        open(true);
        send(view(other("rain on tin.wav"), "audio/x-wav"));
        a.player.pause(false); idle(200);
        s.life.destroy();
        fresh();
        Other.closed = true; // the right to read it went with the screen
        s.life = Robolectric.buildService(PlayerService.class).create(); idle(500);
        assertEquals("rain on tin", s.life.get().current().title);
        s.life.get().play(); idle(500);
        assertTrue(s.life.get().playing());
    }

    @Test public void playlistFile() throws Exception {
        motion(0);
        open(true);
        Track x = a.player.library().get(4), y = a.player.library().get(2);
        put("Trip.m3u", ("#EXTM3U\n/storage/emulated/0/" + x.key + "\n" + y.key + "\nnot/here.mp3\n").getBytes("UTF-8"));
        a.onNewIntent(view(other("Trip.m3u"), "audio/x-mpegurl")); idle(300);
        assertEquals(2, a.player.queue.size()); assertEquals(4, now().id);
        assertTrue(says("2 of 3 songs are on this phone"));
        put("Radio.m3u", "http://radio.example/live".getBytes("UTF-8"));
        a.onNewIntent(view(other("Radio.m3u"), "audio/x-mpegurl")); idle(300);
        assertEquals("the music goes on", 4, now().id); assertTrue(says("None of the songs in Radio.m3u are on this phone"));
    }

    @Test public void whatCantBeRead() throws Exception {
        motion(0);
        open(true);
        play(1); a.onNewIntent(view(other("missing.wav"), "audio/x-wav")); idle(300);
        assertEquals(1, now().id); assertTrue(says("Could not open missing.wav")); assertEquals(0, copies().length);
        File own = new File(app.getDataDir(), "shared_prefs/player.xml");
        a.onNewIntent(view(Uri.fromFile(own), "audio/x-wav")); idle(300);
        assertEquals("never Octave's own files", 1, now().id); assertEquals(0, copies().length);
        Other.closed = true; a.onNewIntent(view(other("second.wav"), "audio/x-wav")); idle(300); assertEquals(1, now().id);
        send(new Intent(Intent.ACTION_SEND).setType("audio/*")); assertEquals(1, now().id);
    }

    @Test public void withoutPermission() throws Exception {
        open(false);
        send(view(other("rain on tin.wav"), "audio/x-wav"));
        assertEquals("rain on tin", now().title); assertTrue(a.player.playing());
        a.back(); idle(500); shot("opened-no-permission");
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO);
        a.player.reload(); idle(500);
        assertEquals("goes on once the songs are there", "rain on tin", now().title); assertTrue(a.player.playing());
    }

    @Test public void startedByTheFile() throws Exception {
        open(true); a.finish();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class, view(other("second.wav"), "audio/x-wav"));
        a = c.get(); a.setTheme(android.R.style.Theme_DeviceDefault_NoActionBar); c.setup(); s.a = a; s.inset(); idle(1500);
        assertEquals("second", now().title); assertTrue(a.front() instanceof PlayerPage);
        play(1);
        c.pause().stop().restart().start().resume(); idle(800);
        assertEquals("not again on coming back", 1, now().id);
        c.recreate(); s.a = a = c.get(); idle(800);
        assertEquals("nor when the window is made anew", 1, now().id);
    }

    @Test public void askedByName() throws Exception {
        motion(0);
        open(true);
        Track t = a.player.library().get(2);
        send(new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(android.app.SearchManager.QUERY, t.title));
        assertEquals(t.title, now().title); assertTrue(a.player.playing());
        t = a.player.library().get(5);
        send(new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_TITLE, t.title).putExtra(MediaStore.EXTRA_MEDIA_ARTIST, t.artist));
        assertEquals("only its parts were named", t.title, now().title);
        a.onNewIntent(new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(android.app.SearchManager.QUERY, "zzzz")); idle(300);
        assertTrue(says("Nothing here matches zzzz")); assertEquals(t.title, now().title);
        send(new Intent(MediaStore.INTENT_ACTION_MEDIA_SEARCH).putExtra(android.app.SearchManager.QUERY, t.title));
        assertTrue(a.front() instanceof Tabs.SearchPage); shot("opened-search");
        PlayerServiceTest.Session.controls.onPlayFromUri(other("second.wav"), null); idle(500);
        assertEquals("second", now().title);
    }

}
