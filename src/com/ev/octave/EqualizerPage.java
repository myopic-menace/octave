package com.ev.octave;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

import java.util.List;

/** Ten sliders and how strong they are together, the original to compare with, the ready-made and own sounds, what Octave does by itself, and the way to tune by ear, as Everett picked them in the equalizer lab. */
final class EqualizerPage extends Page {
    private final ScrollView scroll;
    private final LinearLayout body, sounds;
    private final Sliders sliders;
    private final Strength strength;
    private final Sheet.Switch on;
    private final Halves compare;
    private final View byEar;
    private final TextView trouble, whose;
    private EarPage ear;

    EqualizerPage(final MainActivity a) {
        super(a);
        player().setTuning(true);
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        body = column(a);
        body.setClipChildren(false); // the number over a finger at the top of a slider

        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        whose = line(Ui.text(a, Output.name(player().output()), 14, Ui.TEXT_FROST, Ui.REG));
        head(a, bar, "Equalizer", whose);
        on = new Sheet.Switch(a, player().toneOn());
        final FrameLayout hold = new FrameLayout(a); // the switch is 32dp high, its place to tap 48
        hold.addView(on, new LayoutParams(Ui.dp(54), Ui.dp(32), Gravity.CENTER));
        hold.setFocusable(true);
        hold.setContentDescription("Equalizer");
        hold.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName("android.widget.Switch"); i.setCheckable(true); i.setChecked(on.on); }
        });
        hold.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            change(!on.on);
        } });
        bar.addView(hold, new LinearLayout.LayoutParams(Ui.dp(62), Ui.dp(48)));
        body.addView(bar);

        sliders = new Sliders(a, player().tone(), Ui.dp(290), new Runnable() { @Override public void run() { change(true); } });
        body.addView(sliders, under(20));
        strength = new Strength(a) { @Override void moved(int percent) { sliders.follow(percent); change(true); } };
        body.addView(strength, under(8));

        compare = new Halves(a, "Original", "Yours") { @Override void tapped(int i) { original(i == 0); } };
        body.addView(compare, under(8));
        sounds = column(a);
        body.addView(sounds, under(16));

        pair = pair();
        body.addView(pair, under(16));
        helpers = helpers();
        body.addView(helpers, under(16));
        byEar = byEar();
        body.addView(byEar, under(16));
        trouble = Ui.text(a, "This phone doesn’t let Octave change its sound, so the sliders do nothing here.", 15, Ui.TEXT2, Ui.REG);
        trouble.setLineSpacing(Ui.dp(4), 1f);
        body.addView(trouble, under(20));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));
    }

    /** The round way back, and the page's name over a smaller line. */
    static void head(final MainActivity a, LinearLayout bar, String name, TextView below) {
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.addView(back);
        LinearLayout h = column(a);
        h.addView(Ui.fit(Ui.h2(a, name, 20)));
        h.addView(below, under(2));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
        hl.leftMargin = Ui.dp(14);
        bar.addView(h, hl);
    }

    /** What the headphones do themselves: keep the sound, and noise control. */
    private final LinearLayout pair;
    private Kept kept;
    private LinearLayout noise;
    private View between;
    private TextView mode;

    private LinearLayout pair() {
        LinearLayout l = column(a);
        l.setBackground(Ui.glassCard(Ui.R_CARD));
        l.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(14), Ui.dp(4));
        kept = new Kept(a);
        l.addView(kept, new LinearLayout.LayoutParams(-1, -2));
        between = new View(a);
        between.setBackgroundColor(Ui.DIVIDER);
        l.addView(between, new LinearLayout.LayoutParams(-1, Ui.dp(1)));
        noise = new LinearLayout(a);
        noise.setGravity(Gravity.CENTER_VERTICAL);
        noise.setMinimumHeight(Ui.dp(64));
        noise.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        ImageView i = new ImageView(a), go = new ImageView(a);
        i.setImageDrawable(new Ic(Ic.MOON, Ui.TEXT));
        go.setImageDrawable(new Ic(Ic.CHEVRON, Ui.TEXT2));
        noise.addView(i, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
        LinearLayout w = column(a);
        w.addView(Ui.text(a, "Noise and outside sound", 16, Ui.TEXT, Ui.MED));
        mode = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        w.addView(mode, under(1));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = Ui.dp(14);
        noise.addView(w, wl);
        noise.addView(go, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        tap(noise, new Runnable() { @Override public void run() { a.openHeadphones(); } });
        l.addView(noise, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    /** The headphones said something, or are gone. */
    void headphones() {
        kept.refresh();
        String now = HeadphoneCard.mode(a);
        boolean known = now != null, can = kept.getVisibility() == VISIBLE;
        if (known) Ui.setTextSteady(mode, now);
        noise.setVisibility(known ? VISIBLE : GONE);
        between.setVisibility(known && can ? VISIBLE : GONE);
        pair.setVisibility(known || can ? VISIBLE : GONE);
    }

    /** The two things that Octave can do by itself, each with a switch and a line that says what it does now. */
    private final LinearLayout helpers;
    private final Sheet.Switch[] switches = new Sheet.Switch[2];
    private final TextView[] notes = new TextView[2];

    private LinearLayout helpers() {
        LinearLayout l = column(a);
        l.setBackground(Ui.glassCard(Ui.R_CARD));
        l.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(14), Ui.dp(4));
        for (int i = 0; i < 2; i++) {
            final int n = i;
            LinearLayout r = new LinearLayout(a), w = column(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(Ui.dp(64));
            r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            ImageView m = new ImageView(a);
            m.setImageDrawable(new Ic(i == 0 ? Ic.SPARK : Ic.WAVES, Ui.TEXT));
            r.addView(m, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
            w.addView(Ui.text(a, i == 0 ? "Adjust each song" : "Fuller when quiet", 16, Ui.TEXT, Ui.MED));
            notes[i] = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
            w.addView(notes[i], under(1));
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
            wl.leftMargin = Ui.dp(14);
            wl.rightMargin = Ui.dp(12);
            r.addView(w, wl);
            final Sheet.Switch s = switches[i] = new Sheet.Switch(a, false);
            r.addView(s, new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(32)));
            r.setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName("android.widget.Switch"); i.setCheckable(true); i.setChecked(s.on); }
            });
            tap(r, new Runnable() { @Override public void run() {
                PlayerService p = player();
                if (p == null) return;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (!s.on && !p.toneOn()) p.setTone(sliders.levels, sliders.strength, true); // they are part of the equalizer
                if (n == 0) p.setSmart(!s.on); else p.setFuller(!s.on);
            } });
            if (i > 0) { View line = new View(a); line.setBackgroundColor(Ui.DIVIDER); l.addView(line, new LinearLayout.LayoutParams(-1, Ui.dp(1))); }
            l.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        return l;
    }

    private void showHelpers() {
        PlayerService p = player();
        String song = p.smartSays();
        Ui.setTextSteady(notes[0], song != null ? song : "A little of what a song lacks");
        Ui.setTextSteady(notes[1], p.fullerNow() > 0 ? "Now: more bass" : "More bass at low volume");
        boolean each = p.smart() && p.toneOn(), quiet = p.fuller() && p.toneOn();
        if (switches[0].on != each) switches[0].set(each);
        if (switches[1].on != quiet) switches[1].set(quiet);
    }

    private View byEar() {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.glassCard(Ui.R_CARD));
        r.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        r.setMinimumHeight(Ui.dp(64));
        ImageView i = new ImageView(a), go = new ImageView(a);
        i.setImageDrawable(new Ic(Ic.EAR, Ui.TEXT));
        go.setImageDrawable(new Ic(Ic.CHEVRON, Ui.TEXT2));
        r.addView(i, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
        LinearLayout w = column(a);
        w.addView(line(Ui.text(a, "Tune by ear", 16, Ui.TEXT, Ui.MED)));
        w.addView(Ui.text(a, "Pick between two sounds, 5 times", 14, Ui.TEXT2, Ui.REG), under(1));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = Ui.dp(14);
        r.addView(w, wl);
        r.addView(go, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        tap(r, new Runnable() { @Override public void run() {
            if (player() == null || ear != null) return;
            if (player().current() == null) { Ui.toast(a, "Play a song first"); return; }
            ear = new EarPage(a, player().toneOn() ? Tone.whole(sliders.levels, sliders.strength) : new int[Tone.HERTZ.length], new Runnable() { @Override public void run() { closeEar(); } });
            scroll.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            addView(ear, new LayoutParams(-1, -1));
            ear.room(top, bottom);
            Ui.rise(ear.getChildAt(0), 0);
        } });
        return r;
    }

    /** Back closes tuning by ear first; what was not kept is gone. */
    boolean back() {
        if (ear == null) return false;
        closeEar();
        return true;
    }

    private void closeEar() {
        removeView(ear);
        ear = null;
        scroll.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (player() != null) player().hear(null);
        refresh();
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        body.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), bottom + Ui.dp(20));
        // shorter on a low screen, so that everything under them stays in view
        sliders.high(Math.max(Ui.dp(170), Math.min(Ui.dp(290), getResources().getDisplayMetrics().heightPixels - top - bottom - Ui.dp(620))));
        if (ear != null) ear.room(top, bottom);
        look();
    }

    @Override void refresh() {
        if (player() == null) return;
        player().setTuning(true); // also when the app was left and is back
        whose.setText(Output.name(player().output()));
        int[] now = player().tone();
        int percent = player().strength();
        if (!java.util.Arrays.equals(now, sliders.levels) || percent != sliders.strength) sliders.show(now, percent); // other headphones, with a sound of their own
        if (on.on != player().toneOn()) on.set(player().toneOn());
        boolean failed = player().toneFailed();
        trouble.setVisibility(failed ? VISIBLE : GONE);
        byEar.setVisibility(failed ? GONE : VISIBLE);
        helpers.setVisibility(failed ? GONE : VISIBLE);
        showHelpers();
        a.bringSound();
        headphones();
        look();
        if (ear != null) ear.refresh();
    }

    private void original(boolean now) {
        if (player() == null) return;
        if (!now && !on.on) { change(true); return; }
        if (on.on) { if (now) player().hearOriginal(); else player().hear(null); };
        look();
    }

    private void change(boolean use) {
        if (player() == null) return; // just back in the app; refresh() shows what is true
        player().setTone(sliders.levels, sliders.strength, use);
        refresh();
    }

    private void look() {
        if (player() == null) return;
        boolean original = ear == null && player().original();
        sliders.look(on.on, original);
        strength.show(sliders.strength);
        strength.setAlpha(!on.on || original ? 0.45f : 1f);
        compare.choose(original || !on.on ? 0 : 1);
        chips();
    }

    // ---------- Sounds ----------

    private String chipsFor = "";

    /** As many in a row as fit; the rest go below. Made anew only when there is something new to show: a finger may be on one of them. */
    private void chips() {
        final List<Tone.Mine> mine = player().mine();
        String name = on.on ? Tone.name(sliders.levels, mine) : null;
        boolean even = Tone.offers(Tone.EVEN, Output.name(player().output())) || Tone.named(sliders.levels) == Tone.EVEN;
        boolean save = on.on && name == null;
        int wide = getResources().getDisplayMetrics().widthPixels;
        String now = wide + "\n" + name + "\n" + even + save + Tone.writeAll(mine);
        if (now.equals(chipsFor)) return;
        chipsFor = now;
        sounds.removeAllViews();
        row = null;
        room = wide - Ui.dp(40);
        if (even) ready(Tone.EVEN, name);
        for (int i = 0; i < Tone.EVEN; i++) ready(i, name);
        for (final Tone.Mine m : mine) {
            final boolean chosen = m.name.equals(name);
            View v = chip(m.name, Ic.STAR, chosen, new Runnable() { @Override public void run() { if (chosen) Menus.sound(a, m); else use(m.levels); } });
            if (chosen) v.setContentDescription(m.name + ". Rename or delete");
        }
        if (save) chip("Save this sound", Ic.PLUS, false, new Runnable() { @Override public void run() {
            Menus.saveSound(a, sliders.levels.clone(), null);
        } });
    }

    private void ready(final int n, String name) { chip(Tone.NAMES[n], 0, Tone.NAMES[n].equals(name), new Runnable() { @Override public void run() { use(Tone.SOUNDS[n]); } }); }

    private void use(int[] levels) {
        sliders.show(levels.clone(), sliders.strength);
        change(true);
    }

    private LinearLayout row;
    private int room, used;

    private View chip(String label, int icon, boolean chosen, Runnable r) {
        boolean add = icon == Ic.PLUS;
        int ink = chosen ? Ui.INK : add ? Ui.ACCENT : Ui.TEXT;
        TextView t = line(Ui.text(a, label, 14, ink, Ui.SEMI));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(icon == 0 ? 15 : 13), 0, Ui.dp(15), 0);
        t.setMinHeight(Ui.dp(44));
        t.setMaxWidth(room);
        t.setBackground(chosen ? Ui.auroraPill() : add ? Ui.glass(Ui.R_PILL, 0, Ui.alpha(Ui.ACCENT, 0x99)) : Ui.chip());
        t.setSelected(chosen);
        if (icon != 0) {
            Drawable d = new Ic(icon, ink);
            d.setBounds(0, 0, Ui.dp(17), Ui.dp(17));
            t.setCompoundDrawablesRelative(d, null, null, null);
            t.setCompoundDrawablePadding(Ui.dp(6));
        }
        tap(t, r);
        t.measure(0, 0);
        int gap = Ui.dp(8);
        if (row == null || used + gap + t.getMeasuredWidth() > room) {
            row = new LinearLayout(a);
            sounds.addView(row, under(sounds.getChildCount() == 0 ? 0 : 8));
            used = -gap;
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        if (row.getChildCount() > 0) p.leftMargin = gap;
        row.addView(t, p);
        used += gap + t.getMeasuredWidth();
        return t;
    }

    /** A glass pill in equal parts, the chosen one in the accent. */
    abstract static class Halves extends LinearLayout {
        int chosen = -1;

        Halves(MainActivity a, String... names) {
            super(a);
            setBackground(Ui.chip());
            setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
            for (int i = 0; i < names.length; i++) {
                final int n = i;
                TextView t = Ui.oneLine(Ui.text(a, names[i], 15, Ui.TEXT, Ui.MED), 0.6f);
                t.setGravity(Gravity.CENTER);
                tap(t, new Runnable() { @Override public void run() { tapped(n); } });
                addView(t, new LayoutParams(0, Ui.dp(44), 1f));
            }
        }

        abstract void tapped(int i);

        void choose(int i) {
            if (i == chosen) return;
            chosen = i;
            for (int k = 0; k < getChildCount(); k++) {
                TextView t = (TextView) getChildAt(k);
                t.setTextColor(k == i ? Ui.INK : Ui.TEXT);
                t.setBackground(k == i ? Ui.auroraPill() : null);
                t.setSelected(k == i);
            }
        }
    }
}
