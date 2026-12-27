package com.ev.octave;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.ArrayList;
import java.util.List;

/** The one window: three tabs, pages opened from them, a small player above the bottom bar and the full player over everything. */
public class MainActivity extends Activity implements PlayerService.Listener, Ui.Floor {
    private static final int ASK_MUSIC = 1, ASK_NOTES = 2, ASK_HEADPHONES = 3, ASK_QUALITY = 4, LINK = 5;

    PlayerService player;
    Store store;
    Headphones phones;
    /** What the headphones sheet shows; it may be closed already. */
    HeadphoneCard headphoneCard;
    /** The output {@link #phones} was last opened for. */
    private String heardOn;
    /** host holds the screen and the sheets above it; screen is what a sheet blurs. */
    FrameLayout host, screen;
    private FrameLayout tabHolder, pageHolder, playerHolder;
    private final Page[] tabs = new Page[3];
    private final List<Page> pages = new ArrayList<Page>();
    private PlayerPage full;
    /** The equalizer: above everything, so that closing it goes back to wherever it was opened. */
    private EqualizerPage tuning;
    /** The full player shows the words in place of the record. */
    boolean lyrics;
    private NavBar nav;
    private MiniPlayer mini;
    /** In the place of the small player: several songs that are being picked, and what was just done. */
    Picks picks;
    Picks.Note note;
    /** Tidying up, above everything as the equalizer is. */
    private WorkPage tidy;
    /** What waits for Android's switch for files. */
    private Runnable withFiles;
    private int tab = -1, top, bottom;
    private boolean bound, visible;
    /** The player this window last talked to. */
    private java.lang.ref.WeakReference<PlayerService> served;
    private Library coversFrom;
    /** The screens have been filled from the songs at least once. */
    private boolean filled;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Object backHandler;

