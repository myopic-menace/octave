package com.ev.octave;

import android.graphics.*;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Everything that opens in a sheet. */
final class Menus {
    private Menus() {}

    private static Sheet show(MainActivity a, View v) { return Sheet.show(a, a.host, v, a.screen); }

    private static View row(final MainActivity a, int icon, String label, String sub, int color, final Runnable r) {
        return Sheet.row(a, icon, label, sub, color, new View.OnClickListener() { @Override public void onClick(View v) { Sheet.dismissCurrent(); r.run(); } });
    }

    private static View pick(MainActivity a, String label, boolean on, final Runnable r) {
        return Sheet.choice(a, label, null, on, new View.OnClickListener() { @Override public void onClick(View v) { Sheet.dismissCurrent(); r.run(); } });
    }

    static void headphones(MainActivity a) {
        a.headphoneCard = new HeadphoneCard(a);
        show(a, a.headphoneCard);
    }

    /** from and at: the playlist the song is shown in, and its place there; otherwise null and -1. */
    static void song(final MainActivity a, final Track t, final Store.Playlist from, final int at) {
        final PlayerService p = a.player;
        if (p == null) return;
        final List<Long> one = Collections.singletonList(t.id);
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, t.title));
        final boolean fav = p.favorite(t);
        Runnable next = new Runnable() { @Override public void run() { p.playNext(one); Ui.toast(a, "Plays next"); } }, last = new Runnable() { @Override public void run() { p.addLast(one); Ui.toast(a, "Added to the queue"); } };
        if (t.opened()) { // the rest is for songs in the library
            l.addView(row(a, Ic.NEXT, "Play next", null, Ui.TEXT, next));
            l.addView(row(a, Ic.LIST, "Add to the queue", null, Ui.TEXT, last));
            show(a, l);
            return;
        }
        Lines.Buttons b = new Lines.Buttons(a);
        b.add(Ic.NEXT, "Next", "Play next", false, next);
        b.add(Ic.LIST, "Queue", "Add to the queue", false, last);
        b.add(Ic.PLUS, "Playlist", "Add to a playlist", false, new Runnable() { @Override public void run() { addTo(a, one(t), ""); } });
        b.add(Ic.HEART, "Favorite", fav ? "Remove from favorites" : "Add to favorites", fav, new Runnable() { @Override public void run() { p.setFavorite(t, !fav); } });
        l.addView(b);
        l.addView(Lines.leave(a, Ic.SPARK, "Play songs like this", null, new Runnable() { @Override public void run() { a.playLike(t); } }));
        if (!t.album.equals("Unknown album")) l.addView(Lines.leave(a, Ic.DISC, "Album", t.album, new Runnable() { @Override public void run() { a.openGroup(Groups.ALBUM, t); } }));
        l.addView(Lines.leave(a, Ic.PERSON, "Artist", t.main(), new Runnable() { @Override public void run() { a.openGroup(Groups.ARTIST, t); } }));
        if (from != null) l.addView(Lines.leave(a, Ic.MINUS, "Remove from this playlist", null, new Runnable() { @Override public void run() {
            // songs that are missing from the phone are in the playlist but not on screen, so count only those on show
            List<String> keys = new ArrayList<String>(from.keys);
            int seen = -1, place = 0;
            while (place < keys.size() && !(p.library().find(keys.get(place)) != null && ++seen == at)) place++;
            if (place == keys.size()) return;
            final String gone = keys.remove(place);
            final int was = place;
            a.store.setSongs(from, keys);
            a.refresh();
            a.note.show("“" + t.title + "” is out of " + from.name, new Runnable() { @Override public void run() {
                if (a.store.playlist(from.id) == null) return;
                List<String> back = new ArrayList<String>(from.keys);
                back.add(Math.min(was, back.size()), gone);
                a.store.setSongs(from, back);
                a.refresh();
            } });
        } }));
        List<View> less = new ArrayList<View>();
        if (!p.toneFailed()) {
            int[] own = p.songSound(t);
            String name = own == null ? null : Tone.name(own, p.mine());
            less.add(Lines.leave(a, Ic.TUNE, "Sound for this song", own == null ? "Usual" : name == null ? "Its own" : name, new Runnable() { @Override public void run() { soundFor(a, t); } }));
        }
        if (p.library() != null) less.add(apartRow(a, t));
        less.add(row(a, Ic.TRASH, "Delete from this phone", null, Ui.LOW, new Runnable() { @Override public void run() { a.delete(one(t)); } }));
        Lines.more(a, l, p.toneFailed() ? "Leave out, delete" : "Sound, leave out, delete", less.toArray(new View[0]));
        show(a, l);
    }

    private static List<Track> one(Track t) { return Collections.singletonList(t); }

    /** Which sound stays with a song on the headphones of now: the ready-made ones and the person's own. */
    private static void soundFor(final MainActivity a, final Track t) {
        final PlayerService p = a.player;
        if (p == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Sound for this song"));
        l.addView(Sheet.label(a, Output.name(p.output())));
        int[] own = p.songSound(t);
        String chosen = own == null ? null : Tone.name(own, p.mine());
        Lines.Pills w = new Lines.Pills(a);
        w.add("Your usual sound", own == null, hearing(a, t, null));
        for (int i = 0; i < Tone.NAMES.length; i++) if (Tone.offers(i, Output.name(p.output())) || Tone.NAMES[i].equals(chosen)) w.add(Tone.NAMES[i], Tone.NAMES[i].equals(chosen), hearing(a, t, Tone.SOUNDS[i]));
        for (Tone.Mine m : p.mine()) w.add(m.name, m.name.equals(chosen), hearing(a, t, m.levels));
        if (own != null && chosen == null) w.add("Its own", true, hearing(a, t, own)); // a saved sound that is gone or was changed since
        l.addView(w);
        show(a, l);
    }

    private static Runnable hearing(final MainActivity a, final Track t, final int[] levels) {
        return new Runnable() { @Override public void run() {
            if (a.player == null) return;
            a.player.setSongSound(t, levels);
            if (levels != null && !a.player.toneOn()) Ui.toast(a, "Turn the equalizer on to hear it");
        } };
    }

    /** name: what a new playlist is called at first, such as the album that goes into it. */
    static void addTo(final MainActivity a, final List<Track> songs, final String name) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Add to a playlist"));
        ImageView plus = new ImageView(a);
        plus.setImageDrawable(new Ic(Ic.PLUS, Ui.MINT));
        android.graphics.drawable.GradientDrawable tile = new android.graphics.drawable.GradientDrawable();
        tile.setColor(0x1FBAF8F0);
        tile.setCornerRadius(Ui.dp(10));
        plus.setBackground(tile);
        int pad = Ui.dp(12);
        plus.setPadding(pad, pad, pad, pad);
        l.addView(pictured(a, plus, "New playlist", null, new Runnable() { @Override public void run() { newPlaylist(a, songs, name); } }));
        Library lib = a.player == null ? null : a.player.library();
        List<Store.Playlist> all = new ArrayList<Store.Playlist>(a.store.playlists());
        Store.Playlist last = a.store.playlist(a.prefs().getLong("addedTo", -1));
        if (last != null && all.remove(last)) all.add(0, last); // songs often go into the same one, one after the other
        for (final Store.Playlist p : all) {
            boolean all_ = true;
            for (Track t : songs) all_ &= p.keys.contains(t.key);
            List<Track> in = lib == null ? new ArrayList<Track>() : lib.find(p.keys);
            l.addView(pictured(a, Covers.of(a, in, 46), p.name, all_ ? songs.size() == 1 ? "Already has this song" : "Already has all of these" : Groups.count(in.size(), "song"), new Runnable() { @Override public void run() { add(a, p, songs, false); } }));
        }
        show(a, l);
    }

    /** A row with a picture in front instead of an icon. */
    private static View pictured(MainActivity a, View picture, String label, String sub, Runnable r) {
        LinearLayout v = (LinearLayout) row(a, 0, label, sub, Ui.TEXT, r);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(46));
        p.rightMargin = Ui.dp(14);
        v.addView(picture, 0, p);
        return v;
    }

    /** What the playlist has already is left out. fresh: it was made for these songs, and goes away again with Undo. */
    private static void add(final MainActivity a, final Store.Playlist p, List<Track> songs, final boolean fresh) {
        final java.util.Set<String> keys = new java.util.LinkedHashSet<String>();
        for (Track t : songs) if (!p.keys.contains(t.key)) keys.add(t.key);
        int had = songs.size() - keys.size();
        a.store.add(p, new ArrayList<String>(keys));
        a.prefs().edit().putLong("addedTo", p.id).apply();
        a.picks.end();
        a.refresh();
        if (keys.isEmpty()) { if (!songs.isEmpty()) Ui.toast(a, p.name + " already has " + (songs.size() == 1 ? "this song" : "all of these")); return; }
        String said = (songs.size() == 1 ? "Added to " : Groups.count(keys.size(), "song") + " added to ") + p.name;
        a.note.show(said, had == 0 ? null : had == 1 ? "1 was already there" : Groups.number(had) + " were already there", new Runnable() { @Override public void run() {
            if (a.store.playlist(p.id) == null) return;
            List<String> left = new ArrayList<String>(p.keys);
            left.removeAll(keys); // none of them was there before
            if (fresh && left.isEmpty()) { a.store.delete(p); a.dropPlaylist(p); } else a.store.setSongs(p, left);
            a.refresh();
        } });
        if (a.front() instanceof PlayerPage) Ui.toast(a, said); // it covers the note
    }

    interface Name { void named(String s); }

    private static void ask(final MainActivity a, String head, String was, String action, final Name then) {
        LinearLayout l = Page.column(a);
        l.addView(Ui.h2(a, head, 16));
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setHint("Name");
        e.setText(was);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        Ui.underline(e);
        l.addView(e, Page.under(14));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView no = Ui.oneLine(Ui.quiet(a, "Cancel"), 0.6f), yes = Ui.oneLine(Ui.primary(a, action), 0.6f);
        no.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        yes.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        final boolean[] over = {false}; // Enter on a keyboard tells twice, when it goes down and when it comes up
        final Runnable done = new Runnable() { @Override public void run() {
            if (over[0]) return;
            String s = e.getText().toString().trim();
            if (s.isEmpty()) { e.requestFocus(); return; }
            over[0] = true;
            a.hideKeyboard(e);
            Sheet.dismissCurrent();
            then.named(s);
        } };
        Page.tap(no, new Runnable() { @Override public void run() { a.hideKeyboard(e); Sheet.dismissCurrent(); } });
        Page.tap(yes, done);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent k) { done.run(); return true; } });
        row.addView(no, new LinearLayout.LayoutParams(0, Ui.dp(54), 1f));
        LinearLayout.LayoutParams yl = new LinearLayout.LayoutParams(0, Ui.dp(54), 1f);
        yl.leftMargin = Ui.dp(14);
        row.addView(yes, yl);
        l.addView(row, Page.under(24));
        Sheet.dialog(a, a.host, l, a.screen);
        e.requestFocus();
        e.setSelection(e.getText().length());
        a.showKeyboard(e);
    }

    static void newPlaylist(MainActivity a, List<Track> first) { newPlaylist(a, first, ""); }
    private static void newPlaylist(final MainActivity a, final List<Track> first, String name) {
        ask(a, "New playlist", name, "Create", new Name() { @Override public void named(String s) {
            Store.Playlist p = a.store.create(s);
            if (first != null) add(a, p, first, true); else a.refresh();
        } });
    }

    static void playlist(final MainActivity a, final Store.Playlist p) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, p.name));
        if (a.player != null && a.player.library() != null && !a.player.library().find(p.keys).isEmpty()) l.addView(select(a));
        l.addView(row(a, Ic.EDIT, "Rename", null, Ui.TEXT, new Runnable() { @Override public void run() {
            ask(a, "Rename playlist", p.name, "Save", new Name() { @Override public void named(String s) { a.store.rename(p, s); a.refresh(); } });
        } }));
        l.addView(row(a, Ic.TRASH, "Delete", null, Ui.LOW, new Runnable() { @Override public void run() {
            Sheet.confirm(a, a.host, a.screen, "Delete this playlist?", "“" + p.name + "” goes away. The songs stay on your phone.", "Delete", true,
                new Runnable() { @Override public void run() { a.store.delete(p); a.dropPlaylist(p); a.refresh(); } }, null, null);
        } }));
        show(a, l);
    }

    /** Starts picking several songs of the list on show. */
    private static View select(final MainActivity a) { return row(a, Ic.CHECK, "Select songs", null, Ui.TEXT, new Runnable() { @Override public void run() { a.picks.begin(null); } }); }

    /** A list that fills itself, while it is open. */
    static void auto(MainActivity a, String name, List<Track> songs) {
        if (a.player == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, name));
        l.addView(select(a));
        queueing(a, l, songs, name);
        show(a, l);
    }

    private static void queueing(final MainActivity a, LinearLayout l, final List<Track> songs, final String name) {
        final PlayerService p = a.player;
        l.addView(row(a, Ic.NEXT, "Play next", null, Ui.TEXT, new Runnable() { @Override public void run() { p.playNext(Groups.ids(songs)); Ui.toast(a, songs.size() == 1 ? "Plays next" : Groups.count(songs.size(), "song") + " play next"); } }));
        l.addView(row(a, Ic.LIST, "Add to the queue", null, Ui.TEXT, new Runnable() { @Override public void run() { p.addLast(Groups.ids(songs)); Ui.toast(a, songs.size() == 1 ? "Added to the queue" : Groups.count(songs.size(), "song") + " added to the queue"); } }));
        l.addView(row(a, Ic.PLUS, "Add to a playlist", null, Ui.TEXT, new Runnable() { @Override public void run() { addTo(a, songs, name); } }));
    }

    /** An album, an artist or a folder. open: its page is on show, so its songs can be picked. */
    static void group(final MainActivity a, final Groups.Group g, boolean open) {
        final PlayerService p = a.player;
        if (p == null || p.library() == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, g.name));
        if (open) l.addView(select(a));
        queueing(a, l, g.songs(), g.name);
        if (!Apart.can(g)) { show(a, l); return; } // an artist, or everything there is
        final boolean out = a.store.apart.has(g);
        if (out) l.addView(row(a, Ic.PLUS, "Put back in Shuffle all", "It is left out now", Ui.TEXT, new Runnable() { @Override public void run() { p.setApart(g, false); Ui.toast(a, a.store.apart.covers(g) ? "Still left out with its folder" : "Back in Shuffle all"); } }));
        else if (a.store.apart.covers(g)) l.addView(row(a, Ic.SHUFFLE, "Left out of Shuffle all", "With the folder it is in", Ui.TEXT, new Runnable() { @Override public void run() { apart(a); } }));
        else l.addView(row(a, Ic.MINUS, "Leave out of Shuffle all", "Still plays when you open it", Ui.TEXT, new Runnable() { @Override public void run() { p.setApart(g, true); Ui.toast(a, "Shuffle all leaves it out"); } }));
        final Editions.Same same = p.library().editions(g);
        if (same != null) l.addView(row(a, Ic.DISC, same.split ? "Combine its editions" : "Show as separate albums", same.names.size() > 1 ? android.text.TextUtils.join(", ", same.names) : "It is on this phone " + (same.ids.size() == 2 ? "twice" : same.ids.size() + " times"), Ui.TEXT, new Runnable() { @Override public void run() {
            final boolean split = !same.split;
            p.setSplit(same, split, new Runnable() { @Override public void run() { Ui.toast(a, split ? "They are separate albums now" : "They are one album now"); } });
        } }));
        show(a, l);
    }

    /** What this song is left out of Shuffle all with, in words; null when no album or folder around it is left out. */
    static String with(MainActivity a, Track t) {
        Groups.Group g = a.player == null || a.player.library() == null ? null : a.store.apart.with(a.player.library(), t);
        return g == null ? null : "Left out with " + (g.kind == Groups.ALBUM ? g.name : Names.place(g.id));
    }

    /** In a song's menu. */
    private static View apartRow(final MainActivity a, final Track t) {
        String with = with(a, t);
        if (with != null) return row(a, Ic.SHUFFLE, "Left out of Shuffle all", with, Ui.TEXT, new Runnable() { @Override public void run() { apart(a); } });
        if (a.store.apart.has(t)) return row(a, Ic.PLUS, "Put back in Shuffle all", "It is left out now", Ui.TEXT, new Runnable() { @Override public void run() { if (a.player == null) return; a.player.setApart(one(t), false); Ui.toast(a, "Back in Shuffle all"); } });
        return row(a, Ic.MINUS, "Leave out of Shuffle all", null, Ui.TEXT, new Runnable() { @Override public void run() { leaveOut(a, t); } });
    }

    /** Only this song, or everything it is with. */
    private static void leaveOut(final MainActivity a, final Track t) {
        Library lib = a.player == null ? null : a.player.library();
        if (lib == null) return;
        Groups.Group album = t.album.equals("Unknown album") ? null : lib.group(Groups.ALBUM, Groups.idOf(Groups.ALBUM, t)), folder = lib.group(Groups.FOLDER, t.folder);
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Leave out of Shuffle all"));
        l.addView(row(a, Ic.MUSIC, "Only this song", t.title, Ui.TEXT, new Runnable() { @Override public void run() { if (a.player == null) return; a.player.setApart(one(t), true); Ui.toast(a, "Shuffle all leaves it out"); } }));
        int more = 0;
        for (final Groups.Group g : new Groups.Group[]{album, folder}) {
            if (g == null || !Apart.can(g) || g.tracks.size() < 2) continue;
            boolean disc = g.kind == Groups.ALBUM;
            l.addView(row(a, disc ? Ic.DISC : Ic.FOLDER, disc ? "The whole album" : "The whole folder", (disc ? g.name : Names.place(g.id)) + ", " + Groups.count(g.tracks.size(), "song"), Ui.TEXT, new Runnable() { @Override public void run() { if (a.player == null) return; a.player.setApart(g, true); Ui.toast(a, "Shuffle all leaves it out"); } }));
            more++;
        }
        if (more > 0) { show(a, l); return; }
        a.player.setApart(one(t), true);
        Ui.toast(a, "Shuffle all leaves it out");
    }

    /** What Shuffle all leaves out: tap to open it, the cross puts it back. */
    static void apart(MainActivity a) {
        LinearLayout l = Page.column(a), rows = Page.column(a);
        l.addView(Sheet.title(a, "Left out of Shuffle all"));
        rows.setPadding(Ui.dp(22), 0, Ui.dp(22), Ui.dp(8));
        l.addView(rows);
        apart(a, rows);
        show(a, l);
    }

    private static void apart(final MainActivity a, final LinearLayout into) {
        into.removeAllViews();
        Library lib = a.player == null ? null : a.player.library();
        List<Groups.Group> all = a.store.apart.groups(lib);
        final List<Track> alone = a.store.apart.alone(lib);
        if (lib != null) {
            Page.Row add = new Page.Row(a);
            add.group(null, Ic.PLUS, "Add", "Albums, folders or songs");
            Page.tap(add, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); a.openApart(0); } });
            into.addView(add, new LinearLayout.LayoutParams(-1, -2));
        }
        if (all.isEmpty() && alone.isEmpty()) {
            TextView t = Ui.text(a, "Nothing is left out yet. The menu of a song, an album or a folder can do it too.", 15, Ui.TEXT2, Ui.REG);
            t.setPadding(0, Ui.dp(8), 0, 0);
            t.setLineSpacing(Ui.dp(4), 1f);
            into.addView(t);
            return;
        }
        for (final Groups.Group g : all) {
            Page.Row r = new Page.Row(a);
            boolean album = g.kind == Groups.ALBUM;
            r.group(album ? g.tracks : null, album ? 0 : Ic.FOLDER, album ? g.name : Names.place(g.id), g.sub);
            r.more.setVisibility(View.VISIBLE);
            r.more.setImageDrawable(new Ic(Ic.CLOSE, Ui.TEXT2));
            r.more.setContentDescription("Put " + g.name + " back in Shuffle all");
            Page.tap(r.more, new Runnable() { @Override public void run() {
                if (a.player == null) return;
                a.player.setApart(g, false);
                if (a.store.apart.covers(g)) Ui.toast(a, "Still left out with its folder");
                apart(a, into);
            } });
            Page.tap(r, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); a.closePlayer(); a.open(g); } });
            into.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        final int most = 40; // more would take long to open
        for (final Track t : alone.subList(0, Math.min(most, alone.size()))) {
            Page.Row r = new Page.Row(a);
            r.song(t, false, false, new Runnable() { @Override public void run() {
                if (a.player == null) return;
                a.player.setApart(one(t), false);
                apart(a, into);
            } });
            r.end.setVisibility(View.GONE);
            r.more.setImageDrawable(new Ic(Ic.CLOSE, Ui.TEXT2));
            r.more.setContentDescription("Put " + t.title + " back in Shuffle all");
            Page.tap(r, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); a.playAll(alone, alone.indexOf(t), false); } });
            into.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        if (alone.size() > most) {
            Page.Row r = new Page.Row(a);
            r.group(null, Ic.SONGS, "More songs", Groups.count(alone.size() - most, "song"));
            Page.tap(r, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); a.openApart(ApartPage.OF_SONGS); } });
            into.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    /** "2 albums, 1 folder, 3 songs" */
    static String apartCount(MainActivity a) {
        Library l = a.player == null ? null : a.player.library();
        int albums = 0, folders = 0, songs = a.store.apart.alone(l).size();
        for (Groups.Group g : a.store.apart.groups(l)) if (g.kind == Groups.ALBUM) albums++; else folders++;
        List<String> all = new ArrayList<String>();
        if (albums > 0) all.add(Groups.count(albums, "album"));
        if (folders > 0) all.add(Groups.count(folders, "folder"));
        if (songs > 0) all.add(Groups.count(songs, "song"));
        return all.isEmpty() ? "Nothing" : android.text.TextUtils.join(", ", all);
    }

    static void order(final MainActivity a) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Order"));
        l.addView(select(a));
        l.addView(new View(a), new LinearLayout.LayoutParams(-1, 0)); // apart from the order, on a card of its own
        for (int i = 0; i < Tabs.ORDERS.length; i++) {
            final int n = i;
            l.addView(pick(a, Tabs.ORDERS[i], a.order() == i, new Runnable() { @Override public void run() { a.setOrder(n); } }));
        }
        List<Track> songs = a.player == null || a.player.library() == null ? new ArrayList<Track>() : a.player.library().tracks;
        List<String> types = Groups.types(songs);
        if (types.size() > 1) {
            l.addView(Sheet.label(a, "File type"));
            types.add(0, null);
            l.addView(types(a, types, types.contains(a.type()) ? a.type() : null));
        }
        show(a, l);
    }

    /** All, FLAC, MP3 and so on. */
    private static View types(final MainActivity a, List<String> types, String chosen) {
        Lines.Pills all = new Lines.Pills(a);
        for (final String type : types) all.add(type == null ? "All" : type, java.util.Objects.equals(type, chosen), new Runnable() { @Override public void run() { a.setType(type); } });
        return all;
    }

    static void sleep(final MainActivity a) {
        final PlayerService p = a.player;
        if (p == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Sleep timer"));
        String now = p.sleepText();
        if (now != null) l.addView(Sheet.label(a, now));
        Lines.Pills w = new Lines.Pills(a);
        for (final int m : new int[]{15, 30, 45, 60}) w.add(m == 15 ? "15 min" : String.valueOf(m), false, new Runnable() { @Override public void run() { p.sleepIn(m); Ui.toast(a, "The music stops in " + m + " minutes"); } }).setContentDescription(m + " minutes");
        w.add("This song", false, new Runnable() { @Override public void run() { p.sleepIn(-1); Ui.toast(a, "The music stops after this song"); } }).setContentDescription("When this song ends");
        if (now != null) w.add("Turn off", false, new Runnable() { @Override public void run() { p.sleepIn(0); } });
        l.addView(w);
        show(a, l);
    }

    static String toneName(PlayerService p) {
        String n = Tone.name(p.tone(), p.mine());
        return !p.toneOn() ? "Off" : (n == null ? "Your own" : n) + (p.strength() == 100 ? "" : ", " + p.strength() + "%");
    }

    /** Asks for a name and saves the levels under it. Then runs what comes next, if anything. */
    static void saveSound(final MainActivity a, final int[] levels, final Runnable then) {
        ask(a, "Name this sound", "", "Save", new Name() { @Override public void named(String s) {
            final String n = Tone.clean(s);
            if (a.player == null) return;
            if (Tone.taken(n)) { Ui.toast(a, n + " is one of Octave’s own"); saveSound(a, levels, then); return; }
            replacing(a, n, null, new Runnable() { @Override public void run() {
                if (a.player == null) return;
                a.player.keepSound(n, levels);
                if (then != null) then.run();
            } });
        } });
    }

    /** Asks first where another sound has this name already, because that one would be gone. but: the name it has itself. */
    private static void replacing(MainActivity a, String name, String but, Runnable r) {
        String had = null;
        for (Tone.Mine m : a.player.mine()) if (m.name.equalsIgnoreCase(name) && !m.name.equals(but)) had = m.name;
        if (had == null) { r.run(); return; }
        Sheet.confirm(a, a.host, a.screen, "Replace “" + had + "”?", "You already have a sound with this name. It would be gone.", "Replace", true, r, null, null);
    }

    static void sound(final MainActivity a, final Tone.Mine m) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, m.name));
        l.addView(row(a, Ic.EDIT, "Rename", null, Ui.TEXT, new Runnable() { @Override public void run() {
            ask(a, "Rename sound", m.name, "Save", new Name() { @Override public void named(String s) {
                final String n = Tone.clean(s);
                if (Tone.taken(n)) Ui.toast(a, n + " is one of Octave’s own");
                else if (a.player != null) replacing(a, n, m.name, new Runnable() { @Override public void run() { if (a.player != null) a.player.renameSound(m.name, n); } });
            } });
        } }));
        l.addView(row(a, Ic.TRASH, "Delete", null, Ui.LOW, new Runnable() { @Override public void run() {
            Sheet.confirm(a, a.host, a.screen, "Delete this sound?", "“" + m.name + "” goes away. What you hear now stays the same.", "Delete", true,
                new Runnable() { @Override public void run() { if (a.player != null) a.player.renameSound(m.name, null); } }, null, null);
        } }));
        show(a, l);
    }

    static void look(MainActivity a) {
        LinearLayout l = Page.column(a), look = Page.column(a);
        l.addView(Sheet.title(a, "Look"));
        look(a, look);
        l.addView(look);
        show(a, l);
    }

    /** The looks to choose from, each shown with the cover that is playing. */
    private static void look(final MainActivity a, final LinearLayout into) {
        into.removeAllViews();
        Bitmap art = a.player == null ? null : a.player.art();
        TextView first = Sheet.label(a, "Album cover");
        first.setPadding(first.getPaddingLeft(), Ui.dp(4), first.getPaddingRight(), first.getPaddingBottom());
        into.addView(first);
        LinearLayout two = new LinearLayout(a);
        choice(a, into, two, "Turning record", Covers.picture(art, Ui.dp(76), true), Look.record, true, Look.aurora);
        choice(a, into, two, "Soft corners", Covers.picture(art, Ui.dp(76), false), !Look.record, false, Look.aurora);
        into.addView(two);
        into.addView(Sheet.label(a, "Colors"));
        two = new LinearLayout(a);
        choice(a, into, two, "From the album", colors(Art.card(art), Art.accents(art)), !Look.aurora, Look.record, false);
        choice(a, into, two, "Aurora", colors(Art.card(Look.sky()), Ui.AURORA), Look.aurora, Look.record, true);
        into.addView(two);
    }

    private static void choice(final MainActivity a, final LinearLayout into, final LinearLayout row, String name, Bitmap picture, final boolean on, final boolean record, final boolean aurora) {
        LinearLayout c = Page.column(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(10), Ui.dp(12), Ui.dp(10), Ui.dp(10));
        android.graphics.drawable.GradientDrawable box = Ui.glass(Ui.R_BTN, on ? 0x1FBAF8F0 : 0x12FFFFFF, on ? Ui.MINT : Glass.OUTLINE);
        if (on) box.setStroke(Ui.dp(2), Ui.MINT);
        c.setBackground(box);
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(picture);
        c.addView(iv, new LinearLayout.LayoutParams(-2, Ui.dp(76)));
        TextView t = Ui.text(a, name, 14, on ? Ui.MINT : Ui.TEXT, Ui.MED);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Page.under(9));
        final int at = row.getChildCount(), group = into.getChildCount();
        Page.tap(c, new Runnable() { @Override public void run() {
            if (on) return;
            Look.set(a, record, aurora);
            a.restyle();
            look(a, into);
            ((ViewGroup) into.getChildAt(group)).getChildAt(at).performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS.getId(), null);
        } });
        c.setContentDescription(name);
        c.setAccessibilityDelegate(new View.AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(v, i);
            i.setClassName("android.widget.RadioButton");
            i.setCheckable(true);
            i.setChecked(on);
        } });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
        p.leftMargin = Ui.dp(at == 0 ? 22 : 10);
        p.rightMargin = Ui.dp(at == 0 ? 0 : 22);
        row.addView(c, p);
    }

    /** A little screen: the background with a progress bar on it. */
    private static Bitmap colors(Bitmap back, int[] bar) {
        int w = Ui.dp(124), h = Ui.dp(76);
        float r = Ui.dp(12), x = Ui.dp(16), y = h - Ui.dp(22), thick = Ui.dp(6);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader s = new BitmapShader(back, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale((float) w / back.getWidth(), (float) h / back.getHeight());
        s.setLocalMatrix(m);
        p.setShader(s);
        c.drawRoundRect(0, 0, w, h, r, r, p);
        p.setShader(null);
        p.setColor(0x3DF4F6FA);
        c.drawRoundRect(x, y, w - x, y + thick, thick / 2, thick / 2, p);
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(x, 0, w - x, 0, bar, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(x, y, x + (w - 2 * x) * 0.7f, y + thick, thick / 2, thick / 2, p);
        return b;
    }

    static void settings(final MainActivity a) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Settings"));
        l.addView(Lines.leave(a, Ic.IMAGE, "Look", (Look.record ? "Record" : "Soft corners") + ", " + (Look.aurora ? "aurora" : "album colors"), new Runnable() { @Override public void run() { look(a); } }));
        String timer = a.player == null ? null : a.player.sleepText();
        l.addView(Lines.leave(a, Ic.CLOCK, "Sleep timer", timer == null ? "Off" : timer, new Runnable() { @Override public void run() { sleep(a); } }));
        if (a.player != null) l.addView(Lines.leave(a, Ic.TUNE, "Equalizer", toneName(a.player), new Runnable() { @Override public void run() { a.openEqualizer(); } }));
        if (a.player != null && a.phones.name() != null) l.addView(Lines.leave(a, HeadphoneCard.icon(a.phones.name()), a.phones.name(), HeadphoneCard.mode(a), new Runnable() { @Override public void run() { a.openHeadphones(); } }));
        if (a.player != null) l.addView(Lines.flip(a, Ic.BARS, "Even volume", "Turns loud songs down, so every song sounds about as loud as the next", a.player.even(), new Sheet.OnToggle() { @Override public void toggled(boolean on) { if (a.player != null) a.player.setEven(on); } }));
        if (a.player != null) l.addView(Lines.flip(a, Ic.MUSIC, "Keep the music going", "When the queue ends, songs like the last one follow", a.player.goesOn(), new Sheet.OnToggle() { @Override public void toggled(boolean on) { if (a.player != null) a.player.setGoesOn(on); } }));
        fullQuality(a, l);
        l.addView(Lines.leave(a, Ic.SHUFFLE, "Left out of Shuffle all", apartCount(a), new Runnable() { @Override public void run() { apart(a); } }));
        l.addView(Lines.leave(a, Ic.SPARK, "Optimize library", null, new Runnable() { @Override public void run() {
            if (Library.allowed(a)) a.openOptimize(); else a.askForMusic();
        } }));
        if (FileJob.undoable(a)) l.addView(Lines.leave(a, Ic.UNDO, "Undo the last changes", null, new Runnable() { @Override public void run() { a.undoTidy(); } }));
        String v = "";
        try { v = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (android.content.pm.PackageManager.NameNotFoundException e) { /* always there */ }
        TextView about = Ui.text(a, "Octave " + v, 13.5f, Ui.TEXT2, Ui.REG);
        about.setPadding(Ui.dp(22), Ui.dp(12), Ui.dp(22), 0);
        Lines.more(a, l, "New music, permissions", Lines.leave(a, Ic.REFRESH, "Look for new music", null, new Runnable() { @Override public void run() {
            if (!Library.allowed(a)) { a.askForMusic(); return; }
            if (a.player == null) return;
            if (FileJob.now != null) { Ui.toast(a, "Octave is still changing your songs"); return; }
            Ui.toast(a, "Checking the music on this phone");
            a.player.lookForNew(new Name() { @Override public void named(String s) { if (!a.isDestroyed()) Ui.toast(a, s); } });
        } }), Lines.leave(a, Ic.GEAR, "Permissions and notifications", null, new Runnable() { @Override public void run() { a.openAndroidSettings(); } }), about);
        show(a, l);
    }

    /** Which songs to work on: null for all music, or one of the folders that has others in it, or lies on top. */
    static void where(final MainActivity a, String head, String now, final Name then) {
        Library lib = a.player == null ? null : a.player.library();
        if (lib == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, head));
        l.addView(pick(a, "All music", now == null, new Runnable() { @Override public void run() { then.named(null); } }));
        folders(a, l, lib.topFolders(), true, now, then);
        show(a, l);
    }

    private static void folders(MainActivity a, LinearLayout l, List<Groups.Group> some, boolean top, String now, final Name then) {
        for (final Groups.Group g : some) {
            if (g.id.startsWith("Android/") || g.id.equals(Groups.ROOT) || !top && g.inside.isEmpty()) continue;
            l.addView(pick(a, Names.place(g.id), g.id.equals(now), new Runnable() { @Override public void run() { then.named(g.id); } }));
            if (!g.id.equalsIgnoreCase("Music/")) folders(a, l, g.inside, false, now, then); // what is in Music is on top already
        }
    }

    /** Only while there are Bluetooth headphones to do it for; each pair has its own. */
    private static void fullQuality(final MainActivity a, LinearLayout l) {
        final Quality q = a.player == null ? null : a.player.quality;
        if (q == null || q.name() == null || !Quality.canLink(a)) return;
        String now = q.now();
        l.addView(Lines.flip(a, Ic.STAR, "Full quality", q.name() + (now != null ? " gets " + now : ": the most detail your phone can send, for a little more battery"), q.on(), new Sheet.OnToggle() {
            @Override public void toggled(boolean on) { a.fullQuality(on); }
        }));
    }

    /** The queue from the current song on. Tap to jump there, drag the handle or hold a song to move it, swipe it to take it out. */
    static void queue(final MainActivity a) {
        final PlayerService p = a.player;
        if (p == null) return;
        LinearLayout l = Page.column(a);
        LinearLayout top = new LinearLayout(a);
        top.addView(Sheet.title(a, "Up next"), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView undo = Ui.text(a, "Undo", 15.5f, Ui.MINT, Ui.SEMI);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(Ui.dp(48));
        undo.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        undo.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.topMargin = ul.bottomMargin = -Ui.dp(8);
        top.addView(undo, ul);
        l.addView(top);
        final Reorder list = new Reorder(a);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.DIVIDER));
        list.setDividerHeight(Math.max(1, Ui.dp(1)));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        list.setClipToPadding(false); // the playing song's card reaches into the margin
        final List<PlayQueue.Item> items = new ArrayList<PlayQueue.Item>();
        final BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return items.get(i).key; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Page.Row r = old instanceof Page.Row ? (Page.Row) old : new Page.Row(a);
                if (r != old) Reorder.grip(r);
                final PlayQueue.Item it = items.get(i);
                Track t = p.songOf(it);
                if (t == null) { r.setVisibility(View.INVISIBLE); return r; } // its file was deleted while this list is open
                r.setVisibility(View.VISIBLE);
                boolean now = it == p.queue.current();
                r.song(t, now, p.playing(), null);
                if (!now) { r.end.setVisibility(View.GONE); r.sub.setText(Groups.time(t.durationMs) + "  ·  " + t.artist); } // room for the handle
                list.movable(r, !now);
                Page.tap(r, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); p.jumpTo(it.key); } });
                return r;
            }
        };
        final PlayQueue.Out[] out = {null};
        Page.tap(undo, new Runnable() { @Override public void run() { p.putBack(out[0]); undo.setVisibility(View.INVISIBLE); fill(p, items); ad.notifyDataSetChanged(); } });
        list.onMoved(new Reorder.Moved() {
            @Override public void moved(long key, long after) { p.moveInQueue(key, after); fill(p, items); ad.notifyDataSetChanged(); }
            @Override public void gone(long key) {
                PlayQueue.Out o = p.takeOut(key);
                fill(p, items);
                ad.notifyDataSetChanged();
                if (o == null) return;
                out[0] = o;
                undo.setVisibility(View.VISIBLE);
                Track t = p.songOf(o.it);
                undo.setContentDescription(t == null ? "Undo" : "Undo. Puts " + t.title + " back");
                if (t != null) undo.announceForAccessibility(t.title + " is out of the queue");
            }
        });
        fill(p, items);
        final PlayerService.Listener follow = new PlayerService.Listener() {
            private long key = p.queue.current() == null ? 0 : p.queue.current().key;
            private int changes = p.queue.changes();
            private boolean playing = p.playing();
            private Library from = p.library();
            /** Songs that have ended go off the list. */
            @Override public void playerChanged() {
                long now = p.queue.current() == null ? 0 : p.queue.current().key;
                if (now == key && playing == p.playing() && changes == p.queue.changes() && from == p.library()) return;
                key = now;
                changes = p.queue.changes();
                playing = p.playing();
                from = p.library();
                fill(p, items);
                ad.notifyDataSetChanged();
            }
        };
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { p.listen(follow); }
            @Override public void onViewDetachedFromWindow(View v) { p.unlisten(follow); }
        });
        l.addView(list, new LinearLayout.LayoutParams(-1, -2));
        show(a, l);
        list.setAdapter(ad); // after show(), which adds room at the foot of the list
    }

    private static void fill(PlayerService p, List<PlayQueue.Item> items) {
        items.clear();
        List<PlayQueue.Item> all = p.queue.items();
        for (int i = Math.max(0, p.queue.position()); i < all.size(); i++) if (p.songOf(all.get(i)) != null) items.add(all.get(i));
    }
}
