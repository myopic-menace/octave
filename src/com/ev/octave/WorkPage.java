package com.ev.octave;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** A page from Settings that changes songs: what to do, a list that shows each change first, and one button at the bottom. */
abstract class WorkPage extends Page {
    final ListView list;
    final LinearLayout head;
    final TextView go;
    final View foot;

    WorkPage(final MainActivity a, String name) {
        super(a);
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        list = list();
        head = column(a);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.addView(back);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
        hl.leftMargin = Ui.dp(14);
        TextView h = line(Ui.h2(a, name, 20));
        h.setAccessibilityHeading(true);
        bar.addView(h, hl);
        head.addView(bar);
        list.addHeaderView(head, null, false);
        addView(list, new LayoutParams(-1, -1));

        foot = new View(a);
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x000B1226, 0xF20B1226, 0xFF0B1226}));
        addView(foot, new LayoutParams(-1, Ui.dp(140), Gravity.BOTTOM));
        go = Ui.oneLine(Ui.primary(a, ""), 0.6f);
        tap(go, new Runnable() { @Override public void run() { act(); } });
        addView(go, new LayoutParams(-1, Ui.dp(58), Gravity.BOTTOM));
    }

    /** The button was tapped. */
    abstract void act();

    TextView sub() { return Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG); }

    /** What it asks before it goes online: an icon in a circle, the question and what will happen. */
    LinearLayout question(int icon, String question, TextView more) {
        LinearLayout m = column(a);
        m.setGravity(Gravity.CENTER_HORIZONTAL);
        m.setPadding(Ui.dp(14), Ui.dp(48), Ui.dp(14), 0);
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(icon, Ui.MINT));
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0x1AFFFFFF);
        iv.setBackground(d);
        int pad = Ui.dp(26);
        iv.setPadding(pad, pad, pad, pad);
        m.addView(iv, new LinearLayout.LayoutParams(Ui.dp(92), Ui.dp(92)));
        TextView q = Ui.text(a, question, 21, Ui.TEXT, Ui.MED);
        q.setGravity(Gravity.CENTER);
        m.addView(q, under(22));
        more.setGravity(Gravity.CENTER);
        more.setLineSpacing(Ui.dp(4), 1f);
        m.addView(more, under(12));
        return m;
    }

    /** A name with a line under it, and room for something at the end. */
    LinearLayout row(String name, TextView sub) {
        LinearLayout r = new LinearLayout(a), w = column(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(62));
        r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        w.addView(Ui.text(a, name, 16, Ui.TEXT, Ui.MED));
        w.addView(sub, under(2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        p.rightMargin = Ui.dp(12);
        r.addView(w, p);
        return r;
    }

    /** The row that says which songs it is about. */
    LinearLayout whereRow(TextView where, Runnable r) {
        LinearLayout w = row("Where", where);
        ImageView down = new ImageView(a);
        down.setImageDrawable(new Ic(Ic.DOWN, Ui.TEXT2));
        w.addView(down, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        tap(w, r);
        return w;
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        head.setPadding(0, top + Ui.dp(14), 0, 0);
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(110));
        LayoutParams p = (LayoutParams) go.getLayoutParams();
        p.leftMargin = p.rightMargin = Ui.dp(20);
        p.bottomMargin = bottom + Ui.dp(20);
        go.setLayoutParams(p);
        foot.getLayoutParams().height = bottom + Ui.dp(130);
        foot.requestLayout();
    }

    @Override void toTop() { list.smoothScrollToPosition(0); }

    /** The button counts along while files are being changed. */
    void watch() {
        go.setVisibility(VISIBLE);
        FileJob j = FileJob.now;
        j.watcher = new FileJob.Watcher() { @Override public void moved(int done, int total) { go.setText("Changing " + done + " of " + total); } };
        go.setText("Changing " + j.done + " of " + j.total);
    }
}
