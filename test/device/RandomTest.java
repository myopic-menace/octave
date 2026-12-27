package com.ev.octave;

import android.content.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;

/**
 * Taps, long presses, scrolls, types, slides, turns the phone, leaves, comes back and loses its connection, all at random, over real
 * files with messy names. After every step the app must still make sense, no music may be lost that wasn't deleted on purpose, every
 * screen it happens to reach must look right, and Back must lead out. More runs: -Dseeds=100-140.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, PlayerServiceTest.Gapless.class, PlayerServiceTest.Session.class, FilesTest.Storage.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RandomTest {
    static final int STEPS = Integer.getInteger("steps", 250);
    static final String[] MESSY = {"01_harbour_lights_(Official_Video)", "AC/DC".replace('/', '_') + " - Tidewater (Remastered 2011) [320kbps]", "  spaces  ", "Ünïcödé Straße", "夜の歌", "أغنية الليل", "emoji 🎧🎶", "a", "Track 01", "...And Then", "feat. nobody (feat. Somebody)", "100% (50/50)".replace('/', '-'),
        "This Is an Extremely Long Name for a Song That Goes On and On Without Ever Seeming to Reach Any Kind of End (Live at the Old Town Hall, 14 June 1998) [Bonus Track]", "UPPER CASE SONG", "dup", "dup", "dup (1)", "kite_string", "Kite String", "O'Neil & Sons", "semi;colon,comma", "#1", "New\u00A0Song"};

    final FilesTest f = new FilesTest(); ScreensTest s; MainActivity a; Random r; boolean deleted; final Map<String, String> music = new TreeMap<String, String>(); final List<String> log = new ArrayList<String>();

    @After public void after() throws Exception { LooksTest.as(); if (s != null) { Looks.FOUND.clear(); s.after(); } }

    void run(long seed) throws Exception {
        r = new Random(seed); f.storage(); s = f.s; boolean broken = r.nextInt(3) == 0;
        float letters = new float[]{1f, 1f, 1.3f, 2f}[r.nextInt(4)]; LooksTest.with(letters, "random-" + seed + "-"); if (r.nextInt(4) == 0) RuntimeEnvironment.setQualifiers("w320dp-h568dp-xhdpi");
        String[] by = {"Ines Vale", "Ines Vale", "ines vale", "Marlow Quay; Juno Park", null, "The Kindly Ones", "夜の楽団"};
        int n = r.nextInt(12) == 0 ? 0 : 60;
        if (n == 0) { for (File x : new File(FilesTest.root, "Music").listFiles()) wipe(x); FilesTest.KNOWN.clear(); }
        for (int i = 0; i < n; i++) { String[] in = {"Music/HQ/Album " + i / 9 + "/", "Music/", "Download/", "Music/HQ/Live/Deep/Er/And/Deeper/", "Music/.odd names/"}; File x = FilesTest.song(in[r.nextInt(5)] + MESSY[i % MESSY.length] + (i >= MESSY.length ? " " + i : "") + ".mp3", r.nextInt(4) == 0 ? null : MESSY[r.nextInt(MESSY.length)], by[r.nextInt(by.length)]); mark(x, i); }
        for (Map.Entry<String, Object[]> e : FilesTest.KNOWN.entrySet()) { File x = new File(e.getKey()); mark(x, (int) (long) (Long) e.getValue()[0] + 1000); Looks.NAMES.add(String.valueOf(e.getValue()[2]).trim().toLowerCase(Locale.ROOT)); Looks.NAMES.add(String.valueOf(e.getValue()[3]).toLowerCase(Locale.ROOT)); }
        for (String m : MESSY) Looks.NAMES.add(m.trim().toLowerCase(Locale.ROOT)); Looks.NAMES.add("album "); Looks.NAMES.add("words "); Looks.NAMES.add("odd names");
        for (File x : files()) { String m = marker(x); if (m != null) music.put(m, x.getPath()); }
        f.begin(FilesTest.KNOWN.size()); a = s.a; f.net(true); FilesTest.allow(r.nextInt(4) != 0);
        if (broken) org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider(new org.robolectric.shadows.ShadowMediaPlayer.MediaInfoProvider() { public org.robolectric.shadows.ShadowMediaPlayer.MediaInfo get(org.robolectric.shadows.util.DataSource d) { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo m = new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(238000, 5); if (d.hashCode() % 4 == 0) m.scheduleErrorAtOffset(5, 1, -1010); return m; } });
        try { for (int i = 0; i < STEPS; i++) { step(i); sound(i); } out(); lost(); }
        catch (Throwable e) { for (String l : log.subList(Math.max(0, log.size() - 14), log.size())) System.out.println("LOG " + seed + "  " + l); throw new AssertionError("seed " + seed + " after " + log.size() + " steps: " + e, e); }
        StringBuilder wrong = new StringBuilder(); for (Map.Entry<String, String> e : Looks.FOUND.entrySet()) wrong.append("\n  - ").append(e.getValue()).append(": ").append(e.getKey()); Looks.FOUND.clear();
        Assert.assertEquals("what looks wrong", "", wrong.toString());
    }
    static void wipe(File x) { if (x.isDirectory()) for (File y : x.listFiles()) wipe(y); x.delete(); }

    /** Sound that can be told apart, and found again after the file got another name, place and tags. */
    static void mark(File x, int i) throws IOException { byte[] b = Files.readAllBytes(x.toPath()); int at = b.length - 417 + 60; byte[] m = String.format(Locale.ROOT, "<<song%05d>>", i).getBytes("UTF-8"); System.arraycopy(m, 0, b, at, m.length); Files.write(x.toPath(), b); }
    static String marker(File x) throws IOException { String t = new String(Files.readAllBytes(x.toPath()), "ISO-8859-1"); int i = t.indexOf("<<song"); return i < 0 ? null : t.substring(i, i + 13); }
    static List<File> files() { List<File> l = new ArrayList<File>(); walk(FilesTest.root, l); return l; }
    static void walk(File d, List<File> l) { for (File x : d.listFiles()) if (x.isDirectory()) walk(x, l); else l.add(x); }
    void lost() throws Exception {
        for (int i = 0; i < 200 && FileJob.now != null; i++) s.idle(20);
        if (deleted) return; Set<String> now = new TreeSet<String>(); for (File x : files()) { String m = marker(x); if (m != null) now.add(m); }
        for (Map.Entry<String, String> e : music.entrySet()) Assert.assertTrue("a song is gone: " + e.getValue(), now.contains(e.getKey()));
    }

    static void gather(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .05f) return;
        if (v.isShown() && v.getWidth() > 0 && v.isEnabled() && (v.isClickable() || v instanceof ListView || v instanceof ScrollView || v instanceof SeekBar)) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), out);
    }
    static String said(View v) { if (v.getContentDescription() != null) return v.getContentDescription().toString(); if (v instanceof TextView) return ((TextView) v).getText().toString(); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { String t = said(((ViewGroup) v).getChildAt(i)); if (!t.isEmpty()) return t; } return ""; }

    /** Only what a finger can reach: the page on top, and the bars where no page lies over them. */
    void top(List<View> out) {
        if (Sheet.current != null) { gather(Sheet.current.panel, out); return; }
        Page p = a.front(); gather(p, out); if (p instanceof WorkPage || p instanceof PlayerPage || p instanceof EqualizerPage) return;
        for (int i = 0; i < a.screen.getChildCount(); i++) if (!(a.screen.getChildAt(i) instanceof FrameLayout)) gather(a.screen.getChildAt(i), out);
    }

    void step(int i) throws Exception {
        int d = r.nextInt(40);
        if (d == 0) { log.add("leave and come back"); a.onStop(); s.idle(r.nextInt(3) * 3000); a.onStart(); s.idle(600); }
        else if (d <= 3) { if (a.front() instanceof HomePage && Sheet.current == null) return; log.add("back"); a.onBackPressed(); }
        else if (d == 4) { int t = r.nextInt(300000); log.add("wait " + t); s.idle(t); }
        else if (d == 5) { boolean on = r.nextBoolean(); log.add("internet " + on); f.net(on); }
        else if (d == 6) { log.add("turn"); boolean wide = r.nextBoolean(); RuntimeEnvironment.setQualifiers(wide ? "+land" : "+port"); a.onConfigurationChanged(a.getResources().getConfiguration()); s.idle(600); if (wide) { RuntimeEnvironment.setQualifiers("+port"); a.onConfigurationChanged(a.getResources().getConfiguration()); s.idle(300); } }
        else if (d == 7 && a.player != null) { int k = new int[]{KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_STOP}[r.nextInt(4)]; log.add("headphone button " + k); a.player.onStartCommand(new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, k)), 0, 1); }
        else if (d == 8) { log.add("the player ends and starts again"); if (a.player != null && a.player.playing()) a.player.pause(false); a.onStop(); s.life.destroy(); s.life = Robolectric.buildService(PlayerService.class).create(); Shadows.shadowOf(s.app).setComponentNameAndServiceForBindService(new ComponentName(s.app, PlayerService.class), s.life.get().onBind(new Intent().setAction(PlayerService.ACTION_LOCAL))); a.onStart(); s.idle(1200); }
        else if (d == 9 && !FilesTest.KNOWN.isEmpty() && FileJob.now == null) { // another app takes a song away or brings one
            String p = new ArrayList<String>(FilesTest.KNOWN.keySet()).get(r.nextInt(FilesTest.KNOWN.size())); File x = new File(p); String m = x.exists() ? marker(x) : null; log.add("gone behind its back: " + p); music.remove(m); x.delete(); FilesTest.KNOWN.remove(p); if (a.player != null) a.player.reload(); }
        else if (d <= 11 && Sheet.current == null) { // a finger across the cover or the small player, sometimes let go of too early
            View c = r.nextBoolean() ? ScreensTest.find(a.front(), Covers.CoverView.class) : ScreensTest.find(a.screen, MainActivity.MiniPlayer.class); if (c == null || !c.isShown()) return;
            int dx = r.nextInt(1400) - 700, dy = r.nextInt(3) == 0 ? r.nextInt(1200) - 300 : 0; log.add("swipe " + dx + " " + dy);
            int[] at = new int[2]; c.getLocationInWindow(at); long now = android.os.SystemClock.uptimeMillis(); float x = at[0] + c.getWidth() / 2f, y = at[1] + c.getHeight() / 2f; int n = 2 + r.nextInt(8);
            for (int k = 0; k <= n; k++) { MotionEvent e = MotionEvent.obtain(now, now + k * 16, k == 0 ? MotionEvent.ACTION_DOWN : k < n ? MotionEvent.ACTION_MOVE : r.nextInt(6) == 0 ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, x + dx * k / (float) n, y + dy * k / (float) n, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); if (r.nextInt(5) == 0) s.idle(16); }
        }
        else {
            List<View> all = new ArrayList<View>(); top(all); if (all.isEmpty()) return;
            View v = all.get(r.nextInt(all.size())); String what = said(v); if (what.length() > 60) what = what.substring(0, 60);
            if (v instanceof Reorder && r.nextInt(3) > 0) { log.add("drag in the queue"); pull(v); }
            else if (v instanceof ListView) { ListView l = (ListView) v; if (l.getCount() > 0) l.setSelection(r.nextInt(l.getCount())); log.add("scroll the list"); }
            else if (v instanceof ScrollView) { v.scrollTo(0, r.nextInt(2000)); log.add("scroll"); }
            else if (v instanceof EditText) { String t = r.nextInt(3) == 0 ? "" : r.nextBoolean() ? MESSY[r.nextInt(MESSY.length)] : "words " + r.nextInt(9); ((EditText) v).setText(t); log.add("type " + t); if (r.nextInt(3) == 0) ((EditText) v).onEditorAction(0); }
            else if (v instanceof SeekBar) { drag(v); log.add("slide " + what); }
            else if (r.nextInt(7) == 0 && v.isLongClickable()) { log.add("hold " + v.getClass().getSimpleName() + " " + what); v.performLongClick(); }
            else { log.add("tap " + v.getClass().getSimpleName() + " " + what); if (what.toLowerCase(Locale.ROOT).contains("delete")) deleted = true; v.performClick(); }
        }
        s.idle(r.nextInt(3) == 0 ? 900 : 10);
        for (Intent x; (x = Shadows.shadowOf(s.app).getNextStartedActivity()) != null; ) log.add("  opens " + x.getAction());
    }
    /** From the handles, up or down, sometimes for long. */
    void pull(View v) {
        int[] at = new int[2]; v.getLocationInWindow(at); float x = at[0] + v.getWidth() - Ui.dp(30), y = at[1] + r.nextFloat() * v.getHeight(), by = (r.nextFloat() - .5f) * 2 * v.getHeight(); int n = 2 + r.nextInt(9), end = r.nextInt(6) == 0 ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
        for (int k = 0; k <= n; k++) { long now = android.os.SystemClock.uptimeMillis(); MotionEvent e = MotionEvent.obtain(now, now, k == 0 ? MotionEvent.ACTION_DOWN : k < n ? MotionEvent.ACTION_MOVE : end, x, y + by * k / n, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); if (r.nextBoolean()) s.idle(r.nextInt(4) == 0 ? 2000 : 16); }
    }
    void drag(View v) {
        int[] at = new int[2]; v.getLocationInWindow(at); long now = android.os.SystemClock.uptimeMillis(); float x = at[0] + r.nextFloat() * v.getWidth(), y = at[1] + v.getHeight() / 2f;
        for (int k = 0; k < 4; k++) { MotionEvent e = MotionEvent.obtain(now, now + k * 20, k == 0 ? MotionEvent.ACTION_DOWN : k == 3 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x + k * 40, y, 0); a.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); }
    }

    void sound(int i) throws Exception {
        Assert.assertNotNull("a page", a.front()); if (Sheet.current != null) Assert.assertSame("the sheet belongs to this screen", a, Sheet.current.panel.getContext());
        PlayerService p = a.player; Assert.assertNotNull("the player", p);
        PlayQueue q = p.queue; if (q.size() > 0) Assert.assertTrue("place in the queue " + q.position() + " of " + q.size(), q.position() >= 0 && q.position() < q.size());
        if (p.playing()) { Assert.assertNotNull("something plays, but what", p.current()); Assert.assertTrue("time " + p.positionMs() + " of " + p.lengthMs(), p.positionMs() >= 0 && p.positionMs() <= p.lengthMs() + 1500); }
        if (i % 9 == 4) { s.shot("" + i); File x = new File(ScreensTest.OUT + "/" + LooksTest.kind + i + ".png"); if (!Looks.FOUND.containsValue(LooksTest.kind + i)) x.delete(); }
        if (i % 50 == 49) lost();
    }
    void out() { for (int i = 0; i < 30 && !(a.front() instanceof HomePage && Sheet.current == null); i++) { a.onBackPressed(); s.idle(900); } Assert.assertTrue("Back leads home", a.front() instanceof HomePage && Sheet.current == null); }

    static long[] seeds() { String[] p = System.getProperty("seeds", "").split("-"); return p.length == 2 ? new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])} : new long[]{1, 0}; }
    @Test public void one() throws Exception { run(1); }
    @Test public void two() throws Exception { run(2); }
    @Test public void three() throws Exception { run(3); }
    /** Many, one after the other, and all that went wrong at the end. */
    @Test public void many() throws Exception {
        long[] w = seeds(); StringBuilder bad = new StringBuilder();
        for (long k = w[0]; k <= w[1]; k++) { RandomTest t = new RandomTest(); try { t.run(k); } catch (Throwable e) { StringWriter o = new StringWriter(); e.printStackTrace(new PrintWriter(o)); System.out.println("BAD " + k + " " + o); bad.append("\n").append(k).append(": ").append(e.getMessage()); } finally { try { t.after(); } catch (Throwable e) { bad.append("\n").append(k).append(" at the end: ").append(e); } } }
        Assert.assertEquals("", bad.toString());
    }
}
