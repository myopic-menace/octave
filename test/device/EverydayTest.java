package com.ev.octave;

import android.content.*;
import android.media.MediaMetadata;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;

/** What a week with Octave runs into: numbers that have to agree everywhere, ways back out of everything, and settings that do what they say and stay. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class, PlayerServiceTest.Session.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EverydayTest {
    final ScreensTest s = new ScreensTest();
    MainActivity a;
    @After public void after() throws Exception { s.after(); }
    void begin() { s.open(true, false); a = s.a; s.history(); }

    static void texts(View v, List<String> out) { if (!v.isShown()) return; if (v instanceof TextView) out.add(((TextView) v).getText().toString()); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out); }
    static String all(View v) { List<String> l = new ArrayList<String>(); texts(v, l); return l.toString(); }
    void has(String what, View v, String s) { String t = all(v); Assert.assertTrue(what + ": no \"" + s + "\" in " + t, t.contains(s)); }
    static Calendar at(int day, int hour) { Calendar c = new GregorianCalendar(2026, 11, day, hour, 30); return c; }

    // ---------- Numbers ----------

    @Test public void theDayOnHome() {
        Locale was = Locale.getDefault(); Locale.setDefault(Locale.US);
        try {
            String[] want = {"Wednesday night", "Wednesday night", "Wednesday night", "Wednesday night", "Wednesday night"};
            for (int h = 0; h < 24; h++) Assert.assertEquals("at " + h, h < 5 ? want[h] : "Thursday " + (h < 12 ? "morning" : h < 17 ? "afternoon" : h < 22 ? "evening" : "night"), HomePage.dayPart(at(24, h)));
        } finally { Locale.setDefault(was); }
    }

    /** Every count and length is the same wherever it is shown, also with songs in a playlist that are gone from the phone. */
    @Test public void countsAgree() {
        begin(); Library l = a.player.library(); int n = l.tracks.size();
        has("home", a.front(), n + " songs on this phone");
        s.tab(1); ScreensTest.words(a.screen, "Songs").performClick(); s.idle(500); has("songs", a.front(), n + " songs");
        for (int kind : new int[]{Groups.ALBUM, Groups.ARTIST}) { int sum = 0; for (Groups.Group g : l.groups(kind)) sum += g.tracks.size(); Assert.assertEquals(n, sum); }
        int inFolders = 0; for (Groups.Group g : l.groups(Groups.FOLDER)) inFolders += g.own; Assert.assertEquals(n, inFolders);
        Store.Playlist p = a.store.playlists().get(0); a.store.add(p, Arrays.asList("Music/gone.mp3")); int real = l.find(p.keys).size(); Assert.assertEquals(3, real);
        ScreensTest.words(a.screen, "Playlists").performClick(); s.idle(500);
        View row = ScreensTest.words(a.screen, p.name); while (!(row instanceof Page.Row)) row = (View) row.getParent(); has("in the list", row, "3 songs");
        a.open(p); s.idle(900); has("on its page", a.front(), "3 songs, "); Assert.assertEquals(3, ScreensTest.find(a.front(), ListView.class).getCount() - 1);
        a.back(); s.idle(900);
        for (int kind : new int[]{Groups.ALBUM, Groups.ARTIST, Groups.FOLDER}) for (Groups.Group g : l.groups(kind)) {
            a.open(g); s.idle(300); long ms = 0; for (Track t : g.tracks) ms += t.durationMs;
            has(g.name, a.front(), Groups.count(g.tracks.size(), "song") + ", " + Groups.minutes(ms));
            a.back(); s.idle(200);
        }
    }

    /** Android's list guessed 3:20, the file plays for 3:58. Home, the player, the small player's bar, the lock screen and the end of the slider go by the file. */
    @Test public void lengthOfThePlayingSong() throws Exception {
        begin(); a.playAll(s.songs(1, 2), 0, false); s.idle(400); a.player.pause(false); a.player.seek(210000); s.idle(300); // the turning record makes the clock run
        Assert.assertEquals(200000, a.player.current().durationMs); Assert.assertEquals(238000, a.player.lengthMs());
        has("home", a.front(), "3:58"); Assert.assertEquals(238000, PlayerServiceTest.Session.song.getLong(MediaMetadata.METADATA_KEY_DURATION));
        a.openPlayer(); s.idle(900); has("player", a.front(), "3:58"); SeekBar bar = ScreensTest.find(a.front(), SeekBar.class); Assert.assertEquals(238000, bar.getMax()); Assert.assertTrue(bar.getProgress() >= 210000);
        a.player.play(); s.idle(40000); Assert.assertEquals("then the next song", 2, a.player.current().id); s.idle(300); has("its own length", a.front(), "3:58");
    }

    /** With thousands of songs reading them takes a moment. The song it stopped at is there at once, and its buttons work. */
    @Test public void homeBeforeTheSongsAreRead() throws Exception {
        begin(); a.playAll(s.songs(1, 2, 3), 1, false); s.idle(400); a.player.pause(false); a.player.seek(61000); s.idle(300);
        final Track was = a.player.current(); a.onStop(); s.life.destroy(); a.finish();
        ScreensTest.hold = new java.util.concurrent.CountDownLatch(1);
        try {
            s.open(true, false); a = s.a; Assert.assertFalse(a.player.loaded()); Assert.assertNull(a.player.current());
            s.shot("before-the-songs");
            for (String w : new String[]{was.title, was.artist, "1:01"}) has("before the songs are read", a.front(), w);
            Assert.assertFalse(all(a.front()).contains("songs on this phone"));
            ScreensTest.said(a.front(), was.title + ", " + was.artist + ". Open the player").performClick(); s.idle(300); Assert.assertTrue(a.front() instanceof HomePage);
            s.tab(1); s.shot("library-before-the-songs"); Assert.assertFalse(all(a.front()), all(a.front()).matches("(?s).*\\b0 .*"));
            ScreensTest.words(a.screen, "Albums").performClick(); s.idle(300); Assert.assertFalse(all(a.front()).contains("0 albums")); s.tab(0);
            ScreensTest.said(a.front(), "Next").performClick(); ScreensTest.said(a.front(), "Play").performClick(); s.idle(300); Assert.assertFalse(a.player.playing());
        } finally { ScreensTest.hold.countDown(); ScreensTest.hold = null; }
        for (int i = 0; i < 200 && !a.player.playing(); i++) s.idle(20);
        s.idle(900); Assert.assertTrue(a.player.playing()); Assert.assertEquals("the next one, as asked", 3, a.player.current().id); Assert.assertTrue(a.front() instanceof PlayerPage);
        a.closePlayer(); s.idle(900); s.tab(1); has("read by now", a.front(), a.albums().size() + " albums");
    }

    static void press(View in, String s) { View v = ScreensTest.words(in, s); while (!v.isClickable()) v = (View) v.getParent(); v.performClick(); }

    /** A song taken out of a playlist by accident comes back to its place. */
    @Test public void outOfAPlaylistAndBack() throws Exception {
        begin(); Store.Playlist p = a.store.playlists().get(0); a.store.add(p, Arrays.asList("Music/gone.mp3")); a.store.add(p, Arrays.asList(s.songs(9).get(0).key)); List<String> was = new ArrayList<String>(p.keys);
        a.open(p); s.idle(900); Track last = s.songs(9).get(0);
        Menus.song(a, last, p, 3); s.idle(500); press(Sheet.current.panel, "Remove from this playlist"); s.idle(900);
        Assert.assertEquals(was.subList(0, 4), p.keys); s.shot("out-of-a-playlist"); has("says so", a.note, last.title);
        press(a.note, "Undo"); s.idle(500); Assert.assertEquals(was, p.keys); Assert.assertFalse(a.note.on());
        Store.Playlist other = a.store.create("Another one"); Menus.addTo(a, s.songs(2), ""); s.idle(400); press(Sheet.current.panel, "Another one"); s.idle(400);
        Menus.addTo(a, s.songs(3), ""); s.idle(400); String l = all(Sheet.current.panel); Assert.assertTrue("the last one first: " + l, l.indexOf("Another one") < l.indexOf(p.name)); Assert.assertEquals(1, other.keys.size());
    }

    // ---------- Getting stuck ----------

    /** Everything that opens closes again with Back, one step at a time, and ends on Home. */
    @Test public void backFromEverywhere() {
        PlayerServiceTest.withEffects();
        begin(); a.playAll(s.songs(1, 8, 2), 0, false); s.idle(400); a.player.pause(false);
        Page home = a.front(); Library l = a.player.library(); final Track t = s.songs(3).get(0);
        Runnable[] pages = {
            new Runnable() { public void run() { s.tab(1); } }, new Runnable() { public void run() { s.tab(2); } }, open(l.groups(Groups.ALBUM).get(0)), open(l.groups(Groups.ARTIST).get(0)), open(l.groups(Groups.FOLDER).get(0)),
            new Runnable() { public void run() { a.open(a.store.playlists().get(0)); } }, new Runnable() { public void run() { a.openAuto(0); } }, new Runnable() { public void run() { a.openAuto(3); } },
            new Runnable() { public void run() { a.openPlayer(); } }, new Runnable() { public void run() { a.openEqualizer(); } }, new Runnable() { public void run() { a.openOptimize(); } }, new Runnable() { public void run() { a.showCopies(); } }};
        Runnable[] sheets = {
            new Runnable() { public void run() { Menus.settings(a); } }, new Runnable() { public void run() { Menus.song(a, t, null, -1); } }, new Runnable() { public void run() { Menus.queue(a); } }, new Runnable() { public void run() { Menus.sleep(a); } },
            new Runnable() { public void run() { Menus.order(a); } }, new Runnable() { public void run() { Menus.addTo(a, Arrays.asList(t), ""); } }, new Runnable() { public void run() { Menus.newPlaylist(a, null); } }, new Runnable() { public void run() { Menus.playlist(a, a.store.playlists().get(0)); } }};
        for (int i = 0; i < pages.length; i++) {
            pages[i].run(); s.idle(900); Page p = a.front(); Assert.assertNotSame("page " + i, home, p);
            for (int k = 0; k < sheets.length; k++) { sheets[k].run(); s.idle(700); Assert.assertNotNull("sheet " + k + " on page " + i, Sheet.current); a.onBackPressed(); s.idle(900); Assert.assertNull("sheet " + k + " on page " + i, Sheet.current); Assert.assertSame(p, a.front()); }
            a.onBackPressed(); s.idle(900); Assert.assertSame("back from page " + i, home, a.front());
        }
        // all on top of each other
        s.tab(1); a.open(l.groups(Groups.ARTIST).get(0)); a.open(l.groups(Groups.ALBUM).get(0)); a.openPlayer(); a.openEqualizer(); s.idle(900);
        for (int i = 0; i < 5; i++) { a.onBackPressed(); s.idle(900); }
        Assert.assertSame(home, a.front());
    }
    Runnable open(final Groups.Group g) { return new Runnable() { public void run() { a.open(g); } }; }

    /** A playlist without songs, new or never filled, opens and says so. Up to 0.19.1 this closed the app. */
    @Test public void emptyPlaylists() {
        s.open(true, false); a = s.a; a.store.create("Nothing yet");
        for (int i = 0; i < Store.AUTO.length; i++) { a.openAuto(i); s.idle(600); a.back(); s.idle(600); }
        for (Store.Playlist p : a.store.playlists()) if (p.keys.isEmpty()) { a.open(p); s.idle(600); has("empty", a.front(), "Nothing in here yet"); a.back(); s.idle(600); }
        a.player.reload(); s.idle(1500); Covers.forget(); a.openAuto(3); s.idle(600); has("never played", a.front(), "0 songs"); has("says why", a.front(), "once you have listened");
    }

    /** What was set is still set after Android ended Octave, and says so. */
    @Test public void settingsStay() throws Exception {
        PlayerServiceTest.withEffects();
        begin(); a.playAll(s.songs(1, 8, 2), 0, false); s.idle(400); a.player.pause(false);
        a.player.setEven(false); a.player.setSmart(true); a.player.setFuller(true); a.player.setTone(Tone.SOUNDS[1], 60, true); a.player.toggleShuffle(); a.player.cycleRepeat(); a.setOrder(Tabs.BY_TITLE + 1); a.setType("FLAC"); Look.set(a, false, true);
        a.player.seek(50000); s.idle(300); Track was = a.player.current();
        a.onStop(); s.life.destroy();
        s.life = Robolectric.buildService(PlayerService.class).create(); Shadows.shadowOf(s.app).setComponentNameAndServiceForBindService(new ComponentName(s.app, PlayerService.class), s.life.get().onBind(new Intent().setAction(PlayerService.ACTION_LOCAL)));
        a.onStart(); s.idle(1500); PlayerService p = a.player; Look.record = true; Look.load(a);
        Assert.assertFalse(p.even()); Assert.assertTrue(p.smart()); Assert.assertTrue(p.fuller()); Assert.assertEquals(60, p.strength()); Assert.assertEquals(1, Tone.named(p.tone())); Assert.assertTrue(p.queue.shuffled()); Assert.assertEquals(PlayQueue.REPEAT_ALL, p.queue.repeat());
        Assert.assertEquals(was.id, p.current().id); Assert.assertEquals(50000, p.positionMs(), 1500); Assert.assertEquals(3, p.queue.size()); Assert.assertEquals("FLAC", a.type()); Assert.assertTrue(!Look.record && Look.aurora);
        Menus.settings(a); s.idle(900); has("settings", Sheet.current.panel, "Warm, 60%"); Look.set(a, true, false);
    }

    /** Turned on its side and back, with each page open. */
    @Test public void turnedOver() throws Exception {
        begin(); a.playAll(s.songs(1, 8, 2), 0, false); s.idle(400); a.player.pause(false); a.openPlayer(); s.idle(900); Page p = a.front();
        for (String q : new String[]{"+land", "+port"}) { RuntimeEnvironment.setQualifiers(q); a.onConfigurationChanged(a.getResources().getConfiguration()); s.idle(900); Assert.assertSame(p, a.front()); }
        a.onBackPressed(); s.idle(900); Assert.assertTrue(a.front() instanceof HomePage);
    }

    /** All, while songs are picked, takes every song of the list that is open, and gives them back again. */
    @Test public void pickAll() {
        begin(); a.open(a.player.library().groups(Groups.ARTIST).get(2)); s.idle(700); int n = a.front().shown().size(); Assert.assertTrue(n > 1);
        ScreensTest.words(a.front(), "Select").performClick(); s.idle(400); View all = ScreensTest.words(a.screen, "All"); while (!all.hasOnClickListeners()) all = (View) all.getParent();
        all.performClick(); s.idle(300); has("all", a.screen, n + " picked"); all.performClick(); s.idle(300); has("none", a.screen, "0 picked"); all.performClick(); s.idle(300);
        View q = ScreensTest.words(a.screen, "Queue"); while (!q.hasOnClickListeners()) q = (View) q.getParent(); q.performClick(); s.idle(300); Assert.assertEquals(n, a.player.queue.size()); Assert.assertEquals(Groups.ids(a.front().shown()).toString(), ids(a.player.queue));
    }
    static String ids(PlayQueue q) { List<Long> l = new ArrayList<Long>(); for (PlayQueue.Item i : q.items()) l.add(i.trackId); return l.toString(); }

    /** One tap must not throw away a queue that was put together by hand. */
    @Test public void queueByHand() throws Exception {
        OpenedTest.motion(0); try { // a turning record makes the clock run
        begin(); List<Track> t = a.player.library().tracks; a.playAll(t.subList(0, 3), 0, false); s.idle(300); Assert.assertFalse("an album is no loss", a.note.on()); a.player.addLast(Groups.ids(t.subList(4, 6))); String was = ids(a.player.queue);
        a.playAll(t.subList(6, 9), 1, false); s.idle(300); has("note", a.screen, "2 songs you added are no longer up next"); s.shot("queue-replaced"); s.tab(1); has("on every tab", a.screen, "no longer up next");
        View u = ScreensTest.words(a.screen, "Undo"); while (!u.hasOnClickListeners()) u = (View) u.getParent(); u.performClick(); s.idle(300); Assert.assertEquals(was, ids(a.player.queue)); Assert.assertEquals(0, a.player.queue.position());
        } finally { OpenedTest.motion(1); }
    }

    /** A song that was looked up is not over after one song, and nothing runs into the clock. */
    @Test public void onFromSearch() throws Exception {
        begin(); s.tab(2); EditText e = ScreensTest.find(a.screen, EditText.class); Track t = a.player.library().tracks.get(1); for (Track x : a.player.library().tracks) if (a.player.library().around(x).size() > 2 && !x.album.equals("Unknown album")) t = x;
        e.setText(t.title); s.idle(400); View r = null; for (View v : rows(a.screen)) if (v instanceof Page.Row && t.title.contentEquals(((Page.Row) v).title.getText()) && ((Page.Row) v).end.getVisibility() == View.VISIBLE) r = v; Assert.assertNotNull(t.title, r); r.performClick(); s.idle(400);
        Assert.assertEquals(t.id, a.player.current().id); Assert.assertEquals(Groups.ids(a.player.library().around(t)).toString(), ids(a.player.queue)); Assert.assertTrue(a.player.queue.size() > 1);
        s.tab(1); ScreensTest.words(a.screen, "Songs").performClick(); s.idle(400); ListView l = ScreensTest.find(a.front(), ListView.class); l.setSelection(l.getCount() - 1); s.idle(300); s.shot("list-end"); Assert.assertTrue(l.getFirstVisiblePosition() > 0);
    }
    static List<View> rows(View v) { List<View> out = new ArrayList<View>(); if (!v.isShown()) return out; out.add(v); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) out.addAll(rows(((ViewGroup) v).getChildAt(i))); return out; }

    /** A finger over the cover changes the song and puts the player away; a short touch still opens it. */
    @Test public void swipes() throws Exception {
        begin(); final List<Track> t = a.player.library().tracks; a.playAll(t.subList(0, 3), 0, false); s.idle(400);
        View small = ScreensTest.find(a.front(), Covers.CoverView.class); swipe(small, -(int) (small.getWidth() * 0.55f), 0); Assert.assertEquals("home, over half of its small cover", t.get(1).id, a.player.current().id); Assert.assertTrue("no tap", a.front() instanceof HomePage);
        a.openPlayer(); s.idle(900); Page p = a.front(); View c = ScreensTest.find(p, Covers.CoverView.class);
        swipe(c, -400, 30); Assert.assertEquals("next", t.get(2).id, a.player.current().id); Assert.assertEquals(0f, c.getTranslationX(), 0.5f); Assert.assertEquals(1f, c.getAlpha(), 0.01f);
        swipe(c, -400, 0); Assert.assertEquals("there is none after it", t.get(2).id, a.player.current().id); Assert.assertEquals(0f, c.getTranslationX(), 0.5f);
        a.next(); s.idle(300); has("says so", a.getWindow().getDecorView(), "last song in the queue"); Assert.assertEquals(t.get(2).id, a.player.current().id);
        a.player.seek(50000); s.idle(100); swipe(c, 400, 0); Assert.assertEquals("the one before, not the start of this one", t.get(1).id, a.player.current().id);
        swipe(c, 40, 0); Assert.assertEquals("too short", t.get(1).id, a.player.current().id); swipe(c, 0, 90); Assert.assertSame("too short", p, a.front()); Assert.assertEquals(0f, p.getTranslationY(), 0.5f);
        swipe(c, 0, 700); Assert.assertTrue("put away", a.front() instanceof HomePage);
        s.tab(1); View m = ScreensTest.find(a.screen, MainActivity.MiniPlayer.class); swipe(m, -500, 0); Assert.assertEquals("small player", t.get(2).id, a.player.current().id); Assert.assertTrue(a.front() instanceof Tabs.LibraryPage || !(a.front() instanceof PlayerPage));
        ViewGroup bar = (ViewGroup) m; View next = bar.getChildAt(bar.getChildCount() - 1); swipe(next, 400, 0); Assert.assertEquals("from a button, back", t.get(1).id, a.player.current().id); Assert.assertTrue(a.player.playing());
        swipe(next, -400, 0); Assert.assertEquals("from a button, on", t.get(2).id, a.player.current().id); swipe(bar.getChildAt(bar.getChildCount() - 2), 0, 0); Assert.assertFalse("a tap is still a tap", a.player.playing()); a.play(); s.idle(200);
        swipe(m, 0, 0); Assert.assertTrue("a tap opens it", a.front() instanceof PlayerPage);
        Track now = a.player.current(); ((View) ScreensTest.words(a.front(), now.title).getParent()).performClick(); s.idle(900); has("the album", a.front(), "ALBUM"); has("of the song", a.front(), now.album);
    }
    void swipe(View v, int dx, int dy) {
        int[] at = new int[2]; v.getLocationOnScreen(at); float x = at[0] + v.getWidth() / 2f, y = at[1] + v.getHeight() / 2f; long t0 = SystemClock.uptimeMillis(); int n = dx == 0 && dy == 0 ? 0 : 20;
        for (int i = 0; i <= n + 1; i++) { MotionEvent e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), i == 0 ? MotionEvent.ACTION_DOWN : i > n ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x + dx * Math.min(i, n) / (float) Math.max(1, n), y + dy * Math.min(i, n) / (float) Math.max(1, n), 0); e.offsetLocation(0, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); s.idle(16); }
        s.idle(1200);
    }

    /** A sound of one's own is never replaced without a question. */
    @Test public void soundWithTheSameName() throws Exception {
        PlayerServiceTest.withEffects(); begin(); int[] x = {1, 0, 0, 0, 0, 0, 0, 0, 0, 2}, y = {3, 0, 0, 0, 0, 0, 0, 0, 0, 0}; a.player.keepSound("Night", x);
        for (int i = 0; i < 2; i++) {
            Menus.saveSound(a, y, null); s.idle(900); ScreensTest.find(Sheet.current.panel, EditText.class).setText("night"); ScreensTest.words(Sheet.current.panel, "Save").performClick(); s.idle(900);
            has("asks", Sheet.current.panel, "REPLACE “NIGHT”?"); if (i == 0) s.shot("replace-sound"); Assert.assertArrayEquals(x, a.player.mine().get(0).levels);
            ScreensTest.words(Sheet.current.panel, i == 0 ? "Cancel" : "Replace").performClick(); s.idle(900); Assert.assertArrayEquals(i == 0 ? x : y, a.player.mine().get(0).levels); Assert.assertEquals(1, a.player.mine().size());
        }
    }

    /** The words that show when the icon is held. */
    @Test public void shortcuts() {
        begin(); a.openPlayer(); s.idle(300); a.onNewIntent(new Intent("com.ev.octave.open.search")); s.idle(500); Assert.assertTrue(a.front() instanceof Tabs.SearchPage); a.onNewIntent(new Intent("com.ev.octave.open.search")); s.idle(500); Assert.assertTrue(a.front() instanceof Tabs.SearchPage);
        a.onNewIntent(new Intent("com.ev.octave.open.shuffle")); s.idle(500); Assert.assertEquals(a.player.library().tracks.size(), a.player.queue.size()); Assert.assertTrue(a.player.queue.shuffled()); Assert.assertTrue(a.front() instanceof PlayerPage); a.back(); s.idle(500);
        a.onNewIntent(new Intent("com.ev.octave.open.favorites")); s.idle(500); Assert.assertEquals(a.songsOf(0).size(), a.player.queue.size());
    }

    /** A screen reader reads only the page in front. */
    @Test public void readAloud() {
        begin(); View home = a.front(); a.openEqualizer(); s.idle(500); Assert.assertFalse(home.isImportantForAccessibility()); Assert.assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, home.getImportantForAccessibility()); Assert.assertNotEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, a.front().getImportantForAccessibility());
        a.back(); s.idle(500); Assert.assertNotEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, home.getImportantForAccessibility());
    }

    /** What is asked for by voice, in the ways people say it. */
    @Test public void askedFor() {
        long id = 500; List<Track> t = new ArrayList<Track>(); String[] on = {"Second Hand News", "Dreams", "Don't Stop", "Go Your Own Way"};
        for (int i = 0; i < 4; i++) t.add(new Track(++id, on[i], "Fleetwood Mac", "Rumours (Deluxe Edition)", "Fleetwood Mac", 7, 1, 0, i + 1, 0, 0, "Music/", on[i] + ".mp3"));
        String[][] more = {{"Help", "The Beatles"}, {"Yesterday", "Beatles"}, {"Girl", "Beatles, The"}, {"Nice", "Drake"}, {"Both", "Future & Drake"}, {"One", "Drake feat. Rihanna"}, {"Moon", "Nick Drake"}, {"Radio", "Someone"}};
        for (String[] m : more) t.add(new Track(++id, m[0], m[1], "Al " + id, m[1], id, 1, 0, 1, 0, 0, "Music/", m[0] + ".mp3"));
        s.open(true, false); a = s.a; CarMenu m = new CarMenu(a, new Library(Groups.byTitle(t)), a.store);
        for (String w : new String[]{"rumours", "Rumours by Fleetwood Mac", "the album Rumours", "Rumours album", "Fleetwood Mac", "songs by Fleetwood Mac", "some Fleetwood Mac", "Fleetwood Mac radio", "play me some music by Fleetwood Mac", "Fleetwood Mac songs"}) Assert.assertEquals(w, "Second Hand News, Dreams, Don't Stop, Go Your Own Way", titles(m.spoken(w, null)));
        for (String w : new String[]{"The Beatles", "Beatles", "music by the Beatles", "some beatles"}) Assert.assertEquals(w, "Girl, Help, Yesterday", sorted(m.spoken(w, null)));
        Assert.assertEquals("his own first, then with guests, and not Nick Drake", "Nice", m.spoken("Drake", null).get(0).title); Assert.assertEquals("Both, Nice, One", sorted(m.spoken("Drake", null)));
        Assert.assertEquals("a title stays a title", "Radio", m.spoken("radio", null).get(0).title); Assert.assertEquals("", titles(m.spoken("the album", null))); Assert.assertEquals("", titles(m.spoken("songs by nobody here", null))); Assert.assertEquals("Dreams", m.spoken("dreams by fleetwood mac", null).get(0).title);
    }
    static String titles(List<Track> t) { StringBuilder b = new StringBuilder(); for (Track x : t) b.append(b.length() == 0 ? "" : ", ").append(x.title); return b.toString(); }
    static String sorted(List<Track> t) { TreeSet<String> l = new TreeSet<String>(); for (Track x : t) l.add(x.title); return l.toString().replaceAll("[\\[\\]]", ""); }

    /** A playlist and a folder are found by name too, and the lyrics keep the screen on while music plays. */
    @Test public void foundAndRead() {
        begin(); s.tab(2); EditText e = ScreensTest.find(a.screen, EditText.class); e.setText("long dr"); s.idle(400); has("playlist", a.front(), "Playlist, 0 songs"); Assert.assertFalse(all(a.front()).contains("Nothing on this phone"));
        e.setText("live"); s.idle(400); has("folder", a.front(), "Folder, "); e.setText("zzz"); s.idle(400); has("nothing", a.front(), "Nothing on this phone");
        a.playAll(s.songs(1, 8, 2), 0, false); s.idle(400); a.lyrics = true; a.openPlayer(); s.idle(900); LyricsView v = ScreensTest.find(a.front(), LyricsView.class); Assert.assertTrue("stays on", v.getKeepScreenOn()); a.player.pause(false); s.idle(300); Assert.assertFalse("not while it is quiet", v.getKeepScreenOn()); a.lyrics = false;
    }

    /** A short message moves up when the small player comes, and stands above it after a sheet that it was said over. */
    @Test public void messageStaysClear() {
        begin(); android.provider.Settings.Global.putFloat(a.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0); // or the turning record makes the clock run
        a.playAll(s.songs(1, 8, 2), 0, false); s.idle(400); a.player.pause(false); s.idle(200);
        Ui.toast(a, "Added to Evenings, a long enough message to read"); s.idle(400); s.tab(1); s.idle(400); clear("another tab");
        Menus.settings(a); s.idle(400); Ui.toast(a, "Added to Evenings, a long enough message to read"); s.idle(200); Sheet.dismissCurrent(); s.idle(900); clear("after a sheet");
    }
    private void clear(String when) {
        View t = a.findViewById(android.R.id.content).findViewWithTag("sk-toast"), m = ScreensTest.find(a.screen, MainActivity.MiniPlayer.class); Assert.assertNotNull(when, t); Assert.assertTrue(m.isShown());
        int[] x = new int[2], y = new int[2]; t.getLocationInWindow(x); m.getLocationInWindow(y); Assert.assertTrue(when + ": " + (x[1] + t.getHeight()) + " over " + y[1], x[1] + t.getHeight() <= y[1]);
    }

    // ---------- Outside the app ----------

    /** Every song on the card is unreadable for a moment, as after an update of the storage: it says so, and Play works again afterwards. */
    @Test public void unreadableThenFine() {
        begin(); final boolean[] bad = {true};
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider(new org.robolectric.shadows.ShadowMediaPlayer.MediaInfoProvider() { public org.robolectric.shadows.ShadowMediaPlayer.MediaInfo get(org.robolectric.shadows.util.DataSource d) { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo m = new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(238000, 5); if (bad[0]) m.scheduleErrorAtOffset(5, 1, -1010); return m; } });
        a.playAll(s.songs(1, 8, 2), 0, false); s.idle(1500);
        Assert.assertFalse(a.player.playing()); Assert.assertNotNull(a.player.problem()); has("home says so", a.front(), "Could not play"); has("in red", a.front(), "STOPPED");
        bad[0] = false; a.play(); s.idle(500); Assert.assertTrue(a.player.playing()); Assert.assertNull(a.player.problem()); Assert.assertFalse(all(a.front()).contains("Could not play"));
    }

    /** The player ends while the app stays open behind another one, and a widget or headphone button starts a new one. */
    @Test public void widgetWhileAway() {
        begin(); a.playAll(s.songs(1, 8, 2), 1, false); s.idle(400); a.player.pause(false); s.idle(200); long was = a.player.current().id; a.onStop(); s.life.destroy();
        s.life = Robolectric.buildService(PlayerService.class).create(); PlayerService p = s.life.get();
        p.onStartCommand(new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)), 0, 1); s.idle(1500);
        Assert.assertTrue(p.playing()); Assert.assertEquals(was, p.current().id);
        Shadows.shadowOf(s.app).setComponentNameAndServiceForBindService(new ComponentName(s.app, PlayerService.class), p.onBind(new Intent().setAction(PlayerService.ACTION_LOCAL)));
        a.onStart(); s.idle(1500); Assert.assertSame(p, a.player); has("home", a.front(), "PLAYING");
    }
}
