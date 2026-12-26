package com.ev.octave;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.*;

/**
 * Tune by ear, on top of the equalizer: which of two sounds is better, five times, and then ten times more for each
 * slider if that is wanted. Nothing is saved until the end.
 */
final class EarPage extends Page {
    private final int[] start;
    private final Runnable close;
    private EarTest test;
    private final LinearLayout body;
    private ScrollView scroll;
    /** What plays: A (0) or B (1); in the end before (0) or new (1). -1 when neither was tapped yet. */
    private int side = -1;
    private final boolean[] heard = new boolean[2];

    EarPage(MainActivity a, int[] levels, Runnable close) {
        super(a);
        start = levels.clone();
        this.close = close;
        setBackground(new Backdrop());
        setClickable(true);
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        body = column(a);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));
        begin();
    }

    private void begin() {
        test = new EarTest(start, new java.util.Random());
        test.bigger = a.prefs().getInt("bigger", 1);
        next();
    }

    /** A new round, or the end. */
    private void next() {
        heard[0] = heard[1] = false;
        side = -1;
        if (test.done) play(1); else if (player() != null) player().hear(null);
        fill();
        scroll.scrollTo(0, 0);
    }

    private void play(int which) {
        if (player() == null) return;
        side = which;
        heard[which] = true;
        if (test.done) player().hear(which == 0 ? test.from : test.now, test.from, test.now);
        else player().hear(test.sound(which), test.sound(0), test.sound(1));
        if (!player().playing()) player().toggle();
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        body.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), bottom + Ui.dp(20));
    }

    /** The app was left or other headphones came: nothing is being compared until it is tapped again. */
    @Override void refresh() {
        if (player() == null || side < 0 || player().heard() != null) return;
        side = -1;
        fill();
    }

    private void fill() {
        body.removeAllViews();
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(Ui.dp(48));
        EqualizerPage.head(a, bar, "Tune by ear", line(Ui.text(a, test.done ? "Done" : "Round " + (test.round + 1) + " of " + test.rounds(), 14, Ui.TEXT_FROST, Ui.REG)));
        body.addView(bar);
        if (test.done) end(); else round();
    }

    private void big(String s, String under) {
        TextView t = Ui.h2(a, s, 25);
        t.setAccessibilityHeading(true);
        body.addView(t, under(26));
        TextView u = Ui.text(a, under, 15, Ui.TEXT_FROST, Ui.REG);
        u.setLineSpacing(Ui.dp(3), 1f);
        body.addView(u, under(6));
    }

    private void round() {
        LinearLayout dots = new LinearLayout(a);
        for (int i = 0; i < test.rounds(); i++) {
            View d = new View(a);
            if (i <= test.round) d.setBackground(Ui.auroraPill()); else { GradientDrawable g = new GradientDrawable(); g.setColor(Ui.TRACK); g.setCornerRadius(Ui.dp(3)); d.setBackground(g); }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(5), 1f);
            if (i > 0) p.leftMargin = Ui.dp(6);
            dots.addView(d, p);
        }
        body.addView(dots, under(24));
        big("Which one sounds better?", "Listen to " + test.listen() + ".");

        LinearLayout ab = new LinearLayout(a);
        for (int i = 0; i < 2; i++) {
            final int n = i;
            boolean now = side == i;
            LinearLayout t = column(a);
            t.setGravity(Gravity.CENTER);
            t.setBackground(now ? new Ui.AuroraFill(Ui.R_CARD) : Ui.glassCard(Ui.R_CARD));
            TextView letter = Ui.text(a, i == 0 ? "A" : "B", 54, now ? Ui.INK : Ui.TEXT, Ui.LIGHT), says = Ui.text(a, now ? "Playing" : heard[i] ? "Listen again" : "Listen", 15, now ? Ui.INK : Ui.TEXT_FROST, Ui.REG);
            letter.setGravity(Gravity.CENTER);
            says.setGravity(Gravity.CENTER);
            t.addView(letter);
            t.addView(says, under(4));
            t.setSelected(now);
            t.setContentDescription((i == 0 ? "A, " : "B, ") + says.getText());
            tap(t, new Runnable() { @Override public void run() { play(n); fill(); } });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(180), 1f);
            if (i > 0) p.leftMargin = Ui.dp(14);
            ab.addView(t, p);
        }
        body.addView(ab, under(24));

        body.addView(Ui.text(a, "Difference", 15, Ui.TEXT, Ui.MED), under(22));
        EqualizerPage.Halves more = new EqualizerPage.Halves(a, "1×", "2×", "3×") { @Override void tapped(int i) {
            test.bigger = i + 1;
            EarPage.this.a.prefs().edit().putInt("bigger", i + 1).apply();
            if (side >= 0) play(side);
            fill();
        } };
        more.choose(test.bigger - 1);
        for (int i = 0; i < 3; i++) more.getChildAt(i).setContentDescription(i == 0 ? "Difference as it is" : "Difference " + (i + 1) + " times as big");
        body.addView(more, under(8));
        TextView why = Ui.text(a, test.bigger == 1 ? "Hard to hear? Make it bigger." : "Only while you compare. Your sound takes the normal step.", 14, Ui.TEXT2, Ui.REG);
        body.addView(why, under(8));

        boolean both = heard[0] && heard[1] && side >= 0;
        final TextView yes = Ui.oneLine(both ? Ui.primary(a, (side == 0 ? "A" : "B") + " sounds better") : Ui.quiet(a, "Listen to both first"), 0.6f);
        if (both) tap(yes, new Runnable() { @Override public void run() { vote(side); } });
        else { yes.setEnabled(false); yes.setAlpha(0.6f); }
        body.addView(yes, tall(22));
        TextView no = Ui.oneLine(Ui.quiet(a, "I can’t tell"), 0.6f);
        tap(no, new Runnable() { @Override public void run() { vote(-1); } });
        body.addView(no, tall(10));
    }

    private static LinearLayout.LayoutParams tall(int gap) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(54)); p.topMargin = Ui.dp(gap); return p; }

    private void vote(int which) {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        test.pick(which);
        next();
    }

    private void end() {
        big("Here is your sound", test.says());
        Sliders s = new Sliders(a, test.now, Ui.dp(180), null);
        body.addView(s, under(18));
        EqualizerPage.Halves two = new EqualizerPage.Halves(a, "Before", "New") { @Override void tapped(int i) { play(i); fill(); } };
        two.choose(side);
        body.addView(two, under(16));

        TextView keep = Ui.oneLine(Ui.primary(a, "Name it and save"), 0.6f), use = Ui.oneLine(Ui.quiet(a, "Use it without a name"), 0.6f);
        tap(keep, new Runnable() { @Override public void run() { Menus.saveSound(a, test.now.clone(), new Runnable() { @Override public void run() { use(); } }); } });
        tap(use, new Runnable() { @Override public void run() { use(); } });
        body.addView(keep, tall(22));
        body.addView(use, tall(10));
        LinearLayout row = new LinearLayout(a);
        TextView more = Ui.oneLine(Ui.quiet(a, "10 more rounds"), 0.45f), again = Ui.oneLine(Ui.quiet(a, "Start over"), 0.45f);
        tap(more, new Runnable() { @Override public void run() { test.more(); next(); } });
        tap(again, new Runnable() { @Override public void run() { begin(); } });
        row.addView(more, new LinearLayout.LayoutParams(0, Ui.dp(54), 1.35f)); // the longer words
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(54), 1f);
        p.leftMargin = Ui.dp(10);
        row.addView(again, p);
        body.addView(row, under(10));
        TextView why = Ui.text(a, "The next 10 go through the sliders one by one, in smaller steps.", 14, Ui.TEXT2, Ui.REG);
        why.setGravity(Gravity.CENTER);
        body.addView(why, under(10));
    }

    private void use() {
        if (player() == null) return;
        player().setTone(test.now, 100, true);
        close.run();
    }
}
