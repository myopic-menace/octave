package com.ev.octave;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.service.media.MediaBrowserService;
import android.util.Log;
import android.view.KeyEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Plays the queue in the background. Screens, the lock screen, headphones, Prism's music widget and cars all control it
 * through the one MediaSession. Everything except reading songs and covers runs on the main thread.
 */
public class PlayerService extends MediaBrowserService {
    private static final String TAG = "Octave";
    private static final String CHANNEL = "playing";
    private static final int NOTE = 1;
    static final String ROOT = "root", ROOT_RECENT = "recent";
    static final String ACTION_SHUFFLE = "shuffle", ACTION_REPEAT = "repeat", ACTION_RELOAD = "reload", ACTION_HEART = "heart";
    /** Previous goes back to the start of the song once this much has played. */
    static final long RESTART_AFTER_MS = 3000;
    /** A few bad files in a row are skipped; more than this and playback stops. */
    private static final int MAX_FAILURES = 5;
    /** Screens and cars get this much of the queue around the current song. */
    private static final int QUEUE_WINDOW = 100;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(), measuring = Executors.newSingleThreadExecutor();
    final PlayQueue queue = new PlayQueue(new Random());
    private Library library;
    private boolean loaded, destroyed;
    /** Android's number for its list of songs, and whether the saved queue has been taken back. */
    private String media = "";
    private boolean restored;
    private final List<Runnable> whenLoaded = new ArrayList<Runnable>();

    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean hasFocus, resumeOnFocus, noisyOn, inForeground;

    /** The song playing now, and the one lined up behind it so there is no gap between them. */
    private MediaPlayer player, following;
    private boolean ready, followingReady;
    /** What the current song is turned down to, and what it is on its way to. */
    private float volume = 1f, volumeTo = 1f;
    private final Set<Long> asked = new HashSet<Long>();
    /** The queue entry `following` was made for. */
    private long followingKey;
    private boolean wantPlaying;
    private long startAtMs;
    private int failures;
    private String problem;
    private static final String NOT_ALLOWED = "Octave needs permission to read your music";

    private Bitmap art;
    private long artAlbum = -1;

    Store store;
    private Known known;
    private Learn learn;
    private boolean sleepAfterSong;
    private long sleepAtMs;
    private final Runnable sleepNow = new Runnable() { @Override public void run() { sleepAtMs = 0; pause(false); quieter.run(); } };
    /** The timer takes the sound away slowly over its last seconds. */
    private static final long QUIET_MS = 25000;
    private float dim = 1f;
    private final Runnable quieter = new Runnable() { @Override public void run() {
        long left = sleepAtMs - SystemClock.elapsedRealtime();
        float to = sleepAtMs == 0 || left <= 0 || left >= QUIET_MS ? 1f : (float) left / QUIET_MS;
        dim = to * to; // ears hear it as even
        if (player != null) player.setVolume(volume * dim, volume * dim);
        main.removeCallbacks(this);
        if (sleepAtMs != 0 && left > 0) main.postDelayed(this, left > QUIET_MS ? left - QUIET_MS : 200);
    } };
    private long countingKey;
    /** Once for each time a song is started, however often it is paused. */
    private boolean counted;
    private final Runnable countPlay = new Runnable() { @Override public void run() {
        Track t = track(queue.current());
        if (t != null && queue.current().key == countingKey) { counted = true; if (!t.opened()) store.played(t.key); tellScreens(); }
    } };

    // ---------- The app's own screens ----------

    static final String ACTION_LOCAL = "com.ev.octave.LOCAL";
    interface Listener { void playerChanged(); }
    final class Local extends Binder { PlayerService service() { return PlayerService.this; } }
    private final List<Listener> screens = new ArrayList<Listener>();

    /** The screens are in this process and talk to the service directly. The binder is no use to another app. */
    @Override public IBinder onBind(Intent i) {
        return i != null && ACTION_LOCAL.equals(i.getAction()) ? new Local() : super.onBind(i);
    }

    void listen(Listener l) { if (!screens.contains(l)) screens.add(l); }
    void unlisten(Listener l) { screens.remove(l); }
    private void tellScreens() { for (Listener l : new ArrayList<Listener>(screens)) l.playerChanged(); }

    Library library() { return library; }
    boolean loaded() { return loaded; }
    Track current() { return track(queue.current()); }
    Track songOf(PlayQueue.Item it) { return track(it); }
    boolean playing() { return sounding(); }
    String problem() { return sounding() ? null : problem; }
    void toggle() { if (wantPlaying) pause(false); else playWhenLoaded(); }
    boolean favorite(Track t) { return store.favorite(t.key); }
    void setFavorite(Track t, boolean on) { store.setFavorite(t.key, on); publishState(); notifyChildrenChanged(CarMenu.PLAYLISTS); notifyChildrenChanged(CarMenu.FAVORITES); }
    void toggleShuffle() {
        queue.setShuffled(!queue.shuffled());
        leaveOut();
        queueChanged();
    }

    /** Shuffle all leaves this album or folder out from now on, or takes it in again. */
    void setApart(Groups.Group g, boolean on) {
        store.apart.set(g, on);
        apartChanged(on);
    }

    /** The same for single songs. */
    void setApart(List<Track> some, boolean on) {
        store.apart.set(some, on);
        apartChanged(on);
    }

    private void apartChanged(boolean on) {
        if (on) { leaveOut(); queueChanged(); }
        notifyChildrenChanged(CarMenu.SONGS); // the number of songs beside Shuffle all
        tellScreens();
    }

    /** Shows the editions of an album one by one, or as one again. */
    void setSplit(Editions.Same s, boolean on, Runnable then) {
        Library.split(this, s.key, on);
        whenLoaded.add(then);
        reload();
    }

    /** When all songs are being shuffled, also from the list of songs with shuffle turned on, what is left out goes. The current song stays. */
    private void leaveOut() {
        if (library == null || !queue.shuffled() || queue.current() == null) return;
        Set<Long> out = store.apart.out(library);
        if (out.isEmpty()) return;
        Set<Long> keep = new HashSet<Long>();
        for (PlayQueue.Item it : queue.items()) keep.add(it.trackId);
        List<Track> all = Groups.ofType(library.tracks, getSharedPreferences("app", MODE_PRIVATE).getString("type", null)); // what the list of songs shows
        int others = 0;
        for (Track t : all) if (!out.contains(t.id)) { if (!keep.contains(t.id)) return; others++; } // an album, a playlist
        if (others == 0) return;
        keep.removeAll(out);
        keep.add(queue.current().trackId);
        queue.retain(keep);
    }
    void cycleRepeat() { queue.setRepeat((queue.repeat() + 1) % 3); queueChanged(); }
    void playNext(List<Long> ids) { queue.playNext(ids); queueChanged(); }
    void addLast(List<Long> ids) { queue.addLast(ids); queueChanged(); }
    void jumpTo(long key) { if (queue.jumpTo(key) == null) return; startAtMs = 0; releasePlayers(); playWhenLoaded(); }

    /** Another place in the queue, right behind that other entry. */
    void moveInQueue(long key, long after) { if (queue.moveAfter(key, after)) queueChanged(); }

    /** Takes a song that isn't playing out of the queue; {@link #putBack} undoes it. */
    PlayQueue.Out takeOut(long key) {
        PlayQueue.Out o = queue.take(key);
        if (o != null) queueChanged();
        return o;
    }
    void putBack(PlayQueue.Out o) { if (o != null && songOf(o.it) != null && queue.putBack(o)) queueChanged(); }

    void removeFromQueue(long key) {
        if (queue.remove(key)) {
            if (queue.current() == null) stop(); else if (player != null) open(0);
            startAtMs = 0;
        }
        queueChanged();
    }

    /** Pauses after this many minutes; 0 turns the timer off, -1 waits for the end of the song. */
    void sleepIn(int minutes) {
        main.removeCallbacks(sleepNow);
        sleepAfterSong = minutes < 0;
        sleepAtMs = minutes > 0 ? SystemClock.elapsedRealtime() + minutes * 60000L : 0;
        if (minutes > 0) main.postDelayed(sleepNow, minutes * 60000L);
        quieter.run();
        lineUpNext();
        tellScreens();
    }

    /** Its clock stands still while the phone sleeps with the music paused, so it would go off much later, in the middle of other music. */
    private void sleepAgain() {
        if (sleepAtMs == 0) return;
        main.removeCallbacks(sleepNow);
        long left = sleepAtMs - SystemClock.elapsedRealtime();
        if (left > 0) main.postDelayed(sleepNow, left); else sleepAtMs = 0;
        quieter.run();
    }

    /** What the timer is doing, in words; null when it is off. */
    String sleepText() {
        if (sleepAfterSong) return "After this song";
        if (sleepAtMs == 0 || !wantPlaying && sleepAtMs <= SystemClock.elapsedRealtime()) return null;
        long min = Math.max(1, (sleepAtMs - SystemClock.elapsedRealtime() + 59999) / 60000);
        return min + (min == 1 ? " minute left" : " minutes left");
    }

    // ---------- Life ----------

