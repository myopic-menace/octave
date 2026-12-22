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

/** The Library, Playlists and Search tabs. */
final class Tabs {
    private Tabs() {}

    static final int BY_TITLE = 0, BY_ARTIST = 1, BY_ADDED = 2;
    static final String[] ORDERS = {"By title", "By artist", "Newest first"};

    static final class LibraryPage extends Page {
        private static final String[] KINDS = {"Songs", "Albums", "Artists", "Folders"};
        private final ListView list;
        private final LinearLayout head, tools;
        private final TextView count, order;
        private final Songs songs = new Songs();
        private final GroupList groups = new GroupList();
        private final int[] scrolled = new int[KINDS.length];
        private int kind = 0;
        private Library drawn;
        private int drawnOrder = -1, drawnKind = -1;

        LibraryPage(final MainActivity a) {
            super(a);
            setBackground(new Backdrop());
            list = list();
            head = column(a);
            head.addView(title(a, "Library"));
            final Ui.Seg seg = new Ui.Seg(a);
            for (int i = 0; i < KINDS.length; i++) {
                final int n = i;
                tap(seg.add(KINDS[i]), new Runnable() { @Override public void run() { seg.choose(n, true); show(n); } });
            }
            seg.choose(0, false);
            head.addView(seg, under(14));
            tools = new LinearLayout(a);
            tools.setGravity(Gravity.CENTER_VERTICAL);
            tools.setMinimumHeight(Ui.dp(44)); // the same with and without the order button
            count = line(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG));
            tools.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
            order = Ui.text(a, "", 13.5f, Ui.MINT_SOFT, Ui.MED);
            order.setGravity(Gravity.CENTER);
            order.setMinHeight(Ui.dp(44));
            tap(order, new Runnable() { @Override public void run() { Menus.order(a); } });
            tools.addView(order);
            head.addView(tools, under(6));
            list.addHeaderView(head, null, false);
            list.setAdapter(songs);
            addView(list, new LayoutParams(-1, -1));
        }

        @Override void room(int top, int bottom) {
            super.room(top, bottom);
            list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
            head.setPadding(0, top + Ui.dp(20), 0, 0);
        }

        @Override void toTop() { list.smoothScrollToPosition(0); }

        private void show(int k) {
            if (k == kind) return;
            scrolled[kind] = list.getFirstVisiblePosition();
            kind = k;
            refresh();
            list.setSelection(scrolled[k]);
        }

        @Override void refresh() {
            Library l = library();
            if (l == drawn && a.order() == drawnOrder && kind == drawnKind) { // only the playing song can have changed
                if (kind == 0) songs.notifyDataSetChanged();
                return;
            }
            drawn = l;
            drawnOrder = a.order();
            boolean swap = kind != drawnKind;
            drawnKind = kind;
            order.setVisibility(kind == 0 && !tracks().isEmpty() ? VISIBLE : GONE);
            order.setText(ORDERS[a.order()]);
            if (kind == 0) {
                songs.set(sorted(tracks(), a.order()));
                count.setText(Groups.count(songs.getCount(), "song"));
                if (swap) list.setAdapter(songs);
            } else {
                groups.set(kind == 1 ? a.albums() : Groups.by(kind == 2 ? Groups.ARTIST : Groups.FOLDER, tracks()));
                count.setText(Groups.count(groups.getCount(), kind == 1 ? "album" : kind == 2 ? "artist" : "folder"));
                if (swap) list.setAdapter(groups);
            }
        }

