package com.ev.octave;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The Library and Search tabs. */
final class Tabs {
    private Tabs() {}

    static final int BY_TITLE = 0, BY_ADDED = 2;
    static final String[] ORDERS = {"By title", "By artist", "Newest first"};

    static final class LibraryPage extends Page {
        private static final String[] KINDS = {"Playlists", "Songs", "Albums", "Artists", "Folders"};
        private final ListView list;
        private final LinearLayout head, tools;
        private final TextView count, order, add, select;
        private final View shuffle;
        private final Ui.Seg seg;
        private final Playlists playlists = new Playlists();
        private final Songs songs = new Songs();
        private final GroupList groups = new GroupList();
        private final AlbumGrid albums = new AlbumGrid();
        private final int[] scrolled = new int[KINDS.length];
        private int kind = 0;
        private Library drawn;
        private boolean drawnRead;
        private int drawnOrder = -1, drawnKind = -1;
        private String drawnType;

        LibraryPage(final MainActivity a) {
            super(a);
            setBackground(new Backdrop());
            list = list();
            head = column(a);
            head.addView(title(a, "Library"));
            seg = new Ui.Seg(a);
            for (int i = 0; i < KINDS.length; i++) {
                final int n = i;
                tap(seg.add(KINDS[i]), new Runnable() { @Override public void run() { seg.choose(n, true); show(n); } });
            }
            seg.choose(0, false);
            head.addView(seg, under(14));
            tools = new LinearLayout(a);
            tools.setGravity(Gravity.CENTER_VERTICAL);
            tools.setMinimumHeight(Ui.dp(44)); // the same with and without the order button
            count = Ui.fit(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG));
            tools.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
            order = Ui.text(a, "", 13.5f, Ui.MINT_SOFT, Ui.MED);
            order.setGravity(Gravity.CENTER);
            order.setMinHeight(Ui.dp(44));
            tap(order, new Runnable() { @Override public void run() { Menus.order(a); } });
            add = tool(Ic.PLUS, "New playlist", new Runnable() { @Override public void run() { Menus.newPlaylist(a, null); } });
            tools.addView(order);
            select = select();
            select.setPadding(Ui.dp(20), 0, 0, 0);
            tools.addView(select);
            shuffle = bar(Ic.SHUFFLE, "Shuffle all", new Runnable() { @Override public void run() { a.playAll(a.store.apart.mix(library(), Groups.ofType(tracks(), a.type())), -1, true); } });
            head.addView(shuffle, under(8));
            head.addView(tools, under(8));
            tools.setPadding(0, 0, 0, Ui.dp(8));
            list.addHeaderView(head, null, false);
            list.setAdapter(playlists);
            addView(list, new LayoutParams(-1, -1));
        }

