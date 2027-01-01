package com.ev.octave;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/** One screen of the app, and the pieces the screens share. */
abstract class Page extends FrameLayout {
    final MainActivity a;
    /** Room taken by the status bar at the top, and by the bars at the bottom. */
    int top, bottom;

    Page(MainActivity a) { super(a); this.a = a; }

    /** Something changed: the song, the queue, the songs on the phone, a playlist. */
    abstract void refresh();
    /** Twice a second while music plays and this page is on show. */
    void tick() {}
    void room(int top, int bottom) {
        this.top = top;
        this.bottom = bottom;
        ListView l = top == 0 ? null : behind();
        if (l == null) return;
        if (shade == null) { // made beforehand: while a list moves it is too late to add anything
            shade = new View(a);
            shade.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            int c = Ui.SKY_TOP;
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{c, c, c & 0xD9FFFFFF, c & 0xFFFFFF}));
            shade.setAlpha(0f);
            addView(shade, indexOfChild(l) + 1, new LayoutParams(-1, 0));
        }
        LayoutParams p = (LayoutParams) shade.getLayoutParams();
        if (p.height != top + Ui.dp(12)) { p.height = top + Ui.dp(12); shade.setLayoutParams(p); }
    }

    /** The list that fills this page up to the top edge, if there is one. */
    private ListView behind() { for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof ListView) return (ListView) getChildAt(i); return null; }
    /** The background once more behind the clock and the battery, while a list runs on under them. */
    private View shade;
    private void shade(ListView l) {
        if (shade == null || l.getParent() != this) return;
        int gone = l.getFirstVisiblePosition() > 0 ? Integer.MAX_VALUE : l.getChildCount() == 0 ? 0 : -l.getChildAt(0).getTop();
        shade.setAlpha(Math.max(0f, Math.min(1f, (float) gone / Ui.dp(28))));
    }

    /** Back to the top at once, however far down it is. */
    static void up(final ListView l) {
        if (l.getFirstVisiblePosition() <= 8) { l.smoothScrollToPosition(0); return; }
        l.setSelection(8);
        l.post(new Runnable() { @Override public void run() { l.smoothScrollToPosition(0); } }); // once it is there
    }
    /** Another page lies over this one: bars nobody sees need not move. */
    boolean covered;
    final void covered(boolean on) { if (covered != on) { covered = on; setImportantForAccessibility(on ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO); // a screen reader stays on the page in front
        Playing.Bars.check(this); } }
    /** Called when the tab is tapped while it is already open. */
    void toTop() {}

    /** The songs of the list on show, for All while songs are picked. */
    List<Track> shown() { return new ArrayList<Track>(); }

    PlayerService player() { return a.player; }
    Library library() { return a.player == null ? null : a.player.library(); }
    List<Track> tracks() { Library l = library(); return l == null ? new ArrayList<Track>() : l.tracks; }

    static void tap(View v, final Runnable r) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(new OnClickListener() { @Override public void onClick(View x) { r.run(); } });
        Ui.pressable(v);
    }

    static TextView line(TextView t) { t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); return t; }

    static LinearLayout column(android.content.Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }

    static LinearLayout.LayoutParams under(int gapDp) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = Ui.dp(gapDp); return p; }

    static TextView title(android.content.Context c, String s) {
        TextView t = Ui.h2(c, s, 22);
        t.setAccessibilityHeading(true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** An icon alone, on a round touch area. */
    static ImageView icon(android.content.Context c, int icon, int color, int sizeDp, String label, Runnable r) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Ic(icon, color));
        int pad = Ui.dp((sizeDp - (sizeDp >= 52 ? 26 : 22)) / 2f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(sizeDp), Ui.dp(sizeDp)));
        iv.setContentDescription(label);
        tap(iv, r);
        return iv;
    }

    static void setIcon(ImageView iv, int icon, int color, String label) {
        Ic now = (Ic) iv.getDrawable();
        if (now.type != icon) iv.setImageDrawable(new Ic(icon, color)); else now.setColor(color);
        if (!label.contentEquals(iv.getContentDescription())) iv.setContentDescription(label);
    }

    /** Play and pause as a large plain icon, as Ev picked it in the Octave lab. */
    static ImageView playButton(android.content.Context c, Runnable r) {
        ImageView iv = icon(c, Ic.PLAY, Ui.TEXT, 78, "Play", r);
        int pad = Ui.dp(18);
        iv.setPadding(pad, pad, pad, pad);
        return iv;
    }

    /** Previous, play and next, spread over the width. */
    final class Controls extends LinearLayout {
        final ImageView left, play, right;
        final boolean full;

        /** full: shuffle and repeat at the ends. Otherwise the ends stay empty. */
        Controls(boolean full) {
            super(Page.this.a);
            this.full = full;
            setGravity(Gravity.CENTER_VERTICAL);
            left = !full ? null : icon(a, Ic.SHUFFLE, Ui.TEXT, 46, "Shuffle", new Runnable() { @Override public void run() { if (player() != null) player().toggleShuffle(); } });
            play = playButton(a, new Runnable() { @Override public void run() { if (player() != null) a.play(); } });
            right = !full ? null : icon(a, Ic.REPEAT, Ui.TEXT, 46, "Repeat", new Runnable() { @Override public void run() { if (player() != null) player().cycleRepeat(); } });
            cell(left);
            cell(icon(a, Ic.PREVIOUS, Ui.TEXT, 52, "Previous", new Runnable() { @Override public void run() { if (player() != null) player().previous(); } }));
            addView(play, new LayoutParams(Ui.dp(78), Ui.dp(78)));
            cell(icon(a, Ic.NEXT, Ui.TEXT, 52, "Next", new Runnable() { @Override public void run() { a.next(); } }));
            cell(right);
        }

        private void cell(View v) {
            FrameLayout f = new FrameLayout(a);
            if (v == null) { addView(f, new LayoutParams(0, 1, 1f)); return; }
            int s = v.getLayoutParams().height;
            f.addView(v, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            addView(f, new LayoutParams(0, -2, 1f));
        }

        void refresh() {
            PlayerService s = player();
            if (s == null) return;
            setIcon(play, s.playing() ? Ic.PAUSE : Ic.PLAY, Ui.TEXT, s.playing() ? "Pause" : "Play");
            if (!full) return;
            setIcon(left, Ic.SHUFFLE, s.queue.shuffled() ? Ui.MINT : Ui.TEXT, s.queue.shuffled() ? "Shuffle is on" : "Shuffle is off");
            int r = s.queue.repeat();
            setIcon(right, r == PlayQueue.REPEAT_ONE ? Ic.REPEAT_ONE : Ic.REPEAT, r == PlayQueue.REPEAT_OFF ? Ui.TEXT : Ui.MINT,
                    r == PlayQueue.REPEAT_OFF ? "Repeat is off" : r == PlayQueue.REPEAT_ALL ? "Repeating all" : "Repeating this song");
        }
    }

    ImageView heart() {
        return icon(a, Ic.HEART, Ui.TEXT, 46, "Add to favorites", new Runnable() { @Override public void run() {
            Track t = player() == null ? null : player().current();
            if (t == null) return;
            boolean on = !player().favorite(t);
            player().setFavorite(t, on);
            Ui.toast(a, on ? "Added to favorites" : "Removed from favorites");
        } });
    }

    void refreshHeart(ImageView h) {
        Track t = player() == null ? null : player().current();
        h.setVisibility(t != null && t.opened() ? INVISIBLE : VISIBLE);
        boolean on = t != null && player().favorite(t);
        setIcon(h, Ic.HEART, on ? Ui.MINT : Ui.TEXT, on ? "Remove from favorites" : "Add to favorites");
    }

    /** A cover, two lines and something at the end. Lists use it for songs, albums, artists, folders and playlists. */
    static final class Row extends LinearLayout {
        final Covers.CoverView cover;
        final ImageView icon, more;
        final TextView title, sub, end;
        final Picks.Tick tick;
        final Playing.Bars bars;
        private Playing.Card card;

        Row(android.content.Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(66));
            setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            tick = new Picks.Tick(c);
            tick.setVisibility(GONE);
            LayoutParams tl = new LayoutParams(Ui.dp(26), Ui.dp(26));
            tl.rightMargin = Ui.dp(14);
            addView(tick, tl);
            setAccessibilityDelegate(tick.says());
            FrameLayout f = new FrameLayout(c);
            cover = new Covers.CoverView(c, false, 10);
            f.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            icon = new ImageView(c);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(0x1AFFFFFF);
            icon.setBackground(g);
            int pad = Ui.dp(12);
            icon.setPadding(pad, pad, pad, pad);
            icon.setVisibility(GONE);
            f.addView(icon, new FrameLayout.LayoutParams(-1, -1));
            bars = new Playing.Bars(c);
            bars.setVisibility(GONE);
            f.addView(bars, new FrameLayout.LayoutParams(-1, -1));
            LayoutParams fl = new LayoutParams(Ui.dp(46), Ui.dp(46));
            fl.rightMargin = Ui.dp(14);
            addView(f, fl);
            LinearLayout col = column(c);
            title = line(Ui.text(c, "", 17, Ui.TEXT, Ui.MED));
            sub = line(Ui.text(c, "", 13.5f, Ui.TEXT2, Ui.REG));
            col.addView(title);
            col.addView(sub, under(3));
            addView(col, new LayoutParams(0, -2, 1f));
            end = Ui.tabular(Ui.text(c, "", 13.5f, Ui.TEXT2, Ui.REG));
            LayoutParams el = new LayoutParams(-2, -2);
            el.leftMargin = Ui.dp(10);
            addView(end, el);
            more = new ImageView(c);
            more.setImageDrawable(new Ic(Ic.MORE, Ui.TEXT2));
            int mp = Ui.dp(11);
            more.setPadding(mp, mp, mp, mp);
            LayoutParams ml = new LayoutParams(Ui.dp(44), Ui.dp(44));
            ml.rightMargin = -Ui.dp(11);
            addView(more, ml);
        }

        /** The playing song's row is a card with bars on the cover; a row that is used again for another song loses all of it. */
        private void now(boolean on, boolean playing) {
            if (number != null) number.setVisibility(GONE);
            bars.bare = false;
            sub.setVisibility(VISIBLE);
            size(46, 46, 14, 66);
            if (on && card == null) card = new Playing.Card();
            setBackground(on ? card : null);
            int v = Ui.dp(on ? 16 : 8);
            setPadding(0, v, 0, v);
            bars.setVisibility(on ? VISIBLE : GONE);
            bars.play(on && playing);
            title.setTextColor(on ? Ui.MINT : Ui.TEXT);
            title.setTypeface(on ? Ui.SEMI : Ui.MED);
            end.setTextColor(on ? Ui.MINT : Ui.TEXT2);
        }

        /** now: it is the current song, playing or paused. */
        void song(Track t, boolean now, boolean playing, final Runnable menu) { song(t, t.artist, now, playing, menu); }
        void song(Track t, String by, boolean now, boolean playing, final Runnable menu) {
            now(now, playing);
            tick.setVisibility(GONE);
            cover.setVisibility(VISIBLE);
            cover.round(false);
            icon.setVisibility(GONE);
            cover.show(t);
            title.setText(t.title);
            Ui.count(sub, by, 13.5f);
            end.setText(!now ? Groups.time(t.durationMs) : playing ? "Playing" : "Paused");
            end.setVisibility(VISIBLE);
            more.setVisibility(menu == null ? GONE : VISIBLE);
            setContentDescription((!now ? "" : playing ? "Now playing: " : "Paused: ") + t.title + ", " + by);
            if (menu != null) { more.setContentDescription("More for " + t.title); tap(more, menu); }
        }

        /** After {@link #song}, while several songs are being picked. */
        void pick(boolean on) {
            tick.set(on);
            tick.setVisibility(VISIBLE);
            more.setVisibility(GONE);
        }

        /** Everything on one line, with this at the end of it. After {@link #group}. */
        void slim(String what) {
            boolean below = Lines.large(this) && !what.trim().isEmpty();
            sub.setText(what);
            sub.setVisibility(below ? VISIBLE : GONE);
            end.setText(what);
            end.setVisibility(below || what.isEmpty() ? GONE : VISIBLE);
            setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            size(40, 40, 14, 54);
        }

        /** Its place on the album instead of the album's cover once more, and by only where it is someone else. After {@link #song}. */
        void number(int n, String by, boolean now) {
            if (number == null) {
                number = Ui.tabular(Ui.oneLine(Ui.text(getContext(), "", 15, Ui.TEXT2, Ui.REG), 0.5f));
                number.setGravity(Gravity.CENTER);
                ((FrameLayout) cover.getParent()).addView(number, new FrameLayout.LayoutParams(-1, -1));
            }
            cover.setVisibility(GONE);
            bars.bare = true;
            number.setText(String.valueOf(n));
            number.setVisibility(now ? GONE : VISIBLE);
            sub.setText(by);
            sub.setVisibility(by.isEmpty() ? GONE : VISIBLE);
            int v = Ui.dp(now ? 12 : 4);
            setPadding(0, v, 0, v);
            size(28, 40, 12, 54);
        }
        private TextView number;

        /** The picture's width and height, the room beside it, and the least height of the row. */
        private void size(int w, int h, int gap, int row) {
            View f = (View) cover.getParent();
            LayoutParams p = (LayoutParams) f.getLayoutParams();
            if (p.width == Ui.dp(w) && p.height == Ui.dp(h)) return;
            p.width = Ui.dp(w);
            p.height = Ui.dp(h);
            p.rightMargin = Ui.dp(gap);
            f.setLayoutParams(p);
            int pad = Ui.dp(h == 46 ? 12 : 10);
            icon.setPadding(pad, pad, pad, pad);
            setMinimumHeight(Ui.dp(row));
        }

        /** An artist: one of their covers, round. */
        void artist(List<Track> art, String name, String line) {
            group(art, 0, name, line);
            cover.round(true);
        }

        void group(List<Track> art, int ic, String name, String line) {
            now(false, false);
            tick.setVisibility(GONE);
            cover.round(false);
            cover.setVisibility(ic == 0 ? VISIBLE : GONE);
            icon.setVisibility(ic == 0 ? GONE : VISIBLE);
            if (ic == 0) cover.show(art); else icon.setImageDrawable(new Ic(ic, Ui.TEXT));
            title.setText(name);
            Ui.count(sub, line, 13.5f);
            end.setVisibility(GONE);
            more.setVisibility(GONE);
            setContentDescription(name + ", " + line);
        }
    }

    /** A list on the plain backdrop with fine lines between its rows, that scrolls behind the bars. */
    ListView list() {
        ListView l = new ListView(a) {
            @Override protected void onScrollChanged(int x, int y, int wasX, int wasY) { super.onScrollChanged(x, y, wasX, wasY); shade(this); }
        };
        GradientDrawable d = new GradientDrawable();
        d.setColor(Ui.DIVIDER);
        l.setDivider(d);
        l.setDividerHeight(Math.max(1, Ui.dp(1)));
        l.setHeaderDividersEnabled(false);
        l.setFooterDividersEnabled(false);
        l.setSelector(new GradientDrawable());
        l.setVerticalScrollBarEnabled(false);
        l.setClipToPadding(false);
        l.setCacheColorHint(0);
        l.setOverScrollMode(OVER_SCROLL_NEVER);
        l.setFastScrollEnabled(false);
        return l;
    }

    /** Songs in a list view. Tapping one plays the whole list from there. */
    class Songs extends BaseAdapter {
        List<Track> songs = new ArrayList<Track>();
        void set(List<Track> t) { songs = t; notifyDataSetChanged(); }
        void tapped(int i) { a.playAll(songs, i, false); }
        void menu(int i) { Menus.song(a, songs.get(i), null, -1); }
        /** The line under its title. */
        String by(int i) { return songs.get(i).artist; }
        @Override public int getCount() { return songs.size(); }
        @Override public Object getItem(int i) { return songs.get(i); }
        @Override public long getItemId(int i) { return songs.get(i).id; }
        @Override public View getView(final int i, View old, ViewGroup parent) {
            Row r = old instanceof Row ? (Row) old : new Row(a);
            Track t = songs.get(i), now = player() == null ? null : player().current();
            r.song(t, by(i), now != null && now.id == t.id, player() != null && player().playing(), new Runnable() { @Override public void run() { if (i < songs.size()) menu(i); } });
            if (a.picks.on()) r.pick(a.picks.has(t));
            tap(r, new Runnable() { @Override public void run() { if (i < songs.size()) { if (a.picks.on()) a.picks.toggle(songs.get(i)); else tapped(i); } } });
            r.setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View v) { if (i < songs.size()) a.picks.toggle(songs.get(i)); return true; } });
            return r;
        }
    }

    /** The field to type words into, with a cross that empties it. */
    final class Find extends FrameLayout {
        final EditText field;
        final ImageView clear;
        Find(String hint) {
            super(Page.this.a);
            field = new EditText(a);
            field.setHint(hint);
            field.setSingleLine(true);
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            Ui.fieldGlass(field, false);
            field.setPadding(Ui.dp(52), 0, Ui.dp(52), 0);
            addView(field, new LayoutParams(-1, -2));
            ImageView glass = new ImageView(a);
            glass.setImageDrawable(new Ic(Ic.SEARCH, Ui.TEXT2));
            LayoutParams gl = new LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER_VERTICAL);
            gl.leftMargin = Ui.dp(18);
            addView(glass, gl);
            clear = icon(a, Ic.CLOSE, Ui.TEXT2, 46, "Clear the search", new Runnable() { @Override public void run() { field.setText(""); } });
            clear.setVisibility(GONE);
            LayoutParams xl = new LayoutParams(Ui.dp(46), Ui.dp(46), Gravity.CENTER_VERTICAL | Gravity.END);
            xl.rightMargin = Ui.dp(4);
            addView(clear, xl);
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void onTextChanged(CharSequence s, int i, int n, int m) {}
                @Override public void afterTextChanged(android.text.Editable e) { clear.setVisibility(e.length() == 0 ? GONE : VISIBLE); }
            });
            field.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) { a.hideKeyboard(v); return true; } });
        }
    }

    /** Holding an album, an artist or a folder opens its menu. */
    void hold(View v, final Groups.Group g) {
        v.setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View x) { Menus.group(a, g, false); return true; } });
    }

    /** A message where a list would be, with an optional button. */
    static LinearLayout notice(android.content.Context c, String head, String body, String action, Runnable r, Drawable back) {
        LinearLayout l = column(c);
        l.setBackground(back);
        int p = Ui.dp(20);
        l.setPadding(p, p, p, p);
        TextView h = Ui.text(c, head, 21, Ui.TEXT, Ui.REG);
        l.addView(h);
        TextView b = Ui.text(c, body, 15, back instanceof Frost ? Ui.TEXT_FROST : Ui.TEXT2, Ui.REG);
        b.setLineSpacing(Ui.dp(4), 1f);
        l.addView(b, under(9));
        if (action != null) {
            TextView go = Ui.primary(c, action);
            tap(go, r);
            l.addView(go, under(20));
        }
        return l;
    }
}
