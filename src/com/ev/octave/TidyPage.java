package com.ev.octave;

import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Clean song names and songs out of subfolders, on one page: every change is shown first, and each has a tick, as Everett picked it in the file lab. */
final class TidyPage extends Page {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final ListView list;
    private final LinearLayout head;
    private final TextView where, dest, count, none, go;
    private final View foot;
    private final Rows rows = new Rows();

    private boolean names = true, moves = true;
    /** The folder it is about, with all that is inside; null for all music. */
    private String folder;
    private final Set<Long> skip = new HashSet<Long>();
    /** What is on show was worked out from these songs. */
    private Library from;
    private int turn;
    /** What the button does; null until it has been worked out. */
    private List<Names.Change> todo;

    TidyPage(final MainActivity a) {
        super(a);
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        list = list();
        head = column(a);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.addView(back);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
        hl.leftMargin = Ui.dp(14);
        TextView h = line(Ui.h2(a, "Tidy up music", 20));
        h.setAccessibilityHeading(true);
        bar.addView(h, hl);
        head.addView(bar);

        LinearLayout w = row("Where", where = sub());
        ImageView down = new ImageView(a);
        down.setImageDrawable(new Ic(Ic.DOWN, Ui.TEXT2));
        w.addView(down, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        tap(w, new Runnable() { @Override public void run() { if (FileJob.now == null) Menus.tidyWhere(a, folder, new Menus.Name() { @Override public void named(String s) { folder = s; skip.clear(); plan(); } }); } });
        head.addView(w, under(10));
        TextView how = sub();
        how.setText("Artist - Title, file and title");
        head.addView(flip("Clean song names", how, true));
        head.addView(flip("Out of subfolders", dest = sub(), false));
        count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        count.setGravity(Gravity.CENTER_VERTICAL);
        count.setMinHeight(Ui.dp(48));
        head.addView(count);
        none = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
        none.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
        head.addView(none);
        list.addHeaderView(head, null, false);
        list.setAdapter(rows);
        addView(list, new LayoutParams(-1, -1));

        foot = new View(a);
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x000B1226, 0xF20B1226, 0xFF0B1226}));
        addView(foot, new LayoutParams(-1, Ui.dp(140), Gravity.BOTTOM));
        go = Ui.oneLine(Ui.primary(a, ""), 0.6f);
        tap(go, new Runnable() { @Override public void run() { act(); } });
        addView(go, new LayoutParams(-1, Ui.dp(58), Gravity.BOTTOM));
        show(null, null, null);
    }

    private TextView sub() { return Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG); }

    private LinearLayout row(String name, TextView sub) {
        LinearLayout r = new LinearLayout(a), w = column(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(62));
        r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        w.addView(Ui.text(a, name, 16, Ui.TEXT, Ui.MED));
        w.addView(sub, under(2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        p.rightMargin = Ui.dp(12);
        r.addView(w, p);
        return r;
    }

    private View flip(final String name, TextView sub, final boolean first) {
        final LinearLayout r = row(name, sub);
        final Sheet.Switch s = new Sheet.Switch(a, true);
        r.addView(s, new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(32)));
        r.setAccessibilityDelegate(new AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(v, i);
            i.setClassName("android.widget.Switch");
            i.setCheckable(true);
            i.setChecked(s.on);
        } });
        tap(r, new Runnable() { @Override public void run() {
            if (FileJob.now != null) return;
            s.set(!s.on);
            r.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            if (first) names = s.on; else moves = s.on;
            plan();
        } });
        return r;
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        head.setPadding(0, top + Ui.dp(14), 0, 0);
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(110));
        LayoutParams p = (LayoutParams) go.getLayoutParams();
        p.leftMargin = p.rightMargin = Ui.dp(20);
        p.bottomMargin = bottom + Ui.dp(20);
        go.setLayoutParams(p);
        foot.getLayoutParams().height = bottom + Ui.dp(130);
        foot.requestLayout();
    }

    @Override void toTop() { list.smoothScrollToPosition(0); }

    @Override void refresh() {
        if (FileJob.now != null) { watch(); return; }
        if (library() != from) plan();
    }

    // ---------- What would change ----------

    /** With thousands of songs this takes a moment, so it is worked out beside the screen. */
    private void plan() {
        final Library l = library();
        from = l;
        final int mine = ++turn;
        final boolean names = this.names, moves = this.moves;
        final String folder = this.folder;
        final Set<Long> off = new HashSet<Long>(skip);
        where.setText(folder == null ? "All music" : place(folder));
        dest.setText(folder == null ? "Into the main folder they are in" : "Into " + place(folder));
        if (l == null) { show(new ArrayList<Names.Change>(), new ArrayList<Names.Change>(), new ArrayList<Names.Change>()); return; }
        WORK.execute(new Runnable() { @Override public void run() {
            List<Track> songs = new ArrayList<Track>();
            for (Track t : l.tracks) if (Names.ours(t) && (folder == null || t.folder.startsWith(folder))) songs.add(t);
            Collections.sort(songs, new Comparator<Track>() { @Override public int compare(Track x, Track y) { return x.key.compareToIgnoreCase(y.key); } });
            List<Names.Change> real = Names.plan(songs, l.tracks, names, moves, folder, off);
            // a song without its tick still shows what it would be called
            List<Names.Change> want = off.isEmpty() ? real : Names.plan(songs, l.tracks, names, moves, folder, Collections.<Long>emptySet());
            final List<Names.Change> some = new ArrayList<Names.Change>(), fine = new ArrayList<Names.Change>(), now = new ArrayList<Names.Change>();
            for (int i = 0; i < real.size(); i++) {
                Names.Change c = off.contains(songs.get(i).id) ? want.get(i) : real.get(i);
                if (!c.any()) fine.add(c); else { some.add(c); if (c == real.get(i) && !off.contains(c.t.id)) now.add(c); }
            }
            MAIN.post(new Runnable() { @Override public void run() { if (mine == turn && FileJob.now == null) show(some, fine, now); } });
        } });
    }

    private void show(List<Names.Change> some, List<Names.Change> fine, List<Names.Change> now) {
        todo = now;
        go.setVisibility(now == null ? INVISIBLE : VISIBLE);
        none.setVisibility(some != null && some.isEmpty() ? VISIBLE : GONE);
        if (some == null) { count.setText("Looking through your songs"); return; }
        count.setText(Groups.count(some.size(), "song") + " to change" + (fine.isEmpty() ? "" : ", " + fine.size() + " fine already"));
        none.setText(!names && !moves ? "Nothing to change. Turn on one of the two above." : "Nothing to change here.");
        label();
        rows.some = some;
        rows.fine = fine;
        rows.notifyDataSetChanged();
    }

    private void label() { go.setText(todo.isEmpty() ? "Done" : "Change " + Groups.count(todo.size(), "song")); }

    /** "Music/HQ/Live/" as "HQ / Live". */
    static String place(String folder) {
        String s = folder.length() > 6 && folder.regionMatches(true, 0, "Music/", 0, 6) ? folder.substring(6) : folder;
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.isEmpty() ? "Phone storage" : s.replace("/", " / ");
    }

    // ---------- Doing it ----------

    private void act() {
        if (FileJob.now != null || todo == null) return;
        if (todo.isEmpty()) { a.back(); return; }
        final List<Names.Change> all = todo;
        a.withFiles(new Runnable() { @Override public void run() {
            if (all != todo) return; // the songs changed meanwhile, so the list did too
            if (a.tidy(all)) watch();
        } });
    }

    private void watch() {
        go.setVisibility(VISIBLE);
        FileJob j = FileJob.now;
        j.watcher = new FileJob.Watcher() { @Override public void moved(int done, int total) { go.setText("Changing " + done + " of " + total); } };
        go.setText("Changing " + j.done + " of " + j.total);
    }

    // ---------- The list ----------

    private final class Rows extends BaseAdapter {
        List<Names.Change> some = new ArrayList<Names.Change>(), fine = some;
        @Override public int getCount() { return some.size() + fine.size(); }
        @Override public Object getItem(int i) { return i < some.size() ? some.get(i) : fine.get(i - some.size()); }
        @Override public long getItemId(int i) { return ((Names.Change) getItem(i)).t.id; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            ChangeRow r = old instanceof ChangeRow ? (ChangeRow) old : new ChangeRow();
            r.show((Names.Change) getItem(i), i < some.size());
            return r;
        }
    }

    private final class ChangeRow extends LinearLayout {
        private final Picks.Tick tick = new Picks.Tick(a);
        private final TextView name = Ui.text(a, "", 15, Ui.TEXT, Ui.REG), more = Ui.text(a, "", 13, Ui.TEXT2, Ui.REG);
        private final LinearLayout words = column(a);
        private Names.Change c;

        ChangeRow() {
            super(a);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(64));
            setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            LayoutParams tl = new LayoutParams(Ui.dp(26), Ui.dp(26));
            tl.rightMargin = Ui.dp(13);
            addView(tick, tl);
            words.addView(name);
            words.addView(more, under(2));
            addView(words, new LayoutParams(0, -2, 1f));
            setAccessibilityDelegate(tick.says());
        }

        void show(final Names.Change c, boolean changes) {
            this.c = c;
            boolean on = changes && !skip.contains(c.t.id);
            tick.setVisibility(changes ? VISIBLE : GONE);
            tick.set(on);
            setAlpha(changes ? 1f : 0.55f);
            words.setAlpha(on || !changes ? 1f : 0.4f);
            String was = Names.fileOf(c.t);
            SpannableStringBuilder n = new SpannableStringBuilder();
            if (moves) {
                n.append(place(c.folder)).append(" / ");
                if (!c.folder.equals(c.t.folder)) color(n, 0, n.length());
            }
            marked(n, was, c.file);
            name.setText(n);
            SpannableStringBuilder m = new SpannableStringBuilder();
            if (!changes) m.append("Fine already");
            if (c.title != null) marked(m.append("Title: "), c.t.title, c.title);
            if (c.artist != null) marked(m.append(m.length() > 0 ? "\n" : "").append("Artist: "), "", c.artist);
            if (c.taken) m.append(m.length() > 0 ? "\n" : "").append("Same name as another song");
            more.setText(m);
            more.setVisibility(m.length() > 0 ? VISIBLE : GONE);
            if (!changes) { setOnClickListener(null); setClickable(false); setFocusable(false); return; }
            tap(this, new Runnable() { @Override public void run() {
                if (FileJob.now != null) return;
                if (!skip.remove(c.t.id)) skip.add(c.t.id);
                show(c, true);
                plan();
            } });
        }
    }

    private static void color(SpannableStringBuilder s, int from, int to) { s.setSpan(new ForegroundColorSpan(Ui.MINT), from, to, 0); }

    /** Adds the new name; the words that the old one did not have are in color. */
    private static void marked(SpannableStringBuilder s, String was, String now) {
        Set<String> had = new HashSet<String>(Arrays.asList(was.split("[\\s_/]+")));
        boolean first = true;
        for (String w : now.split(" ")) {
            if (!first) s.append(' ');
            first = false;
            int at = s.length();
            s.append(w);
            if (!had.contains(w)) color(s, at, s.length());
        }
    }
}
