package com.ev.octave;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Artwork and details from the internet: asks first, then shows what it found, old beside new, with a tick for each song and up to three guesses where it isn't sure, as Everett picked it in the file lab. */
final class FindPage extends WorkPage {
    private final TextView where, count, ask;
    private final View whereRow, middle;
    private final Rows rows = new Rows();
    private String folder;
    private Lookup look;
    private final Set<Long> skip = new HashSet<Long>();
    private final Map<File, Bitmap> pictures = new HashMap<File, Bitmap>();

    FindPage(final MainActivity a) {
        super(a, "Find artwork");
        where = sub();
        head.addView(whereRow = whereRow(where, new Runnable() { @Override public void run() { Menus.where(a, "Find artwork", folder, new Menus.Name() { @Override public void named(String s) { folder = s; show(); } }); } }), under(10));
        LinearLayout m = column(a);
        m.setGravity(Gravity.CENTER_HORIZONTAL);
        m.setPadding(Ui.dp(14), Ui.dp(48), Ui.dp(14), 0);
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(Ic.SEARCH, Ui.MINT));
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0x1AFFFFFF);
        iv.setBackground(d);
        int pad = Ui.dp(26);
        iv.setPadding(pad, pad, pad, pad);
        m.addView(iv, new LinearLayout.LayoutParams(Ui.dp(92), Ui.dp(92)));
        TextView q = Ui.text(a, "Look for artwork and details online?", 21, Ui.TEXT, Ui.MED);
        q.setGravity(Gravity.CENTER);
        m.addView(q, under(22));
        ask = Ui.text(a, "", 15.5f, Ui.TEXT_FROST, Ui.REG);
        ask.setGravity(Gravity.CENTER);
        ask.setLineSpacing(Ui.dp(4), 1f);
        m.addView(ask, under(12));
        head.addView(middle = m);
        count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        count.setGravity(Gravity.CENTER_VERTICAL);
        count.setMinHeight(Ui.dp(48));
        head.addView(count);
        list.setAdapter(rows);
        show();
    }

    private List<Track> songs() {
        List<Track> out = new ArrayList<Track>();
        for (Track t : tracks()) if (Names.ours(t) && Tags.can(t.type) && (folder == null || t.folder.startsWith(folder))) out.add(t);
        return out;
    }

    @Override void refresh() {
        if (FileJob.now != null) { watch(); return; }
        show();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (look != null) look.stop(); }

    private void show() {
        if (FileJob.now != null) return;
        boolean before = look == null;
        whereRow.setVisibility(before ? VISIBLE : GONE);
        middle.setVisibility(before ? VISIBLE : GONE);
        count.setVisibility(before ? GONE : VISIBLE);
        list.setKeepScreenOn(!before && look.running);
        go.setVisibility(VISIBLE);
        if (before) {
            int n = songs().size(), minutes = Math.round(n * 1.4f / 60);
            where.setText(folder == null ? "All music" : TidyPage.place(folder));
            ask.setText(n == 0 ? "There are no songs here that Octave can write into." : "Octave sends the title and artist of " + (n == 1 ? "this song" : "these " + n + " songs") + " to MusicBrainz, and nothing else. It goes online only when you tap Search."
                + (minutes < 2 ? "" : "\n\nIt takes about " + minutes + " minutes. You can stop and keep what it found."));
            go.setText(n == 0 ? "Done" : "Search");
            return;
        }
        rows.fill();
        int found = look.sure.size() + look.unsure.size();
        count.setText(look.running ? "Looked up " + look.done + " of " + look.total + ", " + found + " found"
            : (look.trouble != null ? look.trouble + (found > 0 ? "\nThis is what it found before that." : "") : found == 0 ? "Nothing to fill in. These songs have what MusicBrainz knows." : "Looked up " + Groups.count(look.done, "song")));
        int n = chosen().size();
        go.setText(look.running ? "Stop" : n > 0 ? "Fill in " + Groups.count(n, "song") : look.trouble != null && found == 0 ? "Try again" : "Done");
    }

    private List<Lookup.Found> chosen() {
        List<Lookup.Found> out = new ArrayList<Lookup.Found>();
        for (Lookup.Found f : look.sure) if (!skip.contains(f.t.id)) out.add(f);
        for (Lookup.Unsure u : look.unsure) { Lookup.Found f = u.picked(); if (f != null && f.any()) out.add(f); }
        return out;
    }

    @Override void act() {
        if (FileJob.now != null) return;
        if (look == null || !look.running && look.trouble != null && look.sure.isEmpty() && look.unsure.isEmpty()) {
            List<Track> s = songs();
            if (s.isEmpty()) { a.back(); return; }
            look = new Lookup(a, s, new Lookup.Listener() { @Override public void lookedUp() { show(); } });
            show();
            return;
        }
        if (look.running) { look.stop(); show(); return; }
        final List<Lookup.Found> all = chosen();
        if (all.isEmpty()) { a.back(); return; }
        a.withFiles(new Runnable() { @Override public void run() { if (a.fill(all)) { list.setKeepScreenOn(false); watch(); } } });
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

    /** "Sure" with its songs, then a question for each of the others. */
    private final class Rows extends BaseAdapter {
        private final List<Object> all = new ArrayList<Object>();
        void fill() {
            all.clear();
            if (!look.sure.isEmpty()) { all.add("Sure"); all.addAll(look.sure); }
            all.addAll(look.unsure);
            notifyDataSetChanged();
        }
        @Override public int getCount() { return all.size(); }
        @Override public Object getItem(int i) { return all.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) { Object o = all.get(i); return o instanceof String ? 0 : o instanceof Lookup.Found ? 1 : 2; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            Object o = all.get(i);
            if (o instanceof String) {
                LinearLayout l = old != null ? (LinearLayout) old : heading();
                texts(l, "Sure", Groups.count(look.sure.size(), "song"));
                return l;
            }
            if (o instanceof Lookup.Found) {
                FoundRow r = old != null ? (FoundRow) old : new FoundRow();
                r.show((Lookup.Found) o);
                return r;
            }
            GuessRow r = old != null ? (GuessRow) old : new GuessRow();
            r.show((Lookup.Unsure) o);
            return r;
        }
    }

    private LinearLayout heading() {
        LinearLayout l = column(a);
        l.setPadding(0, Ui.dp(14), 0, Ui.dp(6));
        l.addView(Ui.text(a, "", 17, Ui.TEXT, Ui.MED));
        l.addView(sub(), under(2));
        return l;
    }
    private static void texts(LinearLayout l, String one, String two) { ((TextView) l.getChildAt(0)).setText(one); ((TextView) l.getChildAt(1)).setText(two); }

    private final class FoundRow extends LinearLayout {
        private final Picks.Tick tick = new Picks.Tick(a);
        private final Covers.CoverView was = new Covers.CoverView(a, false, 9), now = new Covers.CoverView(a, false, 9);
        private final ImageView arrow = new ImageView(a);
        private final TextView old = Ui.text(a, "", 14, 0xFF98A2BC, Ui.REG), name = Ui.text(a, "", 15, Ui.TEXT, Ui.REG), more = Ui.text(a, "", 13, Ui.TEXT2, Ui.REG);
        private final LinearLayout words = column(a);

        FoundRow() {
            super(a);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(64));
            setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            add(tick, 26, 13);
            add(was, 42, 7);
            arrow.setImageDrawable(new Ic(Ic.CHEVRON, Ui.MINT));
            add(arrow, 15, 7);
            add(now, 42, 13);
            words.addView(old);
            words.addView(name);
            words.addView(more, under(2));
            addView(words, new LayoutParams(0, -2, 1f));
            setAccessibilityDelegate(tick.says());
        }
        private void add(View v, int size, int gap) { LayoutParams p = new LayoutParams(Ui.dp(size), Ui.dp(size)); p.rightMargin = Ui.dp(gap); addView(v, p); }

        void show(final Lookup.Found f) {
            boolean on = !skip.contains(f.t.id);
            tick.set(on);
            words.setAlpha(on ? 1f : 0.4f);
            was.setVisibility(f.art == null ? GONE : VISIBLE);
            arrow.setVisibility(f.art == null ? GONE : VISIBLE);
            if (f.art == null) now.show(f.t); else { was.picture(null); now.picture(picture(f.art)); }
            String title = f.values[Tags.TITLE];
            old.setVisibility(title == null ? GONE : VISIBLE);
            old.setText(f.t.title);
            name.setText(title == null ? f.t.title : title);
            name.setTextColor(title == null ? Ui.TEXT : Ui.MINT);
            more.setText(details(f));
            more.setVisibility(more.length() > 0 ? VISIBLE : GONE);
            tap(this, new Runnable() { @Override public void run() {
                if (FileJob.now != null) return;
                if (!skip.remove(f.t.id)) skip.add(f.t.id);
                FindPage.this.show();
            } });
        }
    }

    /** "Paper Lanterns, 2019, song 4", and a line of its own for a name that is put right. */
    private static CharSequence details(Lookup.Found f) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        String[] v = f.values;
        if (v[Tags.ARTIST] != null) line(s, "Artist: ", v[Tags.ARTIST]);
        if (v[Tags.ALBUM] != null) line(s, "Album: ", v[Tags.ALBUM]);
        String more = (v[Tags.YEAR] == null ? "" : v[Tags.YEAR]) + (v[Tags.NUMBER] == null ? "" : (v[Tags.YEAR] == null ? "Song " : ", song ") + v[Tags.NUMBER]);
        if (!more.isEmpty()) line(s, "", more);
        if (s.length() == 0 && f.art != null) s.append("Artwork");
        return s;
    }
    private static void line(SpannableStringBuilder s, String what, String now) {
        if (s.length() > 0) s.append('\n');
        s.append(what);
        int at = s.length();
        s.append(now).setSpan(new ForegroundColorSpan(Ui.MINT), at, s.length(), 0);
    }

    /** One song, its guesses side by side, and None. */
    private final class GuessRow extends LinearLayout {
        private final LinearLayout top = heading(), cards = new LinearLayout(a);

        GuessRow() {
            super(a);
            setOrientation(VERTICAL);
            addView(top);
            cards.setPadding(0, Ui.dp(4), 0, Ui.dp(14));
            cards.setBaselineAligned(false);
            addView(cards);
        }

        void show(final Lookup.Unsure u) {
            texts(top, "Which one is it?", u.t.title + ", " + u.t.artist);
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
                tap(c, new Runnable() { @Override public void run() { if (FileJob.now == null) { u.pick = n; FindPage.this.show(); } } });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
                if (i > 0) p.leftMargin = Ui.dp(8);
                cards.addView(c, p);
            }
        }
    }
}
