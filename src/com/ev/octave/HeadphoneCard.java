package com.ev.octave;

import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/**
 * The headphones that are playing, in a sheet: battery, noise control, how much of the outside comes in, and their equalizer.
 * As Ev picked it in Octave lab 3 on 22 December 2026: all open, line icon, battery as numbers, round buttons in the accent, the slider under them.
 */
final class HeadphoneCard extends LinearLayout {
    private final MainActivity a;
    private final ImageView picture;
    private final TextView name, battery, words, again, sound;
    private final LinearLayout modes, much;
    private final SeekBar slider;
    private final Kept kept;
    private final List<Headset.Mode> shown = new ArrayList<Headset.Mode>();
    private boolean dragging, filling;

    HeadphoneCard(final MainActivity a) {
        super(a);
        this.a = a;
        setOrientation(VERTICAL);
        setPadding(Ui.dp(22), Ui.dp(8), Ui.dp(22), 0);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        picture = new ImageView(a);
        int pad = Ui.dp(11);
        picture.setPadding(pad, pad, pad, pad);
        picture.setBackground(Ui.glassCircle());
        LayoutParams pl = new LayoutParams(Ui.dp(46), Ui.dp(46));
        pl.rightMargin = Ui.dp(14);
        head.addView(picture, pl);
        LinearLayout col = Page.column(a);
        name = Page.line(Ui.text(a, "", 17, Ui.TEXT, Ui.MED));
        name.setAccessibilityHeading(true);
        battery = Ui.tabular(Ui.text(a, "", 14, Ui.TEXT_FROST, Ui.REG));
        col.addView(name);
        col.addView(battery, Page.under(3));
        head.addView(col, new LayoutParams(0, -2, 1f));
        addView(head);

        words = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
        words.setLineSpacing(Ui.dp(4), 1f);
        addView(words, Page.under(18));
        again = Ui.outline(a, "Try again", Ui.TEXT);
        again.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { a.connectHeadphones(true); } });
        addView(again, Page.under(16));

        modes = Page.column(a);
        addView(modes, Page.under(18));

        much = Page.column(a);
        LinearLayout ends = new LinearLayout(a);
        ends.addView(Ui.text(a, "Less outside sound", 14, Ui.TEXT_FROST, Ui.REG), new LayoutParams(0, -2, 1f));
        ends.addView(Ui.text(a, "More", 14, Ui.TEXT_FROST, Ui.REG));
        ends.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        much.addView(ends);
        slider = new SeekBar(a);
        Ui.styleSlider(slider, null);
        slider.setPadding(Ui.dp(13), 0, Ui.dp(13), 0);
        slider.setContentDescription("How much outside sound you hear");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (!filling) a.phones.setLevel(low + v); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; }
        });
        much.addView(slider, new LayoutParams(-1, Ui.dp(44)));
        addView(much, Page.under(16));

        View hair = new View(a);
        hair.setBackgroundColor(Ui.DIVIDER);
        LayoutParams hl = new LayoutParams(-1, Math.max(1, Ui.dp(1)));
        hl.topMargin = Ui.dp(14);
        addView(hair, hl);
        LinearLayout eq = new LinearLayout(a);
        eq.setGravity(Gravity.CENTER_VERTICAL);
        eq.setMinimumHeight(Ui.dp(56));
        ImageView tune = new ImageView(a);
        tune.setImageDrawable(new Ic(Ic.TUNE, Ui.TEXT));
        LayoutParams tl = new LayoutParams(Ui.dp(22), Ui.dp(22));
        tl.rightMargin = Ui.dp(12);
        eq.addView(tune, tl);
        eq.addView(Page.line(Ui.text(a, "Equalizer", 16, Ui.TEXT, Ui.REG)), new LayoutParams(0, -2, 1f));
        sound = Page.line(Ui.text(a, "", 16, Ui.TEXT_FROST, Ui.REG));
        eq.addView(sound);
        ImageView go = new ImageView(a);
        go.setImageDrawable(new Ic(Ic.CHEVRON, Ui.TEXT_FROST));
        LayoutParams gl = new LayoutParams(Ui.dp(20), Ui.dp(20));
        gl.leftMargin = Ui.dp(6);
        eq.addView(go, gl);
        Page.tap(eq, new Runnable() { @Override public void run() { Sheet.dismissCurrent(); a.openEqualizer(); } });
        addView(eq);
        kept = new Kept(a, false);
        kept.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        addView(kept);
        refresh();
    }

    /** The mode they are in, for a line somewhere else; null while that isn't known. */
    static String mode(MainActivity a) {
        Headset h = a.phones.headset();
        if (h != null) synchronized (h) { for (Headset.Mode m : h.modes) if (m.id == h.mode) return m.name; }
        return null;
    }

    /** What the slider's left end stands for. */
    private int low;

    static int icon(String name) { return Sony.overEar(name) || name != null && name.contains("Headphones") ? Ic.OVER_EAR : Ic.EARBUDS; }

    void refresh() {
        Headphones p = a.phones;
        String n = p.name();
        if (n == null) return;
        name.setText(n);
        Ic now = (Ic) picture.getDrawable();
        if (now == null || now.type != icon(n)) picture.setImageDrawable(new Ic(icon(n), Ui.TEXT));
        if (a.player != null) sound.setText(Menus.toneName(a.player));
        kept.refresh();
        Headset h = p.headset();
        boolean busy = p.state() == Headphones.BUSY;
        show(words, busy);
        show(again, busy);
        if (busy) words.setText("They don’t answer. Another app may be connected to them, such as the one from " + (n.contains("Bose") ? "Bose" : "Sony") + ".");
        if (h == null) {
            show(battery, !busy);
            battery.setText("Connecting…");
            battery.setContentDescription(null);
            show(modes, false);
            show(much, false);
            return;
        }
        synchronized (h) {
            battery.setText(text(h, false));
            battery.setContentDescription(text(h, true));
            show(battery, battery.length() > 0);
            show(modes, !h.modes.isEmpty());
            if (!same(h.modes)) build(h.modes);
            choose(h.mode);
            show(much, h.levelCounts());
            if (!dragging && h.level != Headset.UNKNOWN) {
                filling = true;
                low = h.least;
                slider.setMax(h.most - h.least);
                slider.setProgress(h.level - h.least);
                filling = false;
            }
        }
    }

    private static void show(View v, boolean on) { if ((v.getVisibility() == VISIBLE) != on) v.setVisibility(on ? VISIBLE : GONE); }

    /** All that is known: "85%", or "L 90%  ·  R 70%  ·  Case 55%". */
    private static String text(Headset h, boolean spoken) {
        StringBuilder s = new StringBuilder();
        part(s, "", h.whole, spoken);
        part(s, spoken ? "Left " : "L ", h.left, spoken);
        part(s, spoken ? "Right " : "R ", h.right, spoken);
        part(s, "Case ", h.box, spoken);
        if (h.charging && s.length() > 0) s.append(", charging");
        return s.toString();
    }

    private static void part(StringBuilder s, String what, int percent, boolean spoken) {
        if (percent == Headset.UNKNOWN) return;
        if (s.length() > 0) s.append(spoken ? ", " : "  ·  ");
        s.append(what).append(percent).append('%');
    }

    private boolean same(List<Headset.Mode> m) {
        if (m.size() != shown.size()) return false;
        for (int i = 0; i < m.size(); i++) if (m.get(i).id != shown.get(i).id || !m.get(i).name.equals(shown.get(i).name)) return false;
        return true;
    }

    /** Up to four beside each other; a set of your own from the Bose app can be longer and goes on below. */
    private void build(List<Headset.Mode> m) {
        shown.clear();
        shown.addAll(m);
        modes.removeAllViews();
        int across = m.size() <= 4 ? Math.max(3, m.size()) : m.size() <= 6 ? 3 : 4;
        LinearLayout row = null;
        for (int i = 0; i < m.size(); i++) {
            if (i % across == 0) { row = new LinearLayout(a); modes.addView(row, Page.under(i == 0 ? 0 : 14)); }
            final Headset.Mode one = m.get(i);
            LinearLayout b = Page.column(a);
            b.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(new Ic(one.kind == Headset.QUIET ? Ic.MOON : one.kind == Headset.OUTSIDE ? Ic.WAVES : one.kind == Headset.OFF ? Ic.NONE : one.kind == Headset.AROUND ? Ic.AROUND : Ic.PERSON, Ui.TEXT));
            int pad = Ui.dp(16);
            iv.setPadding(pad, pad, pad, pad);
            b.addView(iv, new LayoutParams(Ui.dp(54), Ui.dp(54)));
            TextView t = Ui.text(a, one.name, 13.5f, Ui.TEXT_FROST, Ui.REG);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(t.getTextSize(), Ui.dp(17))); // the longest name still fits in its third of a small screen
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.addView(t, Page.under(7));
            b.setContentDescription(one.name);
            Page.tap(b, new Runnable() { @Override public void run() { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); choose(one.id); a.phones.choose(one.id); } });
            row.addView(b, new LayoutParams(0, -2, 1f));
        }
        while (row != null && row.getChildCount() < across) row.addView(new View(a), new LayoutParams(0, 1, 1f));
    }

    private void choose(int mode) {
        for (int i = 0; i < shown.size(); i++) {
            LinearLayout row = (LinearLayout) modes.getChildAt(i / ((LinearLayout) modes.getChildAt(0)).getChildCount());
            LinearLayout b = (LinearLayout) row.getChildAt(i % row.getChildCount());
            boolean on = shown.get(i).id == mode;
            if (b.isSelected() == on && b.getChildAt(0).getBackground() != null) continue;
            b.setSelected(on);
            ImageView iv = (ImageView) b.getChildAt(0);
            iv.setBackground(on ? Ui.auroraPill() : Ui.glassCircle());
            ((Ic) iv.getDrawable()).setColor(on ? Ui.INK : Ui.TEXT);
            ((TextView) b.getChildAt(1)).setTextColor(on ? Ui.TEXT : Ui.TEXT_FROST);
        }
    }
}