    private final Runnable ticker = new Runnable() { @Override public void run() {
        main.removeCallbacks(this);
        if (!visible || player == null || !player.playing()) return;
        front().tick();
        if (mini.getVisibility() == View.VISIBLE) mini.tick();
        main.postDelayed(this, 500);
    } };

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            player = ((PlayerService.Local) b).service();
            // A paused player goes away with the screen. What an open sheet does would still go to that one, and play next to the new one.
            if (served != null && served.get() != player && Sheet.current != null && Sheet.current.act == MainActivity.this) Sheet.current.dismissNow();
            served = new java.lang.ref.WeakReference<PlayerService>(player);
            player.listen(MainActivity.this);
            connectHeadphones(false);
            if (player.loaded() && player.library() == null && Library.allowed(MainActivity.this)) player.reload(); // allowed while this player was already running
            refresh();
            serve();
        }
        @Override public void onServiceDisconnected(ComponentName n) { player = null; }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Look.load(this);
        Ui.edgeToEdge(this);
        store = Store.get(this);
        phones = new Headphones(this, new Headphones.Listener() { @Override public void headphonesChanged() { MainActivity.this.headphonesChanged(); } });
        host = new FrameLayout(this);
        screen = new FrameLayout(this);
        host.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        tabHolder = new FrameLayout(this);
        pageHolder = new FrameLayout(this);
        playerHolder = new FrameLayout(this);
        screen.addView(tabHolder, new FrameLayout.LayoutParams(-1, -1));
        screen.addView(pageHolder, new FrameLayout.LayoutParams(-1, -1));
        mini = new MiniPlayer(this);
        mini.setVisibility(View.GONE);
        screen.addView(mini, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        picks = new Picks(this);
        note = new Picks.Note(this);
        for (View v : new View[]{picks, note}) { v.setVisibility(View.GONE); screen.addView(v, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)); }
        nav = new NavBar(this, new NavBar.Pick() { @Override public void tab(int i) { pickTab(i); } });
        screen.addView(nav, new FrameLayout.LayoutParams(-1, Ui.dp(66), Gravity.BOTTOM));
        screen.addView(playerHolder, new FrameLayout.LayoutParams(-1, -1));
        setContentView(host);
        screen.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                android.graphics.Insets b = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                boolean typing = in.isVisible(WindowInsets.Type.ime());
                screen.setPadding(b.left, 0, b.right, 0);
                nav.setVisibility(typing ? View.GONE : View.VISIBLE);
                top = b.top;
                bottom = typing ? in.getInsets(WindowInsets.Type.ime()).bottom : b.bottom;
                place();
                return in;
            }
        });
        int start = saved == null ? 0 : saved.getInt("tab", 0);
        showTab(start);
        place();
        // Opened again from the recent apps, Android hands over what it was first opened with. The page that asked for was seen then.
        if (getIntent() != null && (saved != null || (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0)) getIntent().removeExtra(Steady.PAGE);
        if (saved == null) handed(getIntent());
        // a file from another app plays without it, so then the question can wait
        if (!Library.allowed(this) && !prefs().getBoolean("asked", false) && files == null) askForMusic();
    }

    // ---------- From other apps ----------

    /** Held on the icon: res/xml/shortcuts.xml. */
    private static final String SHORTCUT = "com.ev.octave.open.";
    private static final String SEARCH_FOR = "com.google.android.gms.actions.SEARCH_ACTION";
    /** What another app asked for, until there is a player: files to play, or something to play or show by its name. */
    private List<Uri> files;
    private Intent asked;

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        openAsked();
        handed(i);
        if (player != null) serve();
    }

    private void handed(Intent i) {
        if (i == null || i.getAction() == null || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return; // played before
        String what = i.getAction();
        List<Uri> all = new ArrayList<Uri>();
        try {
            if (Intent.ACTION_VIEW.equals(what) && i.getData() != null) all.add(i.getData());
            else if (Intent.ACTION_SEND.equals(what)) { Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM); if (u != null) all.add(u); }
            else if (Intent.ACTION_SEND_MULTIPLE.equals(what)) { List<Uri> l = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (l != null) all.addAll(l); }
            else if (!what.startsWith(SHORTCUT) && !MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.equals(what) && !MediaStore.INTENT_ACTION_MEDIA_SEARCH.equals(what) && !SEARCH_FOR.equals(what)) return;
        } catch (RuntimeException e) { android.util.Log.w("Octave", "Another app sent something unreadable", e); return; }
        files = all.isEmpty() ? null : all;
        asked = i;
    }

    private void serve() {
        final Intent i = asked;
        final List<Uri> all = files;
        asked = null;
        files = null;
        if (i == null || player == null) return;
        if (i.getAction().startsWith(SHORTCUT)) { shortcut(i.getAction().substring(SHORTCUT.length())); return; }
        String words = i.getStringExtra(android.app.SearchManager.QUERY);
        if (all != null) {
            final boolean[] over = {false};
            main.postDelayed(new Runnable() { @Override public void run() { if (!over[0] && visible) Ui.toast(MainActivity.this, "Opening the music"); } }, 700);
            player.take(all, i.getType(), new PlayerService.Took() { @Override public void took(boolean playing, String said) { over[0] = true; MainActivity.this.took(playing, said); } });
        } else if (MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.equals(i.getAction())) {
            player.playSpoken(words, i.getExtras(), new PlayerService.Took() { @Override public void took(boolean playing, String said) { MainActivity.this.took(playing, said); } });
        } else if (MediaStore.INTENT_ACTION_MEDIA_SEARCH.equals(i.getAction()) || SEARCH_FOR.equals(i.getAction())) {
            if (toSearch()) ((Tabs.SearchPage) tabs[2]).look(CarMenu.words(words, i.getExtras()));
        } else Ui.toast(this, "There is no file in that");
    }

    /** False while files are being worked on. */
    private boolean toSearch() {
        if (Sheet.current != null) Sheet.dismissCurrent();
        if (tidy != null) return false;
        if (tuning != null) { playerHolder.removeView(tuning); tuning = null; player.setTuning(false); }
        closePlayer();
        if (tab != 2 || !pages.isEmpty()) pickTab(2);
        return true;
    }

    private void shortcut(final String what) {
        if (what.equals("search")) { if (toSearch()) ((Tabs.SearchPage) tabs[2]).type(); return; }
        player.whenRead(new Runnable() { @Override public void run() {
            if (player == null || isDestroyed()) return;
            List<Track> songs = what.equals("favorites") ? songsOf(0) : player.library() == null ? new ArrayList<Track>() : store.apart.mix(player.library(), player.library().tracks);
            if (songs.isEmpty()) took(false, what.equals("favorites") && player.library() != null ? "Nothing in Favorites yet" : "No songs found on this phone");
            else { playAll(songs, -1, true); took(true, null); }
        } });
    }

    private void took(boolean playing, String said) {
        if (isDestroyed()) return;
        if (said != null) Ui.toast(this, said);
        if (!playing && visible && !Library.allowed(this) && !prefs().getBoolean("asked", false)) askForMusic(); // a playlist needs it
        if (!playing || !visible) return;
        if (Sheet.current != null) Sheet.dismissCurrent();
        askForNotifications();
        if (tidy == null && tuning == null) openPlayer();
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putInt("tab", tab); }

    /** A tap on the note of a search opens its page. */
    private void openAsked() {
        String p = getIntent() == null ? null : getIntent().getStringExtra(Steady.PAGE);
        if (p == null || player == null || player.library() == null) return;
        getIntent().removeExtra(Steady.PAGE);
        if (Sheet.current != null) Sheet.dismissCurrent();
        if (tidy != null && !(tidy instanceof OptimizePage)) closeTidy();
        openOptimize();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = Steady.seen = true;
        bound = bindService(new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_LOCAL), link, BIND_AUTO_CREATE);
        if (player != null) player.listen(this);
        refresh();
    }

    @Override protected void onStop() {
        visible = Steady.seen = false;
        main.removeCallbacks(ticker);
        phones.rest();
        if (player != null) { player.unlisten(this); player.setTuning(false); }
        if (bound) unbindService(link);
        bound = false;
        player = null;
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (Sheet.current != null && Sheet.current.act == this) Sheet.current.dismissNow();
        super.onDestroy();
    }

    SharedPreferences prefs() { return getSharedPreferences("app", MODE_PRIVATE); }

    // ---------- Layout ----------

    @Override public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); place(); }

    /** The bar above the bottom one; null when there is none. */
    private View low() { return picks.on() ? picks : note.on() ? note : miniShown() ? mini : null; }

    /** While the player is being reached again it stays as it was, or the end of a list would jump. */
    private boolean miniShown() { return filled && (player == null || !player.loaded()) ? mini.getVisibility() == View.VISIBLE : player != null && player.current() != null && !(tab == 0 && pages.isEmpty()); }

    /** How high the bars at the bottom reach. */
    private int room;
    /** A short message stands above the bars, or above the button of a page that covers them. */
    @Override public int floor() {
        Page p = front();
        return p instanceof WorkPage ? (((WorkPage) p).go.isShown() ? bottom + Ui.dp(20 + 54) : 0) : p == full || p == tuning ? 0 : room;
    }

    /** Puts the bars at the bottom and tells every page how much room they take. */
    private void place() {
        boolean typing = nav.getVisibility() != View.VISIBLE;
        int side = Ui.dp(20), wide = getResources().getDisplayMetrics().widthPixels - 2 * side, most = Ui.dp(520);
        boolean beside = !typing && wide >= Ui.dp(720); // sideways the two bars share one row, to leave room for the page
        int half = (wide - Ui.dp(12)) / 2;
        if (!beside && wide > most) side += (wide - most) / 2;
        FrameLayout.LayoutParams n = (FrameLayout.LayoutParams) nav.getLayoutParams();
        n.leftMargin = beside ? side + half + Ui.dp(12) : side;
        n.rightMargin = side;
        n.bottomMargin = Math.max(bottom, Ui.dp(14));
        nav.setLayoutParams(n);
        int above = typing ? bottom + Ui.dp(10) : n.bottomMargin + (beside ? 0 : Ui.dp(66 + 12));
        FrameLayout.LayoutParams m = (FrameLayout.LayoutParams) mini.getLayoutParams();
        m.leftMargin = side;
        m.rightMargin = beside ? side + half + Ui.dp(12) : side;
        m.bottomMargin = above;
        mini.setLayoutParams(m);
        picks.setLayoutParams(new FrameLayout.LayoutParams(m));
        note.setLayoutParams(new FrameLayout.LayoutParams(m));
        View low = low();
        if (low != null) low.measure(View.MeasureSpec.makeMeasureSpec(wide > 0 ? (beside ? half : Math.min(wide, most)) : Ui.dp(320), View.MeasureSpec.EXACTLY), 0);
        room = low != null ? above + low.getMeasuredHeight() : typing ? bottom : n.bottomMargin + Ui.dp(66);
        for (Page p : tabs) if (p != null) p.room(top, p == tabs[0] && low != note ? (typing ? bottom : n.bottomMargin + Ui.dp(78)) : room);
        for (Page p : pages) p.room(top, room);
        if (full != null) full.room(top, bottom);
        if (tuning != null) tuning.room(top, bottom);
        if (tidy != null) tidy.room(top, bottom);
        Ui.clearToast(this);
    }

    /** The look changed in Settings: everything that shows the playing cover or its colors takes it at once. */
    void restyle() {
        for (Page p : tabs) restyle(p);
        restyle(full);
        restyle(mini);
        if (player != null) player.redrawWidget();
    }

    private static void restyle(View v) {
        if (v instanceof Covers.CoverView) ((Covers.CoverView) v).restyle();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) restyle(((ViewGroup) v).getChildAt(i));
    }

    /** The screen on top. */
    Page front() { return tidy != null ? tidy : tuning != null ? tuning : full != null ? full : pages.isEmpty() ? tabs[tab] : pages.get(pages.size() - 1); }

    private void pickTab(int i) {
        if (!pages.isEmpty()) {
            closePages();
            if (i == tab) { afterMove(); return; }
        } else if (i == tab) { tabs[i].toTop(); return; }
        showTab(i);
    }

    private void showTab(int i) {
        if (i != tab && tab >= 0) hideKeyboard(host);
        tab = i;
        if (tabs[i] == null) {
            tabs[i] = i == 0 ? new HomePage(this) : i == 1 ? new Tabs.LibraryPage(this) : new Tabs.SearchPage(this);
            tabHolder.addView(tabs[i], new FrameLayout.LayoutParams(-1, -1));
        }
        for (Page p : tabs) if (p != null) p.setVisibility(p == tabs[i] ? View.VISIBLE : View.GONE);
        nav.choose(i);
        afterMove();
        if (i == 0) { List<View> v = ((HomePage) tabs[0]).blocks(); for (int k = 0; k < v.size(); k++) riseGlass(v.get(k), k); }
        else Ui.rise(tabs[i].getChildAt(0), 0);
    }

    /** Frosted cards only travel: fading them would let the art through twice. */
    private static void riseGlass(View v, int i) {
        if (!Fx.motion()) return;
        v.setTranslationY(Ui.dp(Ui.RISE_DP));
        v.animate().translationY(0).setStartDelay((long) Ui.STAGGER * Math.min(i, Ui.MAX_STAGGER_STEPS)).setDuration(Ui.RISE).setInterpolator(Ui.floaty()).start();
    }

    private void afterMove() { picks.clear(); refresh(); updateBack(); }

    /** Songs were picked, or a note came or went. */
    void picked() { refresh(); updateBack(); }

    void open(Groups.Group g) { push(new Detail(this, g)); }
    void open(Store.Playlist p) { push(new Detail(this, p)); }
    void openAuto(int which) { push(new Detail(this, which)); }
    void openStep() { push(new StepPage(this)); }

    void openGroup(int kind, Track t) {
        Library l = player == null ? null : player.library();
        Groups.Group g = l == null ? null : l.group(kind, Groups.idOf(kind, t));
        if (g != null) { closePlayer(); open(g); }
    }

    private void push(Page p) {
        hideKeyboard(host);
        pages.add(p);
        pageHolder.addView(p, new FrameLayout.LayoutParams(-1, -1));
        afterMove();
        if (Fx.motion()) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setDuration(Ui.SLIDE / 2).setInterpolator(Ui.floaty()).start();
            Ui.rise(p.getChildAt(0), 0);
        }
    }

    void drop(Page p) { if (pages.remove(p)) { pageHolder.removeView(p); afterMove(); } }
    void dropPlaylist(Store.Playlist p) { for (Page x : new ArrayList<Page>(pages)) if (x instanceof Detail && ((Detail) x).shows(p)) drop(x); }
    private void closePages() { pages.clear(); pageHolder.removeAllViews(); }

    void openEqualizer() {
        if (tuning != null || player == null) return;
        hideKeyboard(host);
        tuning = new EqualizerPage(this);
        playerHolder.addView(tuning, new FrameLayout.LayoutParams(-1, -1));
        afterMove();
        if (!Fx.motion()) return;
        tuning.setAlpha(0f);
        tuning.animate().alpha(1f).setDuration(Ui.SLIDE / 2).setInterpolator(Ui.floaty()).start();
        Ui.rise(tuning.getChildAt(0), 0);
    }

    // ---------- Changing files ----------

    void openOptimize() { Steady.read(this); if (tidy == null) work(new OptimizePage(this)); }
    /** Choosing what Shuffle all leaves out. */
    void openApart(int kind) { if (tidy == null) work(new ApartPage(this, kind)); }
    /** The last part of Optimize library, in its place. */
    void showCopies() { closeTidy(); work(new CopiesPage(this)); }

    private void work(WorkPage p) {
        hideKeyboard(host);
        note.hide();
        tidy = p;
        playerHolder.addView(tidy, new FrameLayout.LayoutParams(-1, -1));
        afterMove();
        if (!Fx.motion()) return;
        tidy.setAlpha(0f);
        tidy.animate().alpha(1f).setDuration(Ui.SLIDE / 2).setInterpolator(Ui.floaty()).start();
    }

    private void closeTidy() {
        if (tidy == null) return;
        playerHolder.removeView(tidy);
        tidy = null;
        afterMove();
    }

    /** Runs it once Octave may change files. Android has one switch for that, on a page of its own. */
    void withFiles(Runnable r) {
        if (FileJob.allowed()) { r.run(); return; }
        withFiles = r;
        Sheet.confirm(this, host, screen, "Let Octave change files?", "Android needs your OK once. On the next page, turn on the switch for Octave, then come back.", "Continue", false, new Runnable() { @Override public void run() {
            Uri me = Uri.fromParts("package", getPackageName(), null);
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, me)); }
            catch (android.content.ActivityNotFoundException e) { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
        } }, null, new Runnable() { @Override public void run() { withFiles = null; } });
    }

    private boolean started(boolean ok) { if (!ok) Ui.toast(this, "Octave is still changing other files"); return ok; }

    void delete(final List<Track> songs) {
        if (songs.isEmpty()) return;
        withFiles(new Runnable() { @Override public void run() {
            final boolean one = songs.size() == 1;
            Sheet.confirm(MainActivity.this, host, screen, one ? "Delete “" + songs.get(0).title + "”?" : "Delete " + songs.size() + " songs?",
                (one ? "The file is" : "The files are") + " gone for good. This can’t be undone.", "Delete", true, new Runnable() { @Override public void run() {
                    if (started(FileJob.delete(MainActivity.this, songs, new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
                        if (isDestroyed()) return;
                        Ui.toast(MainActivity.this, changed == 0 ? "Could not delete " + (one ? "it" : "them") : (changed == 1 && failed == 0 ? "Deleted" : "Deleted " + Groups.count(changed, "song")) + (failed > 0 ? ", " + failed + " could not be" : ""));
                        refresh();
                    } }))) picks.end();
                } }, null, null);
        } });
    }

    /** no: what was turned down; more: there may be copies to look at afterwards. */
    boolean optimize(List<FileJob.Item> all, List<Checked.Mark> no, final boolean more) {
        final Optimize from = Optimize.now;
        final FileJob.Done end = changed("song", "changed");
        return started(FileJob.optimize(this, all, no, new FileJob.Done() { @Override public void done(int n, int failed, int untitled) {
            if (from != null && n > 0) from.forget();
            if (!more || n == 0 || !(tidy instanceof OptimizePage)) { end.done(n, failed, untitled); return; }
            if (isDestroyed()) return;
            ((OptimizePage) tidy).saved(Groups.count(n, "song") + " changed" + failures(failed, untitled));
        } }));
    }

    void deleteCopies(int n, CharSequence files, Runnable then) { Sheet.confirm(this, host, screen, n == 1 ? "Delete this copy?" : "Delete " + n + " copies?", files, "Delete", true, then, null, null); }

    boolean copies(List<FileJob.Twin> all) {
        return started(FileJob.copies(this, all, new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
            if (isDestroyed()) return;
            Ui.toast(MainActivity.this, changed == 0 ? "Could not delete the copies" : changed + (changed == 1 ? " copy" : " copies") + " deleted" + (failed > 0 ? ", " + failed + " could not be" : ""));
            closeTidy();
            refresh();
        } }));
    }

    private static String failures(int failed, int untitled) { return (failed > 0 ? ", " + failed + " could not be" : "") + (untitled > 0 ? ". " + untitled + " kept " + (untitled == 1 ? "its" : "their") + " old title inside" : ""); }

    /** Closes the page and says how it went, with Undo. */
    private FileJob.Done changed(final String thing, final String how) {
        return new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
            if (isDestroyed()) return;
            closeTidy();
            String s = (thing == null ? String.valueOf(changed) : Groups.count(changed, thing)) + " " + how + failures(failed, untitled);
            if (changed == 0) Ui.toast(MainActivity.this, "Could not change the files");
            else note.show(s, new Runnable() { @Override public void run() { undoTidy(); } });
        } };
    }

    void undoTidy() {
        withFiles(new Runnable() { @Override public void run() {
            started(FileJob.undo(MainActivity.this, new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
                if (isDestroyed()) return;
                Ui.toast(MainActivity.this, Groups.count(changed, "song") + (changed == 1 ? " is" : " are") + " back to how " + (changed == 1 ? "it was" : "they were") + (failed > 0 ? ", " + failed + " could not be" : ""));
                refresh();
            } }));
        } });
    }

    private void closeEqualizer() {
        if (tuning.back()) return;
        playerHolder.removeView(tuning);
        tuning = null;
        if (player != null) player.setTuning(false);
        afterMove();
    }

    void openPlayer() {
        if (full != null || player == null) return;
        if (player.stoppedAt() != null) { // tapped while the songs are still being read
            final PlayerService p = player;
            p.whenRead(new Runnable() { @Override public void run() { if (player == p && visible && p.stoppedAt() == null && tidy == null && tuning == null && Sheet.current == null) openPlayer(); } });
            return;
        }
        if (player.current() == null) return;
        hideKeyboard(host);
        full = new PlayerPage(this);
        playerHolder.addView(full, new FrameLayout.LayoutParams(-1, -1));
        afterMove();
        if (Fx.motion()) {
            full.setTranslationY(screen.getHeight());
            full.animate().translationY(0).setDuration(Ui.SLIDE).setInterpolator(Ui.floaty()).start();
        }
    }

    /** The button. At the end of the queue it says why nothing happens. */
    void next() {
        if (player == null) return;
        if (player.current() != null && player.queue.peekNext(false) == null) Ui.toast(this, "This is the last song in the queue"); else player.next();
    }

    void closePlayer() {
        if (full == null) return;
        final View gone = full;
        full = null;
        updateBack();
        refresh();
        if (!Fx.motion()) { playerHolder.removeView(gone); return; }
        gone.animate().translationY(screen.getHeight()).setDuration(Ui.SLIDE).setInterpolator(Ui.floaty())
            .withEndAction(new Runnable() { @Override public void run() { playerHolder.removeView(gone); } }).start();
    }

    // ---------- Back ----------

    private boolean somethingOpen() { return tidy != null || picks.on() || tuning != null || full != null || !pages.isEmpty() || tab != 0; }

    void back() {
        if (tidy != null) closeTidy();
        else if (picks.on()) picks.end();
        else if (tuning != null) closeEqualizer();
        else if (full != null) closePlayer();
        else if (!pages.isEmpty()) drop(pages.get(pages.size() - 1));
        else if (tab != 0) showTab(0);
    }

    /** Android 13 and later ask beforehand, so that going back to the home screen can be previewed. */
    private void updateBack() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (somethingOpen() && backHandler == null) {
            OnBackInvokedCallback cb = new OnBackInvokedCallback() { @Override public void onBackInvoked() { back(); } };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            backHandler = cb;
        } else if (!somethingOpen() && backHandler != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) backHandler);
            backHandler = null;
        }
    }

    @Override public void onBackPressed() {
        if (Sheet.current != null) Sheet.current.requestClose();
        else if (somethingOpen()) back();
        else super.onBackPressed();
    }

    // ---------- What the pages ask for ----------

    @Override public void playerChanged() {
        if (visible && player != null && !java.util.Objects.equals(heardOn, player.pair())) connectHeadphones(false);
        bringSound();
        refresh();
    }

    // ---------- Headphones ----------

    void connectHeadphones(boolean again) {
        if (player == null) return;
        heardOn = player.pair();
        phones.open(player.output(), again);
    }

    /** The small button on Home. Android's question comes first, once; after that it opens the sheet. */
    void openHeadphones() {
        if (phones.state() != Headphones.ASK) { connectHeadphones(true); if (phones.name() != null) Menus.headphones(this); return; }
        if (prefs().getBoolean("askedHeadphones", false) && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) { openAndroidSettings(); return; }
        prefs().edit().putBoolean("askedHeadphones", true).apply();
        requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, ASK_HEADPHONES);
    }

    /** Android wants two things first, once: its Bluetooth permission, and for each pair a yes to linking it with Octave. */
    void fullQuality(boolean on) {
        final Quality q = player == null ? null : player.quality;
        if (q == null || q.name() == null) return;
        if (!on) { q.set(false, null); return; }
        if (!Headphones.allowed(this)) {
            Sheet.dismissCurrent();
            if (prefs().getBoolean("askedHeadphones", false) && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) { openAndroidSettings(); return; }
            prefs().edit().putBoolean("askedHeadphones", true).apply();
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, ASK_QUALITY);
            return;
        }
        link(q, 5);
    }

    private void link(final Quality q, final int tries) {
        android.bluetooth.BluetoothDevice d = q.device();
        if (d == null) { // Android's Bluetooth service answers a moment after the first question
            if (tries > 1) main.postDelayed(new Runnable() { @Override public void run() { if (visible) link(q, tries - 1); } }, 400);
            else { Sheet.dismissCurrent(); Ui.toast(this, "Android didn’t answer about " + q.name()); }
            return;
        }
        if (q.linked(d)) { getFull(q); return; }
        Sheet.dismissCurrent();
        android.companion.AssociationRequest r = new android.companion.AssociationRequest.Builder().setSingleDevice(true)
            .addDeviceFilter(new android.companion.BluetoothDeviceFilter.Builder().setAddress(d.getAddress()).build()).build();
        try {
            getSystemService(android.companion.CompanionDeviceManager.class).associate(r, getMainExecutor(), new android.companion.CompanionDeviceManager.Callback() {
                @Override public void onAssociationPending(android.content.IntentSender ask) {
                    try { startIntentSenderForResult(ask, LINK, null, 0, 0, 0); }
                    catch (android.content.IntentSender.SendIntentException e) { noQuality(); }
                }
                @Override public void onAssociationCreated(android.companion.AssociationInfo i) { getFull(q); }
                @Override public void onFailure(CharSequence why) { noQuality(); }
            });
        } catch (RuntimeException e) { android.util.Log.w("Octave", "Could not link", e); noQuality(); }
    }

    private void getFull(final Quality q) {
        final String who = q.name();
        q.set(true, new Quality.Done() { @Override public void done(String said) {
            if (!isDestroyed()) Ui.toast(MainActivity.this, said == null ? "Android kept its own sound quality for " + who : who + " gets " + said);
        } });
    }

    private void noQuality() { Sheet.dismissCurrent(); Ui.toast(this, "Full quality needs your OK to link the headphones"); }

    /** Brings the sound of the equalizer into headphones that are to keep it, and takes it out again. Safe to call at any time: it says only what is new. */
    void bringSound() {
        Headset h = phones.headset();
        if (player == null || h == null || !("bluetooth " + phones.name()).equals(player.pair())) return;
        int[] inside, told;
        synchronized (h) { if (!h.keeps) return; inside = h.inside; told = h.told; }
        if (inside != null) player.heardInside(inside);
        if (!player.keeps() && player.inside() == null) return;
        int[] want = player.toKeep();
        if (!java.util.Arrays.equals(want, told != null ? told : inside)) phones.setSound(want);
    }

    /** Whether the headphones that are playing can keep a sound, or do so already. */
    boolean canKeep() {
        if (player == null) return false;
        if (player.keeps()) return true;
        Headset h = phones.headset();
        if (h == null || !("bluetooth " + phones.name()).equals(player.pair())) return false;
        synchronized (h) { return h.keeps; }
    }

    void keepSound(boolean on) {
        if (player == null) return;
        Headset h = phones.headset();
        int[] now = null;
        if (h != null) synchronized (h) { now = h.inside; }
        if (on && !player.toneOn()) player.setTone(player.tone(), player.strength(), true); // it is the equalizer's sound that they keep
        player.setKeeps(on, now);
        bringSound();
        headphonesChanged();
    }

    /** One line about it for the screen. */
    String keptSays() {
        if (player == null) return "";
        Headset h = phones.headset();
        int[] now = player.inside();
        if (h != null) synchronized (h) { if (h.inside != null) now = h.inside; }
        if (!player.keeps()) return now != null && !Tone.flat(now) && player.inside() == null ? "Replaces the sound they have from another app" : "The same sound in every app";
        if (!player.toneOn()) return "The equalizer is off";
        if (now == null || !java.util.Arrays.equals(now, player.toKeep())) return h != null ? "On its way to them" : phones.state() == Headphones.CONNECTING ? "Connecting…" : "They get it when Octave reaches them";
        return Tone.fits(Tone.strong(player.tone(), player.strength())) ? "On in every app" : "On in every app, softer to fit";
    }

    void headphonesChanged() {
        bringSound();
        if (tuning != null) tuning.headphones();
        if (tabs[0] != null) ((HomePage) tabs[0]).headphones();
        if (headphoneCard == null) return;
        if (Sheet.current == null || Sheet.current.content != headphoneCard) headphoneCard = null;
        else if (phones.name() == null) { headphoneCard = null; Sheet.dismissCurrent(); } // taken off
        else headphoneCard.refresh();
    }

    void refresh() {
        if (tab < 0) return;
        // Coming back, it takes a moment to reach the player again. Until then everything stays as it was:
        // an album or the full player would find no songs and close.
        if (player != null && player.loaded()) filled = true;
        else if (filled) { place(); return; }
        Library l = player == null ? null : player.library();
        if (l != null) openAsked();
        if (l != null && l != coversFrom) { if (coversFrom != null) Covers.forget(); coversFrom = l; }
        if (picks.on()) picks.refresh();
        View low = low();
        for (View v : new View[]{mini, picks, note}) if ((v == low) != (v.getVisibility() == View.VISIBLE)) v.setVisibility(v == low ? View.VISIBLE : View.GONE);
        place();
        if (low == mini) mini.refresh();
        if (pages.isEmpty()) tabs[tab].refresh(); else pages.get(pages.size() - 1).refresh();
        if (!pages.isEmpty() && tabs[0] != null) ((HomePage) tabs[0]).covered();
        if (full != null) full.refresh();
        if (tuning != null) tuning.refresh();
        if (tidy != null) tidy.refresh();
        for (Page p : tabs) if (p != null) p.covered(p != front());
        for (Page p : pages) p.covered(p != front());
        int bars = full != null || tuning != null || tidy != null ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO;
        for (View v : new View[]{nav, mini, picks, note}) v.setImportantForAccessibility(bars);
        long on = player == null ? 0 : player.goneOn();
        if (on > 0 && visible) Ui.toast(this, "Goes on at " + Groups.time(on));
        main.removeCallbacks(ticker);
        if (visible && player != null && player.playing()) main.postDelayed(ticker, 500);
    }

    List<Groups.Group> albums() {
        Library l = player == null ? null : player.library();
        return l == null ? new ArrayList<Groups.Group>() : l.groups(Groups.ALBUM);
    }

    /** The automatic playlists, numbered as in {@link Store#AUTO}. */
    List<Track> songsOf(int auto) {
        return store.auto(player == null ? null : player.library(), auto);
    }

    int order() { return prefs().getInt("order", Tabs.BY_TITLE); }
    void setOrder(int o) { prefs().edit().putInt("order", o).apply(); refresh(); }

    /** The only kind of file the Songs list shows, such as "FLAC"; null for all of them. */
    String type() { return prefs().getString("type", null); }
    void setType(String t) { prefs().edit().putString("type", t).apply(); refresh(); }

    void playAll(final List<Track> songs, final int start, final boolean shuffle) {
        if (player == null || songs.isEmpty()) return;
        askForNotifications();
        Runnable back = keepQueue();
        player.playAll(Groups.ids(songs), start, shuffle);
        if (back != null) back.run();
    }

    /** Before the queue is replaced: what to run afterwards, which says what is gone and can bring it back. Null when nothing was put into it by hand. */
    private Runnable keepQueue() {
        final int many = player.queue.waiting(), walking = player.walkingNow();
        if (many == 0) return null;
        final PlayQueue.Kept was = player.queue.keep();
        final long at = player.positionMs();
        final boolean on = player.playing();
        return new Runnable() { @Override public void run() {
            note.show(many == 1 ? "The song you added is no longer up next" : Groups.count(many, "song") + " you added are no longer up next", new Runnable() { @Override public void run() { if (player != null) player.bring(was, at, on, walking); } });
        } };
    }

    /** Songs for a walk ({@link StepPage}). */
    void walk(List<Track> songs, int start) {
        if (player == null || songs.isEmpty()) return;
        askForNotifications();
        Runnable back = keepQueue();
        player.walk(songs, start);
        if (back != null) back.run();
    }

    /** These songs, the first of them from this time on. */
    void playFrom(List<Track> songs, int start, long ms) {
        if (player == null || songs.isEmpty()) return;
        askForNotifications();
        Runnable back = keepQueue();
        player.playFrom(Groups.ids(songs), start, ms);
        if (back != null) back.run();
    }

    void playLike(final Track t) {
        if (player == null) return;
        askForNotifications();
        final Track now = player.current();
        final Runnable back = now != null && now.id == t.id ? null : keepQueue(); // what was added by hand stays when the song goes on
        player.playLike(t, new PlayerService.Found() { @Override public void found(int songs) {
            if (!visible) return;
            if (back != null) back.run();
            else Ui.toast(MainActivity.this, songs == 0 ? "Octave found no other songs like it" : Groups.count(songs, "song") + " like it " + (songs == 1 ? "comes" : "come") + " next");
        } });
    }

    void play() { if (!player.playing()) askForNotifications(); player.toggle(); }

    // ---------- Permissions ----------

    void askForMusic() {
        boolean asked = prefs().getBoolean("asked", false);
        // Once Android stops showing its question, only its settings page can change the answer.
        if (asked && !shouldShowRequestPermissionRationale(Library.permission())) { openAndroidSettings(); return; }
        prefs().edit().putBoolean("asked", true).apply();
        requestPermissions(new String[]{Library.permission()}, ASK_MUSIC);
    }

    /** Asked with the first song, when it is clear what the notification is for. Music plays whatever the answer. */
    void askForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || prefs().getBoolean("askedNotes", false)
            || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        prefs().edit().putBoolean("askedNotes", true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTES);
    }

    @Override public void onRequestPermissionsResult(int code, String[] what, int[] answers) {
        if (code == ASK_HEADPHONES && Headphones.allowed(this)) { connectHeadphones(true); if (phones.name() != null) Menus.headphones(this); }
        if (code == ASK_QUALITY && Headphones.allowed(this)) fullQuality(true);
        if (code == ASK_MUSIC && Library.allowed(this) && player != null) player.reload();
    }

    @Override protected void onResume() {
        super.onResume();
        Runnable r = withFiles;
        withFiles = null;
        if (r != null && FileJob.allowed()) r.run();
        if (player != null && player.library() == null && Library.allowed(this)) player.reload(); // allowed in Android's settings
    }

    void openAndroidSettings() {
        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    void hideKeyboard(View v) { getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0); View f = getCurrentFocus(); if (f instanceof EditText) f.clearFocus(); }
    void showKeyboard(final View v) { v.post(new Runnable() { @Override public void run() { getSystemService(InputMethodManager.class).showSoftInput(v, 0); } }); }

    /** The song that is playing, above the bottom bar on every screen but the opening one. */
    static final class MiniPlayer extends LinearLayout {
        private final MainActivity a;
        private final Covers.CoverView cover;
        private final TextView song, artist;
        private final ImageView play;
        private final Ui.AuroraBar bar;
        private final Swipe swipe;

        MiniPlayer(final MainActivity a) {
            super(a);
            this.a = a;
            bar = new Ui.AuroraBar(a).tight(0);
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(new Glass(Glass.FLOAT, Ui.R_CARD));
            setMinimumHeight(Ui.dp(64));
            setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(8), Ui.dp(7)); // large text makes it taller
            cover = new Covers.CoverView(a, false, 12).watch(new Covers.CoverView.Watcher() { @Override public void cover(android.graphics.Bitmap b) { bar.setColors(Look.accents(b)); } });
            LayoutParams c = new LayoutParams(Ui.dp(44), Ui.dp(44));
            c.rightMargin = Ui.dp(12);
            addView(cover, c);
            LinearLayout w = Page.column(a);
            song = Page.line(Ui.text(a, "", 15, Ui.TEXT, Ui.MED));
            artist = Page.line(Ui.text(a, "", 13, Ui.TEXT2, Ui.REG));
            w.addView(song);
            w.addView(artist, Page.under(2));
            w.addView(bar, Page.under(5));
            addView(w, new LayoutParams(0, -2, 1f));
            play = Page.icon(a, Ic.PLAY, Ui.TEXT, 46, "Play", new Runnable() { @Override public void run() { if (a.player != null) a.play(); } });
            addView(play);
            addView(Page.icon(a, Ic.NEXT, Ui.TEXT, 46, "Next", new Runnable() { @Override public void run() { a.next(); } }));
            Page.tap(this, new Runnable() { @Override public void run() { a.openPlayer(); } });
            swipe = new Swipe(a, null, Ui.press(), cover, w);
            setOnTouchListener(swipe);
        }

        /** A right thumb starts the swipe on Pause or Next. */
        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return swipe.takes(e); }

        void refresh() {
            Track t = a.player.current();
            cover.show(t);
            song.setText(t.title);
            artist.setText(t.artist);
            setContentDescription(t.title + ", " + t.artist + ". Open the player");
            Page.setIcon(play, a.player.playing() ? Ic.PAUSE : Ic.PLAY, Ui.TEXT, a.player.playing() ? "Pause" : "Play");
            tick();
        }

        void tick() {
            Track t = a.player.current();
            long all = t == null ? 0 : a.player.lengthMs();
            if (all > 0) bar.setValue((float) a.player.positionMs() / all);
        }
    }
}
