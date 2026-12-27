package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Several songs picked at once, by holding one or with the word Select, and what can be done with them: a bar in the
 * place of the small player, as Everett picked it in the file lab.
 */
final class Picks extends LinearLayout {
    private final MainActivity a;
    /** In the order they were picked. */
    private final Set<Long> ids = new LinkedHashSet<Long>();
    private boolean on;
    private final TextView count, all, apart;
    private final List<View> acts = new ArrayList<View>();
    private final List<TextView> labels = new ArrayList<TextView>();

    Picks(final MainActivity a) {
        super(a);
        this.a = a;
        setBackground(new Glass(Glass.FLOAT, Ui.R_CARD));
        setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(8));
        setClickable(true); // nothing underneath can be tapped through it
        count = cell(Ic.CLOSE, "", Ui.TEXT, new Runnable() { @Override public void run() { end(); } });
        all = cell(Ic.CHECK, "All", Ui.TEXT, new Runnable() { @Override public void run() {
            List<Track> t = a.front().shown();
            boolean every = !t.isEmpty();
            for (Track x : t) every &= ids.contains(x.id);
            if (every) ids.clear(); else for (Track x : t) ids.add(x.id);
            a.picked();
        } });
        acts.add(cell(Ic.LIST, "Queue", Ui.TEXT, new Runnable() { @Override public void run() {
            if (a.player != null) a.player.addLast(new ArrayList<Long>(ids));
            Ui.toast(a, Groups.count(ids.size(), "song") + " added to the queue");
            end();
        } }));
        acts.add(cell(Ic.PLUS, "Playlist", Ui.TEXT, new Runnable() { @Override public void run() { Menus.addTo(a, songs(), ""); } }));
        acts.add(apart = cell(Ic.MINUS, "Leave out", Ui.TEXT, new Runnable() { @Override public void run() { apart(); } }));
        acts.add(cell(Ic.TRASH, "Delete", Ui.LOW, new Runnable() { @Override public void run() { a.delete(songs()); } }));
    }

    /** Every one of them is left out of Shuffle all by itself, so it can only be about putting them back. */
    private boolean out() {
        if (ids.isEmpty()) return false;
        for (Track t : songs()) if (!a.store.apart.has(t)) return false;
        return true;
    }

    private void apart() {
        if (a.player == null) return;
        final boolean on = !out();
        final List<Track> some = new ArrayList<Track>();
        for (Track t : songs()) if (a.store.apart.has(t) != on) some.add(t);
        final int n = ids.size();
        end();
        a.player.setApart(some, on);
        a.note.show(Groups.count(n, "song") + (on ? " left out of Shuffle all" : " back in Shuffle all"), new Runnable() { @Override public void run() { if (a.player != null) a.player.setApart(some, !on); } });
    }

    private TextView cell(int icon, String label, int color, final Runnable r) {
        LinearLayout c = Page.column(a);
        c.setGravity(Gravity.CENTER);
        c.setMinimumHeight(Ui.dp(60));
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(icon, color));
        c.addView(iv, new LayoutParams(Ui.dp(22), Ui.dp(22)));
        TextView t = Ui.text(a, label, 13, color, Ui.REG);
        t.setSingleLine(true);
        labels.add(t);
        c.addView(t, Page.under(5));
        t.setGravity(Gravity.CENTER);
        final boolean close = icon == Ic.CLOSE || icon == Ic.CHECK; // these work with nothing picked
        Page.tap(c, new Runnable() { @Override public void run() { if (close || !ids.isEmpty()) r.run(); } });
        addView(c, new LayoutParams(0, -2, 1f));
        return t;
    }

    /** All words in one size, the largest at which they stand beside each other; a longer word gets more of the width. */
    @Override protected void onMeasure(int w, int h) {
        float full = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()), size = full, room = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight();
        float least = Ui.dp(34), gap = Ui.dp(7);
        float[] wide = new float[labels.size()];
        for (; ; size *= 0.97f) {
            float sum = 0;
            for (int i = 0; i < wide.length; i++) {
                android.text.TextPaint p = new android.text.TextPaint(labels.get(i).getPaint());
                p.setTextSize(size);
                sum += wide[i] = Math.max(least, p.measureText(labels.get(i).getText().toString())) + gap;
            }
            if (sum <= room || size < full * 0.3f) break;
        }
        for (int i = 0; i < wide.length; i++) {
            TextView t = labels.get(i);
            if (Math.abs(t.getTextSize() - size) > 0.1f) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
            LayoutParams l = (LayoutParams) ((View) t.getParent()).getLayoutParams();
            if (l.weight != wide[i]) { l.weight = wide[i]; ((View) t.getParent()).requestLayout(); }
        }
        super.onMeasure(w, h);
    }

    boolean on() { return on; }
    boolean has(Track t) { return ids.contains(t.id); }

    List<Track> songs() {
        List<Track> out = new ArrayList<Track>();
        Library l = a.player == null ? null : a.player.library();
        for (long id : ids) { Track t = l == null ? null : l.get(id); if (t != null) out.add(t); }
        return out;
    }

    /** t: the song to begin with, or null. */
    void begin(Track t) {
        on = true;
        ids.clear();
        if (t != null) ids.add(t.id);
        a.hideKeyboard(this);
        a.picked();
    }

    void toggle(Track t) {
        if (!on) { begin(t); return; }
        if (!ids.remove(t.id)) ids.add(t.id);
        a.picked();
    }

    void end() { if (on) { clear(); a.picked(); } }
    /** Without telling the screens, which are about to change anyway. */
    void clear() { on = false; ids.clear(); }

    /** Songs can go while they are picked. */
    void refresh() {
        Library l = a.player == null ? null : a.player.library();
        if (l != null) ids.retainAll(l.ids());
        count.setText(Groups.number(ids.size()) + " picked");
        ((View) all.getParent()).setContentDescription("Pick all songs in this list");
        ((View) count.getParent()).setContentDescription(ids.size() + " picked. Stop picking");
        boolean out = out();
        apart.setText(out ? "Put back" : "Leave out");
        ((ImageView) ((LinearLayout) apart.getParent()).getChildAt(0)).setImageDrawable(new Ic(out ? Ic.PLUS : Ic.MINUS, Ui.TEXT));
        ((View) apart.getParent()).setContentDescription(out ? "Put back in Shuffle all" : "Leave out of Shuffle all");
        for (View v : acts) { v = (View) v.getParent(); v.setAlpha(ids.isEmpty() ? 0.4f : 1f); v.setEnabled(!ids.isEmpty()); }
    }

    /** The round mark at the start of a row. */
    static final class Tick extends ImageView {
        private boolean on, drawn;
        Tick(android.content.Context c) {
            super(c);
            int p = Ui.dp(4);
            setPadding(p, p, p, p);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void set(boolean on) {
            if (drawn && on == this.on) return;
            drawn = true;
            this.on = on;
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            d.setColor(on ? Ui.MINT : 0);
            if (!on) d.setStroke(Ui.dp(2), 0xFF7D88A5);
            setBackground(d);
            setImageDrawable(on ? new Ic(Ic.CHECK, Ui.INK) : null);
        }
        boolean on() { return on; }
        /** Says "ticked" or "not ticked" for the whole row; {@link View#GONE} means it is not a row to tick. */
        AccessibilityDelegate says() {
            return new AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                if (getVisibility() != VISIBLE) return;
                i.setClassName("android.widget.CheckBox");
                i.setCheckable(true);
                i.setChecked(on);
            } };
        }
    }

    /** What was just done, with Undo beside it, for a few seconds. */
    static final class Note extends LinearLayout {
        private final MainActivity a;
        private final TextView text;
        private Runnable undo;
        private final Runnable over = new Runnable() { @Override public void run() { hide(); } };

        Note(MainActivity a) {
            super(a);
            this.a = a;
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(new Glass(Glass.FLOAT, Ui.R_CARD));
            setMinimumHeight(Ui.dp(64));
            setPadding(Ui.dp(20), Ui.dp(7), Ui.dp(8), Ui.dp(7));
            setClickable(true);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            text = Ui.text(a, "", 15.5f, Ui.TEXT, Ui.REG);
            text.setMaxLines(3);
            addView(text, new LayoutParams(0, -2, 1f));
            TextView b = Ui.text(a, "Undo", 15.5f, Ui.MINT, Ui.SEMI);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(Ui.dp(48));
            b.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            Page.tap(b, new Runnable() { @Override public void run() { Runnable r = undo; hide(); if (r != null) r.run(); } });
            addView(b);
        }

        boolean on() { return undo != null; }
        void show(String s, Runnable undo) { show(s, null, undo); }
        /** more: a smaller line under it, or null. */
        void show(String s, String more, Runnable undo) {
            this.undo = undo;
            android.text.SpannableString all = new android.text.SpannableString(more == null ? s : s + "\n" + more);
            if (more != null) {
                all.setSpan(new android.text.style.RelativeSizeSpan(13.5f / 15.5f), s.length() + 1, all.length(), 0);
                all.setSpan(new android.text.style.ForegroundColorSpan(Ui.TEXT_FROST), s.length() + 1, all.length(), 0);
            }
            text.setText(all);
            removeCallbacks(over);
            postDelayed(over, 9000);
            a.picked();
        }
        void hide() { if (undo == null) return; undo = null; removeCallbacks(over); a.picked(); }
    }
}
