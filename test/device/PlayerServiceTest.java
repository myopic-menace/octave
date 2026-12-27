package com.ev.octave;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.*;
import android.database.*;
import android.media.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.os.Process;
import android.provider.MediaStore;
import android.service.media.MediaBrowserService;
import android.view.KeyEvent;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import org.robolectric.shadows.util.DataSource;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** The real service against Robolectric's Android: a fake song list and a fake player that keeps time. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = {PlayerServiceTest.Session.class, PlayerServiceTest.Gapless.class})
public class PlayerServiceTest {
    static List<Long> songs;
    static long length = 60000;
    static Set<Long> broken;
    static String version;

    public static class Songs extends ContentProvider {
        public boolean onCreate() { return true; }
        public Cursor query(Uri u, String[] cols, String w, String[] a, String s) {
            MatrixCursor c = new MatrixCursor(cols);
            for (long id : songs) c.addRow(new Object[]{id, "Song " + id, id == 3 ? "<unknown>" : "Artist", "Album " + id / 3, null, id / 3, length, 1002, 2020, 5L, "Music/", id + ".mp3", 5L});
            return c;
        }
        public Bundle call(String m, String a, Bundle x) { Bundle b = new Bundle(); b.putString(Intent.EXTRA_TEXT, version); return b; }
        public String getType(Uri u) { return null; }
        public Uri insert(Uri u, ContentValues v) { return null; }
        public int delete(Uri u, String w, String[] a) { return 0; }
        public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
    }

    /** Robolectric does not connect a session to its controllers, so this keeps what the service told it. */
    @Implements(MediaSession.class)
    public static class Session {
        static PlaybackState state;
        static MediaMetadata song;
        static List<MediaSession.QueueItem> queue;
        static MediaSession.Callback controls;
        @Implementation protected void setPlaybackState(PlaybackState p) { state = p; }
        @Implementation protected void setMetadata(MediaMetadata m) { song = m; }
        @Implementation protected void setQueue(List<MediaSession.QueueItem> q) { queue = q; }
        @Implementation protected void setCallback(MediaSession.Callback c, Handler h) { controls = c; }
    }

    /** Robolectric's player ignores setNextMediaPlayer. A phone starts the next player, then reports the end of this one. */
    @Implements(MediaPlayer.class)
    public static class Gapless extends ShadowMediaPlayer {
        static int handovers;
        private MediaPlayer next;
        float left = 1f, speed = 1f;
        /** How often a speed was set; Android plays a song that never had one with all its bits. */
        static int speeds;
        @Implementation protected void setPlaybackParams(android.media.PlaybackParams p) { speed = p.getSpeed(); speeds++; Assert.assertEquals(1f, p.getPitch(), 0); Assert.assertTrue("a paused song would start", isReallyPlaying()); }
        /** The song stops at its end and no one is told, as in some cars. */
        static boolean silent;
        @Implementation protected void setVolume(float l, float r) { left = l; }
        @Implementation protected void setNextMediaPlayer(MediaPlayer mp) { next = mp; }
        @Override public void invokeCompletionListener() {
            if (silent) return;
            if (next != null) { next.start(); handovers++; }
            super.invokeCompletionListener();
        }
    }

    Application app;
    ServiceController<PlayerService> life;
    PlayerService s;

    /** The store outlives a test because it is one for the whole app. */
    @After public void forget() throws Exception {
        Store.get(app).close();
        java.lang.reflect.Field f = Store.class.getDeclaredField("one"); f.setAccessible(true); f.set(null, null);
    }

