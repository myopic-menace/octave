package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.util.List;

/** One album, artist, folder or playlist: what it is, Play and Shuffle, and its songs. */
final class Detail extends Page {
    static final String[] AUTO = {"Favorites", "Recently added", "Most played", "Recently played"};
    static final int[] ICONS = {Ic.HEART, Ic.PLUS, Ic.BARS, Ic.CLOCK};

    /** Exactly one of these says what is on show: a group's kind and id, a playlist, or an automatic list. */
    private final int kind;
    private final String id;
    private final Store.Playlist playlist;
    private final int auto;

    private final ListView list;
    private final LinearLayout head, buttons;
    private final Covers.CoverView cover;
    private final TextView name, sub, empty;
    private List<Track> now;
    private final Songs songs = new Songs() {
        @Override void menu(int i) { Menus.song(a, songs.get(i), playlist, i); }
    };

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
        head.addView(bar);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        cover = new Covers.CoverView(a, true, 12).standing();
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(118), Ui.dp(118));
        cl.rightMargin = Ui.dp(18);
        row.addView(cover, cl);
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
        list.setAdapter(songs);
        addView(list, new LayoutParams(-1, -1));
    }

    boolean shows(Store.Playlist p) { return playlist == p; }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
        head.setPadding(0, top + Ui.dp(14), 0, 0);
    }

    @Override void refresh() {
        String n, s = null;
        if (playlist != null) {
            n = playlist.name;
            now = library() == null ? new java.util.ArrayList<Track>() : library().find(playlist.keys);
        } else if (auto >= 0) {
            n = AUTO[auto];
            now = a.songsOf(auto);
        } else {
            Groups.Group g = null;
            for (Groups.Group x : kind == Groups.ALBUM ? a.albums() : Groups.by(kind, tracks())) if (x.id.equals(id)) g = x;
            if (g == null) { // its last song is gone from the phone
                post(new Runnable() { @Override public void run() { a.drop(Detail.this); } });
                return;
            }
            n = g.name;
            s = kind == Groups.ALBUM ? g.sub : null;
            now = g.tracks;
        }
        long ms = 0;
        for (Track t : now) ms += t.durationMs;
        name.setText(n);
        sub.setText((s == null ? "" : s + "\n") + Groups.count(now.size(), "song") + (now.isEmpty() ? "" : ", " + Groups.count((int) Math.max(1, ms / 60000), "minute")));
        cover.show(now.isEmpty() ? null : now.get(0));
        buttons.setVisibility(now.isEmpty() ? GONE : VISIBLE);
        empty.setVisibility(now.isEmpty() ? VISIBLE : GONE);
        empty.setText(playlist != null ? "Nothing in here yet. Add songs from the menu next to each one."
            : auto == 0 ? "Tap the heart on a song you like and it shows up here."
            : auto == 1 ? "New music shows up here." : "Songs show up here once you have listened to them.");
        songs.set(now);
    }
}