    @Override public void onCreate() {
        super.onCreate();
        store = Store.get(this);
        known = Known.get(this);
        learn = Learn.get(this);
        audio = getSystemService(AudioManager.class);
        sound = audio.generateAudioSessionId();
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Now playing", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);

        Look.load(this);
        session = new MediaSession(this, TAG);
        session.setQueueTitle("Up next");
        session.setCallback(new Controls(), main);
        PendingIntent open = openApp();
        if (open != null) session.setSessionActivity(open);
        // Mutable because Android fills in which button was pressed.
        session.setMediaButtonReceiver(PendingIntent.getForegroundService(this, 0,
            new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(this, PlayerService.class), PendingIntent.FLAG_MUTABLE));
        setSessionToken(session.getSessionToken());

        FileJob.player = this;
        Opened.load(this);
        media = mediaVersion();
        if (media.equals(prefs().getString("media", "")) && Library.allowed(this)) last = read(place().getString("song", null));
        restore();
        if (quality == null) quality = new Quality(this, prefs());
        pair = Output.key(output());
        quality.output(output());
        rememberPair();
        volumeChanged();
        applyTone(false);
        audio.registerAudioDeviceCallback(plugged, main);
        IntentFilter volume = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(volumeMoved, volume, RECEIVER_NOT_EXPORTED); else registerReceiver(volumeMoved, volume);
        publishState();
        getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, songsChanged);
        reload();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // Whoever starts this service is promised a notification within seconds, even if nothing can play.
        goForeground();
        if (intent != null && Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            onKey((KeyEvent) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT));
        }
        if (whenLoaded.isEmpty()) rest();
        return START_NOT_STICKY;
    }

    /** Buttons on the notification, and headphone buttons pressed after the service has gone. */
    private void onKey(KeyEvent e) {
        if (e == null || e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PLAY: playWhenLoaded(); break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: pause(false); break;
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (wantPlaying) pause(false); else playWhenLoaded(); break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: skipWhenLoaded(true); break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: skipWhenLoaded(false); break;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: jumpWhenLoaded(FORWARD_MS); break;
            case KeyEvent.KEYCODE_MEDIA_REWIND: jumpWhenLoaded(-BACK_MS); break;
            case KeyEvent.KEYCODE_MEDIA_STOP: stop(); break;
            default:
        }
    }

    @Override public void onTaskRemoved(Intent root) {
        if (!wantPlaying && !resumeOnFocus) stopSelf();
    }

    @Override public void onDestroy() {
        save();
        destroyed = true;
        if (FileJob.player == this) FileJob.player = null;
        playingNow = false;
        showWidget();
        getContentResolver().unregisterContentObserver(songsChanged);
        main.removeCallbacksAndMessages(null);
        audio.unregisterAudioDeviceCallback(plugged);
        unregisterReceiver(volumeMoved);
        listenForUnplug(false);
        dropFocus();
        releasePlayers();
        stayAwake(false);
        if (mixer != null) mixer.release();
        quality.close();
        session.release();
        io.shutdown();
        measuring.shutdownNow();
        getSystemService(NotificationManager.class).cancel(NOTE);
        super.onDestroy();
    }

    // ---------- Songs on the phone ----------

    private final ContentObserver songsChanged = new ContentObserver(main) {
        @Override public void onChange(boolean self) {
            main.removeCallbacks(reloadSoon);
            main.postDelayed(reloadSoon, 1500); // copying an album fires this many times
        }
    };
    private final Runnable reloadSoon = new Runnable() { @Override public void run() { reload(); } };

    /** Reads the songs again. The app calls this once the person has allowed access to music. */
    void reload() {
        if (FileJob.now != null && loaded) return; // songs are on the move; it ends with filesChanged
        io.execute(new Runnable() { @Override public void run() {
            final Library fresh = Library.load(PlayerService.this);
            final String now = mediaVersion();
            main.post(new Runnable() { @Override public void run() {
                if (!now.isEmpty()) media = now;
                onLibrary(fresh);
            } });
        } });
    }

    /** Has Android go through the music folders once more, for songs it has missed, and reads them again. Says what came of it. */
    void lookForNew(final Menus.Name then) {
        final java.util.Set<Long> had = library == null ? new HashSet<Long>() : new HashSet<Long>(library.ids());
        final List<String> folders = new ArrayList<String>();
        for (android.os.storage.StorageVolume v : getSystemService(android.os.storage.StorageManager.class).getStorageVolumes()) {
            File root = v.getDirectory();
            if (root != null) for (String s : new String[]{android.os.Environment.DIRECTORY_MUSIC, android.os.Environment.DIRECTORY_DOWNLOADS}) if (new File(root, s).isDirectory()) folders.add(new File(root, s).getPath());
        }
        new Thread("look for new music") { @Override public void run() {
            if (!folders.isEmpty()) try { FileJob.scanner.scan(PlayerService.this, folders); } catch (RuntimeException e) { Log.w(TAG, "Android would not look", e); }
            main.post(new Runnable() { @Override public void run() {
                if (destroyed) return;
                whenLoaded.add(new Runnable() { @Override public void run() {
                    java.util.Set<Long> now = library == null ? new HashSet<Long>() : new HashSet<Long>(library.ids());
                    int all = now.size(), gone = 0;
                    for (long id : had) if (!now.remove(id)) gone++;
                    then.named(!now.isEmpty() ? Groups.count(now.size(), "new song") : gone > 0 ? Groups.count(gone, "song") + (gone == 1 ? " is" : " are") + " gone from this phone" : "Nothing new, " + Groups.count(all, "song") + " on this phone");
                } });
                reload();
            } });
        } }.start();
    }

    /** Octave has changed files itself. Songs with a new number keep their place in the queue. */
    void filesChanged(Map<Long, Long> ids) {
        renumbered.putAll(ids);
        reload();
    }
    private final Map<Long, Long> renumbered = new java.util.HashMap<Long, Long>();

    /** The same for the queue of a player that has gone meanwhile. */
    static void renumberSaved(Context c, Map<Long, Long> ids) {
        SharedPreferences p = c.getSharedPreferences("player", MODE_PRIVATE), at = c.getSharedPreferences("place", MODE_PRIVATE);
        PlayQueue q = new PlayQueue(new Random());
        if (ids.isEmpty() || !q.decode(p.getString("queue", null))) return;
        int mark = q.mark();
        q.renumber(ids);
        if (at.getInt("queue", 0) == mark) at.edit().putInt("queue", q.mark()).apply();
        p.edit().putString("queue", q.encode()).apply();
    }

    /** This player was made while files were being changed: songs of the queue may have a new number that isn't known here yet, so none is taken out. */
    private boolean halfway;
    /** How often the songs were read, also when nothing was different. */
    static int reads;

    private void onLibrary(Library fresh) {
        if (destroyed || FileJob.now != null && loaded) return;
        // No songs at all while one is playing means the storage is not ready, not that everything was deleted.
        // Android also tells about changes to files that are not songs; then there is nothing to do.
        if (fresh != null && (!fresh.same(library) || halfway) && !(fresh.tracks.isEmpty() && sounding())) {
            library = fresh;
            learn.library(fresh);
            halfway = FileJob.now != null;
            restore();
            queue.renumber(renumbered);
            renumbered.clear();
            PlayQueue.Item was = queue.current();
            Set<Long> known = Opened.ids();
            known.addAll(fresh.ids());
            boolean lost = !halfway && !fresh.tracks.isEmpty() && queue.retain(known);
            if (lost) {
                startAtMs = 0;
                if (player != null) {
                    if (queue.current() == null) stop(); else open(0);
                }
                startAtMs = 0;
            } else if (player != null && was != null) {
                lineUpNext();
            }
            save(); // the queue may be shorter now
            long had = artAlbum;
            publishAll();
            if (current() != null && artAlbum == had) loadArt(current()); // its cover may be new, or could not be read before
            for (String id : new String[]{ROOT, CarMenu.PLAYLISTS, CarMenu.SONGS, CarMenu.ALBUMS, CarMenu.ARTISTS}) notifyChildrenChanged(id);
        }
        loaded = true;
        if (library != null && problem != null && problem.startsWith(NOT_ALLOWED)) { problem = null; publishState(); }
        reads++;
        if (restored) Opened.forget(this, queue.items());
        List<Runnable> run = new ArrayList<Runnable>(whenLoaded);
        whenLoaded.clear();
        for (Runnable r : run) r.run();
        rest();
        tellScreens();
    }

    private void afterLoad(Runnable r) {
        if (loaded && library == null && Library.allowed(this)) { // access was given after the first try
            loaded = false;
            reload();
        }
        if (loaded) r.run(); else whenLoaded.add(r);
    }

    /** Once the songs are read, or at once. */
    void whenRead(Runnable r) { afterLoad(r); }

    /** Back to a queue that was replaced. */
    void bring(PlayQueue.Kept was, long at, boolean on, int walking) {
        setWalking(walking);
        releasePlayers();
        queue.back(was);
        if (library != null) { java.util.Set<Long> known = new java.util.HashSet<Long>(library.ids()); for (PlayQueue.Item it : queue.items()) if (Opened.is(it.trackId)) known.add(it.trackId); if (queue.retain(known)) at = 0; }
        startAtMs = at;
        failures = 0;
        if (on) { play(); return; }
        pause(false);
    }

    private void playWhenLoaded() {
        afterLoad(new Runnable() { @Override public void run() { play(); } });
    }

    /** The widget can ask for the next song while Octave isn't running: the queue has to be read first. */
    private void skipWhenLoaded(final boolean on) {
        afterLoad(new Runnable() { @Override public void run() {
            if (on) next(); else previous();
            rest();
        } });
    }

    private void jumpWhenLoaded(final long by) { afterLoad(new Runnable() { @Override public void run() { jump(by); rest(); } }); }

    private Track track(PlayQueue.Item it) {
        return it == null ? null : Opened.is(it.trackId) ? Opened.get(it.trackId) : library == null ? null : library.get(it.trackId);
    }

    // ---------- Playing ----------

    void play() {
        if (track(queue.current()) == null) {
            if (library == null || library.tracks.isEmpty()) {
                fail(Library.allowed(this) ? "No songs found on this phone" : NOT_ALLOWED);
                return;
            }
            queue.set(Groups.ids(store.apart.mix(library, library.tracks)), -1, true);
            startAtMs = 0;
        }
        try {
            // Started, not only bound, so the music outlives the screen that asked for it.
            startForegroundService(new Intent(this, PlayerService.class));
        } catch (IllegalStateException e) { // Android can refuse this while the app is in the background
            Log.w(TAG, "Could not start in the background", e);
        }
        // Before asking for the sound: Android 15 and later give it only to an app on the screen or one with such a service.
        if (!inForeground) goForeground();
        if (!takeFocus()) { fail("Another app is using the sound"); rest(); return; }
        problem = null;
        if (!wantPlaying) failures = 0;
        wantPlaying = true;
        resumeOnFocus = false;
        sleepAgain();
        listenForUnplug(true);
        if (player == null) open(startAtMs);
        else if (ready) start();
        publishAll();
    }

    /** keepFocus: a call or a navigation voice is speaking, and we start again after it. */
    void pause(boolean keepFocus) {
        if (wantPlaying) problem = null; // an old one, such as a search that found nothing while a song went on
        wantPlaying = false;
        resumeOnFocus = keepFocus;
        if (player != null && ready && player.isPlaying()) player.pause();
        if (!keepFocus) dropFocus();
        listenForUnplug(keepFocus); // without headphones by then, the music must not come back out loud
        save();
        publishAll();
        rest();
    }

    /** Lets Android put the service away, unless the music is only waiting for a call to end: from the background it could not start again. */
    private void rest() { if (!wantPlaying && !resumeOnFocus) leaveForeground(); }

    /** Lets go of the song but keeps the place in it: cars stop the music when they are turned off. */
    private void stop() {
        pause(false);
        startAtMs = positionMs();
        releasePlayers();
        publishAll();
    }

    /** Opens the current queue entry, at the given time. It starts by itself if we want sound. */
    private void open(long atMs) {
        releasePlayers();
        problem = null;
        startAtMs = atMs;
        if (atMs == 0) startCount();
        Track t = track(queue.current());
        if (t == null) return;
        opened = t;
        if (atMs == 0 && isLong(t)) { startAtMs = store.place(t.key); goneOn = startAtMs; }
        if (wantPlaying) stayAwake(true);
        final MediaPlayer p = newPlayer();
        player = p;
        applyTone(false); // nothing sounds yet
        level(t, 0);
        p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer mp) {
            if (mp != player) return;
            ready = true;
            if (startAtMs > 0 && startAtMs < mp.getDuration()) mp.seekTo(startAtMs, MediaPlayer.SEEK_CLOSEST);
            if (wantPlaying) start();
            stayAwake(false);
            lineUpNext();
            publishAll();
        } });
        try {
            p.setDataSource(this, Library.uri(t.id));
            p.prepareAsync();
        } catch (IOException e) {
            main.post(new Failed(p));
        } catch (RuntimeException e) {
            main.post(new Failed(p));
        }
        save();
        publishAll();
    }

    private MediaPlayer newPlayer() {
        MediaPlayer p = new MediaPlayer();
        p.setAudioAttributes(music());
        if (sound > 0) p.setAudioSessionId(sound); // one for every song, so the equalizer stays with the music
        p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { @Override public void onCompletion(MediaPlayer mp) { ended(mp); } });
        p.setOnErrorListener(new MediaPlayer.OnErrorListener() { @Override public boolean onError(MediaPlayer mp, int what, int extra) {
            Log.w(TAG, "Player error " + what + " " + extra);
            new Failed(mp).run();
            return true; // handled, so Android does not also report the song as finished
        } });
        return p;
    }

    // ---------- A song's end that nobody reports ----------

    /** In some cars, and on some Bluetooth connections, the sound stops a moment before the end and Android never says that the song is over. */
    private static final long NEAR_END_MS = 5000, STUCK_MS = 3000;
    /** Where the music stands still, or -1 while it moves, and since when. */
    private long stuckAt = -1, stuckSince;

    private final Runnable endCheck = new Runnable() { @Override public void run() {
        if (!sounding() || !ready) return;
        long at = player.getCurrentPosition(), length = player.getDuration(), now = SystemClock.elapsedRealtime();
        if (length <= 0) return;
        if (at < nearEnd(length)) stuckAt = -1;
        else if (stuckAt < 0 || Math.abs(at - stuckAt) > 100) { stuckAt = at; stuckSince = now; }
        else if (now - stuckSince >= STUCK_MS) { endedSilently(at, length); return; }
        watchEnd();
    } };

    private static long nearEnd(long length) { return length - Math.min(NEAR_END_MS, length / 2); }

    /** Sleeps until the song is nearly over, then looks every second whether it still moves. */
    private void watchEnd() {
        main.removeCallbacks(endCheck);
        if (!sounding() || !ready) { stuckAt = -1; return; }
        main.postDelayed(endCheck, Math.max(1000, nearEnd(player.getDuration()) - player.getCurrentPosition()));
    }

    private void endedSilently(long at, long length) {
        Log.w(TAG, "No end was reported, at " + at + " of " + length);
        boolean went = false;
        try { went = followingReady && following.isPlaying(); } catch (RuntimeException e) { Log.w(TAG, "The next song is not ready", e); }
        if (!went) dropFollowing(); // it hangs on the stuck one, so it is opened again by itself
        ended(player);
    }

    /** Between two songs no player keeps the phone awake, and with the screen off the next one might never open. */
    private PowerManager.WakeLock opensNext;
    private void stayAwake(boolean on) {
        if (opensNext == null) {
            if (!on) return;
            opensNext = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "octave:next");
            opensNext.setReferenceCounted(false);
        }
        if (on) opensNext.acquire(15000); else if (opensNext.isHeld()) opensNext.release();
    }

    private final class Failed implements Runnable {
        private final MediaPlayer mp;
        Failed(MediaPlayer mp) { this.mp = mp; }
        @Override public void run() {
            if (mp == following) { dropFollowing(); return; } // it is tried again, and skipped, when its turn comes
            if (mp != player) return;
            Track t = track(queue.current());
            failures++;
            String what = "Could not play " + (t == null ? "this song" : t.title);
            // Repeat one would try the same broken file for ever, so this always moves on.
            if (!wantPlaying || failures > MAX_FAILURES || failures >= queue.size() || queue.advance(false) == null) {
                stop();
                fail(what);
            } else {
                open(0);
            }
        }
    }

    private void ended(MediaPlayer mp) {
        if (mp != player) return;
        stuckAt = -1;
        startCount();
        if (opened != null && isLong(opened)) store.setPlace(opened.key, 0);
        opened = null;
        failures = 0; // only a song that played to its end counts as working; a damaged one can open and then fail
        boolean sleep = sleepAfterSong;
        sleepAfterSong = false;
        PlayQueue.Item next = queue.advance(true);
        if (sleep && next != null) { // the next song is lined up, paused at its start
            wantPlaying = false;
            open(0);
            pause(false);
            return;
        }
        if (next == null) { // the end: back at the first song, so that Play starts it all again
            queue.place(0);
            startAtMs = 0;
            wantPlaying = false;
            releasePlayers();
            pause(false);
            return;
        }
        startAtMs = 0;
        problem = null;
        if (following != null && followingReady && followingKey == next.key) {
            // Android has already started it, without a gap.
            MediaPlayer old = player;
            player = following;
            opened = track(next);
            if (opened != null && isLong(opened) && store.place(opened.key) > 0) player.seekTo(startAtMs = goneOn = store.place(opened.key), MediaPlayer.SEEK_CLOSEST);
            following = null;
            level(track(next), 0);
            applyTone(true);
            followingReady = false;
            ready = true;
            old.release();
            // Not if it was only ready after the last song had ended, or if pause was pressed in that very moment.
            if (wantPlaying) start(); else player.pause();
            lineUpNext();
            save();
            publishAll();
        } else {
            open(0);
        }
    }

    // ---------- Equalizer ----------

    /** The sound session that every song plays in. */
    private int sound;
    private Mixer mixer;
    private boolean equalizerFailed;
    private int[] tone;

    /** What the music comes out of, as {@link Output#key} names it; null for the phone itself. Each has a sound of its own. */
    private String pair;
    Quality quality;

    String pair() { return pair; }
    AudioDeviceInfo output() { return Output.now(audio, music()); }

    private String toneKey() { return pair == null ? "tone" : "tone " + pair; }
    private String toneOnKey() { return pair == null ? "toneOn" : "toneOn " + pair; }
    private String strengthKey() { return pair == null ? "strength" : "strength " + pair; }

    /** Headphones that are new here start with the sound of the phone. */
    private void rememberPair() {
        SharedPreferences p = prefs();
        if (pair == null || p.contains(toneKey())) return;
        p.edit().putString(toneKey(), Tone.write(Tone.read(p.getString("tone", null)))).putBoolean(toneOnKey(), p.getBoolean("toneOn", true)).putInt(strengthKey(), p.getInt("strength", 100)).apply();
    }

    final AudioDeviceCallback plugged = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { soon(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { soon(); }
        /** Android moves the music a moment after it tells about the headphones. */
        private void soon() { checkPair(); main.removeCallbacks(check); main.postDelayed(check, 800); }
    };
    private final Runnable check = new Runnable() { @Override public void run() { checkPair(); } };

    private void checkPair() {
        String now = Output.key(output());
        if (destroyed || java.util.Objects.equals(now, pair)) return;
        // Android tells about pulled out headphones, but not about a car that was left or turned off.
        if ("car".equals(pair) && now == null && (wantPlaying || resumeOnFocus)) pause(false);
        pair = now;
        quality.output(output());
        tone = null;
        insideFor = null;
        heard = null;
        original = compared = false;
        rememberPair();
        volumeChanged();
        toneChanged();
        tellScreens();
    }

    boolean toneOn() { return prefs().getBoolean(toneOnKey(), true); }
    int[] tone() { if (tone == null) tone = Tone.read(prefs().getString(toneKey(), null)); return tone.clone(); }
    /** True once this phone has turned the equalizer down. */
    boolean toneFailed() { return equalizerFailed; }

    /** How much of the usual sound is used, in percent, from 0 to 200. The sounds that stay with a song are kept as they were picked. */
    int strength() { return Math.max(0, Math.min(200, prefs().getInt(strengthKey(), 100))); }

    void setTone(int[] levels, boolean on) { setTone(levels, strength(), on); }

    void setTone(int[] levels, int strength, boolean on) {
        tone = levels.clone();
        heard = null;
        original = compared = false;
        prefs().edit().putString(toneKey(), Tone.write(levels)).putBoolean(toneOnKey(), on).putInt(strengthKey(), strength).apply();
        toneChanged();
    }

    private void toneChanged() { toneChanged(400); }
    private void toneChanged(long ms) {
        applyTone(false);
        level(current(), ms);
        levelNext();
    }

    /** What a song plays with, before what Octave adds by itself. The equalizer's page is about all the others, so while it is open they all play with that. */
    private double[] sound(Track t) {
        if (!toneOn() || equalizerFailed) return new double[Tone.HERTZ.length];
        int[] own = tuning ? null : songSound(t);
        return own != null ? Tone.strong(own, 100) : usual();
    }

    /** The person's sound for these headphones. Where they keep it themselves it is the one they can keep, so that it is the same in every app. */
    private double[] usual() {
        double[] all = Tone.strong(tone(), strength());
        return keeps() ? Tone.strong(Tone.fit(all), 100) : all;
    }

    // ---------- A sound that the headphones keep ----------

    private int[] inside;
    /** The pair that {@link #inside} was read for. */
    private String insideFor;

    /** Whether the person wants these headphones to keep the sound themselves, for every app. */
    boolean keeps() { return pair != null && prefs().getBoolean("keep " + pair, false); }

    /** What the headphones do to the sound because of Octave, as they said it last; null for nothing. It outlasts {@link #keeps} until they said that they are flat again. */
    int[] inside() {
        if (pair == null) return null;
        if (!pair.equals(insideFor)) { String s = prefs().getString("inside " + pair, null); inside = s == null ? null : Tone.read(s); insideFor = pair; }
        return inside;
    }

    /** What they are to keep now. */
    int[] toKeep() { return keeps() && toneOn() ? Tone.fit(Tone.strong(tone(), strength())) : new int[Tone.HERTZ.length]; }

    /** now: what their own equalizer is set to. */
    void setKeeps(boolean on, int[] now) {
        if (pair == null) return;
        prefs().edit().putBoolean("keep " + pair, on).apply();
        setInside(on ? now == null ? new int[Tone.HERTZ.length] : now : inside());
        toneChanged();
        tellScreens();
    }

    /** The headphones said what their own equalizer is set to. */
    void heardInside(int[] now) {
        if (!keeps() && inside() == null || java.util.Arrays.equals(now, inside())) return;
        setInside(now);
        toneChanged();
    }

    private void setInside(int[] now) {
        inside = now == null || !keeps() && Tone.flat(now) ? null : now.clone();
        insideFor = pair;
        if (inside == null) prefs().edit().remove("inside " + pair).apply(); else prefs().edit().putString("inside " + pair, Tone.write(inside)).apply();
    }

    /** What is left for Octave to do, so that nothing is done twice. */
    private double[] left(double[] levels) {
        int[] in = inside();
        if (in == null) return levels;
        double[] out = levels.clone();
        for (int i = 0; i < out.length; i++) out[i] -= in[i];
        return out;
    }

    /** The sound that stays with this song on these headphones, or null. */
    int[] songSound(Track t) { return t == null ? null : store.sound(t.key, pair); }

    void setSongSound(Track t, int[] levels) {
        store.setSound(t.key, pair, levels);
        applyTone(true);
        level(current(), 400);
        levelNext();
        tellScreens();
    }

    /** What Octave does to the current song: the person's sound, or the one being listened to, with the song's own change on top, less what the headphones do. */
    private double[] wanted() {
        if (original) return left(new double[Tone.HERTZ.length]);
        return left(Tone.plus(heard != null ? heard : sound(current()), extra(current())));
    }

    /**
     * Made only once something is changed: without it Android can leave the sound to the hardware. While the equalizer is on
     * screen, or every song is adjusted, or some have a sound of their own, it stays, so that switching makes no gap. With glide it gets there in steps nobody hears.
     */
    private void applyTone(boolean glide) {
        main.removeCallbacks(gliding);
        double[] to = wanted();
        boolean flat = true;
        for (double d : to) flat &= d == 0;
        if (equalizerFailed || flat && !((smart() || fuller() || store.hasSounds(pair)) && toneOn()) && !(tuning && mixer != null)) { if (mixer != null) mixer.release(); mixer = null; applied = null; return; }
        try {
            if (mixer == null) mixer = new Mixer(sound);
            if (glide && applied != null) {
                double far = 0;
                for (int i = 0; i < to.length; i++) far = Math.max(far, Math.abs(to[i] - applied[i]));
                step = Math.max(0.5, far / 8); // over a second at most, also between two songs with very different sounds
                gliding.run();
                return;
            }
            mixer.set(to);
            applied = to;
        } catch (RuntimeException e) { noMixer(e); }
    }

    /** Some phones have none, or another app holds it. */
    private void noMixer(RuntimeException e) {
        Log.w(TAG, "No equalizer", e);
        if (mixer != null) mixer.release();
        mixer = null;
        applied = null;
        equalizerFailed = true;
    }

    /** What the mixer is set to now; null when there is none. */
    private double[] applied;
    private double step = 0.5;
    private final Runnable gliding = new Runnable() { @Override public void run() {
        if (mixer == null || applied == null) return;
        double[] to = wanted(), next = new double[to.length];
        for (int i = 0; i < to.length; i++) next[i] = applied[i] + Math.max(-step, Math.min(step, to[i] - applied[i]));
        try { mixer.set(next); } catch (RuntimeException e) { noMixer(e); return; }
        applied = next;
        level(current(), 400);
        levelNext();
        if (!java.util.Arrays.equals(next, to)) main.postDelayed(this, 150);
    } };

    // ---------- A small change for every song ----------

    boolean smart() { return prefs().getBoolean("smart", false); }

    void setSmart(boolean on) {
        prefs().edit().putBoolean("smart", on).apply();
        applyTone(true);
        level(current(), 400);
        lineUpAgain();
        tellScreens();
    }

    /** What this song gets on top of the person's sound; null for nothing, also while it isn't known yet. */
    private double[] change(Track t) {
        if (t == null || !smart() || !toneOn() || equalizerFailed || songSound(t) != null) return null;
        double[] music = store.spectrum(t);
        return music == null ? null : Smart.change(music);
    }

    /** What the current song gets, in words; null when nothing is adjusted now. */
    String smartSays() {
        Track t = current();
        if (t == null || !smart() || !toneOn() || equalizerFailed) return null;
        if (songSound(t) != null) return "This song has its own sound";
        double[] c = change(t);
        return c != null ? Smart.says(c) : store.hasSpectrum(t) ? "This song can’t be looked at" : "Getting to know this song";
    }
    double[] smartChange() { return change(current()); }

    // ---------- More bass when quiet ----------

    /** What the bass gets back at the volume of now; null for nothing. */
    private double[] quiet;
    boolean fuller() { return prefs().getBoolean("fuller", false); }

    void setFuller(boolean on) {
        prefs().edit().putBoolean("fuller", on).apply();
        volumeChanged();
        tellScreens();
    }

    private final BroadcastReceiver volumeMoved = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { volumeChanged(); }
    };

    /** The ear loses the bass first when music gets quiet. The phone's own speaker has none to give. */
    private void volumeChanged() {
        double[] now = null;
        AudioDeviceInfo to = fuller() && !audio.isVolumeFixed() ? output() : null;
        if (Output.car(to)) to = null; // how loud it is there is up to the car
        if (to != null) try {
            int at = audio.getStreamVolume(AudioManager.STREAM_MUSIC), top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            now = at == 0 ? quiet : Smart.quiet(audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, top, to.getType()) - audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, at, to.getType()));
        } catch (RuntimeException e) { Log.w(TAG, "No volume in decibels", e); }
        if (java.util.Arrays.equals(now, quiet) && mixer != null) return;
        quiet = now;
        applyTone(true);
        level(current(), 400);
        levelNext();
        tellScreens();
    }

    /** Decibels at the deepest slider, for the screen. */
    double fullerNow() { return quiet == null || !fuller() || !toneOn() || equalizerFailed ? 0 : quiet[0]; }

    /** Everything that is added to the person's sound for this song, at this volume. */
    private double[] extra(Track t) { return Smart.both(change(t), fullerNow() == 0 ? null : quiet); }

    private void lineUpAgain() { Track next = track(queue.peekNext(true)); if (next != null) look(next); levelNext(); }

    // ---------- Comparing sounds ----------

    /** The equalizer is on screen. */
    private boolean tuning;
    /** A sound that is only being listened to, and the ones it has to be as loud as; nothing of this is saved. */
    private double[] heard;
    private double[][] beside;
    /** The song as it is in its file, without the equalizer. */
    private boolean original;
    /** The original was listened to since the last change, so both have to be as loud as each other. */
    private boolean compared;

    void setTuning(boolean on) {
        if (tuning == on) return;
        tuning = on;
        heard = null;
        original = compared = false;
        toneChanged();
        if (on) look(current());
    }

    /** Plays this sound as loud as the others would be, until {@link #setTone}, or null to go back. */
    void hear(int[] levels, int[]... others) {
        double[][] all = new double[others.length][];
        for (int i = 0; i < all.length; i++) all[i] = Tone.strong(others[i], 100);
        listen(levels == null ? null : Tone.strong(levels, 100), all);
    }

    private void listen(double[] levels, double[]... others) {
        if (levels == null && heard == null || !tuning) return;
        original = false;
        heard = levels;
        beside = others;
        toneChanged(0); // at once, or the louder of the two would stand out for a moment
    }
    double[] heard() { return heard; }
    boolean original() { return original; }

    /** The song without the equalizer, as loud as it is with it. */
    void hearOriginal() {
        if (!tuning) return;
        double[] now = usual();
        compared = true;
        listen(now, now);
        original = true;
        toneChanged(0);
    }

    private static double room(double[] levels) { return Math.pow(10, -Tone.boost(levels) / 20); }
    private double[] music(Track t) { double[] m = t == null ? null : store.spectrum(t); return m == null ? Spectrum.USUAL : m; }

    /** With room for what is turned up; a song turned down has some already. The song's own change may not make it louder. */
    private double volumeWith(double[] levels, Track t) {
        double even = evenVolumeOf(t);
        double[] own = change(t);
        if (own != null) even *= Math.pow(10, (Spectrum.louder(levels, music(t)) - Spectrum.louder(Tone.plus(levels, own), music(t))) / 20);
        double[] all = Tone.plus(levels, extra(t));
        double room = room(left(all));
        // where the headphones keep the sound, the original is the one that needs room: Octave has to undo what they do
        if (compared && inside() != null) room = Math.min(room, room(left(new double[all.length])) * Math.pow(10, -Spectrum.louder(all, music(t)) / 20));
        return Math.min(1, Math.min(room, even));
    }

    /** The volume at which the sound being listened to is as loud as the softest of the others, each with the room it needs. */
    private double volumeBeside(Track t) {
        double loud = Double.MAX_VALUE;
        for (double[] o : beside) loud = Math.min(loud, volumeWith(o, t) * Math.pow(10, Spectrum.louder(Tone.plus(o, extra(t)), music(t)) / 20));
        double[] now = original ? new double[Tone.HERTZ.length] : Tone.plus(heard, extra(t));
        return Math.min(1, loud / Math.pow(10, Spectrum.louder(now, music(t)) / 20));
    }

    // ---------- Own sounds ----------

    List<Tone.Mine> mine() { return Tone.readAll(prefs().getString("sounds", null)); }
    private void setMine(List<Tone.Mine> all) { prefs().edit().putString("sounds", Tone.writeAll(all)).apply(); tellScreens(); }

    /** Saves a sound. One of the person's own with the same name is replaced. */
    void keepSound(String name, int[] levels) {
        List<Tone.Mine> all = mine();
        int at = 0;
        while (at < all.size() && !all.get(at).name.equalsIgnoreCase(name)) at++;
        Tone.Mine m = new Tone.Mine(name, levels.clone());
        if (at < all.size()) all.set(at, m); else all.add(m);
        setMine(all);
    }

    /** to = null deletes it. The headphones that use it keep their levels. */
    void renameSound(String name, String to) {
        List<Tone.Mine> all = mine();
        for (int i = all.size() - 1; i >= 0; i--) {
            Tone.Mine m = all.get(i);
            if (m.name.equals(name)) { if (to == null) all.remove(i); else all.set(i, new Tone.Mine(to, m.levels)); }
            else if (to != null && m.name.equalsIgnoreCase(to)) all.remove(i);
        }
        setMine(all);
    }

    // ---------- Even volume ----------

    boolean even() { return prefs().getBoolean("even", true); }

    void setEven(boolean on) {
        prefs().edit().putBoolean("even", on).apply();
        level(current(), 1000);
        levelNext();
    }

    /** What a song is turned down to. One that was not measured yet is measured now, and turned down as soon as that is known. */
    private float volumeOf(Track t) {
        double v = heard != null && !equalizerFailed ? volumeBeside(t) : volumeWith(sound(t), t);
        // while the sound glides from one song to the next, what is still turned up needs its room
        return (float) (applied == null ? v : Math.min(v, room(applied)));
    }

    private void levelNext() {
        if (following == null) return;
        float v = volumeOf(track(queue.peekNext(true)));
        following.setVolume(v, v);
    }

    private double evenVolumeOf(Track t) {
        if (t == null) return 1;
        look(t);
        Double known = even() ? store.level(t) : null;
        return known == null ? 1 : Loudness.volume(known);
    }

    /** Listens to a few pieces of a song's file, once, if something about it is needed that isn't known. */
    private void look(final Track t) {
        if (t == null || destroyed || !(even() && store.level(t) == null || (smart() && toneOn() || tuning) && !store.hasSpectrum(t)) || !asked.add(t.id)) return;
        measuring.execute(new Runnable() { @Override public void run() {
            final Levels.Found f = Levels.measure(PlayerService.this, t);
            main.post(new Runnable() { @Override public void run() {
                if (destroyed || f == null) return; // not tried again until the next start
                asked.remove(t.id);
                learn.heard(t, f);
                Track now = current();
                if (now != null && now.id == t.id) {
                    if (smart()) applyTone(true);
                    level(now, 1000);
                    if (smart()) tellScreens();
                }
                levelNext();
            } });
        } });
    }

    /** Takes the current song to its volume, at once or gently. */
    private void level(Track t, long ms) {
        main.removeCallbacks(fade);
        volumeTo = volumeOf(t);
        if (ms == 0) volume = volumeTo;
        fade.run();
    }

    private final Runnable fade = new Runnable() { @Override public void run() {
        if (player == null) { volume = volumeTo; return; }
        float left = volumeTo - volume;
        volume = Math.abs(left) <= 0.03f ? volumeTo : volume + Math.signum(left) * 0.03f;
        player.setVolume(volume * dim, volume * dim);
        if (volume != volumeTo) main.postDelayed(this, 40);
    } };

    // ---------- Lyrics ----------

    interface Words { void found(Lyrics l); }

    private File file(Track t) {
        try (Cursor q = getContentResolver().query(Library.uri(t.id), new String[]{MediaStore.Audio.Media.DATA}, null, null, null)) {
            return q == null || !q.moveToFirst() || q.getString(0) == null ? null : new File(q.getString(0));
        } catch (RuntimeException e) { return null; }
    }

    /** Off the main thread. file: where the song is, or null when Android doesn't say. */
    static Lyrics words(Context c, Track t, File file) {
        Lyrics l = null;
        try (android.os.ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(Library.uri(t.id), "r")) {
            if (f != null) l = Lyrics.read(new java.io.FileInputStream(f.getFileDescriptor()).getChannel());
        } catch (IOException e) { Log.w(TAG, "Could not read the lyrics", e); }
        catch (RuntimeException e) { Log.w(TAG, "Could not read the lyrics", e); }
        return (l == null || !l.timed) && file != null ? Lyrics.with(l, file) : l;
    }

    /** Reads the words out of the song's file, or the small one next to it; null when there are none. */
    void lyrics(final Track t, final Words then) {
        io.execute(new Runnable() { @Override public void run() {
            final Lyrics got = words(PlayerService.this, t, file(t));
            main.post(new Runnable() { @Override public void run() { if (!destroyed) then.found(got); } });
        } });
    }

    /** Gets the next song ready behind this one. Called again whenever the queue changes. */
    private void lineUpNext() {
        if (player == null || !ready) return;
        goOn();
        PlayQueue.Item next = sleepAfterSong ? null : queue.peekNext(true);
        if (following != null && next != null && next.key == followingKey) return;
        dropFollowing();
        Track t = track(next);
        if (t == null) return;
        final MediaPlayer p = newPlayer();
        following = p;
        followingKey = next.key;
        float v = volumeOf(t);
        p.setVolume(v, v);
        p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer mp) {
            if (mp != following || player == null) return;
            try {
                player.setNextMediaPlayer(mp);
                followingReady = true;
            } catch (RuntimeException e) { // the current song ended in the same moment
                dropFollowing();
            }
        } });
        try {
            p.setDataSource(this, Library.uri(t.id));
            p.prepareAsync();
        } catch (IOException e) {
            dropFollowing();
        } catch (RuntimeException e) {
            dropFollowing();
        }
    }

    private void dropFollowing() {
        if (following == null) return;
        if (followingReady && player != null) {
            try { player.setNextMediaPlayer(null); } catch (RuntimeException e) { Log.w(TAG, "Could not unlink", e); }
        }
        following.release();
        following = null;
        followingReady = false;
    }

    /** A mix, a concert or a book: it goes on where it was, also when something else was played in between. */
    static final long LONG_MS = 30 * 60000;
    private static boolean isLong(Track t) { return t.durationMs >= LONG_MS && !t.opened(); }
    /** The song that {@link #player} has. */
    private Track opened;
    private long goneOn;
    /** Where a long file went on, told once, so that it can be said. */
    long goneOn() { long at = goneOn; goneOn = 0; return at; }

    private void keepPlace() {
        if (opened == null || player == null || !ready || !isLong(opened)) return;
        long at = player.getCurrentPosition();
        store.setPlace(opened.key, at < 60000 || at > opened.durationMs - 60000 ? 0 : at - 3000);
    }

    private void releasePlayers() {
        keepPlace();
        opened = null;
        dropFollowing();
        if (player != null) player.release();
        player = null;
        ready = false;
    }

    long positionMs() { return player != null && ready ? player.getCurrentPosition() : startAtMs; }

    /** How long the current song is. Android guesses it for its list, minutes off for some MP3 files; the opened song knows. */
    long lengthMs() {
        Track t = current();
        if (t == null) return 0;
        int real = player != null && ready ? player.getDuration() : 0;
        return real > 0 && Math.abs(real - t.durationMs) > 1000 ? real : t.durationMs;
    }

    void next() {
        if (!loaded) { skipWhenLoaded(true); return; }
        if (queue.advance(false) != null) open(0);
    }

    void previous() {
        if (!loaded) { skipWhenLoaded(false); return; }
        if (positionMs() > RESTART_AFTER_MS || queue.back() == null) seek(0); else open(0);
    }

    /** The song before this one, wherever this one is. */
    void before() { if (queue.back() == null) seek(0); else open(0); }
    boolean hasBefore() { return queue.position() > 0 || queue.position() == 0 && queue.repeat() != PlayQueue.REPEAT_OFF; }

    void seek(long ms) {
        startAtMs = Math.max(0, ms);
        stuckAt = -1;
        if (player != null && ready) player.seekTo(startAtMs, MediaPlayer.SEEK_CLOSEST);
        save();
        publishState();
    }

    private static final long FORWARD_MS = 30000, BACK_MS = 10000;
    /** The buttons for it on some headphones, keyboards and in cars. In a mix of two hours they are the only way to move without the screen. */
    private void jump(long by) {
        if (current() == null) return;
        seek(Math.min(positionMs() + by, Math.max(positionMs(), lengthMs() - 1000)));
    }

    // ---------- In step ----------

    /** Steps a minute that the songs in the queue are to fit; 0 when they were not picked for a walk. */
    private int walking() { return prefs().getInt("walking", 0); }
    private void setWalking(int pace) { if (pace != walking()) prefs().edit().putInt("walking", pace).apply(); }
    /** For {@link #bring}: what the queue was for. */
    int walkingNow() { return walking(); }
    boolean inStep() { return walking() > 0; }
    int pace() { return Math.max(Step.LEAST, Math.min(Step.MOST, prefs().getInt("pace", Step.USUAL))); }
    /** Songs play a little faster or slower, so that their beat falls exactly on the steps. */
    boolean exact() { return prefs().getBoolean("exact", true); }

    /** The songs that fit this pace, in an order that is new each time. */
    List<Track> stepSongs() {
        return library == null ? new ArrayList<Track>() : Step.songs(store.apart.mix(library, library.tracks), known, pace(), exact(), store.favorites(), new Random());
    }

    /** Remembers how he walks, and gives the songs for it. Music that already plays for a walk follows at once. */
    List<Track> setPace(int pace, boolean exact) {
        prefs().edit().putInt("pace", pace).putBoolean("exact", exact).apply();
        List<Track> songs = stepSongs();
        if (!inStep()) return songs;
        setWalking(pace());
        if (player != null && ready && wantPlaying) applySpeed();
        Track now = current();
        List<Track> next = new ArrayList<Track>(songs);
        next.remove(now);
        if (now != null && !next.isEmpty()) { queue.follow(Groups.ids(next)); queueChanged(); } else publishState();
        return songs;
    }

    /** start: the song to begin with, among these. */
    void walk(List<Track> songs, int start) {
        playAll(Groups.ids(songs), start, false);
        setWalking(pace());
    }

    /** How fast the current song is to play. */
    private double speed() {
        if (walking() == 0 || !exact()) return 1;
        double s = Step.speed(known.feel(current()), walking());
        return s == 0 || Math.abs(s - 1) < 0.004 ? 1 : s;
    }
    /** The song whose speed was changed, since Android plays one that never was with all its bits. */
    private MediaPlayer changed;

    private void start() {
        player.start();
        applySpeed();
    }

    /** Only while it plays: a paused song would start. */
    private void applySpeed() {
        double s = speed();
        if (s == 1 && changed != player) return;
        try {
            player.setPlaybackParams(new android.media.PlaybackParams().setSpeed((float) s).setPitch(1f));
            changed = player;
        } catch (RuntimeException e) { Log.w(TAG, "This song keeps its own speed", e); }
    }

    // ---------- Songs like another ----------

    interface Found { void found(int songs); }

    /** Plays this song, and then the ones that are most like it. If it plays already, it goes on. */
    void playLike(final Track t, final Found then) {
        like(t, new HashSet<Long>(), 50, new Then() { @Override public void songs(List<Long> ids) {
            Track now = current();
            if (now != null && now.id == t.id && player != null) {
                setWalking(0);
                if (ready && wantPlaying) applySpeed();
                queue.follow(ids);
                queueChanged();
                if (!wantPlaying) play();
            } else {
                List<Long> all = new ArrayList<Long>(ids);
                all.add(0, t.id);
                playAll(all, 0, false);
            }
            then.found(ids.size());
        } });
    }

    private interface Then { void songs(List<Long> ids); }

    private void like(final Track t, final Set<Long> without, final int many, final Then then) {
        final Library l = library;
        if (l == null) return;
        Set<Long> out = store.apart.out(l);
        final Set<Long> not = new HashSet<Long>(without);
        if (!out.contains(t.id)) not.addAll(out); // unless he asks from such an album itself
        final List<String> hearts = new ArrayList<String>(store.favorites());
        final Map<Long, String> kinds = learn.kinds();
        measuring.execute(new Runnable() { @Override public void run() {
            final Levels.Found f = known.heard(t) ? null : Levels.measure(PlayerService.this, t); // about a second, and it decides everything
            if (f != null) known.setFeel(t, f.feel);
            final List<Track> found = Alike.songs(t, l.tracks, known, kinds, hearts, not, many, new Random());
            main.post(new Runnable() { @Override public void run() {
                if (destroyed) return;
                if (f != null) learn.heard(t, f);
                then.songs(Groups.ids(found));
            } });
        } });
    }

    /** When the queue ends, songs like the last one follow. Off at first. */
    boolean goesOn() { return prefs().getBoolean("goesOn", false); }
    void setGoesOn(boolean on) { prefs().edit().putBoolean("goesOn", on).apply(); if (on) goOn(); }
    private boolean lookingOn;
    /** One song was asked for by voice: songs like it follow, so that a drive doesn't go quiet after three minutes. */
    private boolean company;

    /** Called when a song is lined up: the last one of the queue gets company early enough for no gap. A walk never ends by itself. */
    private void goOn() {
        final Track t = current();
        if (lookingOn || t == null || t.opened() || !wantPlaying || sleepAfterSong || !last()) return;
        if (inStep()) {
            List<Track> more = stepSongs();
            more.remove(t);
            if (more.isEmpty()) return;
            queue.goOn(Groups.ids(more));
            save();
            return;
        }
        if (!goesOn() && !company) return;
        lookingOn = true;
        Set<Long> had = new HashSet<Long>();
        for (PlayQueue.Item it : queue.items()) had.add(it.trackId);
        final long at = queue.current().key;
        like(t, had, 10, new Then() { @Override public void songs(List<Long> ids) {
            lookingOn = false;
            if (ids.isEmpty() || !goesOn() && !company || inStep() || queue.current() == null || queue.current().key != at || !last()) return;
            queue.goOn(ids);
            queueChanged();
        } });
    }
    private boolean last() { return queue.repeat() == PlayQueue.REPEAT_OFF && queue.position() == queue.size() - 1; }

    /** Starts these songs. start -1 with shuffle picks one. */
    void playAll(List<Long> ids, int start, boolean shuffle) {
        setWalking(0);
        company = false;
        queue.set(ids, start, shuffle);
        if (start >= 0) leaveOut();
        startAtMs = 0;
        releasePlayers();
        failures = 0;
        playWhenLoaded(); // a tap can come before a new service has read the songs
    }

    /** Starts these songs, the first of them at this time. */
    void playFrom(List<Long> ids, int start, long ms) {
        setWalking(0);
        company = false;
        queue.set(ids, start, false);
        releasePlayers();
        startCount();
        startAtMs = ms;
        failures = 0;
        playWhenLoaded();
    }

    interface Took { /** said: what went wrong or is missing; null when all is well. */ void took(boolean playing, String said); }
    /** Only what was opened last is played. */
    private int opening;

    /** Plays files that another app opened or shared, also when they are not in the library. */
    void take(final List<android.net.Uri> files, final String mime, final Took then) {
        final int mine = ++opening;
        afterLoad(new Runnable() { @Override public void run() {
            final Library now = library;
            new Thread(new Runnable() { @Override public void run() { // not io: a file from the internet can take a while
                final Opened.Handed h = Opened.read(PlayerService.this, files, mime, now);
                main.post(new Runnable() { @Override public void run() {
                    if (destroyed || mine != opening) { Opened.drop(h); return; }
                    if (!h.songs.isEmpty()) {
                        Opened.keep(PlayerService.this, h.songs);
                        playAll(Groups.ids(h.songs), 0, false);
                        Opened.forget(PlayerService.this, queue.items());
                    }
                    then.took(!h.songs.isEmpty(), h.said);
                } });
            } }).start();
        } });
    }

    /** "Play Night Ferry" from a car, an assistant or another app. No words means play anything. */
    void playSpoken(final String said, final Bundle x, final Took then) {
        afterLoad(new Runnable() { @Override public void run() {
            String words = CarMenu.words(said, x);
            CarMenu m = menu();
            List<Track> found = library == null || words.isEmpty() ? null : m.spoken(words, x);
            if (found == null) play(); else if (found.isEmpty()) fail("Nothing here matches " + words); else {
                playAll(Groups.ids(found), 0, false);
                company = m.single;
            }
            if (then != null) then.took(sounding(), found != null && found.isEmpty() ? "Nothing here matches " + words : problem());
        } });
    }

    /** After any change to the queue that leaves the current song alone. */
    private void queueChanged() {
        lineUpNext();
        save();
        publishAll();
    }

    private void fail(String what) {
        problem = what;
        told = false;
        main.removeCallbacks(tell);
        main.postDelayed(tell, 8000);
        publishAll(); // the song may be another one by now, also when it can't start during a call
    }

    /** A car shows an error in place of the song and its buttons. After a moment they come back, if there is a song. */
    private boolean told;
    private final Runnable tell = new Runnable() { @Override public void run() { told = true; if (problem != null) publishState(); } };

    // ---------- Sound focus and unplugged headphones ----------

    private static AudioAttributes music() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    private boolean takeFocus() {
        if (hasFocus) return true;
        if (focus == null) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(music())
                .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                    @Override public void onAudioFocusChange(int change) { onFocus(change); }
                }, main).build();
        }
        hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasFocus;
    }

    private void dropFocus() {
        resumeOnFocus = false;
        if (focus != null) audio.abandonAudioFocusRequest(focus);
        hasFocus = false;
    }

    /** Short sounds over the music need nothing here: Android lowers the volume by itself. */
    private void onFocus(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            hasFocus = true;
            if (resumeOnFocus) play();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            hasFocus = false; // still in line for it, but pressing play now has to ask again
            if (wantPlaying) pause(true);
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause(false);
        }
    }

    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(false); }
    };

    private void listenForUnplug(boolean on) {
        if (on == noisyOn) return;
        noisyOn = on;
        if (on) registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        else unregisterReceiver(unplugged);
    }

    // ---------- Remembering ----------

    private SharedPreferences prefs() { return getSharedPreferences("player", MODE_PRIVATE); }

    /** The place in the queue and in the song, in a file of its own because it is written often and the queue can be long. */
    private SharedPreferences place() { return getSharedPreferences("place", MODE_PRIVATE); }

    /**
     * Takes back the saved queue. Android renumbers every song when it rebuilds its list, and an old queue would then play the wrong
     * ones. Right after the phone starts Android can't say yet; then this waits for the songs.
     */
    private void restore() {
        if (restored || media.isEmpty()) return;
        restored = true;
        if (queue.current() != null) return; // something else was picked meanwhile
        SharedPreferences p = prefs();
        if (!media.equals(p.getString("media", ""))) return;
        queue.decode(p.getString("queue", null));
        SharedPreferences at = place();
        boolean mine = queue.current() != null && at.contains("queue") && at.getInt("queue", 0) == queue.mark();
        if (mine) queue.place(at.getInt("pos", -1));
        startAtMs = mine ? at.getLong("at", 0) : p.getLong("at", 0); // which is where 0.9 kept it
    }

    private String mediaVersion() {
        try { String v = MediaStore.getVersion(this); return v == null ? "" : v; } catch (RuntimeException e) { return ""; }
    }

    void save() {
        if (!restored && queue.current() == null) return; // the saved one is still to be read
        String now = queue.changes() + "|" + queue.repeat() + "|" + media;
        if (!now.equals(saved)) prefs().edit().putString("queue", queue.encode()).putString("media", media).remove("at").apply();
        saved = now;
        savePlace();
    }
    private String saved = "";
    private void savePlace() {
        keepPlace();
        SharedPreferences.Editor e = place().edit().putInt("queue", queue.mark()).putInt("pos", queue.position()).putLong("at", positionMs());
        Track t = current();
        if (queue.current() == null) e.remove("song"); else if (t != null) e.putString("song", write(t));
        e.apply();
    }
    private static String write(Track t) {
        return new org.json.JSONArray(java.util.Arrays.asList((Object) t.id, t.title, t.artist, t.album, t.albumArtist, t.albumId, t.durationMs, t.disc, t.number, t.year, t.addedSec, t.folder, t.file())).toString();
    }
    /** Null when that isn't a song. */
    private static Track read(String s) {
        if (s == null) return null;
        try {
            org.json.JSONArray a = new org.json.JSONArray(s);
            return new Track(a.getLong(0), a.getString(1), a.getString(2), a.getString(3), a.getString(4), a.getLong(5), a.getLong(6), a.getInt(7), a.getInt(8), a.getInt(9), a.getLong(10), a.getString(11), a.getString(12));
        } catch (org.json.JSONException e) { return null; }
    }
    private Track last;
    /** The song Octave stopped at, for the screen to show at once: with thousands of songs it takes a while to read them all. Null once they are read. */
    Track stoppedAt() { return loaded || current() != null ? null : last; }
    long stoppedMs() { return place().getLong("at", 0); }

    // ---------- What everyone else sees ----------

    private void publishAll() {
        publishTrack();
        publishState();
        long now = sounding() && ready && !counted ? queue.current().key : 0;
        if (now != countingKey) { // half a minute of listening counts as played
            main.removeCallbacks(countPlay);
            countingKey = now;
            Track t = current();
            if (now != 0 && t != null) main.postDelayed(countPlay, Math.min(30000, t.durationMs / 2));
        }
        if (current() == null && !inForeground) getSystemService(NotificationManager.class).cancel(NOTE); // the last song was taken out of the queue
        else if (inForeground || wantPlaying || player != null) showNotification();
    }

    /** A song starts from the beginning. */
    private void startCount() { counted = false; countingKey = 0; main.removeCallbacks(countPlay); }

    private Track toldTrack;
    private long toldLength;
    private Bitmap toldArt;
    private String toldQueue = "";

    private void publishTrack() {
        final Track t = track(queue.current());
        if (t == null) {
            session.setMetadata(null);
            session.setQueue(null);
            toldTrack = null;
            toldQueue = "";
            art = null;
            artAlbum = -1;
            return;
        }
        if (artAlbum != Covers.key(t)) {
            artAlbum = Covers.key(t);
            art = null;
            loadArt(t);
        }
        long length = lengthMs();
        if (t != toldTrack || art != toldArt || length != toldLength) {
            toldTrack = t;
            toldLength = length;
            toldArt = art;
            publishSong(t, length);
        }
        int size = queue.size(), half = QUEUE_WINDOW / 2, from = Math.max(0, (queue.position() - half / 2) / half * half), to = Math.min(size, from + QUEUE_WINDOW);
        String now = System.identityHashCode(library) + "|" + queue.changes() + "|" + from; // cars draw the list again each time
        if (now.equals(toldQueue)) return;
        toldQueue = now;
        List<MediaSession.QueueItem> out = new ArrayList<MediaSession.QueueItem>();
        for (PlayQueue.Item it : queue.items().subList(from, to)) {
            Track q = track(it);
            if (q != null) out.add(new MediaSession.QueueItem(describe(q), it.key));
        }
        session.setQueue(out);
    }

    private void publishSong(Track t, long length) {
        MediaMetadata.Builder m = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaId(t.id))
            .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST, t.albumArtist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, length);
        if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(m.build());
    }

    private void loadArt(final Track t) {
        io.execute(new Runnable() { @Override public void run() {
            Bitmap b = null;
            try { b = Covers.load(PlayerService.this, t.id, 512); }
            catch (IOException e) { /* no cover in this file */ }
            catch (RuntimeException e) { Log.w(TAG, "Could not read a cover", e); }
            final Bitmap found = b;
            main.post(new Runnable() { @Override public void run() {
                if (destroyed || artAlbum != Covers.key(t) || found == null || art != null && found.sameAs(art)) return;
                art = found;
                publishAll();
            } });
        } });
    }

    /** Until the songs are read there is nothing to show, and the widget keeps the last song it had. */
    private void showWidget() {
        if (current() != null || loaded && restored) Widget.show(this, current(), art, playingNow, positionMs(), lengthMs());
    }
    void redrawWidget() { Widget.forget(); showWidget(); }
    Bitmap art() { return art; }

    /** Moves the widget's bar. Nothing is drawn while the screen is off. */
    static volatile boolean playingNow;
    private static final long WIDGET_MS = 5000;
    private final Runnable widgetTick = new Runnable() { @Override public void run() {
        if (!sounding()) return;
        checkPair(); // nothing says when a car takes the sound or gives it back
        if (!sounding()) return;
        if (getSystemService(PowerManager.class).isInteractive()) Widget.move(PlayerService.this, current(), art, positionMs(), lengthMs());
        if (++ticks % 6 == 0) savePlace(); // an update or an empty battery ends Octave without a word
        main.postDelayed(this, WIDGET_MS);
    } };
    private int ticks;

    private boolean sounding() { return wantPlaying && player != null; }

    private void publishState() {
        String wrong = told && queue.current() != null ? null : problem;
        int state = wrong != null && !sounding() ? PlaybackState.STATE_ERROR
            : sounding() ? (ready ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING)
            : queue.current() == null ? PlaybackState.STATE_NONE : PlaybackState.STATE_PAUSED;
        PlaybackState.Builder b = new PlaybackState.Builder()
            .setState(state, positionMs(), state == PlaybackState.STATE_PLAYING ? (float) speed() : 0f, SystemClock.elapsedRealtime())
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND
                | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH | PlaybackState.ACTION_PLAY_FROM_URI)
            .addCustomAction(ACTION_SHUFFLE, queue.shuffled() ? "Turn shuffle off" : "Shuffle", queue.shuffled() ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle)
            .addCustomAction(ACTION_REPEAT, queue.repeat() == PlayQueue.REPEAT_OFF ? "Repeat all"
                : queue.repeat() == PlayQueue.REPEAT_ALL ? "Repeat one" : "Turn repeat off",
                queue.repeat() == PlayQueue.REPEAT_OFF ? R.drawable.ic_repeat : queue.repeat() == PlayQueue.REPEAT_ALL ? R.drawable.ic_repeat_on : R.drawable.ic_repeat_one);
        Track now = current();
        if (now != null && !now.opened()) b.addCustomAction(ACTION_HEART, favorite(now) ? "Remove from favorites" : "Add to favorites", favorite(now) ? R.drawable.ic_heart_on : R.drawable.ic_heart);
        if (queue.current() != null) b.setActiveQueueItemId(queue.current().key);
        if (wrong != null) b.setErrorMessage(wrong);
        Bundle x = new Bundle();
        x.putBoolean(ACTION_SHUFFLE, queue.shuffled());
        x.putInt(ACTION_REPEAT, queue.repeat());
        b.setExtras(x);
        session.setPlaybackState(b.build());
        session.setActive(queue.current() != null);
        playingNow = sounding();
        showWidget();
        main.removeCallbacks(widgetTick);
        if (sounding()) main.postDelayed(widgetTick, WIDGET_MS);
        watchEnd();
        tellScreens();
    }

    private PendingIntent openApp() {
        Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
        return i == null ? null : PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent key(int code) { return key(this, code); }

    /** Presses a button of this player, from the notification or the widget. */
    static PendingIntent key(android.content.Context c, int code) {
        Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(c, PlayerService.class)
            .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, code));
        return PendingIntent.getForegroundService(c, code, i, PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action button(int icon, String label, int code) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, key(code)).build();
    }

    private Notification notification() {
        Track t = track(queue.current());
        boolean on = sounding();
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(t == null ? getString(R.string.app_name) : t.title)
            .setContentText(t == null ? null : t.artist)
            .setLargeIcon(art)
            .setContentIntent(openApp())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setShowWhen(false)
            .setOngoing(on)
            .addAction(button(R.drawable.ic_previous, "Previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS))
            .addAction(on ? button(R.drawable.ic_pause, "Pause", KeyEvent.KEYCODE_MEDIA_PAUSE)
                : button(R.drawable.ic_play, "Play", KeyEvent.KEYCODE_MEDIA_PLAY))
            .addAction(button(R.drawable.ic_next, "Next", KeyEvent.KEYCODE_MEDIA_NEXT))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
            .build();
    }

    private void showNotification() {
        getSystemService(NotificationManager.class).notify(NOTE, notification());
    }

    private void goForeground() {
        try {
            startForeground(NOTE, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            inForeground = true;
        } catch (IllegalStateException e) {
            Log.w(TAG, "Android refused background playback", e);
        }
    }

    /** Paused: the controls stay, but can be swiped away. */
    private void leaveForeground() {
        if (!inForeground) return;
        inForeground = false;
        stopForeground(track(queue.current()) == null ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
    }

    private final class Controls extends MediaSession.Callback {
        @Override public void onPlay() { playWhenLoaded(); }
        @Override public void onPause() { pause(false); }
        @Override public void onStop() { stop(); stopSelf(); }
        @Override public void onSkipToNext() { next(); }
        @Override public void onSkipToPrevious() { previous(); }
        @Override public void onSeekTo(long ms) { seek(ms); }
        @Override public void onFastForward() { jump(FORWARD_MS); }
        @Override public void onRewind() { jump(-BACK_MS); }

        @Override public void onSkipToQueueItem(long key) {
            jumpTo(key);
        }

        @Override public void onPlayFromMediaId(final String id, Bundle extras) {
            afterLoad(new Runnable() { @Override public void run() {
                CarMenu.Pick p = menu().pick(id);
                if (p == null) fail("That song is no longer on this phone"); else playAll(Groups.ids(p.songs), p.start, p.start < 0 || queue.shuffled());
            } });
        }

        @Override public void onPlayFromSearch(String words, Bundle extras) { playSpoken(words, extras, null); }

        @Override public void onPlayFromUri(android.net.Uri file, Bundle extras) {
            take(java.util.Collections.singletonList(file), null, new Took() { @Override public void took(boolean playing, String said) { if (!playing && said != null) fail(said); } });
        }

        @Override public void onCustomAction(String action, Bundle extras) {
            if (ACTION_RELOAD.equals(action)) { reload(); return; } // the app, once it may read music
            if (ACTION_SHUFFLE.equals(action)) { toggleShuffle(); return; }
            if (ACTION_REPEAT.equals(action)) queue.setRepeat((queue.repeat() + 1) % 3);
            else if (ACTION_HEART.equals(action)) { Track t = current(); if (t != null && !t.opened()) setFavorite(t, !favorite(t)); return; }
            else return;
            queueChanged();
        }
    }

    // ---------- Browsing from the system and from cars ----------

    @Override public BrowserRoot onGetRoot(String client, int uid, Bundle hints) {
        if (!trusted(this, client, uid)) return null;
        // Android asks for the last song after a restart, to offer it in the media controls.
        if (hints != null && hints.getBoolean(BrowserRoot.EXTRA_RECENT)) {
            if (queue.current() == null && (restored || !prefs().contains("queue"))) return null;
            Bundle x = new Bundle();
            x.putBoolean(BrowserRoot.EXTRA_RECENT, true);
            return new BrowserRoot(ROOT_RECENT, x);
        }
        return new BrowserRoot(ROOT, CarMenu.styles());
    }

    /** Android Auto, and the assistants that are asked for music while driving. Android checks that the name is really theirs. */
    private static final List<String> CARS = java.util.Arrays.asList("com.google.android.projection.gearhead", "com.google.android.googlequicksearchbox",
        "com.google.android.carassistant", "com.google.android.apps.bard");
    /** Android's own Bluetooth: cars without Android Auto look through the songs with it. */
    private static final int BLUETOOTH_UID = 1002;

    /** Only this app, Android itself, cars and their assistants may see which songs are on the phone. */
    static boolean trusted(android.content.Context c, String client, int uid) {
        return uid == Process.myUid() || uid == Process.SYSTEM_UID || uid == BLUETOOTH_UID || client != null && CARS.contains(client)
            || client != null && c.getPackageManager().checkPermission(android.Manifest.permission.MEDIA_CONTENT_CONTROL, client) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onLoadChildren(final String parent, final Result<List<MediaBrowser.MediaItem>> result) {
        result.detach();
        afterLoad(new Runnable() { @Override public void run() {
            sayWhyEmpty();
            List<MediaBrowser.MediaItem> out = new ArrayList<MediaBrowser.MediaItem>();
            if (ROOT_RECENT.equals(parent)) {
                Track t = track(queue.current());
                if (t != null) out.add(new MediaBrowser.MediaItem(describe(t), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            } else {
                out = menu().children(parent);
            }
            result.sendResult(out);
        } });
    }

    /** The car's empty lists alone would not tell. */
    void sayWhyEmpty() {
        if (library == null && problem == null && !Library.allowed(this)) fail(NOT_ALLOWED + ". Open Octave on your phone once you’re parked");
    }

    private CarMenu menu() { return new CarMenu(this, library, store); }

    private static String mediaId(long id) { return CarMenu.id(CarMenu.SONGS, id); }

    private static MediaDescription describe(Track t) {
        return new MediaDescription.Builder().setMediaId(mediaId(t.id)).setTitle(t.title).setSubtitle(t.artist).setDescription(t.album)
            .setIconUri(CoverProvider.uri(t.id)).build();
    }
}
