package com.ev.octave;

import android.graphics.*;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Five sliders and the ready-made sounds under them, as Ev picked them in the second Octave lab. */
final class EqualizerPage extends Page {
    private final LinearLayout body;
    private final Slider[] sliders = new Slider[Tone.HERTZ.length];
    private final LinearLayout sounds;
    private final Sheet.Switch on;
    private final TextView trouble, whose;
    private int[] levels;

    EqualizerPage(final MainActivity a) {
        super(a);
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        body = column(a);
        levels = player().tone();

        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.addView(back);
        LinearLayout h = column(a);
        h.addView(line(Ui.h2(a, "Equalizer", 20)));
        whose = line(Ui.text(a, Output.name(player().output()), 14, Ui.TEXT_FROST, Ui.REG));
        h.addView(whose, under(2));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
        hl.leftMargin = Ui.dp(14);
        bar.addView(h, hl);
        on = new Sheet.Switch(a, player().toneOn());
        final FrameLayout hold = new FrameLayout(a); // the switch is 32dp high, its place to tap 48
        hold.addView(on, new LayoutParams(Ui.dp(54), Ui.dp(32), Gravity.CENTER));
        hold.setFocusable(true);
        hold.setContentDescription("Equalizer");
        hold.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName("android.widget.Switch"); i.setCheckable(true); i.setChecked(on.on); }
        });
        hold.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {
            on.set(!on.on);
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            change(on.on);
        } });
        bar.addView(hold, new LinearLayout.LayoutParams(Ui.dp(62), Ui.dp(48)));
        body.addView(bar);

        LinearLayout row = new LinearLayout(a);
        for (int i = 0; i < sliders.length; i++) {
            LinearLayout c = column(a);
            sliders[i] = new Slider(i);
            c.addView(sliders[i], new LinearLayout.LayoutParams(-1, Ui.dp(290)));
            TextView t = line(Ui.text(a, Tone.LABELS[i], 13, Ui.TEXT2, Ui.REG));
            t.setGravity(Gravity.CENTER);
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            c.addView(t, under(4));
            row.addView(c, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        body.addView(row, under(20));

        sounds = column(a);
        body.addView(sounds, under(22));
        trouble = Ui.text(a, "This phone doesn’t let Octave change its sound, so the sliders do nothing here.", 15, Ui.TEXT2, Ui.REG);
        trouble.setLineSpacing(Ui.dp(4), 1f);
        body.addView(trouble, under(20));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        body.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), bottom + Ui.dp(20));
        // shorter on a low screen, so that the ready-made sounds stay in view
        int high = Math.max(Ui.dp(170), Math.min(Ui.dp(290), getResources().getDisplayMetrics().heightPixels - top - bottom - Ui.dp(210)));
        for (Slider s : sliders) if (s.getLayoutParams().height != high) { s.getLayoutParams().height = high; s.requestLayout(); }
        int wide = getResources().getDisplayMetrics().widthPixels;
        if (wide == chipsFor) return; // this is called at every change, and a finger may be on one of them
        chipsFor = wide;
        chips();
        look();
    }
    private int chipsFor;

    @Override void refresh() {
        if (player() == null) return;
        whose.setText(Output.name(player().output()));
        int[] now = player().tone();
        if (!java.util.Arrays.equals(now, levels) || on.on != player().toneOn()) { // other headphones, with a sound of their own
            levels = now;
            on.set(player().toneOn());
            for (Slider s : sliders) s.glide();
            look();
        }
        trouble.setVisibility(player().toneFailed() ? VISIBLE : GONE);
    }

    /** As many in a row as fit; the rest go below. */
    private void chips() {
        sounds.removeAllViews();
        int room = getResources().getDisplayMetrics().widthPixels - Ui.dp(40), used = room + 1;
        LinearLayout row = null;
        for (int i = 0; i < Tone.NAMES.length; i++) {
            final int n = i;
            TextView t = Ui.text(a, Tone.NAMES[i], 14, Ui.TEXT, Ui.SEMI);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(15), 0, Ui.dp(15), 0);
            t.setMinHeight(Ui.dp(44));
            tap(t, new Runnable() { @Override public void run() {
                levels = Tone.SOUNDS[n].clone();
                for (Slider s : sliders) s.glide();
                on.set(true);
                change(true);
            } });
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
        }
    }

    private void change(boolean use) {
        if (player() == null) return; // just back in the app; refresh() shows what is true
        player().setTone(levels, use);
        look();
        refresh();
    }

    private void look() {
        int n = Tone.named(levels), i = 0;
        for (int r = 0; r < sounds.getChildCount(); r++) for (int k = 0; k < ((LinearLayout) sounds.getChildAt(r)).getChildCount(); k++, i++) {
            TextView t = (TextView) ((LinearLayout) sounds.getChildAt(r)).getChildAt(k);
            boolean chosen = i == n && on.on;
            t.setTextColor(chosen ? Ui.INK : Ui.TEXT);
            t.setBackground(chosen ? Ui.auroraPill() : Ui.chip());
            t.setSelected(chosen);
        }
        for (Slider s : sliders) s.setAlpha(on.on ? 1f : 0.45f);
    }

    /** One upright slider. The colored part runs from the middle, and the accent goes from the first slider to the last. */
    private final class Slider extends View {
        private final int band;
        private float shown;
        private boolean held;
        private android.animation.ValueAnimator anim;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Slider(int band) {
            super(EqualizerPage.this.a);
            this.band = band;
            shown = levels[band];
            p.setStrokeCap(Paint.Cap.ROUND);
            setFocusable(true);
            says();
        }

        private void says() { setContentDescription(Tone.LABELS[band].replace("k", " thousand") + " hertz, " + (levels[band] > 0 ? "plus " : levels[band] < 0 ? "minus " : "") + Math.abs(levels[band]) + " decibels"); }

        void glide() {
            says();
            if (anim != null) anim.cancel();
            if (!Fx.motion()) { shown = levels[band]; invalidate(); return; }
            anim = android.animation.ValueAnimator.ofFloat(shown, levels[band]);
            anim.setDuration(Ui.TAB);
            anim.setInterpolator(Ui.floaty());
            anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { @Override public void onAnimationUpdate(android.animation.ValueAnimator v) { shown = (Float) v.getAnimatedValue(); invalidate(); } });
            anim.start();
        }

        private float y(float level) { float edge = Ui.dp(18); return edge + (getHeight() - 2 * edge) * (Tone.MOST - level) / (2 * Tone.MOST); }

        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, at = y(shown), mid = y(0);
            p.setShader(null);
            p.setStrokeWidth(Ui.dp(6));
            p.setColor(0x2BFFFFFF);
            c.drawLine(x, y(Tone.MOST), x, y(-Tone.MOST), p);
            float all = getWidth() * sliders.length;
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(-band * getWidth(), 0, all - band * getWidth(), 0, Ui.AURORA, Ui.AURORA_STOPS, Shader.TileMode.CLAMP));
            if (Math.abs(at - mid) > 1) c.drawLine(x, mid, x, at, p);
            p.setShader(null);
            p.setColor(Ui.TEXT);
            c.drawCircle(x, at, Ui.dp(held ? 16 : 14), p);
        }

        private void to(float y) {
            float edge = Ui.dp(18);
            int v = Math.round(Tone.MOST - (y - edge) / (getHeight() - 2 * edge) * 2 * Tone.MOST);
            v = Math.max(-Tone.MOST, Math.min(Tone.MOST, v));
            if (v == levels[band]) return;
            if (v == 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); // the middle can be felt
            levels[band] = v;
            shown = v;
            says();
            invalidate();
            if (!on.on) on.set(true);
            change(true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (anim != null) anim.cancel();
                    held = true;
                    invalidate();
                    to(e.getY());
                    return true;
                case MotionEvent.ACTION_MOVE: to(e.getY()); return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: held = false; invalidate(); return true;
                default: return super.onTouchEvent(e);
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName("android.widget.SeekBar");
            i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, -Tone.MOST, Tone.MOST, levels[band]));
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int act, Bundle x) {
            if (act != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && act != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(act, x);
            to(y(levels[band] + (act == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1)));
            return true;
        }
    }
}
