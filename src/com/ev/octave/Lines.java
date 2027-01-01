package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Pieces for quiet sheets and pages, as Everett picked them on 1 January 2027: a line for each thing, what is needed less often behind More, round buttons and pills beside each other. What a line does is read by holding it. */
final class Lines {
    private Lines() {}

    /** Large letters: what would stand at the end of a line goes under the name. */
    static boolean large(View v) { return v.getResources().getConfiguration().fontScale > 1.2f; }

    /** An icon, a name, and what it is set to at the end, or under it where the two don't fit beside each other. */
    static View row(MainActivity a, int icon, String label, String value, final Runnable r) { return row(a, icon, label, value, 0, r); }
    /** end: room that something after the value needs. */
    private static View row(MainActivity a, int icon, String label, String value, int end, final Runnable r) {
        View.OnClickListener tap = new View.OnClickListener() { @Override public void onClick(View x) { r.run(); } };
        LinearLayout v = (LinearLayout) Sheet.row(a, icon, label, null, Ui.TEXT, tap);
        if (value != null) {
            TextView t = Page.line(Ui.text(a, value, 14, Ui.TEXT2, Ui.REG)), name = Ui.text(a, label, 15, Ui.TEXT, Ui.REG);
            int room = Math.min(a.getResources().getDisplayMetrics().widthPixels, Ui.dp(Sheet.SHEET_MAX_DP)) - Ui.dp(130) - end - Ui.wants(name);
            if (room < Math.min(Ui.wants(t), Ui.dp(230))) v = (LinearLayout) Sheet.row(a, icon, label, value, Ui.TEXT, tap);
            else {
                t.setMaxWidth(room);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
                p.leftMargin = Ui.dp(12);
                v.addView(t, p);
            }
        }
        v.setMinimumHeight(Ui.dp(54));
        return v;
    }

    /** As {@link #row}; the sheet closes first. */
    static View leave(MainActivity a, int icon, String label, String value, final Runnable r) {
        return row(a, icon, label, value, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); r.run(); } });
    }

    /** A switch with an icon; about is what it does, shown while it was held. */
    static View flip(MainActivity a, int icon, String label, String about, boolean on, Sheet.OnToggle cb) {
        LinearLayout v = (LinearLayout) Sheet.toggleRow(a, label, about, on, cb);
        v.setMinimumHeight(Ui.dp(54));
        v.setContentDescription(label + ". " + about);
        hold(v, ((LinearLayout) v.getChildAt(0)).getChildAt(1));
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(icon, Ui.TEXT2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
        p.rightMargin = Ui.dp(16);
        v.addView(iv, 0, p);
        return v;
    }

    /** Holding the line shows what it does, and hides it again. */
    static void hold(View line, final View about) {
        about.setVisibility(View.GONE);
        line.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { about.setVisibility(about.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); return true; } });
    }

    /** Puts these behind a line that says More. It makes way for them. */
    static void more(final MainActivity a, LinearLayout into, String what, final View... some) {
        final View[] line = {null};
        line[0] = row(a, Ic.MORE, "More", what, Ui.dp(28), new Runnable() { @Override public void run() {
            line[0].setVisibility(View.GONE);
            for (View v : some) v.setVisibility(View.VISIBLE);
            some[0].performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS.getId(), null);
        } });
        ImageView down = new ImageView(a);
        down.setImageDrawable(new Ic(Ic.DOWN, Ui.TEXT2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20));
        p.leftMargin = Ui.dp(8);
        ((LinearLayout) line[0]).addView(down, p);
        into.addView(line[0]);
        for (View v : some) { v.setVisibility(View.GONE); into.addView(v); }
    }

    /** Round buttons beside each other, each with a word under it. */
    static final class Buttons extends LinearLayout {
        private final MainActivity a;
        Buttons(MainActivity a) { super(a); this.a = a; setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(14), Ui.dp(6)); }

        /** says: what a screen reader calls it. */
        void add(int icon, String name, String says, boolean lit, final Runnable r) {
            LinearLayout c = Page.column(a);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(new Ic(icon, lit ? Ui.MINT : Ui.TEXT));
            int p = Ui.dp(16);
            iv.setPadding(p, p, p, p);
            iv.setBackground(Ui.glassCircle());
            c.addView(iv, new LayoutParams(Ui.dp(54), Ui.dp(54)));
            TextView t = Ui.fit(Ui.text(a, name, 13.5f, lit ? Ui.MINT : Ui.TEXT_FROST, Ui.REG));
            t.setGravity(Gravity.CENTER);
            c.addView(t, Page.under(7));
            c.setContentDescription(says);
            Page.tap(c, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); r.run(); } });
            addView(c, new LayoutParams(0, -2, 1f));
        }
    }

    /** Choices beside each other, as many in a row as fit; the rest go below. */
    static final class Pills extends LinearLayout {
        private final MainActivity a;
        private LinearLayout row;
        private int used;
        Pills(MainActivity a) { super(a); this.a = a; setOrientation(VERTICAL); setPadding(Ui.dp(22), Ui.dp(6), Ui.dp(22), Ui.dp(8)); }

        TextView add(String s, boolean on, final Runnable r) {
            int room = Math.min(a.getResources().getDisplayMetrics().widthPixels, Ui.dp(Sheet.SHEET_MAX_DP)) - Ui.dp(44), gap = Ui.dp(8);
            TextView t = Page.line(Ui.text(a, s, 14, on ? Ui.INK : Ui.TEXT, Ui.SEMI));
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(15), 0, Ui.dp(15), 0);
            t.setMinHeight(Ui.dp(44));
            t.setMinWidth(Ui.dp(48));
            t.setMaxWidth(room);
            t.setBackground(on ? Ui.auroraPill() : Ui.chip());
            t.setSelected(on);
            Page.tap(t, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); r.run(); } });
            t.measure(0, 0);
            if (row == null || used + gap + t.getMeasuredWidth() > room) {
                row = new LinearLayout(a);
                addView(row, Page.under(getChildCount() == 0 ? 0 : 8));
                used = -gap;
            }
            LayoutParams p = new LayoutParams(-2, -2);
            if (row.getChildCount() > 0) p.leftMargin = gap;
            row.addView(t, p);
            used += gap + t.getMeasuredWidth();
            return t;
        }
    }

    /** "2 albums, 4 songs" is "4 songs" in a list. */
    static String last(String sub) { int i = sub.lastIndexOf(", "); return i < 0 ? sub : sub.substring(i + 2); }
}
