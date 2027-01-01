package com.ev.octave;

import android.Manifest;
import android.app.Application;
import android.bluetooth.BluetoothCodecConfig;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.CancellationSignal;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import org.robolectric.shadows.util.DataSource;
import static org.robolectric.Shadows.shadowOf;

/** Draws every screen to PNG files: -Dshots=folder -Dcovers=folder with cover-*.png -Dfonts=assets/fonts. The albums are invented. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreensTest {
    static final String OUT = System.getProperty("shots", "/tmp/shots"), COVERS = System.getProperty("covers", "/tmp/mk"), FONTS = System.getProperty("fonts", "/home/user/octave/assets/fonts");
    static final String[][] ALBUMS = {{"ferry", "Night Ferry", "Marlow Quay"}, {"lant", "Paper Lanterns", "Ines Vale"}, {"orch", "Glass Orchard", "Hollis and Wren"},
        {"slow", "Slow Weather", "Juno Park"}, {"salt", "Salt Season", "Teodor Lind"}, {"atlas", "Small Atlas", "The Kindly Ones"}, {"none", "Demo Tape From the Rehearsal Room Upstairs", "Marlow Quay"}};
    static final String[] FOLDERS = {"Music/HQ/", "Music/HQ/", "Music/HQ/", "Music/HQ/Live/", "Music/HQ/Live/", "Download/", "Music/"};
    static final String[] TITLES = {"Harbour Lights", "Kite String", "First Frost", "Low Pressure", "Tidewater", "North by Paper", "Take Seven", "Last Boat Home", "Lamplighter", "Windfall", "Slow Thunder", "Breakwater", "Legend and Scale", "A Very Long Song Title That Does Not Fit on One Line at All"};
    static boolean empty;
    /** Paper Lanterns is on the phone a second time, as a deluxe edition with one more song. */
    static boolean deluxe;
    /** Marlow Quay has a third album, with guests on it. */
    static boolean guests;

    /** While it is there, the songs can't be read. */
    static volatile java.util.concurrent.CountDownLatch hold;
    public static class Songs extends PlayerServiceTest.Songs {
        @Override public android.database.Cursor query(Uri u, String[] cols, String w, String[] a, String s) {
            if (hold != null) try { hold.await(); } catch (InterruptedException e) { return null; }
            android.database.MatrixCursor c = new android.database.MatrixCursor(cols);
            Integer[] order = new Integer[TITLES.length]; for (int i = 0; i < order.length; i++) order[i] = i;
            Arrays.sort(order, new Comparator<Integer>() { public int compare(Integer x, Integer y) { return TITLES[x].compareTo(TITLES[y]); } });
            if (!empty) for (int i : order) { String[] al = ALBUMS[i % 7]; {
                Object[] all = new Object[]{(long) i + 1, TITLES[i], al[2], al[1], null, (long) (i % 7) + 1, 200000L + i * 9000, 1001 + i / 7, 2020, 100L - i, FOLDERS[i % 7] + al[1] + "/", TITLES[i] + (i % 3 == 0 ? ".flac" : i == 4 ? ".m4a" : ".mp3"), 5L};
                if (cols.length == all.length) { c.addRow(all); continue; }
                Object[] some = new Object[cols.length]; // what Learn asks for
                for (int k = 0; k < cols.length; k++) some[k] = cols[k].equals("_id") ? all[0] : cols[k].equals("genre") ? (i % 2 == 0 ? "Folk" : null) : cols[k].equals("date_modified") ? (Object) 5L : null;
                c.addRow(some);
            } }
            if (deluxe && cols.length == 13) for (int i = 0; i < 3; i++) c.addRow(new Object[]{101L + i, new String[]{"Kite String", "Lamplighter (Remastered)", "Paper Boat"}[i], "Ines Vale", "Paper Lanterns (Deluxe Edition)", null, 51L, new long[]{211000, 272000, 190000}[i], i + 1, 2021, 1L, "Music/New/", "p" + i + ".mp3", 5L});
            if (guests && cols.length == 13) for (int i = 0; i < 4; i++) c.addRow(new Object[]{201L + i, new String[]{"Two Lamps", "Slack Water", "Ebb", "Windows Down"}[i], new String[]{"Marlow Quay feat. Ines Vale", "Marlow Quay & Ines Vale", "Marlow Quay", "Marlow Quay feat. Odile Renn"}[i], "Winter Pier", null, 61L, 200000L + i * 7000, i + 1, 2022, 1L, "Music/New/", "g" + i + ".mp3", 5L});
            return c;
        }
        @Override public android.os.ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
            try {
                ByteArrayOutputStream o = new ByteArrayOutputStream(), w = new ByteArrayOutputStream();
                w.write(new byte[]{3, 'e', 'n', 'g', 0});
                String[] l = {"The ferry turns its lamps on one by one", "And the harbour answers slow", "", "Somebody waves from the last of the sun", "To someone they used to know", "", "Oh, harbour lights", "Keep a place for me tonight", "I will be home before the tide", "Before the morning light"};
                for (int i = 0; i < l.length; i++) w.write(String.format("[%02d:%02d.00]%s\n", (120 + i * 9) / 60, (120 + i * 9) % 60, l[i]).getBytes("UTF-8"));
                int n = w.size();
                o.write(new byte[]{'I', 'D', '3', 4, 0, 0, 0, 0, (byte) (n + 10 >> 7), (byte) (n + 10 & 127), 'U', 'S', 'L', 'T', 0, 0, (byte) (n >> 7), (byte) (n & 127), 0, 0});
                w.writeTo(o);
                File f = File.createTempFile("song", ".mp3");
                try (FileOutputStream x = new FileOutputStream(f)) { o.writeTo(x); }
                return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
        }
    }

    @Implements(ContentResolver.class)
    public static class Thumbs extends ShadowContentResolver {
        static boolean replaced;
        @Implementation protected Bitmap loadThumbnail(Uri u, Size s, CancellationSignal x) throws IOException {
            int i = (int) ((ContentUris.parseId(u) - 1) % 7);
            if (replaced && i == 0) i = 1;
            if (i == 6) throw new IOException("no cover");
            Bitmap b = BitmapFactory.decodeFile(COVERS + "/cover-" + ALBUMS[i][0] + ".png");
            return Bitmap.createScaledBitmap(b, s.getWidth(), s.getHeight(), true);
        }
    }

    Application app;
    ServiceController<PlayerService> life;
    MainActivity a;

    static {
        for (String n : TITLES) Looks.NAMES.add(n.toLowerCase(Locale.ROOT));
        for (String n : new String[]{"turns its lamps", "my evening", "clouds come down", "bose qc ultra", "harbour lights", "kite string"}) Looks.NAMES.add(n);
        for (String[] n : ALBUMS) { Looks.NAMES.add(n[1].toLowerCase(Locale.ROOT)); Looks.NAMES.add(n[2].toLowerCase(Locale.ROOT)); }
    }
    void open(boolean allowed, boolean noSongs) {
        app = RuntimeEnvironment.getApplication();
        empty = noSongs;
        PlayerServiceTest.version = "v1";
        Robolectric.setupContentProvider(Songs.class, "media");
        if (allowed) shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO);
        ShadowMediaPlayer.setMediaInfoProvider(new ShadowMediaPlayer.MediaInfoProvider() { public ShadowMediaPlayer.MediaInfo get(DataSource d) { return new ShadowMediaPlayer.MediaInfo(238000, 5); } });
        Ui.LIGHT = Typeface.createFromFile(FONTS + "/Jost-Light.ttf"); Ui.REG = Typeface.createFromFile(FONTS + "/Jost-Regular.ttf"); Ui.MED = Typeface.createFromFile(FONTS + "/Jost-Medium.ttf"); Ui.SEMI = Typeface.createFromFile(FONTS + "/Jost-SemiBold.ttf");
        Ui.DISPLAY = Ui.REG; Ui.MONO = Ui.SEMI; Ui.WIDE = Ui.REG; Ui.fontsLoaded = true;
        app.getSharedPreferences("app", 0).edit().putBoolean("asked", true).putBoolean("askedNotes", true).commit();
        life = Robolectric.buildService(PlayerService.class).create();
        Intent local = new Intent().setAction(PlayerService.ACTION_LOCAL);
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, PlayerService.class), life.get().onBind(local));
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        a.setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        c.setup();
        inset();
        idle(1500);
    }

    void inset() {
        a.screen.dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, Ui.dp(38), 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, Ui.dp(20))).build());
    }

    void idle(long ms) {
        for (int i = 0; i < 8; i++) { try { Thread.sleep(12); } catch (InterruptedException e) { } ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS); }
        ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    void shot(String name) throws Exception {
        inset();
        idle(1300);
        View d = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(d.getWidth(), d.getHeight(), Bitmap.Config.ARGB_8888);
        d.draw(new Canvas(b));
        name = LooksTest.kind + name;
        Looks.at(a, b, name);
        new File(OUT).mkdirs();
        try (FileOutputStream o = new FileOutputStream(OUT + "/" + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    List<Track> songs(int... ids) { List<Track> t = new ArrayList<Track>(); for (int i : ids) t.add(a.player.library().get(i)); return t; }
    void play(int... ids) { a.playAll(songs(ids), 0, false); idle(100000); }
    void tab(int i) { ((ViewGroup) nav()).getChildAt(i).performClick(); idle(1200); }
    View nav() { for (int i = 0; i < a.screen.getChildCount(); i++) if (a.screen.getChildAt(i) instanceof NavBar) return a.screen.getChildAt(i); return null; }
    static <T> T find(View v, Class<T> c) {
        if (c.isInstance(v) && v.isShown()) return c.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T t = find(((ViewGroup) v).getChildAt(i), c); if (t != null) return t; }
        return null;
    }
    static View words(View v, String s) {
        if (v instanceof TextView && s.equalsIgnoreCase(((TextView) v).getText().toString()) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = words(((ViewGroup) v).getChildAt(i), s); if (t != null) return t; }
        return null;
    }
    void history() {
        for (int i : new int[]{4, 5, 3, 2, 1}) a.store.played(a.player.library().get(i).key);
        Store.Playlist p = a.store.create("Sunday morning");
        a.store.setSongs(p, Arrays.asList(songs(2).get(0).key, songs(4).get(0).key, songs(12).get(0).key));
        a.store.create("Long drive");
        a.store.setFavorite(songs(1).get(0).key, true);
    }

    static void forget(Class<?> c) throws Exception { java.lang.reflect.Field f = c.getDeclaredField("one"); f.setAccessible(true); f.set(null, null); }
    @After public void after() throws Exception { // the store outlives a test because it is one for the whole app
        if (a != null) a.finish();
        if (app != null) Store.get(app).close();
        forget(Store.class); forget(Known.class); forget(Learn.class);
        if (Sheet.current != null) Sheet.current = null;
        StringBuilder wrong = new StringBuilder();
        for (Map.Entry<String, String> e : Looks.FOUND.entrySet()) wrong.append("\n  - ").append(e.getValue()).append(": ").append(e.getKey());
        Looks.FOUND.clear();
        Assert.assertEquals("what looks wrong", "", wrong.toString());
    }

    /** Leaving the app and coming back finds the same screens, though the player answers only a moment later. */
    @Test public void comingBack() throws Exception {
        open(true, false); play(1, 8, 2);
        tab(1); a.open(a.player.library().groups(Groups.ARTIST).get(0)); idle(800);
        Page album = a.front();
        a.openPlayer(); idle(800);
        Page full = a.front();
        a.onStop();
        a.refresh(); // what onStart does before the player is there
        idle(800);
        Assert.assertSame(full, a.front());
        a.onStart(); idle(800);
        Assert.assertNotNull(a.player); Assert.assertSame(full, a.front());
        a.back(); idle(800);
        Assert.assertSame(album, a.front());
    }

    static Page.Row marked(View v) {
        if (v instanceof Page.Row && v.isShown() && ((Page.Row) v).bars.getVisibility() == View.VISIBLE) return (Page.Row) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { Page.Row r = marked(((ViewGroup) v).getChildAt(i)); if (r != null) return r; }
        return null;
    }

    /** The playing song's row stands out, follows the music, and its bars only move while they are seen and music plays. */
    @Test public void playingRow() throws Exception {
        open(true, false); play(3, 4, 2);
        tab(1); words(a.screen, "Songs").performClick(); idle(500); shot("playing");
        see(songs(3).get(0)); Page.Row r = marked(a.front());
        Assert.assertEquals(songs(3).get(0).title, r.title.getText().toString()); Assert.assertEquals("Playing", r.end.getText().toString()); Assert.assertTrue(r.bars.moving);
        a.player.pause(false); idle(300); r = marked(a.front());
        Assert.assertEquals("Paused", r.end.getText().toString()); Assert.assertFalse(r.bars.moving);
        a.player.toggle(); a.player.next(); idle(500); see(songs(4).get(0)); r = marked(a.front());
        Assert.assertEquals(songs(4).get(0).title, r.title.getText().toString()); Assert.assertTrue(r.bars.moving);
        ViewGroup list = (ViewGroup) r.getParent(); int cards = 0;
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).getBackground() instanceof Playing.Card) cards++;
        Assert.assertEquals("the row before is a plain one again", 1, cards);
        Menus.queue(a); idle(800); shot("playing-queue");
        Page.Row q = marked(Sheet.current.content); Assert.assertTrue(q.bars.moving);
        a.player.pause(false); idle(300); Assert.assertEquals("Paused", marked(Sheet.current.content).end.getText().toString());
        a.player.toggle(); idle(300); Sheet.dismissCurrent(); idle(800);
        r = marked(a.front()); a.openPlayer(); idle(800); Assert.assertFalse("under the full player", r.bars.moving);
        a.back(); idle(800); a.picks.begin(null); idle(500); shot("playing-picking"); Assert.assertTrue(marked(a.front()).bars.moving);
    }

    /** On a small phone, or with large letters, it can be further down. */
    void see(Track t) { ListView l = find(a.front(), ListView.class); for (int i = 0; i < l.getCount(); i++) if (l.getItemAtPosition(i) == t) l.setSelectionFromTop(i, 100); idle(300); }

    /** The list of what comes next moves on with the music. */
    @Test public void upNextFollows() throws Exception {
        open(true, false); play(1, 8, 2);
        Menus.queue(a); idle(800);
        ListView l = find(Sheet.current.content, ListView.class);
        int before = l.getAdapter().getCount();
        a.player.next(); idle(500);
        Assert.assertEquals(before - 1, l.getAdapter().getCount());
    }

    /** A finger on the list of what comes next, in its own pixels. */
    void finger(Reorder l, int what, float x, float y) {
        int[] at = new int[2]; l.getLocationInWindow(at); long now = android.os.SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, what, at[0] + x, at[1] + y, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    Reorder upNext() { Menus.queue(a); idle(800); return find(Sheet.current.content, Reorder.class); }
    /** Track ids from the playing song on. */
    List<Long> queued() { List<Long> o = new ArrayList<Long>(); PlayQueue q = a.player.queue; for (int i = q.position(); i < q.size(); i++) o.add(q.items().get(i).trackId); return o; }
    static List<Long> moved(List<Long> was, int from, int to) { List<Long> o = new ArrayList<Long>(was); o.add(to, o.remove(from)); return o; }
    static void straight(Reorder l) { for (int i = 0; i < l.getChildCount(); i++) { View v = l.getChildAt(i); Assert.assertEquals("row " + i, 0, v.getTranslationY(), 0); Assert.assertEquals("row " + i, 1, v.getTransitionAlpha(), 0); Assert.assertEquals("row " + i, 1, v.getScaleX(), 0); } }
    static float middle(Reorder l, int row) { View v = l.getChildAt(row); return (v.getTop() + v.getBottom()) / 2f; }
    void slide(Reorder l, float x, float from, float to) { for (int i = 1; i <= 12; i++) finger(l, MotionEvent.ACTION_MOVE, x, from + (to - from) * i / 12); }

    @Test public void dragInQueue() throws Exception {
        open(true, false); a.playAll(songs(1, 8, 2, 9, 4, 5), 0, false); idle(400); Track on = a.player.current(); List<Long> was = queued();
        Reorder l = upNext(); shot("queue-handles"); float grip = l.getWidth() - Ui.dp(30), text = Ui.dp(120);
        // down by the handle: the sheet stays, the others make room
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 1)); Assert.assertTrue(l.dragging());
        slide(l, grip, middle(l, 1), middle(l, 3) + Ui.dp(10)); idle(300); shot("queue-dragging"); Assert.assertEquals("not before it is let go", was, queued());
        finger(l, MotionEvent.ACTION_UP, grip, middle(l, 3) + Ui.dp(10)); was = moved(was, 1, 3); Assert.assertEquals("down by two", was, queued()); idle(600); straight(l); shot("queue-dropped");
        Assert.assertNotNull("the sheet is still there", Sheet.current); Assert.assertSame("the song goes on", on, a.player.current()); Assert.assertTrue(a.player.playing());
        // up, over the playing song: right behind it
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 4)); slide(l, grip, middle(l, 4), -Ui.dp(30)); finger(l, MotionEvent.ACTION_UP, grip, -Ui.dp(30)); was = moved(was, 4, 1); Assert.assertEquals("up to the top", was, queued()); idle(600); straight(l);
        // held anywhere on the row
        finger(l, MotionEvent.ACTION_DOWN, text, middle(l, 2)); idle(900); Assert.assertTrue("held", l.dragging()); slide(l, text, middle(l, 2), middle(l, 1)); finger(l, MotionEvent.ACTION_UP, text, middle(l, 1)); was = moved(was, 2, 1); Assert.assertEquals(was, queued()); idle(600); straight(l);
        Assert.assertSame("a held song isn't tapped", on, a.player.current()); Assert.assertNotNull(Sheet.current);
        // touched and let go, or taken away by Android: nothing happens
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 2)); finger(l, MotionEvent.ACTION_UP, grip, middle(l, 2)); idle(600); Assert.assertEquals(was, queued()); straight(l);
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 2)); slide(l, grip, middle(l, 2), middle(l, 4)); finger(l, MotionEvent.ACTION_CANCEL, grip, middle(l, 4)); idle(600); Assert.assertEquals(was, queued()); straight(l);
        l.getChildAt(2).performLongClick(); Assert.assertFalse("no finger, nothing to follow", l.dragging());
        // the playing song stays on top
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 0)); Assert.assertFalse(l.dragging()); finger(l, MotionEvent.ACTION_CANCEL, grip, middle(l, 0)); idle(300);
        // a screen reader has actions instead
        l.getChildAt(2).performAccessibilityAction(0x01000001, null); idle(300); was = moved(was, 2, 1); Assert.assertEquals(was, queued()); l.getChildAt(1).performAccessibilityAction(0x01000002, null); idle(300); was = moved(was, 1, 2); Assert.assertEquals(was, queued());
        Assert.assertFalse("nothing above the playing song", l.getChildAt(1).performAccessibilityAction(0x01000001, null)); Assert.assertFalse(l.getChildAt(queued().size() - 1).performAccessibilityAction(0x01000002, null));
        // what was moved up comes next
        long next = was.get(1); a.player.next(); idle(500); Assert.assertEquals(next, a.player.current().id);
        // a tap still jumps, and down from the title still closes
        next = queued().get(1); float tap = middle(l, 1); finger(l, MotionEvent.ACTION_DOWN, text, tap); finger(l, MotionEvent.ACTION_UP, text, tap); idle(900); Assert.assertEquals(next, a.player.current().id); Assert.assertNull(Sheet.current);
    }

    void sideways(Reorder l, int row, float from, float to) { float y = middle(l, row); finger(l, MotionEvent.ACTION_DOWN, from, y); for (int i = 1; i <= 10; i++) finger(l, MotionEvent.ACTION_MOVE, from + (to - from) * i / 10, y + i % 3); }
    static List<Long> without(List<Long> was, int at) { List<Long> o = new ArrayList<Long>(was); o.remove(at); return o; }

    /** A song is swiped out of the queue to either side, and Undo puts it back where it was. */
    @Test public void swipeOutOfQueue() throws Exception {
        open(true, false); a.playAll(songs(1, 8, 2, 9, 4, 5), 0, false); idle(400); Track on = a.player.current(); List<Long> was = queued();
        Reorder l = upNext(); float mid = l.getWidth() / 2f, far = l.getWidth() * 0.45f; View undo = words(Sheet.current.panel, "Undo"); Assert.assertNull("nothing to undo yet", undo);
        sideways(l, 2, mid, mid + far); Assert.assertEquals("not before it is let go", was, queued()); finger(l, MotionEvent.ACTION_UP, mid + far, middle(l, 2)); idle(600);
        Assert.assertEquals(without(was, 2), queued()); straight(l); for (int i = 0; i < l.getChildCount(); i++) { Assert.assertEquals(0, l.getChildAt(i).getTranslationX(), 0); Assert.assertEquals(1, l.getChildAt(i).getAlpha(), 0); } shot("queue-swiped");
        Assert.assertNotNull("the sheet stays", Sheet.current); Assert.assertSame("no tap comes of it", on, a.player.current());
        inSheet("Undo"); Assert.assertEquals("back in its place", was, queued()); Assert.assertNull(words(Sheet.current.panel, "Undo"));
        // to the left, two right after each other; the last one comes back
        for (int i = 0; i < 2; i++) { sideways(l, 3, mid + far / 2, mid - far); finger(l, MotionEvent.ACTION_UP, mid - far, middle(l, 3)); } idle(600); Assert.assertEquals(without(without(was, 3), 3), queued()); inSheet("Undo"); Assert.assertEquals(without(was, 3), queued()); was = queued();
        // only a little way, or taken away by Android
        float y = middle(l, 2); finger(l, MotionEvent.ACTION_DOWN, mid, y); for (int i = 1; i <= 10; i++) { finger(l, MotionEvent.ACTION_MOVE, mid + Ui.dp(6) * i, y); idle(60); } idle(300); finger(l, MotionEvent.ACTION_UP, mid + Ui.dp(60), y); idle(600); Assert.assertEquals(was, queued()); straight(l);
        sideways(l, 2, mid, mid + far); finger(l, MotionEvent.ACTION_CANCEL, mid + far, middle(l, 2)); idle(600); Assert.assertEquals(was, queued()); Assert.assertEquals(0, l.getChildAt(2).getTranslationX(), 0);
        // the playing song stays
        sideways(l, 0, mid, mid + far); finger(l, MotionEvent.ACTION_UP, mid + far, middle(l, 0)); idle(600); Assert.assertEquals(was, queued());
        // the song in the hand begins to play
        if (Sheet.current == null) l = upNext();
        sideways(l, 1, mid, mid + far); a.player.next(); idle(400); finger(l, MotionEvent.ACTION_UP, mid + far, middle(l, 1)); idle(600); was.remove(0); Assert.assertEquals(was, queued());
        // a screen reader has an action instead
        if (Sheet.current == null) l = upNext();
        Assert.assertTrue(l.getChildAt(1).performAccessibilityAction(0x01000003, null)); idle(300); Assert.assertEquals(without(was, 1), queued()); Assert.assertFalse("not the one that plays", l.getChildAt(0).performAccessibilityAction(0x01000003, null));
        // shuffled: back in both orders
        inSheet("Undo"); Sheet.dismissCurrent(); idle(800); a.player.toggleShuffle(); idle(300); was = queued(); String all = a.player.queue.encode(); l = upNext(); sideways(l, 1, mid, mid + far); finger(l, MotionEvent.ACTION_UP, mid + far, middle(l, 1)); idle(600); inSheet("Undo"); Assert.assertEquals(all, a.player.queue.encode());
    }

    /** What a line does is there when it is held, and what a list can do is in its dots. */
    @Test public void linesAndDots() throws Exception {
        PlayerServiceTest.withEffects(); open(true, false); history(); play(1, 8, 2);
        View added = words(a.front(), "Recently added"); added.performClick(); idle(400); shot("home-added"); Assert.assertTrue(words(a.front(), "Recently added").isSelected()); words(a.front(), "Recently played").performClick(); idle(300); Assert.assertTrue(words(a.front(), "Recently played").isSelected());
        Menus.settings(a); idle(900); Assert.assertNull(words(Sheet.current.panel, "When the queue ends, songs like the last one follow"));
        View v = words(Sheet.current.panel, "Keep the music going"); while (!v.isLongClickable()) v = (View) v.getParent(); v.performLongClick(); idle(300); Assert.assertNotNull(words(Sheet.current.panel, "When the queue ends, songs like the last one follow")); Assert.assertFalse("only read", a.player.goesOn()); shot("settings-held");
        unfold("Permissions and notifications"); idle(600); shot("settings-more"); Assert.assertNotNull(words(Sheet.current.panel, "Look for new music")); Sheet.dismissCurrent(); idle(900);
        Menus.song(a, songs(1).get(0), null, -1); idle(900); unfold("Delete from this phone"); idle(300); shot("song-menu-more"); Sheet.dismissCurrent(); idle(900);
        a.player.sleepIn(30); Menus.sleep(a); idle(900); shot("timer-on"); inSheet("Turn off"); Assert.assertNull(a.player.sleepText()); Menus.sleep(a); idle(900); shot("timer"); inSheet("This song"); Assert.assertNotNull(a.player.sleepText());
        a.openEqualizer(); idle(900); v = words(a.front(), "Tune by ear"); while (!v.isLongClickable()) v = (View) v.getParent(); v.performLongClick(); v = words(a.front(), "Fuller when quiet"); while (!v.isLongClickable()) v = (View) v.getParent(); v.performLongClick(); idle(300); shot("equalizer-held"); Assert.assertNotNull(words(a.front(), "More bass at low volume")); a.back(); idle(900);
        a.openAuto(3); idle(900); int n = a.front().shown().size(); Assert.assertTrue(n > 0); press("List options"); idle(900); shot("auto-menu"); inSheet("Select songs"); Assert.assertTrue(a.picks.on()); shot("auto-picking"); a.back(); idle(300);
        a.openGroup(Groups.ALBUM, songs(1).get(0)); idle(900); press("Album options"); idle(900); inSheet("Select songs"); Assert.assertTrue(a.picks.on()); shot("album-picking"); a.back(); a.back(); idle(900);
        tab(1); words(a.screen, "Songs").performClick(); idle(400); words(a.screen, "By title").performClick(); idle(900); inSheet("Select songs"); Assert.assertTrue(a.picks.on());
    }

    /** The song ends while another one is in the hand, and then the one in the hand is what plays. */
    @Test public void dragWhileSongsEnd() throws Exception {
        open(true, false); play(1, 8, 2, 9, 4, 5); Reorder l = upNext(); List<Long> was = queued(); float grip = l.getWidth() - Ui.dp(30), to = middle(l, 4);
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 2)); slide(l, grip, middle(l, 2), to); a.player.next(); idle(400); Assert.assertTrue("still held", l.dragging());
        finger(l, MotionEvent.ACTION_UP, grip, middle(l, 4)); idle(600); was.remove(0); Assert.assertEquals(moved(was, 1, 4), queued()); straight(l);
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 1)); a.player.next(); idle(400); Assert.assertFalse("it plays now", l.dragging()); was = queued(); finger(l, MotionEvent.ACTION_MOVE, grip, middle(l, 2)); finger(l, MotionEvent.ACTION_UP, grip, middle(l, 2)); idle(600); Assert.assertEquals(was, queued()); straight(l);
        finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 1)); slide(l, grip, middle(l, 1), middle(l, 2)); a.onBackPressed(); idle(900); Assert.assertNull("Back closes it, also now", Sheet.current); Assert.assertEquals(was, queued());
    }

    /** A long queue scrolls when a song is held near the edge, all the way to the end and back. */
    @Test public void dragFar() throws Exception {
        open(true, false); int[] many = new int[120]; for (int i = 0; i < many.length; i++) many[i] = 1 + i % 13; play(many); a.player.pause(false); Reorder l = upNext(); List<Long> was = queued(); float grip = l.getWidth() - Ui.dp(30), foot = l.getHeight() - l.getPaddingBottom() - Ui.dp(4);
        long key = l.getItemIdAtPosition(2); finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, 2)); slide(l, grip, middle(l, 2), foot); for (int i = 0; i < 60; i++) idle(250);
        Assert.assertTrue("at the end", l.getLastVisiblePosition() >= was.size() - 1); finger(l, MotionEvent.ACTION_UP, grip, foot); idle(600); shot("queue-far"); Assert.assertEquals(key, l.getItemIdAtPosition(was.size() - 1)); was = moved(was, 2, was.size() - 1); Assert.assertEquals(was, queued()); straight(l);
        int row = l.getChildCount() - 2; finger(l, MotionEvent.ACTION_DOWN, grip, middle(l, row)); slide(l, grip, middle(l, row), 4); for (int i = 0; i < 60; i++) idle(250);
        Assert.assertEquals("at the top", 0, l.getFirstVisiblePosition()); finger(l, MotionEvent.ACTION_UP, grip, 4); idle(600); Assert.assertEquals(key, l.getItemIdAtPosition(1)); Assert.assertEquals(moved(was, was.size() - 1, 1), queued()); straight(l);
    }

    /** A paused player ends when the app is left. A sheet that is still open must not start it again beside the new one. */
    @Test public void noSecondPlayer() throws Exception {
        open(true, false); play(1, 8, 2); a.player.pause(false); idle(300);
        Menus.queue(a); a.openEqualizer(); idle(800);
        PlayerService old = a.player;
        a.onStop(); life.destroy();
        find(a.screen, EqualizerPage.class); // still there; a touch before the player is back does nothing
        View warm = words(a.screen, "Warm"); if (warm != null) warm.performClick();
        life = Robolectric.buildService(PlayerService.class).create();
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, PlayerService.class), life.get().onBind(new Intent().setAction(PlayerService.ACTION_LOCAL)));
        a.onStart(); idle(1500);
        Assert.assertNotSame(old, a.player);
        Assert.assertNull("the old player's sheet is gone", Sheet.current);
    }

    void touch(View v) {
        int[] at = new int[2]; v.getLocationInWindow(at);
        long now = android.os.SystemClock.uptimeMillis();
        for (int what : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) { MotionEvent e = MotionEvent.obtain(now, now, what, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); }
        ShadowLooper.idleMainLooper(); // the click, but no time for a sheet to go away
    }

    /** A sheet takes a moment to go away, and a quick second tap still finds its buttons. */
    @Test public void tappedTwice() throws Exception {
        open(true, false); play(1, 8, 2);
        int size = a.player.queue.size();
        Menus.song(a, songs(5).get(0), null, -1); idle(800);
        View add = said(Sheet.current.panel, "Add to the queue");
        Sheet s = Sheet.current; s.closing = true; // on its way out; here that takes no time
        touch(add); Assert.assertEquals(size, a.player.queue.size());
        s.closing = false; touch(add); idle(800); Assert.assertEquals(size + 1, a.player.queue.size());
        Menus.newPlaylist(a, null); idle(800);
        find(Sheet.current.panel, EditText.class).setText("Road");
        View create = words(Sheet.current.panel, "Create"); touch(create); touch(create); idle(800);
        Assert.assertEquals(1, a.store.playlists().size());
        Menus.newPlaylist(a, null); idle(800);
        EditText e = find(Sheet.current.panel, EditText.class); e.setText("Rain");
        e.onEditorAction(0); e.onEditorAction(0); idle(800); // Enter on a keyboard, down and up
        Assert.assertEquals(2, a.store.playlists().size());
        Assert.assertNull(Sheet.current);
    }

    /** The record only turns where it is seen. */
    @Test public void recordRestsUnderOtherPages() throws Exception {
        open(true, false); play(1, 8, 2);
        Covers.CoverView home = playing(a.front()); Assert.assertTrue(home.spinning);
        a.open(a.player.library().groups(Groups.ARTIST).get(0)); idle(800); Assert.assertFalse("under an artist", home.spinning);
        a.openPlayer(); idle(800);
        Covers.CoverView full = playing(a.front()); Assert.assertTrue(full.spinning); Assert.assertFalse(home.spinning);
        a.openEqualizer(); idle(800); Assert.assertFalse("under the equalizer", full.spinning);
        a.back(); idle(800); Assert.assertTrue(full.spinning);
        a.back(); a.back(); idle(800); Assert.assertTrue("home again", home.spinning);
    }
    static Covers.CoverView playing(View v) {
        if (v instanceof Covers.CoverView && ((Covers.CoverView) v).spinning) return (Covers.CoverView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { Covers.CoverView c = playing(((ViewGroup) v).getChildAt(i)); if (c != null) return c; }
        return null;
    }

    /** Music was allowed in Android's settings while a widget or a car kept the player running. */
    @Test public void allowedElsewhere() throws Exception {
        open(false, false); Assert.assertNull(a.player.library());
        a.onStop(); idle(300);
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO);
        a.onStart(); a.onResume(); idle(800);
        Assert.assertNotNull(a.player.library());
    }

    /** The list of what was found starts at the top for new words, and the keyboard gets out of its way. */
    @Test public void searching() throws Exception {
        open(true, false); tab(2);
        android.widget.EditText field = find(a.screen, android.widget.EditText.class); ListView list = find(a.front(), ListView.class);
        org.robolectric.shadows.ShadowInputMethodManager keys = shadowOf(a.getSystemService(android.view.inputmethod.InputMethodManager.class));
        a.front().toTop(); idle(300); Assert.assertTrue(keys.isSoftInputVisible());
        field.setText("a"); idle(300); list.setSelection(8); idle(300); Assert.assertTrue(list.getFirstVisiblePosition() > 0);
        field.setText("e"); idle(300); Assert.assertEquals(0, list.getFirstVisiblePosition()); Assert.assertEquals(0, list.getChildAt(0).getTop());
        shadowOf(list).getOnScrollListener().onScrollStateChanged(list, android.widget.AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL);
        Assert.assertFalse("scrolling", keys.isSoftInputVisible());
        a.front().toTop(); field.setText("low"); idle(300); Assert.assertTrue(keys.isSoftInputVisible());
        list.setSelection(1); idle(300); list.getChildAt(list.getChildCount() - 2).performClick(); idle(300); // the last one holds the songs with such lyrics
        Assert.assertFalse("a song was tapped", keys.isSoftInputVisible()); Assert.assertNotNull(a.player.current());
    }

    /** It takes a moment to reach the player again; the end of a list must not jump meanwhile. */
    @Test public void comingBackKeepsTheRoom() throws Exception {
        open(true, false); play(1, 8); a.player.pause(false); if (a.front() instanceof PlayerPage) a.closePlayer(); tab(1); idle(600);
        int room = a.front().bottom; View mini = find(a.screen, MainActivity.MiniPlayer.class); Assert.assertEquals(View.VISIBLE, mini.getVisibility());
        a.onStop(); a.onStart();
        if (a.player != null) a.player = null; // Android answers later than the test's
        a.refresh();
        Assert.assertEquals(room, a.front().bottom); Assert.assertEquals(View.VISIBLE, mini.getVisibility());
    }

    /** Opened from the note of a search long ago, then from the recent apps after Android ended Octave. */
    @Test public void oldNoteOpensNothing() throws Exception {
        open(true, false);
        for (int i = 0; i < 3; i++) {
            Intent in = new Intent(app, MainActivity.class).putExtra(Steady.PAGE, "optimize"); if (i == 1) in.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY);
            ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class, in); a = c.get(); a.setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
            if (i == 2) { android.os.Bundle b = new android.os.Bundle(); b.putInt("tab", 0); c.setup(b); } else c.setup();
            idle(1500);
            Assert.assertEquals("" + i, i == 0, a.front() instanceof OptimizePage);
        }
    }

    /** A cover that was replaced shows at once, on screen and to the player. */
    @Test public void newCover() throws Exception {
        open(true, false); play(1, 8);
        final List<Bitmap> seen = new ArrayList<Bitmap>();
        Covers.CoverView v = new Covers.CoverView(a, true, 12).watch(new Covers.CoverView.Watcher() { public void cover(Bitmap b) { seen.add(b); } });
        Track t = songs(1).get(0);
        v.show(t); idle(500); v.show(t); idle(500);
        Bitmap old = seen.get(seen.size() - 1), told = a.player.art(); Assert.assertNotNull(old); Assert.assertNotNull(told);
        int n = seen.size();
        Covers.forget(); v.show(t); idle(500);
        Assert.assertEquals("the same picture is left alone", n, seen.size());
        Thumbs.replaced = true;
        try {
            Covers.forget(); v.show(t); idle(500);
            Assert.assertEquals(n + 1, seen.size()); Assert.assertFalse(old.sameAs(seen.get(n)));
            empty = true; a.player.pause(false); a.player.reload(); idle(300); empty = false; a.player.reload(); idle(800);
            Assert.assertFalse(told.sameAs(a.player.art()));
        } finally { Thumbs.replaced = false; Covers.forget(); }
    }

    @Test public void home() throws Exception {
        open(true, false); history(); play(1, 8, 2, 9, 4);
        shot("home-ferry");
        find(a.screen, ScrollView.class).scrollTo(0, 420); shot("home-scrolled"); find(a.screen, ScrollView.class).scrollTo(0, 0);
        play(2, 8); shot("home-lanterns");
        play(3, 8); shot("home-orchard");
        play(14, 7); shot("home-no-cover");
    }
    @Test public void homeStates() throws Exception { open(true, false); shot("home-first-time"); }
    @Test public void homeAsk() throws Exception { open(false, false); shot("home-ask"); }
    @Test public void homeEmpty() throws Exception { open(true, true); shot("home-empty"); }

    /** Headphones that are always there and do as they are told. */
    static class Worn extends Headphones {
        final Headset h;
        final MainActivity a;
        String name;
        int state = READY;
        Worn(MainActivity a, boolean sony) throws IOException {
            super(a, new Listener() { public void headphonesChanged() { } });
            this.a = a;
            name = sony ? "WH-1000XM6" : "Bose QC Ultra Earbuds";
            Headset.Wire w = new Headset.Wire() { public void write(byte[] b) throws IOException { if (Worn.this.sony) answer(b); } public void changed() { } public long now() { return 0; } };
            this.sony = sony;
            h = sony ? new Sony(w, true) : new Bose(w);
            if (sony) h.start();
            else for (String s : new String[]{"0202030c46ffff015affff0237ffff03", mode(0, "Quiet"), mode(1, "Aware"), mode(2, "Immersion"), "1f03030100", "1f0a03050200000001"}) { byte[] f = bytes(s); h.received(f, f.length); }
        }
        final boolean sony;
        /** Their own equalizer, and whether they take a new sound. */
        String curve = "06060606060606060606";
        boolean takes = true;
        void answer(byte[] f) throws IOException {
            if (f[1] != 0x0c) return;
            StringBuilder p = new StringBuilder(); for (int i = 7; i < f.length - 2; i++) p.append(String.format("%02x", f[i]));
            byte[] ok = Sony.frame(1, 1 - f[2], new byte[0]); h.received(ok, ok.length);
            String q = p.toString(), says = q.equals("0000") ? "0100030030320000" : q.equals("2200") ? "23005500" : q.equals("6619") && h.modes.isEmpty() ? "671901010000050000" : q.equals("500401") ? "51040a0d09" : q.equals("5604") ? "5704a00a" + curve : null;
            if (q.startsWith("5804a00a") && takes) curve = q.substring(8);
            if (says != null) { byte[] s = Sony.frame(0x0c, 0, bytes(says)); h.received(s, s.length); }
        }
        @Override void setSound(int[] l) { try { h.setSound(l); } catch (IOException e) { throw new AssertionError(e); } told(); }
        static String mode(int id, String n) { StringBuilder s = new StringBuilder(String.format("1f060330%02x0000000000", id)); for (int i = 0; i < 42; i++) s.append(String.format("%02x", i < n.length() ? (int) n.charAt(i) : 0)); return s.toString(); }
        static byte[] bytes(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }
        @Override int state() { return state; }
        @Override String name() { return name; }
        @Override Headset headset() { return state == READY ? h : null; }
        @Override void open(android.media.AudioDeviceInfo to, boolean again) { }
        @Override void rest() { }
        @Override void close() { }
        @Override void choose(int m) { try { h.choose(m); } catch (IOException e) { throw new AssertionError(e); } told(); }
        @Override void setLevel(int v) { try { h.setLevel(v); } catch (IOException e) { throw new AssertionError(e); } told(); }
        void told() { a.headphonesChanged(); }
    }

    Worn wear(boolean sony) throws Exception { Worn w = new Worn(a, sony); a.phones = w; w.told(); idle(300); return w; }
    View sheet(String s) { View v = said(Sheet.current.panel, s); Assert.assertNotNull("the sheet has no " + s, v); return v; }

    @Test public void headphones() throws Exception {
        open(true, false); history(); play(1, 8, 2, 9, 4);
        Worn w = wear(true); shot("worn-home");
        press("WH-1000XM6, battery 85%. Headphones"); idle(900); shot("worn-sony");
        SeekBar much = null;
        Assert.assertNull("nothing to slide while cancelling", find(Sheet.current.panel, SeekBar.class));
        sheet("Ambient").performClick(); idle(500); shot("worn-ambient");
        Assert.assertEquals(Sony.AMBIENT, w.h.mode); Assert.assertTrue(sheet("Ambient").isSelected());
        much = find(Sheet.current.panel, SeekBar.class);
        Assert.assertEquals("level 5 of 1 to 20", 4, much.getProgress()); Assert.assertEquals(19, much.getMax());
        much.setProgress(19); Assert.assertEquals(20, w.h.level); much.setProgress(0); Assert.assertEquals(1, w.h.level);
        w.state = Headphones.BUSY; w.told(); shot("worn-busy");
        w.state = Headphones.CONNECTING; w.told(); shot("worn-connecting");
        w.name = null; w.told(); idle(900);
        Assert.assertNull("taking them off closes the sheet", Sheet.current); shot("worn-off");
        w = wear(false); shot("worn-home-bose");
        press("Bose QC Ultra Earbuds, battery 70%. Headphones"); idle(900); shot("worn-bose");
        sheet("Aware").performClick(); Assert.assertEquals(1, w.h.mode);
        ((View) words(Sheet.current.panel, "Equalizer").getParent()).performClick(); idle(900); Assert.assertTrue(a.front() instanceof EqualizerPage); shot("worn-equalizer");
        a.back(); idle(500);
        w.state = Headphones.ASK; w.told(); shot("worn-ask");
        press("Bose QC Ultra Earbuds, connect. Headphones");
        Assert.assertArrayEquals(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, shadowOf(a).getLastRequestedPermission().requestedPermissions);
    }

    /** The equalizer's sound goes into the headphones, follows the sliders there, and comes out again. */
    @Test public void keptInTheHeadphones() throws Exception {
        PlayerServiceTest.withEffects();
        PlayerServiceTest.plug(RuntimeEnvironment.getApplication(), "WH-1000XM6", android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        open(true, false); history(); play(1, 8, 2, 9, 4);
        Assert.assertEquals("bluetooth WH-1000XM6", a.player.pair());
        Worn w = wear(true); a.player.setTone(Tone.SOUNDS[1], true);
        a.openEqualizer(); idle(900); shot("kept-off"); Assert.assertEquals("untouched until asked", "06060606060606060606", w.curve);
        pressWords("Keep in the headphones"); shot("kept-on"); Assert.assertTrue(a.player.keeps()); Assert.assertEquals("On in every app", a.keptSays()); Assert.assertNull("all is well, so nothing is said", words(a.front(), "On in every app"));
        StringBuilder warm = new StringBuilder(); for (int l : Tone.SOUNDS[1]) warm.append(String.format("%02x", l + 6)); Assert.assertEquals(warm.toString(), w.curve); Assert.assertArrayEquals(a.player.toKeep(), a.player.inside());
        pressWords("Bass"); shot("kept-softer"); Assert.assertNotNull(words(a.front(), "On in every app, softer to fit")); Assert.assertTrue(w.curve.startsWith("0c")); Assert.assertArrayEquals(a.player.toKeep(), a.player.inside());
        Sliders all = find(a.front(), Sliders.class); View one = ((ViewGroup) all.getChildAt(0)).getChildAt(0);
        long t = android.os.SystemClock.uptimeMillis(); one.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 5, one.getHeight() * 0.3f, 0)); idle(100); shot("number-left");
        Assert.assertArrayEquals("while the finger moves", a.player.toKeep(), a.player.inside());
        one.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 5, 0, 0)); idle(100); shot("number-top");
        one.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_MOVE, 5, one.getHeight(), 0)); idle(100); shot("number-bottom");
        one.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, 5, one.getHeight(), 0)); idle(100); shot("number-gone"); Assert.assertEquals(-10, a.player.tone()[0]);
        w.takes = false; pressWords("Warm"); shot("kept-not-yet"); Assert.assertNotNull(words(a.front(), "On its way to them")); w.takes = true;
        w.state = Headphones.BUSY; w.told(); pressWords("Bright"); shot("kept-away"); Assert.assertNotNull(words(a.front(), "They get it when Octave reaches them"));
        w = wear(true); Assert.assertArrayEquals("as soon as they are back", a.player.toKeep(), a.player.inside()); Assert.assertNotNull(words(a.front(), "On in every app, softer to fit"));
        pressWords("Outside sound"); idle(900); shot("kept-sheet"); inSheet("Keep in the headphones"); idle(300);
        Assert.assertFalse(a.player.keeps()); Assert.assertEquals("flat again", "06060606060606060606", w.curve); Assert.assertNull(a.player.inside());
        Sheet.dismissCurrent(); idle(800); a.back(); idle(500);
        w.curve = "0b0b0606060606060606"; w.h.refresh(false); byte[] f = Sony.frame(0x0c, 0, Worn.bytes("5904a00a" + w.curve)); w.h.received(f, f.length); w.told();
        a.openEqualizer(); idle(900); shot("kept-other"); Assert.assertNotNull(words(a.front(), "Replaces the sound they have from another app")); a.back(); idle(500);
        Menus.settings(a); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "WH-1000XM6")); shot("settings-worn"); inSheet("WH-1000XM6"); Assert.assertNotNull(a.headphoneCard);
    }

    @Test public void tabs() throws Exception {
        open(true, false); history(); play(1, 8, 2, 9, 4);
        tab(1); shot("library-playlists");
        words(a.screen, "Songs").performClick(); shot("library-songs");
        words(a.screen, "Albums").performClick(); shot("library-albums");
        words(a.screen, "Artists").performClick(); shot("library-artists");
        words(a.screen, "Folders").performClick(); shot("library-folders");
        Assert.assertNull("what is inside HQ is not in the list", words(a.screen, "Live"));
        ((View) words(a.screen, "HQ").getParent().getParent()).performClick(); idle(900); shot("folder");
        final Page hq = a.front(); View fold = said(hq, "4 folders, shown. Hides them");
        fold.performClick(); idle(300); Assert.assertNull("folded away", words(hq, "Live")); shot("folder-folded");
        said(hq, "4 folders, hidden. Shows them").performClick(); idle(300);
        words(hq, "Shuffle").performClick(); idle(300);
        Assert.assertEquals("Shuffle takes the folders inside too", 10, a.player.queue.size());
        ((View) words(hq, "Live").getParent().getParent()).performClick(); idle(900); Assert.assertNotSame(hq, a.front()); shot("folder-inside");
        a.onBackPressed(); idle(900); Assert.assertSame("back to HQ", hq, a.front());
        a.onBackPressed(); idle(900);
        a.openGroup(Groups.ALBUM, songs(2).get(0)); shot("album");
        a.open(a.store.playlists().get(0)); shot("playlist");
        tab(2); shot("search-empty");
        find(a.screen, EditText.class).setText("low"); shot("search");
        find(a.screen, EditText.class).setText("marlow"); shot("search-artist");
    }

    @Test public void player() throws Exception {
        open(true, false); history(); play(1, 8, 2, 9, 4);
        a.openPlayer(); shot("player");
        Menus.queue(a); shot("queue"); Sheet.dismissCurrent(); idle(800);
        a.player.sleepIn(30); a.player.toggleShuffle(); a.player.cycleRepeat(); shot("player-on");
        Menus.song(a, songs(1).get(0), null, -1); shot("song-menu"); Sheet.dismissCurrent(); idle(800);
        press("Lyrics"); idle(900); shot("lyrics"); press("Lyrics, on. Shows the cover again"); idle(300);
        press("Equalizer"); shot("equalizer-flat"); words(a.screen, "Warm").performClick(); shot("equalizer");
        Assert.assertEquals("Warm is saved", 1, Tone.named(a.player.tone()));
        a.back(); idle(300); Assert.assertTrue("back to the player", a.front() instanceof PlayerPage);
        a.back(); idle(800);
        Menus.settings(a); shot("settings"); Sheet.dismissCurrent(); idle(800);
        Menus.newPlaylist(a, null); shot("new-playlist");
    }

    void pressWords(String s) { View v = words(a.front(), s); Assert.assertNotNull("there is no " + s, v); while (!v.isClickable()) v = (View) v.getParent(); Assert.assertTrue(v.isEnabled()); v.performClick(); idle(500); }

    /** What is behind More in a sheet comes out first. */
    static void unfold(String s) { View more = words(Sheet.current.panel, s) != null ? null : words(Sheet.current.panel, "More"); if (more == null) return; while (!more.isClickable()) more = (View) more.getParent(); more.performClick(); ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS); }
    void inSheet(String s) { unfold(s); View v = words(Sheet.current.panel, s); while (!v.isClickable()) v = (View) v.getParent(); v.performClick(); idle(900); }

    @Test public void soundForASong() throws Exception {
        PlayerServiceTest.withEffects();
        open(true, false); history(); play(1, 8, 2, 9, 4);
        a.player.keepSound("My evening", new int[]{3, 2, 1, 0, 0, 0, 0, 0, 1, 2});
        Track t = songs(2).get(0);
        Menus.song(a, t, null, -1); idle(900); shot("song-sound-menu");
        inSheet("Sound for this song"); shot("song-sound-pick"); inSheet("My evening");
        Assert.assertEquals(3, a.player.songSound(t)[0]);
        Assert.assertEquals("only that song", 0, Tone.named(a.player.tone()));
        Menus.song(a, t, null, -1); idle(900); unfold("My evening"); Assert.assertNotNull(words(Sheet.current.panel, "My evening")); shot("song-sound-set");
        Sheet.dismissCurrent(); idle(800);
    }

    /** The line under the sliders: by finger, for every sound, and gone once a slider is moved by itself. */
    @Test public void strength() throws Exception {
        PlayerServiceTest.withEffects();
        open(true, false); history(); play(1, 8, 2, 9, 4);
        a.openEqualizer(); idle(900);
        pressWords("Dreamy"); shot("strength-dreamy");
        View line = said(a.front(), "Strength, 100 percent"); Assert.assertNotNull(line);
        finger(line, 0.5f, 0.75f); int now = a.player.strength(); Assert.assertTrue("" + now, now > 140 && now < 170 && now % 5 == 0);
        idle(500); shot("strength-more"); Assert.assertEquals("Dreamy, " + now + "%", Menus.toneName(a.player));
        pressWords("Airy"); Assert.assertEquals("stays for the next sound", now, a.player.strength()); Assert.assertEquals(7, Tone.named(a.player.tone()));
        finger(line, 0.9f, 0.9f); int most = a.player.strength(); Assert.assertTrue(most > 180); shot("strength-most");
        line.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null); Assert.assertTrue(a.player.strength() < most);
        pressWords("Original"); shot("strength-original"); Assert.assertTrue(a.player.original()); pressWords("Yours");
        a.player.setTone(Tone.SOUNDS[7], 50, true); a.refresh(); idle(500);
        View top = said(a.front(), "16 thousand hertz, plus 2 decibels"); Assert.assertNotNull("half of 4", top);
        top.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null); idle(300);
        Assert.assertEquals("what is on screen is the sound now", 100, a.player.strength()); Assert.assertEquals(3, a.player.tone()[9]); Assert.assertEquals(2, a.player.tone()[8]);
        Assert.assertNotNull(said(a.front(), "Strength, 100 percent")); shot("strength-own");
        a.player.setTone(Tone.SOUNDS[1], 0, true); a.refresh(); idle(500); shot("strength-none");
    }

    void finger(View v, float from, float to) {
        long t = android.os.SystemClock.uptimeMillis(); float w = v.getWidth(), y = v.getHeight() / 2f;
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, w * from, y, 0));
        for (int i = 1; i <= 4; i++) v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20 * i, MotionEvent.ACTION_MOVE, w * (from + (to - from) * i / 4), y, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 100, MotionEvent.ACTION_UP, w * to, y, 0));
        idle(300);
    }

    @Test public void byItself() throws Exception {
        PlayerServiceTest.withEffects();
        open(true, false); history(); play(1, 8, 2, 9, 4);
        double[] thin = Spectrum.USUAL.clone();
        for (int b = 0; b < 10; b++) thin[b] /= 10;
        a.player.store.setSpectrum(a.player.current(), thin);
        a.player.setTone(Tone.SOUNDS[1], true);
        a.openEqualizer(); idle(900); shot("itself-off");
        Assert.assertFalse(a.player.smart() || a.player.fuller());
        pressWords("Adjust each song"); Assert.assertTrue(a.player.smart());
        Assert.assertNotNull(words(a.front(), "This song: more bass")); shot("itself-on");
        Assert.assertEquals("the sound itself stays", 1, Tone.named(a.player.tone()));
        pressWords("Fuller when quiet"); Assert.assertTrue(a.player.fuller());
        pressWords("Original"); Assert.assertTrue(a.player.original()); pressWords("Yours");
        a.player.setTone(Tone.SOUNDS[1], false); a.refresh(); idle(500); shot("itself-all-off");
        Assert.assertNull("nothing while the equalizer is off", a.player.smartSays());
        pressWords("Adjust each song"); Assert.assertTrue("turns the equalizer on with it", a.player.toneOn() && a.player.smart());
        pressWords("Adjust each song"); Assert.assertFalse(a.player.smart());
    }

    @Test public void tuneByEar() throws Exception {
        PlayerServiceTest.withEffects();
        open(true, false); history(); play(1, 8, 2, 9, 4);
        a.player.setTone(Tone.SOUNDS[1], true);
        a.openEqualizer(); idle(900); shot("ear-0-page");
        pressWords("Original"); Assert.assertTrue(a.player.original()); Assert.assertEquals("still Warm", 1, Tone.named(a.player.tone())); shot("ear-1-original");
        pressWords("Yours"); Assert.assertNull(a.player.heard()); Assert.assertFalse(a.player.original());
        pressWords("Tune by ear"); shot("ear-2-start");
        Assert.assertNull("listen first", words(a.front(), "A sounds better"));
        pressWords("A"); pressWords("2×"); pressWords("B"); shot("ear-3-heard");
        pressWords("B sounds better");
        for (int i = 0; i < 4; i++) { pressWords("A"); pressWords("B"); pressWords("A"); pressWords("A sounds better"); }
        Assert.assertNotNull(words(a.front(), "Here is your sound")); shot("ear-4-end");
        Assert.assertEquals("nothing is saved yet", 1, Tone.named(a.player.tone()));
        pressWords("10 more rounds"); Assert.assertNotNull(words(a.front(), "Round 1 of 10")); pressWords("A"); shot("ear-5-more");
        for (int i = 0; i < 10; i++) pressWords("I can’t tell");
        pressWords("Before"); pressWords("New");
        double[] heard = a.player.heard();
        pressWords("Name it and save"); find(Sheet.current.panel, EditText.class).setText("My evening"); words(Sheet.current.panel, "Save").performClick(); idle(900);
        int[] now = a.player.tone(); Assert.assertArrayEquals(heard, Tone.strong(now, 100), 0); Assert.assertNull(a.player.heard()); Assert.assertEquals(100, a.player.strength());
        Assert.assertEquals("My evening", Menus.toneName(a.player)); shot("ear-6-saved");
        pressWords("My evening"); shot("ear-7-sheet"); Sheet.dismissCurrent(); idle(900);
        pressWords("Tune by ear"); pressWords("A"); a.back(); idle(300);
        Assert.assertTrue("back goes to the equalizer first", a.front() instanceof EqualizerPage); Assert.assertNull(a.player.heard()); Assert.assertArrayEquals(now, a.player.tone());
        int[] own = now.clone(); own[0] = -9; a.player.setTone(own, true); a.refresh(); idle(400); shot("ear-8-save");
        pressWords("Save this sound"); find(Sheet.current.panel, EditText.class).setText("warm"); words(Sheet.current.panel, "Save").performClick(); idle(900);
        Assert.assertEquals("Warm is Octave’s own", 1, a.player.mine().size()); Sheet.dismissCurrent(); idle(900);
        a.back(); idle(500); Assert.assertFalse(a.front() instanceof EqualizerPage);
    }

    static View said(View v, String s) {
        if (v.isShown() && s.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = said(((ViewGroup) v).getChildAt(i), s); if (t != null) return t; }
        return null;
    }
    void press(String s) { View v = said(a.front(), s); Assert.assertNotNull("nothing says " + s, v); v.performClick(); idle(300); }

    static Covers.CoverView record(View v) { Covers.CoverView c = find(v, Covers.CoverView.class); return c; }

    /** Both choices from Settings, on every screen that has them. */
    @Test public void look() throws Exception {
        open(true, false);
        a.playAll(songs(1, 8), 0, false); idle(400); a.player.seek(90000); idle(600);
        Covers.CoverView home = record(a.screen);
        Menus.settings(a); idle(600); inSheet("Look"); shot("look-settings");
        said(a.getWindow().getDecorView(), "Soft corners").performClick(); idle(600);
        Assert.assertFalse("a square stands still", home.spinning);
        Assert.assertEquals(0f, home.getRotation(), 0f);
        said(a.getWindow().getDecorView(), "Aurora").performClick(); idle(900); shot("look-settings-2");
        Sheet.dismissCurrent(); idle(800); shot("look-home");
        tab(1); shot("look-library");
        a.openPlayer(); shot("look-player"); press("Lyrics"); idle(900); shot("look-lyrics");
        Look.record = true; Look.aurora = false; Look.load(a);
        Assert.assertTrue("kept", !Look.record && Look.aurora);
        a.back(); tab(0); Look.set(a, true, false); a.restyle(); idle(600);
        Assert.assertTrue("it turns again", home.spinning);
    }

    /** The record on Home turns only while music plays and Home is what you see. */
    @Test public void turning() throws Exception {
        open(true, false); a.playAll(songs(1, 8, 2), 0, false); idle(700);
        Covers.CoverView home = record(a.screen);
        Assert.assertTrue("turns while playing", home.spinning);
        a.player.toggle(); idle(300);
        Assert.assertFalse("stops with the music", home.spinning);
        a.player.toggle(); idle(300); a.openPlayer(); idle(900);
        Assert.assertFalse("rests under the full player", home.spinning);
        Assert.assertTrue("the full player's record turns", record(front()).spinning);
        a.back(); idle(900);
        Assert.assertTrue("goes on after it closes", home.spinning);
        tab(1);
        Assert.assertFalse("rests on another tab", home.spinning);
        tab(0);
        Assert.assertTrue("goes on when Home is back", home.spinning);
    }

    View front() { return a.front(); }

    /** The progress bar's colors stay light enough on the darkest and the brightest background there can be. */
    @Test public void accents() {
        Random r = new Random(4);
        for (int n = 0; n < 400; n++) {
            int[] px = new int[576]; int x = r.nextInt() | 0xFF000000, y = r.nextInt() | 0xFF000000;
            for (int i = 0; i < px.length; i++) px[i] = r.nextInt(3) == 0 ? x : y;
            for (int c : Art.accents(px)) Assert.assertTrue(Integer.toHexString(x) + " " + Integer.toHexString(y) + " " + Integer.toHexString(c), (Ui.luminance(c) + .05f) / (Art.BRIGHTEST + .05f) >= 3f);
        }
    }

    void large(String tag) throws Exception {
        open(true, false); history(); play(14, 1, 2);
        shot(tag + "-home"); wear(false); shot(tag + "-worn-home"); press("Bose QC Ultra Earbuds, battery 70%. Headphones"); idle(900); shot(tag + "-worn"); Sheet.dismissCurrent(); idle(800); tab(1); shot(tag + "-playlists"); words(a.screen, "Songs").performClick(); shot(tag + "-library"); words(a.screen, "Albums").performClick(); shot(tag + "-albums"); a.openGroup(Groups.ALBUM, songs(14).get(0)); shot(tag + "-album"); a.openPlayer(); shot(tag + "-player"); press("Lyrics"); idle(900); shot(tag + "-lyrics"); press("Equalizer"); shot(tag + "-equalizer"); PlayerServiceTest.withEffects(); pressWords("Tune by ear"); pressWords("A"); shot(tag + "-ear");
    }
    @Test public void bigText() throws Exception { RuntimeEnvironment.setFontScale(1.6f); large("big"); }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") public void small() throws Exception { large("small"); }
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") public void sideways() throws Exception { large("wide"); }

    // ---------- Full quality ----------

    static BluetoothCodecConfig codec(int type, int rate, int bits, long more) {
        return new BluetoothCodecConfig.Builder().setCodecType(type).setSampleRate(rate).setBitsPerSample(bits).setChannelMode(BluetoothCodecConfig.CHANNEL_MODE_STEREO).setCodecSpecific1(more).build();
    }
    static final int LDAC = BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC, AAC = BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC, HD = BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD;

    /** Headphones whose codec answers as Android would. */
    class Pair extends Quality {
        BluetoothCodecConfig is; final List<BluetoothCodecConfig> can; int writes; boolean refuses, deaf; int late;
        Pair(Context c, BluetoothCodecConfig is, BluetoothCodecConfig... can) { super(c, c.getSharedPreferences("octave", 0)); this.is = is; this.can = Arrays.asList(can); }
        @Override String name() { return "WH-1000XM6"; }
        @Override android.bluetooth.BluetoothDevice device() { return late-- > 0 ? null : org.robolectric.shadow.api.Shadow.newInstanceOf(android.bluetooth.BluetoothDevice.class); }
        @Override boolean linked(android.bluetooth.BluetoothDevice d) { return true; }
        @Override android.bluetooth.BluetoothCodecStatus read(android.bluetooth.BluetoothDevice d) throws ReflectiveOperationException {
            if (refuses) throw new java.lang.reflect.InvocationTargetException(new SecurityException("not linked"));
            return new android.bluetooth.BluetoothCodecStatus.Builder().setCodecConfig(is).setCodecsLocalCapabilities(can).setCodecsSelectableCapabilities(can).build();
        }
        @Override void write(android.bluetooth.BluetoothDevice d, BluetoothCodecConfig want) { writes++; if (!deaf) is = want; }
        String said = "nothing yet";
        void ask(boolean on) { set(on, new Done() { public void done(String s) { said = s; } }); idle(8000); }
    }

    /** Only FLAC, from the Order sheet. */
    @Test public void types() throws Exception {
        open(true, false); play(1); tab(1); words(a.screen, "Songs").performClick(); idle(400);
        words(a.screen, "By title").performClick(); idle(900); shot("type-sheet");
        Assert.assertTrue(words(Sheet.current.panel, "All").isSelected());
        words(Sheet.current.panel, "FLAC").performClick(); idle(900);
        int flac = Groups.ofType(a.player.library().tracks, "FLAC").size();
        Assert.assertTrue(flac > 0 && flac < a.player.library().tracks.size());
        Assert.assertNotNull(words(a.screen, flac + " songs, only FLAC")); shot("type-songs");
        ((View) words(a.screen, "Shuffle all").getParent()).performClick(); idle(600);
        Assert.assertEquals("only FLAC plays", flac, a.player.queue.size()); Assert.assertEquals("FLAC", a.player.current().type);
        words(a.screen, "By title").performClick(); idle(900); Assert.assertTrue(words(Sheet.current.panel, "FLAC").isSelected());
        words(Sheet.current.panel, "All").performClick(); idle(900);
        Assert.assertNotNull(words(a.screen, Groups.count(a.player.library().tracks.size(), "song")));
        a.setType("WMA"); idle(300);
        Assert.assertNotNull("a type that is gone shows everything", words(a.screen, Groups.count(a.player.library().tracks.size(), "song")));
        a.setType(null);
    }

    /** An album and its deluxe edition are one, until they are taken apart in its menu, and one again after that. */
    @Test public void editions() throws Exception {
        deluxe = true;
        try {
            open(true, false); play(1, 8);
            Groups.Group g = a.player.library().group(Groups.ALBUM, "2"); Assert.assertEquals("Paper Lanterns", g.name); Assert.assertEquals(3, g.tracks.size()); Assert.assertEquals(2, g.also.size()); Assert.assertEquals(17, a.player.library().tracks.size());
            tab(1); words(a.screen, "Albums").performClick(); idle(400); Assert.assertNotNull(words(a.screen, "7 albums")); Assert.assertNull(words(a.screen, "Paper Lanterns (Deluxe Edition)")); shot("editions-albums");
            a.open(g); idle(900); Assert.assertNotNull(words(a.front(), "Paper Boat")); shot("editions-album");
            Track low = g.also.get(0); List<Track> on = a.player.library().around(low); Assert.assertTrue(on.contains(low)); Assert.assertEquals(3, on.size());
            a.store.apart.set(g, true); Assert.assertEquals("every file of it", 5, a.store.apart.out(a.player.library()).size()); a.store.apart.set(g, false); Assert.assertEquals(0, a.store.apart.out(a.player.library()).size());
            press("Album options"); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "Paper Lanterns, Paper Lanterns (Deluxe Edition)")); shot("editions-menu"); inSheet("Show as separate albums");
            Assert.assertEquals(8, a.player.library().groups(Groups.ALBUM).size()); Assert.assertEquals(2, a.player.library().group(Groups.ALBUM, "2").tracks.size()); shot("editions-apart");
            press("Album options"); idle(900); inSheet("Combine its editions"); Assert.assertEquals(7, a.player.library().groups(Groups.ALBUM).size());
            Assert.assertEquals("the music goes on", 2, a.player.queue.size());
        } finally { deluxe = false; }
    }

    /** An album and a folder, from their menus to Home, and back again from Settings. */
    @Test public void leftOut() throws Exception {
        open(true, false); history(); play(1, 8);
        a.openGroup(Groups.ALBUM, songs(2).get(0)); idle(900); shot("apart-album");
        press("Album options"); idle(900); shot("apart-menu"); inSheet("Leave out of Shuffle all");
        press("Album options"); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "Put back in Shuffle all")); shot("apart-menu-out"); Sheet.dismissCurrent(); idle(900);
        a.back(); idle(900); tab(1); words(a.screen, "Folders").performClick(); idle(400);
        View hq = (View) words(a.screen, "HQ").getParent().getParent(); Assert.assertTrue(hq.performLongClick()); idle(900); shot("apart-folder-menu"); inSheet("Leave out of Shuffle all");
        words(a.screen, "Artists").performClick(); idle(400); ((View) words(a.screen, "Marlow Quay").getParent().getParent()).performLongClick(); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "Add to a playlist")); Assert.assertNull("not for artists", words(Sheet.current.panel, "Leave out of Shuffle all")); Sheet.dismissCurrent(); idle(900);
        a.openGroup(Groups.ALBUM, songs(1).get(0)); idle(900); press("Album options"); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "With the folder it is in")); shot("apart-menu-inside"); Sheet.dismissCurrent(); idle(900);
        a.back(); idle(900);
        words(a.screen, "Songs").performClick(); idle(400); ((View) words(a.screen, "Shuffle all").getParent()).performClick(); idle(600);
        Assert.assertEquals("10 of 14 are in HQ, the album among them", 4, a.player.queue.size());
        tab(0); Assert.assertNotNull(words(a.screen, "4 songs, 10 left out")); shot("apart-home");
        Menus.settings(a); idle(900); Assert.assertNotNull(words(Sheet.current.panel, "1 album, 1 folder")); shot("apart-settings");
        inSheet("Left out of Shuffle all"); shot("apart-list");
        sheet("Put HQ back in Shuffle all").performClick(); idle(400); Assert.assertNull(words(Sheet.current.panel, "HQ"));
        sheet("Put Paper Lanterns back in Shuffle all").performClick(); idle(400); shot("apart-none"); Sheet.dismissCurrent(); idle(900);
        Assert.assertNotNull(words(a.screen, "14 songs"));
    }

    /** A song with a guest is with its artist, says only who sings along, and is at the end of the guest's page. */
    @Test public void guests() throws Exception {
        guests = true;
        try {
            open(true, false); play(1, 8);
            tab(1); words(a.screen, "Artists").performClick(); idle(400); shot("guests-artists");
            for (Groups.Group g : a.player.library().groups(Groups.ARTIST)) Assert.assertFalse(g.name, g.name.contains("feat") || g.name.contains("Ines Vale") && g.name.length() > 9 || g.name.equals("Odile Renn"));
            Track with = songs(201).get(0);
            Menus.song(a, with, null, -1); idle(900); inSheet("Artist"); Assert.assertNotNull(words(a.front(), "Marlow Quay"));
            Groups.Group m = a.player.library().group(Groups.ARTIST, "marlow quay"), v = a.player.library().group(Groups.ARTIST, "ines vale"); Assert.assertTrue(m.tracks.contains(with)); Assert.assertEquals(2, v.others.size()); Assert.assertTrue(m.others.isEmpty());
            see2("Winter Pier"); shot("guests-page"); Assert.assertNotNull(words(a.front(), "with Ines Vale")); Assert.assertNull(words(a.front(), "With others"));
            a.open(v); idle(900); ListView l = find(a.front(), ListView.class); Assert.assertEquals("a heading above them", v.songs().size() + 2, l.getCount());
            Assert.assertTrue(words(a.front(), "1 album\n" + Groups.count(v.songs().size(), "song") + ", " + minutes(v.songs())) != null);
            l.setSelection(l.getCount() - 1); idle(400); shot("guests-with-others");
            Assert.assertNotNull(words(a.front(), "With others")); Assert.assertNotNull(words(a.front(), "2 songs")); Assert.assertNotNull(words(a.front(), "Marlow Quay feat. Ines Vale"));
            ((View) words(a.front(), "Slack Water").getParent().getParent()).performClick(); idle(500); Assert.assertEquals("the row under the heading is the song it says", "Slack Water", a.player.current().title); Assert.assertEquals(v.songs().size(), a.player.queue.size());
            tab(2); find(a.screen, EditText.class).setText("ines vale"); idle(500); shot("guests-search"); Assert.assertNotNull(words(a.front(), "Slack Water"));
        } finally { guests = false; }
    }
    void see2(String album) { ListView l = find(a.front(), ListView.class); List<Track> t = ((Detail) a.front()).shown(); for (int i = 0; i < t.size(); i++) if (t.get(i).album.equals(album)) { l.setSelectionFromTop(i + 1, 300); break; } idle(400); }
    static String minutes(List<Track> songs) { long ms = 0; for (Track t : songs) ms += t.durationMs; return Groups.minutes(ms); }

    /** A whole album into a playlist: what is there already stays single, and Undo takes out only what came. */
    @Test public void albumToPlaylist() throws Exception {
        guests = true;
        try {
            open(true, false); play(1, 8);
            Groups.Group g = a.player.library().group(Groups.ALBUM, "61"); Store.Playlist p = a.store.create("Evening Drive"), full = a.store.create("Four Albums"), none = a.store.create("Empty");
            a.store.add(p, Arrays.asList(g.tracks.get(1).key, songs(1).get(0).key)); List<String> was = new ArrayList<String>(p.keys); List<String> all = new ArrayList<String>(); for (Track t : songs(1, 2, 3, 4, 5)) all.add(t.key); a.store.add(full, all);
            a.open(g); idle(900); press("Album options"); idle(900); shot("to-playlist-menu"); inSheet("Add to a playlist"); shot("to-playlist-sheet");
            inSheet("Evening Drive"); shot("to-playlist-note"); Assert.assertEquals("one was there", 5, p.keys.size()); Assert.assertEquals(was, p.keys.subList(0, 2)); Assert.assertNotNull(words(a.note, "3 songs added to Evening Drive\n1 was already there"));
            words(a.note, "Undo").performClick(); idle(500); Assert.assertEquals(was, p.keys); Assert.assertFalse(a.note.on());
            press("Album options"); idle(900); inSheet("Add to a playlist"); inSheet("Evening Drive"); a.note.hide();
            press("Album options"); idle(900); inSheet("Add to a playlist"); Assert.assertNotNull(words(Sheet.current.panel, "Already has all of these")); inSheet("Evening Drive"); Assert.assertEquals(5, p.keys.size()); Assert.assertFalse("nothing to undo", a.note.on());
            press("Album options"); idle(900); inSheet("Add to a playlist"); inSheet("New playlist"); Assert.assertEquals("Winter Pier", find(Sheet.current.panel, EditText.class).getText().toString()); shot("to-playlist-new"); int lists = a.store.playlists().size();
            inSheet("Create"); Assert.assertEquals(lists + 1, a.store.playlists().size()); Assert.assertEquals(4, a.store.playlists().get(lists).keys.size());
            words(a.note, "Undo").performClick(); idle(500); Assert.assertEquals("and the new one is gone", lists, a.store.playlists().size());
            int queue = a.player.queue.size(); press("Album options"); idle(900); inSheet("Play next"); Assert.assertEquals(queue + 4, a.player.queue.size()); Assert.assertEquals(g.tracks.get(0).id, a.player.queue.peekNext(false).trackId);
            press("Album options"); idle(900); inSheet("Add to the queue"); Assert.assertEquals(queue + 8, a.player.queue.size());
            a.openPlayer(); idle(900); Menus.song(a, songs(9).get(0), null, -1); idle(900); inSheet("Playlist"); inSheet("Empty"); Assert.assertEquals(1, none.keys.size()); shot("to-playlist-player");
        } finally { guests = false; }
    }

    /** A finger on the record stops it, and it goes on from there. */
    @Test public void heldRecord() throws Exception {
        open(true, false); play(1, 8, 2);
        Covers.CoverView home = playing(a.front()); finger(home, MotionEvent.ACTION_DOWN); Assert.assertFalse("held", home.spinning); float at = home.getRotation();
        idle(1200); a.refresh(); Assert.assertFalse("still held", home.spinning); Assert.assertEquals(at, home.getRotation(), 0.01f); Assert.assertTrue("the music goes on", a.player.playing());
        finger(home, MotionEvent.ACTION_UP); Assert.assertEquals("from where it was", 0f, turned(at, home), 1f); idle(900); Assert.assertTrue(home.spinning); Assert.assertTrue("holding is no tap", a.front() instanceof HomePage);
        a.openPlayer(); idle(900); Covers.CoverView full = playing(a.front()); finger(full, MotionEvent.ACTION_DOWN); idle(1500); Assert.assertFalse(full.spinning); at = full.getRotation(); idle(1500); Assert.assertEquals(at, full.getRotation(), 0.01f);
        finger(full, MotionEvent.ACTION_CANCEL); Assert.assertTrue(full.spinning); Assert.assertEquals(0f, turned(at, full), 1f);
        finger(full, MotionEvent.ACTION_DOWN); a.player.pause(false); idle(300); finger(full, MotionEvent.ACTION_UP); idle(300); Assert.assertFalse("paused meanwhile", full.spinning);
    }
    /** All the way round is where it began. */
    static float turned(float from, View v) { float d = Math.abs(v.getRotation() - from) % 360; return Math.min(d, 360 - d); }
    private static long downAt;
    static void finger(View v, int what) { long now = android.os.SystemClock.uptimeMillis(); if (what == MotionEvent.ACTION_DOWN) downAt = now; MotionEvent e = MotionEvent.obtain(downAt, now, what, v.getWidth() / 2f, v.getHeight() / 2f, 0); v.dispatchTouchEvent(e); e.recycle(); }

    /** From a song, from the player, for several songs, and from the page that lists them all. */
    @Test public void leaveOut() throws Exception {
        open(true, false); history(); play(1, 8);
        Track t = songs(2).get(0);
        Menus.song(a, t, null, -1); idle(900); shot("apart-song-menu"); inSheet("Leave out of Shuffle all"); shot("apart-song-what");
        inSheet("Only this song"); Assert.assertTrue(a.store.apart.has(t));
        a.openPlayer(); idle(900); Track now = a.player.current(); press("More for this song"); idle(900); inSheet("Leave out of Shuffle all"); inSheet("The whole album"); Assert.assertNotNull(a.store.apart.with(a.player.library(), now));
        press("More for this song"); idle(900); unfold("Left out of Shuffle all"); Assert.assertNotNull(words(Sheet.current.panel, "Left out with " + now.album)); shot("apart-song-with"); Sheet.dismissCurrent(); idle(900);
        a.closePlayer(); idle(900);
        a.player.setApart(a.store.apart.with(a.player.library(), now), false); a.player.setApart(java.util.Collections.singletonList(t), false); Assert.assertTrue(a.store.apart.out(a.player.library()).isEmpty());
        tab(1); words(a.screen, "Songs").performClick(); idle(400);
        List<Track> all = a.front().shown();
        a.picks.begin(all.get(0)); a.picks.toggle(all.get(1)); idle(500); shot("apart-picking");
        said(a.picks, "Leave out of Shuffle all").performClick(); idle(600); Assert.assertFalse(a.picks.on()); Assert.assertEquals(2, a.store.apart.alone(a.player.library()).size()); shot("apart-picked");
        ((View) words(a.note, "Undo")).performClick(); idle(400); Assert.assertEquals(0, a.store.apart.alone(a.player.library()).size());
        a.picks.begin(all.get(0)); idle(300); said(a.picks, "Leave out of Shuffle all").performClick(); idle(300); a.note.hide(); a.picks.begin(all.get(0)); idle(500); shot("apart-picking-out");
        said(a.picks, "Put back in Shuffle all").performClick(); idle(300); a.note.hide(); Assert.assertFalse(a.store.apart.has(all.get(0)));
        Menus.apart(a); idle(900); shot("apart-nothing"); inSheet("Add"); Assert.assertTrue(a.front() instanceof ApartPage); shot("apart-page");

        ((View) words(a.front(), "Paper Lanterns").getParent().getParent()).performClick(); idle(400);
        words(a.front(), "Folders").performClick(); idle(600); ((View) words(a.front(), "HQ").getParent().getParent()).performClick(); idle(400); shot("apart-page-folders");
        words(a.front(), "Songs").performClick(); idle(600); shot("apart-page-songs");
        android.widget.EditText e = field(a.front()); e.setText("zzz"); idle(300); shot("apart-page-none"); e.setText("low"); idle(300);
        View row = (View) words(a.front(), "Low Pressure").getParent().getParent(); boolean was = a.store.apart.out(a.player.library()).size() > 0; Assert.assertTrue(was); row.performClick(); idle(400); shot("apart-page-search");
        words(a.front(), "Done").performClick(); idle(900); Assert.assertFalse(a.front() instanceof ApartPage);
        Menus.apart(a); idle(900); shot("apart-list-all"); Sheet.dismissCurrent(); idle(900);
        a.player.setApart(a.player.library().tracks, true); Menus.apart(a); idle(900); Sheet.dismissCurrent(); idle(900);
    }

    static android.widget.EditText field(View v) {
        if (v instanceof android.widget.EditText) return (android.widget.EditText) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) { android.widget.EditText e = field(((android.view.ViewGroup) v).getChildAt(i)); if (e != null) return e; }
        return null;
    }

    @Test public void quality() throws Exception {
        open(true, false);
        int all = BluetoothCodecConfig.SAMPLE_RATE_44100 | BluetoothCodecConfig.SAMPLE_RATE_48000 | BluetoothCodecConfig.SAMPLE_RATE_88200 | BluetoothCodecConfig.SAMPLE_RATE_96000, deep = BluetoothCodecConfig.BITS_PER_SAMPLE_16 | BluetoothCodecConfig.BITS_PER_SAMPLE_24 | BluetoothCodecConfig.BITS_PER_SAMPLE_32;
        BluetoothCodecConfig aac = codec(AAC, BluetoothCodecConfig.SAMPLE_RATE_44100, BluetoothCodecConfig.BITS_PER_SAMPLE_16, 0);
        BluetoothCodecConfig ldac = codec(LDAC, all, deep, 0), hd = codec(HD, BluetoothCodecConfig.SAMPLE_RATE_44100 | BluetoothCodecConfig.SAMPLE_RATE_48000, BluetoothCodecConfig.BITS_PER_SAMPLE_24, 0);
        Pair sony = new Pair(a, aac, aac, ldac); sony.late = 2;
        sony.ask(true);
        Assert.assertEquals("LDAC, 96 kHz, 990 kbps", sony.said);
        Assert.assertEquals(BluetoothCodecConfig.BITS_PER_SAMPLE_32, sony.is.getBitsPerSample()); Assert.assertEquals(1, sony.writes);
        sony.ask(true); Assert.assertEquals("nothing to change", 1, sony.writes);
        sony.ask(false); Assert.assertEquals("LDAC, 96 kHz", sony.said); Assert.assertEquals(Quality.LDAC_VARIABLE, sony.is.getCodecSpecific1());
        Pair stuck = new Pair(a, codec(LDAC, BluetoothCodecConfig.SAMPLE_RATE_48000, BluetoothCodecConfig.BITS_PER_SAMPLE_24, 0), aac, ldac); stuck.deaf = true;
        stuck.ask(true); Assert.assertEquals("says what is, not what was asked", "LDAC, 48 kHz", stuck.said); Assert.assertEquals("asked once", 1, stuck.writes);
        Pair bose = new Pair(a, aac, aac); bose.ask(true); Assert.assertEquals("AAC, 44.1 kHz", bose.said); Assert.assertEquals(0, bose.writes);
        Pair other = new Pair(a, aac, aac, hd); other.ask(true); Assert.assertEquals("aptX HD, 48 kHz", other.said);
        Pair newer = new Pair(a, codec(77, BluetoothCodecConfig.SAMPLE_RATE_48000, BluetoothCodecConfig.BITS_PER_SAMPLE_24, 0), aac, hd); newer.ask(true); Assert.assertEquals("left to Android", 0, newer.writes);
        Pair no = new Pair(a, aac, aac, ldac); no.refuses = true; no.ask(true); Assert.assertNull(no.said);
        shadowOf(a.getPackageManager()).setSystemFeature("android.software.companion_device_setup", true);
        play(1, 8, 2); a.player.quality = sony; sony.ask(true); Menus.settings(a); idle(600); shot("quality-settings");
        View v = words(Sheet.current.panel, "Full quality"); while (!v.isLongClickable()) v = (View) v.getParent(); v.performLongClick(); idle(300); shot("quality-held");
        Assert.assertNotNull(words(Sheet.current.panel, "WH-1000XM6 gets LDAC, 96 kHz, 990 kbps"));
    }
}
