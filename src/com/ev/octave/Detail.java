package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.util.List;

/** One album, artist, folder or playlist: what it is, Play and Shuffle, and its songs. */
final class Detail extends Page {
    static final int[] ICONS = {Ic.HEART, Ic.PLUS, Ic.BARS, Ic.CLOCK};

    /** Exactly one of these says what is on show: a group's kind and id, a playlist, or an automatic list. */
    private final int kind;
    private final String id;
    private final Store.Playlist playlist;
    private final int auto;

    private final ListView list;
    private final LinearLayout head, buttons;
    private final Covers.CoverView cover;
    private final ImageView options;
    private final TextView name, sub, empty;
    private List<Track> now;
    private final Songs songs = new Songs() {
        @Override public View getView(int i, View old, android.view.ViewGroup parent) {
            View v = super.getView(i, old, parent);
            if (kind != Groups.ALBUM) return v;
            Track t = songs.get(i), now = player() == null ? null : player().current();
            ((Row) v).number(i + 1, t.with != null ? "with " + t.with : t.artist.equals(whose) ? "" : t.artist, now != null && now.id == t.id);
            return v;
        }
        @Override void menu(int i) { Menus.song(a, songs.get(i), playlist, i); }
        /** On an artist's own page only who sings along; the songs of others at its end say it all. */
        @Override String by(int i) { Track t = songs.get(i); return kind != Groups.ARTIST || i >= own ? t.artist : t.with == null ? t.main() : "with " + t.with; }
    };
    /** The album's artist. */
    private String whose = "";
    /** How many songs are the artist's own; the rest are with others. */
    private int own;
    /** The folders in this folder, above its songs, and whether they are shown. */
    private List<Groups.Group> inside = java.util.Collections.emptyList();
    private boolean open = true;

    Detail(MainActivity a, Groups.Group g) { this(a, g.kind, g.id, null, -1); }
    Detail(MainActivity a, Store.Playlist p) { this(a, -1, null, p, -1); }
    Detail(MainActivity a, int auto) { this(a, -1, null, null, auto); }

