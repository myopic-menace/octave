package com.ev.octave;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/** Choosing what Shuffle all leaves out: all albums, folders or songs with a mark each. A tap counts at once. What is left out comes first when the list opens. */
final class ApartPage extends WorkPage {
    private static final int SONGS = Groups.ARTIST; // artists can't be left out, so their number is free
    static final int[] KINDS = {Groups.ALBUM, Groups.FOLDER, SONGS};
    static final int OF_SONGS = 2;
    private final TextView count, message;
    private final Ui.Seg seg;
    private final Find find;
    private final Marks marks = new Marks();
    /** Groups or songs. */
    private List<Object> items = new ArrayList<Object>();
    private Library from;
    private String words = "";
    private int kind;

    /** kind: which of {@link #KINDS} to begin with. */
    ApartPage(final MainActivity a, int kind) {
        super(a, "Leave music out");
        this.kind = kind;
        list.removeHeaderView(head); // it stays in place, so that the search field does too
        removeView(list);
        LinearLayout page = column(a);
        page.addView(head, new LinearLayout.LayoutParams(-1, -2));
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        addView(page, 0, new LayoutParams(-1, -1));
        count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        head.addView(count, under(10));
        seg = new Ui.Seg(a);
        String[] names = {"Albums", "Folders", "Songs"};
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            Ui.fit(seg.add(names[i])).setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { choose(n); } });
        }
        head.addView(seg, under(6));
        find = new Find("Search");
        find.field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) {}
            @Override public void onTextChanged(CharSequence s, int i, int n, int m) {}
            @Override public void afterTextChanged(Editable e) { words = e.toString(); look(); list.setSelection(0); }
        });
        head.addView(find, under(8));
        message = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
        message.setLineSpacing(Ui.dp(4), 1f);
        head.addView(message, under(18));
        list.setOnScrollListener(new AbsListView.OnScrollListener() { // the keyboard covers half of the list
            @Override public void onScrollStateChanged(AbsListView v, int how) { if (how == SCROLL_STATE_TOUCH_SCROLL) a.hideKeyboard(find.field); }
            @Override public void onScroll(AbsListView v, int first, int shown, int all) {}
        });
        list.setAdapter(marks);
        go.setText("Done");
        seg.choose(kind, false);
        look();
    }

    private void choose(int i) {
        if (i == kind) { up(list); return; }
        kind = i;
        seg.choose(i, true);
        look();
        list.setSelection(0);
    }

    @Override void act() { a.back(); }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        boolean typing = bottom > Ui.dp(150); // the list needs the room more than the button
        go.setVisibility(typing ? GONE : VISIBLE);
        foot.setVisibility(typing ? GONE : VISIBLE);
        head.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), Ui.dp(8));
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(typing ? 12 : 100));
    }

    @Override void refresh() { if (library() != from) look(); else show(); }

    private void look() {
        from = library();
        List<Object> all = new ArrayList<Object>();
        if (from != null) {
            boolean any = !words.trim().isEmpty();
            if (KINDS[kind] == SONGS) all.addAll(any ? Groups.search(from.tracks, words) : Groups.byTitle(from.tracks));
            else for (Groups.Group g : any ? Groups.named(from.groups(KINDS[kind]), words) : from.groups(KINDS[kind])) if (Apart.can(g)) all.add(g);
            if (!any) {
                List<Object> first = new ArrayList<Object>(), rest = new ArrayList<Object>();
                for (Object o : all) (own(o) ? first : rest).add(o);
                first.addAll(rest);
                all = first;
            }
        }
        items = all;
        show();
    }

    private void show() {
        String n = Menus.apartCount(a);
        count.setText(n.equals("Nothing") ? "Tap what Shuffle all should skip." : "Left out now: " + n);
        message.setVisibility(items.isEmpty() ? VISIBLE : GONE);
        String what = kind == 0 ? "albums" : kind == 1 ? "folders" : "songs";
        if (items.isEmpty()) message.setText(words.trim().isEmpty() ? "There are no " + what + " to choose from." : "No " + what + " match “" + words.trim() + "”.");
        marks.notifyDataSetChanged();
    }

    /** Left out itself. */
    private boolean own(Object o) { return o instanceof Track ? a.store.apart.has((Track) o) : a.store.apart.has((Groups.Group) o); }

    /** What it is left out with, in words; null when that is nothing else. */
    private String with(Object o) {
        if (!(o instanceof Track)) return a.store.apart.covers((Groups.Group) o) ? "Left out with its folder" : null;
        return Menus.with(a, (Track) o);
    }

    private void tapped(Object o) {
        if (player() == null) return;
        String with = with(o);
        boolean on = own(o);
        if (with != null && (!on || o instanceof Track)) { Ui.toast(a, with); return; }
        if (o instanceof Track) player().setApart(java.util.Collections.singletonList((Track) o), !on); else player().setApart((Groups.Group) o, !on);
        if (on && with != null) Ui.toast(a, "Still left out with its folder");
        show();
    }

    private final class Marks extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(final int i, View old, ViewGroup parent) {
            Row r = old instanceof Row ? (Row) old : new Row(a);
            final Object o = items.get(i);
            String with = with(o);
            if (o instanceof Track) {
                Track t = (Track) o;
                r.song(t, false, false, null);
                if (with != null) r.sub.setText(with);
            } else {
                Groups.Group g = (Groups.Group) o;
                boolean album = g.kind == Groups.ALBUM;
                r.group(album ? g.tracks : null, album ? 0 : Ic.FOLDER, album ? g.name : Names.place(g.id), with != null ? with : g.sub);
            }
            r.pick(with != null || own(o));
            r.setContentDescription(r.title.getText() + ", " + r.sub.getText());
            tap(r, new Runnable() { @Override public void run() { tapped(o); } });
            return r;
        }
    }
}
