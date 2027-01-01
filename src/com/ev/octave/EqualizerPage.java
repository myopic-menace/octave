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
    private final LinearLayout byEar;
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

        LinearLayout all = Ui.glassList(a);
        all.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(14), Ui.dp(4));
        kept = new Kept(a, true);
        all.addView(kept, new LinearLayout.LayoutParams(-1, -2));
        mode = line(Ui.text(a, "", 14, Ui.TEXT2, Ui.REG));
        mode.setMaxWidth(Ui.dp(150));
        noise = extra(Ic.MOON, "Outside sound", null, mode, go());
        tap(noise, new Runnable() { @Override public void run() { a.openHeadphones(); } });
        all.addView(noise);
        for (int i = 0; i < helpers.length; i++) all.addView(helpers[i] = helper(i));
        TextView how = Ui.text(a, "Pick between two sounds, 5 times", 14, Ui.TEXT2, Ui.REG);
        byEar = extra(Ic.EAR, "Tune by ear", how, null, go());
        byEar.setContentDescription("Tune by ear. " + how.getText());
        Lines.hold(byEar, how);
        tap(byEar, new Runnable() { @Override public void run() { byEar(); } });
        all.addView(byEar);
        extras = all;
        body.addView(all, under(16));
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

    /** What the headphones do themselves, what Octave can do by itself, and tuning by ear: a line each, on one card. */
    private final LinearLayout extras, noise;
    private final Kept kept;
    private final TextView mode;
    private final LinearLayout[] helpers = new LinearLayout[2];

    private ImageView go() { ImageView v = new ImageView(a); v.setImageDrawable(new Ic(Ic.CHEVRON, Ui.TEXT2)); v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20))); return v; }

    /** note goes under the name, value and end behind it. */
    private LinearLayout extra(int icon, String name, TextView note, TextView value, View end) {
        LinearLayout r = new LinearLayout(a), w = column(a);
        if (value != null && Lines.large(this)) { note = value; value = null; }
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(54));
        r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        ImageView m = new ImageView(a);
        m.setImageDrawable(new Ic(icon, Ui.TEXT));
        r.addView(m, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
        w.addView(Ui.text(a, name, 16, Ui.TEXT, Ui.MED));
        if (note != null) w.addView(note, under(1));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = Ui.dp(14);
        wl.rightMargin = Ui.dp(12);
        r.addView(w, wl);
        if (value != null) { LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2); vl.rightMargin = Ui.dp(6); r.addView(value, vl); }
        r.addView(end);
        return r;
    }

    /** The headphones said something, or are gone. */
    void headphones() {
        kept.refresh();
        String now = HeadphoneCard.mode(a);
        if (now != null) Ui.setTextSteady(mode, now);
        noise.setVisibility(now != null ? VISIBLE : GONE);
    }

    private final Sheet.Switch[] switches = new Sheet.Switch[2];
    private final TextView[] notes = new TextView[2];
    private final boolean[] held = new boolean[2];

    /** One of the two things that Octave can do by itself. Its note shows while it does something, or after it was held. */
    private LinearLayout helper(final int n) {
        final Sheet.Switch s = switches[n] = new Sheet.Switch(a, false);
        s.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(32)));
        final LinearLayout r = extra(n == 0 ? Ic.SPARK : Ic.WAVES, n == 0 ? "Adjust each song" : "Fuller when quiet", notes[n] = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG), null, s);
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
        r.setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View v) { held[n] = !held[n]; if (player() != null) showHelpers(); return true; } });
        return r;
    }

    private void showHelpers() {
        PlayerService p = player();
        String song = p.smartSays();
        Ui.setTextSteady(notes[0], song != null ? song : "A little of what a song lacks");
        Ui.setTextSteady(notes[1], p.fullerNow() > 0 ? "Now: more bass" : "More bass at low volume");
        boolean each = p.smart() && p.toneOn(), quiet = p.fuller() && p.toneOn();
        notes[0].setVisibility(held[0] || each && song != null ? VISIBLE : GONE);
        notes[1].setVisibility(held[1] || quiet && p.fullerNow() > 0 ? VISIBLE : GONE);
        for (int i = 0; i < 2; i++) helpers[i].setContentDescription((i == 0 ? "Adjust each song. " : "Fuller when quiet. ") + notes[i].getText());
        if (switches[0].on != each) switches[0].set(each);
        if (switches[1].on != quiet) switches[1].set(quiet);
    }

    private void byEar() {
        if (player() == null || ear != null) return;
        if (player().current() == null) { Ui.toast(a, "Play a song first"); return; }
        ear = new EarPage(a, player().toneOn() ? Tone.whole(sliders.levels, sliders.strength) : new int[Tone.HERTZ.length], new Runnable() { @Override public void run() { closeEar(); } });
        scroll.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(ear, new LayoutParams(-1, -1));
        ear.room(top, bottom);
        Ui.rise(ear.getChildAt(0), 0);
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
        for (View v : new View[]{byEar, helpers[0], helpers[1]}) v.setVisibility(failed ? GONE : VISIBLE);
        showHelpers();
        a.bringSound();
        headphones();
        extras.setVisibility(!failed || kept.getVisibility() == VISIBLE || noise.getVisibility() == VISIBLE ? VISIBLE : GONE);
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
