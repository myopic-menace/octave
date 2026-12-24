package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/** Missing lyrics for all songs or one folder: asks first, then a row for each song with its first line and a tick, as Everett picked it in the lyrics and copies lab on 24 December 2026. */
final class VersesPage extends WorkPage {
    private final TextView where, count, ask;
    private final View whereRow, middle;
    private final Rows rows = new Rows();
    private String folder;
    private Verses look;

    VersesPage(final MainActivity a) {
        super(a, "Find lyrics");
        where = sub();
        head.addView(whereRow = whereRow(where, new Runnable() { @Override public void run() { Menus.where(a, "Find lyrics", folder, new Menus.Name() { @Override public void named(String s) { folder = s; show(); } }); } }), under(10));
        ask = Ui.text(a, "", 15.5f, Ui.TEXT_FROST, Ui.REG);
        head.addView(middle = question(Ic.MIC, "Look for lyrics online?", ask));
        count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        count.setGravity(Gravity.CENTER_VERTICAL);
        count.setMinHeight(Ui.dp(48));
        head.addView(count);
        list.setAdapter(rows);
        again();
        show();
    }

    private List<Track> songs() {
        List<Track> out = new ArrayList<Track>();
        for (Track t : tracks()) if (Names.ours(t) && (folder == null || t.folder.startsWith(folder))) out.add(t);
        return out;
    }

    @Override void refresh() {
        if (FileJob.now != null) { watch(); return; }
        if (library() != from) again();
        show();
    }

    /** The search goes on without the page; coming back finds it here. */
    private void again() {
        from = library();
        if (from == null || !(look == null || look == Verses.now)) return;
        look = Verses.last(a, from);
        if (look != null) look.listener = heard;
    }
    private final Search.Listener heard = new Search.Listener() { @Override public void lookedUp() { show(); } };
    private Library from;

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (look != null && look.listener == heard) look.listener = null; }

    private void show() {
        if (FileJob.now != null) return;
        boolean before = look == null;
        whereRow.setVisibility(before ? VISIBLE : GONE);
        middle.setVisibility(before ? VISIBLE : GONE);
        count.setVisibility(before ? GONE : VISIBLE);
        list.setKeepScreenOn(!before && look.running);
        if (before) {
            int n = songs().size();
            where.setText(folder == null ? "All music" : TidyPage.place(folder));
            ask.setText(n == 0 ? "There are no songs here." : "Octave looks through " + (n == 1 ? "this song" : "these " + n + " songs") + ". Of those without timed lyrics it sends the title, artist, album and length to LRCLIB, and nothing else. It is free, and needs no account."
                + (n < 200 ? "" : "\n\nYou can use other apps meanwhile, or stop and keep what it found."));
            go.setText(n == 0 ? "Done" : "Search");
            return;
        }
        rows.notifyDataSetChanged();
        int found = look.found.size(), n = chosen().size();
        count.setText(look.running ? look.waiting ? "Waiting for a connection. " + found + " found so far" : look.total < 0 ? "Looking for songs without lyrics" : "Looked up " + look.done + " of " + look.total + ", " + found + " found"
            : look.trouble != null ? look.trouble + (found > 0 ? "\nThis is what it found before that." : "") : look.total == 0 ? "All these songs have timed lyrics." : found == 0 ? "LRCLIB has nothing for these songs." : "Found for " + found + " of " + Groups.count(look.done, "song"));
        go.setText(look.running ? "Stop" : n > 0 ? "Save " + n + " lyrics" : look.trouble != null && found == 0 ? "Try again" : "Done");
    }

    private List<Verses.Found> chosen() {
        List<Verses.Found> out = new ArrayList<Verses.Found>();
        for (Verses.Found f : look.found) if (!look.skip.contains(f.t.key)) out.add(f);
        return out;
    }

    @Override void act() {
        if (FileJob.now != null) return;
        if (look == null || !look.running && look.trouble != null && look.found.isEmpty()) {
            List<Track> s = songs();
            if (s.isEmpty()) { a.back(); return; }
            look = Verses.start(a, s);
            look.listener = heard;
            show();
            return;
        }
        if (look.running) { look.stop(); show(); return; }
        final List<Verses.Found> all = chosen();
        if (all.isEmpty()) { look.forget(); a.back(); return; }
        a.withFiles(new Runnable() { @Override public void run() { if (a.words(all)) { list.setKeepScreenOn(false); watch(); } } });
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return look == null ? 0 : look.found.size(); }
        @Override public Object getItem(int i) { return look.found.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) { FoundRow r = old != null ? (FoundRow) old : new FoundRow(); r.show(look.found.get(i)); return r; }
    }

    private final class FoundRow extends LinearLayout {
        private final Picks.Tick tick = new Picks.Tick(a);
        private final Covers.CoverView cover = new Covers.CoverView(a, false, 9);
        private final TextView name = line(Ui.text(a, "", 15.5f, Ui.TEXT, Ui.MED)), kind = Ui.text(a, "", 12, Ui.MINT, Ui.SEMI), first = line(sub());
        private final LinearLayout words = column(a);

        FoundRow() {
            super(a);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(68));
            setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            add(tick, 26, 12);
            add(cover, 46, 12);
            words.addView(name);
            LinearLayout l = new LinearLayout(a);
            l.setGravity(Gravity.CENTER_VERTICAL);
            kind.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            l.addView(kind);
            LayoutParams p = new LayoutParams(0, -2, 1f);
            p.leftMargin = Ui.dp(7);
            l.addView(first, p);
            words.addView(l, under(4));
            addView(words, new LayoutParams(0, -2, 1f));
            setAccessibilityDelegate(tick.says());
        }
        private void add(View v, int size, int gap) { LayoutParams p = new LayoutParams(Ui.dp(size), Ui.dp(size)); p.rightMargin = Ui.dp(gap); addView(v, p); }

        void show(final Verses.Found f) {
            boolean on = !look.skip.contains(f.t.key);
            tick.set(on);
            words.setAlpha(on ? 1f : 0.4f);
            cover.show(f.t);
            name.setText(f.t.title);
            kind.setText(f.timed ? "Timed" : "Plain");
            kind.setTextColor(f.timed ? Ui.MINT : Ui.TEXT_FROST);
            kind.setBackground(Ui.glass(7, f.timed ? 0x29BAF8F0 : 0x1FFFFFFF, 0));
            first.setText(f.plain ? "Now plain. " + f.first : f.first);
            tap(this, new Runnable() { @Override public void run() {
                if (FileJob.now != null) return;
                if (!look.skip.remove(f.t.key)) look.skip.add(f.t.key);
                VersesPage.this.show();
            } });
        }
    }
}
