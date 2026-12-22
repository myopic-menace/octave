package com.ev.octave;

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

    /** from and at: the playlist the song is shown in, and its place there; otherwise null and -1. */
    static void song(final MainActivity a, final Track t, final Store.Playlist from, final int at) {
        final PlayerService p = a.player;
        if (p == null) return;
        final List<Long> one = Collections.singletonList(t.id);
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, t.title));
        final boolean fav = p.favorite(t);
        l.addView(row(a, Ic.NEXT, "Play next", null, Ui.TEXT, new Runnable() { @Override public void run() { p.playNext(one); Ui.toast(a, "Plays next"); } }));
        l.addView(row(a, Ic.LIST, "Add to the queue", null, Ui.TEXT, new Runnable() { @Override public void run() { p.addLast(one); Ui.toast(a, "Added to the queue"); } }));
        l.addView(row(a, Ic.PLUS, "Add to a playlist", null, Ui.TEXT, new Runnable() { @Override public void run() { addTo(a, t); } }));
        l.addView(row(a, Ic.HEART, fav ? "Remove from favorites" : "Add to favorites", null, Ui.TEXT, new Runnable() { @Override public void run() { p.setFavorite(t, !fav); } }));
        l.addView(row(a, Ic.DISC, "Go to the album", t.album, Ui.TEXT, new Runnable() { @Override public void run() { a.openGroup(Groups.ALBUM, t); } }));
        l.addView(row(a, Ic.PERSON, "Go to the artist", t.artist, Ui.TEXT, new Runnable() { @Override public void run() { a.openGroup(Groups.ARTIST, t); } }));
        if (from != null) l.addView(row(a, Ic.MINUS, "Remove from this playlist", null, Ui.TEXT, new Runnable() { @Override public void run() {
            // songs that are missing from the phone are in the playlist but not on screen, so count only those on show
            List<String> keys = new ArrayList<String>(from.keys);
            int seen = -1;
            for (int i = 0; i < keys.size(); i++) if (p.library().find(keys.get(i)) != null && ++seen == at) { keys.remove(i); break; }
            a.store.setSongs(from, keys);
            a.refresh();
        } }));
        show(a, l);
    }

    private static void addTo(final MainActivity a, final Track t) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Add to a playlist"));
        l.addView(row(a, Ic.PLUS, "New playlist", null, Ui.TEXT, new Runnable() { @Override public void run() { newPlaylist(a, t); } }));
        for (final Store.Playlist p : a.store.playlists()) {
            l.addView(row(a, Ic.SONGS, p.name, p.keys.contains(t.key) ? "Already has this song" : null, Ui.TEXT, new Runnable() { @Override public void run() {
                a.store.add(p, t.key);
                a.refresh();
                Ui.toast(a, "Added to " + p.name);
            } }));
        }
        show(a, l);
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
        final Runnable done = new Runnable() { @Override public void run() {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) { e.requestFocus(); return; }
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

    static void newPlaylist(final MainActivity a, final Track first) {
        ask(a, "New playlist", "", "Create", new Name() { @Override public void named(String s) {
            Store.Playlist p = a.store.create(s);
            if (first != null) { a.store.add(p, first.key); Ui.toast(a, "Added to " + s); }
            a.refresh();
        } });
    }

    static void playlist(final MainActivity a, final Store.Playlist p) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, p.name));
        l.addView(row(a, Ic.EDIT, "Rename", null, Ui.TEXT, new Runnable() { @Override public void run() {
            ask(a, "Rename playlist", p.name, "Save", new Name() { @Override public void named(String s) { a.store.rename(p, s); a.refresh(); } });
        } }));
        l.addView(row(a, Ic.TRASH, "Delete", null, Ui.LOW, new Runnable() { @Override public void run() {
            Sheet.confirm(a, a.host, a.screen, "Delete this playlist?", "“" + p.name + "” goes away. The songs stay on your phone.", "Delete", true,
                new Runnable() { @Override public void run() { a.store.delete(p); a.dropPlaylist(p); a.refresh(); } }, null, null);
        } }));
        show(a, l);
    }

    static void order(final MainActivity a) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Order"));
        for (int i = 0; i < Tabs.ORDERS.length; i++) {
            final int n = i;
            l.addView(pick(a, Tabs.ORDERS[i], a.order() == i, new Runnable() { @Override public void run() { a.setOrder(n); } }));
        }
        show(a, l);
    }

    static void sleep(final MainActivity a) {
        final PlayerService p = a.player;
        if (p == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Sleep timer"));
        String now = p.sleepText();
        if (now != null) l.addView(row(a, Ic.CLOSE, "Turn the timer off", now, Ui.TEXT, new Runnable() { @Override public void run() { p.sleepIn(0); } }));
        for (final int m : new int[]{15, 30, 45, 60}) l.addView(row(a, Ic.CLOCK, m + " minutes", null, Ui.TEXT, new Runnable() { @Override public void run() { p.sleepIn(m); Ui.toast(a, "The music stops in " + m + " minutes"); } }));
        l.addView(row(a, Ic.MUSIC, "When this song ends", null, Ui.TEXT, new Runnable() { @Override public void run() { p.sleepIn(-1); Ui.toast(a, "The music stops after this song"); } }));
        show(a, l);
    }

    static void settings(final MainActivity a) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Settings"));
        String timer = a.player == null ? null : a.player.sleepText();
        l.addView(row(a, Ic.CLOCK, "Sleep timer", timer == null ? "Off" : timer, Ui.TEXT, new Runnable() { @Override public void run() { sleep(a); } }));
        if (a.player != null) l.addView(Sheet.toggleRow(a, "Even volume", "Turns loud songs down, so every song sounds about as loud as the next", a.player.even(), new Sheet.OnToggle() { @Override public void toggled(boolean on) { if (a.player != null) a.player.setEven(on); } }));
        l.addView(row(a, Ic.REFRESH, "Look for new music", "Octave also notices new files by itself", Ui.TEXT, new Runnable() { @Override public void run() {
            if (!Library.allowed(a)) { a.askForMusic(); return; }
            if (a.player != null) a.player.reload();
            Ui.toast(a, "Checking the music on this phone");
        } }));
        l.addView(row(a, Ic.GEAR, "Permissions and notifications", "Opens Octave in Android’s settings", Ui.TEXT, new Runnable() { @Override public void run() { a.openAndroidSettings(); } }));
        String v = "";
        try { v = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (android.content.pm.PackageManager.NameNotFoundException e) { /* always there */ }
        TextView about = Ui.text(a, "Octave " + v, 13.5f, Ui.TEXT2, Ui.REG);
        about.setPadding(Ui.dp(22), Ui.dp(12), Ui.dp(22), 0);
        l.addView(about);
        show(a, l);
    }

    /** The words saved in the song's file. With times, the line being sung is lit and a tap goes there. */
    static void lyrics(final MainActivity a) {
        final PlayerService p = a.player;
        if (p == null || p.current() == null) return;
        final Track t = p.current();
        p.lyrics(t, new PlayerService.Words() { @Override public void found(Lyrics l) {
            if (a.player == null || a.isDestroyed()) return;
            if (l == null) Ui.toast(a, "No lyrics saved in this song’s file"); else lyrics(a, t, l);
        } });
    }

    private static void lyrics(final MainActivity a, final Track t, final Lyrics words) {
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, t.title));
        final ListView list = new ListView(a);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        final int[] now = {-1};
        final BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return words.lines.size(); }
            @Override public Object getItem(int i) { return words.lines.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                final Lyrics.Line line = words.lines.get(i);
                TextView v = old instanceof TextView ? (TextView) old : Ui.text(a, "", 19, Ui.TEXT, Ui.MED);
                v.setText(line.text);
                v.setTextColor(!words.timed || i == now[0] ? Ui.TEXT : Ui.TEXT2);
                v.setLineSpacing(Ui.dp(3), 1f);
                int gap = Ui.dp(words.timed ? 11 : 5);
                v.setPadding(0, gap, 0, gap);
                if (words.timed) Page.tap(v, new Runnable() { @Override public void run() { if (a.player != null && a.player.current() == t) a.player.seek(line.ms); } });
                return v;
            }
        };
        l.addView(list, new LinearLayout.LayoutParams(-1, -2));
        show(a, l);
        list.setAdapter(ad); // after show(), which adds room at the foot of the list
        if (!words.timed) return;
        final Runnable follow = new Runnable() { @Override public void run() {
            if (!list.isAttachedToWindow() || a.player == null) return;
            int at = a.player.current() == t ? words.at(a.player.positionMs()) : -1;
            if (at != now[0]) {
                now[0] = at;
                ad.notifyDataSetChanged();
                if (at >= 0 && !list.isPressed()) { if (Fx.motion()) list.smoothScrollToPositionFromTop(at, list.getHeight() / 3, 400); else list.setSelectionFromTop(at, list.getHeight() / 3); }
            }
            list.postDelayed(this, 200);
        } };
        list.post(follow);
    }

    /** The queue from the current song on. Tap to jump there; the cross takes a song out. */
    static void queue(final MainActivity a) {
        final PlayerService p = a.player;
        if (p == null) return;
        LinearLayout l = Page.column(a);
        l.addView(Sheet.title(a, "Up next"));
        final ListView list = new ListView(a);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.DIVIDER));
        list.setDividerHeight(Math.max(1, Ui.dp(1)));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        final List<PlayQueue.Item> items = new ArrayList<PlayQueue.Item>();
        final BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return items.get(i).key; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Page.Row r = old instanceof Page.Row ? (Page.Row) old : new Page.Row(a);
                final PlayQueue.Item it = items.get(i);
                Track t = p.songOf(it);
                boolean now = it == p.queue.current();
                final BaseAdapter self = this;
                r.song(t, now, new Runnable() { @Override public void run() { p.removeFromQueue(it.key); fill(p, items); self.notifyDataSetChanged(); } });
                r.more.setImageDrawable(new Ic(Ic.CLOSE, Ui.TEXT2));
                r.more.setContentDescription("Take " + t.title + " out of the queue");
                r.more.setVisibility(now ? View.INVISIBLE : View.VISIBLE);
                Page.tap(r, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); p.jumpTo(it.key); } });
                return r;
            }
        };
        fill(p, items);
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