        static List<Track> sorted(List<Track> t, int how) {
            if (how == BY_TITLE) return t; // the library comes sorted by title
            if (how == BY_ADDED) return Groups.newestFirst(t);
            List<Track> out = new ArrayList<Track>(t);
            Collections.sort(out, new Comparator<Track>() { @Override public int compare(Track x, Track y) { return x.artist.compareToIgnoreCase(y.artist); } });
            return out;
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
                r.group(g.tracks.get(0), iconOf(g.kind), g.name, g.sub);
                tap(r, new Runnable() { @Override public void run() { a.open(g); } });
                return r;
            }
        }
    }

    static int iconOf(int kind) { return kind == Groups.ALBUM ? 0 : kind == Groups.ARTIST ? Ic.PERSON : Ic.FOLDER; }

    static final class PlaylistsPage extends Page {
        private final ScrollView scroll;
        private final LinearLayout body, auto, own;
        private final TextView none;

        PlaylistsPage(final MainActivity a) {
            super(a);
            setBackground(new Backdrop());
            scroll = new ScrollView(a);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(OVER_SCROLL_NEVER);
            body = column(a);
            LinearLayout head = new LinearLayout(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(title(a, "Playlists"), new LinearLayout.LayoutParams(0, -2, 1f));
            ImageView add = icon(a, Ic.PLUS, Ui.TEXT, 46, "New playlist", new Runnable() { @Override public void run() { Menus.newPlaylist(a, null); } });
            add.setBackground(Ui.glassCircle());
            head.addView(add);
            body.addView(head);
            auto = Ui.glassList(a);
            body.addView(auto, under(20));
            TextView h = Ui.h2(a, "Your playlists", 14.5f);
            h.setAccessibilityHeading(true);
            body.addView(h, under(26));
            own = Ui.glassList(a);
            body.addView(own, under(16));
            none = Ui.text(a, "Tap the plus to make one, or add a song from its menu.", 15, Ui.TEXT2, Ui.REG);
            none.setLineSpacing(Ui.dp(4), 1f);
            body.addView(none, under(12));
            scroll.addView(body);
            addView(scroll, new LayoutParams(-1, -1));
        }

        @Override void room(int top, int bottom) {
            super.room(top, bottom);
            body.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), bottom + Ui.dp(20));
        }

        @Override void toTop() { scroll.smoothScrollTo(0, 0); }

        @Override void refresh() {
            auto.removeAllViews();
            own.removeAllViews();
            for (int k = 0; k < Detail.AUTO.length; k++) {
                final int n = k;
                row(auto, Detail.ICONS[k], Detail.AUTO[k], a.songsOf(k).size(), new Runnable() { @Override public void run() { a.openAuto(n); } });
            }
            List<Store.Playlist> all = a.store.playlists();
            own.setVisibility(all.isEmpty() ? GONE : VISIBLE);
            none.setVisibility(all.isEmpty() ? VISIBLE : GONE);
            for (final Store.Playlist p : all) {
                int here = library() == null ? 0 : library().find(p.keys).size();
                row(own, Ic.SONGS, p.name, here, new Runnable() { @Override public void run() { a.open(p); } });
            }
        }

        private void row(LinearLayout to, int icon, String name, int count, Runnable r) {
            Row v = new Row(a);
            v.group(null, icon, name, Groups.count(count, "song"));
            tap(v, r);
            to.addView(v, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    static final class SearchPage extends Page {
        private final LinearLayout top;
        private final EditText field;
        private final ImageView clear;
        private final ListView list;
        private final LinearLayout found;
        private final TextView message;
        private final Songs songs = new Songs();
        private Library searched;
        private String words = "";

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
            list.setAdapter(songs);
            page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
            addView(page, new LayoutParams(-1, -1));
            message = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
            message.setLineSpacing(Ui.dp(4), 1f);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void onTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void afterTextChanged(Editable e) { words = e.toString(); search(); }
            });
            field.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) { a.hideKeyboard(v); return true; } });
        }

        @Override void room(int t, int bottom) {
            super.room(t, bottom);
            top.setPadding(Ui.dp(20), t + Ui.dp(20), Ui.dp(20), Ui.dp(16));
            list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
        }

        @Override void toTop() { field.requestFocus(); a.showKeyboard(field); }

        @Override void refresh() {
            if (searched != library()) search(); else songs.notifyDataSetChanged();
        }

        private void search() {
            searched = library();
            clear.setVisibility(words.isEmpty() ? GONE : VISIBLE);
            List<Track> hits = Groups.search(tracks(), words);
            List<Groups.Group> groups = new ArrayList<Groups.Group>();
            groups.addAll(first(Groups.named(Groups.by(Groups.ARTIST, tracks()), words), 3));
            groups.addAll(first(Groups.named(a.albums(), words), 5));
            found.removeAllViews();
            if (hits.isEmpty()) {
                message.setText(words.trim().isEmpty() ? "Type part of a name. Accents and capitals don’t matter." : "Nothing on this phone matches “" + words.trim() + "”.");
                found.addView(message, under(4));
            }
            for (final Groups.Group g : groups) {
                Row r = new Row(a);
                r.group(g.tracks.get(0), iconOf(g.kind), g.name, (g.kind == Groups.ALBUM ? "Album, " : "") + g.sub);
                tap(r, new Runnable() { @Override public void run() { a.open(g); } });
                found.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
            if (!groups.isEmpty()) {
                TextView h = Ui.h2(a, "Songs", 14.5f);
                h.setPadding(0, Ui.dp(18), 0, Ui.dp(8));
                found.addView(h);
            }
            songs.set(hits);
        }

        private static List<Groups.Group> first(List<Groups.Group> g, int n) { return g.subList(0, Math.min(n, g.size())); }
    }
}
