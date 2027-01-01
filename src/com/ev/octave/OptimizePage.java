package com.ev.octave;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Artwork, details, lyrics, names and copies in one place, as Everett picked it in the optimize lab on 24 December 2026:
 * a switch for each part, progress step by step, then the songs it isn't sure about on top and a row for each song with
 * all that changes in it. Nothing changes before the tap on Save. Copies come last, on a page of their own.
 */
final class OptimizePage extends WorkPage {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int[] ICONS = {Ic.IMAGE, Ic.EDIT, Ic.MIC, Ic.SPARK};
    private static final String[] NAME = {"Artwork", "Details", "Lyrics", "Names and folders"},
        ABOUT = {"For songs that have none", "Album, year, song number, slips in names", "Timed, or plain if there are none", "Artist - Title, out of subfolders"};

    private final boolean[] on = {true, true, true, true};
    private String folder;
    /** What is done already ({@link Checked}), by song; null until it was looked up. And whether it is to be done again. */
    private Map<String, Integer> done;
    private Set<String> turnedDown = Collections.emptySet();
    private boolean anew;
    private int asking;
    private final TextView left = sub();
    private final LinearLayout anewRow;
    private final TextView where = sub(), privacy = sub(), count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG), undo = Ui.text(a, "Undo", 15.5f, Ui.MINT, Ui.SEMI);
    private final LinearLayout before = column(a), steps = column(a);
    private final StepRow[] step = new StepRow[Optimize.PARTS];
    private final Rows rows = new Rows();
    private final Map<File, Bitmap> pictures = new HashMap<File, Bitmap>();

    private Optimize run;
    private Library from;
    /** What would change; null until it was worked out. */
    private List<FileJob.Item> items;
    /** Songs that have copies, or -1 until they were counted. */
    private int copies = -1;
    private int turn, looking, readsThen;
    private boolean counting;
    private boolean gone, saved;
    private String said = "";

    OptimizePage(final MainActivity a) {
        super(a, "Optimize library");
        final LinearLayout place = whereRow(where, new Runnable() { @Override public void run() { Menus.where(a, "Optimize", folder, new Menus.Name() { @Override public void named(String s) { folder = s; show(); } }); } });
        before.addView(slim(place, where));
        for (int i = 0; i < Optimize.PARTS; i++) before.addView(flip(i));
        before.addView(anewRow = anewRow());
        final ImageView fold = new ImageView(a);
        fold.setImageDrawable(new Ic(Ic.DOWN, Ui.TEXT2));
        online = slim(row("What goes online", sub()), null);
        online.addView(circle(new ImageView(a), Ic.EYE, false), 0, circleSize());
        online.addView(fold, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        tap(online, new Runnable() { @Override public void run() { told = !told; fold.setImageDrawable(new Ic(told ? Ic.UP : Ic.DOWN, Ui.TEXT2)); show(); } });
        before.addView(online);
        privacy.setLineSpacing(Ui.dp(3), 1f);
        before.addView(privacy, under(6));
        before.addView(takes, under(14));
        head.addView(before, under(10));
        for (int i = 0; i < Optimize.PARTS; i++) steps.addView(step[i] = new StepRow(i));
        TextView meanwhile = sub();
        meanwhile.setText("You can use other apps meanwhile. A notification shows how far it is.");
        meanwhile.setGravity(Gravity.CENTER);
        meanwhile.setPadding(Ui.dp(24), Ui.dp(22), Ui.dp(24), 0);
        steps.addView(meanwhile);
        head.addView(steps, under(10));
        count.setGravity(Gravity.CENTER_VERTICAL);
        count.setMinHeight(Ui.dp(48));
        count.setPadding(0, Ui.dp(8), 0, Ui.dp(4));
        count.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        head.addView(count);
        undo.setGravity(Gravity.CENTER_VERTICAL);
        undo.setMinHeight(Ui.dp(48));
        tap(undo, new Runnable() { @Override public void run() { a.back(); a.undoTidy(); } });
        head.addView(undo, new LinearLayout.LayoutParams(-2, -2));
        list.setAdapter(rows);
        again();
        show();
    }

    /** What goes online is told only after a tap on this. */
    private final LinearLayout online;
    private boolean told;
    private final TextView takes = sub();

    /** Makes a row one line high: what was under the name goes to the end, or is gone. */
    private LinearLayout slim(LinearLayout r, TextView value) {
        LinearLayout w = (LinearLayout) r.getChildAt(0);
        w.removeViewAt(1);
        r.setMinimumHeight(Ui.dp(56));
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        if (value == null) return r;
        line(value).setMaxWidth(Ui.dp(190));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = Ui.dp(10);
        r.addView(value, 1, p);
        return r;
    }

    private LinearLayout flip(final int part) {
        TextView about = sub();
        about.setText(ABOUT[part]);
        final LinearLayout r = row(NAME[part], about);
        r.setMinimumHeight(Ui.dp(56));
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        r.setContentDescription(NAME[part] + ". " + ABOUT[part]);
        Lines.hold(r, about);
        r.addView(circle(new ImageView(a), ICONS[part], false), 0, circleSize());
        return flip(r, true, new Flipped() { @Override public void flipped(boolean x) { on[part] = x; show(); } });
    }

    private LinearLayout anewRow() {
        LinearLayout r = slim(row("Check all songs again", left), left);
        r.addView(circle(new ImageView(a), Ic.REFRESH, false), 0, circleSize());
        return flip(r, false, new Flipped() { @Override public void flipped(boolean x) { anew = x; show(); } });
    }

    private interface Flipped { void flipped(boolean on); }
    private LinearLayout flip(final LinearLayout r, boolean first, final Flipped then) {
        final Sheet.Switch s = new Sheet.Switch(a, first);
        r.addView(s, new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(32)));
        r.setAccessibilityDelegate(new AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(v, i);
            i.setClassName("android.widget.Switch");
            i.setCheckable(true);
            i.setChecked(s.on);
        } });
        tap(r, new Runnable() { @Override public void run() {
            s.set(!s.on);
            r.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            then.flipped(s.on);
        } });
        return r;
    }

    private LinearLayout.LayoutParams circleSize() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(42), Ui.dp(42)); p.rightMargin = Ui.dp(14); return p; }
    private static ImageView circle(ImageView v, int icon, boolean done) {
        v.setImageDrawable(new Ic(icon, done ? Ui.INK : Ui.MINT));
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(done ? Ui.MINT : 0x17FFFFFF);
        v.setBackground(d);
        int p = Ui.dp(10);
        v.setPadding(p, p, p, p);
        return v;
    }

    // ---------- Coming and going ----------

    /** The run goes on without the page; coming back finds it here. */
    private void again() {
        from = library();
        if (from == null || saved) return;
        run = Optimize.last(a, from);
        if (run != null) run.listener = heard;
        if (run != null && !run.running) plan();
        if (run == null) ask();
    }
    private final Runnable heard = new Runnable() { @Override public void run() { if (!run.running) plan(); show(); } };

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); gone = true; if (run != null && run.listener == heard) run.listener = null; }

    @Override void refresh() {
        if (FileJob.now != null) { if (!(run != null && run.running)) watch(); return; }
        if (library() != from) {
            copies = -1;
            counting = false; // of the songs before
            again();
            if (saved) look();
        } else if (saved && copies < 0 && from != null && PlayerService.reads != readsThen) look(); // only words were saved beside the songs, so the songs are the same
        show();
    }

    /** Looks up what is done already. */
    private void ask() {
        final int mine = ++asking;
        final List<Track> all = tracks();
        final android.content.Context c = a.getApplicationContext();
        WORK.execute(new Runnable() { @Override public void run() {
            final Map<String, Integer> out = Checked.all(c, all);
            final Set<String> no = Checked.get(c).names().keySet();
            MAIN.post(new Runnable() { @Override public void run() { if (mine == asking && !gone) { done = out; turnedDown = no; show(); } } });
        } });
    }

    private List<Track> songs(String folder) {
        List<Track> out = new ArrayList<Track>();
        for (Track t : tracks()) if (Names.ours(t) && (folder == null || t.folder.startsWith(folder))) out.add(t);
        Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track x, Track y) { return x.key.compareToIgnoreCase(y.key); } });
        return out;
    }

    /** With thousands of songs this takes a moment, so it is worked out beside the screen. */
    private void plan() {
        if (library() == null) return;
        final int mine = ++turn;
        final Optimize r = run;
        final List<Track> all = tracks(), songs = songs(r.folder);
        final List<Lookup.Found> found = new ArrayList<Lookup.Found>();
        final List<Verses.Found> words = new ArrayList<Verses.Found>();
        final Set<String> skip = new HashSet<String>(r.skip);
        if (r.look != null) {
            found.addAll(r.look.sure);
            for (Lookup.Unsure u : r.look.unsure) { Lookup.Found f = u.picked(); if (f != null && f.any()) found.add(f); }
        }
        if (r.words != null) words.addAll(r.words.found);
        if (copies < 0) look();
        final android.content.Context c = a.getApplicationContext();
        final java.util.Collection<String> stay = a.store.apart.folders();
        WORK.execute(new Runnable() { @Override public void run() {
            final List<FileJob.Item> out = Optimize.items(songs, all, found, words, r.on[Optimize.NAMES], r.folder, skip, r.again ? Collections.<String, String>emptyMap() : Checked.get(c).names(), stay);
            MAIN.post(new Runnable() { @Override public void run() { if (mine == turn && !gone && FileJob.now == null && r == run && !r.running) { items = out; show(); } } });
        } });
    }

    /** Counts the songs that are there more than once. */
    private void look() {
        if (counting) return;
        counting = true;
        final int mine = ++looking;
        final List<Track> all = tracks();
        final android.content.Context c = a.getApplicationContext();
        WORK.execute(new Runnable() { @Override public void run() {
            final int n = CopiesPage.count(c, all);
            MAIN.post(new Runnable() { @Override public void run() { if (mine == looking && counting && !gone) { counting = false; copies = n; show(); } } });
        } });
    }

    // ---------- What is shown ----------

    private void show() {
        if (FileJob.now != null && !(run != null && run.running)) return;
        boolean start = run == null && !saved, busy = run != null && run.running;
        before.setVisibility(start ? VISIBLE : GONE);
        steps.setVisibility(busy ? VISIBLE : GONE);
        count.setVisibility(start || busy ? GONE : VISIBLE);
        undo.setVisibility(saved ? VISIBLE : GONE);
        go.setVisibility(VISIBLE);
        go.setBackground(busy ? Ui.glass(Ui.R_PILL, 0x1FFFFFFF, 0x33ECF0FF) : Ui.auroraPill());
        go.setTextColor(busy ? Ui.TEXT : Ui.INK);
        rows.fill();
        if (start) {
            where.setText(folder == null ? "All music" : Names.place(folder));
            boolean look = on[Optimize.ART] || on[Optimize.DETAILS], words = on[Optimize.WORDS];
            int n = 0, out = 0, want = 0;
            float seconds = 0;
            for (Track t : songs(folder)) {
                n++;
                int is = done == null || !done.containsKey(t.key) ? 0 : done.get(t.key), can = Checked.can(t);
                int part = (on[Optimize.ART] ? Checked.ART : 0) | (on[Optimize.DETAILS] ? Checked.DETAILS : 0) | (words ? Checked.WORDS : 0), open = can & part & ~is;
                if (open == 0 && ((can & part) != 0 || on[Optimize.NAMES] && turnedDown.contains(t.key))) out++;
                if (anew) open = can & part;
                if (open != 0) want++;
                seconds += ((open & ~Checked.WORDS) != 0 ? 0.4f : 0) + ((open & Checked.WORDS) != 0 ? 0.4f : 0);
            }
            int minutes = done == null ? 0 : Math.round(seconds / 60f);
            anewRow.setVisibility(out > 0 ? VISIBLE : GONE);
            left.setText(anew ? "" : Groups.number(out) + " done");
            anewRow.setContentDescription("Check all songs again. " + (anew ? "Also what is done already" : Groups.count(out, "song") + (out == 1 ? " is" : " are") + " done and left out"));
            online.setVisibility(look || words ? VISIBLE : GONE);
            privacy.setVisibility((look || words) && told ? VISIBLE : GONE);
            privacy.setText("It asks " + (look ? words ? "MusicBrainz, Deezer and LRCLIB" : "MusicBrainz and Deezer" : "LRCLIB") + ", and sends titles, artists, albums and lengths, nothing else. It goes online only when you tap Start.");
            takes.setVisibility(minutes < 2 ? GONE : VISIBLE);
            takes.setText("Up to " + minutes + " minutes for " + Groups.count(want, "song"));
            go.setText(any() && n > 0 ? "Start" : "Done");
            return;
        }
        if (busy) {
            for (StepRow s : step) s.show();
            go.setText("Stop");
            return;
        }
        if (saved) { // only the copies are left
            count.setText(said + (copies < 0 ? ".\nLooking for copies" : copies == 0 ? ".\nEvery song is here once." : "."));
            go.setText(copies > 0 ? "Look at copies" : "Done");
            return;
        }
        String t = run.trouble();
        if (items == null) { count.setText("Looking through your songs"); go.setText("Done"); go.setVisibility(INVISIBLE); return; }
        int bare = run.look == null ? 0 : run.look.bare, n = chosen().size();
        count.setText((t == null ? "" : t + "\n") + (items.isEmpty() && questions() == 0 ? t == null ? "Nothing to change. Your songs have all there is." : "" : Groups.count(items.size(), "song") + (items.size() == 1 ? " gets" : " get") + " better") + (bare > 0 && run.on[Optimize.ART] ? "\nNo artwork found for " + Groups.count(bare, "song") : ""));
        go.setText(n > 0 ? "Save " + Groups.count(n, "song") : retry() ? "Try again" : copies > 0 ? "Look at copies" : "Done");
    }

    private boolean any() { for (boolean x : on) if (x) return true; return false; }
    private int questions() { return run == null || run.look == null ? 0 : run.look.unsure.size(); }
    /** It could not look up anything at all. */
    private boolean retry() { return run.trouble() != null && run.found() == 0; }

    private List<FileJob.Item> chosen() {
        List<FileJob.Item> out = new ArrayList<FileJob.Item>();
        for (FileJob.Item x : items) if (!run.skip.contains(x.t.key)) out.add(x);
        return out;
    }

    @Override void act() {
        if (run != null && run.running) { run.stop(); return; }
        if (FileJob.now != null) return;
        if (saved) { if (copies > 0) a.showCopies(); else a.back(); return; }
        if (run == null) { if (any() && !songs(folder).isEmpty()) begin(on, folder, anew); else a.back(); return; }
        if (items == null) return;
        final List<FileJob.Item> all = chosen();
        if (all.isEmpty()) {
            if (retry()) { begin(run.on, run.folder, run.again); return; }
            boolean more = copies > 0;
            final List<Checked.Mark> no = run.turnedDown(items, all);
            final android.content.Context c = a.getApplicationContext();
            WORK.execute(new Runnable() { @Override public void run() { Checked.get(c).mark(no, Lookup.paths(c)); } });
            run.forget();
            if (more) a.showCopies(); else a.back();
            return;
        }
        final List<FileJob.Item> was = items;
        final boolean more = copies != 0;
        a.withFiles(new Runnable() { @Override public void run() {
            if (was != items || run == null) return; // the songs changed meanwhile, so the list did too
            if (a.optimize(all, run.turnedDown(was, all), more)) watch();
        } });
    }

    private void begin(boolean[] parts, String folder, boolean again) {
        items = null;
        copies = -1;
        Optimize.start(a, songs(folder), parts, folder, again);
        run = Optimize.now;
        run.listener = heard;
        if (!run.running) plan();
        show();
    }

    /** All is saved; the copies come next. */
    void saved(String said) {
        saved = true;
        this.said = said;
        run = null;
        items = null;
        copies = -1; // counted once the songs were read again
        readsThen = PlayerService.reads;
        counting = false;
        show();
    }

    // ---------- Step by step ----------

    private final class StepRow extends LinearLayout {
        private final int part;
        private final ImageView icon = new ImageView(a);
        private final TextView more = sub();
        private final Ui.AuroraBar bar = new Ui.AuroraBar(a).tight(0);

        StepRow(int part) {
            super(a);
            this.part = part;
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(76));
            addView(icon, circleSize());
            LinearLayout w = column(a);
            w.addView(Ui.text(a, NAME[part], 16, Ui.TEXT, Ui.MED));
            w.addView(more, under(2));
            w.addView(bar, under(8));
            addView(w, new LayoutParams(0, -2, 1f));
        }

        /** Artwork and details come from the same answers, so their lines go together. */
        void show() {
            setVisibility(run.on[part] ? VISIBLE : GONE);
            Search s = part <= Optimize.DETAILS ? run.look : part == Optimize.WORDS ? run.words : null;
            boolean done = s != null && !s.running, now = s != null && s.running;
            int n = 0;
            if (part == Optimize.WORDS) n = s == null ? 0 : s.found();
            else if (s != null) for (Lookup.Found f : run.look.sure) if (part == Optimize.ART ? f.art != null : f.details()) n++;
            setAlpha(done || now ? 1f : 0.55f);
            circle(icon, done ? Ic.CHECK : ICONS[part], done);
            bar.setVisibility(now ? VISIBLE : GONE);
            bar.setValue(now && s.total > 0 ? (float) s.done / s.total : 0);
            more.setText(done ? s.trouble != null ? s.trouble : n + " found" : !now ? "Next" : s.waiting ? s.waits() + ", " + n + " found so far" : s.total < 0 ? "Looking through your songs" : s.done + " of " + Groups.count(s.total, "song") + ", " + n + " found");
        }
    }

    // ---------- The list ----------

    private Bitmap picture(File f) {
        if (f == null) return null;
        Bitmap b = pictures.get(f);
        if (b == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2; // 250 across is plenty for a row
            b = BitmapFactory.decodeFile(f.getPath(), o);
            if (pictures.size() > 60) pictures.clear();
            pictures.put(f, b);
        }
        return b;
    }

    /** The questions, a row for each song, and the copies. */
    private final class Rows extends BaseAdapter {
        private final List<Object> all = new ArrayList<Object>();
        void fill() {
            all.clear();
            if (run != null && !run.running && items != null) {
                if (run.look != null) all.addAll(run.look.unsure);
                all.addAll(items);
            }
            if ((saved || run != null && !run.running && items != null) && copies > 0) all.add("copies");
            notifyDataSetChanged();
        }
        @Override public int getCount() { return all.size(); }
        @Override public Object getItem(int i) { return all.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) { Object o = all.get(i); return o instanceof String ? 0 : o instanceof FileJob.Item ? 1 : 2; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            Object o = all.get(i);
            if (o instanceof String) {
                TextView next = sub();
                next.setText("Look at them next");
                LinearLayout r = row(Groups.count(copies, "song") + (copies == 1 ? " has" : " have") + " copies", next);
                r.addView(circle(new ImageView(a), Ic.COPY, false), 0, circleSize());
                tap(r, new Runnable() { @Override public void run() { if (FileJob.now == null) a.showCopies(); } });
                return r;
            }
            if (o instanceof FileJob.Item) { SongRow r = old != null ? (SongRow) old : new SongRow(); r.show((FileJob.Item) o); return r; }
            GuessRow r = old != null ? (GuessRow) old : new GuessRow();
            r.show((Lookup.Unsure) o);
            return r;
        }
    }

    /** The songs that show all that changes in them; the others only say what it is. */
    private final Set<String> wide = new HashSet<String>();

    private final class SongRow extends LinearLayout {
        private final Picks.Tick tick = new Picks.Tick(a);
        private final Covers.CoverView cover = new Covers.CoverView(a, false, 10);
        private final TextView fresh = Ui.text(a, "New", 11.5f, Ui.INK, Ui.SEMI), name = Ui.text(a, "", 16, Ui.TEXT, Ui.MED), more = Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG);
        private final LinearLayout words = column(a), lyric = new LinearLayout(a);
        private final TextView kind = Ui.text(a, "Lyrics", 12, Ui.MINT, Ui.SEMI), first = line(sub()), file = Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG);

        private final ImageView arrow = new ImageView(a);
        private final FrameLayout choose = new FrameLayout(a);

        SongRow() {
            super(a);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(66));
            setPadding(0, Ui.dp(5), 0, Ui.dp(5));
            choose.addView(tick, new FrameLayout.LayoutParams(Ui.dp(26), Ui.dp(26), Gravity.CENTER));
            choose.setAccessibilityDelegate(tick.says());
            LayoutParams p = new LayoutParams(Ui.dp(48), Ui.dp(56));
            p.leftMargin = -Ui.dp(11); // the circle stands at the edge, and is easy to hit
            p.rightMargin = Ui.dp(1);
            addView(choose, p);
            FrameLayout art = new FrameLayout(a);
            art.addView(cover, new FrameLayout.LayoutParams(Ui.dp(50), Ui.dp(50)));
            Ui.fit(fresh).setPadding(Ui.dp(6), Ui.dp(1), Ui.dp(6), Ui.dp(1));
            fresh.setBackground(Ui.glass(7, Ui.MINT, 0));
            art.addView(fresh, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));
            p = new LayoutParams(Ui.dp(56), Ui.dp(56));
            p.rightMargin = Ui.dp(10);
            addView(art, p);
            words.addView(name);
            words.addView(more, under(2));
            lyric.setGravity(Gravity.CENTER_VERTICAL);
            kind.setPadding(Ui.dp(7), Ui.dp(1), Ui.dp(7), Ui.dp(1));
            kind.setBackground(Ui.glass(7, 0x29BAF8F0, 0));
            lyric.addView(kind);
            p = new LayoutParams(0, -2, 1f);
            p.leftMargin = Ui.dp(7);
            lyric.addView(first, p);
            words.addView(lyric, under(4));
            words.addView(file, under(3));
            addView(words, new LayoutParams(0, -2, 1f));
            p = new LayoutParams(Ui.dp(22), Ui.dp(22));
            p.leftMargin = Ui.dp(8);
            addView(arrow, p);
        }

        void show(final FileJob.Item x) {
            final Track t = x.t;
            boolean ticked = !run.skip.contains(t.key), art = x.found != null && x.found.art != null;
            tick.set(ticked);
            words.setAlpha(ticked ? 1f : 0.4f);
            fresh.setVisibility(art ? VISIBLE : GONE);
            if (art) cover.picture(picture(x.found.art)); else cover.show(t);
            String[] v = x.found == null ? new String[Tags.FIELDS] : x.found.values;
            String title = x.name != null && x.name.title != null ? x.name.title : v[Tags.TITLE], artist = x.name != null && x.name.artist != null ? x.name.artist : v[Tags.ARTIST];
            name.setText(title == null ? t.title : title);
            name.setTextColor(title == null ? Ui.TEXT : Ui.MINT);
            SpannableStringBuilder m = new SpannableStringBuilder(artist == null ? t.artist : artist);
            if (artist != null) mint(m, 0);
            String album = v[Tags.ALBUM] == null && x.name != null ? x.name.album : v[Tags.ALBUM], number = v[Tags.NUMBER] == null && x.name != null ? x.name.number : v[Tags.NUMBER];
            String d = join(album, v[Tags.YEAR], number == null ? null : "song " + number, x.name == null || x.name.disc == null ? null : "CD " + x.name.disc);
            if (!d.isEmpty()) { int at = m.append('\n').length(); m.append(Character.toUpperCase(d.charAt(0)) + d.substring(1)); mint(m, at); }
            more.setText(m);
            lyric.setVisibility(x.words == null ? GONE : VISIBLE);
            if (x.words != null) { kind.setText(x.words.timed ? "Lyrics" : "Plain lyrics"); first.setText(x.words.plain ? "Now plain. " + x.words.first : x.words.first); }
            file.setVisibility(x.name == null || (x.name.folder + x.name.file).equals(t.key) ? GONE : VISIBLE);
            if (x.name != null) file.setText(moved(x.name));
            final boolean shut = !wide.contains(t.key);
            if (shut) {
                String what = join(title == null && artist == null ? null : "name", d.isEmpty() ? null : "details", art ? "artwork" : null, x.words == null ? null : "lyrics", file.getVisibility() == VISIBLE ? "file" : null);
                more.setText(what.isEmpty() ? "File" : Character.toUpperCase(what.charAt(0)) + what.substring(1));
                lyric.setVisibility(GONE);
                file.setVisibility(GONE);
            }
            name.setMaxLines(shut ? 1 : 4);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            arrow.setImageDrawable(new Ic(shut ? Ic.DOWN : Ic.UP, Ui.TEXT2));
            arrow.setContentDescription(shut ? "Shows all of it" : "Hides it again");
            tap(this, new Runnable() { @Override public void run() { if (!wide.remove(t.key)) wide.add(t.key); rows.notifyDataSetChanged(); } });
            choose.setContentDescription("Change " + name.getText());
            tap(choose, new Runnable() { @Override public void run() {
                if (FileJob.now != null || run == null) return;
                if (!run.skip.remove(t.key)) run.skip.add(t.key);
                OptimizePage.this.show();
                plan(); // a name that is free now can go to another song
            } });
        }
    }

    /** The old file name struck through, and the new one with its new parts in color. */
    private static CharSequence moved(Names.Change c) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        String was = Names.fileOf(c.t);
        if (!was.equals(c.file)) {
            s.append(was).setSpan(new StrikethroughSpan(), 0, s.length(), 0);
            s.append('\n');
        }
        if (!c.folder.equals(c.t.folder)) { int at = s.length(); s.append(Names.place(c.folder)).append(" / "); mint(s, at); }
        Set<String> had = new HashSet<String>(Arrays.asList(was.split("[\\s_/]+")));
        boolean first = true;
        for (String w : c.file.split(" ")) {
            if (!first) s.append(' ');
            first = false;
            int at = s.length();
            s.append(w);
            if (!had.contains(w)) mint(s, at);
        }
        if (c.taken) s.append("\nSame name as another song");
        return s;
    }
    private static void mint(SpannableStringBuilder s, int from) { s.setSpan(new ForegroundColorSpan(Ui.MINT), from, s.length(), 0); }
    private static String join(String... all) { StringBuilder b = new StringBuilder(); for (String s : all) if (s != null) b.append(b.length() > 0 ? ", " : "").append(s); return b.toString(); }

    /** One song, its guesses side by side, and None. */
    private final class GuessRow extends LinearLayout {
        private final LinearLayout top = column(a), cards = new LinearLayout(a);
        private final TextView which = sub();

        GuessRow() {
            super(a);
            setOrientation(VERTICAL);
            top.setPadding(0, Ui.dp(14), 0, Ui.dp(6));
            top.addView(Ui.text(a, "Which one is it?", 17, Ui.TEXT, Ui.MED));
            top.addView(which, under(2));
            addView(top);
            cards.setPadding(0, Ui.dp(4), 0, Ui.dp(14));
            cards.setBaselineAligned(false);
            addView(cards);
        }

        void show(final Lookup.Unsure u) {
            which.setText(u.t.title + ", " + u.t.artist);
            cards.removeAllViews();
            for (int i = 0; i <= u.guesses.size(); i++) {
                final int n = i < u.guesses.size() ? i : -1;
                Match.Hit h = n < 0 ? null : u.guesses.get(n);
                boolean on = u.pick == n;
                LinearLayout c = column(a);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(Ui.dp(6), Ui.dp(9), Ui.dp(6), Ui.dp(9));
                GradientDrawable d = new GradientDrawable();
                d.setCornerRadius(Ui.dp(16));
                d.setColor(0x0FFFFFFF);
                if (on) d.setStroke(Ui.dp(2), Ui.MINT);
                c.setBackground(d);
                Covers.CoverView cover = new Covers.CoverView(a, false, 10);
                if (h != null) { cover.picture(picture(u.covers.get(n))); c.addView(cover, new LinearLayout.LayoutParams(Ui.dp(60), Ui.dp(60))); }
                else {
                    ImageView x = new ImageView(a);
                    x.setImageDrawable(new Ic(Ic.CLOSE, on ? Ui.MINT : Ui.TEXT2));
                    int p = Ui.dp(18);
                    x.setPadding(p, p, p, p);
                    c.addView(x, new LinearLayout.LayoutParams(Ui.dp(60), Ui.dp(60)));
                }
                TextView t = Ui.text(a, h == null ? "None" : h.album, 13, on ? Ui.MINT : Ui.TEXT, Ui.REG);
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(2);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.addView(t, under(7));
                String line = h == null ? "Leave it" : (u.was.artist == null || Match.like(u.was.artist, h.artist) < 1 ? h.artist + (h.year().isEmpty() ? "" : ", ") : "") + h.year();
                TextView s = Ui.text(a, line, 12.5f, Ui.TEXT2, Ui.REG);
                s.setGravity(Gravity.CENTER);
                s.setMaxLines(2);
                s.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.addView(s, under(1));
                c.setSelected(on);
                c.setContentDescription((h == null ? "None of them" : h.album + ", " + line));
                tap(c, new Runnable() { @Override public void run() { if (FileJob.now == null) { u.pick = n; rows.notifyDataSetChanged(); plan(); } } });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
                if (i > 0) p.leftMargin = Ui.dp(8);
                cards.addView(c, p);
            }
        }
    }
}