    private Detail(final MainActivity a, int kind, String id, final Store.Playlist playlist, int auto) {
        super(a);
        this.kind = kind;
        this.id = id;
        this.playlist = playlist;
        this.auto = auto;
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        list = list();
        head = column(a);
        LinearLayout bar = new LinearLayout(a);
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.addView(back);
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        if (playlist != null) {
            ImageView more = icon(a, Ic.MORE, Ui.TEXT, 46, "Playlist options", new Runnable() { @Override public void run() { Menus.playlist(a, playlist); } });
            more.setBackground(Ui.glassCircle());
            bar.addView(more);
        }
        options = icon(a, Ic.MORE, Ui.TEXT, 46, kind == Groups.ALBUM ? "Album options" : kind == Groups.ARTIST ? "Artist options" 
            : kind == Groups.FOLDER ? "Folder options" : "List options", new Runnable() { @Override public void run() {
            if (Detail.this.auto >= 0) { Menus.auto(a, Store.AUTO[Detail.this.auto], now); return; }
            Groups.Group g = library() == null ? null : library().group(Detail.this.kind, Detail.this.id);
            if (g != null) Menus.group(a, g, true);
        } });
        options.setBackground(Ui.glassCircle());
        options.setVisibility(GONE);
        bar.addView(options);
        head.addView(bar);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        cover = kind == Groups.FOLDER ? null : new Covers.CoverView(a, true, 12).standing();
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(118), Ui.dp(118));
        cl.rightMargin = Ui.dp(18);
        row.addView(cover == null ? folderTile() : cover, cl);
        LinearLayout words = column(a);
        words.addView(Ui.kicker(a, playlist != null || auto >= 0 ? "Playlist" : kind == Groups.ALBUM ? "Album" : kind == Groups.ARTIST ? "Artist" : "Folder", false));
        name = Ui.text(a, "", 24, Ui.TEXT, Ui.REG);
        name.setMaxLines(3);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setAccessibilityHeading(true);
        words.addView(name, under(7));
        sub = Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG);
        sub.setMaxLines(2);
        words.addView(sub, under(6));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(row, under(18));
        buttons = new LinearLayout(a);
        TextView play = Ui.primary(a, "Play"), shuffle = Ui.outline(a, "Shuffle", Ui.TEXT);
        Ui.oneLine(play, 0.6f);
        Ui.oneLine(shuffle, 0.6f);
        tap(play, new Runnable() { @Override public void run() { a.playAll(now, 0, false); } });
        tap(shuffle, new Runnable() { @Override public void run() { a.playAll(now, -1, true); } });
        buttons.addView(play, new LinearLayout.LayoutParams(0, Ui.dp(54), 1f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, Ui.dp(54), 1f);
        sl.leftMargin = Ui.dp(14);
        buttons.addView(shuffle, sl);
        LinearLayout.LayoutParams bl = under(22);
        bl.bottomMargin = Ui.dp(12);
        head.addView(buttons, bl);
        empty = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
        empty.setLineSpacing(Ui.dp(4), 1f);
        head.addView(empty, under(24));
        list.addHeaderView(head, null, false);
        list.setAdapter(kind == Groups.FOLDER ? new FolderList() : kind == Groups.ARTIST ? new ArtistList() : songs);
        addView(list, new LayoutParams(-1, -1));
    }

    @Override List<Track> shown() { return songs.songs; }
    boolean shows(Store.Playlist p) { return playlist == p; }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
        head.setPadding(0, top + Ui.dp(14), 0, 0);
    }

    @Override void refresh() {
        String n, s = null;
        int folders = 0;
        if (playlist != null) {
            n = playlist.name;
            now = library() == null ? new java.util.ArrayList<Track>() : library().find(playlist.keys);
        } else if (auto >= 0) {
            n = Store.AUTO[auto];
            now = a.songsOf(auto);
            options.setVisibility(now.isEmpty() ? GONE : VISIBLE);
        } else {
            Groups.Group g = library() == null ? null : library().group(kind, id);
            if (g == null) { // its last song is gone from the phone
                post(new Runnable() { @Override public void run() { a.drop(Detail.this); } });
                return;
            }
            n = g.name;
            options.setVisibility(VISIBLE);
            whose = g.sub;
            int comma = g.sub.indexOf(", ");
            s = kind == Groups.ALBUM ? g.sub : kind == Groups.ARTIST && comma > 0 ? g.sub.substring(0, comma) : null; // "2 albums"
            inside = g.inside;
            folders = g.folders;
            now = g.songs();
            own = g.tracks.size();
        }
        long ms = 0;
        for (Track t : now) ms += t.durationMs;
        name.setText(n);
        sub.setText((s == null ? "" : s + "\n") + (folders == 0 ? "" : Groups.count(folders, "folder") + ", ") + Groups.count(now.size(), "song") + (now.isEmpty() ? "" : ", " + Groups.minutes(ms)));
        if (cover != null) { if (kind == Groups.ALBUM && !now.isEmpty()) cover.show(now); else cover.show(now.isEmpty() ? null : now.get(0)); }
        buttons.setVisibility(now.isEmpty() ? GONE : VISIBLE);
        empty.setVisibility(now.isEmpty() ? VISIBLE : GONE);
        empty.setText(playlist != null ? "Nothing in here yet. Add songs from the menu next to each one."
            : auto == 0 ? "Tap the heart on a song you like and it shows up here."
            : auto == 1 ? "New music shows up here." : "Songs show up here once you have listened to them.");
        songs.set(now);
    }

    /** The artist's songs, and under a heading those of others that they are on. */
    private final class ArtistList extends BaseAdapter {
        ArtistList() { songs.registerDataSetObserver(new android.database.DataSetObserver() { @Override public void onChanged() { notifyDataSetChanged(); } }); }
        private boolean more() { return own < songs.getCount(); }
        @Override public int getCount() { return songs.getCount() + (more() ? 1 : 0); }
        @Override public Object getItem(int i) { return i; }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return more() && i == own ? 1 : 0; }
        @Override public boolean areAllItemsEnabled() { return !more(); }
        @Override public boolean isEnabled(int i) { return getItemViewType(i) == 0; }
        @Override public View getView(int i, View old, android.view.ViewGroup parent) {
            if (getItemViewType(i) == 0) return songs.getView(more() && i > own ? i - 1 : i, old, parent);
            LinearLayout l = old instanceof LinearLayout ? (LinearLayout) old : new LinearLayout(a);
            if (l.getChildCount() == 0) {
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setMinimumHeight(Ui.dp(50));
                l.setPadding(0, Ui.dp(12), 0, 0);
                TextView head = line(Ui.text(a, "With others", 15, Ui.MINT, Ui.MED));
                head.setAccessibilityHeading(true);
                l.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
                l.addView(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG));
            }
            ((TextView) l.getChildAt(1)).setText(Groups.count(songs.getCount() - own, "song"));
            return l;
        }
    }

    /** The folder's picture, as large as a cover. */
    private View folderTile() {
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(Ic.FOLDER, Ui.TEXT));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(0x1AFFFFFF);
        d.setCornerRadius(Ui.dp(14));
        iv.setBackground(d);
        int pad = Ui.dp(36);
        iv.setPadding(pad, pad, pad, pad);
        return iv;
    }

    /** The folders in this one, which fold away under their number, then the songs of all of them. */
    private final class FolderList extends BaseAdapter {
        private static final int ROW = 0, FOLD = 1, COUNT = 2;

        FolderList() { songs.registerDataSetObserver(new android.database.DataSetObserver() { @Override public void onChanged() { notifyDataSetChanged(); } }); }

        /** The rows above the songs. */
        private int lead() { return inside.isEmpty() ? 0 : 2 + (open ? inside.size() : 0); }
        @Override public int getCount() { return lead() + songs.getCount(); }
        @Override public Object getItem(int i) { return i; }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) { int n = lead(); return i >= n ? ROW : i == 0 ? FOLD : i == n - 1 ? COUNT : ROW; }
        /** The list draws no lines beside rows that are not enabled. */
        @Override public boolean areAllItemsEnabled() { return inside.isEmpty(); }
        @Override public boolean isEnabled(int i) { return getItemViewType(i) == ROW; }

        @Override public View getView(int i, View old, android.view.ViewGroup parent) {
            int type = getItemViewType(i), n = lead();
            if (type == FOLD) return fold(old instanceof LinearLayout ? (LinearLayout) old : null);
            if (type == COUNT) {
                LinearLayout l = old instanceof LinearLayout ? (LinearLayout) old : new LinearLayout(a);
                if (l.getChildCount() == 0) {
                    l.setGravity(Gravity.CENTER_VERTICAL);
                    l.setMinimumHeight(Ui.dp(48));
                    l.addView(line(Ui.text(a, "", 14, Ui.TEXT2, Ui.REG)), new LinearLayout.LayoutParams(0, -2, 1f));
                }
                ((TextView) l.getChildAt(0)).setText(Groups.count(songs.getCount(), "song"));
                return l;
            }
            if (i >= n) return songs.getView(i - n, old, parent);
            Row r = old instanceof Row ? (Row) old : new Row(a);
            final Groups.Group g = inside.get(i - 1);
            r.group(null, Ic.FOLDER, g.name, g.sub);
            r.slim(Lines.last(g.sub));
            tap(r, new Runnable() { @Override public void run() { a.open(g); } });
            hold(r, g); // the row can have been a song's
            return r;
        }

        private View fold(LinearLayout l) {
            if (l == null) {
                l = new LinearLayout(a);
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setMinimumHeight(Ui.dp(50));
                l.addView(line(Ui.text(a, "", 15, Ui.MINT, Ui.MED)), new LinearLayout.LayoutParams(0, -2, 1f));
                l.addView(new ImageView(a), new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
                tap(l, new Runnable() { @Override public void run() { open = !open; notifyDataSetChanged(); } });
            }
            String many = Groups.count(inside.size(), "folder");
            ((TextView) l.getChildAt(0)).setText(many);
            ((ImageView) l.getChildAt(1)).setImageDrawable(new Ic(open ? Ic.UP : Ic.DOWN, Ui.TEXT2));
            l.setContentDescription(many + (open ? ", shown. Hides them" : ", hidden. Shows them"));
            return l;
        }
    }
}
