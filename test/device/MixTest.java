package com.ev.octave;

import android.content.*;
import android.hardware.*;
import android.media.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.robolectric.Shadows.shadowOf;

/** Songs in step, songs like another one, and songs found by their words. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class, PlayerServiceTest.Session.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MixTest {
    final ScreensTest s = new ScreensTest();
    MainActivity a;
    Known known;

    @After public void after() throws Exception { s.after(); LooksTest.as(); }

    /** Fourteen songs: 1 to 6 near 115, 7 at half of it, 8 to 11 at 90, 12 without a beat; 13 and 14 were never listened to. */
    void begin() {
        s.open(true, false);
        a = s.a;
        s.history();
        known = Known.get(a);
        a.player.pause(false);
        double[] tempo = {115, 113, 117, 120, 110, 115.2, 57.5, 90, 90, 91, 92, 100};
        for (int i = 0; i < tempo.length; i++) {
            double[] tone = new double[Feel.BANDS], moves = new double[Feel.BANDS];
            for (int b = 0; b < tone.length; b++) { tone[b] = (i < 7 ? 6 : -6) * Math.cos(b / 5.0); moves[b] = i < 7 ? 3 : 7; }
            Levels.Found f = new Levels.Found(); f.feel = new Feel(tempo[i], i == 11 ? 0.1 : 0.6, 3, tone, moves);
            Learn.get(a).heard(a.player.library().get(i + 1), f);
        }
        Learn.get(a).ask(false);
        s.idle(500);
    }

    PlayerServiceTest.Gapless now() { try { java.lang.reflect.Field f = PlayerService.class.getDeclaredField("player"); f.setAccessible(true); return org.robolectric.shadow.api.Shadow.extract(f.get(a.player)); } catch (Exception e) { throw new AssertionError(e); } }
    List<Long> queue() { List<Long> l = new ArrayList<Long>(); for (PlayQueue.Item i : a.player.queue.items()) l.add(i.trackId); return l; }
    void has(String t) { String all = EverydayTest.all(a.front()); Assert.assertTrue("no \"" + t + "\" in " + all, all.contains(t)); }
    static void click(View v) { while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); }
    /** The words are looked through away from the screen. */
    void sings(boolean any) { for (int i = 0; i < (any ? 40 : 8) && EverydayTest.all(a.front()).contains("IN THE LYRICS") != any; i++) s.idle(200); s.idle(any ? 50 : 400); Assert.assertEquals(any, EverydayTest.all(a.front()).contains("IN THE LYRICS")); }
    View said(View v, String d) {
        if (v.isShown() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith(d)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = said(((ViewGroup) v).getChildAt(i), d); if (x != null) return x; }
        return null;
    }

    @Test public void inStep() throws Exception {
        begin();
        s.tab(1);
        ScreensTest.words(a.screen, StepPage.NAME);
        s.shot("step-in-playlists");
        a.openStep(); s.idle(900);
        has("115"); has("7 songs fit"); has("knows the beat of 12 of your 14 songs");
        s.shot("step");
        a.playAll(s.songs(8), 0, false); s.idle(50);
        Assert.assertEquals("a song of its own keeps its speed", 1f, now().speed, 0);
        a.player.addLast(Collections.singletonList(9L));
        int before = PlayerServiceTest.Gapless.speeds;
        ScreensTest.words(a.front(), "Play").performClick(); s.idle(50);
        Assert.assertTrue(a.player.inStep());
        Assert.assertEquals(7, queue().size());
        Track t = a.player.current();
        float want = (float) Step.speed(known.feel(t), 115);
        Assert.assertEquals(Math.abs(want - 1) < 0.004 ? 1f : want, now().speed, 0.0001);
        Assert.assertTrue("one speed for each song at most", PlayerServiceTest.Gapless.speeds - before <= 1);
        // a little faster: the song goes on, and the others change
        said(a.front(), "One step a minute more").performClick(); said(a.front(), "One step a minute more").performClick();
        s.idle(700);
        Assert.assertEquals(t, a.player.current());
        Assert.assertEquals((float) Step.speed(known.feel(t), 117), now().speed, 0.0001);
        s.shot("step-playing");
        // paused, nothing may start it
        a.player.pause(false);
        said(a.front(), "Brisk").performClick(); s.idle(700);
        Assert.assertFalse(a.player.playing());
        a.player.play(); s.idle(20);
        Assert.assertEquals(Math.abs(want - 1) < 0.004 ? 1f : want, now().speed, 0.0001);
        // each song has its own speed, and a walk doesn't end after the last one
        for (int i = 0; i < 20; i++) {
            a.player.next(); s.idle(20);
            Track n = a.player.current();
            double v = Step.speed(known.feel(n), 115);
            Assert.assertTrue(v > 0);
            Assert.assertEquals(Math.abs(v - 1) < 0.004 ? 1 : v, now().speed, 0.0001);
        }
        Assert.assertEquals("nothing here was added by hand", 0, a.player.queue.waiting());
        // off: untouched, and only the ones that fit as they are
        a.player.setPace(115, false); s.idle(20);
        Assert.assertEquals(1f, now().speed, 0);
        a.player.setPace(115, true);
        a.playAll(s.songs(2, 3), 0, false); s.idle(20);
        Assert.assertFalse(a.player.inStep());
        Assert.assertEquals(1f, now().speed, 0);
    }

    @Test public void noneFit() throws Exception {
        begin();
        a.openStep(); s.idle(600);
        a.player.setPace(140, true);
        a.back(); s.idle(600); a.openStep(); s.idle(600);
        has("140"); has("Songs show up here as soon as");
        s.shot("step-none");
        for (int i = 1; i <= 14; i++) if (i > 12) known.setFeel(a.player.library().get(i), null);
    }

    @Test public void findsThePace() throws Exception {
        begin();
        SensorManager m = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
        ShadowSensorManager sm = shadowOf(m);
        a.openStep(); s.idle(900);
        if (m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) == null) sm.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER));
        ScreensTest.words(a.front(), "Count steps").performClick(); s.idle(100);
        has("Walk, phone in hand or pocket");
        s.shot("step-counting");
        for (int i = 0; i < 50 * 14 && sm.hasListener(listener(sm)); i++) {
            SensorEvent e = SensorEventBuilder.newBuilder().setSensor(m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)).setTimestamp(i * 20000000L).setValues(new float[]{0, 0, (float) (9.8 + 2 * Math.cos(2 * Math.PI * i / 50.0 * 124 / 60))}).build();
            sm.sendSensorEventToListeners(e);
            ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        s.idle(700);
        has("124"); has("COUNT STEPS");
        Assert.assertEquals(124, a.player.pace());
        Assert.assertTrue("the sensor rests again", sm.getListeners().isEmpty());
        View tap = said(a.front(), "Tap along");
        for (int i = 0; i < 9; i++) { tap.performClick(); ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS); }
        s.idle(3000);
        has("100"); Assert.assertEquals(100, a.player.pace());
        // walking away while it counts
        ScreensTest.words(a.front(), "Count steps").performClick(); s.idle(100);
        a.back(); s.idle(900);
        Assert.assertTrue(sm.getListeners().isEmpty());
    }
    private static SensorEventListener listener(ShadowSensorManager m) { return m.getListeners().isEmpty() ? null : m.getListeners().get(0); }

    @Test public void songsLikeThis() throws Exception {
        begin();
        a.playAll(s.songs(1, 8, 9), 0, false); s.idle(50);
        a.player.addLast(Collections.singletonList(10L));
        Menus.song(a, a.player.library().get(1), null, -1);
        s.shot("menu-like-this");
        PlayerServiceTest.Gapless was = now();
        click(ScreensTest.words(a.host, "Play songs like this")); s.idle(600); for (int i = 0; i < 30 && queue().get(1) == 8; i++) s.idle(50);
        Assert.assertSame("the song goes on", was, now());
        List<Long> q = queue();
        Assert.assertEquals(1L, (long) q.get(0));
        Assert.assertEquals("what was added by hand comes first", 10L, (long) q.get(1));
        Assert.assertEquals("each once: " + q, q.size() - 1, new HashSet<Long>(q.subList(1, q.size())).size());
        Assert.assertTrue("those that sound like it are ahead: " + q, q.indexOf(4L) < q.indexOf(11L));
        s.tab(1); // on Home the turning record makes the clock run
        // of another song: that one starts, and the old queue can come back
        a.playLike(a.player.library().get(8)); for (int i = 0; i < 30 && a.player.current().id != 8; i++) s.idle(50); s.idle(300);
        Assert.assertEquals(8L, (long) queue().get(0));
        Assert.assertEquals(8L, a.player.current().id);
        s.shot("like-this-undo");
        ScreensTest.words(a.screen, "Undo").performClick(); s.idle(200);
        Assert.assertEquals(q, queue());
    }

    /** What is left out of Shuffle all doesn't come back by another door, unless it is asked for. */
    @Test public void likeThisLeavesOut() throws Exception {
        begin(); a.playAll(s.songs(1), 0, false); s.idle(300); Track first = a.player.current(), out = null;
        for (Track t : a.player.library().tracks) if (t.albumId != first.albumId && !t.album.equals("Unknown album")) { out = t; break; }
        Groups.Group g = a.player.library().group(Groups.ALBUM, String.valueOf(out.albumId)); Set<Long> gone = new HashSet<Long>(Groups.ids(g.tracks));
        a.player.setApart(g, true);
        try {
            a.playLike(first); for (int i = 0; i < 30 && queue().size() < 2; i++) s.idle(50); Assert.assertTrue(queue().size() > 2); for (long id : queue()) Assert.assertFalse("left out", gone.contains(id));
            for (Track t : a.player.stepSongs()) Assert.assertFalse("nor on a walk", gone.contains(t.id));
            s.tab(1); a.playLike(out); for (int i = 0; i < 30 && a.player.current().id != out.id; i++) s.idle(50); Assert.assertEquals("asked for", out.id, a.player.current().id);
        } finally { a.player.setApart(g, false); }
    }

    @Test public void goesOn() throws Exception {
        begin();
        a.playAll(s.songs(2), 0, false); s.idle(400);
        Assert.assertEquals("off at first", 1, queue().size());
        Menus.settings(a); s.idle(600);
        s.shot("settings-goes-on");
        Sheet.dismissCurrent(); s.idle(600);
        a.player.setGoesOn(true); s.idle(600);
        List<Long> q = queue();
        Assert.assertTrue("company: " + q, q.size() > 5);
        Assert.assertEquals(q.size(), new HashSet<Long>(q).size());
        a.player.cycleRepeat();
        a.playAll(s.songs(3), 0, false); s.idle(600);
        Assert.assertEquals("not while it repeats", 1, queue().size());
    }

    @Test public void theWords() throws Exception {
        begin();
        for (int i = 0; i < 40 && known.sung(" ", 1000).size() < 14; i++) s.idle(50);
        Assert.assertEquals(14, known.sung(" ", 1000).size());
        s.tab(2);
        s.shot("search-empty");
        ((Tabs.SearchPage) a.front()).look("someone they used to"); sings(true);
        has("IN THE LYRICS"); has("“To someone they used to know”"); has("2:");
        Assert.assertFalse(EverydayTest.all(a.front()).contains("Nothing on this phone"));
        s.shot("search-lyrics");
        View row = ScreensTest.words(a.front(), "“To someone they used to know”"); while (!(row instanceof Page.Row)) row = (View) row.getParent();
        Assert.assertNotNull(row); row.performClick(); s.idle(30);
        Assert.assertEquals("two seconds before the line", 154000, a.player.positionMs(), 1500);
        Assert.assertTrue(a.player.playing());
        s.idle(300);
        s.shot("search-lyrics-playing");
        ((Tabs.SearchPage) a.front()).look("harbour lights"); sings(true);
        has("IN THE LYRICS"); has("Harbour Lights");
        s.shot("search-both");
        ((Tabs.SearchPage) a.front()).look("zzqx nothing"); s.idle(400); sings(false);
        has("Nothing on this phone matches"); Assert.assertFalse(EverydayTest.all(a.front()).contains("IN THE LYRICS"));
        ((Tabs.SearchPage) a.front()).look("har"); s.idle(400); sings(false);
        Assert.assertFalse("too short", EverydayTest.all(a.front()).contains("IN THE LYRICS"));
    }

    @Test public void whatIsKnownStays() throws Exception {
        begin();
        for (int i = 0; i < 40 && known.sung(" ", 1000).size() < 14; i++) s.idle(50);
        Track t = a.player.library().get(3);
        a.store.moved(Collections.singletonList(new String[]{t.key, "Music/HQ/New name.mp3", String.valueOf(t.durationMs)}));
        Assert.assertFalse(known.heard(t));
        known.close(); ScreensTest.forget(Known.class);
        Known again = Known.get(a);
        Track moved = new Track(3, t.title, t.artist, t.album, t.albumArtist, t.albumId, t.durationMs, 1, 1, 0, 0, "Music/HQ/", "New name.mp3");
        Assert.assertEquals(117, again.feel(moved).tempo, 0.01);
        Assert.assertEquals(115, again.feel(a.player.library().get(1)).tempo, 0.01);
        Assert.assertEquals(13, again.sung(" ", 1000).size());
    }

    public static class Large extends MixTest { @Before public void letters() { LooksTest.with(1.3f, "large-"); } }
    public static class Largest extends MixTest { @Before public void letters() { LooksTest.with(2f, "largest-"); } }
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    public static class Small extends MixTest { @Before public void letters() { LooksTest.with(1f, "small-"); } }
}