        /** The accent across the whole width, with an icon and a word in the middle. */
        private View bar(int icon, String label, Runnable r) {
            LinearLayout l = new LinearLayout(a);
            l.setGravity(Gravity.CENTER);
            l.setMinimumHeight(Ui.dp(54));
            l.setBackground(Ui.auroraPill());
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(new Ic(icon, Ui.INK));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(21), Ui.dp(21));
            p.rightMargin = Ui.dp(9);
            l.addView(iv, p);
            l.addView(line(Ui.text(a, label, 15, Ui.INK, Ui.SEMI)));
            l.setContentDescription(label);
            tap(l, r);
            return l;
        }

        /** A small glass button at the start of the row above the list. */
        private TextView tool(int icon, String label, Runnable r) {
            TextView t = line(Ui.text(a, label, 14, Ui.TEXT, Ui.MED));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setMinHeight(Ui.dp(44));
            t.setPadding(Ui.dp(14), 0, Ui.dp(18), 0);
            t.setBackground(Ui.chip());
            Ic i = new Ic(icon, Ui.TEXT);
            i.setBounds(0, 0, Ui.dp(20), Ui.dp(20));
            t.setCompoundDrawables(i, null, null, null);
            t.setCompoundDrawablePadding(Ui.dp(9));
            tap(t, r);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = Ui.dp(14);
            tools.addView(t, 0, p);
            return t;
        }

        /** Five names share the width by their length, and all get smaller together when they don't fit. */
        private void fitNames(int width) {
            float total = 0;
            float[] each = new float[KINDS.length];
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTypeface(Ui.SEMI);
            p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14, getResources().getDisplayMetrics()));
            for (int i = 0; i < each.length; i++) total += each[i] = p.measureText(KINDS[i]);
            float room = width - Ui.dp(4 * 4) - 1, gaps = Math.min(Ui.dp(12) * each.length, room * 0.12f), size = p.getTextSize() * Math.min(1f, (room - gaps) / total);
            for (int i = 0; i < each.length; i++) {
                TextView t = (TextView) seg.getChildAt(i);
                if (t.getTextSize() != size) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
                LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) t.getLayoutParams();
                float w = each[i] + (total * 0.18f); // some of the width is shared equally, so that short names stay easy to hit
                if (l.weight != w) { l.weight = w; t.setLayoutParams(l); }
            }
        }

        @Override protected void onMeasure(int w, int h) { fitNames(MeasureSpec.getSize(w) - Ui.dp(40)); super.onMeasure(w, h); }

        @Override void room(int top, int bottom) {
            super.room(top, bottom);
            list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
            head.setPadding(0, top + Ui.dp(20), 0, 0);
            if (kind == 2) albums.notifyDataSetChanged(); // the window can have changed its width
        }

        @Override void toTop() { up(list); }
        @Override List<Track> shown() { return kind == 1 ? songs.songs : super.shown(); }

        private void show(int k) {
            if (k == kind) return;
            scrolled[kind] = list.getFirstVisiblePosition();
            kind = k;
            a.picks.end();
            refresh();
            list.setSelection(scrolled[k]);
        }

        @Override void refresh() {
            Library l = library();
            boolean read = player() != null && player().loaded(); // before that there is nothing to count yet
            select.setVisibility(kind == 1 && !tracks().isEmpty() && !a.picks.on() ? VISIBLE : GONE);
            if (kind != 0 && l == drawn && read == drawnRead && a.order() == drawnOrder && java.util.Objects.equals(a.type(), drawnType) && kind == drawnKind) { // only the playing song can have changed
                if (kind == 1) songs.notifyDataSetChanged();
                return;
            }
            drawn = l;
            drawnRead = read;
            drawnOrder = a.order();
            drawnType = a.type();
            boolean swap = kind != drawnKind, some = !tracks().isEmpty();
            drawnKind = kind;
            order.setVisibility(kind == 1 && some ? VISIBLE : GONE);
            shuffle.setVisibility(kind == 1 && some ? VISIBLE : GONE);
            add.setVisibility(kind == 0 ? VISIBLE : GONE);
            order.setText(ORDERS[a.order()]);
            if (swap) { // the grid has space between its rows, not lines
                android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
                d.setColor(kind == 2 ? 0 : Ui.DIVIDER);
                list.setDivider(d);
                list.setDividerHeight(Math.max(1, Ui.dp(1)));
            }
            if (kind == 0) {
                playlists.fill();
                count.setText("");
                if (swap) list.setAdapter(playlists);
            } else if (kind == 1) {
                List<Track> shown = Groups.ofType(tracks(), drawnType);
                songs.set(sorted(shown, a.order()));
                count.setText(Groups.count(shown.size(), "song") + (shown.size() < tracks().size() ? ", only " + drawnType : ""));
                if (swap) list.setAdapter(songs);
            } else if (kind == 2) {
                albums.set(a.albums());
                count.setText(Groups.count(a.albums().size(), "album"));
                if (swap) list.setAdapter(albums);
            } else {
                groups.set(l == null ? new ArrayList<Groups.Group>() : kind == 3 ? l.groups(Groups.ARTIST) : l.topFolders());
                count.setText(Groups.count(groups.getCount(), kind == 3 ? "artist" : "folder"));
                if (swap) list.setAdapter(groups);
            }
            if (!read) count.setText("");
        }

        static List<Track> sorted(List<Track> t, int how) {
            if (how == BY_TITLE) return t; // the library comes sorted by title
            if (how == BY_ADDED) return Groups.newestFirst(t);
            List<Track> out = new ArrayList<Track>(t);
            Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track x, Track y) { return Groups.natural(x.plainArtist(), y.plainArtist()); } });
            return out;
        }

        /** Your own playlists first, then the ones that fill themselves. */
        private final class Playlists extends BaseAdapter {
            private List<Store.Playlist> own = new ArrayList<Store.Playlist>();
            private final int[] sizes = new int[Store.AUTO.length];
            private int[] ownSizes = {};
            void fill() {
                own = new ArrayList<Store.Playlist>(a.store.playlists());
                ownSizes = new int[own.size()];
                for (int i = 0; i < ownSizes.length; i++) ownSizes[i] = library() == null ? 0 : library().find(own.get(i).keys).size();
                for (int i = 0; i < sizes.length; i++) sizes[i] = a.songsOf(i).size();
                notifyDataSetChanged();
            }
            @Override public int getCount() { return own.size() + sizes.length + 1; }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Row r = old instanceof Row ? (Row) old : new Row(a);
                final int auto = i - own.size();
                if (auto == sizes.length) {
                    r.group(null, Ic.STEPS, StepPage.NAME, StepPage.SAYS);
                    tap(r, new Runnable() { @Override public void run() { a.openStep(); } });
                    return r;
                }
                final Store.Playlist p = auto < 0 ? own.get(i) : null;
                r.group(null, p != null ? Ic.SONGS : Detail.ICONS[auto], p != null ? p.name : Store.AUTO[auto], drawnRead ? Groups.count(p != null ? ownSizes[i] : sizes[auto], "song") : " ");
                tap(r, new Runnable() { @Override public void run() { if (p != null) a.open(p); else a.openAuto(auto); } });
                return r;
            }
        }

        /** Albums three across, more on a wide window. Each row of the list holds one row of covers. */
        private final class AlbumGrid extends BaseAdapter {
            private List<Groups.Group> all = new ArrayList<Groups.Group>();
            void set(List<Groups.Group> g) { all = g; notifyDataSetChanged(); }
            private int across() { return Math.max(3, getResources().getConfiguration().screenWidthDp / 150); }
            @Override public int getCount() { int n = across(); return (all.size() + n - 1) / n; }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                int n = across();
                LinearLayout l = old instanceof LinearLayout && ((LinearLayout) old).getChildCount() == n ? (LinearLayout) old : row(n);
                for (int k = 0; k < n; k++) {
                    LinearLayout c = (LinearLayout) l.getChildAt(k);
                    int at = i * n + k;
                    c.setVisibility(at < all.size() ? VISIBLE : INVISIBLE);
                    if (at >= all.size()) continue;
                    final Groups.Group g = all.get(at);
                    ((Covers.CoverView) c.getChildAt(0)).show(g.tracks);
                    ((TextView) c.getChildAt(1)).setText(g.name);
                    ((TextView) c.getChildAt(2)).setText(g.sub);
                    c.setContentDescription(g.name + ", " + g.sub);
                    tap(c, new Runnable() { @Override public void run() { a.open(g); } });
                    hold(c, g);
                }
                return l;
            }

            private LinearLayout row(int n) {
                LinearLayout l = new LinearLayout(a);
                l.setPadding(0, 0, 0, Ui.dp(16));
                l.setClipChildren(false);
                l.setClipToPadding(false);
                for (int k = 0; k < n; k++) {
                    LinearLayout c = column(a);
                    c.addView(new Covers.CoverView(a, false, 14) {
                        @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }
                    }, new LinearLayout.LayoutParams(-1, -2));
                    c.addView(line(Ui.text(a, "", 14.5f, Ui.TEXT, Ui.MED)), under(8));
                    c.addView(line(Ui.text(a, "", 12.5f, Ui.TEXT2, Ui.REG)), under(2));
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
                    if (k > 0) p.leftMargin = Ui.dp(12);
                    l.addView(c, p);
                }
                return l;
            }
        }

        private final class GroupList extends BaseAdapter {
            private List<Groups.Group> all = new ArrayList<Groups.Group>();
            void set(List<Groups.Group> g) { all = g; notifyDataSetChanged(); }
            @Override public int getCount() { return all.size(); }
            @Override public Object getItem(int i) { return all.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Row r = old instanceof Row ? (Row) old : new Row(a);
                final Groups.Group g = all.get(i);
                if (g.kind == Groups.ARTIST) r.artist(g.tracks, g.name, g.sub); else r.group(g.tracks, iconOf(g.kind), g.name, g.sub);
                tap(r, new Runnable() { @Override public void run() { a.open(g); } });
                hold(r, g);
                return r;
            }
        }
    }

    static int iconOf(int kind) { return kind == Groups.ALBUM ? 0 : Ic.FOLDER; }

    static final class SearchPage extends Page {
        private final LinearLayout top;
        private final EditText field;
        private final ImageView clear;
        private final ListView list;
        private final LinearLayout found;
        private final TextView message;
        private final Songs songs = new Songs() {
            /** After a song that was looked up comes the rest of its album, or more by the artist; only what was found would be over after one song. */
            @Override void tapped(int i) { a.hideKeyboard(field); Track t = songs.get(i); List<Track> on = !Groups.holds(t.artist, words) && library() != null ? library().around(t) : songs; a.playAll(on, on.indexOf(t), false); }
        };
        private Library searched;
        private String words = "";
        /** Songs in which the words are sung, below the ones with such a name. */
        private final LinearLayout sung;
        private final List<Track> singers = new ArrayList<Track>();
        private int asked;

        SearchPage(final MainActivity a) {
            super(a);
            setBackground(new Backdrop());
            LinearLayout page = column(a);
            top = column(a);
            top.addView(title(a, "Search"));
            FrameLayout f = new FrameLayout(a);
            field = new EditText(a);
            field.setHint("Songs, albums, artists");
            field.setSingleLine(true);
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            Ui.fieldGlass(field, false);
            field.setPadding(Ui.dp(52), 0, Ui.dp(52), 0);
            f.addView(field, new FrameLayout.LayoutParams(-1, -2));
            ImageView glass = new ImageView(a);
            glass.setImageDrawable(new Ic(Ic.SEARCH, Ui.TEXT2));
            FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER_VERTICAL);
            gl.leftMargin = Ui.dp(18);
            f.addView(glass, gl);
            clear = icon(a, Ic.CLOSE, Ui.TEXT2, 46, "Clear the search", new Runnable() { @Override public void run() { field.setText(""); } });
            FrameLayout.LayoutParams xl = new FrameLayout.LayoutParams(Ui.dp(46), Ui.dp(46), Gravity.CENTER_VERTICAL | Gravity.END);
            xl.rightMargin = Ui.dp(4);
            f.addView(clear, xl);
            top.addView(f, under(16));
            page.addView(top, new LinearLayout.LayoutParams(-1, -2));
            list = list();
            found = column(a);
            list.addHeaderView(found, null, false);
            sung = column(a);
            list.addFooterView(sung, null, false);
            list.setAdapter(songs);
            list.setOnScrollListener(new AbsListView.OnScrollListener() { // the keyboard covers half of what was found
                @Override public void onScrollStateChanged(AbsListView v, int how) { if (how == SCROLL_STATE_TOUCH_SCROLL) a.hideKeyboard(field); }
                @Override public void onScroll(AbsListView v, int first, int shown, int all) {}
            });
            page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
            addView(page, new LayoutParams(-1, -1));
            message = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
            message.setLineSpacing(Ui.dp(4), 1f);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void onTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void afterTextChanged(Editable e) { words = e.toString(); search(); list.setSelection(0); }
            });
            field.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) { a.hideKeyboard(v); return true; } });
        }

        @Override void room(int t, int bottom) {
            super.room(t, bottom);
            top.setPadding(Ui.dp(20), t + Ui.dp(20), Ui.dp(20), Ui.dp(16));
            list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
        }

        /** From outside: another app asks what there is. */
        void look(String s) { field.setText(s); field.setSelection(field.length()); }

        void type() { field.setText(""); toTop(); }

        @Override List<Track> shown() { return songs.songs; }
        @Override void toTop() { field.requestFocus(); a.showKeyboard(field); }

        @Override void refresh() {
            if (searched != library()) search(); else { songs.notifyDataSetChanged(); marks(); }
        }

        private void search() {
            searched = library();
            clear.setVisibility(words.isEmpty() ? GONE : VISIBLE);
            List<Track> hits = Groups.search(tracks(), words);
            List<Groups.Group> groups = new ArrayList<Groups.Group>();
            if (searched != null) groups.addAll(first(Groups.named(searched.groups(Groups.ARTIST), words), 3));
            groups.addAll(first(Groups.named(a.albums(), words), 5));
            if (searched != null) for (Groups.Group g : first(Groups.named(searched.groups(Groups.FOLDER), words), 3)) if (!g.id.equals(Groups.ROOT)) groups.add(g);
            List<Store.Playlist> own = new ArrayList<Store.Playlist>();
            for (Store.Playlist p : a.store.playlists()) if (Groups.holds(p.name, words) && own.size() < 3) own.add(p);
            found.removeAllViews();
            message.setVisibility(VISIBLE);
            if (hits.isEmpty() && own.isEmpty() && groups.isEmpty()) {
                message.setText(words.trim().isEmpty() ? "Type part of a name, or some words from the lyrics. Accents and capitals don’t matter." : "Nothing on this phone matches “" + words.trim() + "”.");
                found.addView(message, under(4));
            }
            for (final Store.Playlist p : own) {
                Row r = new Row(a);
                r.group(null, Ic.SONGS, p.name, "Playlist, " + Groups.count(searched == null ? 0 : searched.find(p.keys).size(), "song"));
                tap(r, new Runnable() { @Override public void run() { a.open(p); } });
                found.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
            for (final Groups.Group g : groups) {
                Row r = new Row(a);
                if (g.kind == Groups.ARTIST) r.artist(g.tracks, g.name, g.sub); else r.group(g.tracks, iconOf(g.kind), g.name, (g.kind == Groups.FOLDER ? "Folder, " : "Album, ") + g.sub);
                tap(r, new Runnable() { @Override public void run() { a.open(g); } });
                found.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
            if (!hits.isEmpty() && !(groups.isEmpty() && own.isEmpty())) {
                TextView h = Ui.kicker(a, "Songs", false);
                h.setPadding(0, Ui.dp(18), 0, Ui.dp(8));
                found.addView(h);
            }
            songs.set(hits);
            sing(hits);
        }

        private static final java.util.concurrent.ExecutorService LOOKING = java.util.concurrent.Executors.newSingleThreadExecutor();

        /** Looks through the words of all songs, away from the screen, once he stops typing for a moment. */
        private void sing(final List<Track> named) {
            final int mine = ++asked;
            final String look = Sung.look(words);
            final Library l = searched;
            sung.removeAllViews();
            singers.clear();
            if (look == null || l == null) return;
            final List<String> first = new ArrayList<String>(a.store.favorites());
            first.addAll(a.store.played(true));
            postDelayed(new Runnable() { @Override public void run() {
                if (mine != asked) return;
                LOOKING.execute(new Runnable() { @Override public void run() {
                    final List<Sung.Hit> hits = Sung.search(Known.get(a).sung(look, 500), look, l, named, first);
                    post(new Runnable() { @Override public void run() { if (mine == asked) sang(hits); } });
                } });
            } }, 150);
        }

        private void sang(final List<Sung.Hit> hits) {
            if (hits.isEmpty()) return;
            message.setVisibility(GONE);
            TextView h = Ui.kicker(a, "In the lyrics", false);
            h.setPadding(0, Ui.dp(songs.songs.isEmpty() && found.getChildCount() < 2 ? 0 : 22), 0, Ui.dp(8));
            sung.addView(h);
            for (Sung.Hit x : hits) singers.add(x.song);
            for (int i = 0; i < hits.size(); i++) {
                final Sung.Hit x = hits.get(i);
                Row r = new Row(a);
                sung.addView(r, new LinearLayout.LayoutParams(-1, -2));
                tap(r, new Runnable() { @Override public void run() { a.hideKeyboard(field); List<Track> on = library() == null ? singers : library().around(x.song); a.playFrom(on, on.indexOf(x.song), Math.max(0, x.ms - 2000)); } });
            }
            lines = hits;
            marks();
        }
        private List<Sung.Hit> lines;

        /** Which of the rows with lyrics is playing. */
        private void marks() {
            Track now = player() == null ? null : player().current();
            for (int i = 0; i < singers.size(); i++) {
                final Sung.Hit x = lines.get(i);
                Row r = (Row) sung.getChildAt(i + 1);
                boolean on = now != null && now.id == x.song.id;
                r.song(x.song, on, player() != null && player().playing(), new Runnable() { @Override public void run() { Menus.song(a, x.song, null, -1); } });
                r.sub.setSingleLine(false);
                r.sub.setMaxLines(Ui.lines(r.sub, 2));
                r.sub.setText("“" + x.line + "”");
                if (!on && x.ms >= 0) r.end.setText(Groups.time(x.ms));
                r.setContentDescription(x.song.title + ", " + x.song.artist + ", sings: " + x.line);
            }
        }

        private static List<Groups.Group> first(List<Groups.Group> g, int n) { return g.subList(0, Math.min(n, g.size())); }
    }
}