    @Before public void before() {
        app = RuntimeEnvironment.getApplication();
        songs = new ArrayList<Long>(Arrays.asList(1L, 2L, 3L, 4L));
        broken = new HashSet<Long>();
        version = "v1";
        Robolectric.setupContentProvider(Songs.class, "media");
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO);
        ShadowMediaPlayer.setMediaInfoProvider(new ShadowMediaPlayer.MediaInfoProvider() {
            public ShadowMediaPlayer.MediaInfo get(DataSource d) {
                ShadowMediaPlayer.MediaInfo m = new ShadowMediaPlayer.MediaInfo((int) length, 10);
                for (long id : broken) if (d.equals(DataSource.toDataSource(app, Library.uri(id), null, null))) m.scheduleErrorAtOffset(5, 1, -1010);
                return m;
            }
        });
        start();
    }

    void start() {
        life = Robolectric.buildService(PlayerService.class).create();
        s = life.get();
        settle(0);
    }

    /** Lets background loading finish, then moves the clock. */
    void settle(long ms) {
        for (int i = 0; i < 6; i++) { SystemClock.sleep(0); try { Thread.sleep(15); } catch (InterruptedException e) { } ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS); }
        if (ms > 0) ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    int state() { return Session.state.getState(); }
    long song() { return s.queue.current() == null ? -1 : s.queue.current().trackId; }
    void playAt(int i) { s.playAll(Arrays.asList(1L, 2L, 3L, 4L), i, false); settle(0); }
    void key(int code) { s.onStartCommand(new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, code)), 0, 1); settle(0); }
    void focus(int change) { shadowOf(app.getSystemService(AudioManager.class)).getLastAudioFocusRequest().listener.onAudioFocusChange(change); settle(0); }

    @Test public void playsThroughAndStops() {
        playAt(2);
        assertEquals(PlaybackState.STATE_PLAYING, state());
        assertEquals("Song 3", Session.song.getString(MediaMetadata.METADATA_KEY_TITLE));
        assertEquals("Unknown artist", Session.song.getString(MediaMetadata.METADATA_KEY_ARTIST));
        Gapless.handovers = 0;
        settle(60000);
        assertEquals("no gap", 1, Gapless.handovers);
        assertEquals(4, song());
        assertEquals(PlaybackState.STATE_PLAYING, state());
        settle(61000);
        assertEquals("at the end it is back at the first song", 1, song());
        assertEquals(PlaybackState.STATE_PAUSED, state());
        Session.controls.onPlay(); settle(0);
        assertEquals("and plays it all again", PlaybackState.STATE_PLAYING, state()); assertEquals(1, song());
        settle(60500); assertEquals(2, song());
    }

    @Test public void goesOnWithoutAReportedEnd() {
        Gapless.silent = true;
        try {
            playAt(0); settle(58000); assertEquals(1, song());
            settle(9000); assertEquals(2, song()); assertEquals(PlaybackState.STATE_PLAYING, state());
            assertEquals("Song 2", Session.song.getString(MediaMetadata.METADATA_KEY_TITLE));
            assertTrue("it moves: " + s.positionMs(), s.positionMs() > 500);
            settle(66000); assertEquals(3, song());
            s.queue.setRepeat(PlayQueue.REPEAT_ONE); settle(66000); assertEquals(3, song()); assertEquals(PlaybackState.STATE_PLAYING, state()); assertTrue(s.positionMs() < 20000);
            s.queue.setRepeat(PlayQueue.REPEAT_OFF); playAt(3); settle(70000);
            assertEquals("the last song ends", 1, song()); assertEquals(PlaybackState.STATE_PAUSED, state());
        } finally { Gapless.silent = false; forgetPlays(); }
    }

    /** Paused close to the end for a while: that is not an end. */
    @Test public void pausedNearTheEnd() {
        playAt(0); s.seek(57000); settle(1500); Session.controls.onPause(); settle(20000);
        assertEquals(1, song()); assertEquals(PlaybackState.STATE_PAUSED, state());
        Session.controls.onPlay(); settle(500); assertEquals("goes on where it was", 1, song()); assertTrue(s.positionMs() > 57000);
        settle(3000); assertEquals(2, song());
        forgetPlays();
    }

    /** The store outlives a test. */
    void forgetPlays() { s.pause(false); for (String k : new ArrayList<String>(s.store.played(true))) s.store.moved(Collections.singletonList(new String[]{k, null, null})); }

    @Test public void firstPlayStartsAnything() {
        Session.controls.onPlay(); settle(0);
        assertEquals(PlaybackState.STATE_PLAYING, state());
        assertEquals(4, s.queue.size());
        assertTrue(s.queue.shuffled());
    }

    @Test public void notificationButtons() {
        playAt(0);
        Notification n = shadowOf(app.getSystemService(NotificationManager.class)).getNotification(1);
        assertEquals(3, n.actions.length);
        assertEquals("Pause", n.actions[1].title.toString());
        key(KeyEvent.KEYCODE_MEDIA_NEXT); assertEquals(2, song());
        key(KeyEvent.KEYCODE_MEDIA_PAUSE); assertEquals(PlaybackState.STATE_PAUSED, state());
        assertEquals("Play", shadowOf(app.getSystemService(NotificationManager.class)).getNotification(1).actions[1].title.toString());
        key(KeyEvent.KEYCODE_HEADSETHOOK); assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    @Test public void forwardAndBackButtons() {
        playAt(1); settle(5000);
        key(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD); assertEquals(2, song()); assertEquals(35000, s.positionMs(), 1500);
        key(KeyEvent.KEYCODE_MEDIA_REWIND); assertEquals(25000, s.positionMs(), 1500);
        for (int i = 0; i < 3; i++) { Session.controls.onRewind(); settle(0); } assertEquals(0, s.positionMs(), 1500);
        Session.controls.onPause(); settle(0); for (int i = 0; i < 30; i++) { Session.controls.onFastForward(); settle(0); }
        assertEquals("the end is not jumped over", 2, song()); assertTrue(s.positionMs() <= s.lengthMs());
        Session.controls.onRewind(); settle(0); assertEquals(PlaybackState.STATE_PAUSED, state());
        assertTrue(s.positionMs() < s.lengthMs() - 8000);
    }

    @Test public void previousRestartsThenGoesBack() {
        playAt(1); settle(10000);
        Session.controls.onSkipToPrevious(); settle(0);
        assertEquals(2, song()); assertTrue(s.positionMs() < 1000);
        Session.controls.onSkipToPrevious(); settle(0);
        assertEquals(1, song());
    }

    @Test public void phoneCallPausesAndResumes() {
        playAt(0);
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); assertEquals(PlaybackState.STATE_PAUSED, state());
        focus(AudioManager.AUDIOFOCUS_GAIN); assertEquals(PlaybackState.STATE_PLAYING, state());
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); Session.controls.onPause(); settle(0);
        focus(AudioManager.AUDIOFOCUS_GAIN); assertEquals("a pause during the call stays", PlaybackState.STATE_PAUSED, state());
        Session.controls.onPlay(); settle(0);
        focus(AudioManager.AUDIOFOCUS_LOSS); assertEquals("another player took over", PlaybackState.STATE_PAUSED, state());
    }

    /** Android 15 gives the sound to an app in the background only once its service is in the foreground. */
    @Implements(AudioManager.class)
    public static class Strict extends ShadowAudioManager {
        static PlayerService of;
        static boolean busy;
        @Implementation @Override protected int requestAudioFocus(android.media.AudioFocusRequest r) {
            int answer = super.requestAudioFocus(r);
            return busy || shadowOf(of).getLastForegroundNotification() == null || shadowOf(of).isForegroundStopped() ? AudioManager.AUDIOFOCUS_REQUEST_FAILED : answer;
        }
    }
    @Test @Config(shadows = {Session.class, Gapless.class, Strict.class}) public void playFromTheLockScreen() {
        Strict.of = s; Strict.busy = false;
        playAt(0); assertEquals(PlaybackState.STATE_PLAYING, state());
        Session.controls.onPause(); settle(60000);
        assertTrue(shadowOf(s).isForegroundStopped());
        Session.controls.onPlay(); settle(0);
        assertEquals(PlaybackState.STATE_PLAYING, state()); assertFalse(shadowOf(s).isForegroundStopped());
        Session.controls.onPause(); settle(0); Strict.busy = true;
        Session.controls.onPlay(); settle(0);
        assertEquals("a call is going on", PlaybackState.STATE_ERROR, state());
        assertTrue("and Android may put it away", shadowOf(s).isForegroundStopped());
    }

    /** The heart in the car and among Android's own controls. */
    @Test public void heartFromOutside() {
        playAt(0); assertEquals("Add to favorites", heart()); Session.controls.onCustomAction("heart", null); settle(0); assertTrue(s.favorite(s.current())); assertEquals("Remove from favorites", heart());
        s.next(); settle(0); assertEquals("the next song has its own", "Add to favorites", heart()); s.previous(); settle(0); Session.controls.onCustomAction("heart", null); settle(0); assertFalse(s.favorite(s.current())); assertEquals("Add to favorites", heart());
    }
    String heart() { for (PlaybackState.CustomAction c : Session.state.getCustomActions()) if (c.getAction().equals("heart")) return c.getName().toString(); return null; }

    /** A mix of an hour goes on where it was, whatever was played in between; at its end it starts over. */
    @Test public void longFilesGoOn() {
        life.destroy(); length = 3600000;
        try {
            start(); playAt(0); settle(1000); s.seek(1800000); settle(1000); s.next(); settle(1000); assertEquals(2, song()); assertTrue(s.positionMs() < 5000); assertEquals("nothing to say", 0, s.goneOn());
            playAt(0); settle(500); assertEquals(1, song()); assertTrue("goes on: " + s.positionMs(), Math.abs(s.positionMs() - 1800000) < 6000); assertTrue(Math.abs(s.goneOn() - 1800000) < 6000); assertEquals("said once", 0, s.goneOn());
            s.previous(); settle(500); assertTrue("back to the start", s.positionMs() < 5000); s.next(); settle(500); playAt(0); settle(500); assertTrue("the start is no place to keep", s.positionMs() < 5000);
            s.seek(1200000); settle(500); life.destroy(); start(); Session.controls.onSkipToNext(); settle(0); Session.controls.onPlay(); settle(500); playAt(0); settle(500); assertTrue("after a restart", Math.abs(s.positionMs() - 1200000) < 8000);
            s.seek(3590000); settle(12000); assertEquals(2, song()); playAt(0); settle(500); assertTrue("heard to the end", s.positionMs() < 5000);
        } finally { length = 60000; }
    }

    /** The queue that a tap replaced comes back, with its place. */
    @Test public void replacedQueueComesBack() {
        playAt(1); s.playNext(Arrays.asList(4L)); settle(20000); assertEquals(1, s.queue.waiting()); PlayQueue.Kept k = s.queue.keep(); String was = s.queue.encode(); long at = s.positionMs();
        s.playAll(Arrays.asList(3L), 0, false); settle(5000); assertEquals(3, song()); s.bring(k, at, true, 0); settle(500);
        assertEquals(was, s.queue.encode()); assertEquals(2, song()); assertTrue(Math.abs(s.positionMs() - at) < 2000); assertEquals(PlaybackState.STATE_PLAYING, state()); s.bring(k, at, false, 0); settle(0); assertEquals(PlaybackState.STATE_PAUSED, state());
    }

    /** A handler's clock stands still while the phone sleeps. */
    /** The timer takes the sound away slowly, and the next song that is played has all of it. */
    @Test public void sleepFades() {
        playAt(1); s.queue.setRepeat(PlayQueue.REPEAT_ALL); s.sleepIn(15); Gapless p = org.robolectric.shadow.api.Shadow.extract(sounding());
        float full = p.left; settle(14 * 60000); p = org.robolectric.shadow.api.Shadow.extract(sounding()); assertEquals("loud until the last seconds", full, p.left, .001f);
        settle(36000); p = org.robolectric.shadow.api.Shadow.extract(sounding()); float half = p.left; assertTrue("quieter " + half, half < full * .95f && half > 0); settle(15000); p = org.robolectric.shadow.api.Shadow.extract(sounding()); assertTrue("quieter still " + p.left, p.left < half * .5f); assertEquals(PlaybackState.STATE_PLAYING, state());
        settle(15000); assertEquals(PlaybackState.STATE_PAUSED, state());
        Session.controls.onPlay(); settle(500); p = org.robolectric.shadow.api.Shadow.extract(sounding()); assertEquals("loud again", full, p.left, .001f);
        s.sleepIn(15); settle(15 * 60000 - 5000); s.sleepIn(0); settle(500); p = org.robolectric.shadow.api.Shadow.extract(sounding()); assertEquals("turned off at the last moment", full, p.left, .001f); assertEquals(PlaybackState.STATE_PLAYING, state());
        s.pause(false); for (String k : new ArrayList<String>(s.store.played(true))) s.store.moved(Collections.singletonList(new String[]{k, null, null})); // the store outlives a test
    }
    MediaPlayer sounding() { try { java.lang.reflect.Field f = PlayerService.class.getDeclaredField("player"); f.setAccessible(true); return (MediaPlayer) f.get(s); } catch (Exception e) { throw new AssertionError(e); } }

    @Test public void oldSleepTimer() throws Exception {
        java.lang.reflect.Field at = PlayerService.class.getDeclaredField("sleepAtMs"); at.setAccessible(true);
        playAt(0); s.sleepIn(1); Session.controls.onPause(); settle(0);
        at.setLong(s, SystemClock.elapsedRealtime() - 1000); // two hours later
        assertNull(s.sleepText());
        Session.controls.onPlay(); settle(75000);
        assertEquals("the timer was over long ago", PlaybackState.STATE_PLAYING, state());
        s.sleepIn(2); Session.controls.onPause(); settle(0);
        at.setLong(s, SystemClock.elapsedRealtime() + 20000); // it slept for most of the time
        Session.controls.onPlay(); settle(10000); assertEquals(PlaybackState.STATE_PLAYING, state());
        settle(11000); assertEquals("on time", PlaybackState.STATE_PAUSED, state());
    }

    /** Android ended Octave's player, and it comes back while files are being renamed. */
    @Test public void startedWhileFilesChange() throws Exception {
        playAt(1); Session.controls.onPause(); settle(0); life.destroy();
        songs = new ArrayList<Long>(Arrays.asList(1L, 12L, 3L, 4L));
        java.lang.reflect.Constructor<FileJob> make = FileJob.class.getDeclaredConstructor(Context.class, int.class); make.setAccessible(true);
        FileJob.now = make.newInstance(app, 1);
        try { start(); assertEquals("nothing is taken out yet", 4, s.queue.size()); } finally { FileJob.now = null; }
        s.filesChanged(Collections.singletonMap(2L, 12L)); settle(0);
        assertEquals(4, s.queue.size()); assertEquals(12, song());
        songs.remove(3L); s.reload(); settle(0);
        assertEquals("from then on as always", 3, s.queue.size());
    }

    @Test public void longPlaylists() throws Exception {
        java.lang.reflect.Field one = Store.class.getDeclaredField("one"); one.setAccessible(true); one.set(null, null); // not that of another test
        Store store = Store.get(app);
        Store.Playlist p = store.create("Long");
        List<String> all = new ArrayList<String>(); for (int i = 0; i < 300; i++) all.add("Music/" + i + ".mp3");
        store.add(p, all);
        Cursor q = store.getReadableDatabase().rawQuery("SELECT max(id) FROM entries", null); q.moveToFirst(); long last = q.getLong(0); q.close();
        store.add(p, Arrays.asList("Music/7.mp3", "Music/new.mp3")); all.add("Music/7.mp3"); all.add("Music/new.mp3");
        q = store.getReadableDatabase().rawQuery("SELECT max(id) FROM entries", null); q.moveToFirst();
        assertEquals("only the new ones were written", last + 2, q.getLong(0)); q.close();
        Track gone = new Track(-5, "x", "", "", "", 0, 1000, 0, 0, 0, 0, "", "x.wav");
        store.setLevel(gone, -9); store.setSpectrum(gone, new double[Spectrum.USUAL.length]); assertEquals(-9, store.level(gone), 0);
        one.set(null, null); // the next start
        Store again = Store.get(app);
        assertEquals(all, again.playlist(p.id).keys);
        assertNull("a file from another app leaves nothing behind", again.level(gone)); assertFalse(again.hasSpectrum(gone));
    }

    @Test public void unpluggingPauses() {
        playAt(0);
        app.sendBroadcast(new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); settle(0);
        assertEquals(PlaybackState.STATE_PAUSED, state());
    }

    @Test public void comesBackAfterRestart() {
        playAt(1); settle(20000);
        Session.controls.onPause(); settle(0);
        life.destroy(); start();
        assertEquals(2, song());
        assertEquals(PlaybackState.STATE_PAUSED, state());
        assertTrue("" + s.positionMs(), Math.abs(s.positionMs() - 20000) < 1500);
        Session.controls.onPlay(); settle(0);
        assertTrue("" + s.positionMs(), s.positionMs() >= 19000);
        Session.controls.onPause(); settle(0);
        life.destroy(); version = "v2"; start();
        assertEquals("renumbered songs are not trusted", -1, song());
    }

    @Test public void deletedSongIsSkipped() {
        playAt(1);
        songs.remove(2L); s.reload(); settle(0);
        assertEquals(3, song()); assertEquals(PlaybackState.STATE_PLAYING, state());
        s.jumpTo(s.queue.items().get(2).key); settle(12000); s.pause(false); settle(0); life.destroy(); start();
        assertEquals("the place in the shorter queue", 4, song()); assertEquals(3, s.queue.size()); assertTrue(s.positionMs() > 11000); Session.controls.onPlay(); settle(0);
        songs.clear(); s.reload(); settle(0);
        assertEquals("still playing", PlaybackState.STATE_PLAYING, state());
        assertEquals("an empty list does not wipe the queue", 3, s.queue.size());
    }

    @Test public void brokenFilesAreSkipped() {
        broken.add(2L);
        playAt(1); settle(500);
        assertEquals(3, song()); assertEquals(PlaybackState.STATE_PLAYING, state());
        broken.addAll(Arrays.asList(1L, 2L, 3L, 4L));
        playAt(0); settle(2000);
        assertEquals(PlaybackState.STATE_ERROR, state());
        assertTrue(Session.state.getErrorMessage().toString().startsWith("Could not play"));
        s.queue.setRepeat(PlayQueue.REPEAT_ALL);
        Session.controls.onPlay(); settle(2000);
        assertEquals("does not go round for ever", PlaybackState.STATE_ERROR, state());
        broken.clear();
        Session.controls.onPlay(); settle(0);
        assertEquals("recovers", PlaybackState.STATE_PLAYING, state());
    }

    @Test public void noPermissionSaysSoThenWorks() {
        life.destroy();
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO); start();
        Session.controls.onPlay(); settle(0);
        assertEquals("Octave needs permission to read your music", Session.state.getErrorMessage().toString());
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO);
        Session.controls.onPlay(); settle(0);
        assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    @Test public void shuffleRepeatQueueAndSearch() {
        playAt(1);
        Session.controls.onCustomAction("repeat", null); Session.controls.onCustomAction("repeat", null); settle(0);
        assertEquals(PlayQueue.REPEAT_ONE, s.queue.repeat());
        settle(60000); assertEquals("repeat one", 2, song()); assertEquals(PlaybackState.STATE_PLAYING, state());
        Session.controls.onCustomAction("shuffle", null); settle(0);
        assertEquals(2, song()); assertEquals(4, Session.queue.size());
        Session.controls.onSkipToQueueItem(Session.queue.get(3).getQueueId()); settle(0);
        assertEquals(3, s.queue.position());
        Session.controls.onPlayFromSearch("song 4", null); settle(0);
        assertEquals(4, song());
        Session.controls.onPlayFromSearch("nothing like this", null); settle(0);
        assertEquals("keeps playing", PlaybackState.STATE_PLAYING, state());
    }

    List<MediaBrowser.MediaItem> list(String id) { return new CarMenu(s, s.library(), s.store).children(id); }

    /** What Android Auto can open, and that a song picked there plays with the rest of its list. */
    @Test public void carMenu() {
        Store.Playlist p = s.store.create("Drive"); s.store.setSongs(p, Arrays.asList(s.library().get(4).key, s.library().get(2).key));
        List<MediaBrowser.MediaItem> root = list(PlayerService.ROOT);
        assertEquals(4, root.size());
        s.store.setFavorite(s.library().get(2).key, true); s.store.played(s.library().get(3).key); List<String> near = new ArrayList<String>(); for (MediaBrowser.MediaItem i : list("playlists")) near.add(i.getDescription().getTitle().toString()); assertEquals("[Favorites, Recently played, Drive, Recently added, Most played]", near.toString()); s.store.setFavorite(s.library().get(2).key, false); s.store.moved(Collections.singletonList(new String[]{s.library().get(3).key, null, null}));
        for (MediaBrowser.MediaItem i : root) assertTrue(i.isBrowsable());
        List<MediaBrowser.MediaItem> drive = list("list:" + p.id);
        assertEquals("Shuffle all", drive.get(0).getDescription().getTitle()); assertEquals(3, drive.size());
        Session.controls.onPlayFromMediaId(drive.get(1).getMediaId(), null); settle(0);
        assertEquals(4, song()); assertEquals(2, s.queue.size()); assertEquals(PlaybackState.STATE_PLAYING, state());
        for (String group : new String[]{"albums", "artists"}) assertFalse(group, list(list(group).get(0).getMediaId()).isEmpty());
        Session.controls.onPlayFromMediaId("songs|shuffle", null); settle(0);
        assertTrue(s.queue.shuffled()); assertEquals(4, s.queue.size());
        Session.controls.onPlayFromSearch("drive", null); settle(0);
        assertEquals(2, s.queue.size());
        Session.controls.onPlayFromSearch("Song 1 by Artist", null); settle(0);
        assertEquals(1, song());
        assertTrue(list("album:999").isEmpty()); assertTrue(list("list:x").isEmpty());
        Session.controls.onPlayFromMediaId("songs|999", null); settle(0);
        assertEquals("keeps playing", PlaybackState.STATE_PLAYING, state());
    }

    void apart(int kind, String id, boolean on) { s.setApart(s.library().group(kind, id), on); settle(0); }

    /** Albums here are 0 (songs 1 and 2) and 1 (songs 3 and 4). */
    @Test public void leftOutOfShuffleAll() {
        apart(Groups.ALBUM, "1", true);
        assertEquals("2 songs", String.valueOf(list("songs").get(0).getDescription().getSubtitle())); assertEquals("all are still listed", 5, list("songs").size());
        Session.controls.onPlayFromMediaId("songs|shuffle", null); settle(0);
        assertEquals("in the car", 2, s.queue.size()); assertTrue(song() < 3);
        Session.controls.onPlayFromMediaId("album:1|shuffle", null); settle(0);
        assertEquals("the album itself plays", 2, s.queue.size()); assertTrue(song() > 2);
        Session.controls.onPlayFromMediaId("songs|3", null); settle(0);
        assertTrue(s.queue.shuffled()); assertEquals("a song that was picked, then the others", 3, s.queue.size()); assertEquals(3, song());
        playAt(0); assertEquals("in order nothing is missing", 4, s.queue.size());
        s.toggleShuffle(); settle(0); assertEquals("shuffle turned on in the list of songs", 2, s.queue.size()); assertEquals(1, song());
        s.playAll(Arrays.asList(1L, 3L, 4L), 0, true); settle(0); assertEquals("a playlist keeps its songs", 3, s.queue.size());
        apart(Groups.ALBUM, "1", false);
        assertEquals("4 songs", String.valueOf(list("songs").get(0).getDescription().getSubtitle()));
        s.playAll(Arrays.asList(1L, 2L, 3L, 4L), 2, true); settle(0); assertEquals(4, s.queue.size());
        apart(Groups.ALBUM, "1", true); assertEquals("while all are being shuffled", 3, s.queue.size()); assertEquals("the song goes on", 3, song()); assertEquals(PlaybackState.STATE_PLAYING, state());
        apart(Groups.ALBUM, "0", true); Session.controls.onPlayFromMediaId("songs|shuffle", null); settle(0);
        assertEquals("nothing left: the button still plays", 4, s.queue.size());
    }

    @Test public void leftOutStays() {
        apart(Groups.ALBUM, "1", true);
        Apart again = new Apart(app);
        assertEquals("after a restart", new HashSet<Long>(Arrays.asList(3L, 4L)), again.out(s.library()));
        // details were written into the songs: another number for the album, and one song has another name
        s.store.moved(Collections.singletonList(new String[]{"Music/3.mp3", "Music/Tide.mp3", "60000"}));
        List<Track> l = new ArrayList<Track>();
        for (long i = 1; i < 6; i++) l.add(new Track(i, "Song " + i, "A", "B", "A", i < 3 ? 0 : 77, 60000, 1, 1, 2020, 5, "Music/", i == 3 ? "Tide.mp3" : i + ".mp3"));
        assertEquals("with a song that is new in the album", new HashSet<Long>(Arrays.asList(3L, 4L, 5L)), s.store.apart.out(new Library(l)));
        l.set(0, new Track(1, "Song 1", "A", "Film", "A", 9, 60000, 1, 1, 2020, 5, "Music/Films/One/", "1.mp3"));
        Library lib = new Library(l);
        Groups.Group film = lib.group(Groups.FOLDER, "Music/Films/"), one = lib.group(Groups.FOLDER, "Music/Films/One/"), album = lib.group(Groups.ALBUM, "9");
        s.store.apart.set(lib.group(Groups.ALBUM, "77"), false); assertTrue(s.store.apart.out(lib).isEmpty());
        s.store.apart.set(film, true);
        assertEquals("folders inside too", Collections.singleton(1L), s.store.apart.out(lib));
        assertTrue(s.store.apart.covers(one)); assertTrue(s.store.apart.covers(album)); assertFalse(s.store.apart.covers(film)); assertFalse(s.store.apart.has(album));
        assertEquals(1, s.store.apart.groups(lib).size());
        assertFalse("not all music", Apart.can(lib.group(Groups.FOLDER, "Music/")));
    }

    /** Single songs, beside the albums. */
    @Test public void songsLeftOut() {
        Library lib = s.library(); Apart x = s.store.apart; Groups.Group first = lib.group(Groups.ALBUM, "0");
        s.playAll(Arrays.asList(1L, 2L, 3L, 4L), 2, true); settle(0);
        s.setApart(Arrays.asList(lib.get(1), lib.get(4)), true);
        assertEquals("they go while all are being shuffled", 2, s.queue.size()); assertEquals(3, song());
        assertEquals("2 songs", String.valueOf(list("songs").get(0).getDescription().getSubtitle()));
        assertFalse("half of an album is not the album", x.has(first)); assertTrue(x.groups(lib).isEmpty()); assertEquals(2, x.alone(lib).size());
        assertEquals("after a restart", new HashSet<Long>(Arrays.asList(1L, 4L)), new Apart(app).out(lib));
        s.setApart(first, true);
        assertEquals("the album says it for its songs", 1, x.alone(lib).size()); assertEquals(first, x.with(lib, lib.get(1))); assertNull(x.with(lib, lib.get(4)));
        assertEquals(new HashSet<Long>(Arrays.asList(1L, 2L, 4L)), x.out(lib));
        s.setApart(first, false); assertEquals("the album is back with all its songs", Collections.singleton(4L), x.out(lib));
        s.setApart(Collections.singletonList(lib.get(2)), true);
        s.store.moved(Arrays.asList(new String[]{lib.get(4).key, "Music/New.mp3", "60000"}, new String[]{lib.get(2).key, lib.get(3).key, "60000", ""}));
        assertEquals("the copy that stays", Collections.singleton(3L), x.out(lib)); x = new Apart(app);
        List<Track> l = new ArrayList<Track>(); l.add(new Track(8, "Song 4", "A", "B", "A", 1, 60000, 1, 1, 2020, 5, "Music/", "New.mp3"));
        assertEquals("under its new name", Collections.singleton(8L), x.out(new Library(l)));
        s.store.moved(Collections.singletonList(new String[]{"Music/New.mp3", null, null})); assertTrue("deleted", s.store.apart.out(new Library(l)).isEmpty());
    }

    @Test public void playWithNothingChosenLeavesOut() {
        apart(Groups.ALBUM, "0", true);
        Session.controls.onPlay(); settle(0);
        assertEquals(2, s.queue.size()); assertTrue(song() > 2);
    }

    @Test public void evenVolume() {
        s.store.setLevel(s.library().get(1), -10); s.store.setLevel(s.library().get(2), -20);
        playAt(0);
        assertEquals(0.501f, volume(), 0.001f);
        settle(60000); assertEquals(2, song()); assertEquals("quiet songs stay as they are", 1f, volume(), 0f);
        Session.controls.onSkipToPrevious(); settle(0); Session.controls.onSkipToPrevious(); settle(0);
        assertEquals(1, song()); s.setEven(false); settle(2000); assertEquals(1f, volume(), 0f);
        s.setEven(true); settle(2000); assertEquals(0.501f, volume(), 0.001f);
    }

    @Test public void widgetButtonsWakeIt() {
        playAt(1); s.pause(false); settle(500);
        long before = s.current().id;
        s.onDestroy();
        PlayerService again = Robolectric.buildService(PlayerService.class).create().get();
        again.onStartCommand(new android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).putExtra(android.content.Intent.EXTRA_KEY_EVENT,
            new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_NEXT)), 0, 1);
        settle(2000);
        assertNotNull(again.current());
        assertNotEquals("it went on from the saved queue", before, again.current().id);
    }

    @Test public void equalizer() {
        s.store.setLevel(s.library().get(1), -20); s.store.setLevel(s.library().get(2), -10);
        playAt(0);
        s.setTone(Tone.SOUNDS[2], true); settle(2000);
        if (!s.toneFailed()) assertEquals("room for what it turns up", Math.pow(10, -0.4), volume(), 0.001f);
        s.setTone(Tone.SOUNDS[2], false); settle(2000); assertEquals(1f, volume(), 0f);
        assertArrayEquals(Tone.SOUNDS[2], s.tone());
        assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    /** Phones have DynamicsProcessing; here it has to be put in place. */
    static void withEffects() {
        org.robolectric.shadows.ShadowAudioEffect.addEffect(new android.media.audiofx.AudioEffect.Descriptor(android.media.audiofx.AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING.toString(), java.util.UUID.randomUUID().toString(), "Insert", "Dynamics", "Test"));
    }

    @Test public void comparingIsEquallyLoudAndSavesNothing() {
        withEffects();
        s.setEven(false);
        playAt(0);
        int[] bass = Tone.SOUNDS[2], flat = new int[10];
        s.setTone(bass, true); settle(2000);
        assertFalse(s.toneFailed());
        float yours = volume();
        assertEquals("room for what it turns up", Math.pow(10, -0.4), yours, 0.001f);
        s.hear(flat); assertNull("only while the equalizer is open", s.heard());
        s.setTuning(true); settle(500);
        s.store.setSpectrum(s.current(), Spectrum.USUAL);
        s.hear(flat, bass);
        assertEquals("the original as loud as the sound", yours * Math.pow(10, Spectrum.louder(bass, s.store.spectrum(s.current())) / 20), volume(), 0.001f);
        assertArrayEquals("nothing is saved", bass, s.tone());
        int[] more = {3, 3, 2, 0, 0, 0, 0, 0, 0, 0}, less = {-3, -3, -2, 0, 0, 0, 0, 0, 0, 0};
        s.hear(more, more, less); double m = 20 * Math.log10(volume()) + Spectrum.louder(more, s.store.spectrum(s.current()));
        s.hear(less, more, less); double l = 20 * Math.log10(volume()) + Spectrum.louder(less, s.store.spectrum(s.current()));
        assertEquals("A and B equally loud", m, l, 0.01);
        s.hear(null); assertEquals("back to the saved sound", yours, volume(), 0.001f);
        s.hear(flat, bass); s.setTuning(false); settle(1000);
        assertNull(s.heard()); assertEquals(yours, volume(), 0.001f);
        assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    double[] applied() { try { java.lang.reflect.Field f = PlayerService.class.getDeclaredField("applied"); f.setAccessible(true); return (double[]) f.get(s); } catch (ReflectiveOperationException e) { throw new AssertionError(e); } }

    @Test public void everySongGetsItsOwnChange() throws Exception {
        withEffects();
        s.setEven(false);
        Track one = s.library().get(1), two = s.library().get(2);
        double[] thin = Spectrum.USUAL.clone(), harsh = Spectrum.USUAL.clone();
        for (int b = 0; b < 10; b++) thin[b] /= 10;
        for (int b = 19; b < 25; b++) harsh[b] *= 10;
        s.store.setSpectrum(one, thin); s.store.setSpectrum(two, harsh);
        double[] a = Smart.change(s.store.spectrum(one)), b = Smart.change(s.store.spectrum(two));
        assertTrue(a[1] > 1 && b[7] < -1);
        playAt(0); settle(500);
        assertNull("off: nothing is touched", applied()); assertEquals(1f, volume(), 0f); assertNull(s.smartSays());
        s.setSmart(true); settle(2500);
        assertArrayEquals(a, applied(), 0); assertTrue(s.smartSays(), s.smartSays().contains("more bass"));
        assertArrayEquals("the person's own sound stays", new int[10], s.tone());
        assertEquals("room for the bass, and no louder than before", Math.min(Math.pow(10, -Tone.boost(a) / 20), Math.pow(10, -Spectrum.louder(a, s.store.spectrum(one)) / 20)), volume(), 0.001);
        int[] warm = Tone.SOUNDS[1];
        s.setTone(warm, true); settle(500);
        assertArrayEquals("on top of the person's sound", Tone.plus(warm, a), applied(), 0); assertArrayEquals(warm, s.tone());

        int gaps = Gapless.handovers;
        ((Gapless) shadowOf(field("player"))).invokeCompletionListener(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(two.id, s.current().id); assertEquals("still without a gap", gaps + 1, Gapless.handovers);
        double[] now = applied();
        for (int i = 0; i < 10; i++) assertEquals("it glides", warm[i] + a[i], now[i], 0.5);
        for (int n = 0; n < 30; n++) { assertTrue("never too loud on the way", volume() <= Math.pow(10, -Tone.boost(applied()) / 20) + 0.001); settle(100); }
        assertArrayEquals(Tone.plus(warm, b), applied(), 0);

        s.setTone(warm, false); settle(500); assertNull("the equalizer's own switch turns it off too", applied()); assertEquals(1f, volume(), 0f);
        s.setTone(warm, true); s.setSmart(false); settle(2500);
        assertArrayEquals("off again: just the person's sound", Tone.plus(warm, null), applied(), 0); assertArrayEquals(warm, s.tone());
        assertEquals(Math.pow(10, -Tone.boost(warm) / 20.0), volume(), 0.001);
        assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    @Test public void moreBassWhenQuiet() {
        withEffects();
        AudioManager m = app.getSystemService(AudioManager.class);
        int top = m.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        s.setEven(false);
        playAt(0);
        s.setFuller(true); settle(3000);
        assertEquals("not from the phone's own speaker", 0, s.fullerNow(), 0);
        m.setStreamVolume(AudioManager.STREAM_MUSIC, top, 0);
        wear("WH-1000XM6", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        assertEquals("nothing at the top", 0, s.fullerNow(), 0); assertEquals(1f, volume(), 0f);
        m.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0);
        app.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION")); settle(4000);
        double[] want = Smart.quiet(m.getStreamVolumeDb(AudioManager.STREAM_MUSIC, top, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) - m.getStreamVolumeDb(AudioManager.STREAM_MUSIC, 1, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP));
        System.out.println("quiet " + Arrays.toString(want));
        assertArrayEquals(want, applied(), 0); assertArrayEquals(new int[10], s.tone());
        assertEquals("room for it", Math.pow(10, -want[0] / 20), volume(), 0.001);
        s.setFuller(false); settle(4000);
        assertNull("off: nothing is touched", applied()); assertEquals(1f, volume(), 0f);
    }

    @Test public void aSoundStaysWithItsSong() throws Exception {
        withEffects();
        java.lang.reflect.Field one = Store.class.getDeclaredField("one"); one.setAccessible(true);
        one.set(null, null); start(); // the store of the test before this one writes elsewhere
        s.setEven(false);
        int bt = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;
        int[] warm = Tone.SOUNDS[1], bass = Tone.SOUNDS[2], flat = new int[10];
        Track two = s.library().get(2);
        wear("WH-1000XM6", bt);
        playAt(0);
        s.setSongSound(two, bass); settle(500);
        assertArrayEquals("the song of now has the usual sound", Tone.plus(flat, null), applied(), 0); assertEquals(1f, volume(), 0f);
        s.store.setSpectrum(two, Spectrum.USUAL); s.setSmart(true); s.setTone(warm, true); settle(500);
        ((Gapless) shadowOf(field("player"))).invokeCompletionListener(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(two.id, s.current().id);
        for (int n = 0; n < 12; n++) { assertTrue("never too loud on the way", volume() <= Math.pow(10, -Tone.boost(applied()) / 20) + 0.001); settle(100); }
        assertArrayEquals("its own, and nothing added", Tone.plus(bass, null), applied(), 0); assertEquals("This song has its own sound", s.smartSays());
        assertArrayEquals("the usual sound is as it was", warm, s.tone());
        s.setTuning(true); settle(500); assertArrayEquals("the equalizer's page is about the usual sound", Tone.plus(warm, null), applied(), 0);
        s.setTuning(false); settle(500); assertArrayEquals(Tone.plus(bass, null), applied(), 0);
        wear("Bose QC Ultra Earbuds", bt); assertNull("each pair for itself", s.songSound(two));
        s.setSongSound(two, Tone.SOUNDS[3]);
        wear("WH-1000XM6", bt); assertArrayEquals(bass, s.songSound(two));
        one.set(null, null);
        Store again = Store.get(app);
        assertArrayEquals("also after a restart", bass, again.sound(two.key, "bluetooth WH-1000XM6")); assertArrayEquals(Tone.SOUNDS[3], again.sound(two.key, "bluetooth Bose QC Ultra Earbuds"));
        ((Gapless) shadowOf(field("player"))).invokeCompletionListener(); settle(2500);
        assertArrayEquals("the next song: the usual one", warm, s.tone()); assertNull(s.songSound(s.current()));
        s.setTone(warm, false); s.setSmart(false); s.setTone(warm, true);
        s.jumpTo(s.queue.current().key); s.setSongSound(s.current(), bass); settle(2500); assertArrayEquals(Tone.plus(bass, null), applied(), 0);
        s.setSongSound(s.current(), null); settle(2500); assertArrayEquals("back to the usual sound", Tone.plus(warm, null), applied(), 0);
        s.setSongSound(two, bass); s.setTone(warm, false); settle(500); assertNull("off is off", applied()); assertEquals(1f, volume(), 0f);
    }

    @Test public void ownSounds() {
        int[] x = {1, 0, 0, 0, 0, 0, 0, 0, 0, 2};
        s.keepSound("Night", x); s.keepSound("Run", Tone.SOUNDS[1]); s.keepSound("night", Tone.SOUNDS[2]);
        assertEquals("the same name again replaces it", 2, s.mine().size()); assertArrayEquals(Tone.SOUNDS[2], s.mine().get(0).levels);
        s.renameSound("Run", "Hill"); assertEquals("Hill", s.mine().get(1).name);
        s.renameSound("Hill", "NIGHT"); assertEquals(1, s.mine().size()); assertEquals("NIGHT", s.mine().get(0).name);
        s.renameSound("NIGHT", null); assertTrue(s.mine().isEmpty());
    }

    /** Puts these on, or takes everything off, and tells the service as Android does. */
    void wear(String name, int type) { plug(app, name, type); settle(100); s.plugged.onAudioDevicesAdded(new AudioDeviceInfo[0]); settle(1500); }
    static void plug(Application app, String name, int type) {
        AudioManager m = app.getSystemService(AudioManager.class);
        ShadowAudioManager am = shadowOf(m);
        AudioDeviceInfo d = null;
        if (name != null) {
            d = AudioDeviceInfoBuilder.newBuilder().setType(type).build();
            try { // the builder can't name them
                Object port = org.robolectric.util.ReflectionHelpers.getField(d, "mPort");
                java.lang.reflect.Field f = Class.forName("android.media.AudioPort").getDeclaredField("mName");
                f.setAccessible(true); f.set(port, name);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        List<AudioDeviceInfo> now = d == null ? new ArrayList<AudioDeviceInfo>() : Collections.singletonList(d);
        am.setOutputDevices(now);
        am.setAudioDevicesForAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(), com.google.common.collect.ImmutableList.copyOf(now));
    }

    static double[] less(double[] a, int[] b) { double[] o = a.clone(); for (int i = 0; i < o.length; i++) o[i] -= b[i]; return o; }

    /** The headphones keep the sound themselves: Octave does only what is left, whatever they said last. */
    @Test public void theHeadphonesKeepTheSound() {
        withEffects();
        s.setEven(false); playAt(0); s.setTone(Tone.SOUNDS[1], true);
        wear("WH-1000XM6", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); s.store.setSpectrum(s.current(), Spectrum.USUAL);
        int[] warm = Tone.SOUNDS[1], bass = Tone.SOUNDS[2], flat = new int[10];
        s.heardInside(bass); assertNull("nothing changes for who doesn't use it", s.inside()); assertArrayEquals(Tone.strong(warm, 100), applied(), 0);
        s.setKeeps(true, flat); settle(500);
        assertArrayEquals("until they have it Octave does it", Tone.strong(warm, 100), applied(), 0); assertArrayEquals(warm, s.toKeep());
        s.heardInside(warm); settle(500); assertNull("not twice", applied()); assertEquals(1f, volume(), 0f);
        s.setTone(bass, true); settle(500);
        assertArrayEquals("8 is made 6, and the shape stays", new int[]{6, 6, 5, 4, 2, 0, 0, 0, 0, 1}, Tone.fit(new double[]{8, 8, 6.5, 5, 2.5, 0, 0, 0, 0, 1}));
        assertArrayEquals(less(Tone.strong(s.toKeep(), 100), warm), applied(), 0);
        s.heardInside(s.toKeep()); settle(500); assertNull(applied());
        s.setSongSound(s.current(), warm); settle(2500); assertArrayEquals("a song with its own sound", less(Tone.strong(warm, 100), s.inside()), applied(), 0.001);
        assertTrue("never too loud", volume() <= Math.pow(10, -Tone.boost(applied()) / 20) + 0.001); s.setSongSound(s.current(), null); settle(2500);

        s.setTuning(true); s.setTone(new int[]{-6, -3, 0, 0, 0, 0, 0, 0, 0, 2}, true); s.heardInside(s.toKeep()); settle(500); int[] in = s.inside();
        s.hearOriginal(); settle(500); assertArrayEquals("the original: what they do is undone", less(new double[10], in), applied(), 0);
        double original = volume(); assertTrue(original <= Math.pow(10, -0.3) + 0.001);
        s.hear(null); settle(500); assertEquals("as loud as each other", original, volume() * Math.pow(10, Spectrum.louder(Tone.strong(in, 100), Spectrum.USUAL) / 20), 0.001);
        s.setTuning(false); settle(500); assertEquals(1f, volume(), 0f);

        s.setTone(bass, false); assertArrayEquals("off is off everywhere", flat, s.toKeep()); s.setTone(bass, true); s.heardInside(s.toKeep());
        int[] fit = s.toKeep();
        wear("Bose QC Ultra Earbuds", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); assertFalse(s.keeps()); assertNull(s.inside());
        wear("WH-1000XM6", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); assertTrue(s.keeps()); assertArrayEquals(fit, s.inside());
        PlayerService first = s; s.onDestroy(); PlayerService again = Robolectric.buildService(PlayerService.class).create().get(); assertArrayEquals("also after a restart", fit, again.inside()); s = first;
        again.setKeeps(false, null); assertArrayEquals("flat again", flat, again.toKeep()); assertArrayEquals("until they say so it counts", fit, again.inside());
        again.heardInside(flat); assertNull(again.inside()); again.onDestroy();
    }

    @Test public void strengthTurnsTheWholeSound() {
        withEffects();
        s.setEven(false); playAt(0);
        int[] bass = Tone.SOUNDS[2];
        s.setTone(bass, 50, true); settle(1500);
        assertArrayEquals(Tone.strong(bass, 50), applied(), 0); assertEquals("room for half of it", Math.pow(10, -0.2), volume(), 0.001f);
        s.setTone(bass, 200, true); settle(1500);
        assertEquals("no further than the sliders go", 10, applied()[0], 0); assertEquals(Math.pow(10, -0.5), volume(), 0.001f);
        s.setTuning(true); s.setTone(bass, 50, true); settle(500); float yours = volume(); s.store.setSpectrum(s.current(), Spectrum.USUAL);
        s.hearOriginal();
        assertEquals("the original as loud as the sound at that strength", yours * Math.pow(10, Spectrum.louder(Tone.strong(bass, 50), Spectrum.USUAL) / 20), volume(), 0.001f);
        s.setTuning(false); s.setSongSound(s.current(), Tone.SOUNDS[6]); settle(2500);
        assertArrayEquals("a song's own sound is kept as it was picked", Tone.strong(Tone.SOUNDS[6], 100), applied(), 0);
        s.setSongSound(s.current(), null); s.setTone(bass, 0, true); settle(1500); assertNull("nothing left of it", applied()); assertEquals(1f, volume(), 0f);
    }

    @Test public void everyPairKeepsItsSound() {
        int[] phone = Tone.SOUNDS[1], sony = Tone.SOUNDS[Tone.EVEN], bose = Tone.SOUNDS[4];
        int bt = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;
        s.setTone(phone, true);
        wear("WH-1000XM6", bt); assertArrayEquals("new headphones start with the sound of the phone", phone, s.tone());
        s.setTone(sony, true);
        wear("Bose QC Ultra Earbuds", bt); assertArrayEquals(phone, s.tone());
        s.setTone(bose, 60, false);
        wear("WH-1000XM6", bt); assertArrayEquals(sony, s.tone()); assertTrue(s.toneOn()); assertEquals(100, s.strength());
        wear("Bose QC Ultra Earbuds", bt); assertArrayEquals(bose, s.tone()); assertFalse("off is remembered too", s.toneOn()); assertEquals("each pair has its strength", 60, s.strength());
        wear("anything", AudioDeviceInfo.TYPE_WIRED_HEADPHONES); assertArrayEquals(phone, s.tone());
        wear(null, 0); assertArrayEquals(phone, s.tone()); assertTrue(s.toneOn());
        wear("WH-1000XM6", bt); s.onDestroy();
        PlayerService again = Robolectric.buildService(PlayerService.class).create().get();
        assertArrayEquals("also after a restart", sony, again.tone());
    }

    float volume() { try { java.lang.reflect.Field f = PlayerService.class.getDeclaredField("player"); f.setAccessible(true); return ((Gapless) shadowOf((MediaPlayer) f.get(s))).left; } catch (ReflectiveOperationException e) { throw new AssertionError(e); } }

    /** Six hundred songs of which most start with S: every one has to be in a list the car can open. */
    @Test public void longListsInTheCar() {
        songs.clear(); for (long i = 1; i <= 1200; i++) songs.add(i);
        s.reload(); for (int i = 0; i < 60 && s.library().tracks.size() < 1200; i++) settle(100); // a busy computer takes a while
        List<MediaBrowser.MediaItem> all = list("songs");
        assertEquals("shuffle and three parts", 4, all.size());
        Set<String> seen = new HashSet<String>(); String last = null;
        for (MediaBrowser.MediaItem i : all.subList(1, 4)) {
            assertTrue(i.isBrowsable()); assertEquals("S", i.getDescription().getTitle()); assertTrue(i.getDescription().getSubtitle().toString().startsWith("Song "));
            List<MediaBrowser.MediaItem> in = list(i.getMediaId());
            assertTrue(in.size() <= 500);
            for (MediaBrowser.MediaItem x : in) { seen.add(last = x.getMediaId()); assertTrue(x.isPlayable()); }
        }
        assertEquals(1200, seen.size());
        Session.controls.onPlayFromMediaId(last, null); settle(0);
        assertEquals("the whole list plays on", 1200, s.queue.size()); assertEquals(PlaybackState.STATE_PLAYING, state());
        assertTrue(list("part:900:99999:songs").size() == 300); assertTrue(list("part:x").isEmpty()); assertTrue(list("part:5000:5500:songs").isEmpty());
        List<String> keys = new ArrayList<String>(); for (Track t : s.library().tracks) keys.add(t.key);
        Store.Playlist p = s.store.create("Long"); s.store.setSongs(p, keys);
        assertEquals("1 to 500", list("list:" + p.id).get(1).getDescription().getTitle());
        assertEquals(500, list(list("list:" + p.id).get(1).getMediaId()).size());
    }

    @Test public void askedOutLoud() {
        Session.controls.onPlayFromSearch("album 1", null); settle(0);
        assertEquals("an album, in its order", 2, s.queue.size()); assertEquals(3, song());
        Session.controls.onPlayFromSearch("Artist", null); settle(0);
        assertEquals(3, s.queue.size());
        Bundle x = new Bundle(); x.putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE); x.putString(MediaStore.EXTRA_MEDIA_ARTIST, "artist");
        Session.controls.onPlayFromSearch("some artist radio", x); settle(0);
        assertEquals(3, s.queue.size());
        s.store.setFavorite(s.library().get(2).key, true);
        Session.controls.onPlayFromSearch("favorites", null); settle(0);
        assertEquals(2, song()); assertEquals(1, s.queue.size());
        Session.controls.onPlayFromSearch("nothing like this", null); settle(0);
        Session.controls.onPause(); settle(0);
        assertEquals("the failed search is not what stopped it", PlaybackState.STATE_PAUSED, state());
    }

    /** The next song was only ready once this one had ended: Android then starts nothing by itself. */
    @Test public void nextSongReadyTooLate() throws Exception {
        playAt(0);
        ((Gapless) shadowOf(field("player"))).next = null;
        settle(60000);
        assertEquals(2, song()); assertTrue("it sounds", field("player").isPlaying());
    }

    MediaPlayer field(String name) throws Exception { java.lang.reflect.Field f = PlayerService.class.getDeclaredField(name); f.setAccessible(true); return (MediaPlayer) f.get(s); }

    @Test public void unpluggedDuringACall() {
        playAt(0);
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertFalse("stays in the foreground, to be able to start again", shadowOf(s).isForegroundStopped());
        app.sendBroadcast(new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); settle(0);
        focus(AudioManager.AUDIOFOCUS_GAIN); assertEquals(PlaybackState.STATE_PAUSED, state());
    }

    @Test public void stoppingKeepsThePlace() {
        playAt(0); s.seek(10000); settle(20000);
        Session.controls.onStop(); settle(0);
        assertTrue("" + s.positionMs(), Math.abs(s.positionMs() - 30000) < 1500);
        life.destroy(); start();
        assertEquals(1, song()); assertTrue("" + s.positionMs(), Math.abs(s.positionMs() - 30000) < 1500);
    }

    /** Right after the phone starts Android does not know its songs yet. */
    @Test public void queueWaitsForTheStorage() {
        playAt(1); Session.controls.onPause(); settle(0); life.destroy();
        version = null; start();
        assertEquals(-1, song());
        Bundle recent = new Bundle(); recent.putBoolean(MediaBrowserService.BrowserRoot.EXTRA_RECENT, true);
        assertNotNull(s.onGetRoot("android", Process.SYSTEM_UID, recent));
        life.destroy(); start(); // nor may it be forgotten meanwhile
        version = "v1"; songs.add(5L); s.reload(); settle(0);
        assertEquals(2, song()); assertEquals(4, s.queue.size());
    }

    /** The first start after 0.9, which kept the place with the queue. */
    @Test public void updateFromOlderVersion() {
        life.destroy();
        app.getSharedPreferences("place", 0).edit().clear().commit();
        app.getSharedPreferences("player", 0).edit().putString("queue", "1;1;2;4,2,3,1;3,1,2,0").putLong("at", 42000).putString("media", "v1").commit();
        start();
        assertEquals(3, song()); assertEquals(42000, s.positionMs()); assertTrue(s.queue.shuffled()); assertEquals(PlayQueue.REPEAT_ALL, s.queue.repeat());
        s.next(); s.save(); life.destroy(); start();
        assertEquals(1, song()); assertEquals(0, s.positionMs()); assertTrue(s.queue.shuffled());
    }

    @Test public void playsAreCountedOnce() {
        playAt(0); String key = s.current().key;
        for (int i = 0; i < 4; i++) { settle(i == 0 ? 31000 : 5000); s.pause(false); settle(0); Session.controls.onPlay(); settle(0); }
        assertEquals(Arrays.asList(key), s.store.played(true));
        assertEquals(1, times(key));
        s.queue.setRepeat(PlayQueue.REPEAT_ONE); s.seek(0); settle(61000); settle(35000);
        assertEquals("each time round counts", 2, times(key));
    }

    long times(String key) {
        android.database.Cursor q = s.store.getReadableDatabase().rawQuery("SELECT times FROM plays WHERE song=?", new String[]{key});
        try { return q.moveToNext() ? q.getLong(0) : 0; } finally { q.close(); }
    }

    /** Android tells about every changed file; when no song changed, nothing may be drawn or sent again. */
    @Test public void sameSongsAgain() {
        playAt(0); Library before = s.library(); Session.queue = null;
        s.reload(); settle(0); assertSame(before, s.library());
        s.pause(false); assertNull("the car's list is left alone", Session.queue);
        songs.add(9L); s.reload(); settle(0); assertNotSame(before, s.library()); assertNotNull(Session.queue);
    }

    @Test public void emptiedQueueLeavesNoNotification() {
        NotificationManager n = app.getSystemService(NotificationManager.class);
        playAt(0); Session.controls.onPause(); settle(0);
        assertNotNull(shadowOf(n).getNotification(1));
        while (s.queue.current() != null) { s.removeFromQueue(s.queue.current().key); settle(0); }
        assertNull("no song, no player", shadowOf(n).getNotification(1));
        playAt(1); assertEquals("Song 2", shadowOf(n).getNotification(1).extras.getString(Notification.EXTRA_TITLE));
    }

    /** During a call Android refuses the sound; the song that was picked is still the one everybody sees. */
    @Test public void drive() {
        playAt(0); wear("submix", AudioDeviceInfo.TYPE_REMOTE_SUBMIX); assertEquals("car", s.pair()); assertEquals("Android Auto", Output.name(s.output()));
        assertEquals("goes on in the car", PlaybackState.STATE_PLAYING, state());
        s.setTone(Tone.SOUNDS[4], true); wear(null, 0); settle(1000);
        assertEquals("not out loud from the phone after the drive", PlaybackState.STATE_PAUSED, state());
        assertFalse("the car has its own sound", Arrays.equals(Tone.SOUNDS[4], s.tone()));
        Session.controls.onPlay(); settle(0); assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    /** An error takes the place of the song and its buttons in the car, so it may not stay. */
    @Test public void errorsPass() {
        playAt(0); Session.controls.onPause(); settle(0);
        Session.controls.onPlayFromSearch("nothing like this", null); settle(0);
        assertEquals(PlaybackState.STATE_ERROR, state()); assertEquals("Nothing here matches nothing like this", Session.state.getErrorMessage().toString());
        settle(8500); assertEquals(PlaybackState.STATE_PAUSED, state()); assertNull(Session.state.getErrorMessage());
        Session.controls.onPlay(); settle(0); Session.controls.onPlayFromSearch("nothing like this", null); settle(0); settle(60000);
        assertEquals(PlaybackState.STATE_PLAYING, state()); assertNull("not with the next song", Session.state.getErrorMessage());
        forgetPlays();
    }

    @Test public void anEmptyMenuSaysWhy() {
        life.destroy(); shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO); start();
        s.sayWhyEmpty(); settle(9000); assertTrue(Session.state.getErrorMessage().toString().contains("needs permission"));
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO); s.reload(); settle(0); assertNull(Session.state.getErrorMessage()); assertEquals(5, list("songs").size());
        Session.controls.onPlay(); settle(0); assertEquals(PlaybackState.STATE_PLAYING, state());
    }

    @Test public void oneSongAskedForGetsCompany() {
        Session.controls.onPlayFromSearch("song 4", null); settle(0); assertEquals(4, song());
        for (int i = 0; i < 40 && s.queue.size() < 2; i++) settle(100);
        assertTrue("songs like it follow", s.queue.size() > 1); settle(60500); assertTrue(4 != song()); assertEquals(PlaybackState.STATE_PLAYING, state());
        Session.controls.onPlayFromSearch("album 1", null); settle(500); s.next(); settle(1000); assertEquals("an album ends", 2, s.queue.size());
        Session.controls.onPause(); settle(0); Session.controls.onPlayFromSearch("some music", null); settle(0); assertEquals("just plays", PlaybackState.STATE_PLAYING, state());
        forgetPlays();
    }

    @Test public void buttonsShowWhatIsOn() {
        playAt(0); Set<Integer> seen = new HashSet<Integer>();
        for (int i = 0; i < 3; i++) { seen.add(iconOf("repeat")); Session.controls.onCustomAction("repeat", null); settle(0); }
        assertEquals(3, seen.size()); int off = iconOf("shuffle"); Session.controls.onCustomAction("shuffle", null); settle(0); assertTrue(off != iconOf("shuffle"));
    }
    int iconOf(String action) { for (PlaybackState.CustomAction c : Session.state.getCustomActions()) if (c.getAction().equals(action)) return c.getIcon(); return 0; }

    @Test public void assistantsAndBluetoothMayBrowse() {
        assertNotNull(s.onGetRoot("com.google.android.googlequicksearchbox", 10099, null)); assertNotNull(s.onGetRoot("com.android.bluetooth", 1002, null)); assertNull(s.onGetRoot(null, 10099, null));
    }

    @Test public void theCarsQueueMovesInSteps() {
        songs.clear(); for (long i = 1; i <= 400; i++) songs.add(i); s.reload(); for (int i = 0; i < 60 && s.library().tracks.size() < 400; i++) settle(100);
        List<Long> ids = new ArrayList<Long>(songs); int sent = 0; List<MediaSession.QueueItem> was = null;
        s.playAll(ids, 0, false); settle(0);
        for (int i = 0; i < 399; i++) { if (Session.queue != was) { sent++; was = Session.queue; } boolean in = false; for (MediaSession.QueueItem q : was) in |= q.getQueueId() == s.queue.current().key; assertTrue("song " + i, in); if (i < 390) assertTrue(was.get(was.size() - 1).getQueueId() >= s.queue.current().key + 9); s.next(); settle(0); if (i > 120) i += 0; if (i == 130) break; }
        assertTrue("sent " + sent, sent <= 4);
    }


    @Test public void pickedDuringACall() {
        playAt(0); focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        shadowOf(app.getSystemService(AudioManager.class)).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        playAt(2);
        assertEquals(PlaybackState.STATE_ERROR, state());
        assertEquals("Song 3", Session.song.getString(MediaMetadata.METADATA_KEY_TITLE));
        focus(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(PlaybackState.STATE_PLAYING, state()); assertEquals(3, song());
    }

    @Test public void strangersCannotBrowse() {
        assertNull(s.onGetRoot("com.example.nosy", 12345, null));
        assertNotNull(s.onGetRoot(app.getPackageName(), Process.myUid(), null));
        Bundle recent = new Bundle(); recent.putBoolean(MediaBrowserService.BrowserRoot.EXTRA_RECENT, true);
        assertNull("nothing played yet", s.onGetRoot("android", Process.SYSTEM_UID, recent));
        playAt(0);
        assertEquals("recent", s.onGetRoot("android", Process.SYSTEM_UID, recent).getRootId());
    }
}
