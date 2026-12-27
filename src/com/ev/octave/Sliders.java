package com.ev.octave;

import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The equalizer's ten sliders with their pitches under them. */
final class Sliders extends LinearLayout {
    /** The sound as it is at full strength, and how much of it is used, in percent. */
    int[] levels;
    int strength = 100;
    private final Slider[] sliders = new Slider[Tone.HERTZ.length];
    private final Runnable changed;
    private boolean flat;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** changed runs whenever a finger moves one; without it they can only be looked at. */
    Sliders(Context c, int[] levels, int high, Runnable changed) {
        super(c);
        this.levels = levels;
        this.changed = changed;
        line.setColor(Ui.TEXT);
        line.setStrokeWidth(Ui.dp(2.5f));
        line.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < sliders.length; i++) {
            LinearLayout l = Page.column(c);
            sliders[i] = new Slider(i);
            l.addView(sliders[i], new LayoutParams(-1, high));
            TextView t = Ui.text(c, Tone.LABELS[i], 13, Ui.TEXT2, Ui.REG);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(t.getTextSize(), Ui.dp(13.5f))); // ten in a row: larger would only fit the short ones
            Ui.oneLine(t, 0.7f);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(3), 0, Ui.dp(3), 0); // so that large text doesn't run together
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            l.addView(t, Page.under(4));
            addView(l, new LayoutParams(0, -2, 1f));
        }
    }

    void high(int px) { for (Slider s : sliders) if (s.getLayoutParams().height != px) { s.getLayoutParams().height = px; s.requestLayout(); } }

    void show(int[] now, int percent) { levels = now; strength = percent; for (Slider s : sliders) s.glide(); }

    /** Right under the finger that moves the strength. */
    void follow(int percent) { strength = percent; for (Slider s : sliders) s.jump(); }

    /** The original is heard: the sliders step back behind a flat line. */
    void look(boolean on, boolean original) {
        for (Slider s : sliders) s.setAlpha(!on ? 0.45f : original ? 0.25f : 1f);
        if (flat != (on && original)) { flat = !flat; invalidate(); }
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        for (Slider s : sliders) if (s.held) number(c, s);
        if (!flat) return;
        float y = sliders[0].getHeight() / 2f, x = getWidth() / (2f * sliders.length);
        c.drawLine(x, y, getWidth() - x, y, line);
    }

    /** Big, over the finger and only while it is there, as Everett picked it. At the top it stands over the page's name: whoever shows the sliders must not cut it off. */
    private void number(Canvas c, Slider s) {
        int v = Math.round(s.at());
        String text = v > 0 ? "+" + v : v < 0 ? "\u2212" + -v : "0";
        float w = Ui.dp(84), h = Ui.dp(60), r = Ui.dp(20);
        float x = Math.max(w / 2, Math.min(getWidth() - w / 2, ((View) s.getParent()).getLeft() + s.getWidth() / 2f)), y = s.y(s.shown) - Ui.dp(66);
        big.setStyle(Paint.Style.FILL);
        big.setColor(Ui.TEXT);
        c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, r, r, big);
        big.setColor(Ui.INK);
        big.setTypeface(Ui.SEMI);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTextSize(Ui.dp(38));
        c.drawText(text, x, y - (big.ascent() + big.descent()) / 2, big);
    }
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** One upright slider. The colored part runs from the middle, and the accent goes from the first slider to the last. */
    private final class Slider extends View {
        private final int band;
        private float shown;
        private boolean held;
        private android.animation.ValueAnimator anim;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Slider(int band) {
            super(Sliders.this.getContext());
            this.band = band;
            shown = at();
            p.setStrokeCap(Paint.Cap.ROUND);
            setFocusable(changed != null);
            says();
        }

        private float at() { return (float) Tone.strong(levels, strength)[band]; }

        private void says() { int l = Math.round(at()); setContentDescription(Tone.LABELS[band].replace("k", " thousand") + " hertz, " + (l > 0 ? "plus " : l < 0 ? "minus " : "") + Math.abs(l) + " decibels"); }

        void jump() {
            if (anim != null) anim.cancel();
            shown = at();
            says();
            invalidate();
        }

        void glide() {
            says();
            if (anim != null) anim.cancel();
            if (!Fx.motion()) { shown = at(); invalidate(); return; }
            anim = android.animation.ValueAnimator.ofFloat(shown, at());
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
            c.drawCircle(x, at, Ui.dp(held ? 13 : 11), p);
        }

        private void to(float y) {
            float edge = Ui.dp(18);
            int v = Math.round(Tone.MOST - (y - edge) / (getHeight() - 2 * edge) * 2 * Tone.MOST);
            v = Math.max(-Tone.MOST, Math.min(Tone.MOST, v));
            if (v == Math.round(at())) return;
            if (strength != 100) { levels = Tone.whole(levels, strength); strength = 100; } // what is on screen is the sound from here on
            if (v == 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); // the middle can be felt
            levels[band] = v;
            shown = v;
            says();
            invalidate();
            Sliders.this.invalidate();
            changed.run();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (changed == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (anim != null) anim.cancel();
                    held = true;
                    invalidate();
                    Sliders.this.invalidate();
                    to(e.getY());
                    return true;
                case MotionEvent.ACTION_MOVE: to(e.getY()); return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: held = false; invalidate(); Sliders.this.invalidate(); return true;
                default: return super.onTouchEvent(e);
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            if (changed == null) return;
            i.setClassName("android.widget.SeekBar");
            i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, -Tone.MOST, Tone.MOST, at()));
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int act, Bundle x) {
            if (changed == null || act != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && act != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(act, x);
            to(y(Math.round(at()) + (act == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1)));
            return true;
        }
    }
}
